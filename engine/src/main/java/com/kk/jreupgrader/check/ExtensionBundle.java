package com.kk.jreupgrader.check;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.kk.jreupgrader.check.Fact.OwnerKind;
import com.kk.pde2tycho.scan.Manifests.Clause;

/** The bundle that will give back APIs that Java 8 had and Java 21 lacks. It does not exist yet. ADR 0003 describes it. */
final class ExtensionBundle {

	/** The kinds of finding about APIs that a bundle does not get on Java 21. */
	static final Set<FindingType> MISSING_APIS = EnumSet.of(FindingType.API_GONE, FindingType.IMPORT_GONE,
			FindingType.API_NOT_IMPORTED, FindingType.API_GONE_HANDLED);

	/** OSGi reads a package without a version as this version. */
	private static final OsgiVersion NO_VERSION = OsgiVersion.parse("0.0.0");

	private static final Set<String> PACKAGES = new HashSet<>();

	static {
		JavaApis.readList("extension-bundle-packages.txt", words -> PACKAGES.add(words[0]));
	}

	private ExtensionBundle() {
	}

	/**
	 * True if a bundle gets the package from the extension bundle, which exports its packages without a version.
	 *
	 * @param mandatoryImports the parts of Import-Package that are not optional. In tests with Equinox 3.17.200 and 3.24.300, a
	 *                         bundle got the package also if an optional or dynamic import needed a version.
	 */
	static boolean givesBack(String packageName, List<Clause> mandatoryImports) {
		return PACKAGES.contains(packageName) && mandatoryImports.stream().filter(c -> c.names().contains(packageName))
				.allMatch(c -> P2Publisher.packageRange(c).includes(NO_VERSION));
	}

	/**
	 * How many bundles in use miss an API.
	 *
	 * @param sufficient    the number of bundles that get all of these APIs from the extension bundle
	 * @param notSufficient the number of the other bundles
	 * @param others        the APIs that these bundles do not get from it
	 */
	record Estimate(long sufficient, long notSufficient, List<Fact> others) {
	}

	/** Findings for information do not count, because they show no problem. */
	static Estimate estimate(List<Finding> findings, OwnerKind kind) {
		List<Fact> missing = findings.stream()
				.filter(f -> f.inUse() && MISSING_APIS.contains(f.type()) && f.severity() != Severity.INFORMATION)
				.flatMap(f -> f.facts().stream()).filter(f -> f.owner().kind() == kind).toList();
		List<Fact> others = missing.stream().filter(f -> !f.givenBack()).toList();
		long notSufficient = owners(others);
		return new Estimate(owners(missing) - notSufficient, notSufficient, others);
	}

	private static long owners(List<Fact> facts) {
		return facts.stream().map(Fact::owner).distinct().count();
	}
}
