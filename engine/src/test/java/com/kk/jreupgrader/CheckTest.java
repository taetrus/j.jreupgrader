package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.nio.channels.FileChannel;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.scan.TestJars;
import com.kk.pde2tycho.scan.TestWorkspace;

/** The readiness check on small workspaces, through the command that a developer uses. */
class CheckTest {

	@TempDir
	Path tmp;

	TestWorkspace ws;
	Path reports;
	final ByteArrayOutputStream out = new ByteArrayOutputStream();
	final ByteArrayOutputStream err = new ByteArrayOutputStream();

	@BeforeEach
	void setUp() throws IOException {
		ws = new TestWorkspace(tmp);
		reports = tmp.resolve("reports");
	}

	int run(String... args) {
		return Main.run(args, new PrintStream(out, true), new PrintStream(err, true));
	}

	/** Runs the check and expects it to complete, whatever it finds. */
	void check(String... options) {
		List<String> args = new ArrayList<>(List.of("check", ws.root.toString(), "-o", reports.toString()));
		args.addAll(List.of(options));
		assertEquals(0, run(args.toArray(String[]::new)), err.toString());
		assertEquals("", err.toString());
	}

	/** The form for people, with the padding of its tables removed. */
	String text() throws IOException {
		return Files.readString(reports.resolve("readiness-report.md")).replaceAll(" +", " ");
	}

	Map<String, Object> json() throws IOException {
		return Json.parseObject(Files.readString(reports.resolve("readiness-report.json")));
	}

	void assertHas(String text, String part) {
		assertTrue(text.contains(part), () -> "no \"" + part + "\" in:\n" + text);
	}

	static String launch(String type, String attributes) {
		return "<launchConfiguration type=\"" + type + "\">" + attributes + "</launchConfiguration>";
	}

	/** The texts of the findings with this id. All of them must have this severity. */
	List<String> findings(String id, String severity) throws IOException {
		List<Object> found = Json.asList(json().get("findings")).stream()
				.filter(f -> id.equals(Json.getString(f, "id"))).toList();
		found.forEach(f -> assertEquals(severity, Json.getString(f, "severity")));
		return found.stream().map(f -> Json.getString(f, "text")).toList();
	}

	/** Makes a target platform from a folder with one Equinox for each version. Returns the folder. */
	Path equinox(String... versions) throws IOException {
		Path lib = targetPlatform("<location path=\"${project_loc:/com.x.target}/lib\" type=\"Directory\"/>").resolve("lib");
		for (String version : versions) {
			TestJars.bundle(lib.resolve("org.eclipse.osgi_" + version + ".jar"), "org.eclipse.osgi", version);
		}
		return Files.createDirectories(lib);
	}

	Path targetPlatform(String locations) throws IOException {
		Path project = ws.project("com.x.target", "com.x.target");
		TestWorkspace.write(project.resolve("t.target"),
				"<target name=\"t\"><locations>" + locations + "</locations></target>");
		ws.prefs("resource:/com.x.target/t.target");
		return project;
	}

	/** Expects one finding of this kind that names the file, and that the check still reported the bundle com.x.good. */
	void assertUnread(String id, Path file) throws IOException {
		List<String> found = findings(id, "needs-change");
		assertEquals(1, found.size(), json().toString());
		assertHas(found.get(0), file.toString());
		assertHas(text(), "`com.x.good`");
	}

	Path bundle(String bsn, String headers) throws IOException {
		Path dir = ws.bundle(bsn, bsn);
		TestWorkspace.write(dir.resolve("META-INF/MANIFEST.MF"), "Manifest-Version: 1.0\nBundle-SymbolicName: " + bsn
				+ "\nBundle-Version: 1.2.0.qualifier\n" + headers);
		return dir;
	}

	@Test
	void aPdeApplicationIsReportedWithItsBundles() throws IOException {
		bundle("com.x.api", "Bundle-RequiredExecutionEnvironment: JavaSE-1.8\n");
		bundle("com.x.nl", "Fragment-Host: com.x.api\n");
		check();

		assertHas(text(), "PDE application");
		assertHas(text(), "| `com.x.api` | 1.2.0.qualifier | JavaSE-1.8 |");
		assertHas(text(), "| `com.x.nl` | 1.2.0.qualifier | not declared |");
		assertEquals("pde", Json.getString(json(), "applicationType"));
		List<Object> bundles = Json.asList(json().get("bundles"));
		assertEquals(2, bundles.size());
		assertEquals("com.x.api", Json.getString(bundles.get(0), "name"));
		assertEquals("1.2.0.qualifier", Json.getString(bundles.get(0), "version"));
		assertEquals(List.of("JavaSE-1.8"), Json.get(bundles.get(0), "executionEnvironments"));
		assertEquals(ws.sources.resolve("com.x.api").toString(), Json.getString(bundles.get(0), "path"));
	}

	static final String OSGI = "org.eclipse.pde.ui.EquinoxLauncher";
	static final String ECLIPSE = "org.eclipse.pde.ui.RuntimeWorkbench";

	@Test
	void everyWayToStartTheApplicationIsReported() throws IOException {
		Path app = bundle("com.x.app", "");
		ws.launch("Local", launch(OSGI, "<setAttribute key=\"selected_workspace_bundles\">"
				+ "<setEntry value=\"com.x.app@default:default\"/></setAttribute>"));
		// This launch starts all plug-ins, so it has no list of bundles. Eclipse finds launch files at any depth.
		TestWorkspace.write(app.resolve("a/b/c/All.launch"), launch(ECLIPSE, ""));
		TestWorkspace.write(app.resolve("Swing.launch"), launch("org.eclipse.jdt.launching.localJavaApplication", ""));
		TestWorkspace.write(app.resolve("x.product"), "<product id=\"com.x.product\"/>");
		check();

		assertHas(text(), "| Local | OSGi Framework launch | `" + ws.plugins()
				.resolve("org.eclipse.debug.core/.launches/Local.launch") + "` |");
		assertHas(text(), "| All | Eclipse Application launch | `" + app.resolve("a/b/c/All.launch") + "` |");
		assertHas(text(), "| Swing | Java Application launch | `" + app.resolve("Swing.launch") + "` |");
		assertHas(text(), "| x | Product file | `" + app.resolve("x.product") + "` |");
		assertEquals(4, Json.asList(json().get("waysToStart")).size());
	}

	@Test
	void launchGroupsAndSymbolicLinksAreWaysToStart() throws IOException {
		Path app = bundle("com.x.app", "");
		Path launches = Files.createDirectory(tmp.resolve("launches"));
		TestWorkspace.write(launches.resolve("All.launch"),
				launch("org.eclipse.debug.core.groups.GroupLaunchConfigurationType", ""));
		Files.createSymbolicLink(app.resolve("linked"), launches);
		Files.createSymbolicLink(app.resolve("loop"), app);
		check();

		assertHas(text(), "| All | Launch group | `" + app.resolve("linked/All.launch") + "` |");
		assertEquals(1, Json.asList(json().get("waysToStart")).size());
		assertEquals(List.of(), findings("unreadable-project", "needs-change"));
	}

	@Test
	void launchesThatDoNotStartTheApplicationAreForInformation() throws IOException {
		bundle("com.x.app", "");
		ws.launch("Tests", launch("org.eclipse.pde.ui.JunitLaunchConfig", ""));
		ws.launch("Copy files", launch("org.eclipse.ui.externaltools.ProgramLaunchConfigurationType", ""));
		check();

		assertEquals(List.of(), json().get("waysToStart"));
		assertEquals(2, findings("other-launch", "information").size());
		assertHas(findings("other-launch", "information").get(0), "Copy files");
		assertHas(findings("other-launch", "information").get(1), "org.eclipse.pde.ui.JunitLaunchConfig");
	}

	@Test
	void copiesInBuildOutputAndGitAreNotWaysToStart() throws IOException {
		Path app = bundle("com.x.app", "");
		TestWorkspace.write(app.resolve("pom.xml"), "<project/>");
		TestWorkspace.write(app.resolve("target/products/x.product"), "<product/>");
		TestWorkspace.write(app.resolve(".git/x.launch"), launch(OSGI, ""));
		TestWorkspace.write(app.resolve(".classpath"), "<classpath><classpathentry kind=\"output\" path=\"bin\"/></classpath>");
		TestWorkspace.write(app.resolve("bin/z.product"), "<product/>");
		// Without a pom.xml next to it, a folder with the name target is not build output.
		TestWorkspace.write(bundle("com.x.deploy", "").resolve("target/y.product"), "<product/>");
		check();

		List<Object> ways = Json.asList(json().get("waysToStart"));
		assertEquals(List.of("y"), ways.stream().map(w -> Json.getString(w, "name")).toList());
	}

	@Test
	void equinoxBelow313BlocksTheUpgrade() throws IOException {
		equinox("3.9.1.v20140110-1610");
		check();

		assertHas(text(), "- Equinox: 3.9.1.v20140110-1610\n");
		assertEquals(List.of("3.9.1.v20140110-1610"), json().get("equinoxVersions"));
		assertEquals(1, findings("equinox-too-old", "blocks").size());
		assertHas(findings("equinox-too-old", "blocks").get(0), "3.13.0");
		assertHas(out.toString(), "1 block(s) the upgrade");
	}

	@Test
	void equinox313IsNewEnough() throws IOException {
		equinox("3.13.0.v20180409-1500");
		check();

		assertHas(text(), "- Equinox: 3.13.0.v20180409-1500\n");
		assertHas(text(), "### Needs a change (0)\n\nNone.\n");
		assertHas(text(), "## Bundles (0)\n\nNone.\n");
		assertEquals(List.of(), json().get("findings"));
	}

	@Test
	void severalEquinoxVersionsAreReported() throws IOException {
		equinox("3.23.0", "3.8.2");
		check();

		assertHas(text(), "- Equinox: 3.8.2, 3.23.0\n");
		assertEquals(1, findings("equinox-several-versions", "needs-change").size());
		assertEquals(1, findings("equinox-too-old", "blocks").size());
		assertHas(findings("equinox-too-old", "blocks").get(0), "org.eclipse.osgi_3.8.2.jar");
	}

	@Test
	void aTargetPlatformWithoutEquinoxIsReported() throws IOException {
		equinox();
		check();

		assertHas(text(), "- Equinox: not found\n");
		assertEquals(List.of(), json().get("equinoxVersions"));
		assertEquals(1, findings("equinox-not-found", "needs-change").size());
	}

	@Test
	void anEquinoxVersionThatIsNotAVersionIsReported() throws IOException {
		equinox("3.x");
		check();

		assertHas(text(), "- Equinox: 3.x\n");
		assertHas(findings("equinox-version-unreadable", "needs-change").get(0), "3.x");
	}

	@Test
	void targetLocationsThatNeedADownloadAreReported() throws IOException {
		targetPlatform("<location type=\"Maven\"/><location type=\"InstallableUnit\"/>");
		check();

		assertHas(findings("target-locations-not-read", "information").get(0), "2 Maven or p2 locations");
	}

	@Test
	void bundlesThatDoNotDeclareJava21NeedAChange() throws IOException {
		bundle("com.x.a", "Bundle-RequiredExecutionEnvironment: JavaSE-1.8\n");
		bundle("com.x.b", "Bundle-RequiredExecutionEnvironment: JavaSE-1.8\n");
		bundle("com.x.c", "Bundle-RequiredExecutionEnvironment: J2SE-1.5\n");
		bundle("com.x.d", "Bundle-RequiredExecutionEnvironment: JavaSE-21\n");
		bundle("com.x.e", "");
		check();

		assertEquals(
				List.of("1 bundle declares J2SE-1.5. An upgraded bundle declares JavaSE-21.",
						"2 bundles declare JavaSE-1.8. An upgraded bundle declares JavaSE-21.",
						"1 bundle declares no execution environment. An upgraded bundle declares JavaSE-21."),
				findings("execution-environment", "needs-change"));
	}

	@Test
	void allDeclaredExecutionEnvironmentsCount() throws IOException {
		bundle("com.x.a", "Bundle-RequiredExecutionEnvironment: JavaSE-21, JavaSE-1.8\n");
		bundle("com.x.b", "Require-Capability: osgi.ee;filter:=\"(&(osgi.ee=JavaSE)(version=1.8))\"\n");
		check();

		assertHas(text(), "| `com.x.a` | 1.2.0.qualifier | JavaSE-21, JavaSE-1.8 |");
		assertHas(text(), "| `com.x.b` | 1.2.0.qualifier | JavaSE-1.8 |");
		assertEquals(2, findings("execution-environment", "needs-change").size());
	}

	@Test
	void aDamagedManifestIsAFinding() throws IOException {
		bundle("com.x.good", "");
		Path manifest = bundle("com.x.bad", "This line is not a header\n").resolve("META-INF/MANIFEST.MF");
		check();
		assertUnread("unreadable-project", manifest);
	}

	@Test
	void aProjectWithoutItsFolderIsAFinding() throws IOException {
		bundle("com.x.good", "");
		Path folder = ws.project("com.x.gone", "com.x.gone");
		Files.delete(folder);
		check();
		assertUnread("unreadable-project", folder);
	}

	@Test
	void aFolderWithoutReadAccessIsAFinding() throws IOException {
		Path folder = Files.createDirectory(bundle("com.x.good", "").resolve("private"));
		folder.toFile().setReadable(false);
		try {
			assumeFalse(Files.isReadable(folder));
			check();
			assertUnread("unreadable-project", folder);
		} finally {
			folder.toFile().setReadable(true);
		}
	}

	@Test
	void damagedBuildPropertiesDoNotHideTheBundle() throws IOException {
		Path project = bundle("com.x.good", "");
		TestWorkspace.write(project.resolve("build.properties"), "source.. = src\\util\n");
		check();
		assertUnread("unreadable-project", project.resolve("build.properties"));
	}

	@Test
	void aPluginProjectWithoutAUsableManifestIsAFinding() throws IOException {
		bundle("com.x.good", "");
		Path empty = ws.project("com.x.empty", "com.x.empty").resolve("META-INF/MANIFEST.MF");
		TestWorkspace.write(empty, "");
		Path none = ws.project("com.x.none", "com.x.none");
		TestWorkspace.write(none.resolve(".project"), "<projectDescription><natures>"
				+ "<nature>org.eclipse.pde.PluginNature</nature></natures></projectDescription>");
		check();

		List<String> found = findings("unreadable-project", "needs-change");
		assertEquals(2, found.size(), found.toString());
		assertHas(found.get(0), empty + " has no Bundle-SymbolicName");
		assertHas(found.get(1), none.resolve("META-INF/MANIFEST.MF") + " does not exist");
	}

	/** The JDK refuses these manifests, but Eclipse and Equinox accept them. */
	@Test
	void manifestsThatOnlyEclipseAcceptsAreRead() throws IOException {
		Path manifest = Path.of("META-INF/MANIFEST.MF");
		TestWorkspace.write(ws.project("a", "a").resolve(manifest), "\uFEFFManifest-Version: 1.0\r\n"
				+ "Bundle-SymbolicName:com.x.a\r\nBundle-Version:1.0.0\r\nImport-Package: " + "org.x,".repeat(200) + "org.y\r\n"
				+ "Bundle-RequiredExecutionEnvironment: Java\r\n SE-1.8\r\n\r\nThis is after the headers\r\n");
		check();
		assertHas(text(), "| `com.x.a` | 1.0.0 | JavaSE-1.8 |");
		assertEquals(List.of(), findings("unreadable-project", "needs-change"));
	}

	@Test
	void linkedFoldersOfEclipseAreAFinding() throws IOException {
		TestWorkspace.write(bundle("com.x.good", "").resolve(".project"), "<projectDescription><linkedResources><link>"
				+ "<name>launches</name><type>2</type><location>/x</location></link></linkedResources></projectDescription>");
		check();
		assertHas(findings("unreadable-project", "needs-change").get(0), "launches");
	}

	/** The root of a Windows drive is a folder without a name. The root of a zip file system is the same. */
	@Test
	void aProjectAtTheRootOfADriveIsRead() throws IOException {
		URI drive = URI.create("jar:" + tmp.resolve("drive.zip").toUri());
		try (FileSystem zip = FileSystems.newFileSystem(drive, Map.of("create", "true"))) {
			TestWorkspace.write(zip.getPath("/META-INF/MANIFEST.MF"), "Bundle-SymbolicName: com.x.root\n");
			Path project = Files.createDirectories(ws.plugins().resolve("org.eclipse.core.resources/.projects/root"));
			Files.write(project.resolve(".location"), TestWorkspace.locationBytes(drive + "!/"));
			check();
		}
		assertHas(text(), "| `com.x.root` |");
	}

	@Test
	void damagedStartFilesAreFindings() throws IOException {
		Path project = bundle("com.x.good", "");
		TestWorkspace.write(project.resolve("a.launch"), "<launchConfiguration");
		TestWorkspace.write(project.resolve("b.product"), "not XML");
		TestWorkspace.write(project.resolve("c.launch"), launch(OSGI, ""));
		check();

		List<String> found = findings("unreadable-start-file", "needs-change");
		assertEquals(2, found.size());
		assertHas(found.get(0), project.resolve("a.launch").toString());
		assertHas(found.get(1), project.resolve("b.product").toString());
		assertHas(text(), "| c | OSGi Framework launch |");
	}

	@Test
	void startFilesWithTheWrongContentAreFindings() throws IOException {
		Path project = bundle("com.x.good", "");
		TestWorkspace.write(project.resolve("a.launch"), "<html/>");
		TestWorkspace.write(project.resolve("b.launch"), "<launchConfiguration/>");
		TestWorkspace.write(project.resolve("c.launch"), launch(OSGI, "<setAttribute key=\"selected_workspace_bundles\">"
				+ "<setEntry value=\"com.x.good@abc:default\"/></setAttribute>"));
		TestWorkspace.write(project.resolve("d.product"), "<html/>");
		check();

		List<String> found = findings("unreadable-start-file", "needs-change");
		assertEquals(4, found.size(), found.toString());
		for (String file : List.of("a.launch", "b.launch", "c.launch", "d.product")) {
			assertTrue(found.stream().anyMatch(f -> f.contains(project.resolve(file).toString())), file + found);
		}
		assertTrue(found.stream().anyMatch(f -> f.contains("its bundle list is damaged")), found.toString());
		assertEquals(1, Json.asList(json().get("waysToStart")).size());
	}

	@Test
	void aDamagedTargetPlatformIsAFinding() throws IOException {
		bundle("com.x.good", "");
		Path target = targetPlatform("<location").resolve("t.target");
		check();
		assertUnread("unreadable-target-platform", target);
		assertEquals(1, findings("equinox-not-found", "needs-change").size());
	}

	@Test
	void damagedPdeSettingsAreAFinding() throws IOException {
		bundle("com.x.good", "");
		ws.prefs("resource:/com.x.target/\\unit.target");
		check();
		assertUnread("unreadable-target-platform",
				ws.plugins().resolve("org.eclipse.core.runtime/.settings/org.eclipse.pde.core.prefs"));
	}

	@Test
	void aWorkspaceWithoutATargetPlatformIsAFinding() throws IOException {
		check();
		assertEquals(1, findings("unreadable-target-platform", "needs-change").size());
	}

	@Test
	void aDamagedJarInTheTargetPlatformIsAFinding() throws IOException {
		bundle("com.x.good", "");
		Path jar = equinox("3.13.0").resolve("bad.jar");
		TestWorkspace.write(jar, "not a jar");
		check();
		assertUnread("unreadable-target-platform", jar);
		assertHas(text(), "- Equinox: 3.13.0\n");
	}

	@Test
	void targetLocationsThatCannotBeReadAreFindings() throws IOException {
		Path gone = tmp.resolve("gone");
		targetPlatform("<location path=\"" + gone + "\" type=\"Directory\"/><location type=\"Feature\" id=\"f\"/>");
		check();

		List<String> found = findings("unreadable-target-platform", "needs-change");
		assertEquals(2, found.size());
		assertHas(found.get(0), gone.toString());
		assertEquals("Target location type 'Feature' is not supported", found.get(1));
	}

	@Test
	void aTargetPlatformWithoutBundlesSaysWhy() throws IOException {
		Path empty = equinox();
		check();
		assertHas(findings("unreadable-target-platform", "needs-change").get(0), empty + " has no bundles");

		// The format of Eclipse 3.4 has no <locations>.
		Path target = ws.sources.resolve("com.x.target/t.target");
		TestWorkspace.write(target, "<target><location path=\"/x\"/></target>");
		check();
		assertHas(findings("unreadable-target-platform", "needs-change").get(0), target + " has no locations");
	}

	@Test
	void theNameOfTheTargetFileCanHaveSpaces() throws IOException {
		Path project = targetPlatform("");
		Files.move(project.resolve("t.target"), project.resolve("my target.target"));
		ws.prefs("resource:/com.x.target/my%20target.target");
		check();
		assertHas(findings("unreadable-target-platform", "needs-change").get(0), "my target.target has no locations");
	}

	@Test
	void anUnpackedEquinoxAndOneInTheWorkspaceCount() throws IOException {
		TestWorkspace.write(equinox("3.13.0").resolve("org.eclipse.osgi/META-INF/MANIFEST.MF"),
				"Bundle-SymbolicName: org.eclipse.osgi; singleton:=true\nBundle-Version: 3.8.2\n");
		bundle("org.eclipse.osgi", "");
		check();
		assertHas(text(), "- Equinox: 1.2.0.qualifier, 3.8.2, 3.13.0\n");
		assertEquals(2, findings("equinox-too-old", "blocks").size());
	}

	@Test
	void onlyTheBundlesThatTheTargetFileSelectsCount() throws IOException {
		equinox("3.8.2", "3.18.0");
		Path target = ws.sources.resolve("com.x.target/t.target");
		String all = Files.readString(target);
		Files.writeString(target, all.replace("</target>",
				"<includeBundles><plugin id=\"org.eclipse.osgi\" version=\"3.18.0\"/></includeBundles></target>"));
		check();
		assertHas(text(), "- Equinox: 3.18.0\n");
		assertEquals(List.of(), findings("equinox-too-old", "blocks"));

		Files.writeString(target, all.replace("</target>",
				"<includeBundles><feature id=\"org.eclipse.rcp\"/></includeBundles></target>"));
		check();
		assertHas(findings("unreadable-target-platform", "needs-change").get(0), "selects features");
		assertEquals(1, findings("equinox-too-old", "blocks").size());
	}

	@Test
	void theFolderOfEclipseIsAnOption() throws IOException {
		Path eclipse = tmp.resolve("eclipse");
		TestJars.bundle(eclipse.resolve("plugins/org.eclipse.osgi.jar"), "org.eclipse.osgi", "3.13.0");
		targetPlatform("<location path=\"${eclipse_home}\" type=\"Directory\"/>");
		check();
		assertHas(findings("unreadable-target-platform", "needs-change").get(0), "--eclipse-home");

		check("--eclipse-home", eclipse.toString());
		assertHas(text(), "- Equinox: 3.13.0\n");
	}

	void assertIncorrectUse(String message, String... args) {
		err.reset();
		assertEquals(2, run(args));
		assertHas(err.toString(), "jreupgrader: " + message + "\nUsage: ");
	}

	@Test
	void incorrectUseIsExplained() {
		String root = ws.root.toString();
		assertIncorrectUse("check needs one workspace", "check");
		assertIncorrectUse("check needs one workspace", "check", root, root);
		assertIncorrectUse("-o needs a folder", "check", root, "-o");
		assertIncorrectUse("--eclipse-home needs a folder", "check", root, "--eclipse-home");
		assertIncorrectUse("unknown option --force", "check", root, "--force");
	}

	@Test
	void aFolderThatIsNotAWorkspaceIsAFailure() {
		assertEquals(1, run("check", tmp.toString(), "-o", reports.toString()));
		assertHas(err.toString(), tmp + " is not an Eclipse workspace");
		assertFalse(Files.exists(reports));
	}

	@Test
	void theReportsCannotGoIntoTheApplication() throws IOException {
		Path project = bundle("com.x.app", "");
		String root = ws.root.toString();
		assertIncorrectUse("the reports cannot go into " + ws.root.toRealPath(), "check", root, "-o", root);
		assertIncorrectUse("the reports cannot go into " + project.toRealPath(), "check", root, "-o",
				project.resolve("new/reports").toString());
		Path link = Files.createSymbolicLink(tmp.resolve("link"), project);
		assertIncorrectUse("the reports cannot go into " + project.toRealPath(), "check", root, "-o", link.toString());
		assertFalse(Files.exists(project.resolve("new")));

		Path damaged = bundle("com.x.bad", "This line is not a header\n");
		assertIncorrectUse("the reports cannot go into " + damaged.toRealPath(), "check", root, "-o", damaged.toString());
	}

	/** Every file and folder below the root, with the content of each file and the time of its last change. */
	static Map<String, String> snapshot(Path root) throws IOException {
		Map<String, String> files = new TreeMap<>();
		try (Stream<Path> paths = Files.walk(root)) {
			for (Path path : (Iterable<Path>) paths::iterator) {
				String content = Files.isDirectory(path) ? "folder" : HexFormat.of().formatHex(Files.readAllBytes(path));
				files.put(root.relativize(path).toString(), Files.getLastModifiedTime(path) + " " + content);
			}
		}
		return files;
	}

	/** One project is in git with a change that is not committed, one is not in git, and Eclipse has the workspace open. */
	@Test
	void theCheckChangesNothingWhileTheDeveloperWorks() throws Exception {
		Path inGit = bundle("com.x.a", "");
		bundle("com.x.b", "This line is not a header\n");
		equinox("3.13.0");
		ws.launch("Local", launch(OSGI, ""));
		assertEquals(0, new ProcessBuilder("git", "init", "-q", inGit.toString()).inheritIO().start().waitFor());
		assertEquals(0, new ProcessBuilder("git", "-C", inGit.toString(), "add", ".").inheritIO().start().waitFor());
		TestWorkspace.write(inGit.resolve("New.java"), "class New {}");
		Path lock = ws.root.resolve(".metadata/.lock");
		Map<String, String> before;
		Map<String, String> after;
		try (FileChannel eclipse = FileChannel.open(lock, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
			assertNotNull(eclipse.tryLock());
			before = snapshot(tmp);
			check();
			after = snapshot(tmp);
		}
		after.keySet().removeIf(path -> path.startsWith("reports"));
		before.remove("");
		after.remove("");
		assertEquals(before, after);
		assertTrue(before.size() > 20, before.keySet().toString());
		assertHas(text(), "`com.x.a`");
	}

	/** Without this, a report with no blocker looks like permission to upgrade. */
	@Test
	void theReportSaysWhatIsNotCheckedYet() throws IOException {
		equinox("3.13.0");
		check();

		String section = text().split("## Not checked yet\n")[1].split("\n## Findings\n")[0];
		List<Object> notChecked = Json.asList(json().get("notCheckedYet"));
		assertEquals(notChecked.size(), section.lines().filter(line -> line.startsWith("- ")).count());
		notChecked.forEach(item -> assertHas(section, "\n- " + item + "\n"));
		for (String topic : List.of("APIs that Java 21 lacks", "JVM options that Java 21 refuses", "Start scripts",
				"default charset", "Maven modules")) {
			assertHas(section, topic);
		}
		assertHas(text(), "### Blocks the upgrade (0)\n\nNone found, but this version does not check everything."
				+ " See \"Not checked yet\".\n");
		assertHas(out.toString(), "This version does not check everything. See \"Not checked yet\" in the report.");
	}

	@Test
	void bothFormsHaveTheSameFindings() throws IOException {
		bundle("com.x.a", "Bundle-RequiredExecutionEnvironment: JavaSE-1.8\n");
		bundle("com.x.b", "This line is not a header\n");
		equinox("3.8.2", "3.13.0");
		ws.launch("Tests", launch("org.eclipse.pde.ui.JunitLaunchConfig", ""));
		check();

		Map<String, String> titles = Map.of("blocks", "Blocks the upgrade", "needs-change", "Needs a change",
				"information", "For information");
		List<Object> findings = Json.asList(json().get("findings"));
		assertEquals(5, findings.size());
		for (Object finding : findings) {
			String section = text().split("### " + titles.get(Json.getString(finding, "severity")))[1].split("\n#")[0];
			assertHas(section, "\n- " + Json.getString(finding, "text") + "\n");
		}
		assertEquals(5, text().lines().dropWhile(line -> !line.equals("## Findings"))
				.takeWhile(line -> !line.startsWith("## Bundles")).filter(line -> line.startsWith("- ")).count());
	}

	@Test
	void projectsThatAreNotBundlesAreListed() throws IOException {
		TestWorkspace.write(ws.project("com.x.feature", "com.x.feature").resolve("feature.xml"),
				"<feature id=\"com.x\" version=\"1.0.0\"/>");
		Path docs = ws.project("docs", "docs");
		equinox("3.13.0");
		check();

		assertHas(text(), "| docs | other | `" + docs + "` |");
		assertHas(text(), "| com.x.feature | feature |");
		assertHas(text(), "| com.x.target | target platform |");
		assertEquals(3, Json.asList(json().get("otherProjects")).size());
	}

	@Test
	void bundlesWithAMavenBuildAreReported() throws IOException {
		TestWorkspace.write(bundle("com.x.a", "").resolve("pom.xml"), "<project/>");
		bundle("com.x.b", "");
		check();
		assertHas(findings("maven-build", "information").get(0), "1 of 2 bundles");
	}
}
