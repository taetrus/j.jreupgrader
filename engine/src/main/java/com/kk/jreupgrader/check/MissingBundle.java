package com.kk.jreupgrader.check;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.kk.jreupgrader.check.P2Unit.Capability;
import com.kk.pde2tycho.scan.TargetBundle;

/**
 * A target bundle that is not on this computer.
 *
 * @param bsn      the name of the bundle, or of its Maven artifact if the check does not know the name of the bundle
 * @param provides what it has for other bundles, if the metadata of a p2 site gives this
 */
record MissingBundle(String bsn, String version, List<Capability> provides, boolean isNameKnown) {

	Set<String> packages() {
		return provides.stream().filter(c -> c.namespace().equals(P2Unit.PACKAGE)).map(Capability::name)
				.collect(Collectors.toSet());
	}

	TargetBundle withoutFile() {
		return new TargetBundle(null, bsn, version);
	}
}
