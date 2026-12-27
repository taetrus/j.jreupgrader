package com.kk.jreupgrader.check;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;

import org.w3c.dom.Element;

import com.kk.jreupgrader.check.P2Unit.Capability;
import com.kk.jreupgrader.check.P2Unit.Requirement;
import com.kk.jreupgrader.check.StartContents.Added;
import com.kk.pde2tycho.scan.Manifests;
import com.kk.pde2tycho.scan.Manifests.Clause;
import com.kk.pde2tycho.xml.Xml;

/**
 * Makes the same units as p2 from files that are not in a p2 site. Tycho uses them to find out what a product needs. The rules
 * come from the code of p2 (org.eclipse.equinox.p2.publisher.eclipse 1.6.400).
 */
final class P2Publisher {

	/** p2 adds this to the name of a feature, because a bundle can have the same name. */
	private static final String FEATURE = ".feature.group";

	/** In this namespace, a fragment has the name of its host. */
	private static final String FRAGMENT = "osgi.fragment";

	/** At the end of a version, for each build. */
	private static final String QUALIFIER = ".qualifier";

	/** A requirement in a file with instructions for p2. Its number can be any text. */
	private static final Pattern ADVICE = Pattern.compile("(?<prefix>(.*\\.)?requires\\.[^.]+\\.)(?<key>name|matchExp)");

	private P2Publisher() {
	}

	static String featureUnit(String id) {
		return id + FEATURE;
	}

	/** The name of a unit for a person. */
	static String describe(String unit) {
		return unit.endsWith(FEATURE) ? "feature `" + unit.substring(0, unit.length() - FEATURE.length()) + "`"
				: "bundle `" + unit + "`";
	}

	/** {@code file} is a jar or a folder. Returns null if it is not a feature. */
	static P2Unit feature(Path file) throws IOException {
		String xml = text(file, "feature.xml");
		return xml.isEmpty() ? null
				: feature(Xml.parse(xml.replaceFirst("^\uFEFF", "")), advice(file, "p2.inf")); // a byte order mark is not XML
	}

	/** The files where a bundle has its products and applications. Empty if it has none. */
	static String extensions(Path file) {
		try {
			return text(file, "plugin.xml") + text(file, "fragment.xml");
		} catch (IOException e) {
			return ""; // The check read this bundle a moment ago, so it changed after that.
		}
	}

	/**
	 * The requirements in a file with instructions for p2. The check does not read their other conditions, so each of them is
	 * optional. It does not understand an expression, which can select any unit.
	 */
	static List<Requirement> advice(Path file, String name) throws IOException {
		Properties properties = properties(file, name);
		return properties.stringPropertyNames().stream().map(ADVICE::matcher).filter(Matcher::matches).map(key -> {
			String value = properties.getProperty(key.group()).trim();
			return key.group("key").equals("matchExp")
					? new Requirement(P2Unit.NOT_KNOWN, "the units that the p2 expression `" + value + "` selects", P2Unit.EACH, false)
					: new Requirement(properties.getProperty(key.group("prefix") + "namespace", P2Unit.UNIT).trim(), value,
							P2Unit.EACH, true);
		}).toList();
	}

	/** Reads a file in a jar or a folder. Empty if it is not there. */
	static Properties properties(Path file, String name) throws IOException {
		Properties properties = new Properties();
		try {
			properties.load(new StringReader(text(file, name)));
		} catch (IllegalArgumentException e) {
			throw new IOException(e.getMessage(), e);
		}
		return properties;
	}

	/** Eclipse writes a path from the root of the workspace. p2 starts such a path in the folder of the product. */
	static Path fileOfProduct(Path folder, String path) {
		Path absolute = Path.of(path);
		return absolute.isAbsolute() && Files.exists(absolute) ? absolute : Path.of(folder + "/" + path);
	}

	/** Reads a file in a jar or a folder. Empty if it is not there. */
	private static String text(Path file, String name) throws IOException {
		if (Files.isDirectory(file)) {
			Path inFolder = file.resolve(name);
			return Files.isRegularFile(inFolder) ? new String(Files.readAllBytes(inFolder), StandardCharsets.UTF_8) : "";
		}
		try (JarFile jar = new JarFile(file.toFile())) {
			ZipEntry entry = jar.getEntry(name);
			if (entry == null) {
				return "";
			}
			try (InputStream in = jar.getInputStream(entry)) {
				return new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
		}
	}

	private static P2Unit feature(Element feature, List<Requirement> advice) {
		List<Requirement> requires = new ArrayList<>(advice);
		Pom.find(feature, "plugin").forEach(e -> requires.add(part(e, e.getAttribute("id"))));
		Pom.find(feature, "includes").forEach(e -> requires.add(part(e, featureUnit(e.getAttribute("id")))));
		// A rule such as "compatible" can exclude higher versions. The check takes them too.
		Pom.find(feature, "requires", "import").forEach(e -> requires.add(new Requirement(P2Unit.UNIT,
				e.hasAttribute("plugin") ? e.getAttribute("plugin") : featureUnit(e.getAttribute("feature")),
				range(e.getAttribute("version")), false)));
		String id = featureUnit(feature.getAttribute("id"));
		OsgiVersion version = version(feature.getAttribute("version"));
		return new P2Unit(id, version, "", false, List.of(new Capability(P2Unit.UNIT, id, version)), requires);
	}

	/** A part for another system is optional here, because the target platform does not always have it. */
	private static Requirement part(Element element, String unit) {
		String version = element.getAttribute("version");
		OsgiVersion low = version(version.replace(QUALIFIER, ""));
		VersionRange range = version.isEmpty() || version.equals("0.0.0") ? P2Unit.EACH
				: version.endsWith(QUALIFIER) ? range("[" + low.text() + "," + low.major() + "." + low.minor() + "."
						+ (low.micro() + 1) + ")") : range("[" + version + "]");
		String filter = Stream.of("os", "ws", "arch").filter(key -> !element.getAttribute(key).isEmpty())
				.map(key -> Stream.of(element.getAttribute(key).split(",")).map(value -> "(osgi." + key + "=" + value.trim() + ")")
						.collect(Collectors.joining("", "(|", ")"))).collect(Collectors.joining());
		return new Requirement(P2Unit.UNIT, unit, range, element.getAttribute("optional").equals("true")
				|| !filter.isEmpty() && P2Unit.isForOtherSystem("(&" + filter + ")"));
	}

	/** A bundle that is not on this computer. The check does not know what it needs. */
	static P2Unit bundle(MissingBundle missing) {
		return new P2Unit(missing.bsn(), version(missing.version()), "", true, missing.provides(), List.of());
	}

	/**
	 * {@code file} is a jar, or the folder of an unpacked bundle or of a project. A jar without a manifest becomes a bundle that
	 * exports all of its packages.
	 *
	 * @param added says which requirements add a bundle. For Eclipse, a bundle also has its fragments as a requirement.
	 */
	static P2Unit bundle(Path file, String bsn, String version, Added added) {
		Map<String, String> headers;
		try {
			headers = Manifests.ofBundle(file);
		} catch (IOException e) {
			headers = Map.of(); // The scanner read this manifest a moment ago, so it changed after that.
		}
		OsgiVersion bundleVersion = version(version);
		List<Capability> provides = new ArrayList<>();
		provides.add(new Capability(P2Unit.UNIT, bsn, bundleVersion));
		provides.add(new Capability(P2Unit.BUNDLE, bsn, bundleVersion));
		for (Clause clause : Manifests.clauses(headers.get("Export-Package"))) {
			clause.names().forEach(name -> provides.add(new Capability(P2Unit.PACKAGE, name, version(versionText(clause)))));
		}
		for (Clause clause : Manifests.clauses(headers.get("Provide-Capability"))) {
			clause.names().forEach(namespace -> capabilityNames(namespace, clause)
					.forEach(name -> provides.add(new Capability(namespace, name, version("0.0.0")))));
		}
		if (!headers.containsKey("Bundle-SymbolicName")) {
			packages(file).forEach(name -> provides.add(new Capability(P2Unit.PACKAGE, name, bundleVersion)));
		}
		Manifests.names(headers.get("Fragment-Host"))
				.forEach(host -> provides.add(new Capability(FRAGMENT, name(host), bundleVersion)));
		List<Requirement> requires = new ArrayList<>();
		if (added.isByEclipse()) {
			requires.add(new Requirement(FRAGMENT, bsn, P2Unit.EACH, true));
		}
		require(P2Unit.BUNDLE, headers.get("Fragment-Host"), added, requires);
		require(P2Unit.BUNDLE, headers.get("Require-Bundle"), added, requires);
		require(P2Unit.PACKAGE, headers.get("Import-Package"), added, requires);
		for (Clause clause : requirements(headers.get("Require-Capability"), added)) {
			String filter = clause.attributes().getOrDefault("filter:", "");
			clause.names().forEach(namespace -> requires
					.add(new Requirement(namespace, capabilityName(namespace, filter), P2Unit.EACH, isOptional(clause))));
		}
		if (!added.isByEclipse()) { // Eclipse does not read this file
			try {
				requires.addAll(advice(file, "META-INF/p2.inf"));
			} catch (IOException e) {
				requires.add(new Requirement(P2Unit.NOT_KNOWN, "the content of `META-INF/p2.inf` in `" + bsn + "`", P2Unit.EACH, false));
			}
		}
		return new P2Unit(bsn, bundleVersion, "", true, provides, requires);
	}

	private static Set<String> packages(Path file) {
		try (JarFile jar = new JarFile(file.toFile())) {
			return jar.stream().map(ZipEntry::getName).filter(name -> name.contains("/"))
					.map(name -> name.substring(0, name.lastIndexOf('/')).replace('/', '.')).collect(Collectors.toSet());
		} catch (IOException e) {
			return Set.of(); // The check read this jar a moment ago, so it changed after that.
		}
	}

	/** Adds the bundles or packages that a header needs. */
	private static void require(String namespace, String header, Added added, List<Requirement> requires) {
		for (Clause clause : requirements(header, added)) {
			VersionRange range = namespace.equals(P2Unit.BUNDLE)
					? headerRange(clause.attributes().getOrDefault("bundle-version", "0.0.0"))
					: packageRange(clause);
			clause.names().forEach(name -> requires.add(new Requirement(namespace, name(name), range, isOptional(clause))));
		}
	}

	/** The name of Equinox does not depend on the way that a header names it. */
	private static String name(String bsn) {
		return bsn.equals("system.bundle") ? "org.eclipse.osgi" : bsn;
	}

	/** The parts of a header that add a bundle. For an optional part, p2 does this only if it is "greedy". */
	private static List<Clause> requirements(String header, Added added) {
		return Manifests.clauses(header).stream().filter(clause -> !isOptional(clause) || added == Added.BY_ECLIPSE_WITH_OPTIONAL
				|| "greedy".equals(clause.attributes().get("x-installation:"))).toList();
	}

	private static boolean isOptional(Clause clause) {
		return "optional".equals(clause.attributes().get("resolution:"));
	}

	/**
	 * What a requirement can have in its filter. The name of a capability is in the attribute with the name of its namespace,
	 * and the name of a service is in {@code objectClass}. The empty name is for a filter that the check does not understand.
	 */
	private static Set<String> capabilityNames(String namespace, Clause clause) {
		Set<String> names = new HashSet<>(Set.of(""));
		clause.attributes().forEach((key, value) -> {
			String attribute = key.replaceFirst(":.*", ""); // without its type, for example List<String>
			if (!key.endsWith(":") && (attribute.equals(namespace) || attribute.equals("objectClass"))) {
				names.add(value);
				names.addAll(List.of(value.split("\\s+"))); // the separators of a list are spaces
			}
		});
		return names;
	}

	/** Empty if each capability in the namespace can fit the filter. The check does not compare other attributes. */
	private static String capabilityName(String namespace, String filter) {
		List<String> names = Pattern.compile("(?<!!)\\((" + Pattern.quote(namespace) + "|objectClass)=([^()*]+)\\)").matcher(filter)
				.results().map(m -> m.group(2)).toList();
		return names.size() == 1 && !filter.contains("|") ? names.get(0) : "";
	}

	/** The version of a package. Old bundles use the second name. */
	private static String versionText(Clause clause) {
		return clause.attributes().getOrDefault("version", clause.attributes().getOrDefault("specification-version", "0.0.0"));
	}

	/** The versions of a package that a part of the header Import-Package accepts. */
	static VersionRange packageRange(Clause clause) {
		return headerRange(versionText(clause));
	}

	/** The comma of the range is a space, because Manifests removes the separators in a value with quotation marks. */
	private static VersionRange headerRange(String text) {
		return range(text.trim().replaceFirst("\\s+", ","));
	}

	private static VersionRange range(String text) {
		VersionRange range = VersionRange.parse(text);
		return range == null ? P2Unit.EACH : range;
	}

	private static OsgiVersion version(String text) {
		OsgiVersion version = OsgiVersion.parse(text);
		return version == null ? OsgiVersion.parse("0.0.0") : version;
	}
}
