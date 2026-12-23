package com.kk.jreupgrader.check;

/** How a finding affects the upgrade, the most serious first. */
public enum Severity {
	BLOCKS("Blocks the upgrade", "blocks"), NEEDS_CHANGE("Needs a change", "needs-change"),
	INFORMATION("For information", "information");

	final String title;
	final String id;

	Severity(String title, String id) {
		this.title = title;
		this.id = id;
	}
}
