package com.kk.pde2tycho.scan;

/** Something in the workspace that a scan could not read. The scan continued without it. */
public record Unread(Kind kind, String text) {

	public enum Kind {
		PROJECT, TARGET_PLATFORM,
		/** The target platform that only the workspace uses, and not the Maven build. */
		WORKSPACE_TARGET_PLATFORM, START_FILE
	}
}
