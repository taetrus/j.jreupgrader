# 13: Separate the target bundles that are not in use, from launch configurations

**What to build:** The report shows the problems in target bundles that no way to start contains in a separate section. They do not count as blockers. This ticket reads the bundles of launch configurations. Ticket 14 adds product files.

**Blocked by:** 10 (Use the agreed terms in the report)

**Status:** ready-for-agent

**Spec:** user story 81; "Which bundles belong to an application" in the implementation decisions; build step 3

- [ ] A target bundle is in use if at least one way to start contains it. The check reads the bundle lists of the launch configurations, also those in the format of old Eclipse versions.
- [ ] If a launch configuration names a version of a bundle, only this version is in use. If it names no version, each version of the bundle in the target platform is in use.
- [ ] If the check cannot know what a way to start contains, all target bundles are in use, and the report says which file is the reason. This includes a launch configuration that selects all bundles, one that lets Eclipse add the required bundles at the start, and each product file until ticket 14 is done. It is the same if the application has no way to start.
- [ ] Problems in target bundles that are not in use are in their own section of the report. The numbers of blockers, needed changes and information do not include them.
- [ ] In the JSON file, a program can see for each finding and each target bundle if it is in use. The `id` values do not change.
- [ ] The findings `default-charset` and `locale-data` count the calls in target bundles that are not in use separately.
- [ ] Only a target bundle in use can provide a missing package for another bundle. If the only provider is not in use, the problem is not `api-provided`.
- [ ] An Equinox or a security manager in a target bundle that is not in use does not cause a finding that blocks the upgrade or needs a change.
- [ ] The summary has the number of target bundles in use and not in use, and shows the APIs of the two groups separately. It still has only permitted information.
- [ ] A test has a target bundle with a missing API that is in use, and one that is not in use. Only the first one blocks the upgrade.
- [ ] `engine/tools/CheckRealBundles.java` finds no new problem.
- [ ] The README describes the section and the rule.
