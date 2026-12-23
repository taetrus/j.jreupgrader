package com.kk.jreupgrader.check;

import java.util.Locale;

/** The kinds of finding. Each kind always has the same severity. The README explains each one. */
enum FindingType {
	EQUINOX_TOO_OLD(Severity.BLOCKS),
	API_GONE(Severity.BLOCKS),
	IMPORT_GONE(Severity.BLOCKS),
	API_NOT_IMPORTED(Severity.NEEDS_CHANGE),
	API_REFUSED(Severity.NEEDS_CHANGE),
	JAVASCRIPT_ENGINE(Severity.NEEDS_CHANGE),
	JDK_INTERNAL_BLOCKED(Severity.NEEDS_CHANGE),
	SECURITY_MANAGER_SET(Severity.NEEDS_CHANGE),
	EQUINOX_TOO_OLD_FOR_SECURITY_MANAGER(Severity.NEEDS_CHANGE),
	EQUINOX_NOT_FOUND(Severity.NEEDS_CHANGE),
	EQUINOX_SEVERAL_VERSIONS(Severity.NEEDS_CHANGE),
	EQUINOX_VERSION_UNREADABLE(Severity.NEEDS_CHANGE),
	EXECUTION_ENVIRONMENT(Severity.NEEDS_CHANGE),
	UNREADABLE_PROJECT(Severity.NEEDS_CHANGE),
	UNREADABLE_TARGET_PLATFORM(Severity.NEEDS_CHANGE),
	UNREADABLE_START_FILE(Severity.NEEDS_CHANGE),
	UNREADABLE_CLASSES(Severity.NEEDS_CHANGE),
	NOT_COMPILED(Severity.NEEDS_CHANGE),
	NO_CLASSES(Severity.INFORMATION),
	API_PROVIDED(Severity.INFORMATION),
	API_GONE_HANDLED(Severity.INFORMATION),
	SCRIPT_ENGINE_UNKNOWN(Severity.INFORMATION),
	SECURITY_MANAGER_USED(Severity.INFORMATION),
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
