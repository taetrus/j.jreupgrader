package com.kk.jreupgrader.check;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.kk.pde2tycho.scan.LaunchAttributes;
import com.kk.pde2tycho.scan.StartFile;

/**
 * The bundles that a way to start contains. For a launch configuration, the rules come from the code of PDE 3.10.0 and
 * 3.13.700 (org.eclipse.pde.launching).
 *
 * @param bundles  without the bundles of the launch configurations in {@code launches}
 * @param launches the names of the launch configurations that a launch group starts
 * @param unknown  why the check cannot know all of them. Null if it knows them.
 */
record StartContents(List<Entry> bundles, List<String> launches, String unknown) {

	/** The name of a launch configuration in a launch group. Its number is group 1. */
	private static final Pattern IN_GROUP = Pattern.compile("(org\\.eclipse\\.debug\\.core\\.launchGroup\\.\\d+\\.)name");

	/** The program argument for a different {@code config.ini} file. Equinox ignores the case of its letters. */
	private static final Pattern CONFIGURATION = Pattern.compile("(?i)(^|[\\s\"'])-configuration($|[\\s\"'])");

	/**
	 * Eclipse can add these bundles to an Eclipse Application launch that an old version of Eclipse wrote. Which ones depends
	 * on the version, so the check takes all of them.
	 */
	private static final List<String> ADDED_TO_OLD_LAUNCH = List.of("org.eclipse.core.contenttype", "org.eclipse.core.jobs",
			"org.eclipse.equinox.app", "org.eclipse.equinox.common", "org.eclipse.equinox.preferences",
			"org.eclipse.equinox.registry");

	/**
	 * One bundle of the list.
	 *
	 * @param version   null if the way to start names no version
	 * @param workspace true for a project in the workspace of the developer who made the list
	 */
	record Entry(String bsn, String version, boolean workspace) {

		/** The form is "name*version@level:start". Only the name is always there. */
		static Entry parse(String text, boolean workspace) {
			String[] parts = text.trim().replaceFirst("@.*", "").split("\\*", 2);
			return new Entry(parts[0], parts.length == 1 ? null : parts[1], workspace);
		}
	}

	static StartContents read(StartFile start) {
		if (!start.isLaunch()) {
			return unknown("the check does not read the bundles of a product file yet");
		}
		LaunchAttributes attributes;
		try {
			attributes = LaunchAttributes.read(start.file());
		} catch (IOException e) {
			return unknown("the check cannot read it");
		}
		if (attributes.type().equals(LaunchAttributes.LAUNCH_GROUP)) {
			return new StartContents(List.of(), launchesInGroup(attributes), null);
		}
		boolean application = attributes.type().equals(LaunchAttributes.ECLIPSE_APPLICATION);
		// Eclipse uses these two settings only for this type, but it writes "default" also for others.
		if (application) {
			if (attributes.booleans().getOrDefault("default", true)) {
				return unknown("it selects all bundles");
			}
			if (!attributes.booleans().getOrDefault("useDefaultConfig", true)) {
				return unknown("it has its own `config.ini` file");
			}
		}
		if (attributes.booleans().getOrDefault("useCustomFeatures", false)) {
			return unknown("it selects features and not bundles");
		}
		if (attributes.booleans().getOrDefault("automaticIncludeRequirements", false)) {
			return unknown("it lets Eclipse add the required bundles at the start");
		}
		String arguments = attributes.strings().getOrDefault("org.eclipse.jdt.launching.PROGRAM_ARGUMENTS", "");
		String jvmOptions = attributes.strings().getOrDefault("org.eclipse.jdt.launching.VM_ARGUMENTS", "");
		if (CONFIGURATION.matcher(arguments).find() || jvmOptions.contains("-Dosgi.bundles=")) {
			return unknown("its arguments can replace the list of bundles");
		}
		List<List<Entry>> lists = new ArrayList<>();
		addList(attributes, "selected_target_bundles", false, lists);
		addList(attributes, "selected_workspace_bundles", true, lists);
		// the attributes of old Eclipse versions
		addList(attributes, "target_bundles", false, lists);
		addList(attributes, "workspace_bundles", true, lists);
		addList(attributes, "selected_target_plugins", false, lists);
		addList(attributes, "selected_workspace_plugins", true, lists);
		if (lists.isEmpty()) {
			return unknown("it has no list of bundles");
		}
		List<Entry> bundles = new ArrayList<>(lists.stream().flatMap(List::stream).toList());
		// No launch starts without these two, and Eclipse adds them itself in most cases.
		if (bundles.stream().noneMatch(entry -> entry.bsn.equals("org.eclipse.osgi"))) {
			bundles.add(new Entry("org.eclipse.osgi", null, false));
		}
		bundles.add(new Entry("org.eclipse.equinox.launcher", null, false));
		if (application && !"3.3".equals(attributes.strings().get("pde.version"))) {
			ADDED_TO_OLD_LAUNCH.forEach(bsn -> bundles.add(new Entry(bsn, null, false)));
		}
		return new StartContents(bundles, List.of(), null);
	}

	private static List<String> launchesInGroup(LaunchAttributes attributes) {
		return attributes.strings().keySet().stream().map(IN_GROUP::matcher)
				.filter(key -> key.matches() && attributes.booleans().getOrDefault(key.group(1) + "enabled", true))
				.map(key -> attributes.strings().get(key.group())).toList();
	}

	/** Adds the list if the launch configuration has it. In the old format, the list is a text. */
	private static void addList(LaunchAttributes attributes, String key, boolean workspace, List<List<Entry>> lists) {
		String text = attributes.strings().get(key);
		List<String> entries = text == null ? attributes.lists().get(key) : List.of(text.split(","));
		if (entries != null) {
			lists.add(entries.stream().map(entry -> Entry.parse(entry, workspace)).toList());
		}
	}

	private static StartContents unknown(String reason) {
		return new StartContents(List.of(), List.of(), reason);
	}
}
