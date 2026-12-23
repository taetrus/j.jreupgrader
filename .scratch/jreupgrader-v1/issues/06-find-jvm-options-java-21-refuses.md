# 06: Find JVM options that Java 21 refuses

**What to build:** The readiness report lists each JVM option that stops Java 21 from starting, with the file that has it. A developer knows which launch configurations, product files and start scripts would fail before trying them.

**Blocked by:** 02 (Readiness check for a PDE application)

**Status:** ready-for-agent

**Spec:** user story 11

- [ ] The check reads launch configurations, product files, launcher `.ini` files, and start scripts for Windows, macOS and Linux in the application's projects.
- [ ] It finds at least the options that failed in the tests in the spec: `-XX:MaxPermSize`, `-XX:PermSize`, `-XX:+UseConcMarkSweepGC`, `-XX:+UseParNewGC`, `-XX:+AggressiveOpts`, `-Djava.endorsed.dirs` and `-Djava.ext.dirs`.
- [ ] An option that stops Java 21 blocks the upgrade. An option that only gives a warning, such as `-XX:+PrintGCDetails`, is for information.
- [ ] A slow test starts the real Java 21 with each option in the list, to prove that the list is correct.
- [ ] Each finding has the file, the line and the option.
- [ ] Options in comments are not findings.
- [ ] The report reminds the developer that start files outside the application's projects are not checked.
- [ ] The README describes the findings.
- [ ] The section "Not checked yet" of the report no longer lists what this ticket adds.
