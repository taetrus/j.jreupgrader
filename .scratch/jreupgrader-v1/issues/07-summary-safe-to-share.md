# 07: Summary that is safe to share

**What to build:** The readiness check writes a second file, a short summary that a developer can share without private names or code. The full report stays private. The summary has enough information to decide which problems the quirks application needs.

**Blocked by:** 03 (Readiness check for a Tycho application), 04 (Find APIs that Java 21 lacks or blocks), 05 (Find silent behaviour changes), 06 (Find JVM options that Java 21 refuses)

**Status:** ready-for-agent

**Spec:** user story 15

- [ ] The summary has only counts, JDK API names, JVM option names, tool versions, and names and versions of known public bundles.
- [ ] It has no names of the application, its bundles, packages, classes, files, folders, users or computers, and no source code or option values.
- [ ] A third-party bundle is named only if its symbolic name matches a list of known public vendors. All others are only counted, as "other bundles".
- [ ] The summary is built from a list of permitted information. It is not the full report with parts removed.
- [ ] A test puts a private marker in every place that the check reads: bundle, package, class, file, folder and launch names, option values, versions, and damaged files. No marker is in the summary.
- [ ] A new kind of finding is not in the summary until somebody permits it.
- [ ] The summary is plain text and short enough to read completely before sharing it.
- [ ] The two files have clearly different names, and the full report says at the top that it is private.
- [ ] The README describes both files, and says that the developer must read the summary and decide if it can be shared.
