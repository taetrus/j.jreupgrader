# 11: Read only the start files that git tracks

**What to build:** The readiness check reads only the start files that belong to the application. Copies in a runtime folder or in an install package no longer show blockers that the application does not have. On the first real application, all 18 findings `jvm-option-refused` came from such copies.

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

**Spec:** user story 80; "Start files" in the implementation decisions; build step 3

- [ ] The check reads a launch configuration, a product file, an `.ini` file or a script in a project only if git tracks the file. A file that is added to git but not committed counts as tracked.
- [ ] It also reads the launch configurations that Eclipse keeps in the `.metadata` folder of the workspace. Git usually does not track them.
- [ ] A start file that git does not track gives no finding, also not `unreadable-start-file`, and it is not a way to start. It does not matter if git ignores the file.
- [ ] One finding for information names the folders with start files that the check did not read. The developer then sees a new file that is not in git yet.
- [ ] The rule that a start file of a Tycho application must be in a Maven module stays. Both rules apply together.
- [ ] An application can use several git repositories, and a project can be in a repository inside another one.
- [ ] If the check cannot ask git, it reads all start files as it does now, and the report says so. This is the case if git is not installed, if a project is not in a git repository, or if git refuses to read the repository. One project without git does not change the result for the other projects.
- [ ] The check still only reads. It does not change the git repository or its index.
- [ ] File names with spaces and with characters outside ASCII work on macOS and on Windows.
- [ ] A test has a tracked start file, and an untracked runtime folder with a copy of it, below the root folder of a Tycho build. Only the tracked file has findings.
- [ ] The summary permits the new kind of finding only as a count. It has no folder names.
- [ ] `engine/tools/CheckRealBundles.java` finds no new problem.
- [ ] The README describes the rule, the new finding and the case without git.
