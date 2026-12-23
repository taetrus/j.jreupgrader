package com.kk.jreupgrader;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import com.kk.jreupgrader.check.ReadinessCheck;
import com.kk.jreupgrader.check.ReadinessReport;
import com.kk.jreupgrader.check.Severity;

/** Command line of the engine. Exit codes: 0 success, 1 failure, 2 incorrect use. */
public final class Main {

	static final String USAGE = String.join("\n", "Usage: java -jar jreupgrader.jar <command>", "",
			"  check <workspace> [-o <folder>] [--eclipse-home <folder>]",
			"      Lists what blocks the upgrade of the application in an Eclipse workspace to Java 21.",
			"      Changes nothing in the application. Writes readiness-report.md and readiness-report.json",
			"      to the folder of -o, or to the current folder. --eclipse-home is the Eclipse installation,",
			"      for a target platform that uses ${eclipse_home}.",
			"  --help");

	/** The command line is not correct. */
	private static final class UsageException extends Exception {
		UsageException(String message) {
			super(message);
		}
	}

	private Main() {
	}

	public static void main(String[] args) {
		System.exit(run(args, System.out, System.err));
	}

	static int run(String[] args, PrintStream out, PrintStream err) {
		try {
			if (args.length == 0) {
				throw new UsageException(null);
			}
			List<String> rest = List.of(args).subList(1, args.length);
			switch (args[0]) {
				case "check" -> check(rest, out);
				case "--help" -> out.println(USAGE);
				default -> throw new UsageException("unknown command " + args[0]);
			}
			return 0;
		} catch (UsageException e) {
			if (e.getMessage() != null) {
				err.println("jreupgrader: " + e.getMessage());
			}
			err.println(USAGE);
			return 2;
		} catch (IOException | RuntimeException e) {
			// The message of other exceptions is often only a path.
			err.println("jreupgrader: " + (e.getClass() == IOException.class ? e.getMessage() : e.toString()));
			return 1;
		}
	}

	private static void check(List<String> args, PrintStream out) throws IOException, UsageException {
		Path folder = Path.of("");
		Path eclipseHome = null;
		List<Path> workspaces = new ArrayList<>();
		Iterator<String> rest = args.iterator();
		while (rest.hasNext()) {
			String arg = rest.next();
			switch (arg) {
				case "-o" -> folder = folderOption(arg, rest);
				case "--eclipse-home" -> eclipseHome = folderOption(arg, rest);
				default -> {
					if (arg.startsWith("-")) {
						throw new UsageException("unknown option " + arg);
					}
					workspaces.add(Path.of(arg));
				}
			}
		}
		if (workspaces.size() != 1) {
			throw new UsageException("check needs one workspace");
		}
		Path workspace = workspaces.get(0).toAbsolutePath().normalize();
		ReadinessReport report = ReadinessCheck.run(workspace, eclipseHome);
		refuseInside(workspace, folder);
		for (Path project : report.projectFolders()) {
			refuseInside(project, folder);
		}
		Files.createDirectories(folder.toAbsolutePath());
		Path text = folder.resolve("readiness-report.md");
		Path json = folder.resolve("readiness-report.json");
		Files.writeString(text, report.toMarkdown());
		Files.writeString(json, report.toJson());
		out.printf("%d bundle(s). Findings: %d block(s) the upgrade, %d need(s) a change, %d for information.%n",
				report.bundles().size(), report.count(Severity.BLOCKS), report.count(Severity.NEEDS_CHANGE),
				report.count(Severity.INFORMATION));
		out.println("This version does not check everything. See \"Not checked yet\" in the report.");
		out.println("Wrote " + text + " and " + json);
	}

	private static Path folderOption(String option, Iterator<String> rest) throws UsageException {
		if (!rest.hasNext()) {
			throw new UsageException(option + " needs a folder");
		}
		return Path.of(rest.next());
	}

	/** The check changes nothing in the application, so its reports must go to a different place. */
	private static void refuseInside(Path protectedFolder, Path folder) throws IOException, UsageException {
		Path existing = folder.toAbsolutePath().normalize();
		while (existing != null && !Files.exists(existing)) {
			existing = existing.getParent();
		}
		Path real = protectedFolder.toRealPath();
		if (existing != null && existing.toRealPath().startsWith(real)) {
			throw new UsageException("the reports cannot go into " + real);
		}
	}
}
