package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.scan.TestWorkspace;

/** The search for JVM options that Java 21 refuses, in the files that start an application. */
class JvmOptionCheckTest extends TychoFixture {

	static final String REFUSED = "jvm-option-refused";
	static final String WARNING = "jvm-option-warning";

	/** The places of each option in the findings with this id, for example "run.sh:3". */
	Map<String, List<String>> options(String id) throws IOException {
		findings(id, id.equals(REFUSED) ? "blocks" : "information");
		Map<String, List<String>> options = new TreeMap<>();
		Json.asList(json().get("findings")).stream().filter(f -> id.equals(Json.getString(f, "id")))
				.flatMap(f -> Json.asList(Json.get(f, "uses")).stream())
				.forEach(use -> options.merge(Json.getString(use, "name"),
						Json.asList(Json.get(use, "classes")).stream().map(String::valueOf).toList(),
						(a, b) -> Stream.concat(a.stream(), b.stream()).toList()));
		return options;
	}

	static String vmArguments(String value) {
		return "\n<stringAttribute key=\"org.eclipse.jdt.launching.VM_ARGUMENTS\" value=\"" + value + "\"/>\n";
	}

	@Test
	void anOptionInALaunchConfigurationBlocksTheUpgrade() throws IOException {
		Path app = ws.bundle("com.x.app", "com.x.app");
		Path file = app.resolve("App.launch");
		TestWorkspace.write(file, launch(CheckTest.OSGI, vmArguments("-Xmx1g&#10;-XX:MaxPermSize=256m -Dx=y")));
		check();

		assertEquals(Map.of("-XX:MaxPermSize", List.of("App.launch:2")), options(REFUSED));
		assertEquals(List.of("`" + file + "` has JVM options that Java 21 refuses. Java 21 does not start with them."),
				findings(REFUSED, "blocks"));
		assertHas(text(), "\n - `-XX:MaxPermSize` in `App.launch:2`\n");
	}

	/** The options that failed in the tests of the spec, and options that Java 21 accepts. */
	@Test
	void onlyOptionsThatJava21RefusesBlockTheUpgrade() throws IOException {
		ws.launch("App", launch(CheckTest.OSGI, vmArguments("-XX:MaxPermSize=256m -XX:PermSize=64m -XX:+UseConcMarkSweepGC"
				+ " -XX:+UseParNewGC -XX:+AggressiveOpts &quot;-Djava.endorsed.dirs=C:\\a b&quot; -Djava.ext.dirs=lib"
				+ " -Xbootclasspath/p:patch.jar -Xincgc -d64 -Xrunhprof:cpu=samples -Xoss1m")
				+ vmArguments("-Xmx1g -Xss1m -XX:+UseG1GC -XX:MaxMetaspaceSize=256m -XX:MaxPermSizeOfMine=1 -Dx-XX:PermSize=1"
						+ " -Xbootclasspath/a:more.jar -Xrunjdwp:transport=dt_socket -Djava.ext.dirs.of.mine=x -Djava.ext.dirs"
						+ " -Djava.ext.dirs= -Djava.locale.providers=COMPAT -Dd64=x word-d64 --add-opens=java.base/java.lang=x")));
		check();

		List<String> place = List.of("App.launch:2");
		Map<String, List<String>> expected = new TreeMap<>();
		Stream.of("-XX:MaxPermSize", "-XX:PermSize", "-XX:+UseConcMarkSweepGC", "-XX:+UseParNewGC", "-XX:+AggressiveOpts",
				"-Djava.endorsed.dirs", "-Djava.ext.dirs", "-Xbootclasspath/p", "-Xincgc", "-d64", "-Xrunhprof", "-Xoss")
				.forEach(option -> expected.put(option, place));
		assertEquals(expected, options(REFUSED));
	}

	@Test
	void optionsInCommentsOfAProductFileAreNotFindings() throws IOException {
		TestWorkspace.write(ws.bundle("com.x.app", "com.x.app").resolve("x.product"), """
				<product>
				<!-- -XX:PermSize=1 --> <launcherArgs>
				<vmArgs>-Xmx1g
				-XX:MaxPermSize=256m</vmArgs>
				<!-- <vmArgsMac>-XX:PermSize=64m
				-XX:MaxPermSize=128m</vmArgsMac> -->
				<vmArgsWin>-XX:MaxPermSize=512m -XX:+UseParNewGC</vmArgsWin>
				</launcherArgs></product>
				""");
		check();

		assertEquals(Map.of("-XX:MaxPermSize", List.of("x.product:4", "x.product:7"), "-XX:+UseParNewGC",
				List.of("x.product:7")), options(REFUSED));
		assertHas(findings(REFUSED, "blocks").get(0), "The launcher of Eclipse ignores some of them, but the command `java`"
				+ " does not.");
	}

	@Test
	void launcherFilesAndStartScriptsAreSearchedWithoutTheirComments() throws IOException {
		Path app = ws.bundle("com.x.app", "com.x.app");
		TestWorkspace.write(app.resolve("rcp/app.ini"), """
				# for a launcher that is not from Eclipse
				#-XX:PermSize=1
				  ; -XX:PermSize=2
				-XX:MaxPermSize=3m
				""");
		TestWorkspace.write(app.resolve("run.bat"), """
				@echo off\r
				@REM java -XX:PermSize=1\r
				if not exist x rem -XX:PermSize=2\r
				:: -XX:PermSize=3\r
				if exist x (rem -XX:PermSize=4\r
				cd lib & rem -XX:PermSize=5\r
				set OPTS=-XX:MaxPermSize=6m\r
				remote.exe a::b # %OPTS% -XX:MaxPermSize=7m -XX:MaxPermSize=8m\r
				""");
		String shell = """
				#!/bin/sh
				# java -XX:PermSize=1
				  # -XX:PermSize=2
				cd lib;# -XX:PermSize=3
				echo "a # b" 'c # d' $# -XX:MaxPermSize=5m # -XX:PermSize=5
				OPTS=${OPTS:--XX:MaxPermSize=6m}
				""";
		TestWorkspace.write(app.resolve("run.sh"), shell);
		TestWorkspace.write(app.resolve("run.command"), shell);
		TestWorkspace.write(app.resolve("Contents/MacOS/run"), shell);
		TestWorkspace.write(app.resolve("run.ps1"), """
				<# java -XX:PermSize=1
				   java -XX:PermSize=2 #>
				# -XX:PermSize=3
				javac "-J-XX:MaxPermSize=4m" # -XX:PermSize=4
				""");
		TestWorkspace.write(app.resolve("RUN.CMD"), "java -XX:MaxPermSize=1m");
		TestWorkspace.write(app.resolve("README"), "Start it with -XX:PermSize=1");
		TestWorkspace.write(app.resolve("notes.txt"), "#!/bin/sh\njava -XX:PermSize=1");
		check();

		assertEquals(Map.of("-XX:MaxPermSize", List.of("run:5", "run:6", "RUN.CMD:1", "app.ini:4", "run.bat:7", "run.bat:8",
				"run.command:5", "run.command:6", "run.ps1:4", "run.sh:5", "run.sh:6").stream().sorted().toList()),
				sorted(options(REFUSED)));
		assertEquals(List.of(), json().get("waysToStart"));
		assertEquals(List.of(), findings("other-launch", "information"));
	}

	/** The order of files is different on Windows, which ignores the case. */
	static Map<String, List<String>> sorted(Map<String, List<String>> options) {
		options.replaceAll((option, places) -> places.stream().sorted().toList());
		return options;
	}

	@Test
	void optionsThatOnlyGiveAWarningAreForInformation() throws IOException {
		Path file = ws.bundle("com.x.app", "com.x.app").resolve("run.sh");
		TestWorkspace.write(file, """
				java -XX:+PrintGCDetails -XX:-PrintGCDetails -Xloggc:gc.log -Xverify:none -Xverify:all -Djava.compiler=NONE
				java -Xprof
				""");
		check();

		assertEquals(Map.of(), options(REFUSED));
		assertEquals(Map.of("-XX:+PrintGCDetails", List.of("run.sh:1"), "-Xloggc", List.of("run.sh:1"), "-Xverify:none",
				List.of("run.sh:1"), "-Djava.compiler", List.of("run.sh:1"), "-Xprof", List.of("run.sh:2")), options(WARNING));
		assertEquals(List.of("`" + file + "` has JVM options that Java 21 ignores or gives a warning for. Java 21 starts with"
				+ " them."), findings(WARNING, "information"));
	}

	/** Java 21 then ignores the options that it does not know, but it still refuses some others. */
	@Test
	void unknownOptionsCanBeIgnored() throws IOException {
		Path app = ws.bundle("com.x.app", "com.x.app");
		String options = "java -XX:MaxPermSize=1m -Djava.ext.dirs=lib";
		TestWorkspace.write(app.resolve("a.sh"), options + " -XX:+IgnoreUnrecognizedVMOptions\n");
		TestWorkspace.write(app.resolve("b.sh"), options + " # -XX:+IgnoreUnrecognizedVMOptions\n");
		check();

		assertEquals(Map.of("-Djava.ext.dirs", List.of("a.sh:1", "b.sh:1"), "-XX:MaxPermSize", List.of("b.sh:1")),
				options(REFUSED));
		assertEquals(Map.of("-XX:MaxPermSize", List.of("a.sh:1")), options(WARNING));
		assertEquals(List.of("`" + app.resolve("a.sh") + "` has JVM options that Java 21 ignores or gives a warning for."
				+ " The file also has `-XX:+IgnoreUnrecognizedVMOptions`. Java 21 can refuse these options in a command"
				+ " without it."), findings(WARNING, "information"));
	}

	/** The launcher of Eclipse tells Java to ignore the options that it does not know. */
	@Test
	void theEclipseLauncherStartsJavaWithUnknownOptions() throws IOException {
		TestWorkspace.write(ws.bundle("com.x.app", "com.x.app").resolve("app.ini"),
				"-startup\nx.jar\n-vmargs\n-XX:MaxPermSize=1m\n-Djava.ext.dirs=lib\n-XX:hashCode=5\n");
		check();

		assertEquals(Map.of("-Djava.ext.dirs", List.of("app.ini:5"), "-XX:hashCode", List.of("app.ini:6")), options(REFUSED));
		assertEquals(Map.of("-XX:MaxPermSize", List.of("app.ini:4")), options(WARNING));
		assertHas(findings(WARNING, "information").get(0), "On macOS, the launcher of Eclipse starts Java 21 with them. This is"
				+ " not tested on Windows, so start the application there with Java 21.");
	}

	@Test
	void systemPropertiesWithoutAValueAreNotFindings() throws IOException {
		Path app = ws.bundle("com.x.app", "com.x.app");
		TestWorkspace.write(app.resolve("App.launch"), launch(CheckTest.OSGI, vmArguments("-Xmx1g -Djava.ext.dirs=")));
		TestWorkspace.write(app.resolve("x.product"), "<product><vmArgs>-Djava.ext.dirs=</vmArgs></product>");
		TestWorkspace.write(app.resolve("run.sh"), "java '-Djava.ext.dirs=' \"-Djava.ext.dirs=\" -Djava.ext.dirs=\"\" -jar x\n"
				+ "java -Djava.ext.dirs=\"/a b\" -jar x\njava '-Djava.ext.dirs=/a b'\njava -Djava.ext.dirs=");
		check();
		assertEquals(Map.of("-Djava.ext.dirs", List.of("run.sh:2", "run.sh:3")), options(REFUSED));
	}

	/** The time must not grow with the square of the number of options. */
	@Test
	void aLargeFileWithManyOptionsIsSearchedInAShortTime() throws IOException {
		TestWorkspace.write(ws.bundle("com.x.app", "com.x.app").resolve("run.sh"),
				"java -XX:MaxPermSize=1m\r\n".repeat(150_000) + "java -XX:-BytecodeVerificationRemote\n".repeat(50_000));
		assertTimeoutPreemptively(Duration.ofSeconds(10), () -> check());

		assertEquals(150_000, options(REFUSED).get("-XX:MaxPermSize").size());
		assertEquals("run.sh:200000", options(REFUSED).get("-XX:-BytecodeVerificationRemote").getLast());
	}

	@Test
	void diagnosticOptionsNeedAnotherOption() throws IOException {
		Path app = ws.bundle("com.x.app", "com.x.app");
		TestWorkspace.write(app.resolve("a.sh"), "java -XX:-BytecodeVerificationRemote -XX:hashCode=5\n");
		TestWorkspace.write(app.resolve("b.sh"), "java -XX:+UnlockDiagnosticVMOptions -XX:-BytecodeVerificationRemote"
				+ " -XX:+UnlockExperimentalVMOptions -XX:hashCode=5\n");
		TestWorkspace.write(app.resolve("tooLate.sh"), "java -XX:hashCode=5 -XX:+UnlockExperimentalVMOptions\n");
		check();

		assertEquals(Map.of("-XX:-BytecodeVerificationRemote", List.of("a.sh:1"), "-XX:hashCode",
				List.of("a.sh:1", "tooLate.sh:1")), options(REFUSED));
		assertEquals(Map.of(), options(WARNING));
	}

	@Test
	void textInAnotherEncodingIsSearched() throws IOException {
		Path app = ws.bundle("com.x.app", "com.x.app");
		String text = "\ufeff# \u015f\r\n# -XX:PermSize=1\r\njava -XX:MaxPermSize=1m\r\n";
		for (Charset charset : List.of(StandardCharsets.UTF_16LE, StandardCharsets.UTF_16BE, StandardCharsets.UTF_8)) {
			Files.write(app.resolve(charset + ".ps1"), text.getBytes(charset));
		}
		// In this encoding, the three dots are a character that some methods of Java read as the end of a line.
		Files.write(app.resolve("run.sh"), "OPTS='\u2026 # -XX:MaxPermSize=1m'\njava -XX:MaxPermSize=1m"
				.getBytes(Charset.forName("windows-1254")));
		check();

		assertEquals(Map.of("-XX:MaxPermSize", List.of("UTF-16BE.ps1:3", "UTF-16LE.ps1:3", "UTF-8.ps1:3", "run.sh:1",
				"run.sh:2")), sorted(options(REFUSED)));
	}

	@Test
	void veryLargeFilesAreNotSearched() throws IOException {
		Path app = ws.bundle("com.x.app", "com.x.app");
		TestWorkspace.write(app.resolve("a.sh"), "java -XX:MaxPermSize=1m");
		Files.write(app.resolve("install.sh"), new byte[10_000_001]);
		check();

		assertEquals(Map.of("-XX:MaxPermSize", List.of("a.sh:1")), options(REFUSED));
		assertEquals(List.of("Start file " + app.resolve("install.sh")
				+ " is not searched for JVM options: it is larger than 10 MB"), findings("unreadable-start-file", "needs-change"));
	}

	@Test
	void startFilesWithoutReadAccessAreFindings() throws IOException {
		Path app = ws.bundle("com.x.app", "com.x.app");
		for (String name : List.of("closed", "closed.sh")) {
			TestWorkspace.write(app.resolve(name), "java -XX:MaxPermSize=1m");
			app.resolve(name).toFile().setReadable(false);
			assumeFalse(Files.isReadable(app.resolve(name)));
		}
		check();

		assertEquals(Stream.of("closed", "closed.sh").map(name -> "Start file " + app.resolve(name)
				+ " is not searched for JVM options: AccessDeniedException").toList(),
				findings("unreadable-start-file", "needs-change"));
	}

	/** Eclipse can keep a launch configuration of the application anywhere, also one for its tests. */
	@Test
	void onlyTheStartFilesOfATychoApplicationAreSearched() throws IOException {
		String option = "java -XX:MaxPermSize=1m\n";
		root("4.0.13", "com.x.app");
		Path module = bundle("com.x.app", "");
		inWorkspace(module);
		TestWorkspace.write(app.resolve("scripts/root.sh"), option);
		TestWorkspace.write(module.resolve("module.bat"), option);
		TestWorkspace.write(module.resolve("target/products/copy.bat"), option);
		TestWorkspace.write(app.resolve("old/pom.xml"), "<project/>");
		TestWorkspace.write(app.resolve("old/old.sh"), option);
		Path other = ws.bundle("com.x.other", "com.x.other");
		TestWorkspace.write(other.resolve("other.ini"), option);
		TestWorkspace.write(other.resolve("other.product"), "<product><vmArgs>" + option + "</vmArgs></product>");
		ws.launch("Tests", launch("org.eclipse.pde.ui.JunitLaunchConfig", vmArguments("-XX:MaxPermSize=1m")));
		checkApplication("--workspace", ws.root.toString());

		assertEquals(Map.of("-XX:MaxPermSize", List.of("Tests.launch:2", "module.bat:1", "root.sh:1")),
				sorted(options(REFUSED)));
		assertEquals(List.of(), json().get("waysToStart"));
		assertEquals(2, findings("other-launch", "information").size());
	}

	@Test
	void theTextFormHasEachPlace() throws IOException {
		TestWorkspace.write(ws.bundle("com.x.app", "com.x.app").resolve("run.sh"), "java -XX:MaxPermSize=1m\n".repeat(7));
		check();
		assertHas(text(), "\n - `-XX:MaxPermSize` in `run.sh:1`, `run.sh:2`, `run.sh:3`, `run.sh:4`, `run.sh:5`, `run.sh:6`,"
				+ " `run.sh:7`\n");
	}

	/** The first line is from a script of Homebrew. */
	@Test
	void optionsOfOtherProgramsAreNotFindings() throws IOException {
		TestWorkspace.write(ws.bundle("com.x.app", "com.x.app").resolve("run.sh"), """
				git tag --list --sort=-version:refname
				tool --version: --d64 x-d64 -d64k --noverify
				nuget install x -version:1.2.3
				java -version:1.8 -jar x.jar
				""");
		check();
		assertEquals(Map.of("-version:", List.of("run.sh:4")), options(REFUSED));
		assertEquals(Map.of(), options(WARNING));
	}
}
