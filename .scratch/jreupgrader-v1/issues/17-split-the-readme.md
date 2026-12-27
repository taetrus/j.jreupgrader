# 17: Split the README

**What to build:** A person who wants to build the tool, run the check and read the result finds this in a short README. The detailed rules and the test evidence are in two files in `docs/`. Each fact is in one place. An agent then reads only the part that its ticket needs.

**Blocked by:** 16 (Run the check again on the first real application)

**Status:** ready-for-agent

**Spec:** none. The retro of tickets 10 to 15 on 2026-12-27 found this.

The README has 53 KB. In the sessions of tickets 10 to 15, the README and the spec were 6% to 30% of all text that the agents read.

| Now in the README | New place |
|---|---|
| Introduction, "Build", "Readiness check" with the table of findings, "Summary to share", "Build through a repository mirror", "Work on this repository" | stays |
| "Tycho applications", "Target platform", "Target bundles in use", "Search for missing APIs", "Extension bundle", "Code that can behave differently", "Start files", "Launcher scripts", "JVM options", "Limits" | `docs/readiness-check.md` |
| "Tested and not tested" | `docs/tested.md` |

- [ ] The three files have the sections of the table. No fact is lost, and no fact is in two of the files.
- [ ] The README links to each of the two new files, and says in one sentence what is in it.
- [ ] `docs/tested.md` says one time what was tested on Windows, and names the exceptions there. Now four entries have the same sentence about the tests of the build.
- [ ] `CLAUDE.md` names the two files in at most two lines, with the condition for reading each one.
- [ ] Each link in the three files goes to a heading or a file that exists. Check this with a command, and put the command into the result.
- [ ] `ste-lint.py` of the `asd-ste100` skill finds no hard violation in the three files, or the result gives the reason for each one.
- [ ] Documents and comments that name the README as the place of a moved rule name the new file. Resolved tickets stay as they are.
- [ ] The texts of the report do not change.
