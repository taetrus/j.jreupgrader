package com.kk.jreupgrader.check;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import com.kk.pde2tycho.scan.Manifests;
import com.kk.pde2tycho.scan.ProjectReader;

/** Reads the compiled classes of one bundle, also those in the jars inside it. */
final class BundleClasses {

	private static final int JAVA = 21;
	private static final Pattern VERSION_FOLDER = Pattern.compile("META-INF/versions/(\\d{1,4})/(.+)");

	/** The start of the last part of a jar. Java reads a jar without it, but can miss files. */
	private static final String END_OF_JAR = "PK\u0005\u0006";

	/** The start of the message in a method that Eclipse compiled with errors. */
	static final String COMPILE_ERROR = "Unresolved compilation problem";

	/** The classes by place and name. A place is the path of a jar in the bundle, or empty for the bundle itself. */
	final Map<String, Map<String, ClassFile>> places = new TreeMap<>();

	/** The files that could not be read, with the reason. */
	final List<String> unreadable = new ArrayList<>();

	/** The folders with Java source files that nobody compiled. The folder of the project itself is empty. */
	final List<String> notCompiled = new ArrayList<>();

	/** The classes of a project that Eclipse compiled with errors. A method with errors has no code of the source file. */
	final List<String> withErrors = new ArrayList<>();

	private final List<String> classPath;

	/** A folder can be the output of the compiler and also a part of the class path. */
	private final Set<Path> readFolders = new HashSet<>();

	private BundleClasses(Map<String, String> headers) {
		List<String> entries = Manifests.names(headers.get("Bundle-ClassPath"));
		classPath = entries.isEmpty() ? List.of(".")
				: entries.stream().map(e -> e.equals(".") ? e : e.replaceAll("^(\\./|/)|/$", "")).toList();
	}

	/** Reads a jar or an unpacked bundle. */
	static BundleClasses ofTargetBundle(Path file, Map<String, String> headers) {
		BundleClasses out = new BundleClasses(headers);
		out.add(file, "");
		return out;
	}

	/**
	 * Reads what an export puts into the bundle: the output of the compiler, and the jars of the project. {@code tycho} is
	 * true if Tycho builds the application.
	 */
	static BundleClasses ofProject(Path project, Map<String, String> headers, boolean tycho) {
		BundleClasses out = new BundleClasses(headers);
		out.addCompilerOutput(project, tycho);
		out.places.getOrDefault("", Map.of()).values().stream().filter(BundleClasses::hasErrors)
				.forEach(type -> out.withErrors.add(type.name().replace('/', '.')));
		for (String entry : out.classPath) {
			try {
				if (!entry.equals(".") && !out.isBuiltFromSource(project, entry)) {
					out.add(project.resolve(entry), entry);
				}
			} catch (IOException | RuntimeException e) {
				out.unreadable(entry, e);
			}
		}
		try {
			for (String jar : includedJars(project)) {
				if (!out.classPath.contains(jar) && !out.isBuiltFromSource(project, jar)) {
					out.add(project.resolve(jar), jar);
				}
			}
		} catch (IOException | RuntimeException e) {
			out.unreadable("the jars in bin.includes", e);
		}
		return out;
	}

	/** The compiler of Eclipse puts {@code throw new Error("Unresolved compilation problem...")} in place of the code. */
	private static boolean hasErrors(ClassFile type) {
		return type.members().contains("java/lang/Error.<init>(Ljava/lang/String;)V")
				&& type.strings().stream().anyMatch(text -> text.startsWith(COMPILE_ERROR));
	}

	/** True if Equinox loads classes from this place. A bundle can also have jars for other uses. */
	boolean isOnClassPath(String place) {
		return place.isEmpty() ? classPath.contains(".") || classPath.stream().anyMatch(e -> !e.endsWith(".jar"))
				: classPath.contains(place);
	}

	/** A project can have output of Eclipse and of Maven. The one that does not build the application can be old. */
	private void addCompilerOutput(Path project, boolean tycho) {
		if (tycho) {
			addMavenOutput(project);
		}
		if (places.isEmpty()) {
			notCompiled.clear();
			addEclipseOutput(project);
		}
		if (places.isEmpty() && !tycho) {
			addMavenOutput(project);
		}
		if (places.isEmpty() && unreadable.isEmpty() && contains(project, ".java")) {
			notCompiled.clear();
			notCompiled.add("");
		}
	}

	private void addEclipseOutput(Path project) {
		try {
			Map<Path, Path> sources = ProjectReader.sourceFolders(project);
			Set<Path> exported = exportedSources(project);
			if (!Collections.disjoint(sources.keySet(), exported)) {
				sources.keySet().retainAll(exported);
			}
			Collection<Path> outputs = sources.isEmpty() ? ProjectReader.outputFolders(project) : sources.values();
			outputs.stream().distinct().filter(Files::isDirectory).forEach(f -> add(f, ""));
			if (!places.isEmpty()) {
				sources.forEach((source, output) -> {
					if (contains(source, ".java") && !contains(output, ".class")) {
						notCompiled.add(project.relativize(source).toString());
					}
				});
			}
		} catch (IOException | RuntimeException e) {
			unreadable(".classpath", e);
		}
	}

	/** Tycho compiles the source of the bundle itself to target/classes, and the source of app.jar to target/app.jar-classes. */
	private void addMavenOutput(Path project) {
		Map<String, List<Path>> sources = new TreeMap<>(sourcesByEntry(project));
		sources.putIfAbsent(".", List.of());
		sources.forEach((entry, folders) -> {
			Path output = project.resolve("target").resolve(entry.equals(".") ? "classes" : entry + "-classes");
			if (Files.isDirectory(output)) {
				add(output, "");
			}
			if (!contains(output, ".class")) {
				folders.stream().filter(folder -> contains(folder, ".java"))
						.forEach(folder -> notCompiled.add(project.relativize(folder).toString()));
			}
		});
	}

	/** The source folders that build.properties names. Other source folders are for example for tests. */
	static Set<Path> exportedSources(Path project) {
		return sourcesByEntry(project).values().stream().flatMap(List::stream).collect(Collectors.toSet());
	}

	/** The source folders for each entry on the class path of the bundle, for example "." or "app.jar". */
	private static Map<String, List<Path>> sourcesByEntry(Path project) {
		try {
			Properties build = ProjectReader.buildProperties(project);
			return build.stringPropertyNames().stream().filter(name -> name.startsWith("source."))
					.collect(Collectors.toMap(name -> name.substring("source.".length()), name -> Stream
							.of(build.getProperty(name).split(",")).map(f -> project.resolve(f.trim())).toList()));
		} catch (IOException | RuntimeException e) {
			return Map.of(); // the scanner reports a damaged file
		}
	}

	private static boolean contains(Path folder, String extension) {
		try (Stream<Path> files = Files.walk(folder.toRealPath())) {
			return files.anyMatch(f -> f.toString().endsWith(extension));
		} catch (IOException | UncheckedIOException e) {
			return false; // the folder does not exist, or the scanner reports that it cannot read it
		}
	}

	/**
	 * The compiler writes the classes of such a jar to an output folder. The jar exists only after an export or a build with
	 * Tycho, and then has the same classes.
	 */
	private boolean isBuiltFromSource(Path project, String entry) throws IOException {
		return (!Files.exists(project.resolve(entry)) || places.containsKey(""))
				&& ProjectReader.buildProperties(project).containsKey("source." + entry);
	}

	/** The jars that an export puts into the bundle. */
	private static List<String> includedJars(Path project) throws IOException {
		Properties build = ProjectReader.buildProperties(project);
		String included = build.getProperty("bin.includes", "");
		String excluded = build.getProperty("bin.excludes", "");
		if (included.isEmpty()) {
			return List.of();
		}
		try (Stream<Path> files = Files.walk(project)) {
			return files.filter(f -> f.toString().endsWith(".jar") && Files.isRegularFile(f))
					.map(f -> project.relativize(f).toString().replace('\\', '/'))
					.filter(jar -> matches(included, jar) && !matches(excluded, jar)).toList();
		}
	}

	/** The patterns are those of Ant: a/ is all of the folder, and **&#47; is any number of folders, also none. */
	private static boolean matches(String patterns, String file) {
		return Stream.of(patterns.split(",")).map(String::trim).filter(p -> !p.isEmpty())
				.map(p -> p.endsWith("/") ? p + "**" : p).anyMatch(p -> FileSystems.getDefault()
						.getPathMatcher("glob:" + p.replace("**/", "{,**/}")).matches(Path.of(file)));
	}

	private void add(Path file, String place) {
		try {
			add(Files.isDirectory(file) ? readFolder(file, place) : readJar(Files.readAllBytes(file), place), place);
		} catch (IOException | RuntimeException e) {
			unreadable(place.isEmpty() ? file.toString() : place, e);
		}
	}

	private Map<String, byte[]> readFolder(Path link, String place) throws IOException {
		Path folder = link.toRealPath(); // an output folder can be a symbolic link
		if (!readFolders.add(folder)) {
			return Map.of();
		}
		List<Path> files;
		try (Stream<Path> all = Files.walk(folder)) {
			files = all.filter(Files::isRegularFile).toList();
		}
		Map<String, byte[]> entries = new TreeMap<>();
		for (Path file : files) {
			String name = folder.relativize(file).toString().replace('\\', '/');
			if (isNeeded(name, place)) {
				try {
					entries.put(name, Files.readAllBytes(file));
				} catch (IOException e) {
					unreadable(path(place, name), e);
				}
			}
		}
		return entries;
	}

	private Map<String, byte[]> readJar(byte[] jar, String place) throws IOException {
		Map<String, byte[]> entries = new TreeMap<>();
		ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar));
		ZipEntry entry = zip.getNextEntry();
		if (entry == null) {
			throw new IOException("not a jar, or an empty jar");
		}
		for (; entry != null; entry = zip.getNextEntry()) {
			if (isNeeded(entry.getName(), place)) {
				entries.put(entry.getName(), zip.readAllBytes());
			}
		}
		if (!new String(jar, StandardCharsets.ISO_8859_1).contains(END_OF_JAR)) {
			throw new EOFException();
		}
		return entries;
	}

	private boolean isNeeded(String name, String place) {
		return isClass(name) || name.equals(JarFile.MANIFEST_NAME) || isJar(name, place);
	}

	private static boolean isClass(String name) {
		return name.endsWith(".class") && !name.endsWith("module-info.class");
	}

	/** A jar on the class path of the bundle can have another extension. */
	private boolean isJar(String name, String place) {
		return name.endsWith(".jar") || place.isEmpty() && classPath.contains(name);
	}

	private void add(Map<String, byte[]> entries, String place) {
		for (String name : classesForJava21(entries, place)) {
			try {
				ClassFile type = ClassFile.read(entries.get(name));
				places.computeIfAbsent(place, p -> new TreeMap<>()).put(type.name(), type);
			} catch (IOException e) {
				unreadable(path(place, name), e);
			}
		}
		entries.forEach((name, bytes) -> {
			if (isJar(name, place)) {
				String jar = path(place, name);
				try {
					add(readJar(bytes, jar), jar);
				} catch (IOException | RuntimeException e) {
					unreadable(jar, e);
				}
			}
		});
	}

	/** A multi-release jar can have several files for one class. Java uses the one with the highest version. */
	private Iterable<String> classesForJava21(Map<String, byte[]> entries, String place) {
		boolean multiRelease = false;
		try {
			byte[] manifest = entries.get(JarFile.MANIFEST_NAME);
			multiRelease = manifest != null && "true".equalsIgnoreCase(Manifests.parse(manifest).get("Multi-Release"));
		} catch (IOException e) {
			unreadable(path(place, JarFile.MANIFEST_NAME), e);
		}
		Map<String, String> chosen = new TreeMap<>();
		Map<String, Integer> versions = new HashMap<>();
		for (String name : entries.keySet()) {
			if (!isClass(name)) {
				continue;
			}
			Matcher folder = VERSION_FOLDER.matcher(name);
			boolean versioned = folder.matches();
			int version = versioned ? Integer.parseInt(folder.group(1)) : 0;
			String path = versioned ? folder.group(2) : name;
			if ((!versioned || multiRelease && version <= JAVA) && version >= versions.getOrDefault(path, 0)) {
				versions.put(path, version);
				chosen.put(path, name);
			}
		}
		return chosen.values();
	}

	private static String path(String place, String name) {
		return place.isEmpty() ? name : place + "/" + name;
	}

	private void unreadable(String what, Exception e) {
		unreadable.add(what + " (" + reason(e) + ")");
	}

	static String reason(Exception e) {
		return switch (e) {
			case NoSuchFileException missing -> "the file does not exist";
			case FileSystemException other -> other.getClass().getSimpleName(); // its message is only the path
			case EOFException end -> "the file is not complete";
			default -> e.getMessage() == null ? e.toString() : e.getMessage();
		};
	}
}
