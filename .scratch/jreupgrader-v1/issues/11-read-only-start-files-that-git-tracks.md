# 11: Read only the start files that git tracks

**What to build:** The readiness check reads only the start files that belong to the application. Copies in a runtime folder or in an install package no longer show blockers that the application does not have. On the first real application, all 18 findings `jvm-option-refused` came from such copies.

**Blocked by:** None (can start immediately)

**Status:** resolved

**Spec:** user story 80; "Start files" in the implementation decisions; build step 3

- [x] The check reads a launch configuration, a product file, an `.ini` file or a script in a project only if git tracks the file. A file that is added to git but not committed counts as tracked.
- [x] It also reads the launch configurations that Eclipse keeps in the `.metadata` folder of the workspace. Git usually does not track them.
- [x] A start file that git does not track gives no finding, also not `unreadable-start-file`, and it is not a way to start. It does not matter if git ignores the file.
- [x] One finding for information names the folders with start files that the check did not read. The developer then sees a new file that is not in git yet.
- [x] The rule that a start file of a Tycho application must be in a Maven module stays. Both rules apply together.
- [x] An application can use several git repositories, and a project can be in a repository inside another one.
- [x] If the check cannot ask git, it reads all start files as it does now, and the report says so. This is the case if git is not installed, if a project is not in a git repository, or if git refuses to read the repository. One project without git does not change the result for the other projects.
- [x] The check still only reads. It does not change the git repository or its index.
- [ ] File names with spaces and with characters outside ASCII work on macOS and on Windows. (macOS is tested. The test runs on Windows after the next push.)
- [x] A test has a tracked start file, and an untracked runtime folder with a copy of it, below the root folder of a Tycho build. Only the tracked file has findings.
- [x] The summary permits the new kind of finding only as a count. It has no folder names.
- [x] `engine/tools/CheckRealBundles.java` finds no new problem.
- [x] The README describes the rule, the new finding and the case without git.

## Comments

### 2026-12-27: result

The check runs `git ls-files -z` once for each repository, in the root folder of the repository that is nearest to the start file. The new class is `TrackedFiles.java`. The scanner of `pde2tycho` asks it before it reads a start file in a project, so a damaged copy also gives no finding. The command `scan` of `pde2tycho` does not change.

There are two new kinds of finding, both for information:

| `id` | Meaning |
|---|---|
| `start-files-not-read` | The folders with start files that git does not track. If a complete folder is not in git, the finding names only this folder. |
| `start-files-without-git` | The check could not ask git. There is one finding for each reason. |

The second kind is separate, so that a person who reads only the summary knows that a blocker can come from a copy. The summary has the number of findings and folders.

Facts from runs with git 2.56.1 on macOS:

- If a repository has the setting `core.fsmonitor`, `git ls-files` starts a service that makes the folder `.git/fsmonitor--daemon`, or it starts the program in the setting. With the option `-c core.fsmonitor=`, it does not. The check uses this option.
- With the variables that git gives to a hook, for example `GIT_DIR`, git reads another repository. The check removes these variables.
- Git has composed characters in the index where the disk has the decomposed form. After a change of only upper and lower case, the index has the old name. The check compares the names without these differences.
- With a damaged index, and with a repository of another user, git stops with an error. The check then reads the start files and gives the text of the error.

Run on a copy of `p.osgi.ds` with an added `runtime` folder and an added `install` folder, with 4 start files in total:

| | Before | Now |
|---|---|---|
| `jvm-option-refused` | 3 | 0 |
| `jvm-option-warning` for the copies | 1 | 0 |
| `unreadable-start-file` | 1 | 0 |
| `start-files-not-read` | | 1, with the two folders |

The rest of the findings did not change. A copy of `g.greet.tycho`, which is not in git, has the same findings as before and one `start-files-without-git`.

`engine/tools/CheckRealBundles.java` ran on these two copies and on an Eclipse installation. It found no problem.

Limits:

- Windows is not tested. The tests run there after the next push to `master`.
- If a repository ignores a folder above all projects, the check reads no start file in the projects. The finding names only the folder that is ignored.
- The first real application is not checked again.
