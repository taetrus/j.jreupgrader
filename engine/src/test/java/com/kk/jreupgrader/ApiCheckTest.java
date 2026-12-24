package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.scan.TestWorkspace;

/** The search for APIs that Java 21 lacks or blocks. The bundles have classes that javac compiled for Java 8. */
class ApiCheckTest extends CheckFixture {

	static final String CLEAN = "package com.x; public class Clean { String s = \"sun.misc.BASE64Encoder\"; }";
	static final String JAXB = "package com.x; public class Reader { Object read() throws Exception {"
			+ " return javax.xml.bind.JAXBContext.newInstance(Reader.class).createUnmarshaller(); } }";
	static final String BASE64 = "package com.x; class Codec { String encode(byte[] b) {"
			+ " return new sun.misc.BASE64Encoder().encode(b); } }";
	static final String BASE64_STUB = "package sun.misc; public class BASE64Encoder {"
			+ " public String encode(byte[] b) { return null; } }";

	/** The folder of the target platform. */
	Path lib;

	@BeforeEach
	void targetPlatform() throws IOException {
		lib = equinox("3.13.0");
	}

	static String manifest(String bsn, String headers) {
		return "Manifest-Version: 1.0\nBundle-SymbolicName: " + bsn + "\nBundle-Version: 1.0.0\n" + headers;
	}

	/** A bundle in the workspace that Eclipse compiled. */
	Path project(String bsn, String headers, List<String> stubs, String... sources) throws IOException {
		Path dir = ws.project(bsn, bsn);
		TestWorkspace.write(dir.resolve("META-INF/MANIFEST.MF"), manifest(bsn, headers));
		TestWorkspace.write(dir.resolve(".classpath"), "<classpath><classpathentry kind=\"src\" path=\"src\"/>"
				+ "<classpathentry kind=\"output\" path=\"bin\"/></classpath>");
		TestClasses.compile(dir.resolve("bin"), "8", stubs, sources);
		return dir;
	}

	/** A jar in the target platform. */
	Path library(String bsn, String headers, List<String> stubs, String... sources) throws IOException {
		Path classes = TestClasses.compile(tmp.resolve("classes-" + bsn), "8", stubs, sources);
		TestWorkspace.write(classes.resolve("META-INF/MANIFEST.MF"), manifest(bsn, headers));
		return TestClasses.jar(lib.resolve(bsn + ".jar"), classes);
	}

	/** What the only finding with this id reports: each API or bundle, with the classes that use it. */
	Map<String, List<Object>> uses(String id, String severity) throws IOException {
		assertEquals(1, findings(id, severity).size(), json().toString());
		Object finding = Json.asList(json().get("findings")).stream().filter(f -> id.equals(Json.getString(f, "id")))
				.findFirst().orElseThrow();
		Map<String, List<Object>> uses = new TreeMap<>();
		Json.asList(Json.get(finding, "uses"))
				.forEach(use -> uses.put(Json.getString(use, "name"), Json.asList(Json.get(use, "classes"))));
		return uses;
	}

	@Test
	void apisThatJava21LacksBlockTheUpgrade() throws IOException {
		project("com.x.app", "", List.of(), JAXB, CLEAN);
		check();

		assertEquals(Map.of("javax.xml.bind.{JAXBContext, Unmarshaller}", List.of("com.x.Reader")),
				uses("api-gone", "blocks"));
		assertHas(text(), "- Bundle `com.x.app` 1.0.0 uses APIs that Java 21 does not have. No bundle that the check can read provides them. File: " + ws.sources.resolve("com.x.app") + "\n"
				+ " - `javax.xml.bind.{JAXBContext, Unmarshaller}` in `com.x.Reader`\n");
	}

	@Test
	void apisThatJava21LacksAreFoundInThirdPartyBundles() throws IOException {
		Path jar = library("org.old", "", List.of(BASE64_STUB), BASE64, CLEAN);
		check();

		assertEquals(Map.of("sun.misc.BASE64Encoder", List.of("com.x.Codec")), uses("api-gone", "blocks"));
		assertHas(findings("api-gone", "blocks").get(0), "Bundle `org.old` 1.0.0 from the target platform uses");
		assertHas(findings("api-gone", "blocks").get(0), "File: " + jar);
	}

	@Test
	void aBundleWithNoProblemGivesNoFinding() throws IOException {
		project("com.x.app", "Bundle-RequiredExecutionEnvironment: JavaSE-21\n", List.of(), CLEAN);
		library("org.clean", "", List.of(), CLEAN.replace("com.x", "org.clean"));
		check();

		List<Object> found = Json.asList(json().get("findings"));
		assertEquals(List.of("no-classes"), found.stream().map(f -> Json.getString(f, "id")).toList());
		assertHas(findings("no-classes", "information").get(0), "`org.eclipse.osgi`");
	}

	/** A jar with classes that use an API that is gone. */
	Path oldJar(Path jar) throws IOException {
		return TestClasses.jar(jar, TestClasses.compile(tmp.resolve("classes-old"), "8", List.of(BASE64_STUB), BASE64));
	}

	@Test
	void jarsInsideBundlesAreSearched() throws IOException {
		Path classes = Files.createDirectories(tmp.resolve("outer"));
		TestWorkspace.write(classes.resolve("META-INF/MANIFEST.MF"), manifest("org.outer", ""));
		oldJar(classes.resolve("lib/old.jar"));
		Path inner = Files.createDirectories(tmp.resolve("inner"));
		Files.move(oldJar(inner.resolve("deep.jar")), inner.resolve("deeper.jar"));
		TestClasses.jar(classes.resolve("lib/nested.jar"), inner);
		TestClasses.jar(lib.resolve("org.outer.jar"), classes);
		check();

		assertEquals(
				Map.of("sun.misc.BASE64Encoder",
						List.of("com.x.Codec (lib/nested.jar/deeper.jar)", "com.x.Codec (lib/old.jar)")),
				uses("api-gone", "blocks"));
	}

	@Test
	void unpackedBundlesAreSearched() throws IOException {
		Path unpacked = lib.resolve("org.unpacked_1.0.0");
		TestWorkspace.write(unpacked.resolve("META-INF/MANIFEST.MF"), manifest("org.unpacked", ""));
		TestClasses.compile(unpacked.resolve("classes"), JAXB);
		oldJar(unpacked.resolve("lib/old.jar"));
		check();

		assertEquals(Map.of("javax.xml.bind.{JAXBContext, Unmarshaller}", List.of("com.x.Reader"),
				"sun.misc.BASE64Encoder", List.of("com.x.Codec (lib/old.jar)")), uses("api-gone", "blocks"));
	}

	@Test
	void allClassesOfAProjectAreSearched() throws IOException {
		Path dir = project("com.x.app", "Bundle-ClassPath: ., lib/old.jar, app.jar\n", List.of(), CLEAN);
		oldJar(dir.resolve("lib/old.jar"));
		// The build puts these jars into the bundle, but Equinox does not load classes from them.
		oldJar(dir.resolve("agent/a.jar"));
		oldJar(dir.resolve("tools/deep/b.jar"));
		oldJar(dir.resolve("any/c.jar"));
		// This jar is only for tests: the bundle does not contain it.
		TestClasses.jar(dir.resolve("testlib/t.jar"), TestClasses.compile(tmp.resolve("t"), JAXB));
		// Eclipse compiles the source folder of app.jar to its own folder, so app.jar does not exist.
		TestWorkspace.write(dir.resolve("build.properties"), "source.app.jar = src2/\noutput.app.jar = bin2/\n"
				+ "bin.includes = META-INF/,\\\n ., lib/old.jar, agent/, tools/**/*.jar, any/c.jar\n");
		TestWorkspace.write(dir.resolve(".classpath"), "<classpath><classpathentry kind=\"src\" path=\"src\"/>"
				+ "<classpathentry kind=\"src\" output=\"bin2\" path=\"src2\"/>"
				+ "<classpathentry kind=\"output\" path=\"bin\"/></classpath>");
		TestClasses.compile(dir.resolve("bin2"), JAXB.replace("Reader", "Second"));
		check();

		assertEquals(Map.of("javax.xml.bind.{JAXBContext, Unmarshaller}", List.of("com.x.Second"),
				"sun.misc.BASE64Encoder", List.of("com.x.Codec (agent/a.jar)", "com.x.Codec (any/c.jar)",
						"com.x.Codec (lib/old.jar)", "com.x.Codec (tools/deep/b.jar)")), uses("api-gone", "blocks"));
		assertEquals(List.of(), findings("unreadable-classes", "needs-change"));
	}

	@Test
	void classesThatOnlyMavenCompiledAreSearched() throws IOException {
		Path dir = ws.bundle("com.x.app", "com.x.app");
		Files.createDirectories(dir.resolve("target"));
		TestClasses.compile(dir.resolve("target/classes"), JAXB);
		check();

		assertEquals(Map.of("javax.xml.bind.{JAXBContext, Unmarshaller}", List.of("com.x.Reader")),
				uses("api-gone", "blocks"));
	}

	/** Java 21 reads the classes for Java 9 to 21 in place of the others, but only if the manifest says so. */
	@Test
	void theClassesOfAMultiReleaseJarForJava21Count() throws IOException {
		for (String multiRelease : List.of("true", "false")) {
			Path classes = TestClasses.compile(tmp.resolve("mr-" + multiRelease), "8", List.of(BASE64_STUB), BASE64);
			TestClasses.compile(classes.resolve("META-INF/versions/9"), "9", List.of(),
					"package com.x; class Codec { String encode(byte[] b) { return null; } }");
			TestClasses.compile(classes.resolve("META-INF/versions/22"), JAXB);
			TestWorkspace.write(classes.resolve("META-INF/MANIFEST.MF"),
					manifest("org.mr." + multiRelease, "Multi-Release: " + multiRelease + "\n"));
			TestClasses.jar(lib.resolve("org.mr." + multiRelease + ".jar"), classes);
		}
		check();

		assertEquals(Map.of("sun.misc.BASE64Encoder", List.of("com.x.Codec")), uses("api-gone", "blocks"));
		assertHas(findings("api-gone", "blocks").get(0), "`org.mr.false`");
	}

	@Test
	void aProjectThatIsNotCompiledIsAFinding() throws IOException {
		Path dir = ws.bundle("com.x.app", "com.x.app");
		TestWorkspace.write(dir.resolve("src/com/x/A.java"), "package com.x; class A { }");
		check();

		List<String> found = findings("not-compiled", "needs-change");
		assertEquals(1, found.size(), json().toString());
		assertHas(found.get(0), "Bundle `com.x.app` 1.0.0.qualifier has Java source files but no compiled classes");
	}

	/** Eclipse can have one output folder for each source folder. */
	@Test
	void aSourceFolderThatIsNotCompiledIsAFinding() throws IOException {
		Path dir = project("com.x.app", "", List.of(), CLEAN);
		TestWorkspace.write(dir.resolve(".classpath"), "<classpath><classpathentry kind=\"src\" path=\"src\"/>"
				+ "<classpathentry kind=\"src\" output=\"bin2\" path=\"src2\"/>"
				+ "<classpathentry kind=\"src\" output=\"bin3\" path=\"resources\"/>"
				+ "<classpathentry kind=\"output\" path=\"bin\"/></classpath>");
		TestWorkspace.write(dir.resolve("src/com/x/Clean.java"), CLEAN);
		TestWorkspace.write(dir.resolve("src2/com/x/Second.java"), "package com.x; class Second { }");
		TestWorkspace.write(dir.resolve("resources/a.txt"), "no source");
		check();

		List<String> found = findings("not-compiled", "needs-change");
		assertEquals(1, found.size(), json().toString());
		assertHas(found.get(0), "`src2`");
	}

	/** The source folders in build.properties are in the bundle. Others are for example tests. */
	@Test
	void testsAreNotAPartOfTheBundle() throws IOException {
		Path dir = project("com.x.app", "", List.of(), CLEAN);
		TestWorkspace.write(dir.resolve("build.properties"), "source.. = src/,\\\n src2\noutput.. = bin/\n");
		TestWorkspace.write(dir.resolve(".classpath"), "<classpath><classpathentry kind=\"src\" path=\"src\"/>"
				+ "<classpathentry kind=\"src\" output=\"bin2\" path=\"src2\"/>"
				+ "<classpathentry kind=\"src\" output=\"bin_test\" path=\"src_test\"/>"
				+ "<classpathentry kind=\"src\" output=\"bin_it\" path=\"src_it\"/>"
				+ "<classpathentry kind=\"output\" path=\"bin\"/></classpath>");
		TestClasses.compile(dir.resolve("bin2"), JAXB.replace("Reader", "Second"));
		TestClasses.compile(dir.resolve("bin_test"), JAXB.replace("Reader", "ReaderTest"));
		TestWorkspace.write(dir.resolve("src_it/com/x/It.java"), "package com.x; class It { }");
		check();

		assertEquals(Map.of("javax.xml.bind.{JAXBContext, Unmarshaller}", List.of("com.x.Second")),
				uses("api-gone", "blocks"));
		assertEquals(List.of(), findings("not-compiled", "needs-change"));
	}

	/** The number for the name of this class leads to an entry that has no name. */
	@Test
	void aClassWithoutANameDoesNotHideTheNextClass() throws IOException {
		Path dir = project("com.x.app", "", List.of(), JAXB);
		Files.write(dir.resolve("bin/com/x/A.class"), HexFormat.ofDelimiter(" ").parseHex("ca fe ba be 00 00 00 34 "
				+ "00 02 01 00 01 78 00 00 00 01 00 00 00 00 00 00 00 00 00 00"));
		check();

		List<String> found = findings("unreadable-classes", "needs-change");
		assertEquals(1, found.size(), found.toString());
		assertHas(found.get(0), "cannot read com/x/A.class (damaged class file)");
		assertEquals(Map.of("javax.xml.bind.{JAXBContext, Unmarshaller}", List.of("com.x.Reader")),
				uses("api-gone", "blocks"));
	}

	@Test
	void anOutputFolderCanBeALink() throws IOException {
		Path dir = ws.bundle("com.x.app", "com.x.app");
		TestWorkspace.write(dir.resolve(".classpath"),
				"<classpath><classpathentry kind=\"output\" path=\"bin\"/></classpath>");
		link(dir.resolve("bin"), TestClasses.compile(tmp.resolve("elsewhere"), JAXB));
		check();

		assertEquals(Map.of("javax.xml.bind.{JAXBContext, Unmarshaller}", List.of("com.x.Reader")),
				uses("api-gone", "blocks"));
	}

	/** For example bundles with only translations. */
	@Test
	void bundlesWithoutClassesAreNamed() throws IOException {
		ws.bundle("com.x.nl", "com.x.nl");
		check();

		List<String> found = findings("no-classes", "information");
		assertEquals(1, found.size(), json().toString());
		assertHas(found.get(0), "2 bundles have no compiled classes");
		assertHas(found.get(0), "`com.x.nl`, `org.eclipse.osgi`");
	}

	/** Java reads such a jar without an error, but does not find all files. */
	@Test
	void aJarInsideABundleThatIsCutOffIsAFinding() throws IOException {
		Path classes = Files.createDirectories(tmp.resolve("outer"));
		TestWorkspace.write(classes.resolve("META-INF/MANIFEST.MF"), manifest("org.outer",
				"Bundle-ClassPath: ., lib/old.zip\n"));
		byte[] jar = Files.readAllBytes(oldJar(tmp.resolve("whole.jar")));
		int directory = new String(jar, StandardCharsets.ISO_8859_1).indexOf("PK\u0001\u0002");
		Files.createDirectories(classes.resolve("lib"));
		Files.write(classes.resolve("lib/cut.jar"), Arrays.copyOf(jar, directory + 10));
		Files.write(classes.resolve("lib/old.zip"), jar);
		TestClasses.jar(lib.resolve("org.outer.jar"), classes);
		check();

		List<String> found = findings("unreadable-classes", "needs-change");
		assertEquals(1, found.size(), json().toString());
		assertHas(found.get(0), "lib/cut.jar (the file is not complete)");
		assertEquals(Map.of("sun.misc.BASE64Encoder", List.of("com.x.Codec (lib/old.zip)")), uses("api-gone", "blocks"));
	}

	@Test
	void damagedClassesAreFindingsAndTheSearchContinues() throws IOException {
		Path dir = project("com.x.app", "Bundle-ClassPath: ., lib/missing.jar, lib/damaged.jar\n", List.of(), JAXB);
		TestWorkspace.write(dir.resolve("lib/damaged.jar"), "not a jar");
		// Neither line builds lib/missing.jar.
		TestWorkspace.write(dir.resolve("build.properties"), "# source.lib/missing.jar\nsource.lib/missing.jar2 = a/\n");
		TestWorkspace.write(dir.resolve("bin/com/x/Text.class"), "not a class");
		Files.write(dir.resolve("bin/com/x/Short.class"),
				Arrays.copyOf(Files.readAllBytes(dir.resolve("bin/com/x/Reader.class")), 200));
		check();

		assertEquals(1, uses("api-gone", "blocks").size());
		List<String> found = findings("unreadable-classes", "needs-change");
		assertEquals(4, found.size(), json().toString());
		for (String name : List.of("lib/missing.jar", "lib/damaged.jar", "Text.class", "Short.class")) {
			assertEquals(1, found.stream().filter(f -> f.contains(name)).count(), name + " in " + found);
		}
		assertHas(found.toString(), "Short.class (the file is not complete). File: " + dir);
	}

	static final String ANNOTATED = "package com.x; public class Service {"
			+ " @javax.annotation.PostConstruct public void init() { } }";
	static final String POST_CONSTRUCT = "package javax.annotation; public @interface PostConstruct { }";

	/** Tests in Equinox showed this: the bundle must also import the package, or require the bundle that has it. */
	@Test
	void anApiThatAnotherBundleProvidesIsNotABlocker() throws IOException {
		library("jakarta.annotation-api", "Export-Package: javax.annotation.sql;version=\"1.3.5\","
				+ "javax.annotation;uses:=\"a,b\";version=\"1.3.5\"\n", List.of(), POST_CONSTRUCT);
		project("com.x.imports", "Import-Package: org.x, javax.annotation;version=\"[1.0,2)\"\n", List.of(), ANNOTATED);
		project("com.x.dynamic", "DynamicImport-Package: javax.*\n", List.of(), ANNOTATED);
		project("com.x.requires", "Require-Bundle: jakarta.annotation-api;bundle-version=\"1.3\"\n", List.of(),
				ANNOTATED);
		project("com.x.nothing", "", List.of(), ANNOTATED);
		check();

		assertEquals(List.of(), findings("api-gone", "blocks"));
		List<String> provided = findings("api-provided", "information");
		assertEquals(3, provided.size(), json().toString());
		assertHas(provided.toString(), "Bundle `com.x.imports` 1.0.0 uses APIs that Java 21 does not have."
				+ " Bundle `jakarta.annotation-api` provides them.");
		assertHas(provided.toString(), "`com.x.dynamic`");
		assertHas(provided.toString(), "`com.x.requires`");
		assertEquals(Map.of("javax.annotation.PostConstruct", List.of("com.x.Service")),
				uses("api-not-imported", "needs-change"));
		assertHas(findings("api-not-imported", "needs-change").get(0), "Bundle `com.x.nothing` 1.0.0 uses APIs that"
				+ " Java 21 does not have. Bundle `jakarta.annotation-api` provides them, but `com.x.nothing` does not"
				+ " import the packages: `javax.annotation`.");
	}

	@Test
	void aBundleThatDoesNotExportThePackageDoesNotProvideIt() throws IOException {
		library("org.private", "", List.of(), POST_CONSTRUCT, ANNOTATED);
		project("com.x.app", "Import-Package: javax.annotation\n", List.of(), ANNOTATED);
		check();

		// org.private has its own copy, so it has no problem.
		assertEquals(1, uses("api-gone", "blocks").size());
		assertHas(findings("api-gone", "blocks").get(0), "`com.x.app`");
	}

	/** Equinox does not start such a bundle, also if no class uses the package. */
	@Test
	void anImportThatNoBundleProvidesBlocksTheUpgrade() throws IOException {
		project("com.x.app", "Import-Package: org.x;version=\"[1,2)\", javax.xml.bind;version=\"[2,3)\","
				+ " javax.jws;resolution:=optional,javax.annotation,javax.swing\n", List.of(), CLEAN);
		library("jakarta.annotation-api", "Export-Package: javax.annotation\n", List.of(), POST_CONSTRUCT);
		check();

		List<String> found = findings("import-gone", "blocks");
		assertEquals(1, found.size(), json().toString());
		assertHas(found.get(0), "Bundle `com.x.app` 1.0.0 imports packages that Java 21 does not have, and no bundle"
				+ " that the check can read exports them: `javax.xml.bind`. Equinox does not start the bundle.");
	}

	/** Tests in Equinox showed that a bundle sees all of these packages. */
	@Test
	void aRequiredBundleCanProvideAnApiInOtherWays() throws IOException {
		library("a.other", "Export-Package: javax.annotation\n", List.of(), POST_CONSTRUCT);
		library("jakarta.annotation-api", "Export-Package: javax.annotation\n", List.of(), POST_CONSTRUCT);
		library("org.reexports", "Require-Bundle: org.x, jakarta.annotation-api;visibility:=reexport\n", List.of(), CLEAN);
		library("org.host", "", List.of(), CLEAN);
		library("org.hidden", "Require-Bundle: jakarta.annotation-api\n", List.of(), CLEAN);
		library("org.fragment", "Fragment-Host: org.host\nExport-Package: javax.annotation\n", List.of(), POST_CONSTRUCT);
		project("com.x.second", "Require-Bundle: jakarta.annotation-api\n", List.of(), ANNOTATED);
		project("com.x.reexport", "Require-Bundle: org.reexports\n", List.of(), ANNOTATED);
		project("com.x.fragment", "Require-Bundle: org.host\n", List.of(), ANNOTATED);
		project("com.x.hidden", "Require-Bundle: org.hidden\n", List.of(), ANNOTATED);
		check();

		List<String> provided = findings("api-provided", "information");
		assertEquals(3, provided.size(), provided.toString());
		assertHas(provided.toString(), "Bundle `com.x.fragment` 1.0.0 uses APIs that Java 21 does not have."
				+ " Bundle `org.fragment` provides them.");
		assertHas(provided.toString(), "Bundle `com.x.second` 1.0.0 uses APIs that Java 21 does not have."
				+ " Bundle `jakarta.annotation-api` provides them.");
		assertHas(provided.toString(), "`com.x.reexport`");
		assertEquals(1, findings("api-not-imported", "needs-change").size());
		assertHas(findings("api-not-imported", "needs-change").get(0), "`com.x.hidden`");
	}

	/** Equinox loads classes only from the places in Bundle-ClassPath. */
	@Test
	void aJarOutsideTheClassPathDoesNotReplaceAnApi() throws IOException {
		for (String headers : List.of("", "Bundle-ClassPath: ., lib/a.jar\n")) {
			String bsn = headers.isEmpty() ? "org.outside" : "org.inside";
			Path classes = TestClasses.compile(tmp.resolve(bsn), ANNOTATED);
			TestClasses.jar(classes.resolve("lib/a.jar"), TestClasses.compile(tmp.resolve("a-" + bsn), POST_CONSTRUCT,
					ANNOTATED.replace("Service", "InJar")));
			TestWorkspace.write(classes.resolve("META-INF/MANIFEST.MF"), manifest(bsn, headers));
			TestClasses.jar(lib.resolve(bsn + ".jar"), classes);
		}
		check();

		// The class in the jar uses the copy in the same jar.
		assertEquals(Map.of("javax.annotation.PostConstruct", List.of("com.x.Service")), uses("api-gone", "blocks"));
		assertHas(findings("api-gone", "blocks").get(0), "`org.outside`");
	}

	@Test
	void anInternalPackageThatAnotherBundleProvidesNeedsNoOption() throws IOException {
		String internal = "package sun.security.x509; public class X500Name { }";
		String user = "package com.x; public class Cert { Object name = new sun.security.x509.X500Name(); }";
		library("org.copy", "Export-Package: sun.security.x509\n", List.of(), internal);
		project("com.x.imports", "Import-Package: sun.security.x509\n", List.of(internal), user);
		project("com.x.host", "", List.of(), internal);
		project("com.x.part", "Fragment-Host: com.x.host\n", List.of(internal), user);
		check();

		assertEquals(List.of(), findings("jdk-internal-blocked", "needs-change"));
	}

	@Test
	void anotherVersionOfABundleDoesNotHideAProblem() throws IOException {
		Path withCopy = TestClasses.compile(tmp.resolve("v1"), POST_CONSTRUCT, ANNOTATED);
		TestWorkspace.write(withCopy.resolve("META-INF/MANIFEST.MF"), manifest("org.two", ""));
		TestClasses.jar(lib.resolve("org.two_1.jar"), withCopy);
		Path withoutCopy = TestClasses.compile(tmp.resolve("v2"), ANNOTATED);
		TestWorkspace.write(withoutCopy.resolve("META-INF/MANIFEST.MF"), manifest("org.two", ""));
		Path second = TestClasses.jar(lib.resolve("org.two_2.jar"), withoutCopy);
		check();

		assertEquals(1, uses("api-gone", "blocks").size());
		assertHas(findings("api-gone", "blocks").get(0), "File: " + second);
	}

	@Test
	void aFragmentAndItsHostShareTheirClassesAndImports() throws IOException {
		project("com.x.host", "Import-Package: javax.annotation\n", List.of(), CLEAN);
		project("com.x.fragment", "Fragment-Host: com.x.host;bundle-version=\"1.0.0\"\n", List.of(BASE64_STUB), BASE64,
				ANNOTATED);
		project("com.x.stub", "Fragment-Host: com.x.host\n", List.of(), BASE64_STUB);
		library("jakarta.annotation-api", "Export-Package: javax.annotation\n", List.of(), POST_CONSTRUCT);
		check();

		assertEquals(List.of(), findings("api-gone", "blocks"));
		assertEquals(List.of(), findings("api-not-imported", "needs-change"));
		assertEquals(1, uses("api-provided", "information").size());
	}

	/** On Java 8 these classes also came from another bundle, because Java 8 did not have them. */
	@Test
	void classesThatJava8DidNotHaveAreNotAProblem() throws IOException {
		project("com.x.app", "", List.of("package javax.transaction; public class Synchronization { }"),
				"package com.x; public class Tx { javax.transaction.Synchronization s; }");
		check();

		assertEquals(List.of(), findings("api-gone", "blocks"));
	}

	@Test
	void internalsThatAreOnlyBlockedNeedAnOption() throws IOException {
		project("com.x.app", "", List.of("package sun.security.x509; public class X500Name { }",
				"package sun.misc; public class Unsafe { }"), "package com.x; public class Cert {"
						+ " Object name = new sun.security.x509.X500Name(); sun.misc.Unsafe works; }");
		check();

		assertEquals(Map.of("sun.security.x509.X500Name", List.of("com.x.Cert")),
				uses("jdk-internal-blocked", "needs-change"));
		assertHas(findings("jdk-internal-blocked", "needs-change").get(0),
				"`--add-exports java.base/sun.security.x509=ALL-UNNAMED`");
		assertEquals(List.of(), findings("api-gone", "blocks"));
	}

	/** Java 21 has the classes, but not these methods. javac can write the subclass as the owner of a method. */
	@Test
	void methodsThatJava21LacksOrRefusesAreFound() throws IOException {
		project("com.x.app", "", List.of(),
				"package com.x; public class Panel extends javax.swing.JPanel { boolean shown() {"
						+ " return getPeer() != null; } }",
				"package com.x; public class Worker extends Thread { public void destroy() { }"
						+ " void end(Thread other) { destroy(); other.stop(); other.getThreadGroup().suspend(); } }",
				"package netscape.javascript; public class JSException { public int lineno; int line() { return lineno; } }");
		check();

		assertEquals(Map.of("java.awt.Component.getPeer", List.of("com.x.Panel")), uses("api-gone", "blocks"));
		assertEquals(Map.of("java.lang.{Thread.stop, ThreadGroup.suspend}", List.of("com.x.Worker")), uses("api-refused", "needs-change"));
	}

	@Test
	void settingASecurityManagerNeedsAnOption() throws IOException {
		project("com.x.app", "", List.of(), "package com.x; public class Main { void start() {"
				+ " System.setSecurityManager(null); } }");
		project("com.x.log", "", List.of(), "package com.x; public class Caller extends SecurityManager { }",
				"package com.x; public class Reads { Object o = System.getSecurityManager(); }");
		check();

		assertEquals(Map.of("java.lang.System.setSecurityManager", List.of("com.x.Main")),
				uses("security-manager-set", "needs-change"));
		assertHas(findings("security-manager-set", "needs-change").get(0), "`-Djava.security.manager=allow`");
		assertHas(findings("security-manager-set", "needs-change").get(0), "With Equinox, this option needs version 3.16.300 or later");
		assertEquals(Map.of("com.x.log", List.of("com.x.Caller", "com.x.Reads")),
				uses("security-manager-used", "information"));
		assertHas(findings("security-manager-used", "information").get(0),
				"1 bundle uses `SecurityManager` in a way that needs no change.");
	}

	/** The option that a security manager needs on Java 21 stops an older Equinox from starting. */
	@Test
	void anEquinoxThatIsTooOldForASecurityManagerIsAWarning() throws IOException {
		String sets = "package com.x; public class Main { void start() { System.setSecurityManager(null); } }";
		project("com.x.app", "", List.of(), sets);
		check();

		List<String> found = findings("equinox-too-old-for-security-manager", "needs-change");
		assertEquals(1, found.size(), json().toString());
		assertHas(found.get(0), "`com.x.app`");
		assertHas(found.get(0), "Equinox 3.13.0 is too old for the option `-Djava.security.manager=allow`");
		assertHas(found.get(0), "3.16.300");
		assertHas(text(), found.get(0));

		Files.delete(lib.resolve("org.eclipse.osgi_3.13.0.jar"));
		equinox("3.16.300.v20210525-1715");
		check();
		assertEquals(List.of(), findings("equinox-too-old-for-security-manager", "needs-change"));
	}

	@Test
	void anOldEquinoxWithoutASecurityManagerIsNotAWarning() throws IOException {
		project("com.x.app", "", List.of(), "package com.x; public class Reads {"
				+ " Object o = System.getSecurityManager(); }");
		check();

		assertEquals(List.of(), findings("equinox-too-old-for-security-manager", "needs-change"));
	}

	@Test
	void requestsForTheJavaScriptEngineNeedAChange() throws IOException {
		String request = " { Object o = new javax.script.ScriptEngineManager().getEngineByName(";
		project("com.x.app", "", List.of(), "package com.x; public class Js" + request + "\"JavaScript\"); }",
				"package com.x; public class Any { Object get(String name) " + request + "name); return o; } }",
				"package com.x; public class Word { String s = \"js\"; }",
				"package com.x; public class All { Object o = new javax.script.ScriptEngineManager()"
						+ ".getEngineFactories(); }",
				"package com.x; public class Own extends javax.script.ScriptEngineManager { }",
				"package com.x; public class Groovy" + request + "\"groovy\"); }");
		check();

		assertEquals(Map.of("javax.script.ScriptEngineManager", List.of("com.x.Js")),
				uses("javascript-engine", "needs-change"));
		assertEquals(
				Map.of("javax.script.ScriptEngineManager",
						List.of("com.x.All", "com.x.Any", "com.x.Groovy", "com.x.Own")),
				uses("script-engine-unknown", "information"));
		assertHas(findings("script-engine-unknown", "information").get(0),
				"uses script engines, but the check found no name of the JavaScript engine in these classes.");
	}

	/** Logback 1.2 does this. A blocker for it would be a false alarm. */
	@Test
	void aClassThatHandlesAMissingApiIsForInformation() throws IOException {
		String body = " { String encode(byte[] b) { try { return new sun.misc.BASE64Encoder().encode(b); }"
				+ " catch (%s e) { return null; } } }";
		project("com.x.app", "", List.of(BASE64_STUB),
				"package com.x; public class Prepared" + body.formatted("NoClassDefFoundError"),
				"package com.x; public class NotPrepared" + body.formatted("IllegalStateException"),
				// This also catches the error for a missing native library.
				"package com.x; public class Native" + body.formatted("LinkageError"));
		check();

		assertEquals(Map.of("sun.misc.BASE64Encoder", List.of("com.x.Prepared")),
				uses("api-gone-handled", "information"));
		assertEquals(Map.of("sun.misc.BASE64Encoder", List.of("com.x.Native", "com.x.NotPrepared")),
				uses("api-gone", "blocks"));
	}

	@Test
	void theReportSaysWhatTheSearchCannotFind() throws IOException {
		check();

		List<Object> limits = Json.asList(json().get("cannotFind"));
		String section = text().split("## What the check cannot find\n")[1].split("\n## Findings\n")[0];
		assertEquals(limits.size(), section.lines().filter(line -> line.startsWith("- ")).count());
		assertHas(section, "loads by name");
		assertHas(section, "reflection");
		assertHas(section, "tools.jar");
		assertHas(section, "after the last build");
		assertHas(section, "versions of the packages");
		assertEquals(-1, text().split("## What the check cannot find")[0].indexOf("APIs that Java 21 lacks"));
	}

	/** A bundle with many classes would make the report too long to read. The JSON file has them all. */
	@Test
	void theTextFormShortensLongLists() throws IOException {
		project("com.x.app", "", List.of(), Stream.of("A", "B", "C", "D", "E", "F", "G")
				.map(name -> JAXB.replace("Reader", name)).toArray(String[]::new));
		check();

		assertHas(text(), "`com.x.D`, `com.x.E` and 2 more\n");
		assertEquals(7, uses("api-gone", "blocks").values().iterator().next().size());
	}
}
