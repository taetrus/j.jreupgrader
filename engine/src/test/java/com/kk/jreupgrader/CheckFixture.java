package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.ProcessBuilder.Redirect;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.scan.TestJars;
import com.kk.pde2tycho.scan.TestWorkspace;

/** A small workspace for the readiness check, and the command and reports that the tests look at. */
abstract class CheckFixture {

	@TempDir
	Path tmp;

	TestWorkspace ws;
	Path reports;
	final ByteArrayOutputStream out = new ByteArrayOutputStream();
	final ByteArrayOutputStream err = new ByteArrayOutputStream();

	private String userHome;

	/** The check looks for the local Maven repository in the home folder, and the real one is different on each computer. */
	@BeforeEach
	void setUp() throws IOException {
		userHome = System.setProperty("user.home", tmp.resolve("home").toString());
		ws = new TestWorkspace(tmp);
		reports = tmp.resolve("reports");
	}

	@AfterEach
	void restoreUserHome() {
		System.setProperty("user.home", userHome);
	}

	int run(String... args) {
		return Main.run(args, new PrintStream(out, true), new PrintStream(err, true));
	}

	/** Runs the check and expects it to complete, whatever it finds. */
	void check(String... options) {
		List<String> args = new ArrayList<>(List.of("check", ws.root.toString(), "-o", reports.toString()));
		args.addAll(List.of(options));
		assertEquals(0, run(args.toArray(String[]::new)), err.toString());
		assertEquals("", err.toString());
	}

	void assertIncorrectUse(String message, String... args) {
		err.reset();
		assertEquals(2, run(args));
		assertHas(err.toString(), "jreupgrader: " + message + System.lineSeparator() + "Usage: ");
	}

	/** The form for people, with the padding of its tables removed. */
	String text() throws IOException {
		return Files.readString(reports.resolve("readiness-report.md")).replaceAll(" +", " ");
	}

	/** The file that a developer can share. */
	String summary() throws IOException {
		return Files.readString(reports.resolve("summary-to-share.txt"));
	}

	Map<String, Object> json() throws IOException {
		return Json.parseObject(Files.readString(reports.resolve("readiness-report.json")));
	}

	/** Makes a symbolic link. Windows can refuse this to a normal user, and then the test is skipped. */
	static void link(Path link, Path target) throws IOException {
		try {
			Files.createSymbolicLink(link, target);
		} catch (FileSystemException e) {
			assumeFalse(File.separatorChar == '\\', () -> "Windows refused a symbolic link: " + e.getMessage());
			throw e;
		}
	}

	/**
	 * Runs a program and expects success. The program does not get the input of this process: Maven uses that input to send a
	 * signal each 10 seconds, and on Windows the program can wait for the next one.
	 */
	static void execute(List<String> command) throws IOException {
		try {
			assertEquals(0, new ProcessBuilder(command).redirectOutput(Redirect.INHERIT).redirectError(Redirect.INHERIT).start()
					.waitFor(), command.toString());
		} catch (InterruptedException e) {
			throw new IOException(e);
		}
	}

	/** Runs git in a folder. */
	static void git(Path folder, String... args) throws IOException {
		List<String> command = new ArrayList<>(List.of("git", "-C", folder.toString()));
		command.addAll(List.of(args));
		execute(command);
	}

	/** Makes a git repository that tracks these files and folders. */
	static void repository(Path folder, String... tracked) throws IOException {
		git(folder, "init", "-q");
		for (String path : tracked) {
			git(folder, "add", path);
		}
	}

	void assertHas(String text, String part) {
		assertTrue(text.contains(part), () -> "no \"" + part + "\" in:\n" + text);
	}

	static String launch(String type, String attributes) {
		return "<launchConfiguration type=\"" + type + "\">" + attributes + "</launchConfiguration>";
	}

	/** The texts of the findings with this id. All of them must have this severity. */
	List<String> findings(String id, String severity) throws IOException {
		List<Object> found = Json.asList(json().get("findings")).stream()
				.filter(f -> id.equals(Json.getString(f, "id"))).toList();
		found.forEach(f -> assertEquals(severity, Json.getString(f, "severity")));
		return found.stream().map(f -> Json.getString(f, "text")).toList();
	}

	/** What the findings with this id list, for example bundles or folders. */
	List<String> listed(String id) throws IOException {
		return Json.asList(json().get("findings")).stream().filter(f -> id.equals(Json.getString(f, "id")))
				.flatMap(f -> Json.asList(Json.get(f, "uses")).stream()).map(use -> Json.getString(use, "name")).toList();
	}

	/** Makes a target platform from a folder with one Equinox for each version. Returns the folder. */
	Path equinox(String... versions) throws IOException {
		Path lib = targetPlatform("<location path=\"${project_loc:/com.x.target}/lib\" type=\"Directory\"/>").resolve("lib");
		for (String version : versions) {
			TestJars.bundle(lib.resolve("org.eclipse.osgi_" + version + ".jar"), "org.eclipse.osgi", version);
		}
		return Files.createDirectories(lib);
	}

	Path targetPlatform(String locations) throws IOException {
		Path project = ws.project("com.x.target", "com.x.target");
		TestWorkspace.write(project.resolve("t.target"),
				"<target name=\"t\"><locations>" + locations + "</locations></target>");
		ws.prefs("resource:/com.x.target/t.target");
		return project;
	}
}
