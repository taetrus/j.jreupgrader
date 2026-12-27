package com.kk.jreupgrader.check;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.kk.pde2tycho.model.Project;
import com.kk.pde2tycho.resolve.ArtifactResolver;
import com.kk.pde2tycho.scan.StartFile;
import com.kk.pde2tycho.scan.TargetBundle;
import com.kk.pde2tycho.scan.Unread;
import com.kk.pde2tycho.scan.WorkspaceContents;
import com.kk.pde2tycho.scan.WorkspaceScanner;
import com.kk.pde2tycho.xml.Xml;

/** Lists what blocks the upgrade of one application. Only reads: it changes nothing and does not start the application. */
public final class ReadinessCheck {

	private static final String JAVA_21 = "JavaSE-21";

	private ReadinessCheck() {
	}

	/**
	 * @param folder      the root folder of a Tycho application, or an Eclipse workspace
	 * @param given       the workspace for a Tycho application. It can be null.
	 * @param eclipseHome the Eclipse installation, for a target platform that names it. It can be null.
	 * @param repository  the local Maven repository. If it is null, the settings of Maven decide.
	 */
	public static ReadinessReport run(Path folder, Path given, Path eclipseHome, Path repository)
			throws IOException, UsageException {
		List<Finding> findings = new ArrayList<>();
		List<TychoBuild> builds = Stream.ofNullable(TychoBuild.read(folder, repository)).toList();
		if (builds.isEmpty() && given != null) {
			throw new UsageException("--workspace is only for a Tycho application, and " + folder
					+ " has no pom.xml that uses Tycho");
		}
		Path workspace = given != null ? given : WorkspaceScanner.isWorkspace(folder) ? folder : null;
		if (builds.isEmpty() && workspace == null) {
			throw new IOException(folder + " is not an Eclipse workspace (no .metadata/.plugins), and not the root folder of"
					+ " a Tycho application (no pom.xml that uses Tycho)");
		}
		WorkspaceScanner scanner = new WorkspaceScanner(ArtifactResolver.OFFLINE, eclipseHome, List.of(), progress -> {
		});
		TrackedFiles tracked = new TrackedFiles();
		WorkspaceContents contents = null;
		if (builds.isEmpty()) {
			contents = scanner.read(workspace, tracked::select);
			builds = TychoBuild.find(contents.projectFolders(), repository, findings);
		}
		List<Path> modules = builds.stream().flatMap(b -> b.modules.stream()).toList();
		if (!builds.isEmpty()) {
			List<Path> targetFiles = new ArrayList<>();
			for (TychoBuild build : builds) {
				targetFiles.addAll(build.targetFiles(findings));
			}
			tracked = new TrackedFiles(); // the first scan also found files in the output of the modules
			contents = scanner.readModules(modules, targetFiles, workspace, tracked::select);
		}
		List<Project> all = contents.inventory().projects();
		List<Project> projects = builds.isEmpty() ? all : in(modules, all);
		List<Bundle> bundles = bundles(projects, contents);
		if (builds.isEmpty()) {
			mavenBuild(bundles, findings);
		} else if (workspace != null) {
			List<Path> notCompared = new ArrayList<>(contents.workspaceFolders());
			builds.forEach(build -> notCompared.addAll(build.aggregators()));
			new WorkspaceDifferences(projects, without(in(notCompared, projects), projects), without(projects, all), findings)
					.report();
		}
		ApplicationSource source = source(builds, workspace, contents, findings);
		contents.unread().forEach(unread -> findings.add(new Finding(type(unread.kind()), unread.text())));
		List<LocalMaven> mavens = builds.isEmpty() ? List.of(new LocalMaven(workspace, repository))
				: builds.stream().map(build -> build.maven).toList();
		mavens.stream().flatMap(maven -> maven.unreadable.stream()).distinct()
				.forEach(text -> findings.add(new Finding(FindingType.UNREADABLE_PROJECT, text + ".")));
		TargetPlatform platform = new TargetPlatform(mavens.get(0), workspace, contents);
		for (String location : contents.inventory().target().locations()) {
			platform.addLocation(Xml.parse(location));
		}
		builds.forEach(build -> build.addTo(platform));
		platform.resolve();
		platform.report(findings);
		if (!builds.isEmpty() && platform.bundles().isEmpty() && platform.missing().isEmpty()
				&& findings.stream().noneMatch(f -> f.type() == FindingType.UNREADABLE_TARGET_PLATFORM)) {
			findings.add(new Finding(FindingType.UNREADABLE_TARGET_PLATFORM,
					"The check found no target platform in the Maven build."));
		}
		List<String> equinoxVersions = EquinoxCheck.run(allBundles(bundles, platform), findings);
		ApiCheck.run(bundles, !builds.isEmpty(), platform.bundles(), platform.missing(), equinoxVersions, findings);
		SourceCheck.run(projects, builds, findings);
		List<StartFile> startFiles = startFiles(contents.startFiles(), real(modules), findings);
		tracked.report(contents.projectFolders(), findings);
		List<LauncherScript> scripts = new ArrayList<>();
		for (StartFile file : startFiles) {
			StartFileText startFile = StartFileText.read(file, findings);
			if (startFile.text != null) {
				JvmOptionCheck.run(startFile, findings);
			}
			if (file.type().equals(StartFile.SCRIPT)) {
				scripts.add(new LauncherScript(file.file().toString(), JavaCommandSearch.run(startFile)));
			}
		}
		executionEnvironments(bundles, findings);
		return new ReadinessReport(source, contents.projectFolders(), equinoxVersions, bundles, platform.bundles(),
				projects.stream().filter(p -> !p.kind().isBundle()).toList(),
				waysToStart(startFiles, findings), scripts, findings);
	}

	private static List<Bundle> bundles(List<Project> projects, WorkspaceContents contents) {
		return projects.stream().filter(p -> p.kind().isBundle()).map(p -> new Bundle(p.bsn(),
				p.version(), contents.executionEnvironments().get(p.name()), p.path())).toList();
	}

	private static ApplicationSource source(List<TychoBuild> builds, Path workspace, WorkspaceContents contents,
			List<Finding> findings) {
		Set<String> tychoVersions = new TreeSet<>();
		for (TychoBuild build : builds) {
			tychoVersions.addAll(build.tychoVersions(findings));
			build.report(contents.unread(), findings);
		}
		List<Path> roots = builds.stream().map(b -> b.root).toList();
		if (roots.size() > 1) {
			findings.add(new Finding(FindingType.MAVEN_BUILD, "The workspace has projects of " + roots.size()
					+ " Maven builds: `" + roots.stream().map(Path::toString).collect(Collectors.joining("`, `"))
					+ "`. This report is for all of them, with the local Maven repository of the first one. If they are modules"
					+ " of one build, or to check only one, give the root folder of the build, and give the workspace with the"
					+ " option `--workspace`."));
		}
		return new ApplicationSource(roots, List.copyOf(tychoVersions), workspace);
	}

	/** The projects that are in one of the folders. A folder can have two paths, because of symbolic links. */
	private static List<Project> in(List<Path> folders, List<Project> projects) throws IOException {
		Set<Path> real = real(folders);
		List<Project> found = new ArrayList<>();
		for (Project project : projects) {
			if (real.contains(Path.of(project.path()).toRealPath())) {
				found.add(project);
			}
		}
		return found;
	}

	private static Set<Path> real(List<Path> folders) throws IOException {
		Set<Path> real = new HashSet<>();
		for (Path folder : folders) {
			real.add(folder.toRealPath());
		}
		return real;
	}

	private static List<Project> without(List<Project> removed, List<Project> projects) {
		return projects.stream().filter(p -> !removed.contains(p)).toList();
	}

	private static FindingType type(Unread.Kind kind) {
		return switch (kind) {
			case PROJECT -> FindingType.UNREADABLE_PROJECT;
			case TARGET_PLATFORM -> FindingType.UNREADABLE_TARGET_PLATFORM;
			case START_FILE -> FindingType.UNREADABLE_START_FILE;
		};
	}

	/**
	 * An application can use a bundle from the workspace in place of the one in the target platform. A bundle that is not on
	 * this computer has no file.
	 */
	private static List<TargetBundle> allBundles(List<Bundle> workspace, TargetPlatform target) {
		return Stream.of(workspace.stream().map(b -> new TargetBundle(Path.of(b.path()), b.name(), b.version())),
				target.bundles().stream(), target.missing().stream().map(b -> new TargetBundle(null, b.bsn(), b.version())))
				.flatMap(b -> b).toList();
	}

	private static void mavenBuild(List<Bundle> bundles, List<Finding> findings) {
		long withPom = bundles.stream().filter(b -> Files.isRegularFile(Path.of(b.path(), "pom.xml"))).count();
		if (withPom > 0) {
			findings.add(new Finding(FindingType.MAVEN_BUILD, withPom + " of " + bundles.size()
					+ " bundles have a pom.xml, but no Maven build with Tycho has them as modules. So the check reads the"
					+ " application as a PDE application."));
		}
	}

	private static void executionEnvironments(List<Bundle> bundles, List<Finding> findings) {
		Map<String, Long> counts = bundles.stream()
				.map(b -> b.executionEnvironments().isEmpty() ? "no execution environment"
						: String.join(", ", b.executionEnvironments()))
				.collect(Collectors.groupingBy(b -> b, TreeMap::new, Collectors.counting()));
		counts.remove(JAVA_21);
		counts.forEach((environment, count) -> findings.add(new Finding(FindingType.EXECUTION_ENVIRONMENT,
				(count == 1 ? "1 bundle declares " : count + " bundles declare ") + environment
						+ ". An upgraded bundle declares " + JAVA_21 + ".")));
	}

	/** Why a file does not start a Tycho application. Null if it does. */
	private static String notOfTheBuild(StartFile start, Set<Path> modules) throws IOException {
		Path folder = start.file().getParent();
		while (folder != null && !Files.isRegularFile(folder.resolve("pom.xml"))) {
			folder = folder.getParent();
		}
		if (folder == null) {
			// Eclipse can keep a launch configuration anywhere, but only Maven makes a product.
			return start.isLaunch() ? null : "it is not in a Maven module";
		}
		return modules.contains(folder.toRealPath()) ? null
				: "the Maven project in " + folder + " is not a module of it";
	}

	/** The files that belong to the application. {@code modules} is empty for a PDE application. */
	private static List<StartFile> startFiles(List<StartFile> all, Set<Path> modules, List<Finding> findings)
			throws IOException {
		List<StartFile> startFiles = new ArrayList<>();
		for (StartFile start : all) {
			String reason = modules.isEmpty() ? null : notOfTheBuild(start, modules);
			if (reason == null) {
				startFiles.add(start);
			} else if (startsTheApplication(start)) {
				findings.add(new Finding(FindingType.OTHER_LAUNCH, "File " + start.file() + " is not listed as a way to start"
						+ " the application, because " + reason + ". The check does not search it for JVM options."));
			}
		}
		return startFiles;
	}

	/** The check does not know what a script or an .ini file is for. */
	private static boolean startsTheApplication(StartFile file) {
		return file.isLaunch() || file.type().equals(StartFile.PRODUCT);
	}

	private static List<WayToStart> waysToStart(List<StartFile> startFiles, List<Finding> findings) {
		List<WayToStart> ways = new ArrayList<>();
		for (StartFile start : startFiles) {
			if (!startsTheApplication(start)) {
				continue;
			}
			String type = switch (start.type()) {
				case "org.eclipse.pde.ui.EquinoxLauncher" -> "OSGi Framework launch";
				case "org.eclipse.pde.ui.RuntimeWorkbench" -> "Eclipse Application launch";
				case "org.eclipse.jdt.launching.localJavaApplication" -> "Java Application launch";
				case "org.eclipse.debug.core.groups.GroupLaunchConfigurationType" -> "Launch group";
				case StartFile.PRODUCT -> "Product file";
				default -> null;
			};
			if (type != null) {
				ways.add(new WayToStart(start.name(), type, start.file().toString()));
			} else {
				findings.add(new Finding(FindingType.OTHER_LAUNCH, "Launch " + start.file()
						+ " is not listed as a way to start the application. Its type is " + start.type() + "."));
			}
		}
		return ways;
	}
}
