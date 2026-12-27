package com.kk.jreupgrader.check;

/**
 * One use of a JDK API or a JVM option. The summary compares the names of a fact with its lists, and does not use the text of
 * a finding.
 *
 * @param owner     the bundle or jar with the use. Null for a JVM option.
 * @param name      the option, or the API in the form of the lists: "javax/xml/bind/JAXBContext", "java/lang/Thread.stop", or
 *                  "javax/xml/bind/" for a package
 * @param givenBack true if the extension bundle will give a missing API back to the owner
 */
record Fact(Owner owner, String name, boolean givenBack) {

	Fact(Owner owner, String name) {
		this(owner, name, false);
	}

	boolean isOption() {
		return owner == null;
	}

	enum OwnerKind {
		BUNDLE_OF_APPLICATION,
		/** Only for a use that the report counts for the jar and not for its bundle. */
		JAR_OF_APPLICATION,
		TARGET_BUNDLE
	}

	/** For a jar inside a bundle, {@code bsn} also has the path of the jar, and {@code version} is empty. */
	record Owner(String bsn, String version, OwnerKind kind) {
	}
}
