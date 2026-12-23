# 02: Readiness check for a PDE application

**What to build:** A developer runs the engine jar on an Eclipse workspace and gets a readiness report for the PDE application in it. The report has the bundles, the Java version that each bundle declares, the ways to start the application, and whether Equinox is new enough for Java 21. The check changes nothing and does not start the application.

This is the first complete path from command to report. Later tickets add more kinds of findings to the same report.

**Blocked by:** 01 (One clone builds everything)

**Status:** ready-for-agent

**Spec:** user stories 1 to 5, 7, 14 and 16

- [ ] The check reads the workspace with the `pde2tycho` scanner. It does not have a second scanner.
- [ ] The report says that this is a PDE application, and lists each bundle with its version and declared execution environment.
- [ ] The report lists every way to start the application that the workspace has.
- [ ] The report gives the Equinox version. It is a blocker if it is lower than 3.13.0, the lowest version that worked in the tests in the spec. A target platform with no Equinox, or with more than one version, is reported clearly.
- [ ] The report has a form for people and a form that a program can read. Both have the same findings.
- [ ] Each finding has a severity: it blocks the upgrade, it needs a change, or it is for information.
- [ ] The check works while Eclipse is open, with uncommitted changes, and for projects outside git.
- [ ] A test proves that the application's projects and the workspace are byte for byte the same after the check.
- [ ] A damaged manifest, launch configuration or target platform becomes a finding, and the check continues.
- [ ] The tests run the command on a small workspace in a temporary folder, and check the output and the exit code.
- [ ] The check runs on a clone of `g.greet.pde` with its workspace, and the result is recorded in this ticket.
- [ ] The README describes the check.
