package com.kk.jreupgrader.check;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a compiled class refers to. Names have the form of the file, for example {@code java/util/Map$Entry}.
 *
 * @param classes  all classes that the class refers to, also in annotations and in the types of fields and methods
 * @param members  the methods and fields that the class uses, for example {@code java/lang/Thread.stop()V}
 * @param declared the methods and fields that the class has, for example {@code stop()V}
 * @param strings  the text constants
 * @param caught   the classes in the catch clauses
 * @param calls    each place in the code that calls a method or a constructor
 */
record ClassFile(String name, String superName, Set<String> classes, Set<String> members, Set<String> declared,
		Set<String> strings, Set<String> caught, List<Call> calls) {

	/**
	 * @param member the method, in the form of {@link ClassFile#members}. The name of a constructor is {@code <init>}.
	 * @param line   the line in the source file, or 0 if the class has no line numbers
	 * @param format for a method with a format and any number of arguments, for example {@code String.format}: the format.
	 *               Null if it is not one text constant.
	 */
	record Call(String member, int line, String format) {
	}

	/** Reads the file as data. It does not load the class. */
	static ClassFile read(byte[] bytes) throws IOException {
		return new ClassFileReader(bytes).read();
	}

	/**
	 * The compiler can write a subclass as the owner of an inherited method or field. This replaces the owner with the
	 * nearest parent that declares it, or with the first parent that is not in {@code classes}.
	 */
	static String withDeclaringClass(String member, Map<String, ClassFile> classes) {
		String nameAndType = member.substring(member.indexOf('.') + 1);
		String owner = member.substring(0, member.indexOf('.'));
		Set<String> visited = new HashSet<>(); // damaged classes can extend each other
		while (classes.containsKey(owner) && !classes.get(owner).declared.contains(nameAndType) && visited.add(owner)) {
			owner = classes.get(owner).superName;
		}
		return owner + "." + nameAndType;
	}
}
