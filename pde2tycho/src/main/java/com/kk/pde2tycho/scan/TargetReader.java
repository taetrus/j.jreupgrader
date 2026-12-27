package com.kk.pde2tycho.scan;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.w3c.dom.Element;

import com.kk.pde2tycho.xml.Xml;

/** Reads a PDE .target file. */
public final class TargetReader {

	/** Resolves "${name}" / "${name:arg}"; returns null for a variable it does not know. */
	@FunctionalInterface
	public interface Variables {
		String resolve(String name, String arg);
	}

	/**
	 * Verbatim Maven/InstallableUnit location elements, plus every jar and every unpacked bundle of
	 * Directory/Profile locations. {@code folders} has the folders of these locations. {@code implicit}
	 * has the names of the bundles that Eclipse adds to a launch. {@code selection} is null if the target uses all of its
	 * bundles.
	 */
	record Content(List<String> locations, List<Path> folders, List<Path> jars, List<Path> unpacked,
			List<String> implicit, List<Selected> selection) {

		boolean selects(TargetBundle bundle) {
			return selection == null || selection.stream().anyMatch(s -> s.id().equals(bundle.bsn())
					&& (s.version().isEmpty() || s.version().equals(bundle.version())));
		}
	}

	/** A bundle that a target file selects. The version can be empty. */
	record Selected(String id, String version) {
	}

	private static final Pattern VARIABLE = Pattern.compile("\\$\\{([^}:]+)(?::([^}]*))?}");

	private TargetReader() {
	}

	static Content read(Path targetFile, Variables vars, ScanLog log) throws IOException {
		Element root = Xml.parse(targetFile).getDocumentElement();
		List<String> locations = new ArrayList<>();
		List<Path> folders = new ArrayList<>();
		List<Path> jars = new ArrayList<>();
		List<Path> unpacked = new ArrayList<>();
		if (Xml.children(root, "locations").stream().allMatch(group -> Xml.children(group, "location").isEmpty())) {
			// e.g. a file from Eclipse 3.4, which has another format
			log.unread(Unread.Kind.TARGET_PLATFORM, "Target file " + targetFile + " has no locations");
		}
		for (Element group : Xml.children(root, "locations")) {
			for (Element location : Xml.children(group, "location")) {
				String type = location.getAttribute("type");
				switch (type) {
					case "Maven", "InstallableUnit" -> locations.add(Xml.toString(location));
					case "Directory" -> addDirectoryBundles(location.getAttribute("path"), vars, folders, jars, unpacked, log);
					case "Profile" -> {
						addDirectoryBundles(location.getAttribute("path"), vars, folders, jars, unpacked, log);
						log.warnings.add("Target location " + location.getAttribute("path") + " is a Profile: it pulls in a"
								+ " whole Eclipse installation (often hundreds of jars, all vendored when not on Maven"
								+ " Central). It is best replaced by a p2 site (InstallableUnit) location listing only"
								+ " the features you need");
					}
					default -> log.unread(Unread.Kind.TARGET_PLATFORM,
							"Target location type '" + type + "' is not supported",
							"; add its bundles to the generated target by hand");
				}
			}
		}
		List<String> implicit = Xml.children(root, "implicitDependencies").stream()
				.flatMap(e -> Xml.children(e, "plugin").stream()).map(e -> e.getAttribute("id")).toList();
		return new Content(locations, folders, jars, unpacked, implicit, selection(root, targetFile, log));
	}

	private static List<Selected> selection(Element root, Path targetFile, ScanLog log) {
		List<Element> selections = Stream.of("includeBundles", "optionalBundles")
				.flatMap(tag -> Xml.children(root, tag).stream()).toList();
		if (selections.isEmpty()) {
			return null;
		}
		if (selections.stream().anyMatch(e -> !Xml.children(e, "feature").isEmpty())) {
			log.unread(Unread.Kind.TARGET_PLATFORM,
					"Target file " + targetFile + " selects features, which are not read; all its bundles are used");
			return null;
		}
		return selections.stream().flatMap(e -> Xml.children(e, "plugin").stream())
				.map(e -> new Selected(e.getAttribute("id"), e.getAttribute("version"))).toList();
	}

	private static void addDirectoryBundles(String rawPath, Variables vars, List<Path> folders, List<Path> jars,
			List<Path> unpacked, ScanLog log) throws IOException {
		String path = substitute(rawPath, vars);
		if (path == null) {
			log.unread(Unread.Kind.TARGET_PLATFORM, "Target location " + rawPath + " uses a variable scan cannot resolve; skipped"
					+ " (for ${eclipse_home} pass --eclipse-home <Eclipse installation>)");
			return;
		}
		Path dir = Path.of(path);
		if (!Files.isDirectory(dir)) {
			log.unread(Unread.Kind.TARGET_PLATFORM, "Target location " + dir + " does not exist; skipped");
			return;
		}
		folders.add(dir);
		int before = jars.size() + unpacked.size();
		addBundles(dir, jars, unpacked, log.warnings);
		if (Files.isDirectory(dir.resolve("plugins"))) {
			addBundles(dir.resolve("plugins"), jars, unpacked, log.warnings);
		}
		if (jars.size() + unpacked.size() == before) {
			log.unread(Unread.Kind.TARGET_PLATFORM, "Target location " + dir + " has no bundles");
		}
	}

	private static void addBundles(Path dir, List<Path> jars, List<Path> unpacked, List<String> warnings)
			throws IOException {
		try (Stream<Path> entries = Files.list(dir)) {
			for (Path entry : (Iterable<Path>) entries.sorted()::iterator) {
				if (entry.getFileName().toString().endsWith(".jar") && Files.isRegularFile(entry)) {
					jars.add(entry);
				} else if (Files.isRegularFile(entry.resolve("META-INF/MANIFEST.MF"))) {
					unpacked.add(entry);
					warnings.add("Unpacked bundle directory " + entry
							+ " is not migrated; jar it and put it in the generated target's vendor/plugins");
				}
			}
		}
	}

	static String substitute(String raw, Variables vars) {
		Matcher m = VARIABLE.matcher(raw);
		StringBuilder out = new StringBuilder();
		while (m.find()) {
			String value = vars.resolve(m.group(1), m.group(2));
			if (value == null) {
				return null;
			}
			m.appendReplacement(out, Matcher.quoteReplacement(value));
		}
		m.appendTail(out);
		return out.toString();
	}
}
