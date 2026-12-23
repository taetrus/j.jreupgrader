import java.io.IOException;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.ModuleVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Writes the list of APIs that Java 8 has and Java 21 lacks or blocks. The readiness check reads this list from
 * engine/src/main/resources/com/kk/jreupgrader/check/java-21-apis.txt. This tool is not a part of the build.
 *
 * <pre>
 * java -cp asm-9.9.1.jar engine/tools/ApiList.java &lt;Java 8 home&gt;... -- &lt;Java 21 home&gt;... &gt; java-21-apis.txt
 * </pre>
 *
 * Give runtimes for macOS, Windows and Linux, because each one has classes that the others lack. The current list
 * comes from Temurin 8u514 and 21.0.13.1 for the three systems, and from Zulu 8u514 with JavaFX for Windows.
 */
public class ApiList {

	/**
	 * A class, with its public and protected members. {@code refused} has the methods that do nothing but throw
	 * UnsupportedOperationException. {@code module} is null on Java 8.
	 */
	record Type(boolean isPublic, String superName, String[] interfaces, Set<String> members, Set<String> refused,
			String module, boolean exported) {
	}

	public static void main(String[] args) throws IOException {
		int separator = List.of(args).indexOf("--");
		Map<String, Type> java8 = new TreeMap<>();
		Map<String, Type> java21 = new TreeMap<>();
		for (int i = 0; i < separator; i++) {
			readJars(Path.of(args[i]), java8);
		}
		for (int i = separator + 1; i < args.length; i++) {
			readModules(Path.of(args[i]), java21);
		}

		Map<String, Set<String>> gone = new TreeMap<>();
		Map<String, String> blocked = new TreeMap<>();
		Set<String> members = new TreeSet<>();
		Set<String> refused = new TreeSet<>();
		Set<String> packages = new TreeSet<>();
		java8.forEach((name, old) -> {
			int slash = name.lastIndexOf('/');
			if (!old.isPublic || slash < 0) {
				return;
			}
			String packageName = name.substring(0, slash);
			Type now = java21.get(name);
			if (now == null || now.exported && !now.isPublic) {
				gone.computeIfAbsent(packageName, p -> new TreeSet<>()).add(name.substring(slash + 1));
				packages.add(packageName);
			} else if (!now.exported) {
				blocked.put(packageName, now.module);
			} else {
				old.members.stream().filter(m -> !has(java21, name, m)).forEach(m -> members.add(name + "." + m));
				now.refused.stream()
						.filter(m -> old.members.contains(m) && !old.refused.contains(m) && !isOverridden(java21, name, m))
						.forEach(m -> refused.add(name + "." + m));
			}
		});
		java21.forEach((name, now) -> {
			if (now.isPublic && now.exported) {
				packages.remove(name.substring(0, name.lastIndexOf('/')));
			}
		});
		System.out.println("# Written by engine/tools/ApiList.java. Do not edit.");
		gone.forEach((name, types) -> System.out.println("gone " + name + " " + String.join(" ", types)));
		packages.forEach(name -> System.out.println("gone-package " + name));
		blocked.forEach((name, module) -> System.out.println("blocked " + name + " " + module));
		members.forEach(member -> System.out.println("gone-member " + member));
		refused.forEach(member -> System.out.println("refused-member " + member));
	}

	private static void readJars(Path home, Map<String, Type> out) throws IOException {
		List<Path> jars;
		try (Stream<Path> files = Files.walk(home)) {
			jars = files.filter(f -> f.toString().endsWith(".jar")).toList();
		}
		for (Path jar : jars) {
			try (ZipFile zip = new ZipFile(jar.toFile())) {
				for (ZipEntry entry : Collections.list(zip.entries())) {
					if (entry.getName().endsWith(".class")) {
						add(zip.getInputStream(entry).readAllBytes(), null, Set.of(), out);
					}
				}
			}
		}
	}

	private static void readModules(Path home, Map<String, Type> out) throws IOException {
		try (FileSystem runtime = FileSystems.newFileSystem(URI.create("jrt:/"), Map.of("java.home", home.toString()));
				Stream<Path> modules = Files.list(runtime.getPath("/modules"))) {
			for (Path module : (Iterable<Path>) modules::iterator) {
				Set<String> exported = exportedPackages(module.resolve("module-info.class"));
				List<Path> classes;
				try (Stream<Path> files = Files.walk(module)) {
					classes = files.filter(f -> f.toString().endsWith(".class") && !f.endsWith("module-info.class"))
							.toList();
				}
				for (Path file : classes) {
					add(Files.readAllBytes(file), module.getFileName().toString(), exported, out);
				}
			}
		}
	}

	private static Set<String> exportedPackages(Path moduleInfo) throws IOException {
		Set<String> exported = new HashSet<>();
		new ClassReader(Files.readAllBytes(moduleInfo)).accept(new ClassVisitor(Opcodes.ASM9) {
			@Override
			public ModuleVisitor visitModule(String name, int access, String version) {
				return new ModuleVisitor(Opcodes.ASM9) {
					@Override
					public void visitExport(String packageName, int exportAccess, String... modules) {
						if (modules == null) {
							exported.add(packageName);
						}
					}
				};
			}
		}, 0);
		return exported;
	}

	private static void add(byte[] bytes, String module, Set<String> exported, Map<String, Type> out) {
		ClassReader reader = new ClassReader(bytes);
		Set<String> members = new TreeSet<>();
		Set<String> refused = new TreeSet<>();
		reader.accept(new ClassVisitor(Opcodes.ASM9) {
			@Override
			public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
					String[] exceptions) {
				if (isApi(access)) {
					members.add(name + descriptor);
				}
				return new MethodVisitor(Opcodes.ASM9) {
					private boolean throwsAtOnce;
					private boolean other;

					@Override
					public void visitTypeInsn(int opcode, String type) {
						throwsAtOnce |= opcode == Opcodes.NEW && type.equals("java/lang/UnsupportedOperationException");
					}

					@Override
					public void visitMethodInsn(int opcode, String owner, String method, String type, boolean isInterface) {
						other |= !owner.equals("java/lang/UnsupportedOperationException");
					}

					@Override
					public void visitFieldInsn(int opcode, String owner, String field, String type) {
						other = true;
					}

					@Override
					public void visitJumpInsn(int opcode, Label label) {
						other = true;
					}

					@Override
					public void visitEnd() {
						if (isApi(access) && throwsAtOnce && !other) {
							refused.add(name + descriptor);
						}
					}
				};
			}

			@Override
			public FieldVisitor visitField(int access, String name, String descriptor, String signature,
					Object value) {
				if (isApi(access)) {
					members.add(name + ":" + descriptor);
				}
				return null;
			}
		}, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		String name = reader.getClassName();
		int slash = name.lastIndexOf('/');
		out.putIfAbsent(name, new Type((reader.getAccess() & Opcodes.ACC_PUBLIC) != 0, reader.getSuperName(),
				reader.getInterfaces(), members, refused, module, slash > 0 && exported.contains(name.substring(0, slash))));
	}

	private static boolean isApi(int access) {
		return (access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED)) != 0 && (access & Opcodes.ACC_SYNTHETIC) == 0;
	}

	/** True if the JDK has a subclass with a working version of the method. */
	private static boolean isOverridden(Map<String, Type> types, String name, String method) {
		return types.entrySet().stream().anyMatch(e -> e.getValue().members.contains(method)
				&& !e.getValue().refused.contains(method) && inherits(types, e.getKey(), name));
	}

	private static boolean inherits(Map<String, Type> types, String name, String parent) {
		Type type = name == null ? null : types.get(name);
		return type != null && (name.equals(parent) || inherits(types, type.superName, parent)
				|| Stream.of(type.interfaces).anyMatch(i -> inherits(types, i, parent)));
	}

	private static boolean has(Map<String, Type> types, String name, String member) {
		Type type = name == null ? null : types.get(name);
		if (type == null) {
			return false;
		}
		List<String> parents = new ArrayList<>(List.of(type.interfaces));
		parents.add(type.superName);
		return type.members.contains(member) || parents.stream().anyMatch(p -> has(types, p, member));
	}
}
