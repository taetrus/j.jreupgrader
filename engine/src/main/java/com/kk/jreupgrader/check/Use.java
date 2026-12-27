package com.kk.jreupgrader.check;

import java.util.List;

/**
 * A part of a finding: the classes that use an API. {@code name} is the API, or a bundle if the text names the API. For
 * classes that Eclipse compiled with errors, it is the start of the error. For a JVM option, it is the option, and the
 * places in the file are in {@code classes}. A finding that only lists bundles, projects, folders or files has no
 * classes.
 *
 * @param givenBack true if the extension bundle will give a missing API back to the bundle
 */
record Use(String name, List<String> classes, boolean givenBack) {

	Use(String name, List<String> classes) {
		this(name, classes, false);
	}
}
