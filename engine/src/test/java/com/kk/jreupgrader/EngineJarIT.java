package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.jar.JarFile;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.kk.pde2tycho.scan.TestWorkspace;

/** Starts the packaged jar alone in an empty folder, as a developer does on a computer that has only a JDK. */
class EngineJarIT {

	@TempDir
	Path tmp;

	@BeforeEach
	void copyTheJar() throws Exception {
		Files.copy(Path.of("target/jreupgrader.jar"), tmp.resolve("jreupgrader.jar"));
	}

	record Result(int exitCode, String output) {
	}

	private Result java(String... args) throws Exception {
		return java(Map.of(), args);
	}

	private Result java(Map<String, String> environment, String... args) throws Exception {
		List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString()));
		command.addAll(List.of(args));
		ProcessBuilder builder = new ProcessBuilder(command).directory(tmp.toFile()).redirectErrorStream(true);
		environment.forEach((name, value) -> {
			builder.environment().keySet().removeIf(name::equalsIgnoreCase); // Windows can have "Path"
			builder.environment().put(name, value);
		});
		Process process = builder.start();
		String output = new String(process.getInputStream().readAllBytes());
		return new Result(process.waitFor(), output);
	}

	@Test
	void theJarStarts() throws Exception {
		Result result = java("-jar", "jreupgrader.jar");
		assertTrue(result.output().startsWith("Usage: java -jar jreupgrader.jar"), result.output());
		assertEquals(2, result.exitCode());
	}

	/** The file is damaged, because the XML parser of the JDK prints an error for it unless we prevent that. */
	@Test
	void theCheckWritesItsReportsToTheCurrentFolder() throws Exception {
		TestWorkspace workspace = new TestWorkspace(tmp);
		workspace.launch("Local", "<launchConfiguration");
		Result result = java("-jar", "jreupgrader.jar", "check", "ws");
		assertEquals("0 bundle(s). Findings: 0 block(s) the upgrade, 3 need(s) a change, 0 for information.\n"
				+ "This version does not check everything. See \"Not checked yet\" in the report.\n"
				+ "Wrote readiness-report.md and readiness-report.json. They are private.\n"
				+ "Wrote summary-to-share.txt. Read it completely before you share it.\n", result.output().replace("\r", ""));
		assertEquals(0, result.exitCode());
		assertTrue(Files.isRegularFile(tmp.resolve("readiness-report.md")));
		assertTrue(Files.isRegularFile(tmp.resolve("readiness-report.json")));
		assertTrue(Files.isRegularFile(tmp.resolve("summary-to-share.txt")));
	}

	@Test
	void theJarContainsPde2tychoThatWorks() throws Exception {
		Files.createDirectories(tmp.resolve("ws/.metadata/.plugins"));
		Result result = java("-cp", "jreupgrader.jar", "com.kk.pde2tycho.Main", "scan", "ws", "--offline");
		assertTrue(result.output().contains("Scanned 0 project(s)"), result.output());
		assertEquals(0, result.exitCode());
	}

	/** A workspace with a start file that git tracks and one that it does not track. Returns the report. */
	private String checkInGit(Map<String, String> environment) throws Exception {
		Path project = new TestWorkspace(tmp).bundle("com.x.app", "com.x.app");
		TestWorkspace.write(project.resolve("tracked.sh"), "java -XX:MaxPermSize=1m");
		CheckFixture.repository(project, ".");
		TestWorkspace.write(project.resolve("copy.sh"), "java -XX:MaxPermSize=1m");
		Result result = java(environment, "-jar", "jreupgrader.jar", "check", "ws");
		assertEquals(0, result.exitCode(), result.output());
		return Files.readString(tmp.resolve("readiness-report.md"));
	}

	@Test
	void theCheckReadsAllStartFilesOnAComputerWithoutGit() throws Exception {
		String report = checkInGit(Map.of("PATH", Files.createDirectory(tmp.resolve("empty")).toString()));
		assertTrue(report.contains("`tracked.sh:1`") && report.contains("`copy.sh:1`"), report);
		assertTrue(report.contains("- The check does not know which start files in this folder git tracks, because git does not"
				+ " start ("), report);
	}

	/** Git refuses to read a repository of another user. This variable is for the tests of git. */
	@Test
	void theCheckReadsAllStartFilesOfARepositoryOfAnotherUser() throws Exception {
		String report = checkInGit(Map.of("GIT_TEST_ASSUME_DIFFERENT_OWNER", "1", "GIT_CONFIG_GLOBAL",
				tmp.resolve("none").toString(), "GIT_CONFIG_NOSYSTEM", "1"));
		assertTrue(report.contains("`tracked.sh:1`") && report.contains("`copy.sh:1`"), report);
		assertTrue(report.contains(", because git refuses to read the repository (fatal: "), report);
	}

	/** Git gives these variables to a hook. They must not lead the check to another repository. */
	@Test
	void theVariablesOfAnotherRepositoryAreIgnored() throws Exception {
		Path other = Files.createDirectory(tmp.resolve("other"));
		CheckFixture.repository(other);
		String report = checkInGit(Map.of("GIT_DIR", other.resolve(".git").toString(), "GIT_WORK_TREE", other.toString(),
				"GIT_INDEX_FILE", other.resolve(".git/index").toString()));
		assertTrue(report.contains("`tracked.sh:1`") && !report.contains("`copy.sh:1`"), report);
	}

	/** The JDK cannot read XZ, so the jar must contain the library for it. */
	@Test
	void theJarReadsCompressedMetadataOfP2() throws Exception {
		TestWorkspace workspace = new TestWorkspace(tmp);
		Files.write(Files.createDirectories(tmp.resolve("site")).resolve("content.xml.xz"),
				P2TargetPlatformTest.xz(P2TargetPlatformTest.simple()));
		TestWorkspace.write(workspace.project("com.x.target", "com.x.target").resolve("t.target"), TargetFixture.target(
				P2TargetPlatformTest.p2Location(tmp.resolve("site").toUri().toString(), P2TargetPlatformTest.ROOT, "1.0.0")));
		workspace.prefs("resource:/com.x.target/t.target");
		Result result = java("-jar", "jreupgrader.jar", "check", "ws");
		assertEquals(0, result.exitCode(), result.output());
		String report = Files.readString(tmp.resolve("readiness-report.md"));
		assertTrue(report.contains("- Equinox: " + P2TargetPlatformTest.OSGI), report);
	}

	/** The MIT licence of pde2tycho requires its notice in each copy, so also in this jar. */
	@Test
	void theJarContainsTheLicenceOfPde2tycho() throws Exception {
		try (JarFile jar = new JarFile(tmp.resolve("jreupgrader.jar").toFile())) {
			assertNotNull(jar.getEntry("META-INF/pde2tycho/LICENSE"));
		}
	}
}
