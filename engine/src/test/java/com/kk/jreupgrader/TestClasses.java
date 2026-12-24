package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarOutputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;

import javax.tools.ToolProvider;

import com.kk.pde2tycho.scan.TestWorkspace;

/** Compiles small classes for Java 8, and puts them into jars. */
final class TestClasses {

	private static final Pattern TYPE = Pattern.compile("package ([\\w.]+);.*?(?:class|interface) (\\w+)", Pattern.DOTALL);

	private TestClasses() {
	}

	/** Compiles the sources to the folder {@code out}. Returns {@code out}. */
	static Path compile(Path out, String... sources) throws IOException {
		return compile(out, "8", List.of(), sources);
	}

	/**
	 * Compiles the sources to the folder {@code out}. The {@code stubs} are sources of classes that the compiler needs,
	 * but that do not go to the folder. JDK 21 hides the internal classes of Java 8, so a test gives stubs for them.
	 */
	static Path compile(Path out, String release, List<String> stubs, String... sources) throws IOException {
		return compile(out, List.of("--release", release), stubs, sources);
	}

	static Path compile(Path out, List<String> options, List<String> stubs, String... sources) throws IOException {
		Path work = Files.createTempDirectory(Files.createDirectories(out.toAbsolutePath().getParent()), "javac");
		Path stubClasses = Files.createDirectories(work.resolve("stubs"));
		if (!stubs.isEmpty()) {
			javac(stubClasses, options, stubClasses, write(work.resolve("a"), stubs));
		}
		javac(Files.createDirectories(out), options, stubClasses, write(work.resolve("b"), List.of(sources)));
		delete(work);
		return out;
	}

	private static List<String> write(Path folder, List<String> sources) throws IOException {
		List<String> files = new ArrayList<>();
		for (String source : sources) {
			Matcher type = TYPE.matcher(source);
			type.find();
			Path file = folder.resolve(type.group(1).replace('.', '/')).resolve(type.group(2) + ".java");
			TestWorkspace.write(file, source);
			files.add(file.toString());
		}
		return files;
	}

	private static void javac(Path out, List<String> options, Path classPath, List<String> files) {
		List<String> args = new ArrayList<>(options);
		args.addAll(List.of("-nowarn", "-Xlint:-options", "-proc:none", "-cp", classPath.toString(), "-d", out.toString()));
		args.addAll(files);
		ByteArrayOutputStream messages = new ByteArrayOutputStream();
		int exit = ToolProvider.getSystemJavaCompiler().run(null, messages, messages, args.toArray(String[]::new));
		assertEquals(0, exit, messages.toString());
	}

	/** Puts a folder into a jar. */
	static Path jar(Path jar, Path folder) throws IOException {
		Files.createDirectories(jar.getParent());
		try (OutputStream out = Files.newOutputStream(jar); JarOutputStream zip = new JarOutputStream(out);
				Stream<Path> files = Files.walk(folder)) {
			for (Path file : (Iterable<Path>) files.filter(Files::isRegularFile).sorted()::iterator) {
				zip.putNextEntry(new ZipEntry(folder.relativize(file).toString().replace('\\', '/')));
				zip.write(Files.readAllBytes(file));
				zip.closeEntry();
			}
		}
		return jar;
	}

	static void delete(Path folder) throws IOException {
		try (Stream<Path> files = Files.walk(folder)) {
			for (Path file : files.sorted((a, b) -> b.compareTo(a)).toList()) {
				Files.delete(file);
			}
		}
	}
}
