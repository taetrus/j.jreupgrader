package com.kk.pde2tycho.scan;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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

	/** The name in the .project file of Eclipse, or the name of the folder. Null for the root of a drive. */
	public static String name(Path dir) {
		try {
			List<Element> names = Xml.children(Xml.parse(dir.resolve(".project")).getDocumentElement(), "name");
			if (!names.isEmpty() && !names.get(0).getTextContent().isBlank()) {
				return names.get(0).getTextContent().trim();
			}
		} catch (IOException e) {
			// The project is not from Eclipse, or the scan reports that the file is damaged.
		}
		return dir.getFileName() == null ? null : dir.getFileName().toString();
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

	/** The build.properties file of PDE, or no properties if the project does not have the file. */
	public static Properties buildProperties(Path project) throws IOException {
		Path file = project.resolve("build.properties");
		Properties properties = new Properties();
		if (Files.isRegularFile(file)) {
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.ISO_8859_1)) {
				properties.load(reader);
			}
		}
		return properties;
	}

	/** The folders where Eclipse puts the compiled classes and copies of the other source files. */
	public static List<Path> outputFolders(Path project) throws IOException {
		List<Path> folders = new ArrayList<>();
		for (Element entry : classpath(project)) {
			if (entry.getAttribute("kind").equals("output")) {
				folders.add(project.resolve(entry.getAttribute("path")));
			} else if (!entry.getAttribute("output").isEmpty()) {
				folders.add(project.resolve(entry.getAttribute("output")));
			}
		}
		return folders.stream().distinct().toList();
	}

	/** The source folders of a project, each with its output folder. */
	public static Map<Path, Path> sourceFolders(Path project) throws IOException {
		List<Element> entries = classpath(project);
		String common = entries.stream().filter(e -> e.getAttribute("kind").equals("output")).findFirst()
				.map(e -> e.getAttribute("path")).orElse("bin");
		Map<Path, Path> folders = new LinkedHashMap<>();
		for (Element entry : entries) {
			// A path that starts with a slash is another project.
			if (entry.getAttribute("kind").equals("src") && !entry.getAttribute("path").startsWith("/")) {
				String own = entry.getAttribute("output");
				folders.put(project.resolve(entry.getAttribute("path")), project.resolve(own.isEmpty() ? common : own));
			}
		}
		return folders;
	}

	private static List<Element> classpath(Path project) throws IOException {
		Path file = project.resolve(".classpath");
		return Files.isRegularFile(file) ? Xml.children(Xml.parse(file).getDocumentElement(), "classpathentry") : List.of();
	}

	/** Tests under the production source root get compiled into the bundle by Tycho. */
	private static void checkNestedTests(String name, Path dir, List<String> warnings) throws IOException {
		String sources = buildProperties(dir).getProperty("source..");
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
