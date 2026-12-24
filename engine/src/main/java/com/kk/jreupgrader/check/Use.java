package com.kk.jreupgrader.check;

import java.util.List;

/**
 * A part of a finding: the classes that use an API. {@code name} is the API, or a bundle if the text names the API. For a
 * finding that only lists bundles, there are no classes.
 */
record Use(String name, List<String> classes) {
}
