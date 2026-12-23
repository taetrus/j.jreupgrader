package com.kk.pde2tycho.scan;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemLoopException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.kk.pde2tycho.model.Inventory;
import com.kk.pde2tycho.model.Kind;
import com.kk.pde2tycho.model.Launch;
import com.kk.pde2tycho.model.LaunchBundle;
import com.kk.pde2tycho.model.Project;
import com.kk.pde2tycho.model.Target;
import com.kk.pde2tycho.model.TargetJar;
import com.kk.pde2tycho.resolve.ArtifactResolver;
import com.kk.pde2tycho.xml.Xml;

/** Reads an Eclipse workspace: its .metadata, and the projects and target platform that it names. Never writes anything. */
public final class WorkspaceScanner {

	public static final List<String> DEFAULT_ENVIRONMENTS = List.of("macosx/cocoa/aarch64", "macosx/cocoa/x86_64",
			"win32/win32/x86_64");
	public static final String TYCHO_VERSION = "5.0.4";

	/** After this many failed lookups in a row, Central is treated as unreachable. */
	private static final int MAX_CONSECUTIVE_LOOKUP_FAILURES = 3;

	/** Progress is reported after every this many target jars (a Profile location can hold hundreds). */
	private static final int PROGRESS_EVERY = 25;

	private static final String EMPTY_TARGET_ADVICE = "; the generated target platform starts empty. To fill it, add a Maven"
			+ " or p2 (InstallableUnit) location to target.locations in migration.json, or rescan with a real .target";

	private final ArtifactResolver resolver;
	private final Path eclipseHome;
	private final List<Path> extraProjects;
	private final Consumer<String> progress;

	public WorkspaceScanner(ArtifactResolver resolver, Path eclipseHome, List<Path> extraProjects,
			Consumer<String> progress) {
		this.resolver = resolver;
		this.eclipseHome = eclipseHome;
		this.extraProjects = extraProjects;
		this.progress = progress;
	}

	public Inventory scan(Path workspace) throws IOException {
		return read(workspace).inventory();
	}

	public WorkspaceContents read(Path workspace) throws IOException {
		Path plugins = workspace.resolve(".metadata/.plugins");
		if (!Files.isDirectory(plugins)) {
			throw new IOException(workspace + " is not an Eclipse workspace (no .metadata/.plugins)");
		}
		ScanLog log = new ScanLog();
		List<String> warnings = log.warnings;
		Map<String, Path> locations = projectLocations(workspace, plugins, log);
		for (Path extra : extraProjects) {
			Path dir = extra.toAbsolutePath().normalize();
			String name = dir.getFileName().toString();
			if (!Files.isDirectory(dir)) {
				warnings.add("--add-project " + extra + " is not a directory; skipped");
			} else if (locations.putIfAbsent(name, dir) != null) {
				warnings.add("--add-project " + extra + ": the workspace already has a project named " + name
						+ "; kept the workspace one");
			}
		}
		List<Project> projects = deselectIncompleteFeatures(readProjects(locations, log), warnings);
		String groupId = groupId(projects);
		List<TargetBundle> targetBundles = new ArrayList<>();
		Target target = readActiveTarget(workspace, plugins, locations, targetBundles, log);
		List<StartFile> startFiles = readStartFiles(plugins, locations, log);
		List<Launch> launches = readLaunches(startFiles, plugins, groupId, log);
		return new WorkspaceContents(new Inventory(workspace.toString(), groupId, "1.0.0-SNAPSHOT", TYCHO_VERSION,
				DEFAULT_ENVIRONMENTS, projects, target, launches, warnings), List.copyOf(locations.values()),
				executionEnvironments(projects, locations), targetBundles, startFiles, log.unread);
	}

	// ---- projects ------------------------------------------------------------

	private static Map<String, Path> projectLocations(Path workspace, Path plugins, ScanLog log) {
		Map<String, Path> result = new TreeMap<>();
		Path dir = plugins.resolve("org.eclipse.core.resources/.projects");
		if (!Files.isDirectory(dir)) {
			return result;
		}
		try (Stream<Path> entries = Files.list(dir)) {
			for (Path entry : (Iterable<Path>) entries::iterator) {
				String name = entry.getFileName().toString();
				if (name.startsWith(".")) {
					continue;
				}
				Path location;
				try {
					location = readLocation(entry.resolve(".location"));
				} catch (IOException | RuntimeException e) {
					// e.g. a project on a non-file: file system, or a malformed URI
					log.unread(Unread.Kind.PROJECT,
							"Project " + name + ": cannot read its location (" + e.getMessage() + "); skipped");
					continue;
				}
				if (location == null) {
					location = workspace.resolve(name);
				}
				if (Files.isDirectory(location)) {
					result.put(name, location);
				} else {
					log.unread(Unread.Kind.PROJECT,
							"Project " + name + ": location " + location + " does not exist; skipped");
				}
			}
		} catch (IOException | UncheckedIOException e) {
			log.unread(Unread.Kind.PROJECT, "Cannot read all projects in " + dir + " (" + ScanLog.reason(e) + ")");
		}
		return result;
	}

	/** Eclipse's binary .location file holds the project URI as a length-prefixed "URI//..." string. */
	static Path readLocation(Path file) throws IOException {
		if (!Files.isRegularFile(file)) {
			return null;
		}
		byte[] bytes = Files.readAllBytes(file);
		byte[] marker = "URI//".getBytes(StandardCharsets.US_ASCII);
		for (int i = 2; i + marker.length <= bytes.length; i++) {
			if (Arrays.equals(bytes, i, i + marker.length, marker, 0, marker.length)) {
				int length = ((bytes[i - 2] & 0xff) << 8) | (bytes[i - 1] & 0xff);
				String uri = new String(bytes, i + marker.length, length - marker.length, StandardCharsets.UTF_8);
				return Path.of(URI.create(uri));
			}
		}
		return null;
	}

	private static Map<String, List<String>> executionEnvironments(List<Project> projects,
			Map<String, Path> locations) throws IOException {
		Map<String, List<String>> result = new TreeMap<>();
		for (Project p : projects) {
			if (p.kind().isBundle()) {
				result.put(p.name(), ProjectReader.executionEnvironments(locations.get(p.name())));
			}
		}
		return result;
	}

	private static List<Project> readProjects(Map<String, Path> locations, ScanLog log) {
		List<Project> projects = new ArrayList<>();
		for (Map.Entry<String, Path> e : locations.entrySet()) {
			try {
				projects.add(ProjectReader.read(e.getKey(), e.getValue(), log));
			} catch (IOException | RuntimeException ex) {
				log.unread(Unread.Kind.PROJECT, "Project " + e.getKey() + " skipped: " + ScanLog.reason(ex));
			}
		}
		return projects;
	}

	/** A feature including plug-ins the workspace lacks would fail the build, so it starts deselected. */
	private static List<Project> deselectIncompleteFeatures(List<Project> projects, List<String> warnings) {
		Set<String> bundles = projects.stream().filter(p -> p.kind().isBundle())
				.map(Project::bsn).collect(Collectors.toSet());
		List<Project> out = new ArrayList<>();
		for (Project p : projects) {
			if (p.kind() == Kind.FEATURE) {
				List<String> missing = p.featurePlugins().stream().filter(id -> !bundles.contains(id)).toList();
				if (!missing.isEmpty()) {
					warnings.add("Feature " + p.bsn() + " deselected: it includes plug-ins that are not workspace projects ("
							+ String.join(", ", missing) + "). Add them with --add-project, or leave it deselected:"
							+ " the p2 repository lists bundles directly");
					p = p.withSelected(false);
				}
			}
			out.add(p);
		}
		return out;
	}

	/** Longest common dot-separated prefix of the selected bundle names. */
	static String groupId(List<Project> projects) {
		List<String[]> names = projects.stream().filter(Project::selected).filter(p -> p.bsn() != null)
				.map(p -> p.bsn().split("\\.")).toList();
		if (names.isEmpty()) {
			return "migrated";
		}
		String[] first = names.get(0);
		int common = 0;
		while (common < first.length) {
			int index = common;
			if (!names.stream().allMatch(n -> n.length > index && n[index].equals(first[index]))) {
				break;
			}
			common++;
		}
		return common == 0 ? "migrated" : String.join(".", Arrays.copyOf(first, common));
	}

	// ---- target --------------------------------------------------------------

	private Target readActiveTarget(Path workspace, Path plugins, Map<String, Path> locations,
			List<TargetBundle> bundles, ScanLog log) {
		Path prefs = plugins.resolve("org.eclipse.core.runtime/.settings/org.eclipse.pde.core.prefs");
		Path file = null;
		TargetReader.Content content;
		try {
			String handle = activeTargetHandle(prefs);
			file = resolveHandle(handle, plugins, locations);
			if (file == null || !Files.isRegularFile(file)) {
				log.unread(Unread.Kind.TARGET_PLATFORM,
						"No active target file found (workspace_target_handle=" + handle + ")", EMPTY_TARGET_ADVICE);
				return new Target(null, List.of(), List.of(), List.of());
			}
			content = TargetReader.read(file, variables(workspace, locations), log);
		} catch (IOException | RuntimeException e) {
			// e.g. a malformed handle, a target file that is not XML, or a folder without read access
			log.unread(Unread.Kind.TARGET_PLATFORM, "Active target platform skipped: cannot read "
					+ (file == null ? prefs : file) + " (" + ScanLog.reason(e) + ")", EMPTY_TARGET_ADVICE);
			return new Target(file == null ? null : file.toString(), List.of(), List.of(), List.of());
		}
		for (Path unpacked : content.unpacked()) {
			try {
				Map<String, String> headers = Manifests.ofBundle(unpacked);
				String bsn = Manifests.clause(headers.get("Bundle-SymbolicName"));
				if (bsn != null) {
					bundles.add(new TargetBundle(unpacked, bsn, headers.getOrDefault("Bundle-Version", "0.0.0")));
				}
			} catch (IOException e) {
				log.unread(Unread.Kind.TARGET_PLATFORM, "Target bundle skipped: " + e.getMessage());
			}
		}
		List<TargetJar> resolved = new ArrayList<>();
		List<TargetJar> vendor = new ArrayList<>();
		int total = content.jars().size();
		if (total > 0) {
			progress.accept(resolver == ArtifactResolver.OFFLINE ? "Vendoring " + total + " directory jar(s) (offline)"
					: "Identifying " + total + " directory jar(s) on Maven Central...");
		}
		ArtifactResolver active = resolver;
		int failures = 0;
		int done = 0;
		for (Path jar : content.jars()) {
			if (++done % PROGRESS_EVERY == 0) {
				progress.accept("Identified " + done + "/" + total + " jars...");
			}
			JarInfo info;
			try {
				info = JarInfo.read(jar);
			} catch (IOException | RuntimeException e) {
				log.unread(Unread.Kind.TARGET_PLATFORM,
						"Target jar " + jar + " unreadable (" + e.getMessage() + "); skipped");
				continue;
			}
			if (info.bsn() == null) {
				log.warnings.add("Target jar " + jar + " has no Bundle-SymbolicName (PDE ignores it too); skipped");
				continue;
			}
			bundles.add(new TargetBundle(jar, info.bsn(), info.version()));
			Optional<String> gav = Optional.empty();
			String reason = "offline";
			if (active != ArtifactResolver.OFFLINE) {
				try {
					gav = active.findBySha1(info.sha1());
					failures = 0;
					reason = "not on Maven Central";
				} catch (IOException e) {
					reason = "Maven Central lookup failed: " + e.getMessage();
					if (++failures >= MAX_CONSECUTIVE_LOOKUP_FAILURES) {
						log.warnings.add("Maven Central unreachable (" + e.getMessage()
								+ "); the remaining directory jars are vendored");
						active = ArtifactResolver.OFFLINE;
					}
				}
			}
			TargetJar entry = new TargetJar(jar.toString(), info.sha1(), info.bsn(), info.version(), gav.orElse(null),
					gav.isPresent() ? null : reason);
			(gav.isPresent() ? resolved : vendor).add(entry);
		}
		bundles.removeIf(bundle -> !content.selects(bundle));
		return new Target(file.toString(), content.locations(), resolved, vendor);
	}

	private static String activeTargetHandle(Path prefs) throws IOException {
		if (!Files.isRegularFile(prefs)) {
			return null;
		}
		Properties properties = new Properties();
		try (Reader reader = Files.newBufferedReader(prefs, StandardCharsets.ISO_8859_1)) {
			properties.load(reader);
		}
		return properties.getProperty("workspace_target_handle");
	}

	/** Handles: resource:/project/path, file:URI, or local:name (a .local_targets file). */
	private static Path resolveHandle(String handle, Path plugins, Map<String, Path> locations) {
		if (handle == null || handle.isBlank()) {
			return null;
		}
		if (handle.startsWith("resource:/")) {
			// PDE writes the path as a URI, so a space is %20.
			String resource = resourcePath(URI.create(handle).getPath(), locations);
			return resource == null ? null : Path.of(resource);
		}
		if (handle.startsWith("file:")) {
			return Path.of(URI.create(handle));
		}
		return plugins.resolve("org.eclipse.pde.core/.local_targets").resolve(handle.substring(handle.indexOf(':') + 1));
	}

	/** "/project/some/path" → the project's location plus the path. */
	private static String resourcePath(String arg, Map<String, Path> locations) {
		String rest = arg.startsWith("/") ? arg.substring(1) : arg;
		int slash = rest.indexOf('/');
		Path base = locations.get(slash < 0 ? rest : rest.substring(0, slash));
		if (base == null) {
			return null;
		}
		return (slash < 0 ? base : base.resolve(rest.substring(slash + 1))).toString();
	}

	private TargetReader.Variables variables(Path workspace, Map<String, Path> locations) {
		return (name, arg) -> switch (name) {
			case "eclipse_home" -> eclipseHome == null ? null : eclipseHome.toString();
			case "workspace_loc" -> arg == null ? workspace.toString() : resourcePath(arg, locations);
			case "project_loc" -> arg == null ? null : resourcePath(arg, locations);
			case "env_var" -> arg == null ? null : System.getenv(arg);
			case "system_property" -> arg == null ? null : System.getProperty(arg);
			default -> null;
		};
	}

	// ---- launches ------------------------------------------------------------

	private static List<StartFile> readStartFiles(Path plugins, Map<String, Path> locations, ScanLog log)
			throws IOException {
		Set<Path> files = new TreeSet<>();
		collectStartFiles(plugins.resolve("org.eclipse.debug.core/.launches"), files, log);
		for (Path project : locations.values()) {
			collectStartFiles(project, files, log);
		}
		List<StartFile> startFiles = new ArrayList<>();
		for (Path file : files) {
			boolean product = file.toString().endsWith(".product");
			try {
				if (product && !Xml.parse(file).getDocumentElement().getTagName().equals("product")) {
					throw new IOException("It is not a product");
				}
				startFiles.add(new StartFile(file, product ? StartFile.PRODUCT : LaunchReader.type(file)));
			} catch (IOException e) {
				log.unread(Unread.Kind.START_FILE,
						(product ? "Product file " : "Launch ") + file + " skipped: " + ScanLog.reason(e));
			}
		}
		return startFiles;
	}

	private static List<Launch> readLaunches(List<StartFile> startFiles, Path plugins, String groupId, ScanLog log) {
		List<String> warnings = log.warnings;
		List<Launch> launches = new ArrayList<>();
		// A shared launch file in a project and its local copy in .metadata have the same name.
		Map<String, Launch> firstByName = new TreeMap<>();
		Map<String, Path> firstFile = new TreeMap<>();
		for (StartFile startFile : startFiles) {
			Path file = startFile.file();
			if (startFile.type().equals(StartFile.PRODUCT)) {
				continue;
			}
			try {
				Launch launch = LaunchReader.read(file);
				if (launch == null) {
					continue;
				}
				if (startFile.type().toLowerCase(Locale.ROOT).contains("junit")) {
					warnings.add("Launch " + launch.name() + " is a JUnit Plug-in Test launch; skipped (tests are not"
							+ " migrated into the product)");
					continue;
				}
				Launch first = firstByName.putIfAbsent(launch.name(), launch);
				if (first != null) {
					if (first.equals(launch)) {
						warnings.add("Launch " + launch.name() + ": " + file + " is identical to "
								+ firstFile.get(launch.name()) + "; kept one");
						continue;
					}
					warnings.add("Launch " + launch.name() + ": " + file + " and " + firstFile.get(launch.name())
							+ " have the same name but differ; both kept — select one in launches[].selected");
				} else {
					firstFile.put(launch.name(), file);
				}
				String application = LaunchReader.application(file);
				if (application != null) {
					warnings.add("Launch " + launch.name() + " runs application " + application + "; the generated"
							+ " product starts bundles only — add -application " + application
							+ " to launches[].programArgs (and the bundles it needs) if you want it");
				}
				launch = launch.withSelection(false,
						launch.productId() != null ? launch.productId() : groupId + ".product");
				launches.add(launch);
				try {
					checkConfigIni(launch,
							plugins.resolve("org.eclipse.pde.core").resolve(launch.name()).resolve("config.ini"), warnings);
				} catch (IOException | RuntimeException e) {
					// The check only adds hints; a broken last-run config.ini must not cost the launch.
					warnings.add("Launch " + launch.name() + ": could not check its last run's config.ini ("
							+ e.getMessage() + ")");
				}
			} catch (IOException | RuntimeException e) {
				// LaunchReader.parseEntry throws NumberFormatException for a malformed start level;
				// a malformed launch becomes a warning and the scan continues.
				log.unread(Unread.Kind.START_FILE, "Launch " + file + " skipped: its bundle list is damaged ("
						+ e.getMessage() + ")");
			}
		}
		if (launches.size() == 1) {
			launches.set(0, launches.get(0).withSelection(true, launches.get(0).productId()));
		}
		return launches;
	}

	/** Launch and product files at any depth, but not the copies in build output. */
	private static void collectStartFiles(Path root, Set<Path> out, ScanLog log) throws IOException {
		if (!Files.isDirectory(root)) {
			return;
		}
		Path output = outputFolder(root);
		// A project can have a symbolic link to a folder with launch files.
		Files.walkFileTree(root, Set.of(FileVisitOption.FOLLOW_LINKS), Integer.MAX_VALUE, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) {
				if (dir.equals(root)) {
					return FileVisitResult.CONTINUE;
				}
				String name = dir.getFileName().toString();
				boolean skip = dir.equals(output) || name.equals(".git") || name.equals(".metadata")
						|| name.equals("target") && Files.isRegularFile(dir.resolveSibling("pom.xml"));
				return skip ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
				String name = file.getFileName().toString();
				if ((name.endsWith(".launch") || name.endsWith(".product")) && Files.isRegularFile(file)) {
					out.add(file.toAbsolutePath().normalize());
				}
				return FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult visitFileFailed(Path file, IOException e) {
				if (e instanceof FileSystemLoopException) {
					// a link to a folder that contains it, so the scan already reads that folder
					return FileVisitResult.CONTINUE;
				}
				log.unread(Unread.Kind.PROJECT, "Cannot read " + file + " (" + ScanLog.reason(e) + "); skipped");
				return FileVisitResult.CONTINUE;
			}
		});
	}

	/** The folder where Eclipse puts the compiled classes and copies of the other source files, or null. */
	private static Path outputFolder(Path project) {
		Path file = project.resolve(".classpath");
		if (!Files.isRegularFile(file)) {
			return null;
		}
		try {
			return Xml.children(Xml.parse(file).getDocumentElement(), "classpathentry").stream()
					.filter(e -> e.getAttribute("kind").equals("output")).findFirst()
					.map(e -> project.resolve(e.getAttribute("path"))).orElse(null);
		} catch (IOException | RuntimeException e) {
			// Then the copies are listed too.
			return null;
		}
	}

	/** PDE's last run records every bundle it really started, including ones "include required bundles" added. */
	private static void checkConfigIni(Launch launch, Path configIni, List<String> warnings) throws IOException {
		if (!Files.isRegularFile(configIni)) {
			return;
		}
		Properties properties = new Properties();
		try (Reader reader = Files.newBufferedReader(configIni, StandardCharsets.ISO_8859_1)) {
			properties.load(reader);
		}
		String bundles = properties.getProperty("osgi.bundles");
		if (bundles == null) {
			return;
		}
		Set<String> launched = launch.bundles().stream().map(LaunchBundle::id).collect(Collectors.toSet());
		for (String entry : bundles.split(",")) {
			Path path = Path.of(entry.trim().replaceFirst("^reference:", "").replaceFirst("^file:", "")
					.replaceFirst("@.*$", ""));
			if (!Files.exists(path)) {
				continue;
			}
			String bsn = Manifests.clause(Manifests.ofBundle(path).get("Bundle-SymbolicName"));
			if (bsn != null && !launched.contains(bsn)) {
				warnings.add("Launch " + launch.name() + ": its last run also started " + bsn
						+ " (added by 'include required bundles'). The product pulls in required bundles itself;"
						+ " if " + bsn + " is needed but not required by any import, add it to the launch's bundles");
			}
		}
	}
}
