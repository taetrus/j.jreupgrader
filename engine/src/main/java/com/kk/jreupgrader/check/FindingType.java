package com.kk.jreupgrader.check;

import java.util.Locale;

/** The kinds of finding. Each kind always has the same severity. The README explains each one. */
enum FindingType {
	EQUINOX_TOO_OLD(Severity.BLOCKS),
	EQUINOX_NOT_FOUND(Severity.NEEDS_CHANGE),
	EQUINOX_SEVERAL_VERSIONS(Severity.NEEDS_CHANGE),
	EQUINOX_VERSION_UNREADABLE(Severity.NEEDS_CHANGE),
	EXECUTION_ENVIRONMENT(Severity.NEEDS_CHANGE),
	UNREADABLE_PROJECT(Severity.NEEDS_CHANGE),
	UNREADABLE_TARGET_PLATFORM(Severity.NEEDS_CHANGE),
	UNREADABLE_START_FILE(Severity.NEEDS_CHANGE),
	TARGET_LOCATIONS_NOT_READ(Severity.INFORMATION),
	OTHER_LAUNCH(Severity.INFORMATION),
	MAVEN_BUILD(Severity.INFORMATION);

	final Severity severity;

	FindingType(Severity severity) {
		this.severity = severity;
	}

	/** The name in the JSON file. Programs use it, so do not change it. */
	String id() {
		return name().toLowerCase(Locale.ROOT).replace('_', '-');
	}
}
