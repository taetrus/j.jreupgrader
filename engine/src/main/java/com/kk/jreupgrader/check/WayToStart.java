package com.kk.jreupgrader.check;

import com.kk.pde2tycho.scan.LaunchAttributes;
import com.kk.pde2tycho.scan.StartFile;

/** A launch configuration or product file that starts the application. {@code type} is the text for the report. */
record WayToStart(StartFile start, String type) {

	boolean isGroup() {
		return start.type().equals(LaunchAttributes.LAUNCH_GROUP);
	}

	String name() {
		return start.name();
	}

	String file() {
		return start.file().toString();
	}
}
