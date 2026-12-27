package com.kk.jreupgrader.check;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.kk.jreupgrader.check.ExtensionBundle.Estimate;
import com.kk.jreupgrader.check.Fact.Owner;
import com.kk.jreupgrader.check.Fact.OwnerKind;

/**
 * The part of the result that a developer can share. It must not have private information. Thus it does not take a text from
 * the report: it has only counts, versions without their text, and names that a list of public names has.
 */
final class Summary {

	private static final String START = """
			Summary of the readiness check

			Read this file completely before you share it. You decide if you can share it.
			It must have no name of your application, its bundles, code, files, users or computers.
			If it has something private, do not share it. The full report is always private.

			The check does not find each problem. The full report lists what is missing.

			""";

	private static final String EXTENSION_BUNDLE = """

			Missing APIs and the extension bundle

			  The extension bundle does not exist yet, so this is an estimate. It is not sufficient for a bundle
			  that misses other APIs, or that has a mandatory import with a version higher than 0.0.0.

			""";

	/**
	 * The kinds of finding that the summary names. Before you add a kind, make sure that its name says nothing private. All
	 * other kinds are only counted together. The text is what a finding of this kind has a list of, if the summary must count
	 * it.
	 */
	private static final Map<FindingType, String> PERMITTED = new EnumMap<>(FindingType.class);

	static {
		permit("", FindingType.EQUINOX_TOO_OLD, FindingType.API_GONE, FindingType.IMPORT_GONE, FindingType.JVM_OPTION_REFUSED,
				FindingType.API_NOT_IMPORTED, FindingType.API_REFUSED, FindingType.JAVASCRIPT_ENGINE,
				FindingType.JDK_INTERNAL_BLOCKED, FindingType.SECURITY_MANAGER_SET,
				FindingType.EQUINOX_TOO_OLD_FOR_SECURITY_MANAGER, FindingType.EQUINOX_NOT_FOUND, FindingType.TYCHO_NOT_FOUND,
				FindingType.EQUINOX_SEVERAL_VERSIONS, FindingType.EQUINOX_VERSION_UNREADABLE, FindingType.EXECUTION_ENVIRONMENT,
				FindingType.UNREADABLE_PROJECT, FindingType.UNREADABLE_TARGET_PLATFORM, FindingType.TARGET_LOCATIONS_NOT_READ,
				FindingType.UNREADABLE_START_FILE, FindingType.UNREADABLE_CLASSES, FindingType.NOT_COMPILED,
				FindingType.TYCHO_NOT_TESTED, FindingType.NO_CLASSES, FindingType.API_PROVIDED, FindingType.API_GONE_HANDLED,
				FindingType.SCRIPT_ENGINE_UNKNOWN, FindingType.SECURITY_MANAGER_USED, FindingType.DEFAULT_CHARSET,
				FindingType.LOCALE_DATA, FindingType.JVM_OPTION_WARNING, FindingType.BUNDLES_IN_USE_NOT_KNOWN,
				FindingType.MAVEN_BUILD);
		permit("bundle", FindingType.TARGET_BUNDLES_MISSING);
		permit("file", FindingType.SOURCE_NEEDS_ENCODING, FindingType.SOURCE_NOT_UTF8);
		permit("project", FindingType.SOURCE_ENCODING_NOT_SET, FindingType.OTHER_FOLDER_IN_WORKSPACE, FindingType.ONLY_IN_MAVEN,
				FindingType.ONLY_IN_WORKSPACE);
		permit("folder", FindingType.START_FILES_NOT_READ, FindingType.START_FILES_WITHOUT_GIT);
	}

	/** The start of the names of public bundles. */
	private static final Set<String> VENDORS = new HashSet<>();

	static {
		JavaApis.readList("public-vendors.txt", words -> VENDORS.add(words[0]));
	}

	/** The names of execution environments in Eclipse. A bundle can declare any other text, which can be private. */
	private static final Pattern ENVIRONMENT = Pattern.compile("OSGi/Minimum-1\\.[0-2]|CDC-1\\.[01]/Foundation-1\\.[01]"
			+ "|JRE-1\\.1|J2SE-1\\.[2-5]|JavaSE-1\\.[6-8]|JavaSE/compact[1-3]-1\\.8|JavaSE-(9|[1-9]\\d)");

	/** The end of a version can have any text, so the summary has only the numbers before it. */
	private static final Pattern VERSION = Pattern.compile("\\d{1,9}+(\\.\\d{1,9}+){0,2}+(?![^.-])");

	/** The developer must read all of the summary, so it must be short. */
	private static final int MOST_NAMES = 8;
	private static final int MOST_LINES = 20;
	private static final int WIDTH = 100;

	private final StringBuilder out = new StringBuilder(START);

	/** The names of the bundles of the application. The target platform can have a copy of them. */
	private final Set<String> application;

	private Summary(ReadinessReport report) {
		application = report.bundles().stream().map(Bundle::name).collect(Collectors.toSet());
	}

	private static void permit(String item, FindingType... types) {
		Arrays.stream(types).forEach(type -> PERMITTED.put(type, item));
	}

	static String of(ReadinessReport report) {
		Summary summary = new Summary(report);
		summary.application(report);
		for (Severity severity : Severity.values()) {
			summary.findings(severity.title,
					report.findings().stream().filter(f -> f.inUse() && f.severity() == severity).toList());
		}
		summary.extensionBundle(report.findings());
		summary.findings(ReadinessReport.NOT_IN_USE, report.findingsNotInUse());
		return summary.out.toString();
	}

	private void application(ReadinessReport report) {
		line("Application: " + (report.source().isTycho() ? "Tycho application" : "PDE application"));
		if (report.source().isTycho()) {
			line("Tycho: " + versions(report.source().tychoVersions()));
		}
		line("Equinox: " + versions(report.equinoxVersions()));
		line("Bundles of the application: " + report.bundles().size() + environments(report.bundles()));
		int inUse = report.targetBundles().size();
		int notInUse = report.notInUse().size();
		long known = Stream.concat(report.targetBundles().stream(), report.notInUse().stream()).filter(b -> isPublic(b.bsn()))
				.count();
		line("Target bundles: " + (inUse + notInUse) + " (known public vendors: " + known + ", other bundles: "
				+ (inUse + notInUse - known) + ")");
		line("Target bundles in use: " + inUse + ", not in use: " + notInUse);
		line("Projects that are not bundles: " + report.otherProjects().size());
		line("Ways to start: " + report.waysToStart().size());
		int scripts = report.launcherScripts().size();
		line("Launcher scripts: " + scripts + (scripts == 0 ? ""
				: " (exactly one java command that starts Equinox: " + report.scriptsWithOneStart() + ")"));
	}

	private void findings(String title, List<Finding> findings) {
		line("");
		line(title + " (" + findings.size() + ")");
		line("");
		Map<FindingType, List<Finding>> kinds = new EnumMap<>(FindingType.class);
		findings.forEach(f -> kinds.computeIfAbsent(f.type(), t -> new ArrayList<>()).add(f));
		int others = 0;
		for (Map.Entry<FindingType, List<Finding>> kind : kinds.entrySet()) {
			List<Finding> same = kind.getValue();
			String item = PERMITTED.get(kind.getKey());
			if (item == null) {
				others += same.size();
				continue;
			}
			line("  " + kind.getKey().id() + ": " + count(same.size(), "finding")
					+ (item.isEmpty() ? "" : ", " + count(same.stream().mapToInt(f -> f.uses().size()).sum(), item)));
			facts(same.stream().flatMap(f -> f.facts().stream()).toList());
		}
		if (others > 0) {
			line("  " + count(others, "finding") + " of other kinds, only in the full report");
		}
		if (findings.isEmpty()) {
			line("  None");
		}
	}

	private void extensionBundle(List<Finding> findings) {
		out.append(EXTENSION_BUNDLE);
		Estimate target = ExtensionBundle.estimate(findings, OwnerKind.TARGET_BUNDLE);
		Estimate application = ExtensionBundle.estimate(findings, OwnerKind.BUNDLE_OF_APPLICATION);
		estimate("Target bundles in use", target);
		estimate("Bundles of the application", application);
		List<Fact> others = Stream.of(target, application).flatMap(e -> e.others().stream()).toList();
		if (!others.isEmpty()) {
			line("");
			line("  APIs that the extension bundle does not give back:");
			facts(others);
		}
	}

	private void estimate(String bundles, Estimate estimate) {
		line("  " + bundles + " that miss an API: " + (estimate.sufficient() + estimate.notSufficient()));
		line("    The extension bundle is sufficient: " + estimate.sufficient());
		line("    The extension bundle is not sufficient: " + estimate.notSufficient());
	}

	private void facts(List<Fact> facts) {
		names("    ", facts.stream().filter(Fact::isOption).toList());
		List<Fact> own = facts.stream().filter(f -> !f.isOption() && f.owner().kind() == OwnerKind.BUNDLE_OF_APPLICATION)
				.toList();
		if (!own.isEmpty()) {
			line("    In " + count(own.stream().map(Fact::owner).distinct().count(), "bundle") + " of the application:");
			names("      ", own);
		}
		List<Fact> notOwn = facts.stream().filter(f -> !f.isOption() && f.owner().kind() != OwnerKind.BUNDLE_OF_APPLICATION)
				.toList();
		if (!notOwn.isEmpty()) {
			List<Owner> owners = mostUsed(notOwn.stream().map(Fact::owner));
			List<Owner> bundles = owners.stream().filter(o -> o.kind() == OwnerKind.TARGET_BUNDLE).toList();
			int jars = owners.size() - bundles.size();
			line("    In " + (bundles.isEmpty() ? "" : targetBundles(bundles)) + (bundles.isEmpty() || jars == 0 ? "" : " and ")
					+ (jars == 0 ? "" : count(jars, "jar") + " inside bundles of the application") + ":");
			names("      ", notOwn);
		}
	}

	private String targetBundles(List<Owner> bundles) {
		List<String> known = bundles.stream().filter(b -> isPublic(b.bsn())).map(b -> b.bsn() + " " + version(b.version()))
				.toList();
		int others = bundles.size() - known.size();
		return count(bundles.size(), "target bundle") + " (" + shortened(known, " of public vendors")
				+ (known.isEmpty() || others == 0 ? "" : ", ") + (others == 0 ? "" : count(others, "other bundle")) + ")";
	}

	/** A JVM option, or a package of the JDK with the name of a class or member. {@code name} can be empty. */
	private record PublicName(String group, String name) {

		/** Only a name that is in one of the lists of this package is public. */
		static PublicName of(Fact fact) {
			if (fact.isOption()) {
				String option = JvmOptionCheck.publicName(fact.name());
				return new PublicName(option == null ? "other options" : option, "");
			}
			String api = BehaviourCheck.isPublicName(fact.name()) ? fact.name() : JavaApis.publicName(fact.name());
			if (api == null) {
				return new PublicName("other APIs", "");
			}
			int end = api.lastIndexOf('/');
			return new PublicName(api.substring(0, end).replace('/', '.'),
					api.substring(end + 1).replaceFirst("(.*)\\.<init>", "new $1"));
		}
	}

	/** Writes one line for each JVM option or package. */
	private void names(String indent, List<Fact> facts) {
		List<PublicName> uses = facts.stream().map(PublicName::of).toList();
		List<String> groups = mostUsed(uses.stream().map(PublicName::group));
		for (String group : groups.subList(0, Math.min(groups.size(), MOST_LINES))) {
			List<String> names = uses.stream().filter(u -> u.group.equals(group)).map(PublicName::name).toList();
			String shortened = shortened(mostUsed(names.stream().filter(n -> !n.isEmpty())), "");
			line(indent + group + " (" + count(names.size(), "use") + ")" + (shortened.isEmpty() ? "" : ": " + shortened));
		}
		if (groups.size() > MOST_LINES) {
			line(indent + (groups.size() - MOST_LINES) + " more");
		}
	}

	/** The different names or bundles, those with the most uses first, and then by their text. */
	private static <T> List<T> mostUsed(Stream<T> uses) {
		return uses.collect(Collectors.groupingBy(used -> used, Collectors.counting())).entrySet().stream()
				.sorted(Map.Entry.<T, Long>comparingByValue(Comparator.reverseOrder())
						.thenComparing(used -> used.getKey().toString()))
				.map(Map.Entry::getKey).toList();
	}

	private static String shortened(List<String> names, String kind) {
		return names.size() <= MOST_NAMES ? String.join(", ", names)
				: String.join(", ", names.subList(0, MOST_NAMES)) + ", " + (names.size() - MOST_NAMES) + " more" + kind;
	}

	private static String count(long count, String one) {
		return count + " " + one + (count == 1 ? "" : "s");
	}

	private static String environments(List<Bundle> bundles) {
		Map<String, Integer> counts = new TreeMap<>();
		for (Bundle bundle : bundles) {
			if (bundle.executionEnvironments().isEmpty()) {
				counts.merge("not declared", 1, Integer::sum);
			}
			bundle.executionEnvironments().stream().map(e -> ENVIRONMENT.matcher(e).matches() ? e : "other").distinct()
					.forEach(e -> counts.merge(e, 1, Integer::sum));
		}
		return counts.isEmpty() ? "" : counts.entrySet().stream().map(e -> e.getKey() + ": " + e.getValue())
				.collect(Collectors.joining(", ", " (", ")"));
	}

	private static String versions(List<String> versions) {
		return versions.isEmpty() ? "not found"
				: versions.stream().map(Summary::version).distinct().collect(Collectors.joining(", "));
	}

	private static String version(String text) {
		Matcher numbers = VERSION.matcher(text);
		return numbers.lookingAt() ? numbers.group() : "unknown version";
	}

	private boolean isPublic(String bsn) {
		if (application.contains(bsn) || !bsn.matches("[\\w.-]+")) {
			return false;
		}
		for (String start = bsn; !start.isEmpty(); start = start.substring(0, Math.max(0, start.lastIndexOf('.')))) {
			if (VENDORS.contains(start)) {
				return true;
			}
		}
		return false;
	}

	/** Continues a long line in the next lines, after a comma. */
	private void line(String text) {
		String indent = " ".repeat(text.length() - text.stripLeading().length() + 4);
		String rest = text;
		for (int comma; rest.length() > WIDTH && (comma = rest.lastIndexOf(", ", WIDTH - 1)) > 0;) {
			out.append(rest, 0, comma + 1).append('\n');
			rest = indent + rest.substring(comma + 2);
		}
		out.append(rest).append('\n');
	}
}
