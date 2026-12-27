package com.kk.jreupgrader.check;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.kk.jreupgrader.check.LauncherScript.Answer;
import com.kk.jreupgrader.check.LauncherScript.JavaCommand;

/**
 * Finds the "java" commands of a script, and decides from the names in them if they start Equinox. The upgrader changes a
 * script because of this result, so the answer is "unknown" in each case of doubt.
 */
final class JavaCommandSearch {

	private static final Pattern JAVA = Pattern.compile("(.*[/\\\\$])?javaw?(\\.exe)?");

	/** The name of a program that is only in a variable or in the result of a command. */
	private static final Pattern COMPUTED = Pattern.compile("([$%][\\w:.]*)+");

	/** What can be before the name of the program. */
	private static final Pattern ASSIGNMENT = Pattern.compile("(?s)\\w+\\+?=.*");
	private static final Set<String> KEYWORDS = Set.of("if", "then", "elif", "else", "while", "until", "do", "!", "{");
	private static final Set<String> SHELL_STARTERS = Set.of("exec", "nohup", "nice", "time", "sudo", "env", "command",
			"caffeinate", "arch", "java_home", "eval", "sh", "bash", "zsh");
	private static final Set<String> WINDOWS_STARTERS = Set.of("call", "start", "cmd", "cmd.exe");
	private static final Set<String> STARTER_OPTIONS_WITH_VALUE = Set.of("nice -n", "sudo -u", "exec -a", "arch -arch",
			"java_home -v", "start /d");

	/** These programs only show or search the text in their arguments. */
	private static final Set<String> TEXT_PROGRAMS = Set.of("echo", "printf", "title", "grep", "egrep", "fgrep", "pgrep", "pkill",
			"findstr", "write-host", "write-output", "write-warning", "write-error");

	private static final Set<String> CONDITIONS_WITH_VALUE = Set.of("exist", "defined", "errorlevel", "cmdextversion");
	private static final Set<String> START_PROCESS = Set.of("start-process", "saps", "start");
	private static final Set<String> START_PROCESS_OPTIONS_WITHOUT_VALUE = Set.of("-wait", "-nonewwindow", "-passthru",
			"-loaduserprofile", "-usenewenvironment");

	/** In a batch file, the loop "for" can have a command in quotes. All other values are not commands. */
	private static final Pattern LOOP_VALUES = Pattern
			.compile("(?i)(?<=\\sin)[ \\t]*\\((?:(['`])(?<command>[^\\r\\n]*)\\1|[^()\\r\\n]*)\\)");

	/** Text that a shell script gives to a command. The group is the text. */
	private static final Pattern HERE_DOCUMENT = Pattern.compile("(?m)(?<!<)<<(?!<)-?[ \\t]*\\\\?([\"']?)([A-Za-z_]\\w*)\\1"
			+ "[^\\r\\n]*+(?:\\r\\n|\\r|\\n)(?<text>(?s:.*?))^[ \\t]*\\2[ \\t]*$");

	private static final Pattern ASSIGNED_TEXT = Pattern.compile("(?s)\\w+\\+?=([\"'])(?<text>.*)\\1");

	/** The options of "java" with a value in the next word. */
	private static final Pattern CLASS_PATH = Pattern.compile("-cp|-classpath|--class-path");
	private static final Pattern OTHER_OPTION_WITH_VALUE = Pattern.compile("-p|-m|-d|--(module|module-path|upgrade-module-path"
			+ "|add-(modules|reads|exports|opens)|limit-modules|patch-module|enable-native-access|describe-module|source)");

	/** After one of these options, java starts no program. */
	private static final Set<String> VERSION_OPTIONS = Set.of("-version", "--version", "-fullversion");

	/** The main classes of Equinox, the jars that have them, and names that a copy of such a jar can have. */
	private static final Set<String> EQUINOX_CLASSES = Set.of("org.eclipse.core.runtime.adaptor.EclipseStarter",
			"org.eclipse.equinox.launcher.Main", "org.eclipse.core.launcher.Main");
	private static final Pattern EQUINOX_JAR = Pattern.compile("org\\.eclipse\\.(osgi|equinox\\.launcher)([_-]|\\.jar)");
	private static final Pattern SIMILAR_NAME = Pattern.compile("(?i)osgi|equinox|^startup\\.jar$");

	/** A word that can have any text when the script runs. "@" is before a file with arguments. */
	private static final Pattern VARIABLE = Pattern.compile("[$%!*?]|^@");

	private enum Context {
		COMMAND,
		/** After an open quote. The check can be wrong about its end, so it searches this part like commands. */
		PERHAPS_TEXT,
		/** The script perhaps only shows or writes this part. Not each "java" in it is a command. */
		TEXT
	}

	private record Word(String raw, int position) {

		int end() {
			return position + raw.length();
		}
	}

	private final ScriptLanguage language;
	private final String text;

	/** The commands by their position in the text. */
	private final Map<Integer, Answer> found = new TreeMap<>();

	/** The quote of a text that started in a line before, or 0. */
	private char openQuote;

	/** All changes of the text keep the positions of the programs. */
	private JavaCommandSearch(ScriptLanguage language, String script) {
		this.language = language;
		String joined = language.nextLine.matcher(script).replaceAll(end -> " ".repeat(end.group().length()));
		text = language == ScriptLanguage.BATCH
				? LOOP_VALUES.matcher(joined).replaceAll(values -> Matcher.quoteReplacement(separated(values))) : joined;
	}

	/** Makes a separate command from the values of a loop. In them, "^" is before each operator. */
	private static String separated(MatchResult values) {
		String command = values.group("command");
		String separated = command == null ? "&" : " ".repeat(values.start("command") - values.start() - 1) + "&"
				+ command.replaceAll("\\^(?=[<>&|])", "") + "&";
		return separated + " ".repeat(values.group().length() - separated.length());
	}

	/** Returns null if the check could not read the script, or does not know its language. */
	static List<JavaCommand> run(StartFileText script) {
		ScriptLanguage language = ScriptLanguage.of(script);
		if (script.text == null || language == null) {
			return null;
		}
		JavaCommandSearch search = new JavaCommandSearch(language, script.text);
		int from = 0;
		if (language == ScriptLanguage.SHELL) {
			for (Matcher document = HERE_DOCUMENT.matcher(search.text); document.find(); from = document.end()) {
				search.commands(from, document.start("text"), Context.COMMAND);
				search.inside(document.start("text"), document.end("text"), Context.TEXT);
			}
		}
		search.commands(from, search.text.length(), Context.COMMAND);
		return search.found.entrySet().stream().map(c -> new JavaCommand(script.line(c.getKey()), c.getValue())).toList();
	}

	/** Searches a part that has its own quotes. It can be empty, for example after a quote that has no end. */
	private void inside(int from, int to, Context context) {
		if (from >= to) {
			return;
		}
		Context inner = context(context);
		char outer = openQuote;
		openQuote = 0;
		commands(from, to, inner);
		openQuote = outer;
	}

	private Context context(Context outer) {
		return outer == Context.COMMAND && openQuote != 0 ? Context.PERHAPS_TEXT : outer;
	}

	private void commands(int from, int to, Context outer) {
		List<Word> words = new ArrayList<>();
		String before = "";
		Context context = context(outer);
		int blocks = 0;
		for (Matcher part = language.part.matcher(text).region(from, to); part.find();) {
			String word = part.group("word");
			String end = part.group("end");
			if (word != null) {
				words.add(new Word(word, part.start()));
				findOpenQuote(word);
				Matcher assigned = ASSIGNED_TEXT.matcher(word);
				if (language == ScriptLanguage.SHELL && assigned.matches()) {
					inside(part.start() + assigned.start("text"), part.start() + assigned.end("text"), Context.TEXT);
				}
			} else if (end != null && !isPartOfCommand(end, words, before, blocks)) {
				command(words, before, context(context));
				before = (text.startsWith("=(", part.start() - 1) ? "=" : "") + end;
				blocks += end.equals("(") ? 1 : end.equals(")") ? -1 : 0;
				words.clear();
				context = context(outer);
			}
			for (Matcher inner = language.innerCommand.matcher(text).region(part.start(), part.end()); inner.find();) {
				inside(inner.start() + (text.startsWith("$(", inner.start()) ? 2 : 1), inner.end() - 1, outer);
			}
		}
		command(words, before, context(context));
	}

	/** In a batch file, a text in quotes has only one line. */
	private void findOpenQuote(String word) {
		if (language == ScriptLanguage.BATCH) {
			return;
		}
		for (char c : language.closedQuotes.matcher(word).replaceAll("").toCharArray()) {
			if (c == openQuote) {
				openQuote = 0;
			} else if (openQuote == 0 && (c == '"' || c == '\'')) {
				openQuote = c;
			}
		}
	}

	/** In a batch file, parentheses are normal characters after the name of a program. An array can have several lines. */
	private boolean isPartOfCommand(String end, List<Word> words, String before, int blocks) {
		return language == ScriptLanguage.BATCH
				? end.equals("(") && program(words) < words.size() || end.equals(")") && blocks == 0
				: before.equals("=(") && end.isBlank();
	}

	/** @param before the characters that end the command before this one. "=(" is the start of an array. */
	private void command(List<Word> words, String before, Context context) {
		int program = program(words);
		if (program >= words.size()) {
			return;
		}
		Word java = words.get(program);
		String name = name(java);
		List<String> starters = words.subList(0, program).stream().map(this::name).toList();
		List<String> arguments = words.subList(program + 1, words.size()).stream().map(this::plain).toList();
		boolean startProcess = language == ScriptLanguage.POWERSHELL && starters.stream().anyMatch(START_PROCESS::contains);
		boolean started = startProcess || starters.stream().anyMatch(s -> isStarter(s) || s.equals("."));
		boolean quoted = isQuoted(java);
		boolean variable = COMPUTED.matcher(fileName(plain(java))).matches();
		if (language == ScriptLanguage.POWERSHELL && !started && !before.equals("&") && (quoted || variable)) {
			// PowerShell starts such a program only after an operator. Without one, it is a value.
			if (quoted) {
				inside(java.position + 1, java.end() - 1, Context.TEXT);
			}
		} else if (language == ScriptLanguage.BATCH && name.equals("set")) {
			assignedText(words.subList(program, words.size()));
		} else if (isJava(java, name, variable, arguments, context == Context.TEXT, before.equals("=("))) {
			Answer answer = startProcess || arguments.isEmpty() ? Answer.UNKNOWN : startsEquinox(arguments);
			found.put(java.position, context == Context.COMMAND ? answer : notYes(answer));
		} else if (started && quoted) {
			inside(java.position + 1, java.end() - 1, context);
		} else if (!TEXT_PROGRAMS.contains(name)) {
			argumentsOfOtherProgram(words.subList(program + 1, words.size()), context);
		}
	}

	/** A program that the search does not know can start java with its arguments. */
	private void argumentsOfOtherProgram(List<Word> words, Context context) {
		for (int i = 0; i < words.size(); i++) {
			Word word = words.get(i);
			if (JAVA.matcher(name(word)).matches()) {
				List<String> arguments = words.subList(i + 1, words.size()).stream().map(this::plain).toList();
				if (context != Context.TEXT && nameAProgram(arguments)) {
					found.put(word.position, notYes(startsEquinox(arguments)));
					return;
				}
			} else if (isQuoted(word)) {
				inside(word.position + 1, word.end() - 1, Context.TEXT);
			}
		}
	}

	private static Answer notYes(Answer answer) {
		return answer == Answer.YES ? Answer.UNKNOWN : answer;
	}

	private static boolean isQuoted(Word word) {
		return "\"'".indexOf(word.raw.charAt(0)) >= 0;
	}

	/** True for arguments that only java has. */
	private static boolean nameAProgram(List<String> arguments) {
		return arguments.stream()
				.anyMatch(a -> a.equals("-jar") || CLASS_PATH.matcher(a).matches() || EQUINOX_CLASSES.contains(a));
	}

	/** Without arguments, java starts nothing. The word is then usually something else, for example a case. */
	private boolean isJava(Word word, String name, boolean variable, List<String> arguments, boolean isText, boolean array) {
		if (!isText && !array && language.javaVariable.matcher(word.raw).matches()) {
			return true;
		} else if (JAVA.matcher(name).matches()) {
			return !arguments.isEmpty()
					&& (!isText || arguments.get(0).startsWith("-") || VARIABLE.matcher(arguments.get(0)).lookingAt());
		}
		return variable && nameAProgram(arguments);
	}

	/** The command "set" of a batch file. It can have quotes around the name and the text. */
	private void assignedText(List<Word> words) {
		Word last = words.get(words.size() - 1);
		int from = text.indexOf('=', words.get(0).end()) + 1;
		int to = last.end() - (words.size() > 1 && words.get(1).raw.startsWith("\"") && last.raw.endsWith("\"") ? 1 : 0);
		if (from > 0) {
			inside(from, to, Context.TEXT);
		}
	}

	/** The word without quotes. "$" is in place of each part that only the language knows. */
	private String plain(Word word) {
		String known = language == ScriptLanguage.BATCH
				? word.raw.replaceFirst("(?i)%comspec%", "cmd").replaceFirst("(?i)%~dp0", "\\$/") : word.raw;
		String unquoted = language.quote.matcher(language.value.matcher(known).replaceAll("\\$")).replaceAll("");
		return language.escape.matcher(unquoted).replaceAll("$1");
	}

	/** The word as the name of a program or option. In a batch file, "@" can be before it. */
	private String name(Word word) {
		return plain(word).toLowerCase(Locale.ROOT).replaceFirst("^(@|(/usr)?/bin/|/usr/libexec/)", "");
	}

	private static boolean isStarter(String name) {
		return SHELL_STARTERS.contains(name) || WINDOWS_STARTERS.contains(name);
	}

	/** The index of the program that a command starts. It can be more than the number of words. */
	private int program(List<Word> words) {
		boolean powerShell = language == ScriptLanguage.POWERSHELL;
		int i = 0;
		while (i < words.size()) {
			String name = name(words.get(i));
			if (name.equals("function") || powerShell && i + 1 < words.size() && words.get(i + 1).raw.equals("=")) {
				i += 2;
			} else if (powerShell && START_PROCESS.contains(name)) {
				return programOfStartProcess(words, i + 1);
			} else if (name.equals("if") && language == ScriptLanguage.BATCH) {
				i = afterCondition(words, i + 1);
			} else if (isStarter(name)) {
				i = afterOptions(name, words, i + 1);
			} else if (KEYWORDS.contains(name) || powerShell && name.equals(".") || ASSIGNMENT.matcher(name).matches()) {
				i++;
			} else {
				break;
			}
		}
		return i;
	}

	private int programOfStartProcess(List<Word> words, int first) {
		List<String> names = words.stream().map(this::name).toList();
		int i = names.indexOf("-filepath") + 1;
		if (i == 0) {
			for (i = first; i < names.size() && names.get(i).startsWith("-");) {
				i += START_PROCESS_OPTIONS_WITHOUT_VALUE.contains(names.get(i)) ? 1 : 2;
			}
		}
		return i;
	}

	private int afterOptions(String starter, List<Word> words, int first) {
		String option = WINDOWS_STARTERS.contains(starter) ? "/" : "-";
		boolean title = starter.equals("start"); // the first word in quotes is the title of the window
		int i = first;
		while (i < words.size()) {
			String command = starter + " " + name(words.get(i));
			if (command.equals("command -v")) {
				return words.size(); // it only looks for the program
			} else if (title && words.get(i).raw.startsWith("\"")) {
				title = false;
				i++;
			} else if (plain(words.get(i)).startsWith(option)) {
				i += STARTER_OPTIONS_WITH_VALUE.contains(command) ? 2 : 1;
			} else {
				break;
			}
		}
		return i;
	}

	/** Only for batch files. In the other languages, a condition is a command or is in parentheses. */
	private int afterCondition(List<Word> words, int first) {
		int i = first;
		while (i < words.size() && Set.of("/i", "not").contains(name(words.get(i)))) {
			i++;
		}
		if (i + 1 >= words.size() || CONDITIONS_WITH_VALUE.contains(name(words.get(i)))) {
			return i + 2;
		}
		String left = words.get(i).raw;
		String operator = words.get(i + 1).raw;
		return left.contains("==") && !left.endsWith("==") ? i + 1
				: left.contains("==") || operator.startsWith("==") && operator.length() > 2 ? i + 2 : i + 3;
	}

	private static Answer startsEquinox(List<String> arguments) {
		Answer classPath = Answer.UNKNOWN; // the script or the computer can set the variable CLASSPATH
		boolean variable = false;
		for (int i = 0; i < arguments.size(); i++) {
			String argument = arguments.get(i);
			String next = i + 1 < arguments.size() ? arguments.get(i + 1) : "$";
			if (argument.equals("-jar")) {
				return ofFile(next);
			} else if (VERSION_OPTIONS.contains(argument)) {
				return Answer.NO;
			} else if (CLASS_PATH.matcher(argument).matches()) {
				classPath = Stream.of(next.split("[:;]")).allMatch(file -> ofFile(file) == Answer.NO)
						? Answer.NO : Answer.UNKNOWN;
				i++;
			} else if (OTHER_OPTION_WITH_VALUE.matcher(argument).matches()) {
				i++;
			} else if (VARIABLE.matcher(argument).find() && !argument.startsWith("-")) {
				variable = true; // it can have options, or the main class
			} else if (!argument.startsWith("-")) {
				return EQUINOX_CLASSES.contains(argument) ? Answer.YES : variable ? Answer.UNKNOWN : classPath;
			}
		}
		return variable ? Answer.UNKNOWN : Answer.NO;
	}

	private static String fileName(String path) {
		return path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
	}

	private static Answer ofFile(String file) {
		String name = fileName(file);
		return EQUINOX_JAR.matcher(name).lookingAt() ? Answer.YES
				: VARIABLE.matcher(name).find() || SIMILAR_NAME.matcher(name).find() ? Answer.UNKNOWN : Answer.NO;
	}
}
