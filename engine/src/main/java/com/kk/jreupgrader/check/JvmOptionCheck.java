package com.kk.jreupgrader.check;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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

	private static final Pattern LINE_END = Pattern.compile("\\r\\n|\\r|\\n");

	private static final String IGNORE = "-XX:+IgnoreUnrecognizedVMOptions";

	/** An installer can be a script with an archive at its end. */
	private static final long LARGEST_FILE = 10_000_000;

	/** The comments of each kind of file. */
	private static final Pattern XML = Pattern.compile("(?s)<!--.*?-->");
	private static final Pattern INI = Pattern.compile("(?dm)^[ \\t]*[#;][^\\r\\n]*");
	private static final Pattern BATCH = Pattern.compile("(?dim)((^|[ \\t@(&|])rem(?=\\s|$)|^[ \\t@(]*::)[^\\r\\n]*");

	/** Also for PowerShell. It matches text in quotes too, because a "#" there does not start a comment. */
	private static final Pattern SHELL = Pattern
			.compile("(?s)<#.*?#>|\"[^\"\\r\\n]*\"|'[^'\\r\\n]*'|(?<![^\\s;])#[^\\r\\n]*");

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

	static void run(List<StartFile> files, List<Finding> findings) {
		for (StartFile file : files) {
			try {
				search(file, read(file.file()), findings);
			} catch (IOException e) {
				findings.add(new Finding(FindingType.UNREADABLE_START_FILE, "Start file " + file.file()
						+ " is not searched for JVM options: " + BundleClasses.reason(e)));
			}
		}
	}

	/** An option has only ASCII characters, so for most encodings it is sufficient that no byte is an error. */
	private static String read(Path file) throws IOException {
		if (Files.size(file) > LARGEST_FILE) {
			throw new IOException("it is larger than 10 MB");
		}
		byte[] bytes = Files.readAllBytes(file);
		boolean utf16 = bytes.length > 1 && (bytes[0] == (byte) 0xfe && bytes[1] == (byte) 0xff
				|| bytes[0] == (byte) 0xff && bytes[1] == (byte) 0xfe);
		return new String(bytes, utf16 ? StandardCharsets.UTF_16 : StandardCharsets.ISO_8859_1);
	}

	private static void search(StartFile file, String content, List<Finding> findings) {
		String text = withoutComments(file, content);
		boolean ignores = text.contains(IGNORE);
		// The launcher of Eclipse, which reads the options after -vmargs, tells Java the same.
		boolean launcher = file.type().equals(StartFile.INI)
				&& text.lines().anyMatch(line -> line.strip().equals("-vmargs"));
		Map<FindingType, Map<String, Set<Long>>> found = new EnumMap<>(FindingType.class);
		Set<String> before = new HashSet<>();
		long number = 1;
		int counted = 0;
		for (Matcher option = OPTION.matcher(text); option.find(); counted = option.start()) {
			number += LINE_END.matcher(text.substring(counted, option.start())).results().count();
			FindingType type = type(option.group(), before, ignores || launcher);
			if (type != null) {
				found.computeIfAbsent(type, t -> new TreeMap<>()).computeIfAbsent(option.group(), o -> new TreeSet<>())
						.add(number);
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

	/** Replaces each comment with spaces, so that the numbers of the lines stay correct. */
	private static String withoutComments(StartFile file, String text) {
		return comments(file).matcher(text).replaceAll(found -> "\"'".indexOf(found.group().charAt(0)) >= 0
				? Matcher.quoteReplacement(found.group()) : found.group().replaceAll("[^\r\n]", " "));
	}

	private static Pattern comments(StartFile file) {
		return switch (file.type()) {
			case StartFile.INI -> INI;
			case StartFile.SCRIPT -> file.file().getFileName().toString().matches("(?i).*\\.(bat|cmd)") ? BATCH : SHELL;
			default -> XML;
		};
	}
}
