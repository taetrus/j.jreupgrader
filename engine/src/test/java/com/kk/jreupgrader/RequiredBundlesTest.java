package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.scan.TestJars;
import com.kk.pde2tycho.scan.TestWorkspace;

/** Which target bundles are in use because a product or a launch configuration needs them, and does not name them. */
class RequiredBundlesTest extends ClassesFixture {

	/** The plug-ins or features of a product. An entry is for example "org.lib" or "org.lib 1.0.0". */
	static String entries(String tag, String... entries) {
		return Stream.of(entries).map(entry -> entry.split(" "))
				.map(entry -> "<" + tag + " id=\"" + entry[0] + "\""
						+ (entry.length == 1 ? "" : " version=\"" + entry[1] + "\"") + "/>")
				.collect(Collectors.joining("", "<" + tag + "s>", "</" + tag + "s>"));
	}

	/** The application gets a product file with this content. */
	Path product(String attributes, String... content) throws IOException {
		Path file = ws.project("com.x.product", "com.x.product").resolve("app.product");
		TestWorkspace.write(file, "<product uid=\"app\" " + attributes + ">" + String.join("", content) + "</product>");
		return file;
	}

	/** A target bundle without classes. */
	void target(String bsn, String... headers) throws IOException {
		targetBundle(bsn, headers.length == 0 ? "" : String.join("\n", headers) + "\n", List.of(), ApiCheckTest.CLEAN);
	}

	/** Runs the check and expects that only these target bundles are not in use. */
	void assertNotInUse(String... bsns) throws IOException {
		check();
		assertEquals(List.of(), findings("bundles-in-use-not-known", "information"));
		assertEquals(List.of(bsns), Json.asList(json().get("targetBundles")).stream()
				.filter(b -> Json.get(b, "inUse").equals(false)).map(b -> Json.getString(b, "name")).sorted().toList());
	}

	/** The product does not name the bundle that a plug-in needs, but Tycho adds it. */
	@Test
	void theBundlesThatThePlugInsOfAProductNeedAreInUse() throws IOException {
		project("com.x.app", "Import-Package: org.needed.api\n", List.of(), ApiCheckTest.CLEAN);
		target("org.listed", "Require-Bundle: org.required");
		target("org.required");
		targetBundle("org.needed", "Export-Package: org.needed.api\n", List.of(), ApiCheckTest.JAXB);
		targetBundle("org.unused", "", List.of(), ApiCheckTest.JAXB);
		product("type=\"bundles\"", entries("plugin", "com.x.app", "org.listed"));
		assertNotInUse("org.unused");
		assertHas(findings("api-gone", "blocks").get(0), "Target bundle `org.needed` 1.0.0 uses APIs");
		assertHas(out.toString(), " Findings: 1 block(s) the upgrade, ");
	}

	/** The check does not know which of them p2 takes. */
	@Test
	void eachBundleThatCanGiveAPackageIsInUse() throws IOException {
		target("org.first", "Export-Package: org.api;version=\"1.0.0\"");
		target("org.second", "Export-Package: org.api;version=\"1.9.0\"");
		target("org.old", "Export-Package: org.api;version=\"0.9.0\"");
		target("org.next", "Export-Package: org.api;version=\"2.0.0\"");
		targetBundles("org.lib", "1.0.0", "1.1.0", "3.0.0");
		target("org.listed", "Import-Package: org.api;version=\"[1.0, 2.0)\",java.util,javax.swing,javax.xml.bind",
				"Require-Bundle: org.lib;bundle-version=\"[1.0.0,2.0.0)\"");
		product("", entries("plugin", "org.listed"));
		assertNotInUse("org.lib", "org.next", "org.old");
	}

	void targetBundles(String bsn, String... versions) throws IOException {
		for (String version : versions) {
			TestJars.bundle(lib.resolve(bsn + "_" + version + ".jar"), bsn, version);
		}
	}

	/** p2 adds a bundle for an optional requirement only if the manifest asks for this. */
	@Test
	void anOptionalRequirementAddsNoBundleToAProduct() throws IOException {
		target("org.optional", "Export-Package: org.optional.api");
		target("org.greedy", "Export-Package: org.greedy.api");
		target("org.listed", "Import-Package: org.optional.api;resolution:=optional,"
				+ "org.greedy.api;resolution:=optional;x-installation:=greedy,org.gone;resolution:=optional",
				"Require-Bundle: org.optional;resolution:=optional", "DynamicImport-Package: *");
		product("", entries("plugin", "org.listed"));
		assertNotInUse("org.optional");
	}

	/** A fragment needs its host, but a host does not need its fragments. */
	@Test
	void theHostOfAFragmentIsInUse() throws IOException {
		target("org.host");
		target("org.fragment", "Fragment-Host: org.host;bundle-version=\"1.0.0\"");
		target("org.other.fragment", "Fragment-Host: org.host");
		target("org.extension", "Fragment-Host: system.bundle;extension:=framework");
		product("", entries("plugin", "org.fragment", "org.extension"));
		assertNotInUse("org.other.fragment");
	}

	/** For example, a bundle with Declarative Services needs a bundle that starts them. bnd writes these headers. */
	@Test
	void theBundlesWithARequiredCapabilityAreInUse() throws IOException {
		target("org.scr", "Provide-Capability: osgi.extender;osgi.extender=\"osgi.component\";version:Version=\"1.4\"");
		target("org.http", "Provide-Capability: osgi.extender;osgi.extender=\"osgi.http\"");
		target("org.service", "Provide-Capability: osgi.service;objectClass:List<String>=\"org.a.Log,org.b.Log\";uses:=\"org.b\"");
		target("org.other.service", "Provide-Capability: osgi.service;objectClass:List<String>=\"org.c.Log\"");
		target("org.db", "Provide-Capability: org.db;name=\"derby\"");
		target("org.listed", "Require-Capability: osgi.extender;filter:=\"(&(osgi.extender=osgi.component)(version>=1.3)"
				+ "(!(version>=2.0)))\",osgi.ee;filter:=\"(&(osgi.ee=JavaSE)(version=1.8))\",osgi.service;effective:=active;"
				+ "filter:=\"(objectClass=org.b.Log)\",org.db;filter:=\"(name=d*)\"");
		product("", entries("plugin", "org.listed"));
		assertNotInUse("org.http", "org.other.service");
	}

	/** Tycho adds a bundle that has only a start level. The other fragments of the launcher are for other systems. */
	@Test
	void whatAProductNeedsToStartIsInUse() throws IOException {
		target("org.started", "Require-Bundle: org.required");
		target("org.required");
		target("org.eclipse.equinox.launcher");
		target("org.eclipse.equinox.launcher.win32.win32.x86_64", "Fragment-Host: org.eclipse.equinox.launcher");
		target("org.unused");
		product("", entries("plugin", "org.eclipse.osgi"), "<configurations><plugin id=\"org.started\" startLevel=\"2\"/>"
				+ "<plugin id=\"org.gone\" startLevel=\"2\"/></configurations>");
		assertNotInUse("org.unused");
	}

	/** This is the same as for a launch configuration. A version with "qualifier" is for each build. */
	@Test
	void aProductCanNameAVersion() throws IOException {
		targetBundles("org.named", "1.0.0", "2.0.0");
		targetBundles("org.each", "1.0.0", "2.0.0");
		targetBundles("org.qualifier", "1.0.0.v1", "2.0.0.v1");
		product("", entries("plugin", "org.named 2.0.0", "org.each 0.0.0", "org.qualifier 1.0.0.qualifier"));
		assertNotInUse("org.named");
	}

	static String feature(String id, String... content) {
		return "<feature id=\"" + id + "\" version=\"1.0.0.qualifier\">" + String.join("", content) + "</feature>";
	}

	/** A feature project of the application. */
	void featureProject(String id, String... content) throws IOException {
		TestWorkspace.write(ws.project(id, id).resolve("feature.xml"), feature(id, content));
	}

	/** A feature in the folder of the target platform. */
	void targetFeature(String id, String... content) throws IOException {
		TestWorkspace.write(lib.resolve("features/" + id + "_1.0.0/feature.xml"), feature(id, content));
	}

	static String plugin(String id, String version, String more) {
		return "<plugin id=\"" + id + "\" version=\"" + version + "\" " + more + "/>";
	}

	@Test
	void theBundlesOfTheFeaturesOfAProductAreInUse() throws IOException {
		project("com.x.app", "Import-Package: org.needed.api\n", List.of(), ApiCheckTest.CLEAN);
		featureProject("com.x.feature", plugin("com.x.app", "1.0.0.qualifier", ""),
				"<includes id=\"org.nested\" version=\"0.0.0\"/>");
		targetFeature("org.nested", plugin("org.nested.lib", "1.0.0", ""),
				"<requires><import plugin=\"org.imported\" version=\"1.0.0\" match=\"compatible\"/>"
						+ "<import feature=\"org.packed\"/></requires>");
		TestClasses.jar(lib.resolve("features/org.packed_1.0.0.jar"),
				write("packed", "feature.xml", feature("org.packed", plugin("org.packed.lib", "0.0.0", ""))));
		targetFeature("org.unused.feature", plugin("org.unused", "0.0.0", ""));
		target("org.needed", "Export-Package: org.needed.api");
		target("org.nested.lib", "Require-Bundle: org.required");
		for (String bsn : List.of("org.required", "org.imported", "org.packed.lib", "org.unused")) {
			target(bsn);
		}
		product("type=\"features\"", entries("feature", "com.x.feature"), entries("plugin", "org.unused"));
		assertNotInUse("org.unused");
	}

	/** Writes a file in a new folder. Returns the folder. */
	Path write(String folder, String file, String content) throws IOException {
		TestWorkspace.write(tmp.resolve(folder).resolve(file), content);
		return tmp.resolve(folder);
	}

	/** p2 decides this from the type, and in an old product file from "useFeatures". */
	@Test
	void theTypeOfAProductDecidesIfItsPlugInsOrItsFeaturesAreInUse() throws IOException {
		target("org.plugin");
		target("org.in.feature");
		targetFeature("org.feature", plugin("org.in.feature", "0.0.0", ""));
		String content = entries("plugin", "org.plugin") + entries("feature", "org.feature");
		for (String bundles : List.of("", "type=\"bundles\" useFeatures=\"true\"", "useFeatures=\"false\"")) {
			product(bundles, content);
			assertNotInUse("org.in.feature");
		}
		for (String features : List.of("type=\"FEATURES\"", "useFeatures=\"true\"")) {
			product(features, content);
			assertNotInUse("org.plugin");
		}
		product("type=\"mixed\"", content);
		assertNotInUse();
	}

	/** A feature can have bundles for systems that the target platform does not have. */
	@Test
	void aFeatureCanHaveOptionalPartsAndPartsForOtherSystems() throws IOException {
		target("org.mac");
		target("org.linux");
		target("org.unused");
		targetFeature("org.feature", plugin("org.mac", "0.0.0", "os=\"macosx\" ws=\"cocoa\" arch=\"x86_64,aarch64\""),
				plugin("org.linux", "0.0.0", "os=\"linux\""), plugin("org.gone.linux", "0.0.0", "os=\"linux\""),
				"<includes id=\"org.gone\" version=\"0.0.0\" optional=\"true\"/>",
				"<includes id=\"org.gone.linux\" version=\"0.0.0\" os=\"linux\"/>");
		product("type=\"features\"", entries("feature", "org.feature"));
		assertNotInUse("org.unused");
	}

	/** Expects that all target bundles are in use, because the check does not know the bundles of the product. */
	void assertNotKnown(Path product, String reason) throws IOException {
		check();
		assertEquals(List.of("The check does not know which target bundles `" + product + "` contains, because " + reason
				+ ". So all target bundles are in use."), findings("bundles-in-use-not-known", "information"));
		assertEquals(List.of(), Json.asList(json().get("targetBundles")).stream()
				.filter(b -> Json.get(b, "inUse").equals(false)).toList());
	}

	@Test
	void allTargetBundlesAreInUseIfAPartOfAProductIsNotFound() throws IOException {
		target("org.unused");
		assertNotKnown(product("includeJRE=\"true\"", entries("plugin", "org.eclipse.osgi")),
				"it includes a Java runtime, which can be in the target platform");
		assertNotKnown(product("type=\"mixed\"", entries("plugin", "org.gone", "org.unused"), entries("feature", "org.also.gone")),
				"the check does not find its bundle `org.gone`, its feature `org.also.gone`");
		assertNotKnown(product("type=\"features\"", entries("feature", "org.gone")),
				"the check does not find its feature `org.gone`");

		target("org.listed", "Require-Bundle: org.gone;bundle-version=\"[1.0,2.0)\"", "Import-Package: org.gone.api,java.util");
		assertNotKnown(product("", entries("plugin", "org.listed")),
				"the check does not find what it needs: org.gone [1.0,2.0), the package org.gone.api");
		target("org.listed", "Require-Capability: osgi.service;filter:=\"(objectClass=org.gone.Log)\";effective:=active,"
				+ "org.gone.db;filter:=\"(|(name=a)(name=b))\",osgi.ee;filter:=\"(osgi.ee=JavaSE)\"");
		assertNotKnown(product("", entries("plugin", "org.listed")),
				"the check does not find what it needs: the capability osgi.service org.gone.Log, the capability org.gone.db");

		targetFeature("org.feature", plugin("org.gone", "1.0.0", ""), "<includes id=\"org.gone\" version=\"0.0.0\"/>");
		assertNotKnown(product("type=\"features\"", entries("feature", "org.feature")),
				"the check does not find what it needs: org.gone 1.0.0, org.gone.feature.group");
	}

	static final String FOLDER = "<location path=\"${project_loc:/com.x.target}/lib\" type=\"Directory\"/>";

	/** An artifact in the local Maven repository. Returns its location in a target file. */
	String maven(String artifactId, String file, String content) throws IOException {
		Path jar = tmp.resolve("home/.m2/repository/com/y").resolve(artifactId).resolve("1.0.0/" + artifactId + "-1.0.0.jar");
		if (file != null) {
			TestClasses.jar(jar, write(artifactId, file, content));
		}
		return TargetFixture.mavenLocation("none", TargetFixture.dependency("com.y", artifactId, "1.0.0", ""));
	}

	/** The problem of the first real application: a plug-in needs a version that is not the first one in the location. */
	@Test
	void aMavenLocationCanHaveSeveralVersionsOfAnArtifact() throws IOException {
		Path folder = tmp.resolve("home/.m2/repository/com/y/lib");
		for (String version : List.of("1.0.0", "2.0.0", "3.0.0")) {
			TestJars.bundle(folder.resolve(version + "/lib-" + version + ".jar"), "org.lib", version);
		}
		target("org.listed", "Require-Bundle: org.lib;bundle-version=\"[2.0.0,3.0.0)\"");
		targetPlatform(FOLDER + TargetFixture.mavenLocation("none", TargetFixture.dependency("com.y", "lib", "1.0.0", ""),
				TargetFixture.dependency("com.y", "lib", "2.0.0", ""), TargetFixture.dependency("com.y", "lib", "3.0.0", "")));
		product("", entries("plugin", "org.listed"));
		assertNotInUse("org.lib", "org.lib");
	}

	/** The metadata of p2 has the content of a feature, also if the feature itself is not on this computer. */
	@Test
	void aFeatureCanComeFromAP2SiteOrFromMaven() throws IOException {
		Path site = tmp.resolve("site");
		TestWorkspace.write(site.resolve("content.xml"), P2TargetPlatformTest.metadata(
				P2TargetPlatformTest.feature("org.p2.feature.group", "1.0.0", unit("org.nested.feature.group"), unit("org.in.p2.source")),
				P2TargetPlatformTest.p2Bundle("org.in.p2.source", "1.0.0", "").replace("</provides>",
						"<provided namespace='org.eclipse.equinox.p2.eclipse.type' name='source' version='1.0.0'/></provides>"),
				P2TargetPlatformTest.feature("org.nested.feature.group", "1.0.0", unit("org.in.p2")),
				P2TargetPlatformTest.feature("org.other.feature.group", "1.0.0", unit("org.unused")),
				P2TargetPlatformTest.p2Bundle("org.in.p2", "1.0.0", ""), P2TargetPlatformTest.p2Bundle("org.unused", "1.0.0", "")));
		for (String bsn : List.of("org.in.p2", "org.unused")) {
			TestJars.bundle(site.resolve("plugins/" + bsn + "_1.0.0.jar"), bsn, "1.0.0");
		}
		target("org.in.maven");
		targetPlatform(FOLDER + P2TargetPlatformTest.p2Location(site.toUri().toString(), "org.p2.feature.group", "1.0.0",
				"org.other.feature.group", "1.0.0")
				+ maven("feature", "feature.xml", feature("org.maven", plugin("org.in.maven", "0.0.0", "")))
						.replace("generate", "error"));
		product("type=\"features\"", entries("feature", "org.p2", "org.maven"));
		assertNotInUse("org.unused");
		assertEquals(List.of(), findings("unreadable-target-platform", "needs-change"));
	}

	static String unit(String id) {
		return P2TargetPlatformTest.required("org.eclipse.equinox.p2.iu", id, "0.0.0", "");
	}

	/** Such a jar exports all of its packages, and p2 ignores its optional imports. */
	@Test
	void aBundleThatEclipseMakesFromAJarProvidesItsPackages() throws IOException {
		target("org.listed", "Import-Package: org.plain.api");
		target("org.unused");
		String location = maven("plain", "org/plain/api/A.class", "x");
		product("", entries("plugin", "org.listed"));
		targetPlatform(FOLDER + location);
		assertNotInUse("org.unused");

		String instructions = "<instructions><![CDATA[\nBundle-SymbolicName: wrapped.${mvnGroupId}.${mvnArtifactId}\n";
		targetPlatform(FOLDER + location.replace("</location>", instructions
				+ "Import-Package: *;resolution:=optional\n]]></instructions></location>"));
		assertNotInUse("org.unused");

		targetPlatform(FOLDER + location.replace("</location>", instructions + "]]></instructions></location>"));
		assertNotKnown(ws.sources.resolve("com.x.product/app.product"), PLAIN_JAR);

		// Eclipse also adds what the classes of the jar use, because these imports are optional.
		targetPlatform(FOLDER + location);
		Files.delete(ws.sources.resolve("com.x.product/app.product"));
		launchWith(CheckTest.OSGI, WITHOUT_OPTIONAL, "org.listed@default:default");
		assertNotInUse("org.unused");
		launchWith(CheckTest.OSGI, "", "org.listed@default:default");
		assertNotKnown(launchFile(), PLAIN_JAR);
	}

	static final String PLAIN_JAR = "these jars have no manifest of a bundle, and the check does not know what they need:"
			+ " `wrapped.com.y.plain` 1.0.0";

	/** A bundle that the check does not know can need any target bundle. */
	@Test
	void allTargetBundlesAreInUseIfTheTargetPlatformIsNotComplete() throws IOException {
		target("org.unused");
		Path product = product("", entries("plugin", "org.eclipse.osgi"));
		String reason = "the check does not know all bundles of the target platform";
		targetPlatform(FOLDER + maven("gone", null, null));
		assertNotKnown(product, reason);
		targetPlatform(FOLDER + "<location path=\"/no/such/folder\" type=\"Directory\"/>");
		assertNotKnown(product, reason);
		targetPlatform(FOLDER + "<location path=\"x\" type=\"Other\"/>");
		assertNotKnown(product, reason);

		targetPlatform(FOLDER);
		assertNotInUse("org.unused");
	}

	@Test
	void allTargetBundlesAreInUseIfABundleOfAProductIsNotOnThisComputer() throws IOException {
		target("org.unused");
		target("org.listed", "Import-Package: org.gone.api;version=\"[1.0,2.0)\""); // the metadata has the version of the package
		Path site = tmp.resolve("site");
		TestWorkspace.write(site.resolve("content.xml"), P2TargetPlatformTest.metadata(
				P2TargetPlatformTest.p2Bundle("org.gone", "4.0.0", "org.gone.api")));
		targetPlatform(FOLDER + P2TargetPlatformTest.p2Location(site.toUri().toString(), "org.gone", "4.0.0"));
		assertNotKnown(product("", entries("plugin", "org.listed")),
				"these bundles are not on this computer, and the check does not know what they need: `org.gone` 4.0.0");

		product("", entries("plugin", "org.eclipse.osgi"));
		assertNotInUse("org.listed", "org.unused");
	}

	Path launchFile() {
		return ws.plugins().resolve("org.eclipse.debug.core/.launches/App.launch");
	}

	static final String ADD_REQUIRED = TargetBundlesInUseTest.attribute("automaticIncludeRequirements", true);
	static final String WITHOUT_OPTIONAL = TargetBundlesInUseTest.attribute("includeOptional", false);

	/** A launch configuration that lets Eclipse add the required bundles at the start. */
	void launchWith(String type, String attributes, String... targetBundles) throws IOException {
		ws.launch("App", launch(type, ADD_REQUIRED + attributes
				+ TargetBundlesInUseTest.bundles("selected_target_bundles", targetBundles)));
	}

	/** Eclipse ignores what the target platform does not have, and also adds optional bundles if the launch does not say no. */
	@Test
	void theBundlesThatEclipseAddsAtTheStartAreInUse() throws IOException {
		target("org.listed", "Require-Bundle: org.required,org.gone", "Import-Package: org.optional.api;resolution:=optional");
		target("org.optional", "Export-Package: org.optional.api");
		target("org.required");
		target("org.fragment", "Fragment-Host: org.required", "Require-Bundle: org.needed.by.fragment");
		target("org.needed.by.fragment");
		target("org.unused");
		launchWith(CheckTest.OSGI, "", "org.listed@default:default", "org.not.there");
		assertNotInUse("org.unused");

		launchWith(CheckTest.OSGI, WITHOUT_OPTIONAL, "org.listed@default:default");
		assertNotInUse("org.optional", "org.unused");
	}

	/** Eclipse adds the bundle of the product or of the application, also if it is not in the list. */
	@Test
	void theBundleOfTheProductOrApplicationOfALaunchIsInUse() throws IOException {
		String extension = "<plugin><extension id=\"%s\" point=\"org.eclipse.core.runtime.%s\">%s</extension></plugin>";
		bundleWithExtension("org.branding", extension.formatted("product", "products",
				"<product application = \"org.other.id.app\" name=\"X\"/>"));
		bundleWithExtension("org.runner", extension.formatted("org.other.id.app", "applications", ""));
		bundleWithExtension("org.eclipse.ide", extension.formatted("org.eclipse.ui.ide.workbench", "applications", ""));
		String own = TargetBundlesInUseTest.attribute("default", false) + TargetBundlesInUseTest.text("pde.version", "3.3");
		String product = TargetBundlesInUseTest.text("product", "org.branding.product");
		String application = TargetBundlesInUseTest.text("application", "org.other.id.app");

		launchWith(CheckTest.ECLIPSE, own + product + application + TargetBundlesInUseTest.attribute("useProduct", true));
		assertNotInUse("org.eclipse.ide");
		launchWith(CheckTest.ECLIPSE, own + product + application);
		assertNotInUse("org.branding", "org.eclipse.ide");
		launchWith(CheckTest.ECLIPSE, own); // the application of the Eclipse IDE is the default
		assertNotInUse("org.branding", "org.runner");
		launchWith(CheckTest.OSGI, own + application);
		assertNotInUse("org.branding", "org.eclipse.ide", "org.runner");
	}

	void bundleWithExtension(String bsn, String xml) throws IOException {
		Path folder = write(bsn, "plugin.xml", xml);
		TestWorkspace.write(folder.resolve("META-INF/MANIFEST.MF"), manifest(bsn, ""));
		TestClasses.jar(lib.resolve(bsn + ".jar"), folder);
	}

	/** A target file can have bundles that Eclipse adds to each such launch. */
	@Test
	void theImplicitDependenciesOfTheTargetFileAreInUse() throws IOException {
		target("org.implicit", "Require-Bundle: org.required");
		target("org.required");
		target("org.unused");
		TestWorkspace.write(targetPlatform(FOLDER).resolve("t.target"), "<target name=\"t\"><locations>" + FOLDER
				+ "</locations><implicitDependencies><plugin id=\"org.implicit\"/></implicitDependencies></target>");
		launchWith(CheckTest.OSGI, "", "org.eclipse.osgi");
		assertNotInUse("org.unused");

		// p2 does not use them.
		ws.launch("App", launch(CheckTest.OSGI, TargetBundlesInUseTest.bundles("selected_target_bundles", "org.eclipse.osgi")));
		product("", entries("plugin", "org.eclipse.osgi"));
		assertNotInUse("org.implicit", "org.required", "org.unused");
	}

	/** Another developer can have a project that is not here, so the check does not know what it needs. */
	@Test
	void allTargetBundlesAreInUseIfAProjectOfSuchALaunchIsNotFound() throws IOException {
		target("org.unused");
		ws.launch("App", launch(CheckTest.OSGI, ADD_REQUIRED
				+ TargetBundlesInUseTest.bundles("selected_workspace_bundles", "com.x.gone@default:default")));
		assertNotKnown(launchFile(), "the check does not find its bundle `com.x.gone`");

		project("com.x.app", "Require-Bundle: com.x.gone\n", List.of(), ApiCheckTest.CLEAN);
		launchWith(CheckTest.OSGI, "", "org.eclipse.osgi");
		assertNotKnown(launchFile(), "the check does not find what it needs: com.x.gone");
	}

	/** Eclipse adds each project, if the launch configuration does not exclude it or switch this off. */
	@Test
	void theProjectsThatALaunchDoesNotExcludeAreInUse() throws IOException {
		project("com.x.added", "Require-Bundle: org.needed\n", List.of(), ApiCheckTest.CLEAN);
		project("com.x.excluded", "Require-Bundle: org.unused\n", List.of(), ApiCheckTest.CLEAN);
		target("org.needed");
		target("org.unused");
		String excluded = TargetBundlesInUseTest.bundles("deselected_workspace_bundles", "com.x.excluded@default:default");
		launchWith(CheckTest.OSGI, excluded, "org.eclipse.osgi");
		assertNotInUse("org.unused");
		launchWith(CheckTest.OSGI, TargetBundlesInUseTest.text("deselected_workspace_plugins", "com.x.other,com.x.excluded*1.0.0"),
				"org.eclipse.osgi");
		assertNotInUse("org.unused");
		launchWith(CheckTest.OSGI, excluded.replace("com.x.excluded", "com.x.excluded*9.0.0"), "org.eclipse.osgi");
		assertNotInUse();
		launchWith(CheckTest.OSGI, TargetBundlesInUseTest.attribute("automaticAdd", false), "org.eclipse.osgi");
		assertNotInUse("org.needed", "org.unused");
	}

	/** The check cannot search a bundle that is not on this computer for the application. */
	@Test
	void allTargetBundlesAreInUseIfTheApplicationOfALaunchIsNotFound() throws IOException {
		target("org.unused");
		Path site = tmp.resolve("site");
		TestWorkspace.write(site.resolve("content.xml"), P2TargetPlatformTest.metadata(
				P2TargetPlatformTest.p2Bundle("org.runner", "4.0.0", "")));
		targetPlatform(FOLDER + P2TargetPlatformTest.p2Location(site.toUri().toString(), "org.runner", "4.0.0"));
		String own = TargetBundlesInUseTest.attribute("default", false) + TargetBundlesInUseTest.text("pde.version", "3.3");
		launchWith(CheckTest.ECLIPSE, own + TargetBundlesInUseTest.text("application", "org.runner.app"), "org.eclipse.osgi");
		assertNotKnown(launchFile(),
				"these bundles are not on this computer, and the check does not know what they need: `org.runner` 4.0.0");
		launchWith(CheckTest.ECLIPSE, own + TargetBundlesInUseTest.text("application", "other.app"), "org.eclipse.osgi");
		assertNotKnown(launchFile(), "the check does not find its product or application `other.app`");

		targetPlatform(FOLDER); // Eclipse also does not find it, and adds nothing
		assertNotInUse("org.unused");
	}

	/** The check does not know which of them has the version that the product names. */
	@Test
	void twoProjectsCanHaveTheSameName() throws IOException {
		project("com.x.app", "Require-Bundle: org.needed\n", List.of(), ApiCheckTest.CLEAN);
		TestWorkspace.write(ws.project("com.x.app2", "com.x.app2").resolve("META-INF/MANIFEST.MF"),
				manifest("com.x.app", "").replace("1.0.0", "2.0.0"));
		target("org.needed");
		target("org.unused");
		product("", entries("plugin", "com.x.app 1.0.0"));
		assertNotInUse("org.unused");
	}

	/** Tycho also reads the requirements in these files. */
	@Test
	void theBundlesInAFileWithAdviceForP2AreInUse() throws IOException {
		Path app = project("com.x.app", "", List.of(), ApiCheckTest.CLEAN);
		TestWorkspace.write(app.resolve("META-INF/p2.inf"), advice("requires.1", "org.by.bundle"));
		featureProject("com.x.feature", plugin("com.x.app", "0.0.0", ""));
		TestWorkspace.write(ws.sources.resolve("com.x.feature/p2.inf"), advice("units.0.requires.2", "org.by.feature"));
		for (String bsn : List.of("org.by.bundle", "org.by.feature", "org.by.product", "org.by.folder", "org.unused")) {
			target(bsn);
		}
		Path product = product("type=\"features\"", entries("feature", "com.x.feature"));
		TestWorkspace.write(product.resolveSibling("app.p2.inf"), advice("requires.0", "org.by.product") + "requires.1.name=org.gone\n");
		TestWorkspace.write(product.resolveSibling("p2.inf"), advice("requires.0", "org.by.folder"));
		assertNotInUse("org.unused");
	}

	@Test
	void theCheckReadsEachFormOfARequirementInSuchAFile() throws IOException {
		Path app = project("com.x.app", "", List.of(), ApiCheckTest.CLEAN);
		target("org.by.name");
		target("org.by.package", "Export-Package: org.by.api");
		target("org.unused");
		Path product = product("", entries("plugin", "com.x.app"));
		TestWorkspace.write(app.resolve("META-INF/p2.inf"), advice("requires.native", "org.by.name "));
		TestWorkspace.write(product.resolveSibling("p2.inf"), "requires.1.namespace=java.package\nrequires.1.name=org.by.api\n");
		assertNotInUse("org.unused");

		String expression = "requires.1.matchExp=providedCapabilities.exists(p | p.name == 'org.by.name')\n";
		String reason = "the check does not find what it needs: the units that the p2 expression"
				+ " `providedCapabilities.exists(p | p.name == 'org.by.name')` selects";
		TestWorkspace.write(product.resolveSibling("p2.inf"), expression);
		assertNotKnown(product, reason);
		TestWorkspace.write(product.resolveSibling("p2.inf"), "requires.1.name=\\u00zz\n");
		assertNotKnown(product, "the check cannot read it");
		TestWorkspace.write(product.resolveSibling("p2.inf"), "");
		TestWorkspace.write(app.resolve("META-INF/p2.inf"), expression);
		assertNotKnown(product, reason);
		TestWorkspace.write(app.resolve("META-INF/p2.inf"), "requires.1.name=\\u00zz\n");
		assertNotKnown(product, "the check does not find what it needs: the content of `META-INF/p2.inf` in `com.x.app`");

		// Eclipse does not use the file at the start.
		Files.delete(product);
		launchWith(CheckTest.OSGI, "", "org.eclipse.osgi");
		assertNotInUse("org.by.name", "org.by.package", "org.unused");
	}

	/** Tycho adds the bundles in such a file. Many products have one that sets only properties. */
	@Test
	void allTargetBundlesAreInUseIfTheConfigIniOfAProductHasAList() throws IOException {
		target("org.unused");
		String plugins = entries("plugin", "org.eclipse.osgi");
		String custom = "<configIni use=\"custom\" path=\"config.ini\"/>";
		String forSystem = "<configIni use=\"default\"><macosx>/conf/mac.ini</macosx><win32>\n</win32></configIni>";
		for (String own : List.of(custom, forSystem)) {
			assertNotKnown(product("", own, plugins), "the check does not find its `config.ini` file");
		}
		product("", "<configIni use=\"default\" path=\"config.ini\"><win32/></configIni>", plugins);
		assertNotInUse("org.unused");

		Path folder = ws.sources.resolve("com.x.product");
		TestWorkspace.write(folder.resolve("config.ini"), "osgi.bundles.defaultStartLevel=4\nosgi.noShutdown=true\n");
		product("", custom, plugins);
		assertNotInUse("org.unused");
		for (String key : List.of("osgi.bundles", "osgi.framework.extensions", "osgi.sharedConfiguration.area",
				"org.eclipse.equinox.simpleconfigurator.configUrl")) {
			TestWorkspace.write(folder.resolve("conf/mac.ini"), key + "=org.unused@2\\:start\n");
			assertNotKnown(product("", forSystem, plugins), "its `config.ini` file can have a list of bundles");
		}
	}

	static String advice(String prefix, String name) {
		return prefix + ".namespace=org.eclipse.equinox.p2.iu\n" + prefix + ".name=" + name + "\n";
	}
}
