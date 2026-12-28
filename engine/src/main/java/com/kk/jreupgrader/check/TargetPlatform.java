package com.kk.jreupgrader.check;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.w3c.dom.Element;

import com.kk.jreupgrader.check.P2Unit.Capability;
import com.kk.pde2tycho.scan.Manifests;
import com.kk.pde2tycho.scan.TargetBundle;
import com.kk.pde2tycho.scan.Unread;
import com.kk.pde2tycho.scan.WorkspaceContents;
import com.kk.pde2tycho.xml.Xml;

/**
 * The target bundles. For Maven and p2, the check calculates them from files that Eclipse, Maven and Tycho left on this
 * computer. It does not use the network.
 */
final class TargetPlatform {

	private static final int ALL = Integer.MAX_VALUE;
	private static final String EQUINOX = "org.eclipse.osgi";

	/** The name that m2e gives to a bundle from a jar without a manifest, if the target file has no other name. */
	private static final String DEFAULT_NAME = "wrapped.${mvnGroupId}.${mvnArtifactId}";

	/** What to do with a jar that has no manifest of a bundle. Tycho 4.0.13 and 5.0.4 do the same. */
	enum PlainJar {
		/** Make a bundle from it that exports all of its packages. */
		WRAP,
		/** The same, but instructions in the target file can give the bundle requirements, which the check does not read. */
		WRAP_WITH_INSTRUCTIONS,
		/** The same, but the instructions give the bundle a name, which the check also does not read. */
		WRAP_WITH_OTHER_NAME,
		/** Leave it out. */
		IGNORE,
		/** Tycho stops with an error, so the report needs a finding. */
		REPORT
	}

	private final LocalMaven maven;
	private final P2Sites sites;
	private final Map<Path, TargetBundle> bundles = new LinkedHashMap<>();

	/** Bundles that Eclipse and Tycho make from jars without a manifest of a bundle. */
	private final Map<TargetBundle, PlainJar> wrapped = new HashMap<>();

	private final List<P2Unit> otherUnits = new ArrayList<>();
	private final List<String> implicitDependencies;
	private final boolean foldersComplete;

	/** Bundles with a known version that are not on this computer, by the name that the report has for them. */
	private final Map<String, MissingBundle> missing = new LinkedHashMap<>();

	private final Set<String> unreadable = new LinkedHashSet<>();

	/** The units of each p2 site, by its address. */
	private final Map<String, List<P2Unit>> units = new LinkedHashMap<>();
	private boolean sitesComplete = true;
	private final Set<P2Unit> requested = new LinkedHashSet<>();

	/** Sites that the build can use without a list of units. */
	private final Set<String> withoutList = new LinkedHashSet<>();

	private final Predicate<TargetBundle> selected;
	private final UnaryOperator<String> variables;

	/** {@code contents} has the bundles that the scanner found in folders. {@code workspace} can be null. */
	TargetPlatform(LocalMaven maven, Path workspace, WorkspaceContents contents) {
		this.maven = maven;
		this.sites = new P2Sites(maven.repository, workspace);
		this.selected = contents.selectedInTarget();
		this.variables = contents.targetVariables();
		this.implicitDependencies = contents.implicitDependencies();
		this.foldersComplete = contents.unread().stream().noneMatch(unread -> unread.kind() == Unread.Kind.TARGET_PLATFORM);
		contents.targetBundles().forEach(bundle -> bundles.put(bundle.file(), bundle));
		contents.targetFolders().forEach(this::addFeatures);
	}

	/** Without the folders "features" and "plugins", p2 also finds features in the folder itself. */
	private void addFeatures(Path folder) {
		boolean inOwnFolder = Files.isDirectory(folder.resolve("features"));
		if (!inOwnFolder && Files.isDirectory(folder.resolve("plugins"))) {
			return;
		}
		List<Path> files = List.of();
		try (Stream<Path> found = Files.list(inOwnFolder ? folder.resolve("features") : folder)) {
			files = found.filter(file -> Files.isDirectory(file) || file.toString().endsWith(".jar")).sorted().toList();
		} catch (IOException e) {
			unreadable.add("Cannot read the features in " + folder + " (" + e.getMessage() + ")");
		}
		for (Path file : files) {
			try {
				addFeature(file);
			} catch (IOException e) {
				if (inOwnFolder) { // if not, the scan reports a damaged jar as a bundle
					unreadable.add("Cannot read the feature " + file + " (" + e.getMessage() + ")");
				}
			}
		}
	}

	/** Returns false if the file is not a feature. */
	private boolean addFeature(Path file) throws IOException {
		P2Unit feature = P2Publisher.feature(file);
		return feature != null && otherUnits.add(feature);
	}

	/** The features, and other units of p2 that are not target bundles. For example, bundles with only source code. */
	List<P2Unit> otherUnits() {
		return List.copyOf(otherUnits);
	}

	/**
	 * Jars without a manifest of a bundle, if the check does not know what their bundles need. Without instructions in the
	 * target file, everything that such a bundle needs is optional.
	 */
	Set<TargetBundle> bundlesWithUnknownNeeds(boolean withOptional) {
		return wrapped.keySet().stream().filter(bundle -> withOptional || wrapped.get(bundle) != PlainJar.WRAP)
				.collect(Collectors.toSet());
	}

	/** The names of the bundles that Eclipse adds to a launch configuration. */
	List<String> implicitDependencies() {
		return implicitDependencies;
	}

	void addUnreadable(String text) {
		unreadable.add(text);
	}

	/** False if the application can have target bundles that are not in {@link #bundles()} or {@link #missing()}. */
	boolean isComplete() {
		return foldersComplete && unreadable.isEmpty() && withoutList.isEmpty()
				&& missing.values().stream().allMatch(MissingBundle::isNameKnown);
	}

	/** The bundles that the check can read. */
	List<TargetBundle> bundles() {
		return List.copyOf(bundles.values());
	}

	/** The bundles that can have a different name in a launch configuration. */
	Set<TargetBundle> bundlesWithOtherName() {
		return wrapped.keySet().stream().filter(bundle -> wrapped.get(bundle) == PlainJar.WRAP_WITH_OTHER_NAME)
				.collect(Collectors.toSet());
	}

	List<MissingBundle> missing() {
		return List.copyOf(missing.values());
	}

	/** Adds the bundles of a location that is not a folder. */
	void addLocation(Element location) {
		switch (location.getAttribute("type")) {
			case "Maven" -> addMavenLocation(location);
			case "InstallableUnit" -> addP2Location(location);
			default -> unreadable.add("The check does not read this target location of the type "
					+ location.getAttribute("type") + ": " + Xml.toString(location));
		}
	}

	private void addP2Location(Element location) {
		List<String> addresses = Pom.find(location, "repository").map(e -> e.getAttribute("location")).map(address -> {
			String replaced = variables.apply(address);
			return replaced == null ? address : replaced; // the check then reports that it cannot read this address
		}).toList();
		List<Element> wanted = Pom.find(location, "unit").toList();
		if (addresses.isEmpty()) {
			unreadable.add("A p2 location of the target platform has no site, so these units are not read: "
					+ wanted.stream().map(u -> u.getAttribute("id")).collect(Collectors.joining(", ")));
		}
		if (wanted.isEmpty()) {
			addresses.forEach(this::addSite);
			return;
		}
		List<P2Unit> available = addresses.stream().flatMap(address -> units(address).stream()).toList();
		for (Element unit : wanted) {
			String id = unit.getAttribute("id");
			String version = unit.getAttribute("version");
			VersionRange range = VersionRange.parse(version.isEmpty() || version.equals("0.0.0") ? "0.0.0"
					: version.matches("[\\[(].*") ? version : "[" + version + "]");
			Optional<P2Unit> found = highest(available, id, range == null ? P2Unit.EACH : range);
			if (found.isPresent()) {
				requested.add(found.get());
			} else if (!available.isEmpty()) {
				unreadable.add("The target platform has the unit " + id + " " + version + ", which is not in the p2 site "
						+ String.join(", ", addresses));
			} else if (id.equals(EQUINOX) && range != null && range.isExact()) {
				addP2Bundle(id, version, List.of()); // the target file gives the version, so the metadata is not necessary
			}
		}
	}

	/** Adds a site without a list of units. Only Tycho knows which bundles the build takes from there. */
	void addSite(String address) {
		if (withoutList.add(address)) {
			highest(units(address), EQUINOX, P2Unit.EACH).ifPresent(requested::add);
		}
	}

	private List<P2Unit> units(String address) {
		return units.computeIfAbsent(address, a -> sites.units(a, problem -> {
			sitesComplete = false;
			unreadable.add(problem);
		}));
	}

	private static Optional<P2Unit> highest(List<P2Unit> available, String id, VersionRange range) {
		return available.stream().filter(u -> u.id().equals(id) && range.includes(u.version()))
				.max(Comparator.comparing(P2Unit::version, OsgiVersion.WITH_QUALIFIER));
	}

	/** Adds the bundles that p2 takes for all locations together. Call this after the last location. */
	void resolve() {
		P2Selection selection = new P2Selection(units.values().stream().flatMap(List::stream).toList(), false);
		for (P2Unit unit : selection.choose(requested)) {
			if (!unit.bundle() || unit.isSource()) {
				otherUnits.add(unit);
			} else {
				addP2Bundle(unit.id(), unit.version().text(), unit.provides());
			}
		}
		if (sitesComplete) { // if not, the site that is missing is already a finding
			selection.missing.forEach(name -> unreadable
					.add("The target platform needs " + name + ", which is not in its p2 sites"));
		}
	}

	private void addP2Bundle(String id, String version, List<Capability> provides) {
		Path file = sites.bundle(id, version);
		if (file == null) {
			if (selected.test(new TargetBundle(null, id, version))) {
				missing.put(id + " " + version, new MissingBundle(id, version, provides, true));
			}
		} else {
			add(file, PlainJar.REPORT, id, version);
		}
	}

	private void addMavenLocation(Element location) {
		List<Dependency> dependencies = Stream.concat(Pom.find(location, "dependencies", "dependency"),
				Pom.find(location, "artifactId").map(e -> location)) // the format of m2e before 2021 has only one
				.map(e -> Pom.dependency(e, text -> text)).toList();
		String oldScope = location.getAttribute("includeDependencyScope");
		int depth = switch (location.getAttribute("includeDependencyDepth")) {
			case "none" -> 0;
			case "direct" -> 1;
			case "infinite" -> ALL;
			default -> oldScope.isEmpty() ? 0 : ALL;
		};
		String scopes = location.getAttribute("includeDependencyScopes") + "," + oldScope;
		PlainJar plain = switch (location.getAttribute("missingManifest")) {
			case "generate" -> wrap(location);
			case "ignore" -> PlainJar.IGNORE;
			default -> PlainJar.REPORT;
		};
		// Eclipse and Tycho resolve each artifact alone, so a location can have several versions of the same one.
		dependencies.forEach(d -> addArtifacts(List.of(d), depth, Set.of(scopes.split("[,\\s]+")), plain));
	}

	/** The target file can have instructions in the form of a properties file. m2e then does not use its default ones. */
	private static PlainJar wrap(Element location) {
		return Pom.find(location, "instructions").map(Element::getTextContent).filter(text -> !text.isBlank()).findFirst()
				.map(text -> {
					Properties instructions = new Properties();
					try {
						instructions.load(new StringReader(text));
					} catch (IOException | IllegalArgumentException e) {
						return PlainJar.WRAP_WITH_OTHER_NAME;
					}
					return !DEFAULT_NAME.equals(instructions.getProperty("Bundle-SymbolicName")) ? PlainJar.WRAP_WITH_OTHER_NAME
							: "*;resolution:=optional".equals(instructions.getProperty("Import-Package")) ? PlainJar.WRAP
									: PlainJar.WRAP_WITH_INSTRUCTIONS;
				}).orElse(PlainJar.WRAP);
	}

	/** Adds Maven artifacts and their dependencies. Maven takes only one version of each artifact for all of them together. */
	void addArtifacts(List<Dependency> dependencies, int depth, Set<String> scopes, PlainJar plain) {
		record Step(Dependency dependency, int depth, Set<String> excluded) {
		}
		Deque<Step> steps = new ArrayDeque<>();
		dependencies.forEach(d -> steps.add(new Step(d, depth, d.exclusions())));
		Set<String> visited = new HashSet<>();
		while (!steps.isEmpty()) {
			Step step = steps.remove();
			if (!visited.add(step.dependency.key())) {
				continue; // an earlier one is nearer, so Maven uses that version
			}
			Dependency artifact = withLocalVersion(step.dependency);
			addArtifact(artifact, plain);
			if (step.depth == 0) {
				continue;
			}
			for (Dependency next : dependencies(artifact)) {
				if (!next.optional() && scopes.contains(next.scope()) && !next.isExcludedBy(step.excluded)) {
					Set<String> excluded = new HashSet<>(step.excluded);
					excluded.addAll(next.exclusions());
					steps.add(new Step(next, step.depth == ALL ? ALL : step.depth - 1, excluded));
				}
			}
		}
	}

	/** Maven takes the highest version of a range. The check knows only the versions that are on this computer. */
	private Dependency withLocalVersion(Dependency dependency) {
		VersionRange range = dependency.version().matches("[\\[(].*") ? VersionRange.parse(dependency.version()) : null;
		if (range == null) {
			return dependency;
		}
		try (Stream<Path> versions = Files.list(maven.repository.resolve(dependency.groupId().replace('.', '/'))
				.resolve(dependency.artifactId()))) {
			return versions.map(v -> OsgiVersion.parse(v.getFileName().toString())).filter(v -> v != null && range.includes(v))
					.max(OsgiVersion.WITH_QUALIFIER).map(v -> dependency.withVersion(v.text())).orElse(dependency);
		} catch (IOException e) {
			return dependency; // there is no version of it
		}
	}

	private void addArtifact(Dependency artifact, PlainJar plain) {
		if (artifact.type().equals("pom")) {
			return; // it has only dependencies
		}
		Path jar = maven.file(artifact.groupId(), artifact.artifactId(), artifact.version(), artifact.fileEnding(".jar"));
		if (!Files.isRegularFile(jar)) {
			missing.put(artifact.coordinates(), new MissingBundle(artifact.artifactId(), artifact.version(), List.of(), false));
			return;
		}
		add(jar, plain, DEFAULT_NAME.replace("${mvnGroupId}", artifact.groupId()).replace("${mvnArtifactId}",
				artifact.artifactId()), artifact.version());
	}

	/** {@code name} and {@code version} are only for a jar that has no manifest of a bundle. */
	private void add(Path file, PlainJar plain, String name, String version) {
		try {
			Map<String, String> headers = Manifests.ofBundle(file);
			String bsn = Manifests.names(headers.get("Bundle-SymbolicName")).stream().findFirst().orElse(null);
			if (bsn == null && addFeature(file)) {
				return;
			}
			if (bsn == null && plain == PlainJar.REPORT) {
				unreadable.add("Target jar " + file + " is not a bundle, so the check did not search it");
			}
			if (bsn == null && (plain == PlainJar.REPORT || plain == PlainJar.IGNORE)) {
				return;
			}
			TargetBundle bundle = bsn == null ? new TargetBundle(file, name, version)
					: new TargetBundle(file, bsn, headers.getOrDefault("Bundle-Version", "0.0.0").trim());
			if (selected.test(bundle)) {
				bundles.put(file, bundle);
				if (bsn == null) {
					wrapped.put(bundle, plain);
				}
			}
		} catch (IOException e) {
			unreadable.add("Target jar " + file + " unreadable (" + e.getMessage() + ")");
		}
	}

	private List<Dependency> dependencies(Dependency artifact) {
		Path file = maven.file(artifact.groupId(), artifact.artifactId(), artifact.version(), ".pom");
		if (!Files.isRegularFile(file)) {
			unreadable.add("The dependencies of " + artifact.coordinates() + " are not known, because " + file
					+ " does not exist");
			return List.of();
		}
		try {
			return Pom.read(file, maven, unreadable::add).dependencies();
		} catch (IOException e) {
			unreadable.add("The dependencies of " + artifact.coordinates() + " are not read: " + e.getMessage());
			return List.of();
		}
	}

	void report(BundlesInUse inUse, List<Finding> findings) {
		unreadable.forEach(text -> findings.add(new Finding(FindingType.UNREADABLE_TARGET_PLATFORM, text + ".")));
		reportMissing(inUse, true, findings);
		reportMissing(inUse, false, findings);
		if (!withoutList.isEmpty()) {
			findings.add(new Finding(FindingType.TARGET_LOCATIONS_NOT_READ, "The build can take each bundle of these p2 sites:"
					+ " `" + String.join("`, `", withoutList) + "`. Only Tycho knows which ones it takes. The check reads only"
					+ " Equinox and what Equinox needs from there. The other bundles can have blockers that this report does not"
					+ " show. The check can search them if a target file has a list of the units that the application uses."));
		}
	}

	/** {@code used} selects the bundles that are in use, or the others. */
	private void reportMissing(BundlesInUse inUse, boolean used, List<Finding> findings) {
		List<Use> names = missing.entrySet().stream().filter(e -> inUse.contains(e.getValue()) == used)
				.map(e -> new Use(e.getKey(), List.of())).toList();
		if (!names.isEmpty()) {
			findings.add(new Finding(FindingType.TARGET_BUNDLES_MISSING, (names.size() == 1
					? "1 target bundle " + (used ? "" : "that is not in use ") + "is not on this computer, so the check did not search"
							+ " it. It can have blockers that this report does not show."
					: names.size() + " target bundles " + (used ? "" : "that are not in use ") + "are not on this computer, so the"
							+ " check did not search them. They can have blockers that this report does not show.")
					+ " It looked in the local Maven repository " + maven.repository + " and in the bundles that Eclipse keeps."
					+ " Build the application, and run the check again. If Maven uses another local repository, give it with"
					+ " the option `--maven-repository`.", names).withInUse(used));
		}
	}
}
