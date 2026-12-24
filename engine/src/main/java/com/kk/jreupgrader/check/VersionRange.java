package com.kk.jreupgrader.check;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A range such as [1.0,2.0), in the form that OSGi, p2 and Maven have in common. A missing limit is null. */
record VersionRange(OsgiVersion low, boolean withLow, OsgiVersion high, boolean withHigh) {

	private static final Pattern FORMAT = Pattern.compile("([\\[(])\\s*([^,\\[\\]()]*?)\\s*(?:(,)\\s*([^,\\[\\]()]*?)\\s*)?([\\])])");

	/** One version without brackets is the lowest version. Returns null if the text is not a range that the check knows. */
	static VersionRange parse(String text) {
		Matcher m = FORMAT.matcher(text.trim());
		if (!m.matches()) {
			OsgiVersion low = OsgiVersion.parse(text.trim());
			return low == null ? null : new VersionRange(low, true, null, false);
		}
		OsgiVersion low = OsgiVersion.parse(m.group(2));
		OsgiVersion high = m.group(3) == null ? low : OsgiVersion.parse(m.group(4));
		boolean known = (low != null || m.group(2).isEmpty())
				&& (high != null || m.group(3) != null && m.group(4).isEmpty());
		return known ? new VersionRange(low, m.group(1).equals("["), high, m.group(5).equals("]")) : null;
	}

	boolean isExact() {
		return low != null && low.equals(high);
	}

	@Override
	public String toString() {
		return isExact() ? low.text()
				: (withLow ? "[" : "(") + (low == null ? "" : low.text()) + "," + (high == null ? "" : high.text())
						+ (withHigh ? "]" : ")");
	}

	boolean includes(OsgiVersion version) {
		int fromLow = low == null ? 1 : OsgiVersion.WITH_QUALIFIER.compare(version, low);
		int fromHigh = high == null ? -1 : OsgiVersion.WITH_QUALIFIER.compare(version, high);
		return (fromLow > 0 || fromLow == 0 && withLow) && (fromHigh < 0 || fromHigh == 0 && withHigh);
	}
}
