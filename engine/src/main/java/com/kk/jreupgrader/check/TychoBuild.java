package com.kk.jreupgrader.check;

import java.io.IOException;
import java.net.URI;
import java.nio.file.FileSystemNotFoundException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.w3c.dom.Element;

import com.kk.pde2tycho.scan.Unread;

/** The Maven build of a Tycho application, read from its pom.xml files. Maven does not run. */
final class TychoBuild {

	/** The versions that built an application for Java 21 in our tests. */
	private static final Set<String> WORKS = new TreeSet<>(Set.of("4.0.13", "5.0.4"));

	private static final Set<String> POMLESS = Set.of("tycho-build", "tycho-pomless");

	/** Tycho reads the folders in a folder with one of these names as modules. */
	private static final Set<String> POMLESS_PARENTS = Set.of("bundles", "plugins", "tests", "features", "sites",
			"products", "releng");

	private static final Set<String> WITHOUT_BUNDLES = Set.of("pom", "eclipse-target-definition");

	/** Modules that can be bundles. A plugin of Maven can make one from a "jar". */
	private static final Set<String> BUNDLES = Set.of("eclipse-plugin", "eclipse-test-plugin", "bundle", "jar");

	private static final String MANIFEST = "META-INF/MANIFEST.MF";

	final Path root;

	/** The folder of each module, the root folder first. */
	final List<Path> modules = new ArrayList<>();

	final LocalMaven maven;
	private final List<Pom> poms = new ArrayList<>();
	private final Set<Path> visited = new HashSet<>();
	private final Set<String> missingParents = new TreeSet<>();
	private final List<String> unreadable = new ArrayList<>();
	private final List<Path> onlyInProfile = new ArrayList<>();

	/** The version of the extension that makes the POMs of modules without one. Null if the build does not use it. */
	private final String pomlessVersion;

	private TychoBuild(Path root, LocalMaven maven) {
		this.root = root;
		this.maven = maven;
		pomlessVersion = maven.extension(POMLESS);
	}

	/** Returns null if the folder has no pom.xml, or if the build does not use Tycho. */
	static TychoBuild read(Path root, Path mavenRepository) throws IOException {
		if (!Files.isRegularFile(root.resolve("pom.xml"))) {
			return null;
		}
		TychoBuild build = new TychoBuild(root, new LocalMaven(root, mavenRepository));
		build.addModule(root, null);
		if (build.poms.isEmpty()) {
			throw new IOException(build.unreadable.get(0));
		}
		return build.pomlessVersion != null || build.poms.stream().anyMatch(TychoBuild::usesTycho) ? build : null;
	}

	/**
	 * The builds that have projects of a workspace as modules. The root folder of a build can be a project, a folder above a
	 * project, or the folder with the parent POM of a project.
	 */
	static List<TychoBuild> find(List<Path> projectFolders, Path mavenRepository, List<Finding> findings) throws IOException {
		Set<Path> projects = projectFolders.stream().map(p -> p.toAbsolutePath().normalize())
				.collect(Collectors.toCollection(LinkedHashSet::new));
		Set<Path> folders = new HashSet<>();
		Deque<Path> next = new ArrayDeque<>();
		for (Path project : projects) {
			for (Path folder = project; folder != null; folder = folder.getParent()) {
				next.add(folder);
			}
		}
		List<TychoBuild> builds = new ArrayList<>();
		Map<Path, String> damaged = new LinkedHashMap<>();
		while (!next.isEmpty()) {
			Path folder = next.remove();
			if (!folders.add(folder)) {
				continue;
			}
			try {
				TychoBuild build = read(folder, mavenRepository);
				if (build != null) {
					next.addAll(build.poms.get(0).parentFolders());
					if (build.modules.stream().anyMatch(projects::contains)) {
						builds.add(build);
					}
				}
			} catch (IOException e) {
				damaged.put(folder, e.getMessage());
			}
		}
		damaged.forEach((folder, text) -> {
			if (builds.stream().noneMatch(b -> b.modules.contains(folder))) { // a build reports its own modules
				findings.add(new Finding(FindingType.UNREADABLE_PROJECT, text + "."));
			}
		});
		// A module can also look like the root of a build.
		return builds.stream().filter(b -> builds.stream().noneMatch(other -> other != b && other.modules.contains(b.root)))
				.toList();
	}

	private static boolean usesTycho(Pom pom) {
		return pom.packaging().startsWith("eclipse-") || !pom.tychoPlugins("tycho-maven-plugin").isEmpty();
	}

	/** A module is a folder with a pom.xml, or a POM file with another name. {@code parent} is null for the root folder. */
	private void addModule(Path path, Pom parent) throws IOException {
		Path file = Files.isRegularFile(path) ? path : path.resolve("pom.xml");
		if (!visited.add(Files.exists(file) ? file.toRealPath() : file)) {
			return;
		}
		if (!Files.isRegularFile(file)) {
			if (parent == null || pomlessVersion == null || !addPomless(path, parent)) {
				unreadable.add("Module " + path + " is not read: it has no pom.xml");
			}
			return;
		}
		modules.add(file.getParent());
		Pom pom;
		try {
			pom = Pom.read(file, maven, missingParents::add);
		} catch (IOException e) {
			unreadable.add("The modules and settings in " + file + " are not read: " + e.getMessage());
			return;
		}
		poms.add(pom);
		for (Path module : pom.modules()) {
			addModule(module, pom);
		}
		for (Path module : pom.modulesOfProfiles()) {
			int before = modules.size();
			addModule(module, pom);
			onlyInProfile.addAll(modules.subList(before, modules.size()));
		}
	}

	/** Returns false if Tycho does not find a module here. */
	private boolean addPomless(Path folder, Pom parent) throws IOException {
		if (!Files.isDirectory(folder)) {
			return false;
		}
		String packaging = pomlessPackaging(folder);
		if (packaging != null) {
			modules.add(folder);
			poms.add(parent.pomless(folder, packaging));
			return true;
		}
		if (!POMLESS_PARENTS.contains(folder.getFileName().toString())) {
			return false;
		}
		int before = modules.size();
		for (Path child : files(folder)) {
			if (Files.isRegularFile(child.resolve("pom.xml"))) {
				addModule(child, parent);
			} else {
				addPomless(child, parent);
			}
		}
		return modules.size() > before;
	}

	/** Tycho decides by these files. Returns null if the folder has none of them. */
	private static String pomlessPackaging(Path folder) throws IOException {
		if (Files.isRegularFile(folder.resolve(MANIFEST)) || Files.isRegularFile(folder.resolve("bnd.bnd"))) {
			return "eclipse-plugin";
		}
		if (Files.isRegularFile(folder.resolve("feature.xml"))) {
			return "eclipse-feature";
		}
		List<String> names = files(folder).stream().map(f -> f.getFileName().toString()).toList();
		if (names.stream().anyMatch(n -> n.endsWith(".product") || n.equals("category.xml"))) {
			return "eclipse-repository";
		}
		return names.stream().anyMatch(n -> n.endsWith(".target")) ? "eclipse-target-definition" : null;
	}

	private static List<Path> files(Path folder) throws IOException {
		try (Stream<Path> files = Files.list(folder)) {
			return files.sorted().toList();
		}
	}

	/** The folders of the modules that only have other modules. Eclipse does not need a project for them. */
	List<Path> aggregators() {
		return poms.stream().filter(p -> p.packaging().equals("pom")).map(Pom::folder).toList();
	}

	/** Adds what the check could not read in the build. {@code reported} is what the scanner already reports. */
	void report(List<Unread> reported, List<Finding> findings) {
		unreadable.addAll(missingParents);
		for (Pom pom : poms) {
			Path manifest = pom.folder().resolve(MANIFEST);
			if (BUNDLES.contains(pom.packaging()) && !Files.exists(manifest)
					&& reported.stream().noneMatch(u -> u.text().contains(manifest.toString()))) {
				unreadable.add("Module " + pom.folder() + " is not read as a bundle: " + manifest
						+ " does not exist. The build possibly makes it, but the check does not run the build");
			}
		}
		unreadable.forEach(text -> findings.add(new Finding(FindingType.UNREADABLE_PROJECT, text + ".")));
		if (!onlyInProfile.isEmpty()) {
			findings.add(new Finding(FindingType.MAVEN_BUILD, "These modules are only in a profile of Maven. The check reads"
					+ " them, but a build without the profile does not have them: `" + onlyInProfile.stream().map(Path::toString)
							.collect(Collectors.joining("`, `")) + "`."));
		}
		Set<String> profiles = new LinkedHashSet<>();
		poms.forEach(pom -> pom.addUnreadProfiles(profiles));
		if (!profiles.isEmpty()) {
			findings.add(new Finding(FindingType.MAVEN_BUILD, "The check does not read the settings in these profiles of Maven: "
					+ String.join("; ", profiles) + ". A build with one of them can use another version of Tycho or another"
					+ " target platform."));
		}
	}

	/** The versions of Tycho that the modules use, the lowest first. */
	List<String> tychoVersions(List<Finding> findings) {
		Set<String> found = new TreeSet<>();
		if (pomlessVersion != null) {
			found.add(pomlessVersion);
		}
		for (Pom pom : poms) {
			tychoVersion(pom).ifPresent(found::add);
		}
		List<String> unknown = found.stream().filter(v -> v.contains("${")).toList();
		found.removeAll(unknown);
		if (!unknown.isEmpty()) {
			findings.add(new Finding(FindingType.TYCHO_NOT_FOUND, "The POMs give the version of Tycho as `"
					+ String.join("`, `", unknown) + "`, but no value for this property. So the check cannot say if this version"
					+ " builds for Java 21."));
		} else if (found.isEmpty()) {
			findings.add(new Finding(FindingType.TYCHO_NOT_FOUND, "The check did not find the version of Tycho, so it cannot"
					+ " say if it builds for Java 21. No pom.xml gives a version."));
		}
		found.stream().filter(v -> !WORKS.contains(v)).forEach(v -> findings.add(new Finding(FindingType.TYCHO_NOT_TESTED,
				"We did not test if Tycho " + v + " builds for Java 21. Tycho " + String.join(" and ", WORKS)
						+ " did this in our tests.")));
		return List.copyOf(found);
	}

	private static Optional<String> tychoVersion(Pom pom) {
		return pom.tychoPlugins("tycho-maven-plugin").stream().map(p -> pom.replace(Pom.text(p, "version", "")))
				.filter(v -> !v.isEmpty()).findFirst();
	}

	/**
	 * The encoding that the POM of a module gives for its source files, or null. Tycho 2.7.5, 4.0.4, 4.0.13, 5.0.3 and 5.0.4
	 * read the encoding in build.properties too, but their compiler does not use it. This is from their classes.
	 */
	String sourceEncoding(Path module) throws IOException {
		for (Pom pom : poms) {
			if (pom.folder().toRealPath().equals(module)) {
				List<Element> compilers = pom.tychoPluginsOfPackaging("tycho-compiler-plugin");
				Stream<Element> executions = compilers.stream().flatMap(p -> Pom.find(p, "executions", "execution"))
						.filter(e -> Pom.text(e, "id", "").equals("default-compile"));
				Stream<String> encodings = Stream.concat(executions, compilers.stream())
						.flatMap(e -> Pom.find(e, "configuration", "encoding")).map(e -> e.getTextContent().trim());
				return Stream.concat(encodings, Stream.of("${project.build.sourceEncoding}")).map(pom::replace)
						.filter(e -> !e.contains("${")).findFirst().orElse(null);
			}
		}
		return null;
	}

	/** The target files that the modules name in the configuration of Tycho. */
	List<Path> targetFiles(List<Finding> findings) {
		Set<Path> files = new LinkedHashSet<>();
		Set<String> unread = new LinkedHashSet<>();
		for (Pom pom : poms) {
			for (Element artifact : targetElements(pom, "artifact")) {
				targetFile(Pom.dependency(artifact, pom::replace), unread).ifPresent(files::add);
			}
			for (Element file : targetElements(pom, "file")) {
				existing(pom.folder().resolve(pom.replace(file.getTextContent().trim())).normalize(), unread)
						.ifPresent(files::add);
			}
			for (Element uri : targetElements(pom, "uri")) {
				String address = pom.replace(uri.getTextContent().trim());
				try {
					existing(Path.of(URI.create(P2Sites.address(address))), unread).ifPresent(files::add);
				} catch (IllegalArgumentException | FileSystemNotFoundException e) {
					unread.add("The check cannot read the target file " + address + ", because this is not the address of a file"
							+ " on this computer");
				}
			}
			if (!targetConfiguration(pom, "filters").isEmpty()) {
				unread.add("The configuration of the target platform in " + pom.file + " or its parents has filters, which the"
						+ " check does not read. The report can have bundles that Tycho leaves out");
			}
		}
		unread.forEach(text -> findings.add(new Finding(FindingType.UNREADABLE_TARGET_PLATFORM, text + ".")));
		return List.copyOf(files);
	}

	/** Adds the parts of the target platform that are in the POMs and not in a target file. */
	void addTo(TargetPlatform platform) {
		for (Pom pom : poms) {
			if (WITHOUT_BUNDLES.contains(pom.packaging())) {
				continue;
			}
			targetElements(pom, "location").forEach(platform::addLocation);
			pom.p2Repositories().forEach(platform::addSite);
			String use = pomDependencies(pom);
			if (!use.equals("ignore")) {
				platform.addArtifacts(pom.dependencies().stream()
						.filter(d -> !d.scope().equals("test") && poms.stream().noneMatch(m -> isModule(m, d))).toList(),
						Integer.MAX_VALUE, Set.of("compile", "runtime"),
						use.equals("wrapAsBundle") ? TargetPlatform.PlainJar.WRAP : TargetPlatform.PlainJar.IGNORE);
			}
		}
	}

	/**
	 * What Tycho does with the dependencies in a POM. The classes of 2.7.5, 4.0.4, 4.0.13, 5.0.3 and 5.0.4
	 * have these defaults. Tycho 3 is not tested.
	 */
	private String pomDependencies(Pom pom) {
		String version = tychoVersion(pom).orElse(pomlessVersion == null ? "" : pomlessVersion);
		boolean eager = targetConfiguration(pom, "requireEagerResolve").stream().findFirst()
				.filter(e -> pom.replace(e.getTextContent().trim()).equals("true")).isPresent();
		return targetConfiguration(pom, "pomDependencies").stream().findFirst().map(e -> pom.replace(e.getTextContent().trim()))
				.orElse(eager || version.matches("[0-2]\\..*") ? "ignore" : "consider");
	}

	private static List<Element> targetElements(Pom pom, String tag) {
		return targetConfiguration(pom, "target", tag);
	}

	/**
	 * The elements from the nearest configuration of the target platform that has them, because Maven replaces those of the
	 * parents. A module with only other modules or only a target file has no bundles, so its configuration does not say what
	 * the application uses.
	 */
	private static List<Element> targetConfiguration(Pom pom, String... path) {
		return WITHOUT_BUNDLES.contains(pom.packaging()) ? List.of()
				: pom.tychoPlugins("target-platform-configuration").stream()
						.map(p -> Pom.find(p, "configuration").flatMap(c -> Pom.find(c, path)).toList())
						.filter(found -> !found.isEmpty()).findFirst().orElse(List.of());
	}

	private static boolean isModule(Pom pom, Dependency artifact) {
		return pom.artifactId().equals(artifact.artifactId()) && pom.groupId().equals(artifact.groupId());
	}

	/** The target file is in a module, or an earlier build put it into the local repository. */
	private Optional<Path> targetFile(Dependency artifact, Set<String> unread) {
		String name = (artifact.classifier().isEmpty() ? artifact.artifactId() : artifact.classifier()) + ".target";
		for (Pom pom : poms) {
			Path named = pom.folder().resolve(name);
			if (isModule(pom, artifact) || pom.packaging().equals("eclipse-target-definition") && Files.isRegularFile(named)) {
				return existing(Files.isRegularFile(named) ? named : onlyTargetFile(pom.folder()).orElse(named), unread);
			}
		}
		Path file = maven.file(artifact.groupId(), artifact.artifactId(), artifact.version(), artifact.fileEnding(".target"));
		if (Files.isRegularFile(file)) {
			return Optional.of(file);
		}
		unread.add("The target file " + artifact.coordinates() + " is not in a module, and not in the local Maven repository "
				+ maven.repository);
		return Optional.empty();
	}

	private static Optional<Path> onlyTargetFile(Path folder) {
		try {
			List<Path> files = files(folder).stream().filter(f -> f.toString().endsWith(".target")).toList();
			return files.size() == 1 ? Optional.of(files.get(0)) : Optional.empty();
		} catch (IOException e) {
			return Optional.empty(); // the report then says that the file does not exist
		}
	}

	private static Optional<Path> existing(Path file, Set<String> unread) {
		if (Files.isRegularFile(file)) {
			return Optional.of(file);
		}
		unread.add("The Maven build uses the target file " + file + ", which does not exist");
		return Optional.empty();
	}

	static String describe(String tychoVersion) {
		return tychoVersion + (WORKS.contains(tychoVersion) ? " (known to build for Java 21)" : " (not tested with Java 21)");
	}
}
