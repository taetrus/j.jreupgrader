package com.kk.jreupgrader;

import java.io.PrintStream;

/** Command line of the engine. Exit codes: 0 success, 1 failure, 2 incorrect use. */
public final class Main {

	static final String USAGE = String.join("\n", "Usage: java -jar jreupgrader.jar <command>",
			"       java -jar jreupgrader.jar --help", "",
			"This version has no commands yet.");

	private Main() {
	}

	public static void main(String[] args) {
		System.exit(run(args, System.out, System.err));
	}

	static int run(String[] args, PrintStream out, PrintStream err) {
		if (args.length > 0 && args[0].equals("--help")) {
			out.println(USAGE);
			return 0;
		}
		if (args.length > 0) {
			err.println("jreupgrader: unknown command " + args[0]);
		}
		err.println(USAGE);
		return 2;
	}
}
