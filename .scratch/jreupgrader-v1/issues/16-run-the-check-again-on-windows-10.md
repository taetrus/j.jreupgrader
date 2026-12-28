# 16: Run the check again on the first real application

**What to build:** An agent on the computer with Windows 10 runs the corrected readiness check on the first real application, together with the developer. The result is one file, `result-to-share.md`, that the developer can bring back. It decides what goes into the extension bundle and the quirks application.

**Blocked by:** 10, 11, 12, 13, 14, 15

**Status:** ready-for-agent, see [issue #16](https://github.com/taetrus/j.jreupgrader/issues/16)

**Spec:** build order step 4

**Do all steps again.** The run on 2026-12-28 found an error in the check, so its numbers for the target bundles in use have no value. If a Maven location has several versions of an artifact, the check read only the first one. This is corrected. The finding `bundles-in-use-not-known` must now be gone. If it is still there, its reason is the most important part of the result.

This ticket is a run, not a code change. You write only into the folder `<OUT>`. The application and this repository stay as they are. If the tool has an error, record it in the result.

## Ask the developer first

Ask for all of these in one message. Use the answers in place of the names in the commands.

| Name | Question |
|---|---|
| `<APP>` | What is the root folder of the Maven build of the application? |
| `<OUT>` | Which folder can have the reports? It must be outside `<APP>` and outside this repository. |
| `<PRODUCT>` | Where is the product that Tycho built from the current code? It is the folder that contains `plugins`, usually `target/products/<id>/win32/win32/x86_64` in the module of the product. |
| | Did you build the application after the last change? The check reads the compiled classes. If not, ask the developer to build it first. |

Write each path with `/` and in quotation marks, for example `"C:/work/app"`. Git Bash removes a `\` that is not in quotation marks.

## Steps

Run all commands in the root folder of this repository.

- [ ] **1. Build the tool.** Use the installed Maven, because this network blocks the download of the Maven Wrapper.

  ```sh
  mvn -version
  mvn -B package -DskipTests -DskipITs
  ```

  Done when: the first command shows Java 21, the second one shows `BUILD SUCCESS`, and the file `engine/target/jreupgrader.jar` is new.

- [ ] **2. Run the check.**

  ```sh
  java -jar engine/target/jreupgrader.jar check "<APP>" -o "<OUT>"
  ```

  Done when: the exit code is 0, and `<OUT>` has `readiness-report.md`, `readiness-report.json` and `summary-to-share.txt`. The first run took 50 seconds.

- [ ] **3. Make sure that the numbers can be used.** The names of findings, for example `no-classes`, are only in the JSON file. `readiness-report.md` has the same findings with only their text.

  ```sh
  grep -E -A 3 '"id": "(bundles-in-use-not-known|target-bundles-missing|no-classes|not-compiled)"' "<OUT>/readiness-report.json"
  ```

  For each finding in the output, do what the table "Findings that make the numbers unreliable" says. If something changed on this computer, do step 2 again.

  Done when: the command shows none of the four findings, or you know the reason for each one that stays.

- [ ] **4. Compare the report with the product.**

  ```sh
  java -cp engine/target/jreupgrader.jar .scratch/jreupgrader-v1/CompareProduct.java "<OUT>/readiness-report.json" "<PRODUCT>/plugins"
  ```

  The second and the fourth line must have the number 0. Each bundle in the second line is an error of the check: the product contains it, but the report says that it is not in use. Ask the developer about each name in the fourth line.

  Done when: you have the four numbers, and an explanation for each name in the second and the fourth line.

- [ ] **5. Answer the questions.** Use the table under "Questions". Compare each answer with the first run, which was the same application on 2026-12-25. If the report does not have a finding, the answer is "none".

  Done when: each question has an answer with a number or a reason. "Not known" is an answer if you write why.

- [ ] **6. Run the tests of the tool.** The tests from tickets 10 to 15 ran on Windows only in GitHub Actions, not on a computer with Windows 10.

  ```sh
  mvn -B verify
  ```

  The output has three groups of tests. The last line `Tests run:` of each group must have these numbers: 111 for the module `pde2tycho`, 328 for the module `engine`, and 11 for the tests with the name `*IT`. On this computer, 8 of the tests of the engine were skipped before. `JvmOptionListIT` failed here in both runs, because its many starts of Java needed too much memory. It now needs less. If it fails again, record how many options failed, and the different messages of Java one time each. Each test of the engine has a limit of 30 seconds. If a test shows `timed out after 30 seconds`, record its name. This computer is then possibly too slow for the limit.

  Done when: you have the numbers of run, failed and skipped tests, and the name and message of each test that failed.

- [ ] **7. Write `<OUT>/result-to-share.md`.** Use the form under "Result". The full report is private, so the result has only numbers, general words, and names that are already in `summary-to-share.txt`. Write "a bundle of the application" or "a third-party bundle" in place of other names.

  Done when: each part of the form has text, and you searched the file for private names and found none. Private names are those of the employer, the application, its bundles, users, computers and folders.

- [ ] **8. Give the file to the developer.** Ask the developer to read `result-to-share.md` completely, and to decide if it can be shared. Only the developer sends it.

  Done when: the developer has the path of the file and knows that it is not sent yet.

## Findings that make the numbers unreliable

| Finding | Meaning | What to do |
|---|---|---|
| `bundles-in-use-not-known` | The check counts all target bundles as in use. The most important numbers of this run then have no value. | Read the reason in the report. The README has all reasons under "Target bundles in use". Tell the developer the reason, and ask if it can be removed on this computer. |
| `target-bundles-missing` | Some bundles of the target platform are not on this computer. | Ask the developer to build the application, because Maven then downloads them. If the target platform uses `${eclipse_home}`, add `--eclipse-home "<folder>"` to the command in step 2. |
| `no-classes` | The check could not search some bundles. In the first run, this was one target bundle. | For a bundle of the application, ask the developer to build it. For a target bundle, look into its jar. If it has no `.class` files, the finding is correct and nothing is necessary. |
| `not-compiled` | Some classes have source code with errors. | Ask the developer to build the application without errors. |

## Questions

| Question | Where | Run on 2026-12-25 (ticket 09) |
|---|---|---|
| How many target bundles are in use, and how many are not? | Summary, `Target bundles in use` | not known, 547 in total, also on 2026-12-28 |
| How many target bundles in use miss an API? For how many is the extension bundle sufficient, and for how many not? | Summary, "Missing APIs and the extension bundle" | not known |
| Which APIs does the extension bundle not give back? | The list in the same section | not known |
| How many findings block the upgrade, need a change, or are for information? | Summary, the titles of the three sections | 73, 170, 76 |
| Is there still a `jvm-option-refused` finding? If yes, does git track the file? | JSON file | 18, all in folders that git does not track |
| Which kinds of folders does `start-files-not-read` name? Does one of them belong to the application? | JSON file | the runtime folder and two install packages are expected |
| Are all scripts that start the application in the section "Launcher scripts"? | Report, and ask the developer | not in the report, but the application has two |
| Is JavaFX not in use? Search for `sun.reflect.misc`. It must be only in "Problems in target bundles that are not in use". | `readiness-report.md` | 82 uses, and the developer says that the application does not use JavaFX |
| Ask the developer to look at five target bundles that are not in use, and at five blockers. Which of them are wrong? | Report | |

## If a command fails

| Message | Cause and solution |
|---|---|
| `release version 21 not supported` | Maven uses an older JDK. Set `JAVA_HOME` to JDK 21 for this command. |
| `the reports cannot go into` | `<OUT>` is in a folder that the check reads. Ask the developer for a different folder. |
| Exit code 2 | The command is incorrect. Compare it with step 2. |
| Exit code 1, or an exception | Record the complete message. Replace private names in it. |

## Result

```markdown
# Result of ticket 16

Date, version of Windows, JDK and Maven:
Commit of the tool (git rev-parse --short HEAD):
Target platform (folders of jars, Maven locations or both):

## Summary
(all text of summary-to-share.txt, without changes)

## Comparison with the product
In the product and in use:
In the product, but not in use in the report:
In the product, and a bundle of the application:
In the product, but not in the report:
Explanations:

## Answers
(each question with its answer)

## Tests
(run, failed and skipped for the three groups, and each failure)

## Wrong or missing findings
(in general words)

## Problems with these instructions
(what was not clear, or was different here)
```

## Comments

- On 2026-12-27, an agent with a small model followed steps 1 to 7 on macOS with a small application. The ticket now has corrections for the problems that it found. The commands are not tested on Windows 10 in this form.
- `CompareProduct.java` was tested with six products of two applications: no bundle was wrongly not in use. In a copy of a report with one incorrect entry, it found this entry. After the run on 2026-12-28, it also accepts other forms of the same version, for example 3.9 and 3.9.0.
- The result of the run on 2026-12-28 is a comment on issue 16.
