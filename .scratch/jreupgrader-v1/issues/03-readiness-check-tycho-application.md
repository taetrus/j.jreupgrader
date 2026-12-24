# 03: Readiness check for a Tycho application

**What to build:** A developer runs the same readiness check on a Tycho application. The Maven modules decide which bundles belong to it. If the developer also gives a workspace, the report shows each difference between the two, so that no bundle is skipped silently.

**Blocked by:** 02 (Readiness check for a PDE application)

**Status:** resolved

**Spec:** user stories 4, 6 and 7

- [x] The report says that this is a Tycho application, and lists each bundle from the Maven modules, including nested modules.
- [x] The workspace is optional. With a workspace, the report lists bundles that are only in Maven and bundles that are only in the workspace.
- [x] The report gives the Tycho version, also when a property sets it, and says if that version is known to build for Java 21. Tycho 4.0.13 and 5.0.4 are known to work. For a version that nobody tested, the report says so and does not guess.
- [x] The report lists each product file as a way to start the application.
- [x] The Equinox version comes from the target platform, including a target platform that gets its bundles from Maven or from a p2 site. This is also for a PDE application, because ticket 02 reads only bundles in folders.
- [x] The check does not need public internet access and does not run a Maven build. If it cannot find something without a build, the report says what is missing.
- [x] The check runs on a clone of `p.osgi.ds` with its workspace. It finds 17 bundles, the 10 bundles that the workspace does not have, and 5 product files, or this ticket explains the difference.
- [x] The README describes the check for a Tycho application.
- [x] The section "Not checked yet" of the report no longer lists what this ticket adds.

## Comments

### 2026-12-24: result

The command is `java -jar engine/target/jreupgrader.jar check <root folder> --workspace <workspace> -o <folder>`. The workspace is optional. The check also accepts only the workspace, and then it finds the Maven build from the projects. All checks ran on macOS with JDK 21.0.13.1.

Result for a clone of `p.osgi.ds` with a copy of its workspace:

- 17 bundles, and the 10 that the workspace does not have.
- 5 product files. One more way to start is a launch configuration of the workspace.
- Tycho 5.0.4, which is known to build for Java 21.
- Equinox 3.23.0.v20250228-0640, the same version as in the product that Tycho built.
- No blocker. Two findings need a change: ConfigAdmin calls `Thread.stop`, and the 17 bundles must declare JavaSE-21.
- There is a sixth product file in `tools/pde2tycho`. It is a template, and its folder is not a module. The report does not list it as a way to start, and says why.
- The result is the same with the root folder and the workspace, and with only the workspace.

Other results:

| Checked | Result |
|---|---|
| Clone of `g.greet.tycho` | Tycho 4.0.13, Equinox 3.22.0, 3 bundles, no blocker |
| Clone of `g.greet.pde` with its workspace | Equinox 3.22.0, 3 bundles, no blocker, as in ticket 02 |
| A real target file with 5 p2 locations | The same 318 bundles as Eclipse, with the same versions, and 10 more for macOS |
| Small application with the metadata that Tycho kept from Eclipse 4.8, 4.30 and 4.31 | Equinox 3.13.0, 3.18.600 and 3.19.0 |
| An Eclipse installation that works on Java 21 | No blocker |

- In the comparison with Eclipse, the check leaves out 304 bundles that contain only source code. The 10 bundles for macOS are only in the list of the check, because Eclipse made its list on Windows.
- 158 tests are for the engine, and 111 tests are for `pde2tycho`. All pass, except one that runs only on Windows.
- The files of the three clones and of both workspaces had the same hashes before and after the check.
- For both workspaces, `pde2tycho scan` gives the same `migration.json` as before this ticket.

Decisions:

- The check calculates the target platform from files that Maven, Tycho and Eclipse keep on the computer. It does not run them.
- The version of a bundle can be known although its jar is not on the computer. Equinox can then still be a blocker.
- A bundle that is not on the computer is a finding that needs a change, and not only information. Without this, a report with no blocker can hide many bundles that the check did not search. The same applies to a p2 site without a list of units.
- p2 metadata gives the packages that a bundle exports. The check uses them if the jar is missing, so that a bundle that is only missing does not cause a blocker.
- p2 keeps much of its metadata as XZ, which the JDK cannot read. The engine jar now contains the library `org.tukaani:xz` 1.12. Its licence, 0BSD, does not require a notice.
- Ticket 02 left it open if the check looks for the Maven build of a workspace. It does. A build counts only if one of its modules is a project in the workspace.
- The nearest target file counts, as in Maven. A module with only a target file does not count, because it has no bundles.
- The check corrects the address of a p2 site or a target file in the same way as Tycho 4.0.13 and 5.0.4. It changes `\` to `/`, and adds a missing `/` after `file:`. Without this, the check on Windows could not read `file:${project_loc:/x}/site`. The tests on Windows found this error after the ticket was finished.
- An error in one `pom.xml` is a finding, and the check continues with the other modules. Only a damaged `pom.xml` in the root folder stops the check.

Limits:

- If a build uses all of a p2 site and not a list of units, the check reads only Equinox and what Equinox needs.
- The check does not read the options of the Maven command, or profiles and mirrors in the Maven settings. In the POMs, it reads only the profiles that are active by default, and names the others in a finding.
- It does not read a target file that another target file refers to, or the filters in the configuration of Tycho. It adds a finding.
- Not tested: Windows with a real application, a real build with the pomless extension, a real build with p2 repositories in a POM, Tycho 3, and Maven 4.
