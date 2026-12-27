# 13: Separate the target bundles that are not in use, from launch configurations

**What to build:** The report shows the problems in target bundles that no way to start contains in a separate section. They do not count as blockers. This ticket reads the bundles of launch configurations. Ticket 14 adds product files.

**Blocked by:** 10 (Use the agreed terms in the report)

**Status:** resolved

**Spec:** user story 81; "Which bundles belong to an application" in the implementation decisions; build step 3

- [x] A target bundle is in use if at least one way to start contains it. The check reads the bundle lists of the launch configurations, also those in the format of old Eclipse versions.
- [x] If a launch configuration names a version of a bundle, only this version is in use. If it names no version, each version of the bundle in the target platform is in use.
- [x] If the check cannot know what a way to start contains, all target bundles are in use, and the report says which file is the reason. This includes a launch configuration that selects all bundles, one that lets Eclipse add the required bundles at the start, and each product file until ticket 14 is done. It is the same if the application has no way to start.
- [x] Problems in target bundles that are not in use are in their own section of the report. The numbers of blockers, needed changes and information do not include them.
- [x] In the JSON file, a program can see for each finding and each target bundle if it is in use. The `id` values do not change.
- [x] The findings `default-charset` and `locale-data` count the calls in target bundles that are not in use separately.
- [x] Only a target bundle in use can provide a missing package for another bundle. If the only provider is not in use, the problem is not `api-provided`.
- [x] An Equinox or a security manager in a target bundle that is not in use does not cause a finding that blocks the upgrade or needs a change.
- [x] The summary has the number of target bundles in use and not in use, and shows the APIs of the two groups separately. It still has only permitted information.
- [x] A test has a target bundle with a missing API that is in use, and one that is not in use. Only the first one blocks the upgrade.
- [x] `engine/tools/CheckRealBundles.java` finds no new problem.
- [x] The README describes the section and the rule.

## Comments

### 2026-12-27: result

The report and the summary have the section "Problems in target bundles that are not in use". In the JSON file, each finding has `inUse`, and the new list `targetBundles` has it for each target bundle. The section "Target bundles in use" in the README describes the rule. The new classes are:

| Class | Purpose |
|---|---|
| `LaunchAttributes` | Reads the attributes of a launch configuration. This code was in `LaunchReader` before. |
| `StartContents` | The bundles that one way to start contains, or the reason why the check does not know them. |
| `BundlesInUse` | Decides for each target bundle if it is in use. |

Decisions that the ticket did not have:

- The `severity` of a finding does not depend on `inUse`. A program must read both.
- The new finding `bundles-in-use-not-known` gives the reason, and the start file if there is one. It is only there if the application has target bundles.
- `org.eclipse.osgi`, `org.eclipse.equinox.launcher` and the bundles that Eclipse can add to an old launch configuration are in use, also if the list does not have them.
- A bundle that the launch configuration takes from the workspace is not a target bundle. If the application has no project with this name, the target bundle with the name is in use.
- If the target platform does not have the version that the launch configuration names, each version of the bundle is in use.
- A launch group contains what its launch configurations contain. If one of them is not a way to start, for example a JUnit test, all target bundles are in use.
- It is the same if the arguments `-configuration` or `-Dosgi.bundles` can replace the list of a launch configuration.
- It is the same if the check could not read a start file.
- If a target bundle that is missing on this computer comes from Maven, the check does not know its name. So it is in use. It is the same for a jar without a manifest, if the target file gives the bundle a name.
- If only target bundles that are not in use have a missing API, the finding `api-gone` or `import-gone` names them.

Facts from runs on macOS:

- A separate script read 48 real launch configurations and applied the same rules. For each one, its result was the same as in the report: the bundles in use, or the reason. 7 have a list that the check can use, for 9 the check does not know the bundles, and 32 are not a way to start.
- 5 of these 9 let Eclipse add the required bundles at the start. Ticket 14 covers this case.
- Equinox 3.24.200 started with a list that had one bundle. With `-configuration` or `-Dosgi.bundles` in addition, it installed only the bundle of the other list.
- We used the list of one real launch configuration with the 2,104 bundles of an Eclipse installation as the target platform. 13 bundles were in use. The report had no blocker, and 35 findings were in the new section. 15 of them have the severity `blocks`.
- `engine/tools/CheckRealBundles.java` ran on `p.osgi.ds`, on `g.greet.tycho`, on the Eclipse workspaces of two applications and on an Eclipse installation. It found no problem.
- In these applications, each target bundle is in use. `p.osgi.ds` and `g.greet.tycho` have product files, so the check does not know the bundles. The list in the workspace of `g.greet.pde` has all 10 target bundles.

The review found three cases in which a bundle was wrongly "not in use": a launch group with a JUnit test, the two arguments, and a jar with its own name in the target file. All three have a test now.

Limits:

- The rules for launch configurations come from the source code of PDE 3.10.0 and 3.13.700. We did not compare them with a running Eclipse.
- The first real application has only a product file, so all of its target bundles are in use until ticket 14.
- The check does not know the target bundles that the application installs while it runs, or that only a file contains that is not in the list of ways to start.
- On Windows, only the tests of the build ran. They passed in GitHub Actions on 2026-12-27. A real application is not tested there.
