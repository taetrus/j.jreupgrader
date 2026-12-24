package com.kk.pde2tycho.scan;

import java.nio.file.Path;

/**
 * A file that starts the application, or that can start it. {@code type} is the launch configuration type id, or one of the
 * constants.
 */
public record StartFile(Path file, String type) {

	public static final String PRODUCT = "product";

	/** An .ini file. The native launcher of Eclipse reads its JVM options from such a file. */
	public static final String INI = "ini";

	/** A script for Windows or macOS. The scan does not know if it starts the application. */
	public static final String SCRIPT = "script";

	/** The name that Eclipse shows: the file name without its extension. */
	public String name() {
		return file.getFileName().toString().replaceFirst("\\.[^.]*$", "");
	}

	public boolean isLaunch() {
		return !type.equals(PRODUCT) && !type.equals(INI) && !type.equals(SCRIPT);
	}
}
