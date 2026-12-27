package com.kk.jreupgrader.check;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import com.kk.pde2tycho.model.Project;
import com.kk.pde2tycho.scan.ProjectReader;

/** Finds Java source files that a build with Java 21 can read incorrectly. Only their encoding matters here. */
final class SourceCheck {

	private final List<TychoBuild> builds;
	private final List<Finding> findings;

	/** The projects that have text outside ASCII and no explicit encoding for it. */
	private final List<Use> withoutEncoding = new ArrayList<>();

	private SourceCheck(List<TychoBuild> builds, List<Finding> findings) {
		this.builds = builds;
		this.findings = findings;
	}

	/** {@code builds} is empty for a PDE application. */
	static void run(List<Project> projects, List<TychoBuild> builds, List<Finding> findings) {
		SourceCheck check = new SourceCheck(builds, findings);
		projects.forEach(check::search);
		int count = check.withoutEncoding.size();
		if (count > 0) {
			findings.add(new Finding(FindingType.SOURCE_ENCODING_NOT_SET, (count == 1 ? "1 project has" : count + " projects have")
					+ " Java source files with text outside ASCII, but no explicit encoding. If a build gives no encoding, Java 21"
					+ " reads the files as UTF-8, and Java 8 uses the encoding of the system.", check.withoutEncoding));
		}
	}

	private void search(Project project) {
		Path folder = Path.of(project.path());
		Map<String, List<Use>> notUtf8 = new TreeMap<>(); // by encoding, which is empty if there is none
		boolean encodingMissing = false;
		try {
			UnaryOperator<String> encodings = encodings(folder);
			for (String file : javaFiles(folder)) {
				byte[] text;
				try {
					text = Files.readAllBytes(folder.resolve(file));
				} catch (IOException e) {
					unreadable(project, "cannot read " + file, e);
					continue;
				}
				if (isAscii(text)) {
					continue;
				}
				String encoding = encodings.apply(file);
				encodingMissing |= encoding == null;
				if (!isUtf8(text)) {
					notUtf8.computeIfAbsent(encoding == null ? "" : encoding, e -> new ArrayList<>())
							.add(new Use(file, List.of()));
				}
			}
		} catch (IOException | RuntimeException e) {
			unreadable(project, "cannot search the Java source files", e);
		}
		if (encodingMissing) {
			withoutEncoding.add(new Use(project.name(), List.of()));
		}
		notUtf8.forEach((encoding, files) -> findings.add(new Finding(
				encoding.isEmpty() ? FindingType.SOURCE_NEEDS_ENCODING : FindingType.SOURCE_NOT_UTF8,
				"Project `" + project.name() + "` has " + (files.size() == 1 ? "1 Java source file that is"
						: files.size() + " Java source files that are") + " not valid UTF-8" + explain(encoding, files.size() == 1)
						+ " Folder: " + folder,
				files)));
	}

	private void unreadable(Project project, String problem, Exception e) {
		findings.add(new Finding(FindingType.UNREADABLE_PROJECT,
				"Project `" + project.name() + "`: " + problem + " (" + BundleClasses.reason(e) + ")."));
	}

	private static String explain(String encoding, boolean one) {
		String files = one ? "it" : "them";
		if (encoding.isEmpty()) {
			return ", and no explicit encoding for " + files + ". A build with Java 21 can stop there. It can also complete and put"
					+ " U+FFFD in place of characters. The damage is then in the compiled classes, so no start option can"
					+ " correct it. Set the encoding of the source files in the project.";
		}
		// With another encoding, the files can be correct.
		return ". The explicit encoding for " + files + " is `" + encoding + "`." + (!encoding.matches("(?i)utf-?8") ? ""
				: " The current build probably has the damage already: U+FFFD in place of characters in the compiled classes."
						+ " The upgrade does not change " + (one ? "this file." : "these files."));
	}

	/** The files in all source folders, also those for tests. The paths start at the project and have the separator "/". */
	private static Set<String> javaFiles(Path project) throws IOException {
		Set<Path> folders = new LinkedHashSet<>(ProjectReader.sourceFolders(project).keySet());
		folders.addAll(BundleClasses.exportedSources(project));
		folders.addAll(List.of(project.resolve("src/main/java"), project.resolve("src/test/java"))); // of Maven
		Set<String> found = new TreeSet<>();
		for (Path folder : folders) {
			if (!Files.isDirectory(folder)) {
				continue; // a linked folder of Eclipse, which the report has as not read, or a folder that nobody made
			}
			Path real = folder.toRealPath(); // the folder can be a symbolic link
			try (Stream<Path> files = Files.walk(real)) {
				files.filter(f -> f.toString().endsWith(".java") && Files.isRegularFile(f))
						.map(f -> project.relativize(folder.resolve(real.relativize(f)).normalize()).toString().replace('\\', '/'))
						.forEach(found::add);
			} catch (UncheckedIOException e) {
				throw e.getCause();
			}
		}
		return found;
	}

	/** Gives the explicit encoding of a source file, or null. A build with Maven does not read the settings of Eclipse. */
	private UnaryOperator<String> encodings(Path project) throws IOException {
		if (!builds.isEmpty()) {
			Path real = project.toRealPath();
			String encoding = null;
			for (TychoBuild build : builds) {
				encoding = encoding == null ? build.sourceEncoding(real) : encoding;
			}
			String ofModule = encoding;
			return file -> ofModule;
		}
		Properties eclipse = new Properties();
		Path settings = project.resolve(".settings/org.eclipse.core.resources.prefs");
		if (Files.isRegularFile(settings)) {
			try (InputStream in = Files.newInputStream(settings)) {
				eclipse.load(in);
			}
		}
		String ofExport = encodingOfExport(project);
		return file -> {
			for (String path = "/" + file; !path.isEmpty(); path = path.substring(0, path.lastIndexOf('/'))) {
				if (eclipse.containsKey("encoding/" + path)) {
					return eclipse.getProperty("encoding/" + path);
				}
			}
			return eclipse.getProperty("encoding/<project>", ofExport);
		};
	}

	/**
	 * The encoding that build.properties gives for the compiler in an export with PDE, or null. The classes of PDE read this
	 * property. Such an export is not tested.
	 */
	private static String encodingOfExport(Path project) {
		try {
			Properties build = ProjectReader.buildProperties(project);
			return build.stringPropertyNames().stream().filter(name -> name.startsWith("javacDefaultEncoding.")).sorted()
					.findFirst().map(build::getProperty).orElse(null);
		} catch (IOException | RuntimeException e) {
			return null; // the scanner reports a damaged file
		}
	}

	private static boolean isAscii(byte[] text) {
		for (byte b : text) {
			if (b < 0) {
				return false;
			}
		}
		return true;
	}

	private static boolean isUtf8(byte[] text) {
		try {
			StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(text));
			return true;
		} catch (CharacterCodingException e) {
			return false;
		}
	}
}
