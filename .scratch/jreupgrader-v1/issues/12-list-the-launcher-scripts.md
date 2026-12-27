# 12: List the launcher scripts

**What to build:** The report has a list of the scripts of the application, with the `java` commands in each one. A developer knows which scripts the upgrade must change, and which ones the upgrader cannot change because they do not have exactly one `java` command that starts Equinox.

**Blocked by:** 11 (Read only the start files that git tracks)

**Status:** resolved

**Spec:** user story 82; "Launcher scripts" in the implementation decisions; build step 3

- [x] The report and the JSON file list each script that git tracks in the application, with the line of each `java` command in it.
- [x] For each command, the list says if it starts Equinox, does not start it, or if the check cannot know this. The last case is, for example, a path that is only in a variable.
- [x] Commands in comments do not count. A command that continues on the next line is one command.
- [x] The list has the scripts for Windows and for macOS that the check already searches for JVM options.
- [x] A script is not a way to start. The section "Ways to start" does not change.
- [x] A script without a `java` command is also in the list, because it can start the launcher of the product.
- [x] The summary has only the number of scripts, and how many have exactly one `java` command that starts Equinox. It has no names or paths.
- [x] The section "Not checked yet" of the report and the limits in the README no longer say that scripts are missing.
- [x] `engine/tools/CheckRealBundles.java` finds no new problem.
- [x] The README describes the list.

## Comments

### 2026-12-27: result

The report has the section "Launcher scripts", and the JSON file has `launcherScripts`. The section "Launcher scripts" in the README describes both. The new classes are:

| Class | Purpose |
|---|---|
| `StartFileText` | Reads a start file and removes the comments. This code was in `JvmOptionCheck` before. |
| `ScriptLanguage` | How sh, the Windows command prompt and PowerShell write a command. |
| `JavaCommandSearch` | Finds the `java` commands, and decides if they start Equinox. |
| `LauncherScript` | The result for one script. |

Decisions that the ticket did not have:

- The upgrader changes a script because of this result. So the result is `unknown` in each case of doubt, and not `yes` or `no`.
- "Exactly one `java` command starts Equinox" also has three results. With one `yes` and one `unknown`, the check cannot say that there is exactly one.
- The check does not calculate the values of variables.
- The check ignores a UTF-8 byte order mark at the start of a file. This also changes the search for JVM options.
- The finding for a start file that the check cannot read now says "is not searched", because the check then also does not know the `java` commands.

Facts from runs on macOS:

- In 129 real scripts, the check found no command with the result `yes`. Each script that starts Equinox has the name of the jar in a variable. The upgrader would not change these scripts.
- We added `java -jar org.eclipse.osgi.jar` to the end of a copy of each script. The result was `yes` for this command in each of the 126 scripts that the check searches. Before a correction, quotes in the scripts of Gradle and Ant gave the result `unknown`.
- A script of 4 MB takes approximately 1 second.
- `engine/tools/CheckRealBundles.java` ran on clones of `p.osgi.ds` and `g.greet.tycho`, and on an Eclipse installation. It found no problem.

Limits:

- On Windows, only the tests of the build ran. They passed in GitHub Actions on 2026-12-27. A real application is not tested there.
- The check does not see a command that the script puts together from parts, or that PowerShell starts through a .NET class.
- We did not start the scripts.
- The first real application is not checked again. Its two launcher scripts can show if the result `unknown` is as frequent there. If it is, we must decide about variables before the upgrader can change scripts.
