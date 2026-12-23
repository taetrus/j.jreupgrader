package com.kk.jreupgrader.check;

import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The version of a bundle. The order ignores the qualifier. {@code text} is the version as the bundle has it. */
record OsgiVersion(int major, int minor, int micro, String text) implements Comparable<OsgiVersion> {

	private static final Pattern FORMAT = Pattern
			.compile("(\\d{1,9})(?:\\.(\\d{1,9})(?:\\.(\\d{1,9})(?:\\.[\\w-]+)?)?)?");
	private static final Comparator<OsgiVersion> ORDER = Comparator.comparingInt(OsgiVersion::major)
			.thenComparingInt(OsgiVersion::minor).thenComparingInt(OsgiVersion::micro);

	/** Returns null if the text is not a version. */
	static OsgiVersion parse(String text) {
		Matcher m = FORMAT.matcher(text);
		return m.matches() ? new OsgiVersion(number(m.group(1)), number(m.group(2)), number(m.group(3)), text) : null;
	}

	private static int number(String digits) {
		return digits == null ? 0 : Integer.parseInt(digits);
	}

	@Override
	public int compareTo(OsgiVersion other) {
		return ORDER.compare(this, other);
	}
}
