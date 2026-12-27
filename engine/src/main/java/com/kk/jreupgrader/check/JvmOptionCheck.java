package com.kk.jreupgrader.check;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.kk.pde2tycho.scan.StartFile;

/**
 * Finds JVM options that Java 21 refuses, in the files that start the application. It searches the text and does not run a
 * script, so it also finds an option in a part that never runs.
 */
final class JvmOptionCheck {

	/**
	 * An option without its value. A system property that has a value keeps the "=", because Java 21 accepts some of them
	 * without one. "-J" is before an option for tools such as javac, and ":-" is before a default value in a shell script.
	 */
	private static final Pattern OPTION = Pattern.compile("((?<![\\w-])|(?<=:-|-J))-(XX:[+-]?\\w+|X[a-z]+(/[a-z]|:none)?"
			+ "|D[\\w.]+(=(?!\\s|$|<|[\"']([\\s\"'>]|/>|$)))?|agentlib:\\w+"
			+ "|(d32|d64|noverify|(no-)?jre-restrict-search)(?![\\w-])|version:(?=1\\.[5-8]))");

	private static final String IGNORE = "-XX:+IgnoreUnrecognizedVMOptions";

	/** What Java 21 does with each option in the list. The list explains the words. */
	private static final Map<String, String> RESULTS = new HashMap<>();

	static {
		JavaApis.readList("java-21-jvm-options.txt", words -> {
			Matcher option = OPTION.matcher(words[1]);
			if (!words[0].equals("#") && option.lookingAt()) {
				RESULTS.put(option.group(), words[0]);
			}
		});
	}

	private JvmOptionCheck() {
	}

	/** The option as developers write it, without a value. Returns null for an option that is not in the list. */
	static String publicName(String option) {
		return RESULTS.containsKey(option) ? option.replaceFirst("=$", "") : null;
	}

	static void run(StartFileText startFile, List<Finding> findings) {
		StartFile file = startFile.file;
		String text = startFile.text;
		boolean ignores = text.contains(IGNORE);
		// The launcher of Eclipse, which reads the options after -vmargs, tells Java the same.
		boolean launcher = file.type().equals(StartFile.INI)
				&& text.lines().anyMatch(line -> line.strip().equals("-vmargs"));
		Map<FindingType, Map<String, Set<Integer>>> found = new EnumMap<>(FindingType.class);
		Set<String> before = new HashSet<>();
		for (Matcher option = OPTION.matcher(text); option.find();) {
			FindingType type = type(option.group(), before, ignores || launcher);
			if (type != null) {
				found.computeIfAbsent(type, t -> new TreeMap<>()).computeIfAbsent(option.group(), o -> new TreeSet<>())
						.add(startFile.line(option.start()));
			}
			before.add(option.group());
		}
		found.forEach((type, options) -> findings.add(new Finding(type, "`" + file.file() + "` has JVM options that Java 21 "
				+ (type == FindingType.JVM_OPTION_REFUSED ? "refuses. Java 21 does not start with them."
						+ (file.type().equals(StartFile.PRODUCT)
								? " The launcher of Eclipse ignores some of them, but the command `java` does not." : "")
						: "ignores or gives a warning for. " + (ignores ? "The file also has `" + IGNORE
								+ "`. Java 21 can refuse these options in a command without it."
								: launcher ? "On macOS, the launcher of Eclipse starts Java 21 with them. This is not tested on"
										+ " Windows, so start the application there with Java 21."
								: "Java 21 starts with them.")),
				options.entrySet().stream().map(option -> new Use(publicName(option.getKey()),
						option.getValue().stream().map(line -> file.file().getFileName() + ":" + line).toList())).toList(),
				options.entrySet().stream().flatMap(option -> option.getValue().stream().map(line -> new Fact(null, option.getKey())))
						.toList())));
	}

	/** Returns null if Java 21 accepts the option, also because of an option {@code before} it. */
	private static FindingType type(String option, Set<String> before, boolean ignoresUnknown) {
		return switch (RESULTS.getOrDefault(option, "accepted")) {
			case "refused" -> FindingType.JVM_OPTION_REFUSED;
			case "unknown" -> ignoresUnknown ? FindingType.JVM_OPTION_WARNING : FindingType.JVM_OPTION_REFUSED;
			case "diagnostic" -> before.contains("-XX:+UnlockDiagnosticVMOptions") ? null : FindingType.JVM_OPTION_REFUSED;
			case "experimental" -> before.contains("-XX:+UnlockExperimentalVMOptions") ? null : FindingType.JVM_OPTION_REFUSED;
			case "warning" -> FindingType.JVM_OPTION_WARNING;
			default -> null;
		};
	}
}
