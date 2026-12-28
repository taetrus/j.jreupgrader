package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;

import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.scan.TestWorkspace;

/**
 * Starts the Java 21 that runs this test with each option in the list, and compares what it does with the report. This
 * proves that the list has no option that Java 21 accepts. It cannot show an option that the list does not have.
 */
class JvmOptionListIT extends CheckFixture {

	private static final Path LIST = Path.of("src/main/resources/com/kk/jreupgrader/check/java-21-jvm-options.txt");
	private static final String IGNORE = "-XX:+IgnoreUnrecognizedVMOptions";
	private static final String UNLOCK = "-XX:+UnlockDiagnosticVMOptions -XX:+UnlockExperimentalVMOptions";

	/** The output of each start, by the options. */
	private final Map<String, String> outputs = new ConcurrentHashMap<>();

	/** The options that have one of these words in the list. */
	private static List<String> options(String... words) throws IOException {
		return Files.readAllLines(LIST).stream().map(line -> line.split(" ")).filter(line -> List.of(words).contains(line[0]))
				.map(line -> line[1]).toList();
	}

	/**
	 * What Java 21 does with the options: "refused", "warning" or "accepted". Many starts run at the same time. Without the
	 * small heap, each one reserves a part of the memory of the computer, and Windows then stops some of them.
	 */
	private String start(String options) throws Exception {
		List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx64m"));
		command.addAll(List.of(options.split(" ")));
		command.add("-version");
		Process process = new ProcessBuilder(command).directory(tmp.toFile()).redirectErrorStream(true).start();
		String output = new String(process.getInputStream().readAllBytes());
		outputs.put(options, output);
		if (process.waitFor() != 0) {
			return "refused";
		}
		return output.toLowerCase(Locale.ROOT).contains("warning") ? "warning" : "accepted";
	}

	/** The result of a start for each of the lines. */
	private Map<String, String> started(List<String> lines) throws Exception {
		Map<String, String> results = new TreeMap<>();
		try (ExecutorService threads = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors())) {
			Map<String, Future<String>> starts = new TreeMap<>();
			lines.forEach(line -> starts.put(line, threads.submit(() -> start(line))));
			for (Map.Entry<String, Future<String>> start : starts.entrySet()) {
				results.put(start.getKey(), start.getValue().get());
			}
		}
		return results;
	}

	/** Java can also stop for another reason, for example too little memory. So a failure shows the output of Java. */
	private void assertReportIsCorrect(List<String> lines) throws Exception {
		Map<String, String> started = started(lines);
		Map<String, String> reported = reported(lines);
		assertEquals(List.of(), lines.stream().filter(line -> !started.get(line).equals(reported.get(line)))
				.map(line -> "\n" + line + "\nJava: " + started.get(line) + ", report: " + reported.get(line) + ", output of Java:\n"
						+ outputs.get(line)).toList());
	}

	/** The result that the report has for each of the lines. Each line is in its own script. */
	private Map<String, String> reported(List<String> lines) throws IOException {
		Path project = ws.bundle("com.x.app", "com.x.app");
		Map<String, String> results = new TreeMap<>();
		for (int i = 0; i < lines.size(); i++) {
			TestWorkspace.write(project.resolve(i + ".sh"), "java " + lines.get(i) + " -version");
			results.put(lines.get(i), "accepted");
		}
		check();
		for (Object finding : Json.asList(json().get("findings"))) {
			String id = Json.getString(finding, "id");
			if (id.startsWith("jvm-option-")) {
				for (Object use : Json.asList(Json.get(finding, "uses"))) {
					String place = Json.asList(Json.get(use, "classes")).get(0).toString();
					results.put(lines.get(Integer.parseInt(place.substring(0, place.indexOf('.')))),
							id.substring("jvm-option-".length()));
				}
			}
		}
		return results;
	}

	@Test
	void java21DoesWhatTheReportSaysForEachOption() throws Exception {
		assertEquals("accepted", start("-Xms8m"));
		List<String> options = options("refused", "unknown", "diagnostic", "experimental", "warning");
		assertTrue(options.size() > 600, options.size() + " options");
		assertReportIsCorrect(options);
	}

	@Test
	void anotherOptionDoesNotHelpInEachCase() throws Exception {
		List<String> lines = new ArrayList<>();
		for (String option : options("refused", "diagnostic", "experimental")) {
			lines.add(IGNORE + " " + option);
			lines.add(UNLOCK + " " + option);
		}
		assertReportIsCorrect(lines);
	}

	/** The report has them as a warning, but Java 21 does not print one. */
	@Test
	void java21CanIgnoreTheOptionsThatItDoesNotKnow() throws Exception {
		String line = IGNORE + " " + String.join(" ", options("unknown"));
		assertEquals("accepted", start(line));
		assertEquals(Map.of(line, "warning"), reported(List.of(line)));
	}
}
