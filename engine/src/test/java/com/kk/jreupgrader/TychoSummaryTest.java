package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.kk.pde2tycho.scan.TestWorkspace;

/** The summary that a developer can share, for a Tycho application. */
class TychoSummaryTest extends TargetFixture {

	@Test
	void theSummaryHasTheVersionOfTycho() throws IOException {
		root("4.0.13", "com.x.app");
		bundle("com.x.app", "");
		checkApplication();
		assertHas(summary(), "\nApplication: Tycho application\nTycho: 4.0.13\nEquinox: not found\n");
	}

	/** An employer can have its own build of Tycho. */
	@Test
	void aVersionHasOnlyItsNumbers() throws IOException {
		root("4.0.9-private", "com.x.app", "com.x.other");
		bundle("com.x.app", "");
		pom("com.x.other", "eclipse-plugin", build(tycho("private-5")));
		checkApplication();
		assertHas(text(), "4.0.9-private");
		assertHas(summary(), "\nTycho: 4.0.9, unknown version\n");
	}

	@Test
	void noPrivateNameOfATychoApplicationIsInTheSummary() throws IOException {
		Markers m = new Markers();
		ws = new TestWorkspace(Files.createDirectories(tmp.resolve(m.in("Workspace"))));
		app = tmp.resolve(m.in("Root"));
		Path repository = tmp.resolve(m.in("Repository"));
		TestWorkspace.write(app.resolve(".mvn/maven.config"),
				"-Dmaven.repo.local=" + repository + " -D" + m.hidden("Option") + "=1\n");
		TestWorkspace.write(app.resolve(".mvn/extensions.xml"), "<extensions><extension>" + TYCHO + "<artifactId>tycho-build"
				+ "</artifactId><version>8.8.8-" + m.in("ExtensionVersion") + "</version></extension></extensions>");
		Path folder = repository.resolve("com/" + m.in("TargetBundleGroup") + "/library/1.0.0");
		targetBundle(folder.resolve("library-1.0.0.jar"), "com." + m.in("TargetBundle"), "1.0.0." + m.in("TargetBundleVersion"));
		TestWorkspace.write(folder.resolve("library-1.0.0.pom"), "<project><dependencies>"
				+ dependency("com." + m.in("OtherGroup"), m.in("OtherArtifact"), "1.0.0", "") + "</dependencies></project>");
		targetBundle(repository.resolve("org/apache/lib/1.0.0/lib-1.0.0.jar"), "org.apache.lib",
				"1.0.0." + m.in("PublicVersion"));
		String compiled = "com." + m.in("CompiledModule");
		String module = "com." + m.in("Module");
		String target = "com." + m.in("TargetModule");
		String feature = "com." + m.in("Feature");
		String withoutParent = "com." + m.in("ModuleWithoutParent");
		String damaged = "com." + m.in("DamagedModule");
		rootPom(modules(module, compiled, target, feature, withoutParent, damaged, "com." + m.in("MissingModule"))
				+ build(tycho("9.9.9-" + m.in("TychoVersion")),
						configuration(artifact(target, "") + artifact("com." + m.in("MissingTarget"), "")))
				+ "<repositories><repository><layout>p2</layout><url>http://" + m.in("Host") + "/site</url></repository></repositories>"
				+ "<profiles><profile><id>" + m.in("Profile") + "</id><properties><a>b</a></properties></profile><profile><id>other</id>"
				+ modules("com." + m.in("ProfileModule")) + "</profile></profiles>");
		bundle("com." + m.in("ProfileModule"), "");
		TestClasses.compile(bundle(compiled, "Bundle-RequiredExecutionEnvironment: " + m.in("Environment") + "\n")
				.resolve("target/classes"),
				ApiCheckTest.JAXB.replace("com.x", "com." + m.in("Package")).replace("Reader", m.in("Class")));
		pom(module, "eclipse-plugin", "<dependencies>"
				+ dependency("com." + m.in("Group"), m.in("Artifact"), "1.0.0-" + m.in("Version"), "")
				+ dependency("com." + m.in("TargetBundleGroup"), "library", "1.0.0", "")
				+ dependency("org.apache", "lib", "1.0.0", "") + "</dependencies>");
		manifest(app.resolve(module), "com." + m.in("Bundle"), "");
		TestWorkspace.write(app.resolve(module + "/build.properties"), "source.. = src/\n");
		TestWorkspace.write(app.resolve(module + "/src/com/x/A.java"), "class A { }");
		TestWorkspace.write(app.resolve(module + "/" + m.in("Product") + ".product"), "<product/>");
		TestWorkspace.write(pom(target, "eclipse-target-definition", "").resolve(target + ".target"),
				target(P2TargetPlatformTest.p2Location("http://" + m.in("OtherHost") + "/site", "com." + m.hidden("Unit"), "1.0.0")));
		pom(feature, "eclipse-feature", build(tycho("${" + m.in("Property") + "}")));
		TestWorkspace.write(app.resolve(withoutParent + "/pom.xml"), "<project><parent><groupId>com." + m.in("ParentGroup")
				+ "</groupId><artifactId>" + m.in("Parent") + "</artifactId><version>1.0.0-" + m.in("ParentVersion") + "</version></parent>"
				+ "<artifactId>" + withoutParent + "</artifactId><packaging>eclipse-plugin</packaging></project>");
		TestWorkspace.write(app.resolve(damaged + "/pom.xml"), "<project><" + m.hidden("Text"));
		repository(app, ".");
		TestWorkspace.write(app.resolve(m.in("RuntimeFolder") + "/" + m.hidden("Copy") + ".sh"), "java -XX:MaxPermSize=1m");
		ws.bundle(m.hidden("Project"), "com." + m.in("OnlyInWorkspace"));
		ws.bundle(m.in("OtherFolder"), "com." + m.in("Bundle"));
		checkApplication("--workspace", ws.root.toString());

		assertEquals(List.of(), m.missingIn(json().toString()));
		assertEquals(List.of(), Markers.linesWithMarkers(summary()));
		assertFalse(summary().contains(tmp.toString()), summary());
		assertHas(summary(), "\nTycho: 8.8.8, 9.9.9\n");
		assertHas(summary(), "\n    In 1 bundle of the application:\n      javax.xml.bind (2 uses)");
		assertHas(summary(), "\n    In 2 target bundles (org.apache.lib 1.0.0, 1 other bundle):\n      javax.xml.bind (4 uses)");
	}

	/** A bundle in the local Maven repository. */
	void targetBundle(Path jar, String bsn, String version) throws IOException {
		Path classes = TestClasses.compile(tmp.resolve("classes-" + bsn), ApiCheckTest.JAXB);
		TestWorkspace.write(classes.resolve("META-INF/MANIFEST.MF"), "Manifest-Version: 1.0\nBundle-SymbolicName: " + bsn
				+ "\nBundle-Version: " + version + "\n");
		TestClasses.jar(jar, classes);
	}
}
