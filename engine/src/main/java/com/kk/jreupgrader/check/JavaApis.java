package com.kk.jreupgrader.check;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** The APIs that Java 8 has and Java 21 lacks or blocks. The tool engine/tools/ApiList.java writes the list. */
final class JavaApis {

	private static final Set<String> GONE = new HashSet<>();
	private static final Set<String> GONE_PACKAGES = new HashSet<>();
	private static final Map<String, String> BLOCKED = new HashMap<>();
	private static final Set<String> GONE_MEMBERS = new HashSet<>();
	private static final Set<String> REFUSED_MEMBERS = new HashSet<>();

	/** The names and types of the members above, to find the few candidates quickly. */
	private static final Set<String> MEMBER_NAMES = new HashSet<>();

	/** The members above without their types. */
	private static final Set<String> MEMBERS = new HashSet<>();

	/** The check also searches for these APIs, which are not in the list. */
	private static final Set<String> OTHERS = Set.of("java/lang/SecurityManager", "java/lang/System.setSecurityManager",
			"javax/script/ScriptEngineManager");

	static {
		readList("java-21-apis.txt", words -> {
			switch (words[0]) {
				case "gone" -> Arrays.stream(words).skip(2).forEach(name -> GONE.add(words[1] + "/" + name));
				case "gone-package" -> GONE_PACKAGES.add(words[1].replace('/', '.'));
				case "blocked" -> BLOCKED.put(words[1], words[2]);
				case "gone-member" -> GONE_MEMBERS.add(words[1]);
				case "refused-member" -> REFUSED_MEMBERS.add(words[1]);
				default -> {
					// a comment
				}
			}
		});
		Stream.of(GONE_MEMBERS, REFUSED_MEMBERS).flatMap(Set::stream).forEach(member -> {
			MEMBER_NAMES.add(nameAndType(member));
			MEMBERS.add(withoutType(member));
		});
	}

	private JavaApis() {
	}

	/** Gives {@code out} the words of each line in a list of this package. */
	static void readList(String name, Consumer<String[]> out) {
		try (BufferedReader in = new BufferedReader(
				new InputStreamReader(JavaApis.class.getResourceAsStream(name), StandardCharsets.UTF_8))) {
			in.lines().map(line -> line.split(" ")).forEach(out);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** True for a class of Java 8 that Java 21 does not have. */
	static boolean isGone(String className) {
		return GONE.contains(className);
	}

	/** True for a package of Java 8, for example "javax.xml.bind", that Java 21 does not have or blocks. */
	static boolean isGonePackage(String packageName) {
		return GONE_PACKAGES.contains(packageName);
	}

	/** The module that has the class, if Java 21 has the class but blocks it. Otherwise null. */
	static String blockingModule(String className) {
		int slash = className.lastIndexOf('/');
		return slash < 0 || isGone(className) ? null : BLOCKED.get(className.substring(0, slash));
	}

	static boolean isRefused(String member) {
		return REFUSED_MEMBERS.contains(member);
	}

	/**
	 * The method or field of Java 8 that {@code member} means, if Java 21 lacks or refuses it. Otherwise null. The
	 * compiler can write a subclass as the owner, so this looks at the parent classes too.
	 */
	static String goneOrRefusedMember(String member, Map<String, ClassFile> classes) {
		String nameAndType = nameAndType(member);
		if (!MEMBER_NAMES.contains(nameAndType)) {
			return null;
		}
		String inherited = ClassFile.withDeclaringClass(member, classes);
		String owner = inherited.substring(0, inherited.indexOf('.'));
		while (owner != null && !classes.containsKey(owner)) {
			String candidate = owner + "." + nameAndType;
			if (GONE_MEMBERS.contains(candidate) || REFUSED_MEMBERS.contains(candidate)) {
				return candidate;
			}
			owner = parentInJdk(owner);
		}
		return null;
	}

	/** A method has its parameters after "(", and a field has its type after ":". */
	static String withoutType(String member) {
		return member.split("[(:]")[0];
	}

	private static String nameAndType(String member) {
		return member.substring(member.indexOf('.') + 1);
	}

	/**
	 * The name of an API without a part that only the application can have. For a class or member that the check knows, this is
	 * the full name. For another name in a package that Java 21 lacks or blocks, it is only the package with a "/" at the end.
	 * Returns null for all other names.
	 */
	static String publicName(String api) {
		if (GONE.contains(api) || MEMBERS.contains(api) || OTHERS.contains(api)) {
			return api;
		}
		String packageName = api.substring(0, api.lastIndexOf('/') + 1);
		String name = packageName.isEmpty() ? "" : packageName.substring(0, packageName.length() - 1);
		return BLOCKED.containsKey(name) || isGonePackage(name.replace('/', '.')) ? packageName : null;
	}

	/** This loads only classes of the JDK that runs the check, and does not run their code. */
	private static String parentInJdk(String className) {
		try {
			Class<?> parent = Class.forName(className.replace('/', '.'), false, ClassLoader.getPlatformClassLoader())
					.getSuperclass();
			return parent == null ? null : parent.getName().replace('.', '/');
		} catch (ClassNotFoundException | LinkageError e) {
			return null;
		}
	}
}
