package com.kk.jreupgrader.check;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.kk.pde2tycho.scan.TargetBundle;

/** Finds the versions of Equinox, and decides if they are new enough for Java 21. */
final class EquinoxCheck {

	/** The lowest version that worked in our tests with bundles for Java 21. 3.12.100 did not resolve them. */
	private static final OsgiVersion LOWEST = OsgiVersion.parse("3.13.0");
	private static final String LOWEST_TEXT = " The lowest version that worked in our tests with bundles for Java 21 is "
			+ LOWEST.text() + ".";

	/** Older versions read the value "allow" of the option as the name of a class, and do not start. */
	private static final OsgiVersion LOWEST_FOR_SECURITY_MANAGER = OsgiVersion.parse("3.16.300");

	private EquinoxCheck() {
	}

	/** The upgrade needs an option for these bundles that stops an older Equinox from starting. */
	static void securityManager(List<String> versions, List<String> bundles, List<Finding> findings) {
		List<String> tooOld = versions.stream().map(OsgiVersion::parse)
				.filter(v -> v != null && v.compareTo(LOWEST_FOR_SECURITY_MANAGER) < 0).map(OsgiVersion::text).toList();
		if (!tooOld.isEmpty() && !bundles.isEmpty()) {
			findings.add(new Finding(FindingType.EQUINOX_TOO_OLD_FOR_SECURITY_MANAGER, "Equinox "
					+ String.join(", ", tooOld) + " is too old for the option `-Djava.security.manager=allow`. These bundles"
					+ " set a security manager, so they need this option on Java 21: `" + String.join("`, `", bundles)
					+ "`. In our tests, Equinox 3.13.0 to 3.16.200 did not start with the option, and "
					+ LOWEST_FOR_SECURITY_MANAGER.text() + " did. Update Equinox before you add the option."));
		}
	}

	/** The version of a bundle can be known although the bundle is not on this computer. */
	private static String file(TargetBundle bundle) {
		return bundle.file() == null ? "" : " File: " + bundle.file();
	}

	/** Returns the versions, the lowest first. */
	static List<String> run(List<TargetBundle> bundles, List<Finding> findings) {
		List<OsgiVersion> versions = new ArrayList<>();
		List<String> unreadable = new ArrayList<>();
		for (TargetBundle bundle : bundles) {
			if (!bundle.bsn().equals("org.eclipse.osgi")) {
				continue;
			}
			OsgiVersion version = OsgiVersion.parse(bundle.version());
			if (version == null) {
				unreadable.add(bundle.version());
				findings.add(new Finding(FindingType.EQUINOX_VERSION_UNREADABLE,
						"The version of Equinox is not a valid version: " + bundle.version() + file(bundle)));
				continue;
			}
			versions.add(version);
			if (version.compareTo(LOWEST) < 0) {
				findings.add(new Finding(FindingType.EQUINOX_TOO_OLD, "Equinox " + bundle.version()
						+ " is too old for an upgraded application." + LOWEST_TEXT + file(bundle)));
			}
		}
		List<String> texts = Stream.concat(versions.stream().sorted().map(OsgiVersion::text), unreadable.stream())
				.distinct().toList();
		if (texts.isEmpty()) {
			findings.add(new Finding(FindingType.EQUINOX_NOT_FOUND,
					"The check did not find Equinox (org.eclipse.osgi), so it cannot say if Equinox is new enough."
							+ LOWEST_TEXT));
		} else if (texts.size() > 1) {
			findings.add(new Finding(FindingType.EQUINOX_SEVERAL_VERSIONS, "There is more than one version of Equinox: "
					+ String.join(", ", texts) + ". The check cannot say which one the application uses."));
		}
		return texts;
	}
}
