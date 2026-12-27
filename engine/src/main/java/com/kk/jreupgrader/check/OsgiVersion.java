package com.kk.jreupgrader.check;

import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The version of a bundle. The order ignores the qualifier, except with {@link #WITH_QUALIFIER}. {@code text} is the
 * version as the bundle has it.
 */
record OsgiVersion(int major, int minor, int micro, String qualifier, String text) implements Comparable<OsgiVersion> {

	private static final Pattern FORMAT = Pattern
			.compile("(\\d{1,9})(?:\\.(\\d{1,9})(?:\\.(\\d{1,9})(?:\\.([\\w-]+))?)?)?");
	private static final Comparator<OsgiVersion> ORDER = Comparator.comparingInt(OsgiVersion::major)
			.thenComparingInt(OsgiVersion::minor).thenComparingInt(OsgiVersion::micro);
	static final Comparator<OsgiVersion> WITH_QUALIFIER = ORDER.thenComparing(OsgiVersion::qualifier);

	/** Returns null if the text is not a version. */
	static OsgiVersion parse(String text) {
		Matcher m = FORMAT.matcher(text);
		return m.matches() ? new OsgiVersion(number(m.group(1)), number(m.group(2)), number(m.group(3)),
				m.group(4) == null ? "" : m.group(4), text) : null;
	}

	/** True for 1.0 and 1.0.0, but not for two different qualifiers. */
	static boolean isSame(String a, String b) {
		OsgiVersion first = parse(a);
		OsgiVersion second = parse(b);
		return first == null || second == null ? a.equals(b) : WITH_QUALIFIER.compare(first, second) == 0;
	}

	private static int number(String digits) {
		return digits == null ? 0 : Integer.parseInt(digits);
	}

	@Override
	public int compareTo(OsgiVersion other) {
		return ORDER.compare(this, other);
	}
}
