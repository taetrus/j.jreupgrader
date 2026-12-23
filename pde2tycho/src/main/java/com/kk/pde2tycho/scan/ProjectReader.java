package com.kk.pde2tycho.scan;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.w3c.dom.Element;

import com.kk.pde2tycho.model.Kind;
import com.kk.pde2tycho.model.Project;
import com.kk.pde2tycho.xml.Xml;

/** Classifies one project directory by its files. */
public final class ProjectReader {

	private static final String MANIFEST = "META-INF/MANIFEST.MF";

	/** For example osgi.ee;filter:="(&(osgi.ee=JavaSE)(version=1.8))" */
	private static final Pattern EE_CAPABILITY = Pattern.compile("\\(osgi\\.ee=([^)]+)\\)\\s*\\(version>?=([^)]+)\\)");

	private ProjectReader() {
	}

	/** Problems that do not block migration are added to the log. */
	static Project read(String name, Path dir, ScanLog log) throws IOException {
		Path feature = dir.resolve("feature.xml");
		if (Files.isRegularFile(feature)) {
			Element root = Xml.parse(feature).getDocumentElement();
			List<String> plugins = new ArrayList<>();
			for (Element plugin : Xml.children(root, "plugin")) {
				plugins.add(plugin.getAttribute("id"));
			}
			return new Project(name, Kind.FEATURE, dir.toString(), root.getAttribute("id"),
					root.getAttribute("version"), null, plugins, true);
		}
		boolean plugin = readDescription(name, dir, log);
		Path manifest = dir.resolve(MANIFEST);
		if (Files.isRegularFile(manifest)) {
			Map<String, String> headers = Manifests.ofFile(manifest);
			String bsn = Manifests.clause(headers.get("Bundle-SymbolicName"));
			if (bsn != null) {
				try {
					checkNestedTests(name, dir, log.warnings);
				} catch (IOException | RuntimeException e) {
					// The check only adds a hint. A Windows path with a backslash can break build.properties.
					log.unread(Unread.Kind.PROJECT, "Project " + name + ": cannot read "
							+ dir.resolve("build.properties") + " (" + ScanLog.reason(e) + ")");
				}
				Kind kind = headers.get("Fragment-Host") != null ? Kind.FRAGMENT : Kind.PLUGIN;
				String version = headers.get("Bundle-Version");
				return new Project(name, kind, dir.toString(), bsn, version == null ? "0.0.0" : version.trim(),
						Manifests.clause(headers.get("Bundle-RequiredExecutionEnvironment")), List.of(), true);
			}
			log.unread(Unread.Kind.PROJECT, "Project " + name + " is not read as a bundle: " + manifest
					+ " has no Bundle-SymbolicName");
		} else if (plugin) {
			log.unread(Unread.Kind.PROJECT, "Plug-in project " + name + " is not read as a bundle: " + manifest
					+ " does not exist");
		}
		Kind kind;
		try (Stream<Path> files = Files.list(dir)) {
			kind = files.anyMatch(p -> p.getFileName().toString().endsWith(".target")) ? Kind.TARGET : Kind.OTHER;
		}
		return new Project(name, kind, dir.toString(), null, null, null, List.of(), false);
	}

	/** Returns true for a project with the plug-in nature of PDE. */
	private static boolean readDescription(String name, Path dir, ScanLog log) {
		Path file = dir.resolve(".project");
		if (!Files.isRegularFile(file)) {
			return false;
		}
		try {
			Element root = Xml.parse(file).getDocumentElement();
			List<String> links = Xml.children(root, "linkedResources").stream()
					.flatMap(e -> Xml.children(e, "link").stream()).flatMap(e -> Xml.children(e, "name").stream())
					.map(e -> e.getTextContent().trim()).toList();
			if (!links.isEmpty()) {
				log.unread(Unread.Kind.PROJECT, "Project " + name + " has linked folders or files, which are not read: "
						+ String.join(", ", links));
			}
			return Xml.children(root, "natures").stream().flatMap(e -> Xml.children(e, "nature").stream())
					.anyMatch(e -> e.getTextContent().trim().equals("org.eclipse.pde.PluginNature"));
		} catch (IOException e) {
			log.unread(Unread.Kind.PROJECT, "Project " + name + ": " + ScanLog.reason(e));
			return false;
		}
	}

	/** All execution environments that a bundle declares, in one of the two forms of OSGi. */
	static List<String> executionEnvironments(Path dir) throws IOException {
		Map<String, String> headers = Manifests.ofFile(dir.resolve(MANIFEST));
		String environments = headers.get("Bundle-RequiredExecutionEnvironment");
		if (environments != null) {
			return Stream.of(environments.split(",")).map(String::trim).filter(e -> !e.isEmpty()).toList();
		}
		return EE_CAPABILITY.matcher(headers.getOrDefault("Require-Capability", "")).results()
				.map(m -> m.group(1) + "-" + m.group(2)).toList();
	}

	/** Tests under the production source root get compiled into the bundle by Tycho. */
	private static void checkNestedTests(String name, Path dir, List<String> warnings) throws IOException {
		Path buildProperties = dir.resolve("build.properties");
		if (!Files.isRegularFile(buildProperties)) {
			return;
		}
		Properties properties = new Properties();
		try (Reader reader = Files.newBufferedReader(buildProperties, StandardCharsets.ISO_8859_1)) {
			properties.load(reader);
		}
		String sources = properties.getProperty("source..");
		if (sources == null) {
			return;
		}
		for (String folder : sources.split(",")) {
			if (Files.isDirectory(dir.resolve(folder.trim()).resolve("test"))) {
				warnings.add("Project " + name + ": a test/ folder is nested under source folder " + folder.trim()
						+ "; Tycho compiles it into the bundle. Move the tests to src_test/"
						+ " (see docs/adding-tests-to-a-tycho-project.md)");
			}
		}
	}
}
