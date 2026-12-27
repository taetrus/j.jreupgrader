package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.scan.TestWorkspace;

/** Git decides which start files belong to the application. */
class TrackedStartFilesTest extends TychoFixture {

	static final String NOT_READ = "start-files-not-read";
	static final String WITHOUT_GIT = "start-files-without-git";
	static final String COMMAND = "java -XX:MaxPermSize=1m\n";

	/** The files with an option that Java 21 refuses. */
	Set<Path> refused() throws IOException {
		return findings("jvm-option-refused", "blocks").stream().map(text -> Path.of(text.split("`")[1]))
				.collect(Collectors.toSet());
	}

	/** One start file of each kind. */
	static void startFiles(Path folder) throws IOException {
		Files.createDirectories(folder);
		TestWorkspace.write(folder.resolve("App.launch"), launch(CheckTest.OSGI, JvmOptionCheckTest.vmArguments("-XX:MaxPermSize=1m")));
		TestWorkspace.write(folder.resolve("app.product"), "<product><vmArgs>-XX:MaxPermSize=1m</vmArgs></product>");
		TestWorkspace.write(folder.resolve("app.ini"), "-XX:MaxPermSize=1m\n");
		TestWorkspace.write(folder.resolve("app.sh"), COMMAND);
	}

	/** The problem of the first real application: the runtime folder has no pom.xml, so it is in the root module. */
	@Test
	void aCopyInARuntimeFolderIsNotRead() throws IOException {
		root("4.0.13", "com.x.app");
		startFiles(bundle("com.x.app", "").resolve("start"));
		repository(app, ".");
		startFiles(app.resolve("runtime"));
		startFiles(app.resolve("runtime/copy"));
		TestWorkspace.write(app.resolve("runtime/empty.launch"), "");
		checkApplication();

		Path start = app.resolve("com.x.app/start");
		assertEquals(Set.of(start.resolve("App.launch"), start.resolve("app.ini"), start.resolve("app.product"),
				start.resolve("app.sh")), refused());
		assertEquals(2, Json.asList(json().get("waysToStart")).size());
		assertEquals(List.of(), findings("unreadable-start-file", "needs-change"));
		assertEquals(List.of(), findings("other-launch", "information"));
	}

	/** The developer then sees a file that is not in git yet, and also that a copy is not read. */
	@Test
	void theFoldersThatAreNotReadAreNamedOnce() throws IOException {
		root("4.0.13", "com.x.app");
		Path module = bundle("com.x.app", "");
		TestWorkspace.write(module.resolve("scripts/old.sh"), COMMAND);
		TestWorkspace.write(app.resolve(".gitignore"), "install/\n");
		repository(app, ".");
		TestWorkspace.write(module.resolve("scripts/new.sh"), COMMAND);
		TestWorkspace.write(app.resolve("runtime/a/a.sh"), COMMAND);
		TestWorkspace.write(app.resolve("runtime/b/c/c.bat"), COMMAND);
		TestWorkspace.write(app.resolve("install/x.ini"), COMMAND);
		TestWorkspace.write(app.resolve("notes/notes.txt"), COMMAND);
		checkApplication();

		assertEquals(Set.of(module.resolve("scripts/old.sh")), refused());
		assertEquals(Set.of(module.resolve("scripts").toString(), app.resolve("runtime").toString(),
				app.resolve("install").toString()), Set.copyOf(listed(NOT_READ)));
		assertEquals(3, listed(NOT_READ).size());
		assertEquals(List.of("These 3 folders have start files that git does not track. The check does not read these files,"
				+ " because git tracks the files of the application. If a file is new and belongs to the application, add it to"
				+ " git and run the check again."), findings(NOT_READ, "information"));
		assertHas(text(), "\n - `" + app.resolve("runtime") + "`\n");
	}

	@Test
	void anApplicationWithOnlyTrackedStartFilesHasNoSuchFinding() throws IOException {
		root("4.0.13", "com.x.app");
		TestWorkspace.write(bundle("com.x.app", "").resolve("app.sh"), COMMAND);
		repository(app, ".");
		checkApplication();
		assertEquals(List.of(), findings(NOT_READ, "information"));
	}

	@Test
	void theLaunchConfigurationsInTheWorkspaceAreAlwaysRead() throws IOException {
		TestWorkspace.write(ws.bundle("com.x.app", "com.x.app").resolve("app.sh"), COMMAND);
		ws.launch("Local", launch(CheckTest.OSGI, JvmOptionCheckTest.vmArguments("-XX:MaxPermSize=1m")));
		repository(tmp, "src");
		check();

		assertEquals(Set.of(ws.plugins().resolve("org.eclipse.debug.core/.launches/Local.launch"),
				ws.sources.resolve("com.x.app/app.sh")), refused());
		assertEquals(1, Json.asList(json().get("waysToStart")).size());
		assertEquals(List.of(), listed(NOT_READ));
	}

	@Test
	void aTrackedStartFileMustAlsoBeInAMavenModule() throws IOException {
		root("4.0.13", "com.x.app");
		bundle("com.x.app", "");
		TestWorkspace.write(app.resolve("old/pom.xml"), "<project/>");
		TestWorkspace.write(app.resolve("old/tracked.product"), "<product><vmArgs>-XX:MaxPermSize=1m</vmArgs></product>");
		repository(app, ".");
		TestWorkspace.write(app.resolve("old/copy.product"), "<product><vmArgs>-XX:MaxPermSize=1m</vmArgs></product>");
		checkApplication();

		assertEquals(Set.of(), refused());
		assertEquals(1, findings("other-launch", "information").size());
		assertHas(findings("other-launch", "information").get(0), "tracked.product is not listed as a way to start");
		assertEquals(List.of(app.resolve("old").toString()), listed(NOT_READ));
	}

	/** One of them is inside the other one, for example a submodule of git. */
	@Test
	void eachProjectCanHaveItsOwnRepository() throws IOException {
		Path outer = ws.bundle("com.x.outer", "com.x.outer");
		Path inner = ws.project("com.x.inner", "com.x.outer/modules/inner");
		Path other = ws.bundle("com.x.other", "com.x.other");
		for (Path project : List.of(outer, inner, other)) {
			TestWorkspace.write(project.resolve("tracked.sh"), COMMAND);
		}
		repository(inner, ".");
		repository(outer, "tracked.sh");
		repository(other, ".");
		for (Path project : List.of(outer, inner, other)) {
			TestWorkspace.write(project.resolve("new/new.sh"), COMMAND);
		}
		check();

		assertEquals(Set.of(outer.resolve("tracked.sh"), inner.resolve("tracked.sh"), other.resolve("tracked.sh")), refused());
		assertEquals(Set.of(outer.resolve("new").toString(), inner.resolve("new").toString(), other.resolve("new").toString()),
				Set.copyOf(listed(NOT_READ)));
	}

	/** Git has the characters outside ASCII in another form than some file systems, and can have another case. */
	@Test
	void namesOfFilesCanHaveSpacesAndAnyCharacter() throws IOException {
		Path project = ws.project("com.x.app", "com.x \u015f app");
		List<String> names = List.of("Ba\u015flat \u0130stemci.sh", "u\u0308ber uns/a b.sh", "\u65e5\u672c/\u00e9.bat", "Start.cmd");
		for (String name : names) {
			TestWorkspace.write(project.resolve(name), COMMAND);
		}
		boolean windows = File.separatorChar == '\\';
		if (!windows) {
			TestWorkspace.write(project.resolve("back\\slash.sh"), COMMAND);
		}
		repository(project, ".");
		Files.move(project.resolve("Start.cmd"), project.resolve("x"));
		Files.move(project.resolve("x"), project.resolve("START.cmd"));
		TestWorkspace.write(project.resolve("copy \u015f/a b.sh"), COMMAND);
		check();

		assertEquals(windows ? 4 : 5, refused().size(), refused().toString());
		assertEquals(List.of(project.resolve("copy \u015f").toString()), listed(NOT_READ));
	}

	/** One project without git does not change the result for the others. */
	@Test
	void allStartFilesOfAProjectWithoutARepositoryAreRead() throws IOException {
		Path inGit = ws.bundle("com.x.a", "com.x.a");
		repository(inGit, ".");
		Path notInGit = ws.bundle("com.x.b", "com.x.b");
		ws.project("com.x.b.inner", "com.x.b/inner");
		ws.bundle("com.x.c", "com.x.c");
		for (String file : List.of("a.sh", "inner/b.sh")) {
			TestWorkspace.write(inGit.resolve(file), COMMAND);
			TestWorkspace.write(notInGit.resolve(file), COMMAND);
		}
		check();

		assertEquals(Set.of(notInGit.resolve("a.sh"), notInGit.resolve("inner/b.sh")), refused());
		assertEquals(List.of(inGit.toString(), inGit.resolve("inner").toString()), listed(NOT_READ));
		assertEquals(List.of(notInGit.toString()), listed(WITHOUT_GIT));
		assertEquals(List.of("The check does not know which start files in this folder git tracks, because the files are not in a git"
				+ " repository. A finding can thus be about a copy that does not belong to the application."), findings(WITHOUT_GIT, "information"));
	}

	@Test
	void allStartFilesOfARepositoryThatGitRefusesAreRead() throws IOException {
		Path good = ws.bundle("com.x.a", "com.x.a");
		Path bad = ws.bundle("com.x.b", "com.x.b");
		repository(good, ".");
		repository(bad, ".");
		TestWorkspace.write(good.resolve("a.sh"), COMMAND);
		TestWorkspace.write(bad.resolve("b.sh"), COMMAND);
		TestWorkspace.write(bad.resolve(".git/index"), "damaged");
		check();

		assertEquals(Set.of(bad.resolve("b.sh")), refused());
		assertEquals(List.of(good.toString()), listed(NOT_READ));
		assertEquals(List.of(bad.toRealPath().toString()), listed(WITHOUT_GIT));
		assertEquals(1, findings(WITHOUT_GIT, "information").size());
		assertHas(findings(WITHOUT_GIT, "information").get(0),
				"The check does not know which start files in this folder git tracks, because git refuses to read the repository"
						+ " (fatal: ");
	}

	/** The settings of a repository can have a program that git starts when it reads the index. It can change files. */
	@Test
	void theProgramsOfARepositoryDoNotRun() throws IOException {
		Path project = ws.bundle("com.x.app", "com.x.app");
		TestWorkspace.write(project.resolve("a.sh"), COMMAND);
		repository(project);
		Path started = tmp.resolve("started");
		Path program = tmp.resolve("program");
		TestWorkspace.write(program, "#!/bin/sh\ntouch '" + started.toString().replace('\\', '/') + "'\n");
		program.toFile().setExecutable(true);
		git(project, "config", "core.fsmonitor", program.toString().replace('\\', '/'));
		git(project, "add", ".");
		assumeTrue(Files.deleteIfExists(started), "this git does not start the program");
		check();

		assertEquals(Set.of(project.resolve("a.sh")), refused());
		assertFalse(Files.exists(started));
	}

	/** The folder "target" is known as build output only after the check found the Maven build of the workspace. */
	@Test
	void buildOutputIsNotAFolderWithStartFiles() throws IOException {
		root("5.0.4", "bundles");
		TestWorkspace.write(app.resolve(".mvn/extensions.xml"), "<extensions><extension>" + TYCHO
				+ "<artifactId>tycho-build</artifactId><version>5.0.4</version></extension></extensions>");
		Path module = app.resolve("bundles/com.x.app");
		manifest(module, "com.x.app", "");
		inWorkspace(module);
		repository(app, ".");
		TestWorkspace.write(module.resolve("target/products/eclipse.ini"), "-XX:MaxPermSize=1m\n");
		check();

		assertHas(text(), "- Maven build: `" + app + "`");
		assertEquals(List.of(), listed(NOT_READ));
	}

	/** Only the linked folder is outside git. The check still uses git for the rest of the project. */
	@Test
	void aLinkToAFolderOutsideTheRepositoryIsNamed() throws IOException {
		Path project = ws.bundle("com.x.app", "com.x.app");
		TestWorkspace.write(tmp.resolve("outside/a/shared.sh"), COMMAND);
		link(project.resolve("shared"), tmp.resolve("outside"));
		repository(project, ".");
		TestWorkspace.write(project.resolve("new.sh"), COMMAND);
		check();

		assertEquals(Set.of(project.resolve("shared/a/shared.sh")), refused());
		assertEquals(List.of(project.resolve("shared").toString()), listed(WITHOUT_GIT));
		assertEquals(List.of(project.toString()), listed(NOT_READ));
	}
}
