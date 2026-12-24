package com.kk.jreupgrader.check;

import java.nio.file.Path;
import java.util.List;

/**
 * Where the bundles of an application come from.
 *
 * @param mavenBuilds the root folder of the Maven build. Empty for a PDE application.
 * @param workspace   null if the developer gave only a Maven build
 */
record ApplicationSource(List<Path> mavenBuilds, List<String> tychoVersions, Path workspace) {

	boolean isTycho() {
		return !mavenBuilds.isEmpty();
	}
}
