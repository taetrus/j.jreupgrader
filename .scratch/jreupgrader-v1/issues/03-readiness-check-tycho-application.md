# 03: Readiness check for a Tycho application

**What to build:** A developer runs the same readiness check on a Tycho application. The Maven modules decide which bundles belong to it. If the developer also gives a workspace, the report shows each difference between the two, so that no bundle is skipped silently.

**Blocked by:** 02 (Readiness check for a PDE application)

**Status:** ready-for-agent

**Spec:** user stories 4, 6 and 7

- [ ] The report says that this is a Tycho application, and lists each bundle from the Maven modules, including nested modules.
- [ ] The workspace is optional. With a workspace, the report lists bundles that are only in Maven and bundles that are only in the workspace.
- [ ] The report gives the Tycho version, also when a property sets it, and says if that version is known to build for Java 21. Tycho 4.0.13 and 5.0.4 are known to work. For a version that nobody tested, the report says so and does not guess.
- [ ] The report lists each product file as a way to start the application.
- [ ] The Equinox version comes from the target platform, including a target platform that gets its bundles from Maven or from a p2 site. This is also for a PDE application, because ticket 02 reads only bundles in folders.
- [ ] The check does not need public internet access and does not run a Maven build. If it cannot find something without a build, the report says what is missing.
- [ ] The check runs on a clone of `p.osgi.ds` with its workspace. It finds 17 bundles, the 10 bundles that the workspace does not have, and 5 product files, or this ticket explains the difference.
- [ ] The README describes the check for a Tycho application.
- [ ] The section "Not checked yet" of the report no longer lists what this ticket adds.
