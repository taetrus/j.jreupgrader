package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;

import org.junit.jupiter.api.Test;

/** Exit codes: 0 success, 1 failure, 2 incorrect use. */
class MainTest {

	final ByteArrayOutputStream out = new ByteArrayOutputStream();
	final ByteArrayOutputStream err = new ByteArrayOutputStream();

	int run(String... args) {
		return Main.run(args, new PrintStream(out, true), new PrintStream(err, true));
	}

	@Test
	void noCommandPrintsTheUsage() {
		assertEquals(2, run());
		assertTrue(err.toString().startsWith("Usage: java -jar jreupgrader.jar"), err.toString());
	}

	@Test
	void helpIsASuccess() {
		assertEquals(0, run("--help"));
		assertTrue(out.toString().startsWith("Usage: java -jar jreupgrader.jar"), out.toString());
	}

	@Test
	void anUnknownCommandIsIncorrectUse() {
		assertEquals(2, run("bogus"));
		assertTrue(err.toString().startsWith("jreupgrader: unknown command bogus"), err.toString());
		assertTrue(err.toString().contains("Usage: "), err.toString());
	}
}
