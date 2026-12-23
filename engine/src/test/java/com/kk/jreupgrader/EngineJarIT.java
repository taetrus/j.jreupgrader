package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarFile;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
		List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString()));
		command.addAll(List.of(args));
		Process process = new ProcessBuilder(command).directory(tmp.toFile()).redirectErrorStream(true).start();
		String output = new String(process.getInputStream().readAllBytes());
		return new Result(process.waitFor(), output);
	}

	@Test
	void theJarStarts() throws Exception {
		Result result = java("-jar", "jreupgrader.jar");
		assertTrue(result.output().startsWith("Usage: java -jar jreupgrader.jar"), result.output());
		assertEquals(2, result.exitCode());
	}

	@Test
	void theJarContainsPde2tychoThatWorks() throws Exception {
		Files.createDirectories(tmp.resolve("ws/.metadata/.plugins"));
		Result result = java("-cp", "jreupgrader.jar", "com.kk.pde2tycho.Main", "scan", "ws", "--offline");
		assertTrue(result.output().contains("Scanned 0 project(s)"), result.output());
		assertEquals(0, result.exitCode());
	}

	/** The MIT licence of pde2tycho requires its notice in each copy, so also in this jar. */
	@Test
	void theJarContainsTheLicenceOfPde2tycho() throws Exception {
		try (JarFile jar = new JarFile(tmp.resolve("jreupgrader.jar").toFile())) {
			assertNotNull(jar.getEntry("META-INF/pde2tycho/LICENSE"));
		}
	}
}
