package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.scan.TestWorkspace;

/** The list of the scripts of an application, with the "java" commands in each one. */
class LauncherScriptTest extends TychoFixture {

	static final String EQUINOX = "java -jar plugins/org.eclipse.osgi_3.10.102.v20160416-2257.jar";

	Path project;

	@BeforeEach
	void setUpProject() throws IOException {
		project = ws.bundle("com.x.app", "com.x.app");
	}

	void script(String name, String text) throws IOException {
		TestWorkspace.write(project.resolve(name), text);
	}

	/** The commands of each script, for example "3 yes" for a command in line 3 that starts Equinox. */
	Map<String, List<String>> commands() throws IOException {
		Map<String, List<String>> commands = new TreeMap<>();
		for (Object script : Json.asList(json().get("launcherScripts"))) {
			commands.put(Path.of(Json.getString(script, "file")).getFileName().toString(),
					Json.asList(Json.get(script, "javaCommands")).stream()
							.map(c -> Json.stringify(Json.get(c, "line")) + " " + Json.getString(c, "startsEquinox")).toList());
		}
		return commands;
	}

	@Test
	void eachScriptIsListedWithTheLinesOfItsJavaCommands() throws IOException {
		script("run.sh", "#!/bin/sh\njava -version\n" + EQUINOX + " -console\njava -jar \"$JAR\"\n");
		script("product.sh", "./app -data ws\n");
		script("app.ini", "-vmargs\n-Xmx1g\n");
		check();

		assertEquals(Map.of("run.sh", List.of("2 no", "3 yes", "4 unknown"), "product.sh", List.of()), commands());
		assertEquals(List.of(), json().get("waysToStart"));
		assertHas(text(), "\n## Launcher scripts (2)\n");
		assertHas(text(), "\n| `" + project.resolve("product.sh") + "` | no | none |\n");
		assertHas(text(), "\n| `" + project.resolve("run.sh")
				+ "` | not known | line 2: does not start Equinox, line 3: starts Equinox, line 4: not known |\n");
	}

	/** Writes one command in each line of a script, and expects the same answer for all of them. */
	void assertEach(String answer, String script, String... lines) throws IOException {
		script(script, String.join("\n", lines) + "\n");
		check();
		for (int i = 0; i < lines.length; i++) {
			String line = (i + 1) + " ";
			assertEquals(List.of(line + answer), commands().get(script).stream().filter(c -> c.startsWith(line)).toList(),
					lines[i]);
		}
	}

	/** The three classes are in the jars of Equinox. */
	@Test
	void aCommandStartsEquinoxWithItsJarOrItsMainClass() throws IOException {
		assertEach("yes", "run.sh",
				"java -jar org.eclipse.osgi.jar",
				"java -jar ../lib/org.eclipse.osgi-3.17.200.jar -console",
				"java -jar plugins/org.eclipse.equinox.launcher_1.6.400.v20210924-0641.jar -data ws",
				"java -Xmx1g -Dx=y $JAVA_OPTS -jar \"$HOME/my app/plugins/org.eclipse.osgi_$VERSION.jar\"",
				"java -cp lib/a.jar -jar plugins/org.eclipse.equinox.launcher_*.jar",
				"java -cp \"$CP\" org.eclipse.core.runtime.adaptor.EclipseStarter -console",
				"java $JAVA_OPTS -classpath 'a b.jar' org.eclipse.equinox.launcher.Main",
				"java --class-path x.jar --add-opens java.base/java.lang=ALL-UNNAMED org.eclipse.core.launcher.Main");
	}

	@Test
	void aCommandWithAnotherJarOrClassDoesNotStartEquinox() throws IOException {
		assertEach("no", "run.sh",
				"java -version",
				"\"$JAVACMD\" $JAVA_OPTS -version",
				"java -jar tools/app.jar org.eclipse.osgi.jar",
				"java $JAVA_OPTS -jar \"$HOME/tools/app.jar\"",
				"java -jar org.eclipse.osgi_3.10/app.jar",
				"java -cp \"$HOME/lib/a.jar:lib/b.jar\" com.x.Tool org.eclipse.osgi.jar");
	}

	/** The check must not say that such a command does not start Equinox. */
	@Test
	void theCheckSaysThatItDoesNotKnow() throws IOException {
		assertEach("unknown", "run.sh",
				"java -jar $JAR",
				"JAR=plugins/org.eclipse.osgi.jar; java -jar \"$JAR\"",
				"java -jar \"${JAR:-lib/app.jar}\"",
				"java -jar $(ls lib/app.jar)",
				"java -jar `ls lib/app.jar`",
				"java -jar lib/*.jar",
				"java -jar equinox.jar",
				"java -jar lib/osgi.jar",
				"java -jar startup.jar",
				"java -jar plugins/org.eclipse.osgi.services_3.5.0.jar",
				"java -jar",
				"java \"$@\"",
				"java $OPTS com.x.Launcher",
				"java -cp $CP com.x.Launcher",
				"java -cp 'lib/*' com.x.Launcher",
				"java -cp lib/a.jar:plugins/org.eclipse.osgi_3.10.jar com.x.Launcher",
				"java com.x.Launcher",
				"java @options.txt");
	}

	/** The options of the upgrade come directly after "java", so its line counts. */
	@Test
	void aCommandCanContinueOnTheNextLinesAndACommentIsNotACommand() throws IOException {
		script("run.sh", """
				#!/bin/sh
				# java -jar plugins/org.eclipse.osgi.jar
				cd lib # java -jar a.jar
				java -Xmx1g \\
				  -Dx=y \\
				  -jar plugins/org.eclipse.osgi.jar
				exec \\
				  java -jar a.jar # \\
				  -jar plugins/org.eclipse.osgi.jar
				""");
		script("windows-lines.sh", "java -Xmx1g \\\r\n-jar plugins/org.eclipse.osgi.jar\r\n\r\njava -version\r\n");
		check();
		assertEquals(Map.of("run.sh", List.of("4 yes", "8 no"), "windows-lines.sh", List.of("1 yes", "4 no")), commands());
	}

	@Test
	void aCommandCanBeAfterOtherWordsInAShellScript() throws IOException {
		assertEach("yes", "run.sh", Stream.of(
				"/usr/bin/%s &",
				"\"$JAVA_HOME/bin/\"%s",
				"\"$(/usr/libexec/java_home -v 1.8)\"/bin/%s",
				"${JAVA_HOME:+$JAVA_HOME/bin/}%s",
				"jre/bin/java.exe -jar org.eclipse.osgi.jar",
				"\"$JAVACMD\" -jar org.eclipse.osgi.jar",
				"${JAVA:-java} -jar org.eclipse.osgi.jar",
				"$my_java -jar org.eclipse.osgi.jar",
				"cd app; %s",
				"cd app && %s || exit 1",
				"(cd app; exec %s) > log.txt 2>&1",
				"if %s; then",
				"if ! %s; then exit 1; fi",
				"if false; then %s; fi",
				"while true; do %s; done",
				"run() { %s; }",
				"LANG=C OPTS=\"-a -b\" %s",
				"nohup nice -n 10 %s < /dev/null 2> \"$LOG\" &",
				"exec -a app %s",
				"exec arch -x86_64 %s",
				"arch -arch x86_64 %s",
				"/usr/libexec/java_home -v 1.8 --exec %s",
				"function run { %s; }",
				"$(which java) -jar org.eclipse.osgi.jar",
				"\"$JVM\" -jar org.eclipse.osgi.jar",
				"\"$JAVA_HOME/bin/$PROGRAM\" -jar org.eclipse.osgi.jar",
				"java -cp \"$(dirname \"$(cd \"$(dirname \"$(readlink \"$0\")\")\"; pwd)\")\" org.eclipse.equinox.launcher.Main",
				"sudo -u user env A=b %s",
				"RESULT=$(%s | tail -1)",
				"RESULT=\"`%s`\"",
				"echo \"Result: $(cd \"$DIR\"; %s 2>&1)\"")
				.map(line -> line.formatted("java -jar org.eclipse.osgi.jar")).toArray(String[]::new));
	}

	@Test
	void textWithTheWordJavaIsNotACommand() throws IOException {
		script("run.sh", """
				JAVA=/usr/bin/java
				export JAVACMD="$JAVA_HOME/bin/java"
				JAVA=$(command -v java)
				if [ -x "$JAVA_HOME/bin/java" ]; then echo java -jar org.eclipse.osgi.jar; fi
				if ! command -v "$JAVACMD" > /dev/null; then echo "No Java; java -version does not work"; fi
				which java || echo 'Run (java -version)'
				[[ -z $JAVA ]] && brew install java
				case $1 in
				  java) javac -version;;
				  *.java) javaws x;;
				esac
				cp -r src/main/java build/java
				JAVA_OPTS="$JAVA_OPTS -Xmx1g $MORE"
				MESSAGE="java is not installed"
				"$JAVAC" -d bin A.java
				pkill -f "java -jar org.eclipse.osgi.jar"
				ps aux | grep 'java -jar org.eclipse.osgi.jar'
				printf "Start it with java -jar org.eclipse.osgi.jar"
				""");
		check();
		assertEquals(Map.of("run.sh", List.of()), commands());
	}

	@Test
	void aRedirectionIsNotAnArgument() throws IOException {
		assertEach("no", "run.ps1", "java -version *>&1", "java -version *> $log");
		assertEach("no", "run.sh",
				"java -version 2> \"$LOG\"",
				"java -version >$LOG 2>&1",
				"java -version &> $LOG",
				"java -version 2>/dev/null");
	}

	@Test
	void aCommandCanBeAfterOtherWordsInABatchFile() throws IOException {
		assertEach("yes", "run.bat", Stream.of(
				"@%s",
				"\"%%JAVA_HOME%%\\bin\\java.exe\" -jar org.eclipse.osgi.jar",
				"@\"%%JAVA_HOME%%\\bin\\javaw\" -Dx=\"a b\" -jar \"%%~dp0org.eclipse.osgi.jar\"",
				"%%ProgramFiles(x86)%%\\Java\\bin\\%s",
				"JAVA.EXE -jar C:\\app\\plugins\\org.eclipse.osgi_3.10.102.jar",
				"\"%%JAVACMD%%\" -jar org.eclipse.osgi.jar",
				"!JAVA_EXE! -jar org.eclipse.osgi.jar",
				"start \"My App\" /b /d C:\\app %s",
				"start /wait %s",
				"start \"\" \"%%~dp0jre\\bin\\javaw.exe\" -jar org.eclipse.osgi.jar",
				"call \"%%~dp0jre\\bin\\java\" -jar org.eclipse.osgi.jar",
				"start /b \"\" %s",
				"start /min \"My App\" /d \"C:\\a b\" %s",
				"%%COMSPEC%% /c %s",
				"\"%%JVM%%\" -jar org.eclipse.osgi.jar",
				"if exist a (if exist b (%s)) else exit",
				"@call %s %%*",
				"cmd /c %s",
				"cd app & %s && exit /b",
				"if exist ws %s",
				"if /i not \"%%A%%\" == \"x y\" %s",
				"if \"%%A%%\"==\"\" %s",
				"if defined A (%s) else exit",
				"if %%A%% equ 1 (set B=1) else %s",
				"if exist a if errorlevel 1 %s",
				"for %%%%i in (1 2) do @%s %%%%i",
				"for /f %%%%i in ('%s 2^>^&1') do echo %%%%i")
				.map(line -> line.formatted("java -jar org.eclipse.osgi.jar")).toArray(String[]::new));
	}

	@Test
	void theCheckSaysThatItDoesNotKnowACommandInABatchFile() throws IOException {
		assertEach("unknown", "run.cmd",
				"java -jar %JAR%",
				"java -jar \"!JAR!\"",
				"java -jar %1",
				"java %*",
				"java -cp a.jar;%LIB% com.x.Launcher",
				"%JAVA_COMMAND%");
	}

	@Test
	void aCommandInABatchFileCanContinueOnTheNextLine() throws IOException {
		script("run.bat", """
				@echo off\r
				rem java -jar a.jar\r
				java -Xmx1g ^\r
				  "-Dx=a&b" -Dy=a^&b ^\r
				  -jar plugins\\org.eclipse.osgi.jar\r
				java -jar "%~dp0app.jar" > %LOG% 2>&1\r
				""");
		check();
		assertEquals(Map.of("run.bat", List.of("3 yes", "6 no")), commands());
	}

	@Test
	void textWithTheWordJavaIsNotACommandInABatchFile() throws IOException {
		script("run.bat", """
				set JAVA=C:\\Program Files (x86)\\Java\\bin\\java.exe -Xmx1g
				if not exist "%JAVA_HOME%\\bin\\java.exe" goto noJava
				set JAVA_OPTS=%JAVA_OPTS% -Xmx1g
				set MESSAGE=Java 8 is necessary
				if exist java exit
				where java && title java -jar org.eclipse.osgi.jar
				echo Run java -jar app.jar
				echo Install a JRE (Java 8 or newer).
				echo Start it by hand (java -jar org.eclipse.osgi.jar) & title App (Java 8)
				if exist x (
				  echo Install a JRE (Java 8 or newer
				)
				taskkill /im java.exe /f
				:java
				goto java
				""");
		check();
		assertEquals(Map.of("run.bat", List.of()), commands());
	}

	@Test
	void aCommandCanBeAfterOtherWordsInAPowerShellScript() throws IOException {
		assertEach("yes", "run.ps1",
				"java -jar plugins\\org.eclipse.osgi.jar",
				"& \"$env:JAVA_HOME\\bin\\java.exe\" -jar plugins\\org.eclipse.osgi.jar",
				"& $java -Dx=y -jar \"$PSScriptRoot\\plugins\\org.eclipse.osgi.jar\"",
				"& $env:JAVA_COMMAND -jar org.eclipse.osgi.jar",
				"if ($x) { java -jar org.eclipse.osgi.jar } else { exit }",
				"$out = java -jar org.eclipse.osgi.jar 2>&1",
				"$out = & 'C:\\Program Files\\Java\\bin\\java' -jar org.eclipse.osgi.jar",
				"$out = $(java -jar org.eclipse.osgi.jar)",
				"$out = (java -jar org.eclipse.osgi.jar)",
				"& java -cp ($jars -join ';') org.eclipse.equinox.launcher.Main",
				"& (Join-Path $env:JAVA_HOME 'bin\\java.exe') -jar org.eclipse.osgi.jar",
				". $java -jar org.eclipse.osgi.jar");
	}

	/** Start-Process has the arguments of Java in an argument of its own. */
	@Test
	void theCheckDoesNotKnowTheArgumentsOfStartProcess() throws IOException {
		assertEach("unknown", "run.ps1",
				"Start-Process java -ArgumentList \"-jar\", \"org.eclipse.osgi.jar\"",
				"$p = start-process -Wait -FilePath \"$env:JAVA_HOME\\bin\\javaw.exe\" -ArgumentList '-jar a.jar'",
				"Start-Process $java",
				"Start-Process -WorkingDirectory C:\\app -WindowStyle Hidden java '-jar org.eclipse.osgi.jar'",
				"java $options",
				"java @options",
				"& $java");
	}

	@Test
	void aPowerShellCommandCanContinueOnTheNextLine() throws IOException {
		script("run.ps1", "<# java -jar a.jar #>\r\njava `\r\n  -jar `\r\n  org.eclipse.osgi.jar\r\n");
		check();
		assertEquals(Map.of("run.ps1", List.of("2 yes")), commands());
	}

	@Test
	void textWithTheWordJavaIsNotACommandInAPowerShellScript() throws IOException {
		script("run.ps1", """
				$java = "$env:JAVA_HOME\\bin\\java.exe"
				$java += " -Xmx1g"
				$java | Out-Null
				$java -eq "x"
				"C:\\bin\\java" -replace "a", "b"
				if ($java -and (Test-Path $java)) { Write-Host java -jar a.jar }
				Get-Command java -ErrorAction Stop
				Start-Process notepad java
				Write-Host start java -jar org.eclipse.osgi.jar
				$java.Trim() -eq 'java'
				""");
		check();
		assertEquals(Map.of("run.ps1", List.of()), commands());
	}

	/** The upgrader changes only such a script. A command that is not known can also start Equinox. */
	@Test
	void theReportSaysIfExactlyOneCommandStartsEquinox() throws IOException {
		script("one.sh", "java -version\n" + EQUINOX + "\n");
		script("two.sh", EQUINOX + "\n" + EQUINOX + "\n");
		script("perhaps.sh", EQUINOX + "\njava -jar $JAR\n");
		script("variable.sh", "java -jar $JAR\n");
		script("twoAndMore.sh", EQUINOX + "\n" + EQUINOX + "\njava -jar $JAR\n");
		script("other.sh", "java -jar app.jar\n");
		script("none.sh", "./app\n");
		check();

		Map<String, String> one = new TreeMap<>();
		for (Object script : Json.asList(json().get("launcherScripts"))) {
			one.put(Path.of(Json.getString(script, "file")).getFileName().toString(), Json.getString(script, "exactlyOneStartsEquinox"));
		}
		assertEquals(Map.of("one.sh", "yes", "two.sh", "no", "perhaps.sh", "unknown", "variable.sh", "unknown", "twoAndMore.sh", "no",
				"other.sh", "no", "none.sh", "no"), one);
		assertHas(text(), "\n## Launcher scripts (7)\n\nIn 1 of 7 scripts, exactly one `java` command starts Equinox. The upgrader"
				+ " will add JVM options only to such a script. Look at the other scripts yourself. A script without a `java`"
				+ " command can start the launcher of the product.\n\n| Script | Exactly one starts Equinox | `java` commands |\n");
		assertHas(text(), "\n| `" + project.resolve("one.sh")
				+ "` | yes | line 1: does not start Equinox, line 2: starts Equinox |\n");
		assertHas(text(), "\n| `" + project.resolve("perhaps.sh") + "` | not known | line 1: starts Equinox, line 2: not known |\n");
	}

	@Test
	void anApplicationWithoutScriptsHasAnEmptyList() throws IOException {
		check();
		assertEquals(Map.of(), commands());
		assertHas(text(), "\n## Launcher scripts (0)\n\nNone.\n");
	}

	/** An empty list of commands would say that the check looked and found none. */
	@Test
	void aScriptThatTheCheckCannotSearchIsInTheList() throws IOException {
		Files.write(project.resolve("install.sh"), new byte[10_000_001]);
		script("run", "#!/usr/bin/env python3\nimport os\nos.system('java -jar org.eclipse.osgi.jar')\n");
		script("start", "#!/bin/zsh -f\n" + EQUINOX + "\n");
		script("start2", "#!/usr/bin/env -S bash -e\n" + EQUINOX + "\n");
		check();

		Map<String, Object> commands = new TreeMap<>();
		for (Object script : Json.asList(json().get("launcherScripts"))) {
			commands.put(Path.of(Json.getString(script, "file")).getFileName().toString(), Json.get(script, "javaCommands"));
		}
		assertEquals(Set.of("install.sh", "run", "start", "start2"), commands.keySet());
		assertNull(commands.get("install.sh"));
		assertNull(commands.get("run"));
		assertEquals(1, Json.asList(commands.get("start")).size());
		assertEquals(1, Json.asList(commands.get("start2")).size());
		assertHas(text(), "\n| `" + project.resolve("run") + "` | not known | not searched |\n");
	}

	/** Some editors on Windows write these characters at the start of a file. */
	@Test
	void aByteOrderMarkIsNotAPartOfTheFirstWord() throws IOException {
		script("run.bat", "\ufeff" + EQUINOX + "\r\n");
		script("comment.ps1", "\ufeff# java -jar a.jar\r\n");
		Files.write(project.resolve("utf-16.ps1"), ("\ufeff" + EQUINOX + "\r\n").getBytes(StandardCharsets.UTF_16LE));
		check();
		assertEquals(Map.of("run.bat", List.of("1 yes"), "comment.ps1", List.of(), "utf-16.ps1", List.of("1 yes")), commands());
	}

	/** The first line has the form of the script "run.bat" in the application p.osgi.ds. */
	@Test
	void aCommandCanBeInTheTextForAnotherCommand() throws IOException {
		assertEach("yes", "run.bat",
				"cmd /d /s /v:on /c \"java !ARGS! -jar \"org.eclipse.osgi.jar\" -console 2>&1 & >\"!FILE!\" echo !errorlevel!\" | more",
				"start \"App\" cmd.exe /c \"cd app & java -jar org.eclipse.osgi.jar\"");
		assertEach("yes", "run.sh",
				"eval \"java $OPTS -jar org.eclipse.osgi.jar\"",
				"eval \"exec \\\"$JAVACMD\\\" $OPTS -jar \\\"$DIR/org.eclipse.osgi.jar\\\"\"",
				"/bin/sh -c 'cd app; java -jar org.eclipse.osgi.jar'",
				"nohup bash -c \"java -jar org.eclipse.osgi.jar\" &");
		assertEach("yes", "run.ps1", "cmd /c \"java -jar org.eclipse.osgi.jar\"");
	}

	/** The first line is from "kotlinc.bat". The values of a loop are not commands. */
	@Test
	void aLoopInABatchFileCanHaveACommand() throws IOException {
		script("lines.bat", "for /f %%i in ^\r\n  ('java -version') do echo %%i\r\n");
		check();
		assertEquals(List.of("2 no"), commands().get("lines.bat"));
		assertEach("no", "run.bat",
				"for /f \"tokens=3\" %%i in ('java -version 2^>^&1 ^| findstr /i \"version\"') do set \"V=%%i\"",
				"for /f \"usebackq\" %%i in (`\"%JAVA_HOME%\\bin\\java\" -version 2^>^&1`) do set V=%%i",
				"for /f \"delims=.\" %%V in (\"!JAVA_SPEC!\") do if %%V LSS 17 java -version");
	}

	/** The first line is from the script "kotlinc". Its first element is not the name of a program. */
	@Test
	void theElementsOfAnArrayAreACommandOnlyIfTheyStartWithJava() throws IOException {
		script("run.sh", """
				java_args=("${java_args[@]}" "-noverify")
				java_args+=("$java_home" x)
				run=(java -jar org.eclipse.osgi.jar)
				"${run[@]}"
				run=(
				  "$JAVA_HOME/bin/java"
				  -jar org.eclipse.osgi.jar
				)
				""");
		check();
		assertEquals(Map.of("run.sh", List.of("3 yes", "6 yes")), commands());
	}

	@Test
	void onlyTheScriptsThatGitTracksAreListed() throws IOException {
		script("tracked.sh", EQUINOX + "\n");
		repository(project, ".");
		script("runtime/copy.sh", EQUINOX + "\n");
		check();
		assertEquals(Map.of("tracked.sh", List.of("1 yes")), commands());
	}

	@Test
	void onlyTheScriptsInTheMavenModulesOfATychoApplicationAreListed() throws IOException {
		root("4.0.13", "com.x.app");
		TestWorkspace.write(bundle("com.x.app", "").resolve("module.bat"), EQUINOX + "\r\n");
		TestWorkspace.write(app.resolve("root.sh"), EQUINOX + "\n");
		TestWorkspace.write(app.resolve("old/pom.xml"), "<project/>");
		TestWorkspace.write(app.resolve("old/old.sh"), EQUINOX + "\n");
		checkApplication();
		assertEquals(Map.of("module.bat", List.of("1 yes"), "root.sh", List.of("1 yes")), commands());
	}

	/** An installer can be a script with an archive at its end. The archive can have any characters. */
	@Test
	void aLargeScriptIsSearchedInAShortTime() throws IOException {
		byte[] archive = new byte[4_000_000];
		new Random(21).nextBytes(archive);
		Path file = project.resolve("install.sh");
		Files.writeString(file, "java -version\n".repeat(50_000) + "echo " + "a".repeat(1_000_000) + "\n$(" + "$(x ".repeat(100_000)
				+ "\n");
		Files.write(file, archive, StandardOpenOption.APPEND);
		Files.copy(file, project.resolve("install.bat"));
		Files.copy(file, project.resolve("install.ps1"));
		assertTimeoutPreemptively(Duration.ofSeconds(20), () -> check());
		commands().values().forEach(commands -> assertEquals("50000 no", commands.get(49_999)));
	}

	/** The upgrader must not change such a text, and the check does not know if the script starts it. */
	@Test
	void aCommandInATextIsNotKnown() throws IOException {
		script("usage.sh", """
				usage() {
				  echo "Usage:
				    java -jar org.eclipse.osgi.jar"
				}
				cat > help.txt <<-'EOF'
					Don't start it with:
					java -jar org.eclipse.osgi.jar
					java is necessary
					EOF
				java -jar org.eclipse.osgi.jar
				""");
		script("variable.sh", "CMD=\"java -jar org.eclipse.osgi.jar\"\nexport RUN='java $OPTS'\n$CMD\n");
		script("variable.bat", "set CMD=java -jar org.eclipse.osgi.jar\r\nset \"RUN=java %OPTS%\"\r\n%CMD%\r\n");
		script("variable.ps1", "$cmd = \"java -jar org.eclipse.osgi.jar\"\n$x = @\"\njava -jar org.eclipse.osgi.jar\n\"@\n");
		check();
		assertEquals(Map.of("usage.sh", List.of("3 unknown", "7 unknown", "10 yes"), "variable.sh", List.of("1 unknown", "2 unknown"),
				"variable.bat", List.of("1 unknown", "2 unknown"), "variable.ps1", List.of("1 unknown", "3 unknown")), commands());
	}

	/** The upgrader must not change them, but a script with such a command cannot have the answer "no". */
	@Test
	void aCommandForAnUnknownProgramIsNotKnown() throws IOException {
		assertEach("unknown", "run.sh",
				"setsid java -jar org.eclipse.osgi.jar",
				"timeout 60 \"$JAVA_HOME/bin/java\" -jar org.eclipse.osgi.jar",
				"set -- java -jar org.eclipse.osgi.jar \"$@\"",
				"su user -c \"cd app; java -jar org.eclipse.osgi.jar\"",
				"trap 'java -jar org.eclipse.osgi.jar' EXIT",
				"osascript -e 'tell app \"Terminal\" to do script \"java -jar org.eclipse.osgi.jar\"'");
		assertEach("unknown", "run.bat",
				"start /affinity 1 java -jar org.eclipse.osgi.jar",
				"if (%1)==() java -jar org.eclipse.osgi.jar",
				"%SystemRoot%\\system32\\cmd.exe /c \"java -jar org.eclipse.osgi.jar\"",
				"powershell -Command \"java -jar org.eclipse.osgi.jar\"");
		assertEach("unknown", "run.ps1", "Invoke-Expression \"java -jar org.eclipse.osgi.jar\"");
	}

	/** The first lines are from the scripts of Gradle and Ant. The check then knows that the commands are not in a text. */
	@Test
	void quotesInsideAVariableDoNotStartAText() throws IOException {
		script("run.sh", """
				APP_HOME=${app_path%"${app_path##*/}"}  # leaves a trailing /
				eval "set -- $(
				        printf '%s\\n' "$JAVA_OPTS" | sed ' s~[^-[:alnum:]+,./:=@_]~\\\\&~g; ' | tr '\\n' ' '
				    )" '"$@"'
				exec "$JAVACMD" "$@"
				arg="`printf '%s\\n' "$arg" | sed -e 's@\\([$\\"\\`\\\\]\\)@\\\\\\\\\\\\1@g' `"
				JAVA_HOME=`/usr/libexec/java_home`
				java -jar org.eclipse.osgi.jar
				""");
		check();
		assertEquals(Map.of("run.sh", List.of("5 unknown", "8 yes")), commands());
	}

	/** The check can be wrong about the end of a text. A command that it does not list can give a wrong answer for the script. */
	@Test
	void aCommandAfterAQuoteWithoutAnEndIsListed() throws IOException {
		script("run.sh", """
				echo $'don\\'t'
				"$JAVACMD" "$@"
				java com.x.Launcher
				java -jar org.eclipse.osgi.jar
				""");
		check();
		assertEquals(Map.of("run.sh", List.of("2 unknown", "3 unknown", "4 unknown")), commands());
	}

	/** Such a text has no jar and no main class, so it cannot start Equinox alone. */
	@Test
	void aVariableWithOnlyJavaAndOptionsDoesNotStartEquinox() throws IOException {
		script("run.sh", "JAVACMD=\"java -Xmx1g\"\n$JAVACMD -jar org.eclipse.osgi.jar\n");
		script("run.bat", "if \"%JAVACMD%\"==\"\" set JAVACMD=java -Xmx1g\r\n%JAVACMD% -jar org.eclipse.osgi.jar\r\n");
		check();
		assertEquals(Map.of("run.sh", List.of("1 no", "2 yes"), "run.bat", List.of("1 no", "2 yes")), commands());
	}

	/** If the check misses one of them, the upgrader changes only the other one. */
	@Test
	void bothStartsOfABatchFileAreFound() throws IOException {
		script("run.bat", """
				if exist "%~dp0jre" (
				  start "" "%~dp0jre\\bin\\javaw.exe" -jar org.eclipse.osgi.jar
				) else (
				  start "" javaw -jar org.eclipse.osgi.jar
				)
				""");
		check();
		assertEquals(Map.of("run.bat", List.of("2 yes", "4 yes")), commands());
	}
}
