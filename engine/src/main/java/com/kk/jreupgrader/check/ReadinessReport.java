package com.kk.jreupgrader.check;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.kk.jreupgrader.check.ExtensionBundle.Estimate;
import com.kk.jreupgrader.check.Fact.OwnerKind;
import com.kk.jreupgrader.check.LauncherScript.Answer;
import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.model.Kind;
import com.kk.pde2tycho.model.Project;
import com.kk.pde2tycho.scan.TargetBundle;

/**
 * What the readiness check found, in a form for people and a form for programs.
 *
 * @param projectFolders the folder of each project of the application, also if the check could not read it
 * @param targetBundles  the target bundles in use that the check could read
 * @param notInUse       the other target bundles that the check could read
 */
public record ReadinessReport(ApplicationSource source, List<Path> projectFolders, List<String> equinoxVersions,
		List<Bundle> bundles, List<TargetBundle> targetBundles, List<TargetBundle> notInUse, List<Project> otherProjects,
		List<WayToStart> waysToStart, List<LauncherScript> launcherScripts, List<Finding> findings) {

	/** The name of the file with the summary, which the full report names. */
	public static final String SUMMARY_FILE = "summary-to-share.txt";

	/** The title of the section, also in the summary. */
	static final String NOT_IN_USE = "Problems in target bundles that are not in use";

	private static final String PRIVATE = "It has names and paths of the application, and places in its code. Do not share it."
			+ " For other people, there is a summary in `" + SUMMARY_FILE + "`. Read it completely before you share it.";

	/** Change this when the extension bundle is there. */
	private static final String EXTENSION_BUNDLE = "The extension bundle does not exist yet, so this is an estimate. It will give"
			+ " back these APIs: JAXB, activation, JAX-WS, SOAP, CORBA, and the parts of `javax.annotation` and `javax.transaction`"
			+ " that Java 8 had. It will export the packages without a version, which is 0.0.0 in OSGi. So it does not help a"
			+ " bundle with a mandatory import that needs a higher version, for example `javax.xml.bind;version=\"2.2\"`. Until the extension bundle is there, the severity of the findings does not change.";

	/** Remove an item when the check covers it. Until then, a report without a blocker is not a permission to upgrade. */
	private static final List<String> NOT_CHECKED_YET = List.of(
			"Start files that are not in a project of the application, or that git does not track, for example a start script on a"
					+ " production computer. They can have JVM options that stop Java 21 from starting, so look at them too. For a"
					+ " Tycho application, the projects are the Maven modules.",
			"JVM options in other files, for example `pom.xml`, `.mvn/jvm.config`, `Info.plist` and `.vbs`, and in the environment"
					+ " variables of a computer.");

	private static final List<String> CANNOT_FIND = List.of("Classes that the code loads by name, for example with `Class.forName`.",
			"Access to JDK internals through reflection, for example `setAccessible`. Java 21 refuses most of it.",
			"Methods that Java 21 does not have, or that can give another result, if a class inherits them through a class in another"
					+ " bundle.",
			"Internal classes that only the Java 8 of one vendor has. The list of APIs comes from OpenJDK.",
			"Classes that are not in the Java 8 runtime, for example those in `tools.jar`.",
			"Wrong versions of the packages that bundles import and export. The check compares only the names. It uses the version of"
					+ " an import only to decide if the extension bundle helps.",
			"Other reasons why the extension bundle does not help. Examples are an import with an attribute such as"
					+ " `bundle-version`, another bundle that exports only a part of the same package, and a class that the jars for"
					+ " the extension bundle do not have.",
			"Problems in another version of a target bundle. The check calculates which versions Maven and p2 choose, but"
					+ " it does not run them.",
			"Target bundles that the application installs while it runs, or that only a file contains that is not in the list of ways"
					+ " to start. Examples are a script with its own `config.ini` file, and a launch configuration of another type."
					+ " The report can say that these bundles are not in use.",
			"Settings of a Maven build that do not come from its files, for example profiles in `settings.xml` or options of the"
					+ " command. They can change the bundles.",
			"Uses of the default charset or of locale data inside a method of another bundle. The report counts them for that"
					+ " bundle, but does not show where the application calls the method.",
			"Such uses through a variable of a parent type, for example `toString` of a `ByteArrayOutputStream` in a variable of"
					+ " the type `OutputStream`.",
			"Values that Swing components format, for example in a `JTable` or a `JFormattedTextField`.",
			"Other uses of locale data, for example names of countries and languages, and the first day of the week.",
			"Code that reads the system property `file.encoding`.",
			"Text outside ASCII in `.properties` files. For a `ResourceBundle`, Java 21 reads a file as UTF-8 if it is valid UTF-8,"
					+ " and Java 8 reads it as ISO-8859-1.",
			"Text outside ASCII in the arguments of a program that the application starts.",
			"A `ConsoleHandler` for the log, if the application replaces `System.err` with a stream in another charset.",
			"A source encoding that a POM gives only to `maven-compiler-plugin`. The report then says that the project has no"
					+ " explicit encoding.",
			"JVM options that Java 21 refuses only with some values, for example `-Xss` with a small size. Also `-XX:-UseG1GC`"
					+ " without another garbage collector.",
			"JVM options that only one kind of processor or operating system has, for example `-XX:UseAVX`. Java 21 refuses them"
					+ " on another kind.",
			"JVM options that Java 8 does not have, for example `--add-modules=java.se.ee`. Java 8 accepts them with"
					+ " `-XX:+IgnoreUnrecognizedVMOptions`, and Java 21 can refuse them.",
			"JVM options that a script puts together from parts, or that a program adds when it starts Java. Also options in UTF-16"
					+ " text without a byte order mark.",
			"`java` commands that the check does not see in a script, for example if the script puts the command together from"
					+ " parts.",
			"Equinox in a jar with a different name, if a script starts this jar. The check decides only from the names of the jars"
					+ " and of the main class if a `java` command starts Equinox.",
			"Problems in source files that changed after the last build. The check reads the compiled classes.",
			"Other problems in code that is not Java, for example in scripts and native libraries.");

	private static final int MOST_CLASSES = 5;

	/** The developer must look at each place of these findings, so the text form does not shorten them. */
	private static final Set<FindingType> ALL_PLACES = Set.of(FindingType.DEFAULT_CHARSET, FindingType.LOCALE_DATA,
			FindingType.JVM_OPTION_REFUSED, FindingType.JVM_OPTION_WARNING);

	/** The folders that belong to the application or the workspace. The check must not write there. */
	public List<Path> readFolders() {
		return Stream.of(source.mavenBuilds().stream(), Stream.ofNullable(source.workspace()),
				projectFolders.stream()).flatMap(f -> f).toList();
	}

	public long count(Severity severity) {
		return findings.stream().filter(f -> f.inUse() && f.severity() == severity).count();
	}

	/** The findings about target bundles that are not in use, the most serious first. */
	List<Finding> findingsNotInUse() {
		return findings.stream().filter(f -> !f.inUse()).sorted(Comparator.comparing(Finding::severity)).toList();
	}

	long scriptsWithOneStart() {
		return launcherScripts.stream().filter(s -> s.exactlyOneStartsEquinox() == Answer.YES).count();
	}

	/** The part that the developer can share. All other forms of the report are private. */
	public String toSummary() {
		return Summary.of(this);
	}

	public String toMarkdown() {
		StringBuilder out = new StringBuilder("# Readiness report\n\n**This report is private.** " + PRIVATE + "\n\n");
		out.append("- Application: ").append(source.isTycho() ? "Tycho application\n" : "PDE application\n");
		source.mavenBuilds().forEach(b -> out.append("- Maven build: ").append(code(b.toString())).append('\n'));
		out.append("- Workspace: ")
				.append(source.workspace() == null ? "not given" : code(source.workspace().toString())).append('\n');
		if (source.isTycho()) {
			out.append("- Tycho: ").append(source.tychoVersions().isEmpty() ? "version not found"
					: source.tychoVersions().stream().map(TychoBuild::describe).collect(Collectors.joining(", ")))
					.append('\n');
		}
		out.append("- Equinox: ").append(equinoxVersions.isEmpty() ? "not found" : String.join(", ", equinoxVersions))
				.append('\n');
		out.append("\n## Not checked yet\n\nThis version of the check does not cover these points:\n\n");
		NOT_CHECKED_YET.forEach(item -> out.append("- ").append(item).append('\n'));
		out.append("\n## What the check cannot find\n\nA test of the application on Java 21 must find these problems:\n\n");
		CANNOT_FIND.forEach(item -> out.append("- ").append(item).append('\n'));
		out.append("\n## Missing APIs and the extension bundle\n\n").append(EXTENSION_BUNDLE)
				.append(" Each use of a missing API below says if the extension bundle gives the API back to the bundle. The table"
						+ " counts only the bundles with a problem that blocks the upgrade or needs a change.\n\n");
		table(out, List.of("Bundles that miss an API", "Extension bundle is sufficient", "Extension bundle is not sufficient"),
				List.of(estimate("Target bundles in use", OwnerKind.TARGET_BUNDLE),
						estimate("Bundles of the application", OwnerKind.BUNDLE_OF_APPLICATION)));
		out.append("\n## Findings\n");
		for (Severity severity : Severity.values()) {
			out.append("\n### ").append(severity.title).append(" (").append(count(severity)).append(")\n\n");
			if (count(severity) == 0) {
				out.append(severity == Severity.BLOCKS
						? "None found, but this version does not check everything. See \"Not checked yet\".\n"
						: "None.\n");
			}
			list(out, findings.stream().filter(f -> f.inUse() && f.severity() == severity).toList());
		}
		List<Finding> others = findingsNotInUse();
		out.append("\n## ").append(NOT_IN_USE).append(" (").append(others.size()).append(")\n\n")
				.append(others.isEmpty() ? "None." : "The check found no way to start that contains these target bundles. So the"
						+ " numbers above do not include these problems. The section \"What the check cannot find\" says when this"
						+ " can be wrong.")
				.append(" Target bundles in use: ").append(targetBundles.size()).append(". Not in use: ").append(notInUse.size())
				.append(". The check calculates which target bundles are in use. The baseline of the upgrade can find more of them.\n")
				.append(others.isEmpty() ? "" : "\n");
		list(out, others);
		out.append("\n## Bundles (").append(bundles.size()).append(")\n\n");
		table(out, List.of("Bundle", "Version", "Execution environment"), bundles.stream()
				.map(b -> List.of(code(b.name()), b.version(), b.executionEnvironments().isEmpty() ? "not declared"
						: String.join(", ", b.executionEnvironments())))
				.toList());
		out.append("\n## Ways to start (").append(waysToStart.size()).append(")\n\n");
		table(out, List.of("Name", "Type", "File"),
				waysToStart.stream().map(w -> List.of(w.name(), w.type(), code(w.file()))).toList());
		out.append("\n## Launcher scripts (").append(launcherScripts.size()).append(")\n\n");
		if (!launcherScripts.isEmpty()) {
			out.append("In ").append(scriptsWithOneStart()).append(" of ").append(launcherScripts.size())
					.append(" scripts, exactly one `java` command starts Equinox. The upgrader will add JVM options only to such a"
							+ " script. Look at the other scripts yourself. A script without a `java` command can start the launcher"
							+ " of the product.\n\n");
		}
		table(out, List.of("Script", "Exactly one starts Equinox", "`java` commands"), launcherScripts.stream()
				.map(s -> List.of(code(s.file()), s.exactlyOneStartsEquinox().text, javaCommands(s))).toList());
		out.append("\n## Projects that are not bundles (").append(otherProjects.size()).append(")\n\n");
		table(out, List.of("Project", "Type", "Folder"),
				otherProjects.stream().map(p -> List.of(p.name(), type(p), code(p.path()))).toList());
		return out.toString();
	}

	private List<String> estimate(String bundles, OwnerKind kind) {
		Estimate estimate = ExtensionBundle.estimate(findings, kind);
		return List.of(bundles, String.valueOf(estimate.sufficient()), String.valueOf(estimate.notSufficient()));
	}

	public String toJson() {
		Map<String, Object> root = new LinkedHashMap<>();
		root.put("private", "This report is private. " + PRIVATE);
		root.put("applicationType", source.isTycho() ? "tycho" : "pde");
		root.put("mavenBuilds", source.mavenBuilds().stream().map(Path::toString).toList());
		root.put("workspace", source.workspace() == null ? null : source.workspace().toString());
		root.put("tychoVersions", source.tychoVersions());
		root.put("equinoxVersions", equinoxVersions);
		root.put("notCheckedYet", NOT_CHECKED_YET);
		root.put("cannotFind", CANNOT_FIND);
		root.put("extensionBundle", EXTENSION_BUNDLE);
		root.put("findings", findings.stream()
				.map(f -> object("id", f.type().id(), "severity", f.severity().id, "inUse", f.inUse(), "text", f.text(), "uses",
						f.uses().stream().map(u -> use(f.type(), u)).toList()))
				.toList());
		root.put("bundles", bundles.stream().map(b -> object("name", b.name(), "version", b.version(),
				"executionEnvironments", b.executionEnvironments(), "path", b.path())).toList());
		root.put("targetBundles",
				Stream.concat(targetBundles(targetBundles, true), targetBundles(notInUse, false)).toList());
		root.put("waysToStart", waysToStart.stream()
				.map(w -> object("name", w.name(), "type", w.type(), "file", w.file())).toList());
		root.put("launcherScripts", launcherScripts.stream()
				.map(s -> object("file", s.file(), "exactlyOneStartsEquinox", s.exactlyOneStartsEquinox().id, "javaCommands",
						s.javaCommands() == null ? null : s.javaCommands().stream()
								.map(c -> object("line", c.line(), "startsEquinox", c.startsEquinox().id)).toList())).toList());
		root.put("otherProjects", otherProjects.stream()
				.map(p -> object("name", p.name(), "type", type(p), "path", p.path())).toList());
		return Json.stringifyPretty(root);
	}

	private static void list(StringBuilder out, List<Finding> findings) {
		for (Finding finding : findings) {
			out.append("- ").append(finding.text()).append('\n');
			finding.uses().forEach(use -> out.append("  - ").append(code(use.name()))
					.append(use.classes().isEmpty() ? "" : " in " + classes(finding.type(), use.classes()))
					.append(!ExtensionBundle.MISSING_APIS.contains(finding.type()) ? ""
							: use.givenBack() ? " (extension bundle: yes)" : " (extension bundle: no)")
					.append('\n'));
		}
	}

	private static Map<String, Object> use(FindingType type, Use use) {
		Map<String, Object> out = object("name", use.name(), "classes", use.classes());
		if (ExtensionBundle.MISSING_APIS.contains(type)) {
			out.put("extensionBundleGivesBack", use.givenBack());
		}
		return out;
	}

	private static Stream<Map<String, Object>> targetBundles(List<TargetBundle> bundles, boolean inUse) {
		return bundles.stream().map(
				b -> object("name", b.bsn(), "version", b.version(), "file", b.file().toString(), "inUse", inUse));
	}

	/** The JSON file has all classes. */
	private static String classes(FindingType type, List<String> classes) {
		int most = ALL_PLACES.contains(type) ? classes.size() : MOST_CLASSES;
		String some = classes.stream().limit(most).map(ReadinessReport::code).collect(Collectors.joining(", "));
		return classes.size() <= most ? some : some + " and " + (classes.size() - most) + " more";
	}

	private static String javaCommands(LauncherScript script) {
		if (script.javaCommands() == null) {
			return "not searched";
		}
		return script.javaCommands().isEmpty() ? "none" : script.javaCommands().stream()
				.map(c -> "line " + c.line() + ": " + switch (c.startsEquinox()) {
					case YES -> "starts Equinox";
					case NO -> "does not start Equinox";
					case UNKNOWN -> Answer.UNKNOWN.text;
				}).collect(Collectors.joining(", "));
	}

	private static String type(Project project) {
		return project.kind() == Kind.TARGET ? "target platform" : project.kind().name().toLowerCase(Locale.ROOT);
	}

	private static Map<String, Object> object(Object... keysAndValues) {
		Map<String, Object> out = new LinkedHashMap<>();
		for (int i = 0; i < keysAndValues.length; i += 2) {
			out.put((String) keysAndValues[i], keysAndValues[i + 1]);
		}
		return out;
	}

	private static String code(String text) {
		return "`" + text + "`";
	}

	/** The columns have equal widths, so that the table is also readable as plain text. */
	private static void table(StringBuilder out, List<String> header, List<List<String>> rows) {
		if (rows.isEmpty()) {
			out.append("None.\n");
			return;
		}
		List<List<String>> lines = new ArrayList<>();
		lines.add(header);
		rows.forEach(row -> lines.add(row.stream().map(cell -> cell.replace("|", "\\|")).toList()));
		int[] widths = new int[header.size()];
		for (List<String> line : lines) {
			for (int i = 0; i < widths.length; i++) {
				widths[i] = Math.max(widths[i], line.get(i).length());
			}
		}
		lines.add(1, Arrays.stream(widths).mapToObj("-"::repeat).toList());
		for (List<String> line : lines) {
			for (int i = 0; i < widths.length; i++) {
				out.append("| ").append(line.get(i)).append(" ".repeat(widths[i] - line.get(i).length() + 1));
			}
			out.append("|\n");
		}
	}
}
