# 12: List the launcher scripts

**What to build:** The report has a list of the scripts of the application, with the `java` commands in each one. A developer knows which scripts the upgrade must change, and which ones the upgrader cannot change because they do not have exactly one `java` command that starts Equinox.

**Blocked by:** 11 (Read only the start files that git tracks)

**Status:** ready-for-agent

**Spec:** user story 82; "Launcher scripts" in the implementation decisions; build step 3

- [ ] The report and the JSON file list each script that git tracks in the application, with the line of each `java` command in it.
- [ ] For each command, the list says if it starts Equinox, does not start it, or if the check cannot know this. The last case is, for example, a path that is only in a variable.
- [ ] Commands in comments do not count. A command that continues on the next line is one command.
- [ ] The list has the scripts for Windows and for macOS that the check already searches for JVM options.
- [ ] A script is not a way to start. The section "Ways to start" does not change.
- [ ] A script without a `java` command is also in the list, because it can start the launcher of the product.
- [ ] The summary has only the number of scripts, and how many have exactly one `java` command that starts Equinox. It has no names or paths.
- [ ] The section "Not checked yet" of the report and the limits in the README no longer say that scripts are missing.
- [ ] `engine/tools/CheckRealBundles.java` finds no new problem.
- [ ] The README describes the list.
