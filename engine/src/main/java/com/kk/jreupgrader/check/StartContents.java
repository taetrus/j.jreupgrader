package com.kk.jreupgrader.check;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.w3c.dom.Element;

import com.kk.jreupgrader.check.P2Unit.Requirement;
import com.kk.pde2tycho.model.Project;
import com.kk.pde2tycho.scan.LaunchAttributes;
import com.kk.pde2tycho.scan.StartFile;
import com.kk.pde2tycho.xml.Xml;

/**
 * The bundles that a way to start contains. For a launch configuration, the rules come from the code of PDE 3.10.0 and
 * 3.13.700 (org.eclipse.pde.launching). For a product, they come from the code of p2 (org.eclipse.equinox.p2.publisher.eclipse
 * 1.6.400).
 *
 * @param bundles  without the bundles of the launch configurations in {@code launches}. Also the features of a product, with
 *                 the names that p2 gives them.
 * @param launches the names of the launch configurations that a launch group starts
 * @param added    who adds the bundles that {@code bundles} need
 * @param started  the name of the product or application that a launch configuration starts. Eclipse then adds its bundle.
 *                 Can be empty.
 * @param requires what a product needs in addition to its bundles
 * @param unknown  why the check cannot know all of them. Null if it knows them.
 */
record StartContents(List<Entry> bundles, List<String> launches, Added added, String started, List<Requirement> requires,
		String unknown) {

	/** Nobody adds other bundles. */
	private StartContents(List<Entry> bundles, List<String> launches, String unknown) {
		this(bundles, launches, Added.NOBODY, "", List.of(), unknown);
	}

	/** Who adds the bundles that the bundles of the list need. */
	enum Added {
		NOBODY, BY_TYCHO, BY_ECLIPSE, BY_ECLIPSE_WITH_OPTIONAL;

		boolean isByEclipse() {
			return this == BY_ECLIPSE || this == BY_ECLIPSE_WITH_OPTIONAL;
		}
	}

	/** The name of a launch configuration in a launch group. Its number is group 1. */
	private static final Pattern IN_GROUP = Pattern.compile("(org\\.eclipse\\.debug\\.core\\.launchGroup\\.\\d+\\.)name");

	/** The program argument for a different {@code config.ini} file. Equinox ignores the case of its letters. */
	private static final Pattern CONFIGURATION = Pattern.compile("(?i)(^|[\\s\"'])-configuration($|[\\s\"'])");

	/** The properties of a {@code config.ini} file that give bundles to p2, in the file itself or in another file. */
	private static final Set<String> LISTS = Set.of("osgi.bundles", "osgi.framework.extensions", "osgi.sharedConfiguration.area",
			"org.eclipse.equinox.simpleconfigurator.configUrl");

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
	 * @param workspace true if the bundle can be a project of the application
	 * @param necessary true if the check must know what this bundle needs
	 */
	record Entry(String bsn, String version, boolean workspace, boolean necessary) {

		Entry(String bsn, String version, boolean workspace) {
			this(bsn, version, workspace, false);
		}

		/**
		 * The form is "name*version@level:start". Only the name is always there. Eclipse ignores a target bundle that is not
		 * there, but a project can be on the computer of another developer.
		 */
		static Entry parse(String text, boolean workspace) {
			String[] parts = text.trim().replaceFirst("@.*", "").split("\\*", 2);
			return new Entry(parts[0], parts.length == 1 ? null : parts[1], workspace, workspace);
		}

		/** The entry for an element of a product. Tycho uses the bundle of the application if there is one with this name. */
		static Entry of(Element element, boolean necessary) {
			String id = element.getAttribute("id");
			String version = element.getAttribute("version");
			return new Entry(element.getTagName().equals("feature") ? P2Publisher.featureUnit(id) : id,
					version.isEmpty() || version.equals("0.0.0") ? null : version, true, necessary);
		}

		boolean isExactly(Project project) {
			return bsn.equals(project.bsn()) && (version == null || OsgiVersion.isSame(project.version(), version));
		}

		/** All versions if the named version is not there, because Eclipse can then start another one. */
		<T> List<T> select(Collection<T> bundles, Function<T, String> bsn, Function<T, String> bundleVersion) {
			List<T> all = bundles.stream().filter(b -> bsn.apply(b).equals(this.bsn)).toList();
			List<T> named = all.stream().filter(b -> version != null && OsgiVersion.isSame(bundleVersion.apply(b), version)).toList();
			return named.isEmpty() ? all : named;
		}
	}

	static StartContents read(StartFile start, List<Project> projects) {
		LaunchAttributes attributes;
		try {
			if (!start.isLaunch()) {
				return product(start, Xml.parse(start.file()).getDocumentElement());
			}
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
		if (!attributes.booleans().getOrDefault("automaticIncludeRequirements", false)) {
			return new StartContents(bundles, List.of(), null);
		}
		if (attributes.booleans().getOrDefault("automaticAdd", true)) {
			List<List<Entry>> excluded = new ArrayList<>();
			addList(attributes, "deselected_workspace_bundles", true, excluded);
			addList(attributes, "deselected_workspace_plugins", true, excluded);
			projects.stream().filter(project -> project.kind().isBundle())
					.filter(project -> excluded.stream().flatMap(List::stream).noneMatch(entry -> entry.isExactly(project)))
					.forEach(project -> bundles.add(new Entry(project.bsn(), project.version(), true)));
		}
		String started = attributes.booleans().getOrDefault("useProduct", false) ? attributes.strings().getOrDefault("product", "")
				: attributes.strings().getOrDefault("application", "org.eclipse.ui.ide.workbench");
		return new StartContents(bundles, List.of(), attributes.booleans().getOrDefault("includeOptional", true)
				? Added.BY_ECLIPSE_WITH_OPTIONAL : Added.BY_ECLIPSE, application ? started : "", List.of(), null);
	}

	private static StartContents product(StartFile start, Element product) throws IOException {
		// Older products have only "useFeatures".
		String type = product.getAttribute("type").isEmpty() ? Boolean.parseBoolean(product.getAttribute("useFeatures")) ? "features" : ""
				: product.getAttribute("type").toLowerCase(Locale.ROOT);
		List<Entry> bundles = new ArrayList<>();
		if (!type.equals("features")) {
			Pom.find(product, "plugins", "plugin").map(plugin -> Entry.of(plugin, true)).forEach(bundles::add);
		}
		if (type.equals("features") || type.equals("mixed")) {
			Pom.find(product, "features", "feature").map(feature -> Entry.of(feature, true)).forEach(bundles::add);
		}
		if (bundles.isEmpty()) {
			return unknown("it has no list of bundles");
		}
		if (Boolean.parseBoolean(product.getAttribute("includeJRE"))) {
			return unknown("it includes a Java runtime, which can be in the target platform");
		}
		for (String name : configFiles(product)) {
			Path file = P2Publisher.fileOfProduct(start.file().getParent(), name);
			if (!Files.isRegularFile(file)) {
				return unknown("the check does not find its `config.ini` file");
			}
			if (!Collections.disjoint(P2Publisher.properties(file.getParent(), file.getFileName().toString()).keySet(), LISTS)) {
				return unknown("its `config.ini` file can have a list of bundles");
			}
		}
		// A product can leave these two to the script that starts it.
		bundles.add(new Entry("org.eclipse.osgi", null, false));
		bundles.add(new Entry("org.eclipse.equinox.launcher", null, false));
		Pom.find(product, "configurations", "plugin").map(plugin -> Entry.of(plugin, false)).forEach(bundles::add);
		List<Requirement> requires = new ArrayList<>(P2Publisher.advice(start.file().getParent(), "p2.inf"));
		requires.addAll(P2Publisher.advice(start.file().getParent(), start.name() + ".p2.inf"));
		return new StartContents(bundles, List.of(), Added.BY_TYCHO, "", requires, null);
	}

	/** The paths of the {@code config.ini} files. p2 uses those for one system also if "use" is not "custom". */
	private static List<String> configFiles(Element product) {
		Stream<String> forAll = Pom.find(product, "configIni").filter(ini -> ini.getAttribute("use").equals("custom"))
				.map(ini -> ini.getAttribute("path"));
		Stream<String> forOneSystem = Stream.of("linux", "macosx", "win32").flatMap(os -> Pom.find(product, "configIni", os))
				.map(Element::getTextContent);
		return Stream.concat(forAll, forOneSystem).map(String::trim).filter(path -> !path.isEmpty()).toList();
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
