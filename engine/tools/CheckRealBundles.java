import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.invoke.MethodType;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Runs the readiness check on real bundles, to find false alarms and failures that small test bundles do not show. This
 * tool is not a part of the build. Build the engine first, and start the tool from the root folder with JDK 21:
 *
 * <pre>
 * java engine/tools/CheckRealBundles.java [&lt;folder&gt;...] [--works &lt;folder&gt;...]
 * </pre>
 *
 * A folder is an Eclipse workspace, the root folder of a Tycho application, or a folder with bundles, for example an
 * Eclipse installation. The folders after --works have applications that already work on Java 21, so a blocker there is a
 * false alarm.
 *
 * <p>The tool also compares the list of APIs with the JDK that runs it, and runs the check on damaged files. The reports
 * are in engine/target/real-bundles. The exit code is 1 if there is a false alarm, a wrong entry in the list, a check
 * that did not complete, or a changed file.
 */
public class CheckRealBundles {

	private static final Path JAR = Path.of("engine/target/jreupgrader.jar");
	private static final Path LIST = Path.of("engine/src/main/resources/com/kk/jreupgrader/check/java-21-apis.txt");
	private static final Path OUT = Path.of("engine/target/real-bundles");
	private static final String METADATA = ".metadata/.plugins/";

	/** The problems are empty if all is correct. */
	record Result(String text, List<String> problems) {
	}

	public static void main(String[] args) throws Exception {
		if (Runtime.version().feature() != 21 || !Files.isRegularFile(JAR)) {
			System.err.println("Use JDK 21, start in the root folder, and build " + JAR + " first.");
			System.exit(2);
		}
		List<Callable<Result>> checks = new ArrayList<>(List.of(CheckRealBundles::list, CheckRealBundles::damagedFiles));
		boolean works = false;
		for (String arg : args) {
			if (arg.equals("--works")) {
				works = true;
				continue;
			}
			Path folder = Path.of(arg).toRealPath();
			Path out = OUT.resolve(checks.size() + "-" + folder.getFileName());
			boolean mustWork = works;
			checks.add(() -> realBundles(folder, out, mustWork));
		}

		boolean failed = false;
		try (ExecutorService threads = Executors.newFixedThreadPool(4)) {
			for (Future<Result> check : threads.invokeAll(checks)) {
				Result result = check.get();
				System.out.println(result.text);
				result.problems.forEach(problem -> System.out.println("  PROBLEM: " + problem));
				failed |= !result.problems.isEmpty();
			}
		}
		System.exit(failed ? 1 : 0);
	}

	private static Result realBundles(Path folder, Path out, boolean works) throws Exception {
		Map<Path, String> before = snapshot(folder);
		Path application = folder;
		if (!Files.isDirectory(folder.resolve(".metadata")) && !Files.isRegularFile(folder.resolve("pom.xml"))) {
			application = out.resolve("ws");
			targetPlatform(application, folder);
		}
		List<String> problems = new ArrayList<>();
		String summary = check(application, out, problems);
		if (!snapshot(folder).equals(before)) {
			problems.add("Files changed during the check.");
		}
		if (works && !summary.contains("Findings: 0 block(s)")) {
			problems.add("It works on Java 21, so each blocker is a false alarm. See " + out.resolve("readiness-report.md"));
		}
		return new Result(folder + ": " + summary, problems);
	}

	/** Runs the command and returns its summary. */
	private static String check(Path application, Path out, List<String> problems) throws Exception {
		Files.createDirectories(out);
		Path log = out.resolve("log.txt");
		Process process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-jar",
				JAR.toString(), "check", application.toString(), "-o", out.toString()).redirectErrorStream(true)
						.redirectOutput(log.toFile()).start();
		if (!process.waitFor(2, TimeUnit.MINUTES)) {
			process.destroyForcibly().waitFor();
			problems.add("The check did not complete in 2 minutes.");
		} else if (process.exitValue() != 0) {
			problems.add("The exit code is " + process.exitValue() + ". See " + log);
		}
		return Files.readAllLines(log).stream().filter(l -> l.contains("Findings:")).findFirst().orElse("no summary");
	}

	/** Each file with its size and the time of its last change. */
	private static Map<Path, String> snapshot(Path folder) throws IOException {
		Map<Path, String> files = new TreeMap<>();
		try (Stream<Path> all = Files.walk(folder)) {
			for (Path file : (Iterable<Path>) all.filter(Files::isRegularFile)::iterator) {
				files.put(file, Files.size(file) + " " + Files.getLastModifiedTime(file));
			}
		}
		return files;
	}

	/** Makes a workspace that has only a target platform with the bundles of a folder. */
	private static void targetPlatform(Path workspace, Path bundles) throws IOException {
		String path = bundles.toString().replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;");
		write(workspace.resolve("real.target/t.target"), "<target name=\"t\"><locations><location path=\"" + path
				+ "\" type=\"Directory\"/></locations></target>");
		Files.createDirectories(workspace.resolve(METADATA + "org.eclipse.core.resources/.projects/real.target"));
		write(workspace.resolve(METADATA + "org.eclipse.core.runtime/.settings/org.eclipse.pde.core.prefs"),
				"eclipse.preferences.version=1\nworkspace_target_handle=resource:/real.target/t.target\n");
	}

	/** The check must complete, however the classes and jars are damaged. */
	private static Result damagedFiles() throws Exception {
		Random random = new Random(21); // the same files in each run
		List<byte[]> classes = new ArrayList<>();
		try (ZipFile jar = new ZipFile(JAR.toFile())) {
			for (ZipEntry entry : (Iterable<ZipEntry>) jar.stream().filter(e -> e.getName().endsWith(".class"))
					.map(e -> (ZipEntry) e)::iterator) {
				classes.add(jar.getInputStream(entry).readAllBytes());
			}
		}
		Path out = OUT.resolve("damaged");
		Path workspace = out.resolve("ws");
		Path bundles = out.resolve("bundles").toAbsolutePath();
		targetPlatform(workspace, bundles);
		Path project = workspace.resolve("com.x.damaged");
		Files.createDirectories(workspace.resolve(METADATA + "org.eclipse.core.resources/.projects/com.x.damaged"));
		write(project.resolve("META-INF/MANIFEST.MF"), "Bundle-SymbolicName: com.x.damaged\n");
		write(project.resolve(".classpath"), "<classpath><classpathentry kind=\"output\" path=\"bin\"/></classpath>");
		Files.createDirectories(project.resolve("bin"));
		for (int i = 0; i < 4000; i++) {
			Files.write(project.resolve("bin/C" + i + ".class"), damage(any(classes, random), random));
		}
		write(project.resolve("bin/last.class"), "not a class");
		Files.createDirectories(bundles);
		for (int i = 0; i < 600; i++) {
			String version = random.nextBoolean() ? "9" : "99999999999999";
			byte[] inner = jar(Map.of("META-INF/versions/" + version + "/B.class", any(classes, random)));
			byte[] jar = jar(Map.of("META-INF/MANIFEST.MF",
					("Bundle-SymbolicName: b" + i + "\nMulti-Release: true\n").getBytes(), "A.class",
					any(classes, random), "lib/inner.jar", i % 2 == 0 ? damage(inner, random) : inner));
			Files.write(bundles.resolve("b" + i + ".jar"), i % 2 == 0 ? jar : damage(jar, random));
		}
		List<String> problems = new ArrayList<>();
		String summary = check(workspace, out, problems);
		if (problems.isEmpty() && !Files.readString(out.resolve("readiness-report.md")).contains("read last.class")) {
			problems.add("The check stopped before the last class. See " + out.resolve("readiness-report.md"));
		}
		return new Result("4000 damaged classes and 600 jars: " + summary, problems);
	}

	private static byte[] any(List<byte[]> classes, Random random) {
		return classes.get(random.nextInt(classes.size()));
	}

	/** Changes some bytes. One file in four also loses its end. */
	private static byte[] damage(byte[] file, Random random) {
		byte[] out = random.nextInt(4) == 0 ? Arrays.copyOf(file, 1 + random.nextInt(file.length - 1)) : file.clone();
		for (int i = random.nextInt(6); i >= 0; i--) {
			out[random.nextInt(out.length)] = (byte) random.nextInt(256);
		}
		return out;
	}

	private static byte[] jar(Map<String, byte[]> files) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(out)) {
			for (Map.Entry<String, byte[]> file : new TreeMap<>(files).entrySet()) {
				zip.putNextEntry(new ZipEntry(file.getKey()));
				zip.write(file.getValue());
			}
		}
		return out.toByteArray();
	}

	private static void write(Path file, String text) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
	}

	/** Compares the list with this JDK. An API that only other operating systems have cannot be compared. */
	private static Result list() throws IOException {
		Map<String, Module> packages = new HashMap<>();
		ModuleLayer.boot().modules().forEach(m -> m.getPackages().forEach(p -> packages.put(p, m)));
		List<String> problems = new ArrayList<>();
		Map<String, Integer> counts = new TreeMap<>();
		for (String line : Files.readAllLines(LIST)) {
			String[] words = line.replace('/', '.').split(" ");
			boolean correct = switch (words[0]) {
				case "gone" -> Stream.of(words).skip(2).noneMatch(name -> isUsable(words[1] + "." + name));
				case "gone-package" -> !packages.containsKey(words[1]) || !packages.get(words[1]).isExported(words[1]);
				case "blocked" -> !packages.containsKey(words[1]) || packages.get(words[1]).getName().equals(words[2])
						&& !packages.get(words[1]).isExported(words[1]);
				case "gone-member" -> !hasMember(line.split(" ")[1]);
				case "refused-member" -> hasMember(line.split(" ")[1]);
				default -> line.startsWith("#");
			};
			if (!correct) {
				problems.add("Wrong for this JDK: " + line);
			}
			counts.merge(words[0], 1, Integer::sum);
		}
		counts.remove("#");
		return new Result("List of APIs, compared with " + Runtime.version() + ": " + counts, problems);
	}

	private static Class<?> find(String name) {
		try {
			return Class.forName(name, false, ClassLoader.getPlatformClassLoader());
		} catch (ClassNotFoundException e) {
			return null;
		}
	}

	private static boolean isUsable(String name) {
		Class<?> type = find(name);
		return type != null && Modifier.isPublic(type.getModifiers()) && type.getModule().isExported(type.getPackageName());
	}

	/** True for a public method, for example "java/lang/Thread.stop()V". Fields and protected methods are not compared. */
	private static boolean hasMember(String member) {
		int dot = member.indexOf('.');
		Class<?> type = find(member.substring(0, dot).replace('/', '.'));
		return type != null && Stream.of(type.getMethods()).anyMatch(m -> member.substring(dot + 1).equals(
				m.getName() + MethodType.methodType(m.getReturnType(), m.getParameterTypes()).descriptorString()));
	}
}
