package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.kk.pde2tycho.scan.TestJars;
import com.kk.pde2tycho.scan.TestWorkspace;

/** Target platforms that get their bundles from Maven. The check reads the files that earlier builds left on the computer. */
class TargetPlatformTest extends TargetFixture {

	@Test
	void equinoxCanComeFromMaven() throws IOException {
		application(mavenLocation("none", EQUINOX));
		TestJars.bundle(mavenArtifact("org.eclipse.platform", "org.eclipse.osgi", "3.23.0", ""), "org.eclipse.osgi",
				"3.23.0.v20250228-0640");
		checkApplication();

		assertEquinox("3.23.0.v20250228-0640");
		assertAllRead();
	}

	@Test
	void theVersionOfAMissingArtifactIsStillKnown() throws IOException {
		application(mavenLocation("none", dependency("org.eclipse.platform", "org.eclipse.osgi", "3.10.0", "")));
		checkApplication();

		assertEquinox("3.10.0");
		assertEquals(1, findings("equinox-too-old", "blocks").size());
		assertEquals(List.of("org.eclipse.platform:org.eclipse.osgi:3.10.0"), missing());
		String finding = findings("target-bundles-missing", "needs-change").get(0);
		assertHas(finding, "1 target bundle is not on this computer");
		assertHas(finding, "can have blockers that this report does not show");
		assertHas(finding, tmp.resolve("home/.m2/repository").toString());
	}

	/** A PDE application can have the same kind of target platform. */
	@Test
	void theTargetPlatformOfAWorkspaceIsReadInTheSameWay() throws IOException {
		targetPlatform(mavenLocation("none", EQUINOX));
		TestJars.bundle(mavenArtifact("org.eclipse.platform", "org.eclipse.osgi", "3.23.0", ""), "org.eclipse.osgi", "3.23.0");
		check();
		assertHas(text(), "- Application: PDE application\n");
		assertEquinox("3.23.0");
		assertAllRead();
	}

	@Test
	void dependenciesOfMavenArtifactsAreReadToTheRequestedDepth() throws IOException {
		String start = dependency("org.y", "start", "1.0.0", "");
		mavenArtifact("org.y", "bom", "1", "<properties><osgi>3.12.0</osgi></properties><dependencyManagement><dependencies>"
				+ dependency("org.eclipse.platform", "org.eclipse.osgi", "${osgi}", "") + "</dependencies></dependencyManagement>");
		TestJars.bundle(mavenArtifact("org.y", "start", "1.0.0", "<dependencies>" + dependency("org.y", "middle", "2.0.0", "")
				+ dependency("org.y", "optional", "1", "<optional>true</optional>")
				+ dependency("org.y", "test", "1", "<scope>test</scope>") + "</dependencies>"), "org.y.start", "1.0.0");
		TestJars.bundle(mavenArtifact("org.y", "middle", "2.0.0", "<parent><groupId>org.y</groupId><artifactId>bom</artifactId>"
				+ "<version>1</version></parent><dependencies><dependency><groupId>org.eclipse.platform</groupId>"
				+ "<artifactId>org.eclipse.osgi</artifactId></dependency></dependencies>"), "org.y.middle", "2.0.0");

		application(mavenLocation("none", start));
		checkApplication();
		assertEquinox();
		assertAllRead();

		application(mavenLocation("direct", start));
		checkApplication();
		assertEquinox();
		assertAllRead();

		application(mavenLocation("infinite", start));
		checkApplication();
		assertEquinox("3.12.0");
		assertEquals(List.of("org.eclipse.platform:org.eclipse.osgi:3.12.0"), missing());
	}

	@Test
	void anArtifactWithoutItsPomHasUnknownDependencies() throws IOException {
		application(mavenLocation("infinite", dependency("org.y", "start", "1.0.0", "")));
		TestJars.bundle(mavenFolder("org.y", "start", "1.0.0").resolve("start-1.0.0.jar"), "org.y.start", "1.0.0");
		checkApplication();
		assertEquals(List.of(), missing());
		assertHas(findings("unreadable-target-platform", "needs-change").get(0),
				"dependencies of org.y:start:1.0.0 are not known");
	}

	/** Maven uses the version that is nearest to the artifact in the target file. */
	@Test
	void theNearestVersionOfADependencyIsUsed() throws IOException {
		String start = dependency("org.y", "start", "1", "");
		TestJars.bundle(mavenArtifact("org.y", "start", "1", "<dependencies>" + dependency("org.y", "middle", "1", "")
				+ dependency("org.eclipse.platform", "org.eclipse.osgi", "3.12.0", "") + "</dependencies>"), "org.y.start", "1.0.0");
		TestJars.bundle(mavenArtifact("org.y", "middle", "1", "<dependencies>"
				+ dependency("org.eclipse.platform", "org.eclipse.osgi", "3.8.0", "") + "</dependencies>"), "org.y.middle", "1.0.0");
		application(mavenLocation("infinite", start));
		checkApplication();
		assertEquinox("3.12.0");

		// Tycho 4.0.13 resolves each artifact of a location alone, so both versions are in the target platform.
		application(mavenLocation("infinite", start, EQUINOX));
		checkApplication();
		assertEquinox("3.12.0", "3.23.0");
	}

	/** Without a manifest, Eclipse and Tycho make a bundle from the jar that exports all of its packages. */
	@Test
	void aMavenArtifactCanProvideAMissingApi() throws IOException {
		application(mavenLocation("none", dependency("javax.xml.bind", "jaxb-api", "2.2.12", "")));
		Path app = bundle("com.x.app", "Import-Package: javax.xml.bind\n");
		TestClasses.compile(app.resolve("target/classes"), ApiCheckTest.JAXB);
		TestClasses.jar(mavenArtifact("javax.xml.bind", "jaxb-api", "2.2.12", ""),
				TestClasses.compile(tmp.resolve("jaxb"), "package javax.xml.bind; public class JAXBContext {}",
						"package javax.xml.bind; public interface Unmarshaller {}"));
		checkApplication();

		assertEquals(List.of(), findings("api-gone", "blocks"));
		assertHas(findings("api-provided", "information").get(0), "`wrapped.javax.xml.bind.jaxb-api` provides them");
	}

	@Test
	void theLocalMavenRepositoryCanBeInAnotherFolder() throws IOException {
		application(mavenLocation("none", EQUINOX));
		Path jar = mavenArtifact("org.eclipse.platform", "org.eclipse.osgi", "3.23.0", "");
		TestJars.bundle(jar, "org.eclipse.osgi", "3.23.0.found");
		Path other = tmp.resolve("other");
		Files.move(tmp.resolve("home/.m2/repository"), other);
		checkApplication();
		assertEquinox("3.23.0");

		checkApplication("--maven-repository", other.toString());
		assertEquinox("3.23.0.found");

		Path settings = tmp.resolve("home/.m2/settings.xml");
		TestWorkspace.write(settings, "<settings><localRepository>${user.home}/../other</localRepository></settings>");
		checkApplication();
		assertEquinox("3.23.0.found");

		Files.delete(settings);
		TestWorkspace.write(app.resolve(".mvn/maven.config"), "-Dmaven.repo.local=" + other);
		checkApplication();
		assertEquinox("3.23.0.found");
	}

	@Test
	void mavenCanNameTheTargetFileInSeveralWays() throws IOException {
		String wrong = target(mavenLocation("none", dependency("org.eclipse.platform", "org.eclipse.osgi", "3.1.0", "")));
		String right = target(mavenLocation("none", EQUINOX));
		application();
		Path module = app.resolve("com.x.target");
		TestWorkspace.write(module.resolve("com.x.target.target"), wrong);
		TestWorkspace.write(module.resolve("java21.target"), right);

		String[] ways = { artifact("com.x.target", "<classifier>java21</classifier>"),
				"<target><file>../com.x.target/java21.target</file></target>",
				"<target><file>${project.basedir}/../com.x.target/java21.target</file></target>",
				"<target><file>${maven.multiModuleProjectDirectory}/com.x.target/java21.target</file></target>",
				"<target><uri>" + module.resolve("java21.target").toUri() + "</uri></target>",
				"<target><uri>" + windowsAddress(module.resolve("java21.target")) + "</uri></target>",
				"<target><uri>file:${project.basedir}/../com.x.target/java21.target</uri></target>",
				"<target>" + mavenLocation("none", EQUINOX) + "</target>" };
		for (String way : ways) {
			rootPom(modules("com.x.target", "com.x.app") + build(tycho("5.0.4"), configuration(way)));
			checkApplication();
			assertEquinox("3.23.0");
			assertEquals(List.of(), findings("unreadable-target-platform", "needs-change"), way);
		}
	}

	@Test
	void theTargetFileCanBeAnArtifactOfAnotherBuild() throws IOException {
		rootPom(modules("com.x.app") + build(tycho("5.0.4"), configuration(artifact("company-target", ""))));
		bundle("com.x.app", "");
		checkApplication();
		assertHas(findings("unreadable-target-platform", "needs-change").get(0), "com.x:company-target:1.0.0");

		TestWorkspace.write(mavenFolder("com.x", "company-target", "1.0.0").resolve("company-target-1.0.0.target"),
				target(mavenLocation("none", EQUINOX)));
		checkApplication();
		assertEquinox("3.23.0");
		assertEquals(List.of(), findings("unreadable-target-platform", "needs-change"));
	}

	@Test
	void targetFilesThatTheCheckCannotReadAreFindings() throws IOException {
		rootPom(modules("com.x.app") + build(tycho("5.0.4"),
				configuration("<target><file>gone.target</file><uri>https://repo.example.com/x.target</uri></target>")));
		bundle("com.x.app", "");
		checkApplication();
		List<String> found = findings("unreadable-target-platform", "needs-change");
		assertEquals(2, found.size(), found.toString());
		assertHas(found.get(0), app.resolve("com.x.app/gone.target").toString());
		assertHas(found.get(1), "https://repo.example.com/x.target");
	}

	/** Eclipse uses only the bundles that a target file selects. Tycho 4.0.13 and 5.0.4 print a warning and use all of them. */
	@Test
	void onlyEclipseUsesTheSelectionOfATargetFile() throws IOException {
		String target = target(mavenLocation("none", EQUINOX, dependency("org.y", "old", "1", "")))
				.replace("</target>", "<includeBundles><plugin id=\"org.y.old\"/></includeBundles></target>");
		TestJars.bundle(mavenArtifact("org.eclipse.platform", "org.eclipse.osgi", "3.23.0", ""), "org.eclipse.osgi", "3.23.0");
		TestJars.bundle(mavenArtifact("org.y", "old", "1", ""), "org.y.old", "1.0.0");

		TestWorkspace.write(targetPlatform("").resolve("t.target"), target);
		check();
		assertEquinox();

		application();
		TestWorkspace.write(app.resolve("com.x.target/com.x.target.target"), target);
		checkApplication();
		assertEquinox("3.23.0");
	}

	/** The same rule is for bundles in folders. */
	@Test
	void tychoIgnoresTheSelectionOfBundlesInAFolder() throws IOException {
		application();
		Path module = app.resolve("com.x.target");
		TestJars.bundle(module.resolve("lib/org.eclipse.osgi.jar"), "org.eclipse.osgi", "3.23.0");
		TestWorkspace.write(module.resolve("com.x.target.target"),
				target("<location path=\"" + module.resolve("lib") + "\" type=\"Directory\"/>").replace("</target>",
						"<includeBundles><plugin id=\"org.y.old\"/></includeBundles></target>"));
		checkApplication();
		assertEquinox("3.23.0");
	}

	/** Maven merges the configuration of a plugin with that of the parents, and the nearest value counts. */
	@Test
	void anApplicationCanReplaceTheTargetFileOfItsParent() throws IOException {
		mavenArtifact("org.y", "company", "7", build(tycho("5.0.4"), configuration(artifact("old-target", ""))));
		TestWorkspace.write(mavenFolder("com.x", "old-target", "1.0.0").resolve("old-target-1.0.0.target"),
				target(mavenLocation("none", dependency("org.eclipse.platform", "org.eclipse.osgi", "3.8.0", ""))));
		application(mavenLocation("none", EQUINOX));
		TestWorkspace.write(app.resolve("pom.xml"), Files.readString(app.resolve("pom.xml")).replace(
				"<groupId>com.x</groupId><artifactId>parent",
				"<parent><groupId>org.y</groupId><artifactId>company</artifactId><version>7</version></parent>"
						+ "<groupId>com.x</groupId><artifactId>parent"));
		checkApplication();
		assertEquinox("3.23.0");
		assertEquals(List.of(), findings("equinox-too-old", "blocks"));
	}

	/** The module with the old target file has the configuration of the parent, but no bundle uses that. */
	@Test
	void onlyTheTargetFilesOfModulesWithContentCount() throws IOException {
		TestWorkspace.write(pom("old-target", "eclipse-target-definition", "").resolve("old-target.target"),
				target(mavenLocation("none", dependency("org.eclipse.platform", "org.eclipse.osgi", "3.8.0", ""))));
		application(mavenLocation("none", EQUINOX));
		rootPom(modules("old-target", "com.x.target", "com.x.app")
				+ build(tycho("5.0.4"), configuration(artifact("old-target", ""))));
		manifest(pom("com.x.app", "eclipse-plugin", build(configuration(artifact("com.x.target", "")))), "com.x.app", "");
		checkApplication();
		assertEquinox("3.23.0");
		assertEquals(List.of(), findings("equinox-too-old", "blocks"));
	}

	/** Without this option, 2.7.5 ignores the dependencies in a POM, and 4.0.4, 4.0.13, 5.0.3 and 5.0.4 use them. */
	@Test
	void theVersionOfTychoDecidesIfDependenciesInThePomsCount() throws IOException {
		String dependencies = "<dependencies>" + EQUINOX + "</dependencies>";
		manifest(pom("com.x.app", "eclipse-plugin", dependencies), "com.x.app", "");
		root("2.7.5", "com.x.app");
		checkApplication();
		assertEquinox();

		rootPom(modules("com.x.app") + build(tycho("2.7.5"), configuration("<pomDependencies>consider</pomDependencies>")));
		checkApplication();
		assertEquinox("3.23.0");

		rootPom(modules("com.x.app") + build(tycho("5.0.4"), configuration("<requireEagerResolve>true</requireEagerResolve>")));
		checkApplication();
		assertEquinox();
	}

	@Test
	void addressesOfTargetFilesThatAreNotCorrectAreFindings() throws IOException {
		application();
		Map<String, String> expected = Map.of("file:${gone}/t.target", "file:${gone}/t.target", "file:" + app + "/with space.target",
				"file:" + app + "/with space.target", "file:t.target", Path.of("/t.target") + ", which does not exist");
		for (String address : expected.keySet()) {
			rootPom(modules("com.x.app") + build(tycho("5.0.4"), configuration("<target><uri>" + address + "</uri></target>")));
			checkApplication();
			assertHas(findings("unreadable-target-platform", "needs-change").get(0), expected.get(address));
		}
	}

	@Test
	void filtersOfTheTargetPlatformAreAFinding() throws IOException {
		application(mavenLocation("none", EQUINOX));
		rootPom(modules("com.x.target", "com.x.app") + build(tycho("5.0.4"), configuration(artifact("com.x.target", "")
				+ "<filters><filter><type>eclipse-plugin</type><id>org.y</id><removeAll/></filter></filters>")));
		checkApplication();
		assertHas(findings("unreadable-target-platform", "needs-change").get(0), "filters");
	}

	/** With "error", a build with Tycho 4.0.13 or 5.0.4 fails. With "ignore", they leave out the jar. */
	@Test
	void aJarThatIsNotABundleIsAFinding() throws IOException {
		String location = mavenLocation("none", EQUINOX, dependency("org.y", "plain", "1", ""));
		Path jar = mavenArtifact("org.y", "plain", "1", "");
		TestJars.plain(jar);
		application(location.replace("generate", "error"));
		checkApplication();
		assertHas(findings("unreadable-target-platform", "needs-change").get(0), jar.toString());

		application(location.replace("generate", "ignore"));
		checkApplication();
		assertEquals(List.of(), findings("unreadable-target-platform", "needs-change"));
	}

	@Test
	void aBuildWithoutATargetPlatformIsReported() throws IOException {
		root("5.0.4", "com.x.app");
		bundle("com.x.app", "");
		checkApplication();
		assertHas(findings("unreadable-target-platform", "needs-change").get(0), "no target platform");
	}

	/** The report must not say that a bundle is not in use if the check does not know all bundles of the build. */
	@Test
	void theBundlesOfAProductOfATychoApplicationAreSeparate() throws IOException {
		TestJars.bundle(mavenArtifact("org.eclipse.platform", "org.eclipse.osgi", "3.23.0", ""), "org.eclipse.osgi", "3.23.0");
		TestJars.bundle(mavenArtifact("org.y", "lib", "1", ""), "org.y.lib", "1.0.0");
		application(mavenLocation("none", EQUINOX, dependency("org.y", "lib", "1", "")));
		Path product = app.resolve("com.x.app/app.product");
		TestWorkspace.write(product, "<product><plugins><plugin id=\"com.x.app\"/></plugins></product>");
		repository(app, ".");
		inWorkspace(app.resolve("com.x.target"));
		equinox("3.8.0"); // the workspace uses another target file, which says nothing about the build
		checkApplication("--workspace", ws.root.toString());
		assertEquals(List.of(), findings("bundles-in-use-not-known", "information"));
		assertHas(text(), "Target bundles in use: 1. Not in use: 1.");

		String site = "<repositories><repository><layout>p2</layout><url>" + tmp.resolve("site").toUri()
				+ "</url></repository></repositories>";
		TestWorkspace.write(tmp.resolve("site/content.xml"), P2TargetPlatformTest.metadata());
		pom("com.x.app", "eclipse-plugin", site);
		checkApplication();
		assertHas(findings("bundles-in-use-not-known", "information").toString(),
				"the check does not know all bundles of the target platform");
	}

	@Test
	void anotherTargetFileInTheWorkspaceIsReported() throws IOException {
		application(mavenLocation("none", EQUINOX));
		inWorkspace(app.resolve("com.x.target"));
		ws.prefs("resource:/com.x.target/com.x.target.target");
		checkApplication("--workspace", ws.root.toString());
		assertEquals(List.of(), findings("unreadable-target-platform", "needs-change"));

		equinox("3.8.0");
		checkApplication("--workspace", ws.root.toString());
		assertEquinox("3.23.0");
		assertHas(findings("unreadable-target-platform", "needs-change").get(0),
				ws.sources.resolve("com.x.target/t.target").toString());
	}

	/** Tycho adds the dependencies in a pom.xml to the target platform. */
	@Test
	void dependenciesInThePomsAreInTheTargetPlatform() throws IOException {
		rootPom(modules("com.x.app") + "<dependencyManagement><dependencies>" + EQUINOX
				+ "</dependencies></dependencyManagement>" + build(tycho("5.0.4")));
		String dependencies = "<dependencies><dependency><groupId>org.eclipse.platform</groupId>"
				+ "<artifactId>org.eclipse.osgi</artifactId></dependency>"
				+ dependency("org.junit", "junit", "5", "<scope>test</scope>") + "</dependencies>";
		manifest(pom("com.x.app", "eclipse-plugin", dependencies), "com.x.app", "");
		checkApplication();
		assertEquinox("3.23.0");
		assertEquals(List.of("org.eclipse.platform:org.eclipse.osgi:3.23.0"), missing());

		pom("com.x.app", "eclipse-plugin", dependencies + build(configuration("<pomDependencies>ignore</pomDependencies>")));
		checkApplication();
		assertEquinox();
	}
}
