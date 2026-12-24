package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.scan.TestWorkspace;

/** The readiness check on small Tycho applications, through the command that a developer uses. */
class TychoCheckTest extends TychoFixture {

	/** The names in one list of the JSON file, for example of the bundles. */
	List<String> names(String list) throws IOException {
		return Json.asList(json().get(list)).stream().map(e -> Json.getString(e, "name")).toList();
	}

	@Test
	void aTychoApplicationIsReportedWithTheBundlesOfItsModules() throws IOException {
		root("5.0.4", "bundles", "com.x.app");
		pom("bundles", "pom", "<modules><module>com.x.api</module><module>nested/pom-nl.xml</module></modules>");
		Path api = bundle("bundles/com.x.api", "Bundle-RequiredExecutionEnvironment: JavaSE-1.8\n");
		bundle("com.x.app", "");
		bundle("bundles/nested", "Fragment-Host: com.x.api\n");
		move("bundles/nested/pom.xml", "bundles/nested/pom-nl.xml");
		bundle("com.x.forgotten", "");
		checkApplication();

		assertHas(text(), "- Application: Tycho application\n");
		assertHas(text(), "- Maven build: `" + app + "`\n");
		assertHas(text(), "- Workspace: not given\n");
		assertHas(text(), "| `com.x.api` | 1.2.0.qualifier | JavaSE-1.8 |");
		assertEquals("tycho", Json.getString(json(), "applicationType"));
		assertEquals(List.of(app.toString()), json().get("mavenBuilds"));
		assertEquals(null, json().get("workspace"));
		assertEquals(List.of("com.x.api", "com.x.app", "nested"), names("bundles").stream().sorted().toList());
		assertEquals(api.toString(), Json.asList(json().get("bundles")).stream()
				.filter(b -> "com.x.api".equals(Json.getString(b, "name"))).map(b -> Json.getString(b, "path"))
				.findFirst().orElseThrow());
	}

	void assertTycho(String... versions) throws IOException {
		assertEquals(List.of(versions), json().get("tychoVersions"));
	}

	@Test
	void theTychoVersionCanComeFromAProperty() throws IOException {
		rootPom("<properties><v>4.0.13</v><tycho.version>${v}</tycho.version></properties>" + modules("com.x.app")
				+ build(tycho("${tycho.version}")));
		bundle("com.x.app", "");
		checkApplication();

		assertTycho("4.0.13");
		assertHas(text(), "- Tycho: 4.0.13 (known to build for Java 21)\n");
		assertEquals(List.of(), findings("tycho-not-tested", "information"));
		assertEquals(List.of(), findings("tycho-not-found", "needs-change"));
	}

	@Test
	void aTychoVersionThatNobodyTestedIsReportedWithoutAGuess() throws IOException {
		root("2.7.5");
		checkApplication();

		assertTycho("2.7.5");
		assertHas(text(), "- Tycho: 2.7.5 (not tested with Java 21)\n");
		String finding = findings("tycho-not-tested", "information").get(0);
		assertHas(finding, "We did not test if Tycho 2.7.5 builds for Java 21");
		assertHas(finding, "4.0.13 and 5.0.4");
	}

	/** A company often has one parent POM for all applications. Maven keeps a copy of it in the local repository. */
	@Test
	void theTychoVersionCanComeFromAParentOutsideTheApplication() throws IOException {
		TestWorkspace.write(app.resolve("pom.xml"), "<project><parent><groupId>org.y</groupId><artifactId>company</artifactId>"
				+ "<version>7</version></parent><artifactId>parent</artifactId><packaging>pom</packaging>"
				+ modules("com.x.app") + "</project>");
		bundle("com.x.app", "");
		checkApplication();
		assertHas(findings("unreadable-project", "needs-change").get(0), "org.y:company:7");

		mavenArtifact("org.y", "company", "7", "<properties><tycho>5.0.4</tycho></properties><build><pluginManagement><plugins>"
				+ plugin("tycho-maven-plugin", "<version>${tycho}</version>") + "</plugins></pluginManagement>"
				+ "<plugins>" + plugin("tycho-maven-plugin", "<extensions>true</extensions>") + "</plugins></build>");
		checkApplication();
		assertTycho("5.0.4");
		assertEquals(List.of(), findings("unreadable-project", "needs-change"));
	}

	@Test
	void theOptionsOfMavenComeBeforeTheProperties() throws IOException {
		rootPom("<properties><tycho.version>2.7.5</tycho.version></properties>" + build(tycho("${tycho.version}")));
		TestWorkspace.write(app.resolve(".mvn/maven.config"), "-T1C\n-Dtycho.version=4.0.13\n");
		checkApplication();
		assertTycho("4.0.13");
	}

	@Test
	void aTychoVersionThatThePomsDoNotGiveIsReported() throws IOException {
		root("${tycho.version}");
		checkApplication();

		assertTycho();
		assertHas(text(), "- Tycho: version not found\n");
		assertHas(findings("tycho-not-found", "needs-change").get(0), "${tycho.version}");
	}

	@Test
	void differentTychoVersionsAreAllReported() throws IOException {
		root("2.7.5", "com.x.app");
		pom("com.x.app", "eclipse-plugin", build(tycho("5.0.4")));
		checkApplication();
		assertTycho("2.7.5", "5.0.4");
	}

	/** Tycho can make the POMs of the modules itself. Then only the root folder has a pom.xml. */
	@Test
	void modulesWithoutAPomAreRead() throws IOException {
		TestWorkspace.write(app.resolve(".mvn/extensions.xml"), "<extensions><extension>" + TYCHO
				+ "<artifactId>tycho-build</artifactId><version>4.0.13</version></extension></extensions>");
		rootPom(modules("bundles", "com.x.app"));
		manifest(app.resolve("com.x.app"), "com.x.app", "");
		manifest(app.resolve("bundles/com.x.api"), "com.x.api", "");
		TestWorkspace.write(app.resolve("bundles/com.x.feature/feature.xml"), "<feature id=\"com.x\" version=\"1.0.0\"/>");
		TestWorkspace.write(app.resolve("bundles/docs/readme.txt"), "not a module");
		checkApplication();

		assertTycho("4.0.13");
		assertEquals(List.of("com.x.api", "com.x.app"), names("bundles").stream().sorted().toList());
		assertHas(text(), "| com.x.feature | feature |");
		assertEquals(List.of(), findings("unreadable-project", "needs-change"));
	}

	@Test
	void modulesThatTheCheckCannotReadAreFindings() throws IOException {
		root("5.0.4", "com.x.gone", "com.x.bad", "com.x.generated", "com.x.bnd", "com.x.good");
		bundle("com.x.bad", "");
		TestWorkspace.write(app.resolve("com.x.bad/pom.xml"), "<project");
		pom("com.x.generated", "eclipse-plugin", "");
		pom("com.x.bnd", "bundle", "");
		bundle("com.x.good", "");
		checkApplication();

		List<String> found = findings("unreadable-project", "needs-change");
		assertEquals(4, found.size(), found.toString());
		assertHas(found.get(0), app.resolve("com.x.gone").toString());
		assertHas(found.get(1), app.resolve("com.x.bad/pom.xml").toString());
		assertHas(found.get(2), app.resolve("com.x.generated/META-INF/MANIFEST.MF") + " does not exist");
		assertHas(found.get(3), app.resolve("com.x.bnd/META-INF/MANIFEST.MF") + " does not exist");
		assertEquals(List.of("com.x.bad", "com.x.good"), names("bundles").stream().sorted().toList());
	}

	/** Maven refuses such POMs, but the check must not stop or run forever. */
	@Test
	void pomsThatReferToEachOtherDoNotStopTheCheck() throws IOException {
		rootPom("<parent><groupId>com.x</groupId><artifactId>other</artifactId><version>1</version>"
				+ "<relativePath>other</relativePath></parent>" + modules("other", ".")
				+ "<properties><a>${b}</a><b>${a}</b></properties>" + build(tycho("${a}")));
		pom("other", "pom", modules(".."));
		checkApplication();
		assertTycho();
		assertHas(findings("unreadable-project", "needs-change").get(0), "is its own parent");
	}

	@Test
	void modulesOfProfilesAreReadAndNamed() throws IOException {
		rootPom(modules("com.x.app") + build(tycho("5.0.4")) + "<profiles><profile><id>windows</id>" + modules("com.x.win")
				+ "</profile></profiles>");
		bundle("com.x.app", "");
		bundle("com.x.win", "");
		checkApplication();

		assertEquals(List.of("com.x.app", "com.x.win"), names("bundles").stream().sorted().toList());
		String finding = findings("maven-build", "information").get(0);
		assertHas(finding, "only in a profile");
		assertHas(finding, app.resolve("com.x.win").toString());
	}

	@Test
	void onlyProfilesThatAreActiveByDefaultAreRead() throws IOException {
		rootPom(modules("com.x.app") + "<properties><tycho>2.7.5</tycho></properties>" + build(tycho("${tycho}"))
				+ "<profiles><profile><id>new</id><activation><activeByDefault>true</activeByDefault></activation>"
				+ "<properties><tycho>4.0.13</tycho></properties></profile><profile><id>old</id>"
				+ "<properties><tycho>1.0.0</tycho></properties></profile></profiles>");
		bundle("com.x.app", "");
		checkApplication();

		assertTycho("4.0.13");
		String finding = findings("maven-build", "information").get(0);
		assertHas(finding, "`old`");
		assertHas(finding, app.resolve("pom.xml").toString());
		assertEquals(1, findings("maven-build", "information").size());
	}

	@Test
	void aTychoVersionThatOnlySomeModulesGiveIsReported() throws IOException {
		root("5.0.4", "com.x.app");
		pom("com.x.app", "eclipse-plugin", build(tycho("${unknown}")));
		checkApplication();
		assertTycho("5.0.4");
		assertHas(findings("tycho-not-found", "needs-change").get(0), "${unknown}");
	}

	/** A plugin of Maven can make a bundle from it, and an application can use it. */
	@Test
	void aModuleThatTheBuildMakesABundleFromIsReported() throws IOException {
		root("5.0.4", "com.x.library");
		pom("com.x.library", "jar", "");
		checkApplication();
		assertHas(findings("unreadable-project", "needs-change").get(0), app.resolve("com.x.library").toString());
	}

	/** Maven 4 has another name for modules. */
	@Test
	void subprojectsAreModules() throws IOException {
		rootPom("<subprojects><subproject>com.x.app</subproject></subprojects>" + build(tycho("5.0.4")));
		bundle("com.x.app", "");
		checkApplication();
		assertEquals(List.of("com.x.app"), names("bundles"));
	}

	@Test
	void damagedSettingsOfMavenAreFindings() throws IOException {
		root("5.0.4");
		Path extensions = app.resolve(".mvn/extensions.xml");
		Path settings = tmp.resolve("home/.m2/settings.xml");
		TestWorkspace.write(extensions, "<extensions");
		TestWorkspace.write(settings, "<settings");
		checkApplication();
		List<String> found = findings("unreadable-project", "needs-change");
		assertEquals(2, found.size(), found.toString());
		assertHas(found.toString(), extensions.toString());
		assertHas(found.toString(), settings.toString());
	}

	/** They decide where the bundles are, also for a PDE application. */
	@Test
	void damagedSettingsAreOneFindingForEachWorkspace() throws IOException {
		Path settings = tmp.resolve("home/.m2/settings.xml");
		TestWorkspace.write(settings, "<settings");
		ws.bundle("com.x.pde", "com.x.pde");
		check();
		assertHas(text(), "- Application: PDE application\n");
		assertHas(findings("unreadable-project", "needs-change").get(0), settings.toString());

		for (String name : List.of("one", "two")) {
			app = tmp.resolve(name);
			root("5.0.4", "com.x." + name);
			inWorkspace(bundle("com.x." + name, ""));
		}
		check();
		assertEquals(2, Json.asList(json().get("mavenBuilds")).size());
		assertEquals(1, findings("unreadable-project", "needs-change").size());
	}

	/** The names that a finding lists. */
	List<String> listed(String id, String severity) throws IOException {
		assertEquals(1, findings(id, severity).size(), json().toString());
		Object finding = Json.asList(json().get("findings")).stream().filter(f -> id.equals(Json.getString(f, "id")))
				.findFirst().orElseThrow();
		return Json.asList(Json.get(finding, "uses")).stream().map(u -> Json.getString(u, "name")).toList();
	}

	@Test
	void theDifferencesBetweenMavenAndTheWorkspaceAreReported() throws IOException {
		root("5.0.4", "com.x.app", "com.x.api", "com.x.extra", "com.x.more");
		inWorkspace(bundle("com.x.app", ""));
		bundle("com.x.api", "");
		bundle("com.x.extra", "");
		bundle("com.x.more", "");
		ws.bundle("com.x.api", "com.x.api"); // from another clone
		ws.bundle("com.x.tools", "com.x.tools");
		checkApplication("--workspace", ws.root.toString());

		assertHas(text(), "- Workspace: `" + ws.root + "`\n");
		assertEquals(ws.root.toString(), json().get("workspace"));
		assertEquals(List.of("com.x.api", "com.x.app", "com.x.extra", "com.x.more"), names("bundles").stream().sorted().toList());
		assertEquals(List.of("com.x.extra", "com.x.more"), listed("only-in-maven", "information"));
		assertEquals(List.of("com.x.tools"), listed("only-in-workspace", "information"));
		assertEquals(List.of("com.x.api"), listed("other-folder-in-workspace", "needs-change"));
		assertHas(text(), findings("only-in-maven", "information").get(0) + "\n - `com.x.extra`\n - `com.x.more`\n");
	}

	@Test
	void aWorkspaceWithTheSameBundlesHasNoDifferences() throws IOException {
		root("5.0.4", "com.x.app");
		inWorkspace(bundle("com.x.app", ""));
		checkApplication("--workspace", ws.root.toString());
		for (String id : List.of("only-in-maven", "only-in-workspace", "other-folder-in-workspace")) {
			assertHas(json().toString(), "com.x.app");
			assertEquals(List.of(), Json.asList(json().get("findings")).stream()
					.filter(f -> id.equals(Json.getString(f, "id"))).toList());
		}
	}

	/** Eclipse can import the modules without the root folder, so the workspace does not always name the Maven build. */
	@Test
	void theMavenBuildIsFoundFromTheWorkspace() throws IOException {
		root("5.0.4", "bundles", "com.x.app");
		pom("bundles", "pom", modules("com.x.api", "com.x.extra"));
		inWorkspace(bundle("bundles/com.x.api", ""));
		bundle("bundles/com.x.extra", "");
		bundle("com.x.app", "");
		ws.bundle("com.x.tools", "com.x.tools");
		check();

		assertHas(text(), "- Application: Tycho application\n");
		assertEquals(List.of(app.toString()), json().get("mavenBuilds"));
		assertEquals(List.of("com.x.app", "com.x.extra"), listed("only-in-maven", "information"));
		assertEquals(List.of("com.x.tools"), listed("only-in-workspace", "information"));
		assertEquals(List.of(), findings("maven-build", "information"));
	}

	/** The root folder of a Maven build can be next to its modules. */
	@Test
	void theMavenBuildCanBeAProjectNextToItsModules() throws IOException {
		TestWorkspace.write(app.resolve("releng/pom.xml"), "<project><artifactId>releng</artifactId>"
				+ "<packaging>pom</packaging>" + modules("../com.x.app", "../com.x.api") + build(tycho("5.0.4")) + "</project>");
		for (String name : List.of("com.x.app", "com.x.api")) {
			TestWorkspace.write(app.resolve(name).resolve("pom.xml"), "<project><parent><artifactId>releng</artifactId>"
					+ "<relativePath>../releng</relativePath></parent><packaging>eclipse-plugin</packaging></project>");
			manifest(app.resolve(name), name, "");
		}
		inWorkspace(app.resolve("releng"));
		inWorkspace(app.resolve("com.x.app"));
		check();
		assertEquals(List.of(app.resolve("releng").toString()), json().get("mavenBuilds"));
		assertEquals(List.of("com.x.api"), listed("only-in-maven", "information"));
	}

	/** Often the workspace has no project for the folder with the parent POM. */
	@Test
	void theMavenBuildCanBeAFolderNextToItsModules() throws IOException {
		TestWorkspace.write(app.resolve("releng/pom.xml"), "<project><artifactId>releng</artifactId>"
				+ "<packaging>pom</packaging>" + modules("../com.x.app", "../com.x.api") + build(tycho("5.0.4")) + "</project>");
		for (String name : List.of("com.x.app", "com.x.api")) {
			TestWorkspace.write(app.resolve(name).resolve("pom.xml"), "<project><parent><artifactId>releng</artifactId>"
					+ "<relativePath>../releng</relativePath></parent><packaging>eclipse-plugin</packaging></project>");
			manifest(app.resolve(name), name, "");
		}
		inWorkspace(app.resolve("com.x.app"));
		check();
		assertEquals(List.of(app.resolve("releng").toString()), json().get("mavenBuilds"));
		assertEquals(List.of("com.x.api"), listed("only-in-maven", "information"));
	}

	/** A project can be in a folder of another build that does not have it as a module. */
	@Test
	void aBuildWithoutProjectsInTheWorkspaceIsNotTheApplication() throws IOException {
		root("5.0.4", "com.x.app");
		bundle("com.x.app", "");
		Path other = app.resolve("samples/com.x.sample");
		manifest(other, "com.x.sample", "");
		inWorkspace(other);
		check();
		assertHas(text(), "- Application: PDE application\n");
		assertEquals(List.of("com.x.sample"), names("bundles"));
	}

	@Test
	void differencesInOtherProjectsAreReportedToo() throws IOException {
		root("5.0.4", "com.x.feature", "com.x.app");
		TestWorkspace.write(pom("com.x.feature", "eclipse-feature", "").resolve("feature.xml"),
				"<feature id=\"com.x.feature\" version=\"1.0.0\"/>");
		inWorkspace(bundle("com.x.app", ""));
		TestWorkspace.write(ws.project("com.x.old.feature", "com.x.old.feature").resolve("feature.xml"),
				"<feature id=\"com.x.old.feature\" version=\"1.0.0\"/>");
		checkApplication("--workspace", ws.root.toString());

		assertEquals(List.of("com.x.feature"), listed("only-in-maven", "information"));
		assertHas(findings("only-in-maven", "information").get(0), "1 project that is not a bundle is only in the Maven modules");
		assertEquals(List.of("com.x.old.feature"), listed("only-in-workspace", "information"));
		assertEquals(List.of("app", "com.x.feature"), names("otherProjects").stream().sorted().toList());
	}

	/** A second clone of the application, for example. */
	@Test
	void aProjectOfTheSameNameInAnotherFolderIsReportedAsThat() throws IOException {
		root("5.0.4", "dist", "com.x.feature");
		pom("dist", "eclipse-repository", "");
		TestWorkspace.write(pom("com.x.feature", "eclipse-feature", "").resolve("feature.xml"),
				"<feature id=\"com.x.feature\" version=\"1.0.0\"/>");
		ws.project("dist", "clone/dist");
		TestWorkspace.write(ws.project("com.x.feature", "clone/com.x.feature").resolve("feature.xml"),
				"<feature id=\"com.x.feature\" version=\"1.0.0\"/>");
		checkApplication("--workspace", ws.root.toString());

		assertEquals(List.of("com.x.feature", "dist"),
				listed("other-folder-in-workspace", "needs-change").stream().sorted().toList());
		assertEquals(List.of(), findings("only-in-maven", "information"));
		assertEquals(List.of(), findings("only-in-workspace", "information"));
	}

	@Test
	void severalMavenBuildsInOneWorkspaceAreReportedTogether() throws IOException {
		root("5.0.4", "com.x.app");
		inWorkspace(bundle("com.x.app", ""));
		app = tmp.resolve("second");
		root("4.0.13", "com.x.other");
		inWorkspace(bundle("com.x.other", ""));
		check();

		assertEquals(List.of("com.x.app", "com.x.other"), names("bundles"));
		assertTycho("4.0.13", "5.0.4");
		String finding = findings("maven-build", "information").get(0);
		assertHas(finding, "`" + tmp.resolve("app") + "`, `" + app + "`");
		assertHas(finding, "--workspace");
	}

	@Test
	void aDamagedPomInAWorkspaceIsAFinding() throws IOException {
		TestWorkspace.write(ws.bundle("com.x.app", "com.x.app").resolve("pom.xml"), "<project");
		check();
		assertHas(text(), "- Application: PDE application\n");
		assertHas(findings("unreadable-project", "needs-change").get(0),
				ws.sources.resolve("com.x.app/pom.xml").toString());
	}

	@Test
	void aDamagedPomInABuildIsReportedOnce() throws IOException {
		root("5.0.4", "com.x.app", "com.x.bad");
		inWorkspace(bundle("com.x.app", ""));
		inWorkspace(bundle("com.x.bad", ""));
		TestWorkspace.write(app.resolve("com.x.bad/pom.xml"), "<project");
		check();
		assertEquals(1, findings("unreadable-project", "needs-change").size());
		assertEquals(List.of("com.x.app", "com.x.bad"), names("bundles"));
	}

	@Test
	void eachProductFileOfAModuleIsAWayToStart() throws IOException {
		root("5.0.4", "releng/dist");
		Path dist = pom("releng/dist", "eclipse-repository", "");
		TestWorkspace.write(dist.resolve("client.product"), "<product/>");
		TestWorkspace.write(dist.resolve("server.product"), "<product/>");
		TestWorkspace.write(dist.resolve("target/products/copy.product"), "<product/>");
		TestWorkspace.write(app.resolve("launch/Local.launch"), launch(CheckTest.OSGI, ""));
		ws.launch("InWorkspace", launch(CheckTest.OSGI, ""));
		// A Maven project that is in the folder, but that the build does not use.
		TestWorkspace.write(app.resolve("tools/generator/pom.xml"), "<project/>");
		Path template = app.resolve("tools/generator/src/template.product");
		TestWorkspace.write(template, "<product/>");
		checkApplication("--workspace", ws.root.toString());

		assertEquals(List.of("InWorkspace", "Local", "client", "server"), names("waysToStart").stream().sorted().toList());
		assertHas(text(), "| client | Product file | `" + dist.resolve("client.product") + "` |");
		assertHas(findings("other-launch", "information").get(0), template.toString());
		assertHas(findings("other-launch", "information").get(0), app.resolve("tools/generator") + " is not a module");
	}

	@Test
	void aProductFileOutsideTheModulesIsNotAWayToStart() throws IOException {
		root("5.0.4", "com.x.app");
		inWorkspace(bundle("com.x.app", ""));
		Path old = ws.project("com.x.old", "com.x.old");
		TestWorkspace.write(old.resolve("old.product"), "<product/>");
		TestWorkspace.write(old.resolve("Start.launch"), launch(CheckTest.OSGI, ""));
		checkApplication("--workspace", ws.root.toString());
		assertEquals(List.of("Start"), names("waysToStart"));
		assertHas(findings("other-launch", "information").get(0), "old.product is not listed as a way to start");
	}

	/** The build makes copies of the product files. */
	@Test
	void copiesInAModuleWithoutAPomAreNotWaysToStart() throws IOException {
		root("5.0.4", "dist");
		TestWorkspace.write(app.resolve(".mvn/extensions.xml"), "<extensions><extension>" + TYCHO
				+ "<artifactId>tycho-build</artifactId><version>5.0.4</version></extension></extensions>");
		TestWorkspace.write(app.resolve("dist/client.product"), "<product/>");
		TestWorkspace.write(app.resolve("dist/target/products/copy.product"), "<product/>");
		checkApplication();
		assertEquals(List.of("client"), names("waysToStart"));
	}

	@Test
	void incorrectUseOfAWorkspaceIsExplained() throws IOException {
		root("5.0.4", "com.x.app");
		bundle("com.x.app", "");
		String build = app.toString();
		assertIncorrectUse("--workspace needs a folder", "check", build, "--workspace");
		assertIncorrectUse("--workspace is only for a Tycho application, and " + ws.root + " has no pom.xml that uses Tycho",
				"check", ws.root.toString(), "--workspace", ws.root.toString());
		assertIncorrectUse("the reports cannot go into " + app.toRealPath(), "check", build, "-o", app.resolve("new").toString());
		assertIncorrectUse("the reports cannot go into " + ws.root.toRealPath(), "check", build, "--workspace",
				ws.root.toString(), "-o", ws.root.toString());
		assertEquals(1, run("check", build, "--workspace", tmp.toString(), "-o", reports.toString()));
		assertHas(err.toString(), tmp + " is not an Eclipse workspace");
	}

	@Test
	void aFolderWithoutTychoIsAFailure() throws IOException {
		TestWorkspace.write(app.resolve("pom.xml"), "<project><artifactId>a</artifactId></project>");
		assertEquals(1, run("check", app.toString(), "-o", reports.toString()));
		assertHas(err.toString(), app + " is not an Eclipse workspace");
		assertHas(err.toString(), "Tycho");

		TestWorkspace.write(app.resolve("pom.xml"), "<project");
		assertEquals(1, run("check", app.toString(), "-o", reports.toString()));
		assertHas(err.toString(), "Cannot parse " + app.resolve("pom.xml"));
	}

	/** The build with Tycho writes to target. The output of Eclipse can be older, or can have classes with errors. */
	@Test
	void theOutputOfMavenComesBeforeTheOutputOfEclipse() throws IOException {
		root("4.0.13", "both", "eclipse", "empty");
		for (String name : List.of("both", "eclipse", "empty")) {
			Path module = bundle(name, "");
			TestWorkspace.write(module.resolve(".classpath"), "<classpath><classpathentry kind=\"src\" path=\"src\"/>"
					+ "<classpathentry kind=\"output\" path=\"bin\"/></classpath>");
			TestClasses.compile(module.resolve("bin"), ApiCheckTest.JAXB.replace("Reader", "OfEclipse"));
		}
		Files.createDirectories(app.resolve("both/target"));
		TestClasses.compile(app.resolve("both/target/classes"), ApiCheckTest.JAXB.replace("Reader", "OfMaven"));
		Files.createDirectories(app.resolve("empty/target/classes"));
		checkApplication();

		Map<String, String> classes = new TreeMap<>();
		Json.asList(json().get("findings")).stream().filter(f -> "api-gone".equals(Json.getString(f, "id")))
				.forEach(f -> classes.put(Json.getString(f, "text").split("`")[1], Json.get(f, "uses").toString()));
		assertEquals(Set.of("both", "eclipse", "empty"), classes.keySet());
		assertHas(classes.get("both"), "classes=[com.x.OfMaven]");
		assertHas(classes.get("eclipse"), "classes=[com.x.OfEclipse]");
		assertHas(classes.get("empty"), "classes=[com.x.OfEclipse]");
		assertEquals(List.of(), findings("not-compiled", "needs-change"));
	}

	@Test
	void aModuleWithoutCompiledClassesIsAFinding() throws IOException {
		root("4.0.13", "com.x.app");
		TestWorkspace.write(bundle("com.x.app", "").resolve("src/A.java"), "class A { }");
		checkApplication();

		assertHas(findings("not-compiled", "needs-change").get(0), "has Java source files but no compiled classes, so the check"
				+ " cannot search them. Build the application, and run the check again.");
	}
}
