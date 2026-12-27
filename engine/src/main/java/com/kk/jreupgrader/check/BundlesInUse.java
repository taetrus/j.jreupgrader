package com.kk.jreupgrader.check;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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
	static BundlesInUse find(List<WayToStart> ways, List<Unread> unread, List<Bundle> application, TargetPlatform platform,
			List<Finding> findings) {
		List<TargetBundle> target = Stream.concat(platform.bundles().stream(),
				platform.missing().stream().filter(MissingBundle::isNameKnown).map(MissingBundle::withoutFile)).toList();
		BundlesInUse result = new BundlesInUse();
		result.inUse.addAll(platform.bundlesWithOtherName());
		Set<String> launches = ways.stream().filter(way -> way.start().isLaunch()).map(WayToStart::name)
				.collect(Collectors.toSet());
		Set<String> projects = application.stream().map(Bundle::name).collect(Collectors.toSet());
		for (WayToStart way : ways) {
			StartContents contents = StartContents.read(way.start());
			if (contents.unknown() != null) {
				result.notKnown(way, contents.unknown());
			}
			contents.launches().stream().filter(name -> !launches.contains(name)).forEach(name -> result.notKnown(way,
					"it starts the launch configuration `" + name + "`, which is not one of the ways to start in this report"));
			// A project that is not here can be a target bundle on this computer.
			contents.bundles().stream().filter(entry -> !entry.workspace() || !projects.contains(entry.bsn()))
					.forEach(entry -> result.inUse.addAll(select(entry, target)));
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

	private static List<TargetBundle> select(StartContents.Entry entry, List<TargetBundle> target) {
		List<TargetBundle> all = target.stream().filter(b -> b.bsn().equals(entry.bsn())).toList();
		List<TargetBundle> named = all.stream()
				.filter(b -> entry.version() != null && OsgiVersion.isSame(b.version(), entry.version())).toList();
		return named.isEmpty() ? all : named; // without the named version, Eclipse can start another one
	}

	boolean contains(MissingBundle bundle) {
		return !bundle.isNameKnown() || contains(bundle.withoutFile());
	}

	boolean contains(TargetBundle bundle) {
		return !notKnown.isEmpty() || inUse.contains(bundle);
	}
}
