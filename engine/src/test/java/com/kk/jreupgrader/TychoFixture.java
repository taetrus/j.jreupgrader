package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;

import com.kk.pde2tycho.scan.TestWorkspace;

/** A small Tycho application in the folder {@code app}. The check gets it with or without the workspace {@code ws}. */
abstract class TychoFixture extends CheckFixture {

	static final String TYCHO = "<groupId>org.eclipse.tycho</groupId>";
	static final String PARENT = "<parent><groupId>com.x</groupId><artifactId>parent</artifactId><version>1.0.0</version>";

	Path app;

	@BeforeEach
	void setUpApplication() {
		app = tmp.resolve("app");
	}

	/** Runs the check on the application and expects it to complete, whatever it finds. */
	void checkApplication(String... options) {
		List<String> args = new ArrayList<>(List.of("check", app.toString(), "-o", reports.toString()));
		args.addAll(List.of(options));
		assertEquals(0, run(args.toArray(String[]::new)), err.toString());
		assertEquals("", err.toString());
	}

	/** Makes the workspace refer to a folder, as an import of an existing project in Eclipse does. */
	void inWorkspace(Path folder) throws IOException {
		Path project = ws.plugins().resolve("org.eclipse.core.resources/.projects").resolve(folder.getFileName().toString());
		Files.createDirectories(project);
		Files.write(project.resolve(".location"), TestWorkspace.locationBytes(folder.toUri().toString()));
	}

	static String modules(String... modules) {
		return Stream.of(modules).map(m -> "<module>" + m + "</module>").collect(Collectors.joining("", "<modules>", "</modules>"));
	}

	/** The plugin that makes a Maven build a Tycho build. */
	static String tycho(String version) {
		return plugin("tycho-maven-plugin", "<version>" + version + "</version><extensions>true</extensions>");
	}

	static String plugin(String artifactId, String content) {
		return "<plugin>" + TYCHO + "<artifactId>" + artifactId + "</artifactId>" + content + "</plugin>";
	}

	static String build(String... plugins) {
		return "<build><plugins>" + String.join("", plugins) + "</plugins></build>";
	}

	/** The pom.xml in the root folder. All other modules inherit from it. */
	void root(String tychoVersion, String... modules) throws IOException {
		rootPom(modules(modules) + build(tycho(tychoVersion)));
	}

	void rootPom(String content) throws IOException {
		TestWorkspace.write(app.resolve("pom.xml"), "<project><modelVersion>4.0.0</modelVersion><groupId>com.x</groupId>"
				+ "<artifactId>parent</artifactId><version>1.0.0</version><packaging>pom</packaging>" + content + "</project>");
	}

	/** A module in a folder of the application. Its artifactId is the name of the folder. */
	Path pom(String folder, String packaging, String content) throws IOException {
		Path dir = app.resolve(folder);
		String root = dir.relativize(app.resolve("pom.xml")).toString().replace('\\', '/');
		TestWorkspace.write(dir.resolve("pom.xml"), "<project>" + PARENT + "<relativePath>" + root
				+ "</relativePath></parent><artifactId>" + dir.getFileName() + "</artifactId><packaging>" + packaging
				+ "</packaging>" + content + "</project>");
		return dir;
	}

	/** The folder of an artifact in the local Maven repository. */
	Path mavenFolder(String groupId, String artifactId, String version) {
		return tmp.resolve("home/.m2/repository").resolve(groupId.replace('.', '/')).resolve(artifactId).resolve(version);
	}

	/** Puts a POM into the local Maven repository. Returns the path that its jar would have. */
	Path mavenArtifact(String groupId, String artifactId, String version, String content) throws IOException {
		Path folder = mavenFolder(groupId, artifactId, version);
		TestWorkspace.write(folder.resolve(artifactId + "-" + version + ".pom"), "<project><groupId>" + groupId
				+ "</groupId><artifactId>" + artifactId + "</artifactId><version>" + version + "</version>" + content
				+ "</project>");
		return folder.resolve(artifactId + "-" + version + ".jar");
	}

	/** A module with a bundle. The name of the bundle is the name of the folder. */
	Path bundle(String folder, String headers) throws IOException {
		Path dir = pom(folder, "eclipse-plugin", "");
		manifest(dir, dir.getFileName().toString(), headers);
		return dir;
	}

	static void manifest(Path dir, String bsn, String headers) throws IOException {
		TestWorkspace.write(dir.resolve("META-INF/MANIFEST.MF"),
				"Bundle-SymbolicName: " + bsn + "\nBundle-Version: 1.2.0.qualifier\n" + headers);
	}

	void move(String from, String to) throws IOException {
		Files.move(app.resolve(from), app.resolve(to));
	}
}
