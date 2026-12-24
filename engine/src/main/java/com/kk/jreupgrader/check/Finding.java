package com.kk.jreupgrader.check;

import java.util.List;

/**
 * One result of the readiness check.
 *
 * @param uses  empty if the text says all
 * @param facts what the summary can use, because {@code text} and {@code uses} are private
 */
record Finding(FindingType type, String text, List<Use> uses, List<Fact> facts) {

	Finding(FindingType type, String text) {
		this(type, text, List.of());
	}

	Finding(FindingType type, String text, List<Use> uses) {
		this(type, text, uses, List.of());
	}

	Severity severity() {
		return type.severity;
	}
}
