package com.kk.jreupgrader.check;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads one compiled class (Java Virtual Machine Specification, chapters 4 and 6). The class can be damaged. */
final class ClassFileReader {

	private static final int UTF8 = 1;
	private static final int CLASS = 7;
	private static final int STRING = 8;
	private static final int FIELD = 9;
	private static final int METHOD = 10;
	private static final int INTERFACE_METHOD = 11;
	private static final int NAME_AND_TYPE = 12;
	private static final int METHOD_HANDLE = 15;

	private static final int LDC = 18;
	private static final int LDC_W = 19;
	private static final int AASTORE = 83;
	private static final int DUP = 89;
	private static final int IINC = 132;
	private static final int GOTO = 167;
	private static final int TABLE_SWITCH = 170;
	private static final int LOOKUP_SWITCH = 171;
	private static final int INVOKE_VIRTUAL = 182;
	private static final int INVOKE_SPECIAL = 183;
	private static final int INVOKE_STATIC = 184;
	private static final int INVOKE_INTERFACE = 185;
	private static final int INVOKE_DYNAMIC = 186;
	private static final int ANEWARRAY = 189;
	private static final int WIDE = 196;

	/** The length of each instruction, by its number. 0 is for the three that have no fixed length. */
	private static final String LENGTHS = "1".repeat(16) + "2323322222" + "1".repeat(28) + "22222" + "1".repeat(73) + "3"
			+ "1".repeat(20) + "3".repeat(16) + "2" + "00" + "1".repeat(6) + "3".repeat(7) + "55" + "323" + "11" + "33" + "11"
			+ "0" + "4" + "33" + "55";

	/** A class in a descriptor or a signature, for example (Ljava/util/List&lt;Lcom/x/A;&gt;;)V */
	private static final Pattern TYPE = Pattern.compile("L([^;<>:.()\\[]+)[;<]");

	private final DataInputStream in;

	/** The constants. What {@code first} and {@code second} mean depends on the tag. Most are numbers of other constants. */
	private int[] tags;
	private int[] first;
	private int[] second;
	private String[] texts;

	private final Set<String> declared = new HashSet<>();
	private final Set<String> caught = new HashSet<>();
	private final List<ClassFile.Call> calls = new ArrayList<>();

	/** The lines with a dynamic call, by the number of its bootstrap method. */
	private final Map<Integer, List<Integer>> dynamicCalls = new HashMap<>();

	ClassFileReader(byte[] bytes) {
		in = new DataInputStream(new ByteArrayInputStream(bytes));
	}

	ClassFile read() throws IOException {
		try {
			return readClass();
		} catch (IndexOutOfBoundsException | NullPointerException | IllegalArgumentException e) {
			throw new IOException("damaged class file", e);
		}
	}

	private ClassFile readClass() throws IOException {
		if (in.readInt() != 0xCAFEBABE) {
			throw new IOException("not a class file");
		}
		in.readInt(); // version
		readConstants();
		in.readUnsignedShort(); // access flags
		String name = Objects.requireNonNull(texts[first[in.readUnsignedShort()]]);
		int parent = in.readUnsignedShort();
		in.skipNBytes(2 * in.readUnsignedShort()); // interfaces
		readMembers(":");
		readMembers("");
		readMethodReferences();

		Set<Integer> literals = new HashSet<>();
		Set<String> strings = new HashSet<>();
		for (int i = 1; i < tags.length; i++) {
			if (tags[i] == STRING) {
				literals.add(first[i]);
				strings.add(texts[first[i]]);
			}
		}
		Set<String> classes = new HashSet<>();
		Set<String> members = new HashSet<>();
		for (int i = 1; i < tags.length; i++) {
			if (tags[i] == CLASS && !texts[first[i]].startsWith("[")) {
				classes.add(texts[first[i]]);
			} else if (tags[i] == UTF8 && !literals.contains(i)) {
				Matcher type = TYPE.matcher(texts[i]);
				while (type.find()) {
					classes.add(type.group(1));
				}
			} else if (tags[i] == FIELD || tags[i] == METHOD || tags[i] == INTERFACE_METHOD) {
				members.add(member(i));
			}
		}
		return new ClassFile(name, texts[first[parent]], classes, members, declared, strings, caught, calls);
	}

	private void readConstants() throws IOException {
		int count = in.readUnsignedShort();
		tags = new int[count];
		first = new int[count];
		second = new int[count];
		texts = new String[count];
		for (int i = 1; i < count; i++) {
			tags[i] = in.readUnsignedByte();
			switch (tags[i]) {
				case UTF8 -> texts[i] = in.readUTF();
				// 16, 19 and 20: method type, module, package
				case CLASS, STRING, 16, 19, 20 -> first[i] = in.readUnsignedShort();
				// 17 and 18: dynamic constant, dynamic call
				case FIELD, METHOD, INTERFACE_METHOD, NAME_AND_TYPE, 17, 18 -> {
					first[i] = in.readUnsignedShort();
					second[i] = in.readUnsignedShort();
				}
				case 3, 4 -> in.readInt(); // int, float
				case METHOD_HANDLE -> {
					in.readUnsignedByte(); // kind
					first[i] = in.readUnsignedShort();
				}
				case 5, 6 -> {
					in.readLong();
					i++; // a long or a double uses two entries
				}
				default -> throw new IOException("unknown constant " + tags[i]);
			}
		}
	}

	/** The name of a method or field with its class and type. */
	private String member(int constant) {
		int nameAndType = second[constant];
		return texts[first[first[constant]]] + "." + texts[first[nameAndType]] + (tags[constant] == FIELD ? ":" : "")
				+ texts[second[nameAndType]];
	}

	/** Throws an exception if the constant is not a method. */
	private void addCall(int constant, int line, String format) throws IOException {
		String member = member(constant);
		if (member.indexOf('(') < 0 || member.indexOf('(') > member.indexOf(')')) {
			throw new IOException("damaged class file");
		}
		calls.add(new ClassFile.Call(member, line, format));
	}

	/**
	 * A method reference, for example {@code String::getBytes}, has no instruction that calls the method. The method is an
	 * argument of the dynamic call that makes the object.
	 */
	private void readMethodReferences() throws IOException {
		int attributes = in.readUnsignedShort();
		for (int i = 0; i < attributes; i++) {
			String attribute = texts[in.readUnsignedShort()];
			int length = in.readInt();
			if (!attribute.equals("BootstrapMethods")) {
				in.skipNBytes(length);
				continue;
			}
			int count = in.readUnsignedShort();
			for (int method = 0; method < count; method++) {
				in.readUnsignedShort(); // the bootstrap method
				int arguments = in.readUnsignedShort();
				for (int j = 0; j < arguments; j++) {
					int argument = in.readUnsignedShort();
					if (tags[argument] == METHOD_HANDLE && tags[first[argument]] != FIELD) {
						for (int line : dynamicCalls.getOrDefault(method, List.of())) {
							addCall(first[argument], line, null);
						}
					}
				}
			}
		}
	}

	/** Reads the fields or the methods. {@code separator} is between the name and the type. */
	private void readMembers(String separator) throws IOException {
		int count = in.readUnsignedShort();
		for (int i = 0; i < count; i++) {
			in.readUnsignedShort(); // access flags
			declared.add(texts[in.readUnsignedShort()] + separator + texts[in.readUnsignedShort()]);
			int attributes = in.readUnsignedShort();
			for (int j = 0; j < attributes; j++) {
				String attribute = texts[in.readUnsignedShort()];
				int length = in.readInt();
				if (attribute.equals("Code")) {
					readCode();
				} else {
					in.skipNBytes(length);
				}
			}
		}
	}

	private void readCode() throws IOException {
		in.readInt(); // sizes of the stack and of the local variables
		int length = in.readInt();
		ByteBuffer code = ByteBuffer.wrap(in.readNBytes(length));
		int handlers = in.readUnsignedShort();
		for (int i = 0; i < handlers; i++) {
			in.skipNBytes(6);
			int type = in.readUnsignedShort();
			if (type != 0) {
				caught.add(texts[first[type]]);
			}
		}
		TreeMap<Integer, Integer> lines = new TreeMap<>(); // the first instruction of each line
		lines.put(0, 0);
		int attributes = in.readUnsignedShort();
		for (int i = 0; i < attributes; i++) {
			String attribute = texts[in.readUnsignedShort()];
			int attributeLength = in.readInt();
			if (attribute.equals("LineNumberTable")) {
				int count = in.readUnsignedShort();
				for (int j = 0; j < count; j++) {
					lines.put(in.readUnsignedShort(), in.readUnsignedShort());
				}
			} else {
				in.skipNBytes(attributeLength);
			}
		}
		findCalls(code, lines);
	}

	/**
	 * The compiler writes a call with a format in this order: load the format, load the number of arguments, make the array,
	 * store each argument, call. An argument can have an array too, so {@code formats} has one entry for each open array: the
	 * text before it. The compiler writes DUP before it stores the next argument, so an array without a DUP is complete.
	 */
	private void findCalls(ByteBuffer code, TreeMap<Integer, Integer> lines) throws IOException {
		Deque<String> formats = new LinkedList<>();
		String last = null; // the text that the last instruction loaded, or null
		String secondLast = null;
		int previous = 0;
		int target = 0;
		for (int at = 0; at < code.capacity();) {
			int instruction = code.get(at) & 0xFF;
			int next = at + instructionLength(code, at);
			String loaded = null;
			boolean arrayIsComplete = (previous == AASTORE || previous == ANEWARRAY) && instruction != DUP;
			String beforeArray = arrayIsComplete && !formats.isEmpty() ? formats.pop() : null;
			switch (instruction) {
				case LDC, LDC_W -> {
					int constant = instruction == LDC ? code.get(at + 1) & 0xFF : code.getShort(at + 1) & 0xFFFF;
					// For "a ? b : c", the code jumps over c. The text is then only one of two.
					if (tags[constant] == STRING && !(previous == GOTO && target == next)) {
						loaded = texts[first[constant]];
					}
				}
				case GOTO -> target = at + code.getShort(at + 1);
				case ANEWARRAY -> formats.push(secondLast);
				case INVOKE_VIRTUAL, INVOKE_SPECIAL, INVOKE_STATIC, INVOKE_INTERFACE -> {
					int method = code.getShort(at + 1) & 0xFFFF;
					boolean hasFormat = member(method).contains("[Ljava/lang/Object;)");
					addCall(method, lines.floorEntry(at).getValue(),
							!hasFormat ? null : arrayIsComplete ? beforeArray : secondLast);
				}
				case INVOKE_DYNAMIC -> dynamicCalls
						.computeIfAbsent(first[code.getShort(at + 1) & 0xFFFF], m -> new ArrayList<>())
						.add(lines.floorEntry(at).getValue());
				default -> {
					// not a part of a call
				}
			}
			secondLast = last;
			last = loaded;
			previous = instruction;
			at = next;
		}
	}

	private static int instructionLength(ByteBuffer code, int at) throws IOException {
		int instruction = code.get(at) & 0xFF;
		int aligned = (at / 4 + 1) * 4; // the numbers of a switch start at a multiple of 4
		long length = switch (instruction) {
			case TABLE_SWITCH -> aligned - at + 16 + 4L * ((long) code.getInt(aligned + 8) - code.getInt(aligned + 4));
			case LOOKUP_SWITCH -> aligned - at + 8 + 8L * code.getInt(aligned + 4);
			case WIDE -> (code.get(at + 1) & 0xFF) == IINC ? 6 : 4;
			default -> LENGTHS.charAt(instruction) - '0';
		};
		if (length <= 0 || length > code.capacity() - at) {
			throw new IOException("damaged class file");
		}
		return (int) length;
	}
}
