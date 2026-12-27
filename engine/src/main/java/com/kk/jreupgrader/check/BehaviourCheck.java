package com.kk.jreupgrader.check;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.kk.jreupgrader.check.Fact.Owner;
import com.kk.jreupgrader.check.Fact.OwnerKind;

/** Finds calls that Java 21 still has, but that can give another result than on Java 8. */
final class BehaviourCheck {

	/** The calls in the list, with the kind of their finding. */
	private static final Map<String, FindingType> CALLS = new HashMap<>();

	/** The methods with a format. They use locale data only if the format has a number or a date. */
	private static final Set<String> FORMATS = new HashSet<>();

	/** All names in the list, without the parameters. */
	private static final Set<String> NAMES = new HashSet<>();

	private static final Pattern CONVERSION = Pattern.compile("%(\\d+\\$)?[-#+ 0,(<]*\\d*(\\.\\d+)?([a-zA-Z%])");

	/** The conversions that gave another result on Java 21 for some locales. */
	private static final String NUMBERS_AND_DATES = "deEfgGtT";

	static {
		JavaApis.readList("java-21-behaviour.txt", words -> {
			switch (words[0]) {
				case "charset" -> CALLS.put(words[1], FindingType.DEFAULT_CHARSET);
				case "locale" -> CALLS.put(words[1], FindingType.LOCALE_DATA);
				case "format" -> FORMATS.add(words[1]);
				default -> {
					return; // a comment
				}
			}
			NAMES.add(JavaApis.withoutType(words[1]));
		});
	}

	private static final Map<FindingType, String> PROBLEMS = Map.of(FindingType.DEFAULT_CHARSET,
			" calls that use the default charset. Java 21 uses UTF-8, and Java 8 uses the charset of the system.",
			FindingType.LOCALE_DATA, " calls that format or parse dates, times or numbers with locale data. This data is"
					+ " different in Java 21, also if the call gives the locale.");

	/** The lines of the calls, by the name of the API and the class that calls it. */
	private static final class Places extends TreeMap<String, Map<String, TreeSet<Integer>>> {

		void add(String api, String user, int line) {
			computeIfAbsent(api, a -> new TreeMap<>()).computeIfAbsent(user, u -> new TreeSet<>()).add(line);
		}

		List<Use> uses() {
			List<Use> uses = new ArrayList<>();
			forEach((api, users) -> {
				List<String> places = new ArrayList<>();
				users.forEach((user, lines) -> lines.forEach(line -> places.add(line == 0 ? user : user + ":" + line)));
				uses.add(new Use(api, places));
			});
			return uses;
		}
	}

	/** A call with a problem. {@code api} has no parameters. {@code line} is 0 if the class has no line numbers. */
	private record Found(FindingType problem, String api, String user, int line) {
	}

	private final List<Finding> findings;

	/** The calls in target bundles, and in jars inside bundles of the application. */
	private final Map<FindingType, List<Fact>> counted = new EnumMap<>(FindingType.class);

	/** The calls in target bundles that are not in use. */
	private final Map<FindingType, List<Fact>> notInUse = new EnumMap<>(FindingType.class);

	BehaviourCheck(List<Finding> findings) {
		this.findings = findings;
	}

	/** True for a name in the list. No other name of a call is public. */
	static boolean isPublicName(String api) {
		return NAMES.contains(api);
	}

	/** Adds a finding with each place in a bundle of the application. The jars in it are probably libraries: only counted. */
	void application(Owner owner, String title, String file, BundleClasses read) {
		Map<FindingType, Places> places = new EnumMap<>(FindingType.class);
		Map<FindingType, List<Fact>> facts = new EnumMap<>(FindingType.class);
		search(read, (place, call) -> {
			if (place.isEmpty()) {
				places.computeIfAbsent(call.problem, p -> new Places()).add(name(call.api), call.user, call.line);
				facts.computeIfAbsent(call.problem, p -> new ArrayList<>()).add(new Fact(owner, call.api));
			} else {
				count(counted, new Owner(owner.bsn() + "/" + place, "", OwnerKind.JAR_OF_APPLICATION), call);
			}
		});
		places.forEach((problem, found) -> findings.add(
				new Finding(problem, title + " has" + PROBLEMS.get(problem) + file, found.uses(), facts.get(problem))));
	}

	/** The upgrade does not change the contents of a target bundle, so the report has only the number of calls. */
	void targetBundle(Owner owner, boolean inUse, BundleClasses read) {
		search(read, (place, call) -> count(inUse ? counted : notInUse, owner, call));
	}

	private static void count(Map<FindingType, List<Fact>> calls, Owner owner, Found call) {
		calls.computeIfAbsent(call.problem, p -> new ArrayList<>()).add(new Fact(owner, call.api));
	}

	/** Adds the findings for the calls that are only counted. */
	void report() {
		counted.forEach((problem, calls) -> findings
				.add(finding(problem, "Target bundles, or jars inside bundles of the application, have", calls)));
		notInUse.forEach((problem, calls) -> findings
				.add(finding(problem, "Target bundles that are not in use have", calls).withInUse(false)));
	}

	private static Finding finding(FindingType problem, String bundles, List<Fact> calls) {
		return new Finding(problem, bundles + PROBLEMS.get(problem) + " The number of calls: " + calls.stream()
				.collect(Collectors.groupingBy(c -> c.owner().bsn(), TreeMap::new, Collectors.counting())).entrySet().stream()
				.map(e -> "`" + e.getKey() + "` (" + e.getValue() + ")").collect(Collectors.joining(", ")) + ".", List.of(), calls);
	}

	/** Gives {@code out} each call with a problem, and its place in the bundle. */
	private static void search(BundleClasses read, BiConsumer<String, Found> out) {
		Map<String, ClassFile> all = new HashMap<>();
		read.places.values().forEach(all::putAll);
		read.places.forEach((place, classes) -> classes.values().forEach(type -> type.calls().forEach(call -> {
			String member = ClassFile.withDeclaringClass(call.member(), all);
			FindingType problem = problem(member, call.format());
			if (problem != null) {
				out.accept(place, new Found(problem, JavaApis.withoutType(member), type.name().replace('/', '.'), call.line()));
			}
		})));
	}

	/** Returns null if the call gives the same result on Java 21. {@code format} is null if the check does not know it. */
	private static FindingType problem(String member, String format) {
		String withParameters = member.substring(0, member.indexOf(')') + 1);
		String name = withParameters.substring(0, withParameters.indexOf('('));
		if (FORMATS.contains(name)) {
			return format == null || hasNumberOrDate(format) ? FindingType.LOCALE_DATA : null;
		}
		FindingType problem = CALLS.get(withParameters);
		return problem != null ? problem : CALLS.get(name);
	}

	private static boolean hasNumberOrDate(String format) {
		return CONVERSION.matcher(format).results().anyMatch(c -> NUMBERS_AND_DATES.contains(c.group(3)));
	}

	/** The name as developers write it. */
	private static String name(String api) {
		String name = api.replace('/', '.');
		return name.endsWith(".<init>") ? "new " + name.replace(".<init>", "") : name;
	}
}
