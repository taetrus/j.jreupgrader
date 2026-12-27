package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.scan.TestWorkspace;

/** The search for source files that a build with Java 21 can read incorrectly. */
class SourceCheckTest extends TychoFixture {

	static final Charset TURKISH = Charset.forName("ISO-8859-9");
	static final String TEXT = "class A { String s = \"\u015f\u0131\"; }";
	static final String ASCII = "class A { String s = \"\\u015f\"; }";
	static final String RESOURCES = ".settings/org.eclipse.core.resources.prefs";

	static void source(Path project, String file, String text, Charset charset) throws IOException {
		TestWorkspace.write(project.resolve(file), "");
		Files.write(project.resolve(file), text.getBytes(charset));
	}

	/** A bundle in the workspace with the source folder src. */
	Path project(String name) throws IOException {
		Path project = ws.bundle(name, name);
		TestWorkspace.write(project.resolve(".classpath"), "<classpath><classpathentry kind=\"src\" path=\"src\"/></classpath>");
		return project;
	}

	/** The names in the findings with this id, by the text of the finding. */
	Map<String, List<String>> named(String id) throws IOException {
		findings(id, id.equals("source-needs-encoding") ? "needs-change" : "information");
		Map<String, List<String>> named = new TreeMap<>();
		Json.asList(json().get("findings")).stream().filter(f -> id.equals(Json.getString(f, "id")))
				.forEach(f -> named.put(Json.getString(f, "text"),
						Json.asList(Json.get(f, "uses")).stream().map(use -> Json.getString(use, "name")).toList()));
		return named;
	}

	@Test
	void sourceFilesThatAreNotUtf8AreListed() throws IOException {
		Path project = project("com.x.app");
		source(project, "src/com/x/A.java", TEXT, TURKISH);
		source(project, "src/com/x/B.java", TEXT, StandardCharsets.UTF_8);
		source(project, "src/com/x/C.java", ASCII, TURKISH);
		source(project, "src/com/x/d.txt", TEXT, TURKISH);
		check();

		assertEquals(Map.of("Project `com.x.app` has 1 Java source file that is not valid UTF-8, and no explicit encoding for it."
				+ " A build with Java 21 can stop there. It can also complete and put U+FFFD in place of characters. The damage is"
				+ " then in the compiled classes, so no start option can correct it. Set the encoding of the source files in the"
				+ " project. Folder: " + project, List.of("src/com/x/A.java")), named("source-needs-encoding"));
		assertEquals(Map.of(), named("source-not-utf8"));
		assertHas(text(), " - `src/com/x/A.java`\n");
	}

	@Test
	void projectsWithTextOutsideAsciiNeedAnExplicitEncoding() throws IOException {
		source(project("com.x.ascii"), "src/A.java", ASCII, StandardCharsets.UTF_8);
		source(project("com.x.text"), "src/A.java", TEXT, StandardCharsets.UTF_8);
		source(project("com.x.turkish"), "src/A.java", TEXT, TURKISH);
		Path explicit = project("com.x.explicit");
		source(explicit, "src/A.java", TEXT, StandardCharsets.UTF_8);
		TestWorkspace.write(explicit.resolve(RESOURCES), "eclipse.preferences.version=1\nencoding/<project>=UTF-8\n");
		check();

		assertEquals(Map.of("2 projects have Java source files with text outside ASCII, but no explicit encoding. If a build gives"
				+ " no encoding, Java 21 reads the files as UTF-8, and Java 8 uses the encoding of the system.",
				List.of("com.x.text", "com.x.turkish")), named("source-encoding-not-set"));
	}

	@Test
	void eclipseCanHaveAnEncodingForAFolderOrAFile() throws IOException {
		Path project = project("com.x.app");
		source(project, "src/com/x/A.java", TEXT, TURKISH);
		source(project, "src/com/x/B.java", TEXT, TURKISH);
		source(project, "src/com/y/C.java", TEXT, TURKISH);
		TestWorkspace.write(project.resolve(RESOURCES),
				"encoding//src/com/x=ISO-8859-9\nencoding//src/com/x/B.java=windows-1254\nencoding/<project>=UTF-8\n");
		check();

		String start = "Project `com.x.app` has 1 Java source file that is not valid UTF-8. The explicit encoding for it is `";
		String end = " Folder: " + project;
		assertEquals(Map.of(start + "ISO-8859-9`." + end, List.of("src/com/x/A.java"), start + "windows-1254`." + end,
				List.of("src/com/x/B.java"), start + "UTF-8`. The current build probably has the damage already: U+FFFD in place of"
						+ " characters in the compiled classes. The upgrade does not change this file." + end,
				List.of("src/com/y/C.java")), named("source-not-utf8"));
		assertEquals(Map.of(), named("source-needs-encoding"));
		assertEquals(Map.of(), named("source-encoding-not-set"));
	}

	/** The compiler of Eclipse and Tycho damage the text with each of these names. Ticket 10 has the runs. */
	@Test
	void theDamageOfTheCurrentBuildDoesNotDependOnTheNameForUtf8() throws IOException {
		Path project = project("com.x.app");
		TestWorkspace.write(project.resolve(RESOURCES), "encoding//src/a=utf-8\nencoding//src/b=UTF8\n");
		for (String file : List.of("src/a/A.java", "src/a/B.java", "src/b/C.java")) {
			source(project, file, TEXT, TURKISH);
		}
		check();

		List<String> found = findings("source-not-utf8", "information");
		assertEquals(2, found.size(), found.toString());
		found.forEach(text -> assertHas(text, "The current build probably has the damage already"));
		assertHas(String.join("\n", found), "The explicit encoding for them is `utf-8`.");
		assertHas(String.join("\n", found), "The upgrade does not change these files.");
	}

	@Test
	void anEncodingInBuildPropertiesIsExplicitForAPdeApplication() throws IOException {
		Path project = ws.bundle("com.x.app", "com.x.app");
		TestWorkspace.write(project.resolve("build.properties"), "source.. = java/\njavacDefaultEncoding.. = ISO-8859-9\n");
		source(project, "java/A.java", TEXT, TURKISH);
		check();

		assertEquals(1, named("source-not-utf8").size());
		assertHas(findings("source-not-utf8", "information").get(0), "The explicit encoding for it is `ISO-8859-9`.");
		assertEquals(Map.of(), named("source-encoding-not-set"));
	}

	@Test
	void projectsThatAreNotBundlesAreSearchedToo() throws IOException {
		source(ws.project("tools", "tools"), "src/main/java/A.java", TEXT, TURKISH);
		check();

		assertEquals(List.of(List.of("src/main/java/A.java")), List.copyOf(named("source-needs-encoding").values()));
	}

	/** Maven does not read the settings of Eclipse, and Tycho does not use the encoding in build.properties. */
	@Test
	void onlyThePomGivesTheEncodingOfATychoApplication() throws IOException {
		List<String> names = List.of("eclipse", "property", "plugin", "management", "execution");
		root("4.0.13", names.toArray(String[]::new));
		for (String name : names) {
			Path module = bundle(name, "");
			TestWorkspace.write(module.resolve("build.properties"), "source.. = src/\njavacDefaultEncoding.. = UTF-8\n");
			TestWorkspace.write(module.resolve(RESOURCES), "encoding/<project>=UTF-8\n");
			source(module, "src/A.java", TEXT, StandardCharsets.UTF_8);
		}
		pom("property", "eclipse-plugin",
				"<properties><project.build.sourceEncoding>UTF-8</project.build.sourceEncoding></properties>");
		String encoding = "<configuration><encoding>UTF-8</encoding></configuration>";
		pom("plugin", "eclipse-plugin", build(plugin("tycho-compiler-plugin", encoding)));
		// Each build for bundles has this plugin, also if the POM does not name it.
		pom("management", "eclipse-plugin", "<build><pluginManagement><plugins>" + plugin("tycho-compiler-plugin", encoding)
				+ "</plugins></pluginManagement></build>");
		pom("execution", "eclipse-plugin", build(plugin("tycho-compiler-plugin",
				"<executions><execution><id>default-compile</id>" + encoding + "</execution></executions>")));
		checkApplication();

		assertEquals(List.of(List.of("eclipse")), List.copyOf(named("source-encoding-not-set").values()));
	}

	@Test
	void sourceFoldersThatTheCheckCannotReadAreAFinding() throws IOException {
		Path damaged = ws.project("tools", "tools");
		TestWorkspace.write(damaged.resolve(".classpath"), "<classpath>");
		source(project("com.x.app"), "src/A.java", TEXT, TURKISH);
		check();

		List<String> unreadable = findings("unreadable-project", "needs-change");
		assertEquals(1, unreadable.size());
		assertHas(unreadable.get(0), "Project `tools`: cannot search the Java source files (");
		assertEquals(1, named("source-needs-encoding").size());
	}

	@Test
	void aFileThatTheCheckCannotReadDoesNotHideTheOthers() throws IOException {
		Path project = project("com.x.app");
		TestWorkspace.write(project.resolve("build.properties"), "source.. = src/\nbroken = C:\\users\n");
		source(project, "src/A.java", TEXT, TURKISH);
		source(project, "src/B.java", TEXT, TURKISH);
		assumeTrue(project.resolve("src/A.java").toFile().setReadable(false), "Windows cannot do this");
		check();

		assertEquals(List.of(List.of("src/B.java")), List.copyOf(named("source-needs-encoding").values()));
		List<String> unreadable = findings("unreadable-project", "needs-change");
		assertEquals(2, unreadable.size(), unreadable.toString());
		assertHas(unreadable.get(0), "build.properties");
		assertEquals("Project `com.x.app`: cannot read src/A.java (AccessDeniedException).", unreadable.get(1));
	}
}
