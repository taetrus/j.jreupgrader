package com.kk.jreupgrader.check;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.kk.jreupgrader.check.Fact.Owner;
import com.kk.jreupgrader.check.Fact.OwnerKind;
import com.kk.pde2tycho.scan.Manifests;
import com.kk.pde2tycho.scan.Manifests.Clause;
import com.kk.pde2tycho.scan.TargetBundle;

/**
 * Searches the compiled classes of all bundles for APIs that Java 21 lacks or blocks. It does not load the classes. It reads
 * each bundle only once, so it also gives the classes to {@link BehaviourCheck}.
 */
final class ApiCheck {

	/** The names for the engine in Java 8. */
	private static final Set<String> JAVASCRIPT = Set.of("nashorn", "Nashorn", "js", "JS", "JavaScript", "javascript",
			"ECMAScript", "ecmascript", "application/javascript", "application/ecmascript", "text/javascript",
			"text/ecmascript");

	/** A class that catches one of these is prepared for an API that is missing. */
	private static final Set<String> MISSING_API_ERRORS = Set.of("java/lang/NoClassDefFoundError",
			"java/lang/NoSuchMethodError", "java/lang/NoSuchFieldError");

	/** The classes that use each API, by the name of the API. */
	private static final class Uses extends TreeMap<String, Set<String>> {

		void add(String api, String user) {
			computeIfAbsent(api, a -> new TreeSet<>()).add(user);
		}

		Set<String> packages() {
			return keySet().stream().map(ApiCheck::packageOf).collect(Collectors.toCollection(TreeSet::new));
		}

		/** One entry for each package, so that a bundle with many uses stays readable. */
		List<Use> byPackage(Predicate<String> givenBack) {
			Map<String, List<String>> names = new TreeMap<>();
			Map<String, Set<String>> users = new HashMap<>();
			forEach((api, classes) -> {
				names.computeIfAbsent(packageOf(api), p -> new ArrayList<>()).add(api.substring(api.lastIndexOf('/') + 1));
				users.computeIfAbsent(packageOf(api), p -> new TreeSet<>()).addAll(classes);
			});
			return names.entrySet().stream().map(e -> new Use(e.getKey() + "."
					+ (e.getValue().size() == 1 ? e.getValue().get(0) : "{" + String.join(", ", e.getValue()) + "}"),
					List.copyOf(users.get(e.getKey())), givenBack.test(e.getKey()))).toList();
		}

		List<Fact> facts(Owner owner, Predicate<String> givenBack) {
			return entrySet().stream().flatMap(e -> e.getValue().stream()
					.map(user -> new Fact(owner, e.getKey(), givenBack.test(packageOf(e.getKey()))))).toList();
		}
	}

	/** What the search found in one bundle. */
	private static final class Searched {

		final Owner owner;
		final String name;
		final String title;
		final Path file;
		/** Always true for a bundle of the application. */
		final boolean inUse;
		final Map<String, String> headers;
		/** The name of the host for a fragment, and of the bundle itself for other bundles. */
		final String host;
		final Set<String> exports;
		/** Classes of Java 8 that Java 21 lacks or blocks, but this bundle has. */
		final Set<String> replacements = new HashSet<>();
		final Map<FindingType, Uses> uses = new EnumMap<>(FindingType.class);
		boolean withoutClasses;

		Searched(Owner owner, String title, Path file, boolean inUse) {
			this(owner, title, file, inUse, headers(file));
		}

		Searched(MissingBundle bundle, boolean inUse) {
			this(new Owner(bundle.bsn(), bundle.version(), OwnerKind.TARGET_BUNDLE), "", null, inUse,
					Map.of("Export-Package", String.join(",", bundle.packages())));
		}

		private Searched(Owner owner, String title, Path file, boolean inUse, Map<String, String> headers) {
			this.owner = owner;
			this.name = owner.bsn();
			this.title = title;
			this.file = file;
			this.inUse = inUse;
			this.headers = headers;
			host = names("Fragment-Host").findFirst().orElse(name);
			exports = names("Export-Package").collect(Collectors.toSet());
		}

		private static Map<String, String> headers(Path file) {
			try {
				return Manifests.ofBundle(file);
			} catch (IOException e) {
				return Map.of(); // The scanner read this manifest a moment ago, so it changed after that.
			}
		}

		Stream<String> names(String header) {
			return Manifests.names(headers.get(header)).stream();
		}

		/** The bundles that a bundle with a dependency on this one also sees. */
		Stream<String> reexports() {
			return Manifests.clauses(headers.get("Require-Bundle")).stream()
					.filter(c -> "reexport".equals(c.attributes().get("visibility:"))).flatMap(c -> c.names().stream());
		}

		/** The packages that must exist. If one of them is missing, Equinox does not start the bundle. */
		Stream<Clause> mandatoryImports() {
			return Manifests.clauses(headers.get("Import-Package")).stream()
					.filter(c -> !"optional".equals(c.attributes().get("resolution:")));
		}

		/** A jar without a manifest becomes a bundle that exports all of its packages. */
		boolean exports(String packageName) {
			return exports.contains(packageName) || !headers.containsKey("Bundle-SymbolicName")
					&& replacements.stream().anyMatch(api -> packageOf(api).equals(packageName));
		}

		/** Of a bundle that is not on this computer, the check knows only the packages. */
		boolean provides(String api) {
			return (file == null || replacements.contains(api)) && exports(packageOf(api));
		}

		boolean imports(String packageName) {
			return names("Import-Package").anyMatch(packageName::equals)
					|| names("DynamicImport-Package").anyMatch(pattern -> pattern.endsWith("*")
							? packageName.startsWith(pattern.substring(0, pattern.length() - 1))
							: packageName.equals(pattern));
		}

		void add(FindingType type, String api, String user) {
			uses.computeIfAbsent(type, t -> new Uses()).add(api, user);
		}

		/** A fragment and its host have the same classes and imports. */
		boolean sharesClassesWith(Searched other) {
			return other == this || !other.name.equals(name) && other.host.equals(host);
		}
	}

	private final List<Finding> findings;
	private final List<Searched> bundles = new ArrayList<>();

	/** Bundles that are not on this computer. The check knows only the packages that they export. */
	private final List<Searched> missingBundles;

	private ApiCheck(List<Searched> missingBundles, List<Finding> findings) {
		this.missingBundles = missingBundles;
		this.findings = findings;
	}

	/** {@code application} has the bundles of the application. {@code tycho} is true if Tycho builds them. */
	static void run(List<Bundle> application, boolean tycho, TargetPlatform platform, BundlesInUse inUse,
			List<String> equinoxVersions, List<Finding> findings) {
		ApiCheck check = new ApiCheck(platform.missing().stream().map(b -> new Searched(b, inUse.contains(b))).toList(), findings);
		BehaviourCheck behaviour = new BehaviourCheck(findings);
		for (Bundle bundle : application) {
			Path project = Path.of(bundle.path());
			Searched searched = new Searched(new Owner(bundle.name(), bundle.version(), OwnerKind.BUNDLE_OF_APPLICATION),
					"Bundle `" + bundle.name() + "` " + bundle.version(), project, true);
			BundleClasses read = BundleClasses.ofProject(project, searched.headers, tycho);
			check.search(searched, read);
			behaviour.application(searched.owner, searched.title, file(searched), read);
		}
		for (TargetBundle bundle : platform.bundles()) {
			Searched searched = new Searched(new Owner(bundle.bsn(), bundle.version(), OwnerKind.TARGET_BUNDLE),
					"Target bundle `" + bundle.bsn() + "` " + bundle.version(), bundle.file(), inUse.contains(bundle));
			BundleClasses read = BundleClasses.ofTargetBundle(bundle.file(), searched.headers);
			check.search(searched, read);
			behaviour.targetBundle(searched.owner, searched.inUse, read);
		}
		check.report();
		behaviour.report();
		EquinoxCheck.securityManager(equinoxVersions, check.bundles.stream()
				.filter(b -> b.inUse && b.uses.containsKey(FindingType.SECURITY_MANAGER_SET)).map(b -> b.name).toList(), findings);
	}

	/** Collects the uses of one bundle. What they mean can depend on the other bundles. */
	private void search(Searched bundle, BundleClasses read) {
		bundles.add(bundle);
		read.unreadable.forEach(what -> findings.add(new Finding(FindingType.UNREADABLE_CLASSES,
				bundle.title + ": cannot read " + what + "." + file(bundle)).withInUse(bundle.inUse)));
		if (!read.notCompiled.isEmpty()) {
			findings.add(new Finding(FindingType.NOT_COMPILED, bundle.title
					+ (read.notCompiled.contains("") ? " has Java source files but no compiled classes"
							: " has no compiled classes for the Java source files in " + code(read.notCompiled))
					+ ", so the check cannot search them. Build the application, and run the check again." + file(bundle))
							.withInUse(bundle.inUse));
		} else if (read.places.isEmpty() && read.unreadable.isEmpty()) {
			bundle.withoutClasses = true;
		}
		if (!read.withErrors.isEmpty()) {
			findings.add(new Finding(FindingType.NOT_COMPILED, bundle.title + " has classes that Eclipse compiled with errors,"
					+ " so the check cannot search all of their code. Build it without errors, and run the check again."
					+ file(bundle), List.of(new Use(BundleClasses.COMPILE_ERROR, read.withErrors))).withInUse(bundle.inUse));
		}
		Map<String, ClassFile> all = new HashMap<>();
		read.places.forEach((place, classes) -> {
			all.putAll(classes);
			if (read.isOnClassPath(place)) {
				classes.keySet().stream().filter(c -> JavaApis.isGone(c) || JavaApis.blockingModule(c) != null)
						.forEach(bundle.replacements::add);
			}
		});
		read.places.forEach((place, classes) -> classes.values()
				.forEach(type -> search(bundle, type, place, classes.keySet(), all)));
	}

	/** {@code together} has the classes in the same place, and {@code all} the classes of the whole bundle. */
	private static void search(Searched bundle, ClassFile type, String place, Set<String> together,
			Map<String, ClassFile> all) {
		String user = type.name().replace('/', '.') + (place.isEmpty() ? "" : " (" + place + ")");
		FindingType gone = Collections.disjoint(type.caught(), MISSING_API_ERRORS) ? FindingType.API_GONE
				: FindingType.API_GONE_HANDLED;
		for (String api : type.classes()) {
			if (together.contains(api)) {
				continue;
			}
			if (JavaApis.isGone(api)) {
				bundle.add(gone, api, user);
			} else if (JavaApis.blockingModule(api) != null) {
				bundle.add(FindingType.JDK_INTERNAL_BLOCKED, api, user);
			}
		}
		for (String used : type.members()) {
			String member = JavaApis.goneOrRefusedMember(used, all);
			if (member != null) {
				bundle.add(JavaApis.isRefused(member) ? FindingType.API_REFUSED : gone, JavaApis.withoutType(member), user);
			}
		}
		securityManager(bundle, user, type);
		if (type.classes().contains("javax/script/ScriptEngineManager")) {
			bundle.add(Collections.disjoint(type.strings(), JAVASCRIPT) ? FindingType.SCRIPT_ENGINE_UNKNOWN
					: FindingType.JAVASCRIPT_ENGINE, "javax/script/ScriptEngineManager", user);
		}
	}

	private static void securityManager(Searched bundle, String user, ClassFile type) {
		// Equinox sets a security manager only if the application asks for it with org.osgi.framework.security.
		if (type.members().contains("java/lang/System.setSecurityManager(Ljava/lang/SecurityManager;)V")
				&& !bundle.name.equals("org.eclipse.osgi")) {
			bundle.add(FindingType.SECURITY_MANAGER_SET, "java/lang/System.setSecurityManager", user);
		} else if (type.classes().contains("java/lang/SecurityManager")) {
			bundle.add(FindingType.SECURITY_MANAGER_USED, "java/lang/SecurityManager", user);
		}
	}

	private void report() {
		for (Searched bundle : bundles) {
			missingApis(bundle);
			report(bundle, FindingType.API_REFUSED, " calls methods that always fail on Java 21.");
			report(bundle, FindingType.JAVASCRIPT_ENGINE, " requests the JavaScript engine, which Java 21 does not have.");
			report(bundle, FindingType.SECURITY_MANAGER_SET, " sets a security manager. Java 21 refuses this, unless the"
					+ " application starts with the option `-Djava.security.manager=allow`. With Equinox, this"
					+ " option needs version 3.16.300 or later.");
			report(bundle, FindingType.SCRIPT_ENGINE_UNKNOWN, " uses script engines, but the check found no name of the"
					+ " JavaScript engine in these classes. Java 21 does not have a JavaScript engine.");
		}
		reportTogether(true);
		reportTogether(false);
	}

	/** Adds the findings that list several bundles: those in use, or the others. */
	private void reportTogether(boolean inUse) {
		List<Use> securityManager = new ArrayList<>();
		List<Fact> securityManagerFacts = new ArrayList<>();
		Set<String> withoutClasses = new TreeSet<>();
		for (Searched bundle : bundles) {
			if (bundle.inUse != inUse) {
				continue;
			}
			if (bundle.withoutClasses) {
				withoutClasses.add(bundle.name);
			}
			if (bundle.uses.containsKey(FindingType.SECURITY_MANAGER_USED)) {
				Uses uses = bundle.uses.get(FindingType.SECURITY_MANAGER_USED);
				securityManager.add(new Use(bundle.name, List.copyOf(uses.get("java/lang/SecurityManager"))));
				securityManagerFacts.addAll(uses.facts(bundle.owner, givenBack(bundle)));
			}
		}
		if (!securityManager.isEmpty()) {
			findings.add(new Finding(FindingType.SECURITY_MANAGER_USED, count(securityManager.size(), "uses", "use")
					+ " `SecurityManager` in a way that needs no change.", securityManager, securityManagerFacts, inUse));
		}
		if (!withoutClasses.isEmpty()) {
			findings.add(new Finding(FindingType.NO_CLASSES, count(withoutClasses.size(), "has", "have")
					+ " no compiled classes, so the check cannot search there: " + code(withoutClasses) + ".").withInUse(inUse));
		}
	}

	private void report(Searched bundle, FindingType type, String problem) {
		add(bundle, type, problem, bundle.uses.get(type));
	}

	/** {@code uses} is null if there is no such problem. */
	private void add(Searched bundle, FindingType type, String problem, Uses uses) {
		if (uses != null) {
			Predicate<String> givenBack = givenBack(bundle);
			findings.add(new Finding(type, bundle.title + problem + file(bundle), uses.byPackage(givenBack),
					uses.facts(bundle.owner, givenBack), bundle.inUse));
		}
	}

	/**
	 * Decides which packages the bundle will get from the extension bundle. If Equinox does not start the host of a fragment,
	 * the fragment does not get them too. A host does not need its fragments.
	 */
	private Predicate<String> givenBack(Searched bundle) {
		List<Clause> imports = Stream
				.concat(Stream.of(bundle),
						bundles.stream().filter(b -> b.inUse && b.name.equals(bundle.host) && !bundle.name.equals(bundle.host)))
				.flatMap(Searched::mandatoryImports).toList();
		return packageName -> ExtensionBundle.givesBack(packageName, imports);
	}

	/**
	 * Another bundle can provide an API. Equinox finds it there only if this bundle has a dependency on it, and if the other
	 * bundle is in use.
	 */
	private void missingApis(Searched bundle) {
		List<Searched> together = bundles.stream().filter(b -> b == bundle || b.inUse && bundle.sharesClassesWith(b)).toList();
		Map<FindingType, Uses> missing = new EnumMap<>(FindingType.class);
		Map<Searched, Uses> provided = new LinkedHashMap<>();
		Map<Searched, Uses> notImported = new LinkedHashMap<>();
		for (FindingType type : List.of(FindingType.API_GONE, FindingType.API_GONE_HANDLED,
				FindingType.JDK_INTERNAL_BLOCKED)) {
			bundle.uses.getOrDefault(type, new Uses()).forEach((api, users) -> {
				if (together.stream().anyMatch(b -> b.replacements.contains(api))) {
					return;
				}
				List<Searched> providers = bundles.stream().filter(b -> b.inUse && b.provides(api)).toList();
				Searched seen = Stream
						.concat(providers.stream(), missingBundles.stream().filter(b -> b.inUse && b.provides(api)))
						.filter(p -> together.stream().anyMatch(b -> sees(b, packageOf(api), p))).findFirst().orElse(null);
				boolean blocked = type == FindingType.JDK_INTERNAL_BLOCKED;
				Uses out;
				if (seen != null) {
					if (blocked) {
						return;
					}
					out = provided.computeIfAbsent(seen, p -> new Uses());
				} else if (blocked || providers.isEmpty()) {
					out = missing.computeIfAbsent(type, t -> new Uses());
				} else {
					out = notImported.computeIfAbsent(providers.get(0), p -> new Uses());
				}
				users.forEach(user -> out.add(api, user));
			});
		}
		String problem = " uses APIs that Java 21 does not have. ";
		Set<String> gone = missing.getOrDefault(FindingType.API_GONE, new Uses()).keySet();
		String notInUse = bundlesNotInUseThat("provide", b -> gone.stream().anyMatch(b::provides));
		add(bundle, FindingType.API_GONE, problem + "No bundle" + (notInUse.isEmpty() ? "" : " in use")
				+ " that the check can read provides them." + notInUse, missing.get(FindingType.API_GONE));
		missingImports(bundle, missing.getOrDefault(FindingType.API_GONE, new Uses()).packages());
		notImported.forEach((provider, uses) -> add(bundle, FindingType.API_NOT_IMPORTED,
				problem + "Bundle `" + provider.name + "` provides them, but `" + bundle.name
						+ "` does not import the packages: " + code(uses.packages()) + ".",
				uses));
		provided.forEach((provider, uses) -> add(bundle, FindingType.API_PROVIDED,
				problem + "Bundle `" + provider.name + "` " + (missingBundles.contains(provider)
						? "exports the packages, but it is not on this computer, so the check did not confirm that it has the"
								+ " classes."
						: "provides them."),
				uses));
		add(bundle, FindingType.API_GONE_HANDLED, problem + "The same classes catch the error for a missing API, so they"
				+ " are probably prepared for this.", missing.get(FindingType.API_GONE_HANDLED));
		Uses blocked = missing.get(FindingType.JDK_INTERNAL_BLOCKED);
		if (blocked != null) {
			add(bundle, FindingType.JDK_INTERNAL_BLOCKED, " uses JDK internals that Java 21 has but blocks. On Java 21 the"
					+ " application must start with these options: " + addExports(blocked) + ".", blocked);
		}
	}

	/** {@code reported} are the packages that another finding of this bundle already names as missing. */
	private void missingImports(Searched bundle, Set<String> reported) {
		Set<String> packages = bundle.mandatoryImports().flatMap(c -> c.names().stream())
				.filter(p -> JavaApis.isGonePackage(p) && !reported.contains(p) && Stream
						.concat(bundles.stream(), missingBundles.stream()).noneMatch(b -> (b.inUse || b == bundle) && b.exports(p)))
				.collect(Collectors.toCollection(TreeSet::new));
		if (!packages.isEmpty()) {
			Predicate<String> givenBack = givenBack(bundle);
			String notInUse = bundlesNotInUseThat("export", b -> packages.stream().anyMatch(b::exports));
			findings.add(new Finding(FindingType.IMPORT_GONE, bundle.title + " imports packages that Java 21 does not have,"
					+ " and no bundle" + (notInUse.isEmpty() ? "" : " in use") + " that the check can read exports them: "
					+ code(packages) + ". Equinox does not start the bundle." + notInUse + file(bundle),
					packages.stream().map(p -> new Use(p, List.of(), givenBack.test(p))).toList(),
					packages.stream().map(p -> new Fact(bundle.owner, p.replace('.', '/') + "/", givenBack.test(p))).toList(),
					bundle.inUse));
		}
	}

	/** A sentence with the bundles that would help if they were in use. Empty if there is none. */
	private String bundlesNotInUseThat(String verb, Predicate<Searched> helps) {
		Set<String> names = Stream.concat(bundles.stream(), missingBundles.stream()).filter(b -> !b.inUse && helps.test(b))
				.map(b -> b.name).collect(Collectors.toCollection(TreeSet::new));
		return names.isEmpty() ? "" : " Target bundles that are not in use " + verb + " some of them: " + code(names) + ".";
	}

	private boolean sees(Searched bundle, String packageName, Searched provider) {
		Set<String> visited = new HashSet<>();
		return bundle.imports(packageName)
				|| bundle.names("Require-Bundle").anyMatch(name -> leadsTo(name, provider, visited));
	}

	/** True if a bundle that requires the bundle {@code name} sees the packages of the provider. */
	private boolean leadsTo(String name, Searched provider, Set<String> visited) {
		return visited.add(name) && (provider.host.equals(name) || bundles.stream().filter(b -> b.inUse && b.name.equals(name))
				.flatMap(Searched::reexports).anyMatch(next -> leadsTo(next, provider, visited)));
	}

	private static String addExports(Uses blocked) {
		return code(blocked.keySet().stream().map(
				api -> "--add-exports " + JavaApis.blockingModule(api) + "/" + packageOf(api) + "=ALL-UNNAMED").distinct()
				.toList());
	}

	private static String packageOf(String api) {
		return api.substring(0, api.lastIndexOf('/')).replace('/', '.');
	}

	private static String file(Searched bundle) {
		return " File: " + bundle.file;
	}

	private static String count(int bundles, String one, String many) {
		return bundles == 1 ? "1 bundle " + one : bundles + " bundles " + many;
	}

	private static String code(Iterable<String> texts) {
		return "`" + String.join("`, `", texts) + "`";
	}
}
