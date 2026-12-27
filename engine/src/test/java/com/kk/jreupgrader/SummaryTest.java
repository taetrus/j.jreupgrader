package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.scan.TestJars;
import com.kk.pde2tycho.scan.TestWorkspace;

/** The summary that a developer can share. It has the results, but no private names. */
class SummaryTest extends ClassesFixture {

	static final String OLD = "Bundle-RequiredExecutionEnvironment: JavaSE-1.8\n";
	static final String CLEAN = ApiCheckTest.CLEAN;

	@Test
	void theSummaryHasTheSizeOfTheApplicationWithoutNames() throws IOException {
		Path app = project("com.x.app", OLD, List.of(), CLEAN);
		project("com.x.api", OLD, List.of(), CLEAN);
		project("com.x.own", "Bundle-RequiredExecutionEnvironment: XyzSE-1.8\n", List.of(), CLEAN);
		project("com.x.nl", "", List.of(), CLEAN);
		targetBundle("org.apache.old", "", List.of(), CLEAN);
		targetBundle("com.y.lib", "", List.of(), CLEAN);
		TestWorkspace.write(app.resolve("x.product"), "<product/>");
		check();

		assertHas(summary(), "\nApplication: PDE application\n");
		assertHas(summary(), "\nEquinox: 3.13.0\n");
		assertHas(summary(), "\nBundles of the application: 4 (JavaSE-1.8: 2, not declared: 1, other: 1)\n");
		assertHas(summary(), "\nTarget bundles: 3 (known public vendors: 2, other bundles: 1)\n");
		assertHas(summary(), "\nProjects that are not bundles: 1\n");
		assertHas(summary(), "\nWays to start: 1\n");
	}

	@Test
	void theSummaryStartsWithWhatTheDeveloperMustDo() throws IOException {
		check();
		assertTrue(summary().startsWith("Summary of the readiness check\n\nRead this file completely before you share it."),
				summary());
		assertHas(summary(), "\nThe check does not find each problem. The full report lists what is missing.\n");
		assertHas(out.toString(), "summary-to-share.txt. Read it completely before you share it.");
	}

	@Test
	void theFullReportStartsWithTheWarningThatItIsPrivate() throws IOException {
		check();
		assertTrue(text().startsWith("# Readiness report\n\n**This report is private.** "), text());
		assertHas(text().lines().limit(3).toList().toString(), "`summary-to-share.txt`");
		assertEquals("private", json().keySet().iterator().next());
		assertHas(Json.getString(json(), "private"), "This report is private.");
		assertHas(out.toString(), "readiness-report.json. They are private.");
	}

	@Test
	void eachKindOfFindingIsCounted() throws IOException {
		project("com.x.one", OLD, List.of(), CLEAN);
		Path two = project("com.x.two", "Bundle-RequiredExecutionEnvironment: JavaSE-1.7\n", List.of(), CLEAN);
		TestWorkspace.write(two.resolve("bin/com/x/Damaged.class"), "not a class");
		equinox("3.9.1");
		check();

		assertHas(summary(), "\nBlocks the upgrade (1)\n\n  equinox-too-old: 1 finding\n\nNeeds a change (");
		assertHas(summary(), "\n  execution-environment: 2 findings\n");
		assertHas(summary(), "\n  unreadable-classes: 1 finding\n");
	}

	/** Nobody permitted this kind, because it does not show a problem with Java 21. */
	@Test
	void aKindThatNobodyPermittedIsOnlyCounted() throws IOException {
		project("com.x.app", OLD, List.of(), CLEAN);
		ws.launch("Tests", launch("org.eclipse.pde.ui.JunitLaunchConfig", ""));
		check();

		assertEquals(1, findings("other-launch", "information").size());
		assertHas(summary(), "\nFor information (3)\n\n  no-classes: 1 finding\n  bundles-in-use-not-known: 1 finding\n"
				+ "  1 finding of other kinds, only in the full report\n");
		assertFalse(summary().contains("other-launch"), summary());
	}

	@Test
	void theApisThatTheApplicationUsesAreNamed() throws IOException {
		project("com.x.one", OLD, List.of(), ApiCheckTest.JAXB);
		project("com.x.two", OLD, List.of(ApiCheckTest.BASE64_STUB), ApiCheckTest.JAXB, ApiCheckTest.BASE64,
				ApiCheckTest.JAXB.replace("Reader", "Other"));
		check();

		assertHas(summary(), """

				  api-gone: 2 findings
				    In 2 bundles of the application:
				      javax.xml.bind (6 uses): JAXBContext, Unmarshaller
				      sun.misc (1 use): BASE64Encoder
				""");
	}

	/** The list of APIs has only the package, so the name of the class can be one that the application made. */
	@Test
	void aClassInABlockedPackageIsNotNamed() throws IOException {
		project("com.x.app", OLD, List.of("package sun.swing; public class Private { }"),
				"package com.x; class Look { Object o = new sun.swing.Private(); }");
		check();

		assertHas(findings("jdk-internal-blocked", "needs-change").get(0), "sun.swing");
		assertHas(text(), "sun.swing.Private");
		assertHas(summary(), """

				  jdk-internal-blocked: 1 finding
				    In 1 bundle of the application:
				      sun.swing (1 use)
				""");
	}

	/** A jar in the target platform that uses an API that is gone. */
	void old(String bsn, String version) throws IOException {
		Path classes = TestClasses.compile(tmp.resolve("classes-" + bsn + version), "8",
				List.of(ApiCheckTest.BASE64_STUB), ApiCheckTest.BASE64);
		TestWorkspace.write(classes.resolve("META-INF/MANIFEST.MF"),
				manifest(bsn, "").replace("Version: 1.0.0", "Version: " + version));
		TestClasses.jar(lib.resolve(bsn + "_" + version + ".jar"), classes);
	}

	@Test
	void onlyTargetBundlesOfPublicVendorsAreNamed() throws IOException {
		project("com.x.app", OLD, List.of(), ApiCheckTest.JAXB);
		old("org.apache.axis", "1.4.0.v201005080400");
		old("org.apache.axis", "1.4.1.private");
		old("javax", "2.0.0");
		old("com.y.lib", "1.0.0");
		old("com.y.lib", "2.0.0");
		old("org.apachecorp.lib", "1.0.0");
		check();

		assertHas(summary(), """

				  api-gone: 7 findings
				    In 1 bundle of the application:
				      javax.xml.bind (2 uses): JAXBContext, Unmarshaller
				    In 6 target bundles (javax 2.0.0, org.apache.axis 1.4.0, org.apache.axis 1.4.1,
				        3 other bundles):
				      sun.misc (6 uses): BASE64Encoder
				""");
	}

	/** The two groups show which APIs the application really needs. */
	@Test
	void theApisOfTargetBundlesThatAreNotInUseAreSeparate() throws IOException {
		targetBundle("org.apache.used", "", List.of(), ApiCheckTest.JAXB);
		old("org.apache.unused", "1.4.0.private");
		old("com.y.zqunusedqz", "1.0.0");
		ws.launch("zqlaunchqz", launch(CheckTest.OSGI,
				TargetBundlesInUseTest.bundles("selected_target_bundles", "org.eclipse.osgi", "org.apache.used")));
		check();

		assertHas(summary(), "\nTarget bundles: 4 (known public vendors: 3, other bundles: 1)\n"
				+ "Target bundles in use: 2, not in use: 2\n");
		assertHas(summary(), """

				Blocks the upgrade (1)

				  api-gone: 1 finding
				    In 1 target bundle (org.apache.used 1.0.0):
				      javax.xml.bind (2 uses): JAXBContext, Unmarshaller
				""");
		assertTrue(summary().endsWith("""

				Problems in target bundles that are not in use (2)

				  api-gone: 2 findings
				    In 2 target bundles (org.apache.unused 1.4.0, 1 other bundle):
				      sun.misc (2 uses): BASE64Encoder
				"""), summary());
		assertEquals(List.of(), Markers.linesWithMarkers(summary()));
	}

	/** The workspace can have a changed copy of a public bundle, or a private bundle with such a name. */
	@Test
	void aBundleOfTheApplicationIsNeverNamed() throws IOException {
		project("org.apache.own", OLD, List.of(), ApiCheckTest.JAXB);
		check();

		assertHas(summary(), "\n    In 1 bundle of the application:\n      javax.xml.bind (2 uses)");
		assertFalse(summary().contains("org.apache"), summary());
	}

	/** The target platform can have an exported copy of it. */
	@Test
	void aBundleOfTheApplicationInTheTargetPlatformIsNotNamed() throws IOException {
		project("org.apache.own", OLD, List.of(), CLEAN);
		old("org.apache.own", "1.0.0");
		check();

		assertHas(summary(), "\nTarget bundles: 2 (known public vendors: 1, other bundles: 1)\n");
		assertHas(summary(), "\n    In 1 target bundle (1 other bundle):\n      sun.misc (1 use)");
		assertFalse(summary().contains("org.apache"), summary());
	}

	@Test
	void eachVersionOfABundleCounts() throws IOException {
		old("org.apache.lib", "1.0.0.first");
		old("org.apache.lib", "1.0.0.second");
		old("org.apache.lib", "1.2.3private");
		check();

		assertHas(summary(), "\n    In 3 target bundles (org.apache.lib 1.0.0, org.apache.lib 1.0.0,\n"
				+ "        org.apache.lib unknown version):\n");
	}

	@Test
	void aLongListOfPackagesIsShortened() throws IOException {
		List<String> gone = Stream.of("CORBA", "CORBA.ORBPackage", "CORBA.TypeCodePackage", "CORBA.portable", "CORBA_2_3",
				"CORBA_2_3.portable", "CosNaming", "CosNaming.NamingContextExtPackage", "CosNaming.NamingContextPackage", "Dynamic",
				"DynamicAny", "DynamicAny.DynAnyFactoryPackage", "DynamicAny.DynAnyPackage", "IOP", "IOP.CodecFactoryPackage",
				"IOP.CodecPackage", "Messaging", "PortableInterceptor", "PortableInterceptor.ORBInitInfoPackage", "PortableServer",
				"SendingContext", "stub.java.rmi").map(name -> "org.omg." + name).toList();
		project("com.x.app", OLD + "Import-Package: " + String.join(", ", gone) + "\n", List.of(), CLEAN);
		check();

		assertEquals(20, summary().lines().filter(line -> line.startsWith("      org.omg.")).count(), summary());
		assertHas(summary(), " (1 use)\n      2 more\n");
	}

	void assertApi(String kind, String line) throws IOException {
		assertHas(summary(), "\n  " + kind + ": 1 finding\n    In 1 bundle of the application:\n      " + line + "\n");
	}

	@Test
	void theOtherProblemsWithApisAreNamed() throws IOException {
		project("com.x.app", OLD + "Import-Package: javax.xml.ws, com.x.missing\n", List.of(), """
				package com.x; class All {
					void all(Thread thread) throws Exception {
						thread.stop();
						System.setSecurityManager(null);
						new javax.script.ScriptEngineManager().getEngineByName("nashorn");
					}
				}""", """
				package com.x; class Other {
					Object engines = new javax.script.ScriptEngineManager();
					SecurityManager manager;
				}""");
		check();

		assertApi("import-gone", "javax.xml.ws (1 use)");
		assertApi("api-refused", "java.lang (1 use): Thread.stop");
		assertApi("security-manager-set", "java.lang (1 use): System.setSecurityManager");
		assertApi("javascript-engine", "javax.script (1 use): ScriptEngineManager");
		assertApi("script-engine-unknown", "javax.script (1 use): ScriptEngineManager");
		assertApi("security-manager-used", "java.lang (1 use): SecurityManager");
	}

	@Test
	void theCallsThatCanBehaveDifferentlyAreNamed() throws IOException {
		String calls = """
				package com.x; class Calls {
					byte[] text(String s) throws Exception {
						new java.io.FileReader(s).close();
						String.format("%d", 1);
						return (s.getBytes().length > 1 ? s : s + "x").getBytes();
					}
				}""";
		Path app = project("com.x.app", OLD, List.of(), calls);
		TestClasses.jar(app.resolve("lib/old.jar"), TestClasses.compile(tmp.resolve("classes-old"), calls));
		TestWorkspace.write(app.resolve("META-INF/MANIFEST.MF"), manifest("com.x.app", OLD + "Bundle-ClassPath: ., lib/old.jar\n"));
		targetBundle("org.apache.lib", "", List.of(), calls);
		check();

		assertHas(summary(), """

				  default-charset: 2 findings
				    In 1 bundle of the application:
				      java.lang (2 uses): String.getBytes
				      java.io (1 use): new FileReader
				    In 1 target bundle (org.apache.lib 1.0.0) and 1 jar inside bundles of the application:
				      java.lang (4 uses): String.getBytes
				      java.io (2 uses): new FileReader
				  locale-data: 2 findings
				    In 1 bundle of the application:
				      java.lang (1 use): String.format
				    In 1 target bundle (org.apache.lib 1.0.0) and 1 jar inside bundles of the application:
				      java.lang (2 uses): String.format
				""");
	}

	/** Such a jar is not a target bundle. */
	@Test
	void theCallsInJarsOfTheApplicationAreCountedWithoutATargetBundle() throws IOException {
		for (String bundle : List.of("com.x.one", "com.x.two")) {
			Path app = project(bundle, OLD + "Bundle-ClassPath: ., lib/old.jar\n", List.of(), CLEAN);
			TestClasses.jar(app.resolve("lib/old.jar"),
					TestClasses.compile(tmp.resolve("classes-" + bundle), BehaviourCheckTest.TWO_CALLS));
		}
		check();

		assertHas(summary(), """

				  default-charset: 1 finding
				    In 2 jars inside bundles of the application:
				      java.lang (4 uses): String.getBytes
				""");
		assertFalse(summary().contains("old.jar"), summary());
	}

	@Test
	void jvmOptionsAreNamedWithoutTheirValues() throws IOException {
		Path app = project("com.x.app", OLD, List.of(), CLEAN);
		TestWorkspace.write(app.resolve("run.sh"), "java -XX:MaxPermSize=64m -Djava.ext.dirs=/opt/private -Dcom.x.secret=1 -jar a.jar\n"
				+ "java -XX:MaxPermSize=128m -XX:+PrintGCDetails -XX:PrivateOption=1 -jar b.jar\n");
		TestWorkspace.write(app.resolve("run.bat"), "java -XX:MaxPermSize=64m -jar a.jar\r\n");
		check();

		assertHas(summary(), """

				  jvm-option-refused: 2 findings
				    -XX:MaxPermSize (3 uses)
				    -Djava.ext.dirs (1 use)
				""");
		assertHas(summary(), "\n  jvm-option-warning: 1 finding\n    -XX:+PrintGCDetails (1 use)\n");
	}

	@Test
	void aFindingForSeveralItemsHasTheirNumber() throws IOException {
		Path app = project("com.x.app", OLD, List.of(), CLEAN);
		for (String name : List.of("A", "B")) {
			SourceCheckTest.source(app, "src/com/x/" + name + ".java", "// \u00fc", StandardCharsets.ISO_8859_1);
		}
		targetPlatform(TargetFixture.mavenLocation("none", TargetFixture.dependency("com.y", "one", "1.0.0", ""),
				TargetFixture.dependency("org.apache", "two", "1.0.0", ""), TargetFixture.dependency("com.y", "three", "1.0.0", "")));
		check();

		assertHas(summary(), "\n  target-bundles-missing: 1 finding, 3 bundles\n");
		assertHas(summary(), "\n  source-needs-encoding: 1 finding, 2 files\n");
		assertHas(summary(), "\n  source-encoding-not-set: 1 finding, 1 project\n");
	}

	/** The number shows how many scripts the developer must change. */
	@Test
	void theLauncherScriptsAreCounted() throws IOException {
		check();
		assertHas(summary(), "\nWays to start: 0\nLauncher scripts: 0\n");

		Path app = project("com.x.app", OLD, List.of(), CLEAN);
		TestWorkspace.write(app.resolve("zqrunqz.sh"), "java -version\njava -jar org.eclipse.osgi.jar\n");
		TestWorkspace.write(app.resolve("zqrunqz.bat"), "java -jar %ZQJARQZ%\n");
		TestWorkspace.write(app.resolve("other.sh"), "./zqappqz\n");
		check();
		assertHas(summary(), "\nWays to start: 0\nLauncher scripts: 3 (exactly one java command that starts Equinox: 1)\n");
		assertEquals(List.of(), Markers.linesWithMarkers(summary()));
	}

	/** The number shows that a blocker can come from a copy, or that a new file is not in git yet. */
	@Test
	void theFoldersWithStartFilesOutsideGitAreCounted() throws IOException {
		Path app = project("com.x.app", OLD, List.of(), CLEAN);
		repository(app, ".");
		for (String file : List.of("runtime/run.sh", "runtime/copy/run.sh", "install/run.sh")) {
			TestWorkspace.write(app.resolve(file), "java -jar a.jar\n");
		}
		TestWorkspace.write(project("com.x.other", OLD, List.of(), CLEAN).resolve("run.sh"), "java -jar a.jar\n");
		check();

		assertHas(summary(), "\n  start-files-not-read: 1 finding, 2 folders\n");
		assertHas(summary(), "\n  start-files-without-git: 1 finding, 1 folder\n");
	}

	/** The developer must read all of it before sharing it. */
	@Test
	void longListsStartWithTheMostUsedNamesAndAreShortened() throws IOException {
		StringBuilder classes = new StringBuilder("package com.x; class Many { Object[] all = {");
		for (String name : List.of("XmlValue", "XmlType", "XmlTransient", "XmlSchema", "XmlRootElement", "XmlRegistry", "XmlMixed",
				"XmlList", "XmlIDREF", "XmlID")) {
			classes.append("javax.xml.bind.annotation.").append(name).append(".class, ");
		}
		project("com.x.app", OLD, List.of(), classes + "}; }",
				"package com.x; class Other { Object value = javax.xml.bind.annotation.XmlValue.class; }");
		for (int i = 10; i < 22; i++) {
			old("org.apache.lib" + i, "1.0.0");
		}
		old("com.y.lib", "1.0.0");
		targetBundle("org.osgi.two", "", List.of(ApiCheckTest.BASE64_STUB), ApiCheckTest.BASE64,
				ApiCheckTest.BASE64.replace("Codec", "Second"));
		check();

		String text = summary().replaceAll("\\s+", " ");
		assertHas(text, " In 1 bundle of the application: javax.xml.bind.annotation (11 uses): XmlValue, XmlID, XmlIDREF, XmlList,"
				+ " XmlMixed, XmlRegistry, XmlRootElement, XmlSchema, 2 more ");
		assertHas(text, " In 14 target bundles (org.osgi.two 1.0.0, org.apache.lib10 1.0.0, org.apache.lib11 1.0.0,"
				+ " org.apache.lib12 1.0.0, org.apache.lib13 1.0.0, org.apache.lib14 1.0.0, org.apache.lib15 1.0.0,"
				+ " org.apache.lib16 1.0.0, 5 more of public vendors, 1 other bundle): sun.misc (15 uses): BASE64Encoder ");
		assertEquals(List.of(), summary().lines().filter(line -> line.length() > 100).toList());
		assertHas(summary(), ",\n        org.apache.lib12 1.0.0, org.apache.lib13 1.0.0,");
		assertHas(summary(), ",\n        org.apache.lib15 1.0.0, org.apache.lib16 1.0.0,");
	}

	@Test
	void noPrivateNameOfATargetBundleThatIsNotInUseIsInTheSummary() throws IOException {
		Markers m = new Markers();
		Path site = tmp.resolve("site");
		String p2Bundle = "com." + m.in("P2Bundle");
		TestWorkspace.write(site.resolve("content.xml"),
				P2TargetPlatformTest.metadata(P2TargetPlatformTest.p2Bundle(p2Bundle, "1.0.0." + m.in("P2Version"), "com.y")));
		targetPlatform("<location path=\"${project_loc:/com.x.target}/lib\" type=\"Directory\"/>"
				+ P2TargetPlatformTest.p2Location(site.toUri().toString(), p2Bundle, "0.0.0"));
		TestJars.bundle(lib.resolve("old.jar"), "org.eclipse.osgi", "3.9.1." + m.in("EquinoxVersion"));
		TestJars.bundle(lib.resolve("other.jar"), "org.eclipse.osgi", m.in("OtherEquinoxVersion"));
		old("com." + m.in("TargetBundle"), "1.0.0." + m.in("TargetBundleVersion"));
		targetBundle("com." + m.in("Provider"), "Export-Package: javax.activation\n", List.of(),
				"package javax.activation; public interface DataSource { }");
		targetBundle("com." + m.in("Calls"), "", List.of(), BehaviourCheckTest.TWO_CALLS,
				"package com." + m.in("Package") + "; class " + m.in("Class") + " { SecurityManager manager; }");
		project("com.x.app", OLD + "Import-Package: javax.activation\n", List.of(), CLEAN);
		ws.launch(m.hidden("Launch"), launch(CheckTest.OSGI,
				TargetBundlesInUseTest.bundles("selected_target_bundles", "org.eclipse.osgi*3.13.0")));
		check();

		assertEquals(List.of(), m.missingIn(json().toString()));
		assertEquals(List.of(), Markers.linesWithMarkers(summary()));
		String notInUse = summary().substring(summary().indexOf("Problems in target bundles that are not in use"));
		for (String id : List.of("equinox-too-old", "equinox-version-unreadable", "api-gone", "target-bundles-missing",
				"security-manager-used", "default-charset", "no-classes")) {
			assertHas(notInUse, "\n  " + id + ": 1 finding");
		}
	}

	@Test
	void noPrivateNameOfAPdeApplicationIsInTheSummary() throws IOException {
		Markers m = new Markers();
		Path home = tmp.resolve(m.in("User"));
		System.setProperty("user.home", home.toString());
		TestWorkspace.write(home.resolve(".m2/settings.xml"), "<settings><localRepository>" + home.resolve(m.in("Repository"))
				+ "</localRepository></settings>");
		ws = new TestWorkspace(Files.createDirectories(tmp.resolve(m.in("Folder"))));
		Path site = tmp.resolve(m.hidden("Site"));
		TestWorkspace.write(site.resolve("content.xml"), P2TargetPlatformTest.metadata(
				P2TargetPlatformTest.feature("com." + m.hidden("P2Feature"), "1.0.0",
						P2TargetPlatformTest.exactly("com." + m.in("P2Bundle"), "1.0.0." + m.in("P2Version")),
						P2TargetPlatformTest.exactly("com." + m.hidden("P2Missing"), "1.0.0")),
				P2TargetPlatformTest.p2Bundle("com." + m.in("P2Bundle"), "1.0.0." + m.in("P2Version"), "com." + m.hidden("P2Package"))));
		lib = targetPlatform("<location path=\"${project_loc:/com.x.target}/lib\" type=\"Directory\"/>"
				+ TargetFixture.mavenLocation("none", TargetFixture.dependency("com." + m.in("Group"), m.in("Artifact"),
						"1.0.0-" + m.in("MavenVersion"), ""))
				+ P2TargetPlatformTest.p2Location("http://" + m.in("Host") + "/site", m.hidden("Unit"), "1.0.0")
				+ P2TargetPlatformTest.p2Location(site.toUri().toString(), "com." + m.hidden("P2Feature"), "1.0.0")
				+ "<location type=\"" + m.in("LocationType") + "\"/>").resolve("lib");
		TestJars.bundle(lib.resolve("osgi.jar"), "org.eclipse.osgi", "3.9.1." + m.in("EquinoxVersion"));
		TestJars.bundle(lib.resolve("osgi2.jar"), "org.eclipse.osgi", m.in("OtherEquinoxVersion"));

		String code = "package com." + m.in("Package") + "; class " + m.in("Class") + """
				 {
					void all(Thread thread, String name) throws Exception {
						javax.xml.bind.JAXBContext.newInstance(name);
						name = javax.activation.DataSource.class.getName();
						new sun.swing.%s();
						new java.io.FileReader(name);
						String.format("%%d", 1);
						thread.stop();
						System.setSecurityManager(null);
						new javax.script.ScriptEngineManager().getEngineByName("nashorn");
					}
				}""".formatted(m.in("Internal"));
		List<String> stubs = List.of("package sun.swing; public class " + m.in("Internal") + " { }");
		Path app = ws.project(m.in("Project"), m.in("ProjectFolder"));
		TestWorkspace.write(app.resolve("META-INF/MANIFEST.MF"), "Bundle-SymbolicName: com." + m.in("Bundle")
				+ "\nBundle-Version: 1.0.0." + m.in("Version") + "\nBundle-RequiredExecutionEnvironment: " + m.in("Environment")
				+ "\nImport-Package: javax.xml.ws, com." + m.hidden("Import") + "\nBundle-ClassPath: ., lib/" + m.in("Jar") + ".jar\n");
		TestWorkspace.write(app.resolve(".classpath"), "<classpath><classpathentry kind=\"src\" path=\"src\"/>"
				+ "<classpathentry kind=\"output\" path=\"bin\"/></classpath>");
		TestClasses.compile(app.resolve("bin"), "8", stubs, code);
		TestClasses.jar(app.resolve("lib/" + m.in("Jar") + ".jar"), app.resolve("bin"));
		TestWorkspace.write(app.resolve("bin/" + m.in("DamagedClass") + ".class"), m.hidden("Text"));
		SourceCheckTest.source(app, "src/" + m.in("Source") + ".java", "// \u00fc" + m.hidden("Comment"), StandardCharsets.ISO_8859_1);
		SourceCheckTest.source(app, "src/a/" + m.in("SourceWithEncoding") + ".java", "// \u00fc", StandardCharsets.ISO_8859_1);
		TestWorkspace.write(app.resolve(".settings/org.eclipse.core.resources.prefs"),
				"encoding//src/a=" + m.in("Encoding") + "\n");

		TestWorkspace.write(app.resolve(m.in("Script") + ".sh"), "java -XX:MaxPermSize=" + m.hidden("Value")
				+ " -Djava.ext.dirs=/" + m.hidden("Path") + " -D" + m.hidden("Property") + "=1 -XX:+" + m.hidden("Option")
				+ " -XX:+PrintGCDetails -jar " + m.hidden("Jar") + ".jar");
		TestWorkspace.write(app.resolve(m.in("Launcher") + ".ini"), "-vmargs\n-XX:MaxPermSize=" + m.hidden("Value") + "\n");
		TestWorkspace.write(app.resolve(m.in("Product") + ".product"), "<product/>");
		TestWorkspace.write(app.resolve(m.in("DamagedProduct") + ".product"), "<product " + m.in("Xml") + "/>");
		Path damaged = ws.project(m.hidden("ProjectInGit"), m.in("DamagedRepository"));
		TestWorkspace.write(damaged.resolve("run.sh"), "java -jar a.jar");
		repository(damaged, ".");
		TestWorkspace.write(damaged.resolve(".git/config"), m.hidden("GitConfig") + "[");
		ws.launch(m.in("Launch"), launch(CheckTest.OSGI, "<stringAttribute key=\"org.eclipse.jdt.launching.VM_ARGUMENTS\""
				+ " value=\"-XX:PermSize=" + m.hidden("Value") + "\"/>"));
		ws.launch(m.in("OtherLaunch"), launch("com." + m.in("LaunchType"), ""));
		ws.launch(m.in("DamagedLaunch"), "<" + m.hidden("Text"));

		Path copy = project("org.apache." + m.in("CopyOfPublicBundle"), OLD, List.of(), ApiCheckTest.JAXB);
		old("org.apache." + m.in("CopyOfPublicBundle"), "2.0.0");
		TestWorkspace.write(copy.resolve("build.properties"), "javacDefaultEncoding.. = " + m.in("BuildEncoding") + "\n");
		SourceCheckTest.source(copy, "src/A.java", "// \u00fc", StandardCharsets.ISO_8859_1);
		TestWorkspace.write(ws.project(m.in("DamagedProject"), "damaged").resolve("META-INF/MANIFEST.MF"), m.hidden("Text"));

		old("com." + m.in("TargetBundle"), "1.0.0." + m.in("TargetBundleVersion"));
		old("org.apache.lib", "1.0.0." + m.in("PublicVersion"));
		targetBundle("com." + m.in("Provider"), "Export-Package: javax.activation\n", List.of(),
				"package javax.activation; public interface DataSource { }");
		Path outer = Files.createDirectories(tmp.resolve("outer"));
		TestWorkspace.write(outer.resolve("META-INF/MANIFEST.MF"), manifest("com." + m.in("OuterBundle"),
				"Fragment-Host: com." + m.hidden("Host") + "\nRequire-Bundle: com." + m.hidden("Required") + "\n"));
		Files.createDirectories(outer.resolve("lib"));
		Files.copy(lib.resolve("org.apache.lib_1.0.0." + m.in("PublicVersion") + ".jar"),
				outer.resolve("lib/" + m.in("InnerJar") + ".jar"));
		TestClasses.jar(lib.resolve("outer.jar"), outer);
		targetBundle("com." + m.in("OtherTargetBundle"), "Import-Package: javax.activation\n", List.of(), "package com." + m.in("OtherPackage")
				+ """
						; class Other {
							Object provided = javax.activation.DataSource.class;
							Object engines = new javax.script.ScriptEngineManager();
							SecurityManager manager;
						}""", "package com.x; " + """
						class Handled {
							Object find() {
								try {
									return javax.xml.bind.JAXBContext.class;
								} catch (NoClassDefFoundError e) {
									return null;
								}
							}
						}""");
		TestWorkspace.write(lib.resolve(m.in("DamagedJar") + ".jar"), m.hidden("Text"));
		check();

		assertEquals(List.of(), m.missingIn(json().toString()));
		assertEquals(List.of(), Markers.linesWithMarkers(summary()));
		assertFalse(summary().contains(tmp.toString()), summary());
		assertHas(summary(), "(org.apache.lib 1.0.0, 3 other bundles):");
	}
}
