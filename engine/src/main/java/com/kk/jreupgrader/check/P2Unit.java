package com.kk.jreupgrader.check;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A unit in the metadata of a p2 site: a bundle, a feature or another thing that p2 installs.
 *
 * @param filter the systems that the unit is for. Empty if it is for all of them.
 * @param bundle true if the site has a jar for the unit
 */
record P2Unit(String id, OsgiVersion version, String filter, boolean bundle, List<Capability> provides,
		List<Requirement> requires) {

	/** Version 0.0.0 has no limit, so it means each version. */
	static final VersionRange EACH = VersionRange.parse("0.0.0");

	// the namespaces of what a unit provides
	static final String UNIT = "org.eclipse.equinox.p2.iu";
	static final String BUNDLE = "osgi.bundle";
	static final String PACKAGE = "java.package";

	/** The namespace of a requirement that the check cannot read. Its name is a text for a person. No unit provides it. */
	static final String NOT_KNOWN = "not known";

	private static final Set<String> JDK_PACKAGES = ModuleLayer.boot().modules().stream()
			.flatMap(m -> m.getPackages().stream()).collect(Collectors.toSet());

	/** p2 sets this property for features. */
	private static final String INSTALL = "org.eclipse.update.install.features=true";

	/** Applications run on macOS and Windows, not on Linux. */
	private static final List<Set<String>> SYSTEMS = List.of(
			Set.of("osgi.os=macosx", "osgi.ws=cocoa", "osgi.arch=x86_64", INSTALL),
			Set.of("osgi.os=macosx", "osgi.ws=cocoa", "osgi.arch=aarch64", INSTALL),
			Set.of("osgi.os=win32", "osgi.ws=win32", "osgi.arch=x86_64", INSTALL));

	/** Bundles with only source code have no classes, and the application does not run them. */
	boolean isSource() {
		return provides.stream().anyMatch(c -> c.namespace().equals("org.eclipse.equinox.p2.eclipse.type")
				&& c.name().equals("source"));
	}

	/** The same unit, but it can be there without what it needs. */
	P2Unit withOptionalRequirements() {
		return new P2Unit(id, version, filter, bundle, provides,
				requires.stream().map(r -> new Requirement(r.namespace, r.name, r.range, true)).toList());
	}

	/** What a unit has for other units. */
	record Capability(String namespace, String name, OsgiVersion version) {
	}

	/** What a unit needs. The namespace says if it is a unit, a bundle or a package. */
	record Requirement(String namespace, String name, VersionRange range, boolean optional) {

		boolean isPackage() {
			return namespace.equals(PACKAGE);
		}

		/**
		 * False for what comes from the Java runtime, for example the execution environment. The search for missing APIs reports
		 * the packages that only Java 8 has.
		 */
		boolean needsABundle() {
			return isPackage() ? !JDK_PACKAGES.contains(name) && !JavaApis.isGonePackage(name)
					: !namespace.equals("osgi.ee") && !name.startsWith("a.jre");
		}

		@Override
		public String toString() {
			String kind = isPackage() ? "the package " : Set.of(UNIT, BUNDLE, NOT_KNOWN).contains(namespace) ? ""
					: "the capability " + namespace + " ";
			return (kind + name + (range.equals(EACH) ? "" : " " + range)).trim();
		}
	}

	/** p2 ignores a unit or a requirement if the filter does not fit the system. */
	static boolean isForOtherSystem(String filter) {
		return !filter.isBlank() && SYSTEMS.stream().noneMatch(system -> fits(filter.replaceAll("\\s", ""), system));
	}

	/** Evaluates a filter such as (&(osgi.os=win32)(!(osgi.arch=x86))). */
	private static boolean fits(String filter, Set<String> properties) {
		if (filter.length() < 3) {
			return true; // the filter is damaged, so the check does not leave out the unit
		}
		String content = filter.substring(1, filter.length() - 1);
		return switch (content.charAt(0)) {
			case '&' -> parts(content).stream().allMatch(part -> fits(part, properties));
			case '|' -> parts(content).stream().anyMatch(part -> fits(part, properties));
			case '!' -> !fits(content.substring(1), properties);
			default -> properties.contains(content);
		};
	}

	/** The filters after the operator, each with its brackets. */
	private static List<String> parts(String content) {
		List<String> parts = new ArrayList<>();
		int depth = 0;
		int start = 1;
		for (int i = 1; i < content.length(); i++) {
			char c = content.charAt(i);
			depth += c == '(' ? 1 : c == ')' ? -1 : 0;
			if (depth == 0) {
				parts.add(content.substring(start, i + 1));
				start = i + 1;
			}
		}
		return parts;
	}
}
