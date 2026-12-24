package com.kk.jreupgrader;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** A different private marker for each place that the check reads. No marker is a part of another one. */
final class Markers {

	private final Set<String> inTheReport = new LinkedHashSet<>();

	/** A marker that the full report shows. This proves that the check read the place. */
	String in(String place) {
		String marker = hidden(place);
		inTheReport.add(marker);
		return marker;
	}

	/** A marker in a place that the full report does not show, for example the value of an option. */
	String hidden(String place) {
		return "zq" + place + "qz";
	}

	/** The markers that are not in the full report, but must be there. */
	List<String> missingIn(String report) {
		return inTheReport.stream().filter(marker -> !report.contains(marker)).toList();
	}

	/** The lines of the summary that have a marker, or a part of one. */
	static List<String> linesWithMarkers(String summary) {
		return summary.lines().filter(line -> line.toLowerCase(Locale.ROOT).matches(".*(zq|qz).*")).toList();
	}
}
