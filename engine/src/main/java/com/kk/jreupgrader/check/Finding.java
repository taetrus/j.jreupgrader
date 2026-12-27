package com.kk.jreupgrader.check;

import java.util.List;

/**
 * One result of the readiness check.
 *
 * @param uses  can be empty if the text says all
 * @param facts what the summary can use, because {@code text} and {@code uses} are private
 * @param inUse false if the finding is about target bundles that are not in use. It then does not affect the upgrade.
 */
record Finding(FindingType type, String text, List<Use> uses, List<Fact> facts, boolean inUse) {

	Finding(FindingType type, String text) {
		this(type, text, List.of());
	}

	Finding(FindingType type, String text, List<Use> uses) {
		this(type, text, uses, List.of());
	}

	Finding(FindingType type, String text, List<Use> uses, List<Fact> facts) {
		this(type, text, uses, facts, true);
	}

	Finding withInUse(boolean inUse) {
		return new Finding(type, text, uses, facts, inUse);
	}

	Severity severity() {
		return type.severity;
	}
}
