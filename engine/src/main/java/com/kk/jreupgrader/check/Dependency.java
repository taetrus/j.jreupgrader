package com.kk.jreupgrader.check;

import java.util.Set;

/**
 * A dependency in a POM or in a target file.
 *
 * @param version    empty if the POMs on this computer do not give it
 * @param exclusions the artifacts that Maven must not add for this dependency, as groupId:artifactId. A part can be *.
 */
record Dependency(String groupId, String artifactId, String version, String type, String classifier, String scope,
		boolean optional, Set<String> exclusions) {

	/** Maven uses only one version of the artifacts with the same key. */
	String key() {
		return groupId + ":" + artifactId + (classifier.isEmpty() ? "" : ":" + classifier);
	}

	/** The end of the file name in a Maven repository, after the version. */
	String fileEnding(String extension) {
		return (classifier.isEmpty() ? "" : "-" + classifier) + extension;
	}

	/** The name as developers write it. */
	String coordinates() {
		return key() + ":" + (version.isEmpty() ? "?" : version);
	}

	Dependency withVersion(String other) {
		return new Dependency(groupId, artifactId, other, type, classifier, scope, optional, exclusions);
	}

	boolean isExcludedBy(Set<String> excluded) {
		return excluded.contains(groupId + ":" + artifactId) || excluded.contains(groupId + ":*") || excluded.contains("*:*");
	}
}
