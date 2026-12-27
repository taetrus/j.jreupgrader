package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.BeforeEach;

import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.scan.TestWorkspace;

/** Bundles with classes that javac compiled for Java 8, in the workspace and in the target platform. */
abstract class ClassesFixture extends CheckFixture {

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
	Path targetBundle(String bsn, String headers, List<String> stubs, String... sources) throws IOException {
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
}
