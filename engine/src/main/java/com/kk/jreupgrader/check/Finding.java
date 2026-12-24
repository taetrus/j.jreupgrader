package com.kk.jreupgrader.check;

import java.util.List;

/** One result of the readiness check. {@code uses} is empty if the text says all. */
record Finding(FindingType type, String text, List<Use> uses) {

	Finding(FindingType type, String text) {
		this(type, text, List.of());
	}

	Severity severity() {
		return type.severity;
	}
}
