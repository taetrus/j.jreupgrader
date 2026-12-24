# 02: Readiness check for a PDE application

**What to build:** A developer runs the engine jar on an Eclipse workspace and gets a readiness report for the PDE application in it. The report has the bundles, the Java version that each bundle declares, the ways to start the application, and whether Equinox is new enough for Java 21. The check changes nothing and does not start the application.

This is the first complete path from command to report. Later tickets add more kinds of findings to the same report.

**Blocked by:** 01 (One clone builds everything)

**Status:** resolved

**Spec:** user stories 1 to 5, 7, 14 and 16

- [x] The check reads the workspace with the `pde2tycho` scanner. It does not have a second scanner.
- [x] The report says that this is a PDE application, and lists each bundle with its version and declared execution environment.
- [x] The report lists every way to start the application that the workspace has.
- [x] The report gives the Equinox version. It is a blocker if it is lower than 3.13.0, the lowest version that worked in the tests in the spec. A target platform with no Equinox, or with more than one version, is reported clearly.
- [x] The report has a form for people and a form that a program can read. Both have the same findings.
- [x] Each finding has a severity: it blocks the upgrade, it needs a change, or it is for information.
- [x] The check works while Eclipse is open, with uncommitted changes, and for projects outside git.
- [x] A test proves that the application's projects and the workspace are byte for byte the same after the check.
- [x] A damaged manifest, launch configuration or target platform becomes a finding, and the check continues.
- [x] The tests run the command on a small workspace in a temporary folder, and check the output and the exit code.
- [x] The check runs on a clone of `g.greet.pde` with its workspace, and the result is recorded in this ticket.
- [x] The README describes the check.

## Comments

### 2026-12-23: result

The command is `java -jar engine/target/jreupgrader.jar check <workspace> -o <folder>`. It writes `readiness-report.md` and `readiness-report.json`. All checks ran on macOS with JDK 21.0.13.1.

Result for a clone of `g.greet.pde` with a copy of its workspace:

- 3 bundles, `com.kk.greet.api`, `com.kk.greet.app` and `com.kk.greet.imp`. Each one declares JavaSE-1.8.
- Equinox 3.22.0, which is new enough.
- 1 way to start: the OSGi Framework launch `greet`.
- 1 finding, which needs a change: the 3 bundles must declare JavaSE-21. The check found no blocker, but this version looks for only one kind: an Equinox version that is too old.
- The files of the clone and of the workspace had the same hashes before and after the check.

Other results:

- 44 tests run the commands in-process, 4 tests start the jar, and 111 tests are for `pde2tycho`. All pass, also in a clean checkout.
- For `g.greet.pde` and `p.osgi.ds`, `pde2tycho scan` gives the same `migration.json` as the original tool.
- 2200 manifests, launch configurations, product files and jars with random damage did not stop the check.

Decisions:

- The scanner of `pde2tycho` changed, because it stopped at some damaged files and skipped others silently. Its README lists the changes.
- The scanner reads manifests with the rules of Equinox, because the parser of the JDK refuses some manifests that Eclipse accepts.
- The exit code is 0 for each completed check, also if a finding blocks the upgrade.
- The reports cannot go into the workspace or into a project, because the check must not change them.
- If bundles have a `pom.xml`, a finding says that this can be a Tycho application. Without it, "PDE application" can be wrong. Ticket 03 decides this correctly.

Limits and work for later:

- The check does not read Equinox from Maven or p2 locations. It says so in the report. No ticket had p2 sites, so ticket 03 now has them. Ticket 03 is done, and the check now reads both.
- A report without a blocker is not a permission to upgrade. The report has a section "Not checked yet", which tickets 03 to 06 make shorter.
- Not tested: Windows, and a workspace that is open in Eclipse. A test locks the file `.metadata/.lock` in place of Eclipse.
