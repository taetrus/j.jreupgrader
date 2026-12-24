package com.kk.jreupgrader.check;

/**
 * One use of a JDK API or a JVM option. The summary compares the names of a fact with its lists, and does not use the text of
 * a finding.
 *
 * @param owner the bundle with the use. Null for a JVM option.
 * @param name  the option, or the API in the form of the lists: "javax/xml/bind/JAXBContext", "java/lang/Thread.stop", or
 *              "javax/xml/bind/" for a package
 */
record Fact(Owner owner, String name) {

	boolean isOption() {
		return owner == null;
	}

	/** {@code application} is false for a third-party bundle. */
	record Owner(String bsn, String version, boolean application) {
	}
}
