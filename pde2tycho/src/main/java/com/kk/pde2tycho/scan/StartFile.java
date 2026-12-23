package com.kk.pde2tycho.scan;

import java.nio.file.Path;

/** A launch configuration or product file. {@code type} is the launch configuration type id, or {@link #PRODUCT}. */
public record StartFile(Path file, String type) {

	public static final String PRODUCT = "product";

	/** The name that Eclipse shows: the file name without its extension. */
	public String name() {
		return file.getFileName().toString().replaceFirst("\\.[^.]*$", "");
	}
}
