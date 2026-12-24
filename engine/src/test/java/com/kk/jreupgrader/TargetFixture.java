package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.scan.TestWorkspace;

/** A Tycho application with a target file, and what the report says about its target platform. */
abstract class TargetFixture extends TychoFixture {

	static final String EQUINOX = dependency("org.eclipse.platform", "org.eclipse.osgi", "3.23.0", "");

	static String dependency(String groupId, String artifactId, String version, String content) {
		return "<dependency><groupId>" + groupId + "</groupId><artifactId>" + artifactId + "</artifactId><version>" + version
				+ "</version>" + content + "</dependency>";
	}

	static String mavenLocation(String depth, String... dependencies) {
		return "<location includeDependencyDepth=\"" + depth + "\" includeDependencyScopes=\"compile\""
				+ " missingManifest=\"generate\" type=\"Maven\"><dependencies>" + String.join("", dependencies)
				+ "</dependencies></location>";
	}

	static String target(String... locations) {
		return "<target name=\"t\"><locations>" + String.join("", locations) + "</locations></target>";
	}

	/** The address that "file:${variable}" gives on Windows: with backslashes, and without a slash after "file:". */
	static String windowsAddress(Path file) {
		return "file:" + file.toString().replace('/', '\\').replaceFirst("^\\\\", "");
	}

	static String configuration(String content) {
		return plugin("target-platform-configuration", "<configuration>" + content + "</configuration>");
	}

	static String artifact(String artifactId, String content) {
		return "<target><artifact><groupId>com.x</groupId><artifactId>" + artifactId + "</artifactId>"
				+ "<version>${project.version}</version>" + content + "</artifact></target>";
	}

	/** An application with one bundle, and a module with the target file. */
	void application(String... locations) throws IOException {
		rootPom(modules("com.x.target", "com.x.app") + build(tycho("5.0.4"), configuration(artifact("com.x.target", ""))));
		bundle("com.x.app", "");
		TestWorkspace.write(pom("com.x.target", "eclipse-target-definition", "").resolve("com.x.target.target"),
				target(locations));
	}

	void assertEquinox(String... versions) throws IOException {
		assertEquals(List.of(versions), json().get("equinoxVersions"));
	}

	List<String> missing() throws IOException {
		return Json.asList(json().get("findings")).stream()
				.filter(f -> "target-bundles-missing".equals(Json.getString(f, "id")))
				.flatMap(f -> Json.asList(Json.get(f, "uses")).stream()).map(u -> Json.getString(u, "name")).toList();
	}

	void assertAllRead() throws IOException {
		assertEquals(List.of(), missing());
		assertEquals(List.of(), findings("unreadable-target-platform", "needs-change"));
	}
}
