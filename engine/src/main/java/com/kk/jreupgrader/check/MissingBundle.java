package com.kk.jreupgrader.check;

import java.util.Set;

import com.kk.pde2tycho.scan.TargetBundle;

/**
 * A target bundle that is not on this computer.
 *
 * @param bsn      the name of the bundle, or of its Maven artifact if the check does not know the name of the bundle
 * @param packages the packages that it exports, if the metadata of a p2 site gives them
 */
record MissingBundle(String bsn, String version, Set<String> packages, boolean isNameKnown) {

	TargetBundle withoutFile() {
		return new TargetBundle(null, bsn, version);
	}
}
