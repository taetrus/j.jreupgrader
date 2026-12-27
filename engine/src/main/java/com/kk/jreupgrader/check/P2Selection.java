package com.kk.jreupgrader.check;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.kk.jreupgrader.check.P2Unit.Capability;
import com.kk.jreupgrader.check.P2Unit.Requirement;

/**
 * Chooses the requested units, and all that those need. p2 finds the best solution for all requirements together. This can
 * take the highest version for each requirement, so a version can be different. It can also take each unit that p2 can choose.
 */
final class P2Selection {

	private record Provider(P2Unit unit, OsgiVersion version) {
	}

	private static final Comparator<Provider> HIGHEST = Comparator.comparing(Provider::version, OsgiVersion.WITH_QUALIFIER)
			.thenComparing(p -> p.unit.version(), OsgiVersion.WITH_QUALIFIER);

	private final boolean each;
	private final Map<String, List<Provider>> providers = new HashMap<>();
	private final Set<P2Unit> chosen = new LinkedHashSet<>();

	/** Requirements that no unit fulfils. */
	final Set<String> missing = new LinkedHashSet<>();

	// A requirement with one exact version leaves no choice, so it comes first. Often a chosen bundle also has the packages.
	private final Deque<Requirement> exact = new ArrayDeque<>();
	private final Deque<Requirement> ranges = new ArrayDeque<>();
	private final Deque<Requirement> packages = new ArrayDeque<>();

	/** @param each true to take each unit that fulfils a requirement, and not only the highest version */
	P2Selection(Collection<P2Unit> available, boolean each) {
		this.each = each;
		for (P2Unit unit : available) {
			if (P2Unit.isForOtherSystem(unit.filter())) {
				continue;
			}
			for (Capability c : unit.provides()) {
				providers.computeIfAbsent(c.namespace() + " " + c.name(), k -> new ArrayList<>())
						.add(new Provider(unit, c.version()));
			}
		}
	}

	Set<P2Unit> choose(Collection<P2Unit> requested) {
		requested.forEach(this::add);
		while (true) {
			Requirement next = !exact.isEmpty() ? exact.remove() : !ranges.isEmpty() ? ranges.remove() : packages.poll();
			if (next == null) {
				return chosen;
			}
			List<Provider> found = providers.getOrDefault(next.namespace() + " " + next.name(), List.of()).stream()
					.filter(p -> next.range().includes(p.version)).toList();
			if (found.isEmpty() && next.needsABundle() && !next.optional()) {
				missing.add(next.toString());
			} else if (each) {
				found.forEach(p -> add(p.unit));
			} else if (found.stream().noneMatch(p -> chosen.contains(p.unit))) {
				found.stream().max(HIGHEST).ifPresent(p -> add(p.unit));
			}
		}
	}

	private void add(P2Unit unit) {
		if (chosen.add(unit)) {
			for (Requirement r : unit.requires()) {
				(r.isPackage() ? packages : r.range().isExact() ? exact : ranges).add(r);
			}
		}
	}
}
