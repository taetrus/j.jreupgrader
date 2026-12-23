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

	static {
		try (BufferedReader in = new BufferedReader(new InputStreamReader(
				JavaApis.class.getResourceAsStream("java-21-apis.txt"), StandardCharsets.UTF_8))) {
			for (String line = in.readLine(); line != null; line = in.readLine()) {
				String[] words = line.split(" ");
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
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		Stream.of(GONE_MEMBERS, REFUSED_MEMBERS).flatMap(Set::stream).map(JavaApis::nameAndType)
				.forEach(MEMBER_NAMES::add);
	}

	private JavaApis() {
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
		String owner = member.substring(0, member.indexOf('.'));
		while (owner != null) {
			ClassFile type = classes.get(owner);
			String candidate = owner + "." + nameAndType;
			if (type != null) {
				owner = type.declared().contains(nameAndType) ? null : type.superName();
			} else if (GONE_MEMBERS.contains(candidate) || REFUSED_MEMBERS.contains(candidate)) {
				return candidate;
			} else {
				owner = parentInJdk(owner);
			}
		}
		return null;
	}

	private static String nameAndType(String member) {
		return member.substring(member.indexOf('.') + 1);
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
