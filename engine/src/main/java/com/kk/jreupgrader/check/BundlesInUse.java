package com.kk.jreupgrader.check;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.kk.jreupgrader.check.StartContents.Added;
import com.kk.pde2tycho.model.Project;
import com.kk.pde2tycho.scan.TargetBundle;
import com.kk.pde2tycho.scan.Unread;

/**
 * Decides which target bundles at least one way to start contains. If this is not sure, a bundle is in use, because the
 * report must not hide a problem that blocks the upgrade.
 */
final class BundlesInUse {

	private static final String ALL = " So all target bundles are in use.";

	private final Set<TargetBundle> inUse = new HashSet<>();

	/** Why the check does not know all bundles of the ways to start. If there is a reason, all target bundles are in use. */
	private final List<String> notKnown = new ArrayList<>();

	private BundlesInUse() {
	}

	/**
	 * @param unread what the scan could not read
	 */
	static BundlesInUse find(List<WayToStart> ways, List<Unread> unread, List<Project> application, TargetPlatform platform,
			List<Finding> findings) {
		List<TargetBundle> target = Stream.concat(platform.bundles().stream(),
				platform.missing().stream().filter(MissingBundle::isNameKnown).map(MissingBundle::withoutFile)).toList();
		BundlesInUse result = new BundlesInUse();
		result.inUse.addAll(platform.bundlesWithOtherName());
		Set<String> launches = ways.stream().filter(way -> way.start().isLaunch()).map(WayToStart::name)
				.collect(Collectors.toSet());
		Set<String> projects = application.stream().filter(p -> p.kind().isBundle()).map(Project::bsn)
				.collect(Collectors.toSet());
		Map<Added, RequiredBundles> required = new EnumMap<>(Added.class);
		for (WayToStart way : ways) {
			StartContents contents = StartContents.read(way.start(), application);
			if (contents.unknown() != null) {
				result.notKnown(way, contents.unknown());
			}
			contents.launches().stream().filter(name -> !launches.contains(name)).forEach(name -> result.notKnown(way,
					"it starts the launch configuration `" + name + "`, which is not one of the ways to start in this report"));
			if (contents.added() != Added.NOBODY) {
				required.computeIfAbsent(contents.added(), added -> new RequiredBundles(application, platform, added))
						.addTo(result.inUse, contents).forEach(reason -> result.notKnown(way, reason));
				continue;
			}
			// A project that is not here can be a target bundle on this computer.
			contents.bundles().stream().filter(entry -> !entry.workspace() || !projects.contains(entry.bsn()))
					.forEach(entry -> result.inUse.addAll(entry.select(target, TargetBundle::bsn, TargetBundle::version)));
		}
		unread.stream().filter(u -> u.kind() == Unread.Kind.START_FILE).forEach(u -> result.notKnown
				.add("The check did not read a start file, which can contain any target bundle." + ALL + " " + u.text()));
		if (ways.stream().allMatch(WayToStart::isGroup) && result.notKnown.isEmpty()) {
			result.notKnown.add("The check found no way to start the application." + ALL);
		}
		if (!target.isEmpty()) {
			result.notKnown.forEach(text -> findings.add(new Finding(FindingType.BUNDLES_IN_USE_NOT_KNOWN, text)));
		}
		return result;
	}

	private void notKnown(WayToStart way, String reason) {
		notKnown.add("The check does not know which target bundles `" + way.file() + "` contains, because " + reason + "." + ALL);
	}

	boolean contains(MissingBundle bundle) {
		return !bundle.isNameKnown() || contains(bundle.withoutFile());
	}

	boolean contains(TargetBundle bundle) {
		return !notKnown.isEmpty() || inUse.contains(bundle);
	}
}
