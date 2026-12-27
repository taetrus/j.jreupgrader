package com.kk.jreupgrader.check;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.kk.pde2tycho.scan.StartFile;

/** The text of a start file. It has spaces in place of the comments, so that the numbers of the lines stay correct. */
final class StartFileText {

	/** An installer can be a script with an archive at its end. */
	private static final long LARGEST_FILE = 10_000_000;

	/** The byte order mark of UTF-8, read as ISO-8859-1. */
	private static final String UTF_8_MARK = "\u00ef\u00bb\u00bf";

	private static final Pattern LINE_END = Pattern.compile("\\r\\n|\\r|\\n");

	/** The comments of each kind of file. */
	private static final Pattern XML = Pattern.compile("(?s)<!--.*?-->");
	private static final Pattern INI = Pattern.compile("(?dm)^[ \\t]*[#;][^\\r\\n]*");
	private static final Pattern BATCH = Pattern.compile("(?dim)((^|[ \\t@(&|])rem(?=\\s|$)|^[ \\t@(]*::)[^\\r\\n]*");

	/** Also for PowerShell. It matches text in quotes too, because a "#" there does not start a comment. */
	private static final Pattern SHELL = Pattern
			.compile("(?s)<#.*?#>|\"[^\"\\r\\n]*\"|'[^'\\r\\n]*'|(?<![^\\s;])#[^\\r\\n]*");

	final StartFile file;

	/** The name of the file, in lower case. */
	final String name;

	/** Null if the check could not read the file. */
	final String text;

	/** The first line of a script, if it says which program must run the script. Otherwise empty. */
	final String interpreter;

	/** Where each line after the first one starts. */
	private final int[] lines;

	private StartFileText(StartFile file, String content) {
		this.file = file;
		name = file.file().getFileName().toString().toLowerCase(Locale.ROOT);
		text = content == null ? null : comments().matcher(content).replaceAll(StartFileText::withoutComment);
		interpreter = content == null || !content.startsWith("#!") ? "" : content.lines().findFirst().orElse("");
		lines = text == null ? null : LINE_END.matcher(text).results().mapToInt(MatchResult::end).toArray();
	}

	static StartFileText read(StartFile file, List<Finding> findings) {
		try {
			return new StartFileText(file, read(file.file()));
		} catch (IOException e) {
			findings.add(new Finding(FindingType.UNREADABLE_START_FILE, "Start file " + file.file()
					+ " is not searched: " + BundleClasses.reason(e)));
			return new StartFileText(file, null);
		}
	}

	/** The number of the line that has this position in the text. */
	int line(int position) {
		int line = Arrays.binarySearch(lines, position);
		return line >= 0 ? line + 2 : -line;
	}

	/** An option has only ASCII characters, so for most encodings it is sufficient that no byte is an error. */
	private static String read(Path file) throws IOException {
		if (Files.size(file) > LARGEST_FILE) {
			throw new IOException("it is larger than 10 MB");
		}
		byte[] bytes = Files.readAllBytes(file);
		boolean utf16 = bytes.length > 1 && (bytes[0] == (byte) 0xfe && bytes[1] == (byte) 0xff
				|| bytes[0] == (byte) 0xff && bytes[1] == (byte) 0xfe);
		String text = new String(bytes, utf16 ? StandardCharsets.UTF_16 : StandardCharsets.ISO_8859_1);
		return text.startsWith(UTF_8_MARK) ? text.substring(UTF_8_MARK.length()) : text;
	}

	private static String withoutComment(MatchResult found) {
		return "\"'".indexOf(found.group().charAt(0)) >= 0 ? Matcher.quoteReplacement(found.group())
				: found.group().replaceAll("[^\r\n]", " ");
	}

	/** True for a script of the Windows command prompt. */
	boolean isBatch() {
		return name.endsWith(".bat") || name.endsWith(".cmd");
	}

	private Pattern comments() {
		return switch (file.type()) {
			case StartFile.INI -> INI;
			case StartFile.SCRIPT -> isBatch() ? BATCH : SHELL;
			default -> XML;
		};
	}
}
