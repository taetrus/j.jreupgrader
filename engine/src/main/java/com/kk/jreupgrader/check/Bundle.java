package com.kk.jreupgrader.check;

import java.util.List;

/** A bundle of the application, with all execution environments that it declares. */
record Bundle(String name, String version, List<String> executionEnvironments, String path) {
}
