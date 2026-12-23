package com.kk.jreupgrader.check;

/** One result of the readiness check. */
record Finding(FindingType type, String text) {

	Severity severity() {
		return type.severity;
	}
}
