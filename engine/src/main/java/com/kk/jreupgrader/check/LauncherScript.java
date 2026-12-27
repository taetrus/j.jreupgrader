package com.kk.jreupgrader.check;

import java.util.List;

/**
 * A script of the application. It is not a way to start, because the check does not know what it is for.
 *
 * @param javaCommands empty if there is none. The script can then start the launcher of the product. Null if the check did
 *                     not search the script.
 */
record LauncherScript(String file, List<JavaCommand> javaCommands) {

	/** @param line the line of the word "java", because its options come after it */
	record JavaCommand(int line, Answer startsEquinox) {
	}

	enum Answer {
		YES("yes", "yes"), NO("no", "no"),
		/** For example, the script has the name of the jar only in a variable. */
		UNKNOWN("unknown", "not known");

		final String id;
		final String text;

		Answer(String id, String text) {
			this.id = id;
			this.text = text;
		}
	}

	/** The upgrader changes only a script with the answer yes. */
	Answer exactlyOneStartsEquinox() {
		if (javaCommands == null) {
			return Answer.UNKNOWN;
		}
		long start = count(Answer.YES);
		return start > 1 ? Answer.NO : count(Answer.UNKNOWN) > 0 ? Answer.UNKNOWN : start == 1 ? Answer.YES : Answer.NO;
	}

	private long count(Answer answer) {
		return javaCommands.stream().filter(c -> c.startsEquinox() == answer).count();
	}
}
