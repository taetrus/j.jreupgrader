package com.kk.jreupgrader.check;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a compiled class refers to. This reads the file as data (Java Virtual Machine Specification, chapter 4). It does
 * not load the class. Names have the form of the file, for example {@code java/util/Map$Entry}.
 *
 * @param classes  all classes that the class refers to, also in annotations and in the types of fields and methods
 * @param members  the methods and fields that the class uses, for example {@code java/lang/Thread.stop()V}
 * @param declared the methods and fields that the class has, for example {@code stop()V}
 * @param strings  the text constants
 * @param caught   the classes in the catch clauses
 */
record ClassFile(String name, String superName, Set<String> classes, Set<String> members, Set<String> declared,
		Set<String> strings, Set<String> caught) {

	private static final int UTF8 = 1;
	private static final int CLASS = 7;
	private static final int STRING = 8;
	private static final int FIELD = 9;
	private static final int METHOD = 10;
	private static final int INTERFACE_METHOD = 11;
	private static final int NAME_AND_TYPE = 12;

	/** A class in a descriptor or a signature, for example (Ljava/util/List&lt;Lcom/x/A;&gt;;)V */
	private static final Pattern TYPE = Pattern.compile("L([^;<>:.()\\[]+)[;<]");

	static ClassFile read(byte[] bytes) throws IOException {
		try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
			return read(in);
		} catch (IndexOutOfBoundsException | NullPointerException e) {
			throw new IOException("damaged class file", e);
		}
	}

	private static ClassFile read(DataInputStream in) throws IOException {
		if (in.readInt() != 0xCAFEBABE) {
			throw new IOException("not a class file");
		}
		in.readInt(); // version
		int count = in.readUnsignedShort();
		int[] tags = new int[count];
		int[] first = new int[count];
		int[] second = new int[count];
		String[] texts = new String[count];
		for (int i = 1; i < count; i++) {
			tags[i] = in.readUnsignedByte();
			switch (tags[i]) {
				case UTF8 -> texts[i] = in.readUTF();
				// 16, 19 and 20: method type, module, package
				case CLASS, STRING, 16, 19, 20 -> first[i] = in.readUnsignedShort();
				case FIELD, METHOD, INTERFACE_METHOD, NAME_AND_TYPE -> {
					first[i] = in.readUnsignedShort();
					second[i] = in.readUnsignedShort();
				}
				case 3, 4, 17, 18 -> in.readInt(); // int, float, dynamic constant, dynamic call
				case 15 -> in.skipNBytes(3); // method handle
				case 5, 6 -> {
					in.readLong();
					i++; // a long or a double uses two entries
				}
				default -> throw new IOException("unknown constant " + tags[i]);
			}
		}
		in.readUnsignedShort(); // access flags
		String name = Objects.requireNonNull(texts[first[in.readUnsignedShort()]]);
		int parent = in.readUnsignedShort();
		in.skipNBytes(2 * in.readUnsignedShort()); // interfaces
		Set<String> declared = new HashSet<>();
		Set<String> caught = new HashSet<>();
		readMembers(in, ":", texts, first, declared, caught);
		readMembers(in, "", texts, first, declared, caught);

		Set<Integer> literals = new HashSet<>();
		Set<String> strings = new HashSet<>();
		for (int i = 1; i < count; i++) {
			if (tags[i] == STRING) {
				literals.add(first[i]);
				strings.add(texts[first[i]]);
			}
		}
		Set<String> classes = new HashSet<>();
		Set<String> members = new HashSet<>();
		for (int i = 1; i < count; i++) {
			if (tags[i] == CLASS && !texts[first[i]].startsWith("[")) {
				classes.add(texts[first[i]]);
			} else if (tags[i] == UTF8 && !literals.contains(i)) {
				Matcher type = TYPE.matcher(texts[i]);
				while (type.find()) {
					classes.add(type.group(1));
				}
			} else if (tags[i] == FIELD || tags[i] == METHOD || tags[i] == INTERFACE_METHOD) {
				members.add(texts[first[first[i]]] + "." + texts[first[second[i]]] + (tags[i] == FIELD ? ":" : "")
						+ texts[second[second[i]]]);
			}
		}
		return new ClassFile(name, texts[first[parent]], classes, members, declared, strings, caught);
	}

	/** Reads the fields or the methods. {@code separator} is between the name and the type. */
	private static void readMembers(DataInputStream in, String separator, String[] texts, int[] first,
			Set<String> declared, Set<String> caught) throws IOException {
		int count = in.readUnsignedShort();
		for (int i = 0; i < count; i++) {
			in.readUnsignedShort(); // access flags
			declared.add(texts[in.readUnsignedShort()] + separator + texts[in.readUnsignedShort()]);
			int attributes = in.readUnsignedShort();
			for (int j = 0; j < attributes; j++) {
				String attribute = texts[in.readUnsignedShort()];
				int length = in.readInt();
				if (!attribute.equals("Code")) {
					in.skipNBytes(length);
					continue;
				}
				in.readInt(); // sizes of the stack and of the local variables
				int code = in.readInt();
				in.skipNBytes(code);
				int handlers = in.readUnsignedShort();
				for (int k = 0; k < handlers; k++) {
					in.skipNBytes(6);
					int type = in.readUnsignedShort();
					if (type != 0) {
						caught.add(texts[first[type]]);
					}
				}
				in.skipNBytes(length - 10 - code - 8 * handlers);
			}
		}
	}
}
