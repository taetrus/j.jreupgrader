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
import com.kk.jreupgrader.check.UsageException;

/** Command line of the engine. Exit codes: 0 success, 1 failure, 2 incorrect use. */
public final class Main {

	static final String USAGE = String.join("\n", "Usage: java -jar jreupgrader.jar <command>", "",
			"  check <application> [-o <folder>] [--workspace <folder>] [--eclipse-home <folder>]",
			"        [--maven-repository <folder>]",
			"      Lists what blocks the upgrade of an application to Java 21. The application is an Eclipse",
			"      workspace, or the root folder of a Maven build with Tycho. Changes nothing in the application.",
			"      Writes these files to the folder of -o, or to the current folder:",
			"        readiness-report.md and readiness-report.json: the full report. It is private.",
			"        summary-to-share.txt: a short summary. Read it completely before you share it.",
			"      --workspace is the Eclipse workspace of a Tycho application, to compare the two.",
			"      --eclipse-home is the Eclipse installation, for a target platform that uses ${eclipse_home}.",
			"      --maven-repository is the local Maven repository, if it is not the one in the Maven settings.",
			"  --help");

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
		Path workspace = null;
		Path eclipseHome = null;
		Path mavenRepository = null;
		List<Path> applications = new ArrayList<>();
		Iterator<String> rest = args.iterator();
		while (rest.hasNext()) {
			String arg = rest.next();
			switch (arg) {
				case "-o" -> folder = folderOption(arg, rest);
				case "--workspace" -> workspace = folderOption(arg, rest).toAbsolutePath().normalize();
				case "--eclipse-home" -> eclipseHome = folderOption(arg, rest);
				case "--maven-repository" -> mavenRepository = folderOption(arg, rest).toAbsolutePath().normalize();
				default -> {
					if (arg.startsWith("-")) {
						throw new UsageException("unknown option " + arg);
					}
					applications.add(Path.of(arg));
				}
			}
		}
		if (applications.size() != 1) {
			throw new UsageException("check needs one application");
		}
		ReadinessReport report = ReadinessCheck.run(applications.get(0).toAbsolutePath().normalize(), workspace, eclipseHome,
				mavenRepository);
		for (Path read : report.readFolders()) {
			refuseInside(read, folder);
		}
		Files.createDirectories(folder.toAbsolutePath());
		Path text = folder.resolve("readiness-report.md");
		Path json = folder.resolve("readiness-report.json");
		Path summary = folder.resolve(ReadinessReport.SUMMARY_FILE);
		Files.writeString(text, report.toMarkdown());
		Files.writeString(json, report.toJson());
		Files.writeString(summary, report.toSummary());
		out.printf("%d bundle(s). Findings: %d block(s) the upgrade, %d need(s) a change, %d for information.%n",
				report.bundles().size(), report.count(Severity.BLOCKS), report.count(Severity.NEEDS_CHANGE),
				report.count(Severity.INFORMATION));
		out.println("This version does not check everything. See \"Not checked yet\" in the report.");
		out.println("Wrote " + text + " and " + json + ". They are private.");
		out.println("Wrote " + summary + ". Read it completely before you share it.");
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
