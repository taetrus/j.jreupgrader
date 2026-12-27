package com.kk.jreupgrader.check;

import java.util.regex.Pattern;

/**
 * How a kind of script writes a command. The repetitions in the patterns are possessive, because a script can have a very
 * long line.
 */
enum ScriptLanguage {

	/** For sh, bash and zsh. */
	SHELL("\\\\", "\\$" + nested("(", ")") + "|`(?:[^`\\\\]++|\\\\[\\s\\S])*+`", "\\$" + nested("{", "}"), "'[^'\\r\\n]*+'", ";&|()`",
			"\\$NAME|\\$\\{NAME(\\W[^}]*)?}"),

	/** For the Windows command prompt. It has no commands inside a word, and "'" is a normal character. */
	BATCH("\\^", "(?!)", "%(?!~)[^%\\s]++%|!\\w++!", "(?!)", "&|()", "[%!]NAME[%!]"),

	/** An expression in parentheses can be an argument. */
	POWERSHELL("`", "\\$?" + nested("(", ")"), "\\$" + nested("{", "}"), "'[^'\\r\\n]*+'", ";&|(){}",
			"\\$\\{?(\\w+:)?NAME}?(\\.\\w+)?");

	private static final Pattern SHELLS = Pattern.compile("\\b(ba|da|k|z)?sh\\b");

	final Pattern escape;
	final Pattern nextLine;

	/** A command inside a word, for example in "$( )". */
	final Pattern innerCommand;

	/** A part of a word that only the language knows: a variable or the result of a command. */
	final Pattern value;

	/** A word, the end of a command, or a redirection, which is not one of the two groups. */
	final Pattern part;

	/** The parts of a word with an equal number of opening and closing quotes. */
	final Pattern closedQuotes;

	final Pattern quote;

	/** A variable that has the path of "java", because of its name. */
	final Pattern javaVariable;

	/**
	 * @param ends         the characters that end a command
	 * @param javaVariable has NAME in place of the name of the variable
	 */
	ScriptLanguage(String escape, String innerCommand, String variable, String singleQuotes, String ends, String javaVariable) {
		String escaped = escape + "[^\\r\\n]";
		String values = innerCommand + "|" + variable;
		String closed = escaped + "|\"(?:" + values + "|" + escaped + "|[^\"\\r\\n])*+\"|" + values + "|" + singleQuotes;
		String word = "(?:" + closed + "|[^\\s<>" + ends + "])++";
		this.escape = Pattern.compile(escape + "(.)");
		this.innerCommand = Pattern.compile(innerCommand);
		nextLine = Pattern.compile(escape + "(\\r\\n|\\r|\\n)");
		value = Pattern.compile(values);
		part = Pattern.compile("[&\\d*]?[<>]++(?:&[\\d-]|[ \\t]*+" + word + ")?+|(?<word>" + word + ")|(?<end>[\\r\\n" + ends + "])");
		closedQuotes = Pattern.compile(closed);
		quote = Pattern.compile("(" + escape + ")?[\"']");
		// The names of the other programs of the JDK start with "java" too.
		this.javaVariable = Pattern.compile("(?i)@?\\\\?\"?("
				+ javaVariable.replace("NAME", "\\w*java(?!(c|doc|p|ws)\\b)\\w*") + ")\\\\?\"?");
	}

	/** Text between two characters. It can have up to four levels of the same characters in it. */
	private static String nested(String open, String close) {
		String other = "[^" + open + close + "]";
		String inner = "\\" + open + other + "*+\\" + close;
		for (int i = 0; i < 4; i++) {
			inner = "\\" + open + "(?:" + other + "++|" + inner + ")*+\\" + close;
		}
		return inner;
	}

	/** Null for a script that starts another program, for example Python. */
	static ScriptLanguage of(StartFileText script) {
		if (script.isBatch()) {
			return BATCH;
		} else if (script.name.endsWith(".ps1")) {
			return POWERSHELL;
		}
		return script.interpreter.isEmpty() || SHELLS.matcher(script.interpreter).find() ? SHELL : null;
	}
}
