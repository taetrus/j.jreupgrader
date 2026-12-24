package com.kk.jreupgrader.check;

import java.util.List;

/**
 * A part of a finding: the classes that use an API. {@code name} is the API, or a bundle if the text names the API. For
 * classes that Eclipse compiled with errors, it is the start of the error. A finding that only lists bundles, projects or
 * files has no classes.
 */
record Use(String name, List<String> classes) {
}
