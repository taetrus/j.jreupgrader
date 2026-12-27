package com.kk.jreupgrader.check;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.kk.jreupgrader.check.StartContents.Added;
import com.kk.pde2tycho.model.Project;
import com.kk.pde2tycho.scan.TargetBundle;

/** Finds the bundles that a way to start contains because its other bundles need them. */
final class RequiredBundles {

	/** The application of a product, in the file plugin.xml. */
	private static final Pattern APPLICATION = Pattern.compile("\\sapplication\\s*=\\s*\"([^\"]+)\"");

	private static final String NEEDS = ", and the check does not know what they need: ";

	/** The bundles and features of the application. Two projects can have the same name. */
	private final List<P2Unit> application = new ArrayList<>();

	/** The target platform. Two files can have the same bundle, and a feature has none. */
	private final Map<P2Unit, List<TargetBundle>> target = new LinkedHashMap<>();

	private final Map<P2Unit, Path> files = new HashMap<>();
	private final TargetPlatform platform;
	private final Added added;

	RequiredBundles(List<Project> application, TargetPlatform platform, Added added) {
		this.platform = platform;
		this.added = added;
		for (Project project : application) {
			Path folder = Path.of(project.path());
			P2Unit unit = unit(project, folder);
			if (unit != null) {
				this.application.add(unit);
				files.put(unit, folder);
			}
		}
		for (TargetBundle bundle : platform.bundles()) {
			P2Unit all = P2Publisher.bundle(bundle.file(), bundle.bsn(), bundle.version(), added);
			// Eclipse starts without what a target bundle needs. If a project needs it, another developer can have it.
			P2Unit unit = added.isByEclipse() ? all.withOptionalRequirements() : all;
			target.computeIfAbsent(unit, u -> new ArrayList<>()).add(bundle);
			files.put(unit, bundle.file());
		}
		platform.missing().stream().filter(MissingBundle::isNameKnown)
				.forEach(bundle -> target.put(P2Publisher.bundle(bundle), List.of(bundle.withoutFile())));
		platform.otherUnits().forEach(unit -> target.put(unit, List.of()));
	}

	/** Null if the project has no bundle and no feature. */
	private P2Unit unit(Project project, Path folder) {
		try {
			return project.kind().isBundle() ? P2Publisher.bundle(folder, project.bsn(), project.version(), added)
					: P2Publisher.feature(folder);
		} catch (IOException e) {
			return null; // The scanner read this feature a moment ago. If a product has it, the check does not find it.
		}
	}

	/**
	 * If several bundles can give what a bundle needs, this adds all of them. Returns the reasons why the way to start can have
	 * other bundles too.
	 */
	List<String> addTo(Set<TargetBundle> inUse, StartContents contents) {
		if (!platform.isComplete()) {
			return List.of("the check does not know all bundles of the target platform");
		}
		List<String> notFound = new ArrayList<>();
		List<String> notHere = new ArrayList<>();
		List<String> wrapped = new ArrayList<>();
		Set<P2Unit> named = new LinkedHashSet<>(
				added.isByEclipse() ? addedByEclipse(contents.started(), notFound) : launcherFragments());
		named.add(new P2Unit("", OsgiVersion.parse("0.0.0"), "", false, List.of(), contents.requires()));
		for (StartContents.Entry entry : contents.bundles()) {
			List<P2Unit> projects = application.stream().filter(unit -> entry.workspace() && unit.id().equals(entry.bsn())).toList();
			List<P2Unit> found = !projects.isEmpty() ? projects
					: entry.select(target.keySet(), P2Unit::id, unit -> unit.version().text());
			if (found.isEmpty() && entry.necessary()) {
				notFound.add("its " + P2Publisher.describe(entry.bsn()));
			}
			named.addAll(found);
		}
		Set<TargetBundle> unknownNeeds = platform.bundlesWithUnknownNeeds(added == Added.BY_ECLIPSE_WITH_OPTIONAL);
		P2Selection selection = new P2Selection(units().toList(), true);
		for (P2Unit unit : selection.choose(named)) {
			for (TargetBundle bundle : target.getOrDefault(unit, List.of())) {
				inUse.add(bundle);
				if (bundle.file() == null) {
					notHere.add("`" + bundle.bsn() + "` " + bundle.version());
				} else if (unknownNeeds.contains(bundle)) {
					wrapped.add("`" + bundle.bsn() + "` " + bundle.version());
				}
			}
		}
		List<String> reasons = new ArrayList<>();
		addReason("the check does not find ", notFound, reasons);
		addReason("the check does not find what it needs: ", selection.missing, reasons);
		addReason("these bundles are not on this computer" + NEEDS, notHere, reasons);
		addReason("these jars have no manifest of a bundle" + NEEDS, wrapped, reasons);
		return reasons;
	}

	private Stream<P2Unit> units() {
		return Stream.concat(application.stream(), target.keySet().stream());
	}

	/** The fragments for each system. A product can have them without a name for them in its file. */
	private List<P2Unit> launcherFragments() {
		return target.keySet().stream().filter(unit -> unit.id().startsWith("org.eclipse.equinox.launcher.")).toList();
	}

	/** The bundles that the target file names, and those of the product or application that the launch starts. */
	private List<P2Unit> addedByEclipse(String started, List<String> notFound) {
		List<P2Unit> units = new ArrayList<>(
				units().filter(unit -> platform.implicitDependencies().contains(unit.id())).toList());
		Deque<String> names = new ArrayDeque<>(started.isEmpty() ? List.of() : List.of(started));
		Set<String> visited = new HashSet<>();
		while (!names.isEmpty()) {
			String name = names.remove();
			if (!visited.add(name)) {
				continue;
			}
			Pattern id = Pattern.compile("\\sid\\s*=\\s*\"" + Pattern.quote(name) + "\"");
			int before = units.size();
			units().filter(P2Unit::bundle).forEach(unit -> {
				Path file = files.get(unit); // null if the bundle is not on this computer
				String xml = file == null ? "" : P2Publisher.extensions(file);
				// The name of the bundle is the start of the full name, or the extension has the full name.
				if ((file == null || !xml.isEmpty()) && name.startsWith(unit.id() + ".") || id.matcher(xml).find()) {
					units.add(unit);
					APPLICATION.matcher(xml).results().forEach(m -> names.add(m.group(1)));
				}
			});
			// If all bundles are here, Eclipse also does not find it, and adds nothing.
			if (units.size() == before && !platform.missing().isEmpty()) {
				notFound.add("its product or application `" + name + "`");
			}
		}
		return units;
	}

	private static void addReason(String text, Collection<String> names, List<String> reasons) {
		if (!names.isEmpty()) {
			reasons.add(text + String.join(", ", names));
		}
	}
}
