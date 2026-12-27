package com.kk.jreupgrader.check;

import java.util.Set;

/**
 * A target bundle that is not on this computer.
 *
 * @param packages the packages that it exports, if the metadata of a p2 site gives them
 */
record MissingBundle(String bsn, String version, Set<String> packages) {
}
