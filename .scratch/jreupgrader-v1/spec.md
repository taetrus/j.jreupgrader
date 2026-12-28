# Spec: JRE Upgrader v1

Status: ready-for-agent

Terms in this spec have the meaning given in `GLOSSARY.md`. The decisions in `docs/adr/` apply.

## Problem Statement

I maintain OSGi applications with Swing user interfaces that run on Java 8, and they must run on Java 21. Some are Tycho applications. Some are PDE applications, which I export by hand from Eclipse.

The upgrade of one application touches many places: bundle manifests, compiler settings, the target platform, target bundles, launch configurations, start scripts and Eclipse workspace settings. If I miss one, the application can fail in a way that is hard to trace:

- Bundles stay unresolved because Equinox is too old for Java 21.
- A bundle becomes active, then fails later because it uses a package that Java no longer provides.
- The JVM refuses to start because a start script has an option that no longer exists.
- The application starts, but reads old text files incorrectly or formats dates differently, with no error.

I found no existing tool that handles OSGi, PDE or Tycho for this upgrade. I want to do it with little interaction, see what was done and what remains, and be able to undo it. It must also work on a network without public internet access, with models that are weaker than Claude.

## Solution

A tool that upgrades one application at a time from Java 8 to Java 21, in place, on a separate git branch.

1. A **readiness check** lists what blocks the upgrade. It changes nothing.
2. The tool builds and starts the application on Java 8 and records the **baseline**.
3. It shows me a plan, which I approve.
4. It applies **rules**, with one git commit for each.
5. It gives each **leftover** to a model, in a short and separate Claude Code session.
6. It verifies the result against the baseline on Java 21.
7. I review the branch and work through the **manual steps**. The tool never merges.

A local web page shows the progress, what I must do, what was done and what remains. How the application is built does not change: a PDE application stays a PDE application.

## User Stories

### Readiness check

1. As a developer, I want to run a read-only check on an application, so that I know what blocks Java 21 before I change anything.
2. As a developer, I want the check to be one jar that needs only JDK 21, so that I can run it on a computer with few tools and no public internet access.
3. As a developer, I want the check to run while Eclipse is open and with uncommitted changes, so that I can use it at any time.
4. As a developer, I want to see whether each application is a PDE application or a Tycho application, so that I know how it will be handled.
5. As a developer, I want to see the bundles with the Java version that each one declares, so that I know the size of the work.
6. As a developer, I want to see each difference between the Maven modules and the workspace projects, so that no bundle is skipped silently.
7. As a developer, I want to see the Equinox and Tycho versions, and if they support Java 21, so that I know whether they must change.
8. As a developer, I want to see each use of an API that Java 21 lacks, in my bundles and in target bundles, so that I find problems that a start does not show.
9. As a developer, I want to see each use of JDK internals, so that I know where Java 21 blocks access.
10. As a developer, I want to see code that depends on the default charset or on locale formats, so that I know where behaviour can change silently.
11. As a developer, I want to see JVM options that Java 21 refuses, so that I know which start scripts would fail.
12. As a developer, I want to see each use of `SecurityManager` and of the built-in JavaScript engine, so that I know about features that are off or gone in Java 21.
13. As a developer, I want source files that are not UTF-8 to be reported, so that a build with Java 21 does not damage text in the code.
14. As a developer, I want a full report with bundle names and code locations, so that I can plan the work.
15. As a developer, I want a separate summary with only counts, names of JDK APIs and JVM options, and versions of tools and known third-party bundles, so that I can decide to share it without exposing private names or code.
16. As a developer, I want the check to continue when one file is damaged or unusual, and to report that file, so that one problem does not hide the others.

### Before an upgrade

17. As a developer, I want the tool to refuse to start if a project is not in git or has uncommitted changes, so that I cannot lose work.
18. As a developer, I want the tool to refuse to start while Eclipse uses the workspace, so that Eclipse does not overwrite the workspace settings.
19. As a developer, I want each refusal to say which project or program is the cause and what to do, so that I can correct it quickly.
20. As a developer, I want the tool to ask me before it starts the application for the first time, so that an application that connects to live systems does not start by surprise.
21. As a developer, I want to choose which ways to start the application the tool uses for the baseline and the final check, so that it does not start parts that are unsafe or not relevant.
22. As a developer, I want a baseline on Java 8 before any change, so that old faults are not blamed on the upgrade.
23. As a developer, I want the baseline to record active bundles, passed tests and exceptions, so that there is a clear result to compare with.
24. As a developer, I want the tool to stop and tell me if the application does not build or start on Java 8, so that I can correct that first.

### Plan

25. As a developer, I want one plan that lists all intended changes, so that I can approve them together.
26. As a developer, I want the plan to list each target bundle that will change, with its old and new version and the reason, so that I can check it against my constraints.
27. As a developer, I want only the target bundles that block the upgrade to change, to the lowest version that works, so that the risk stays small. Equinox is an exception: it changes to a version that is tested.
28. As a developer, I want new versions to come from my configured Maven repository, so that the plan has only versions that I can get.
29. As a developer, I want the plan to remind me that a bundle shared with an application on Java 8 will no longer run there, so that I do not break the other application.
30. As a developer, I want to reject the plan with nothing changed, so that it is safe to look at.

### Upgrade

31. As a developer, I want the tool to work on a new branch in each git repository that the application uses, so that my main branch is not touched.
32. As a developer, I want each rule to be its own commit with a clear message, so that I can review or revert one change at a time.
33. As a developer, I want every bundle to declare and compile for Java 21, so that the application is upgraded and does not only run.
34. As a developer, I want the project settings in Eclipse and the Maven build to agree on Java 21, so that both give the same result.
35. As a developer, I want a bundle added when Java no longer provides a package and a bundle with the same package exists, so that my code does not change. This is an extension bundle if a target bundle in use needs the package without an import.
36. As a developer, I want the code renamed to the replacement package when no such bundle exists, so that the application still builds.
37. As a developer, I want Java 8 charset and date behaviour kept, so that the application does not change silently.
38. As a developer, I want each affected line of code in the report, so that I can correct it properly later.
39. As a developer, I want the necessary JVM options added to launch configurations, product files and start scripts, so that the application also works outside Eclipse.
40. As a developer, I want JVM options that Java 21 refuses to be removed or replaced, so that the JVM starts.
41. As a developer, I want start files outside the application's projects, and the installed JRE, listed as manual steps, so that production is not forgotten.
42. As a developer, I want the installed JREs, compiler level, active target platform and launch configurations of the workspace updated, so that I can work in Eclipse immediately.
43. As a developer, I want each workspace settings file backed up before it changes, so that I can get it back.
44. As a developer, I want other Eclipse preferences left alone, so that my working environment stays as it is.

### Leftovers and models

45. As a developer, I want a model used only for a problem that no rule fixes, so that most of the work gives the same result each time.
46. As a developer, I want the tool to use the model that Claude Code is configured for, so that I can use Claude in one place and DeepSeek in another without changes to the tool.
47. As a developer, I want each leftover handled in its own short session, so that a weaker model has a small and clear task.
48. As a developer, I want each model fix to pass the same verification as a rule, so that I can trust it.
49. As a developer, I want the tool to stop after three tries and revert the change, so that it does not loop or leave damage.
50. As a developer, I want a leftover that the model could not fix to become a manual step with the model's notes, so that I do not start from zero.
51. As a developer, I want the run to continue with the next leftover after a failure, so that one hard problem does not block the rest.
52. As a developer, I want the tool to work without a model, so that I still get the rules and a list of manual steps.
53. As a developer, I want a model session to change only files in the application's projects, so that it cannot affect the rest of my computer.
54. As a developer, I want commits made from a model fix to be marked, so that I can review them more carefully.

### Verification

55. As a developer, I want a PDE application checked with a temporary check build, so that I do not have to export it by hand each time.
56. As a developer, I want the check build kept outside my projects, so that nothing of it stays in the application.
57. As a developer, I want the same bundles to become active on Java 21 as in the baseline, so that nothing is lost silently.
58. As a developer, I want the bytecode searched for APIs that Java 21 lacks, so that a bundle that is active but broken is found.
59. As a developer, I want each test that passed on Java 8 to pass on Java 21, so that behaviour is kept.
60. As a developer, I want tests that run only inside Eclipse listed as manual steps, so that they are not forgotten.
61. As a developer, I want each exception that is new compared with the baseline reported as caused by the upgrade, so that problems at startup are found.
62. As a developer, I want the tool to watch the log while I click through the main screens on Java 21, so that exceptions in windows and dialogs are found.
63. As a developer, I want to repeat the same clicks on Java 8 when the cause of an exception is not clear, so that old faults are separated from new ones.
64. As a developer, I want Swing display scaling listed as a manual step, so that I look at the windows on a high-resolution display.

### Progress, pause and undo

65. As a developer, I want a local web page that shows the current step, what was done and what remains, so that I can follow a long run.
66. As a developer, I want the page to show clearly when it waits for me and what I must do, so that I do not have to read logs.
67. As a developer, I want the tool to stop for me only three times, so that I can do other work during a run.
68. As a developer, I want the page to look modern and to be easy to read, so that it is pleasant to use.
69. As a developer, I want the page to be reachable only from my own computer, so that nobody else can control an upgrade.
70. As a developer, I want to stop a run and continue it later from the last commit, so that a restart or a crash costs little.
71. As a developer, I want to undo a run completely, so that the application and the workspace settings are as they were before.
72. As a developer, I want undo to refuse if the branch has commits that the tool did not make, so that my own work is not deleted.
73. As a developer, I want a final report with all changes, model fixes and manual steps, so that I have a record of the upgrade.
74. As a developer, I want the tool never to merge, so that I decide when the upgrade is accepted.

### Building and maintaining the tool

75. As the maintainer, I want one clone of the repository to build everything with Maven and npm packages from configured mirrors, so that I can build it on a network without public internet access.
76. As the maintainer, I want a small test that shows if the Agent SDK works with a configured model, so that I learn early if the model part is possible.
77. As the maintainer, I want a quirks application in a PDE and a Tycho version, so that each known problem is tested in both.
78. As the maintainer, I want to add a quirk when a real application shows a new problem, so that the tool gets better with use.
79. As the maintainer, I want nothing in the repository to name an employer, its applications or its network, so that the repository can become public.

### After the first real application

80. As a developer, I want the check to read only the start files that belong to the application, so that copies in a runtime folder or an install package do not show false blockers.
81. As a developer, I want the target bundles that are not in use in a separate section, so that they do not block the upgrade.
82. As a developer, I want launcher scripts listed as start files, so that I know that the upgrade must also change them.
83. As a developer, I want target bundles that use JAXB, CORBA or SOAP without an import to work without a change, so that I do not maintain private copies of them.
84. As a developer, I want to accept a problem that nobody can correct when I approve the plan, so that one old call does not block the application forever.
85. As a developer, I want Equinox updated and compared with the baseline while the application still runs on Java 8, so that I know if a problem comes from Equinox or from Java 21.
86. As a developer, I want to see which missing APIs the extension bundle will give back, so that I know how many bundles still have a problem after that.

## Implementation Decisions

### Structure

- **Operating systems:** an upgraded application must always run on macOS. Most real applications also run on Windows. Linux is not a target for desktop applications.
- **Engine:** a Java 21 command-line program, delivered as one jar. It has all the logic for the readiness check, baseline, plan, rules, verification, commits, resume and undo. Each command gives a result that a program can read. Exit codes follow `pde2tycho`: 0 for success, 1 for failure, 2 for incorrect use.
- **`pde2tycho`:** its source is copied into this repository as a module of the engine, and this copy becomes the main one. The engine uses it to read Eclipse workspaces and to generate check builds. It is MIT licensed, so its licence notice stays with it. Its launch script and one of its tests depend on its position in the original repository and must be adapted.
- **Shell:** a thin TypeScript program on Node. It serves the web page, runs the engine's commands, and starts model sessions through the Claude Agent SDK. It has no upgrade logic.
- The engine works without the shell. In that case, each leftover becomes a manual step.

### Readiness check

- It is the first deliverable. It does not start the application and writes only the full report and the summary.
- The summary names a target bundle only if its symbolic name matches a list of known public vendors. All other bundles are only counted, because a target platform can also have private bundles.

- **Start files:** the check reads the start files that git tracks, and the launch configurations in the `.metadata` folder of the workspace. One finding for information names the folders with start files that it did not read. Without git, the check reads all start files, and the report says so.
- **Launcher scripts:** a script that git tracks is a start file, but not a way to start. The report lists the scripts, with the `java` commands in each one.
- **Target bundles that are not in use** are in a separate section and do not block the upgrade.
- **Source files that are not valid UTF-8, with an explicit encoding of UTF-8:** the finding stays "information". Its text says that the current build probably has the damage already.
- **Missing APIs that the extension bundle gives back:** the report marks them, and the summary counts the bundles that still have a problem without them.
- The report, the summary and the README use the terms of `GLOSSARY.md`. A jar inside a bundle of the application is not a target bundle.

### Which bundles belong to an application

- For a Tycho application, the Maven modules decide. For a PDE application, the workspace projects decide. The plan shows each difference.
- All ways to start an application are upgraded. The developer chooses which ones the tool starts.
- A target bundle is in use if at least one way to start contains it. A launch configuration that selects all bundles makes all target bundles in use. If Equinox installs another bundle in the baseline, that bundle is in use too.

### Target bundles

- The upgrader does not know who owns a target bundle, and it never changes the contents of one. A target bundle for Java 8 can stay as it is if nothing in it blocks the upgrade.
- If a target bundle in use blocks the upgrade, the upgrader looks for a newer version in the Maven repository. If there is none that works, it is a manual step.
- **Changes to the target platform:** only inside the git repositories of the application. The upgrader changes the version in a Maven location, or replaces a jar in a folder that git tracks. For all other locations, also p2, the change is a manual step before the upgrade.
- **Accepted problems:** the plan lists each use of a missing API that stays, in a target bundle in use or in a jar inside a bundle of the application. The developer accepts it, or stops. The accepted problems are kept with the state of the run, and the final report lists them.
- **Jars inside the bundles of the application:** if such a jar uses an API that the extension bundle does not have, it is a manual step. The report names the jar, its version if the jar has one, and the calls.
- **JavaScript engine:** a target bundle that requests it is a manual step in v1.

### Extension bundle

ADR 0003 has the decision and the reasons.

- There is one extension bundle for all applications. It has the Java EE and CORBA APIs that Java 8 had: JAXB, activation, JAX-WS, SOAP, CORBA, and the parts of `javax.annotation` and `javax.transaction` that were in Java 8.
- It exports the packages without a version. A bundle that imports a version range then gets the package from the same bundle as today.
- This repository builds it as a Maven module. The developer deploys it once to the Maven repository of the network.
- The upgrader adds it only if a target bundle in use needs one of the APIs without an import. It adds it to the target platform, the product files and the launch configurations, with the settings from ADR 0003. The bundles of the application then import these APIs, and the extension bundle provides them.
- If no target bundle needs this, the upgrader adds a normal bundle with the API.

### Rules

- A rule finds one known problem, changes it, and explains the change. A rule that finds nothing makes no commit. Running a rule twice gives the same result as running it once.
- The first set of rules covers:
  - the declared execution environment and the compiler settings, in manifests, project settings and Maven builds
  - Equinox and other target bundles that block the upgrade
  - packages that Java no longer provides
  - access to JDK internals
  - JVM options that Java 21 refuses
  - options that keep Java 8 behaviour for charset, locale formats and `SecurityManager`
  - an explicit source encoding, because the compiler assumes UTF-8 since Java 18
  - workspace settings
- The option for `SecurityManager` stops Equinox older than 3.16.300 from starting. If the application needs the option and has an older version, Equinox must change. The readiness check gives a warning for this.
- **Equinox comes first:** if Equinox must change, the upgrader changes it to 3.17.200 while the application still runs on Java 8, and compares the result with the baseline. This is the version in the tests of ticket 09. If the application then does not match its baseline, also after three tries of a model, the run stops. It keeps the branch and shows the bundles that differ. The developer can continue or undo. An Equinox that already works stays as it is, but not if the application needs the extension bundle and has a version older than 3.17.200. Such a version is not tested with the extension bundle.
- **Launcher scripts:** the upgrader adds options only if the script has exactly one `java` command that starts Equinox. It puts them directly after `java`. A script that starts the launcher of the product needs no options, because they are in the product file. All other scripts are a manual step, which shows the options to add. The upgrader removes the options that Java 21 refuses from all scripts of the application. A start with each script is a manual step.
- **Source files that are not valid UTF-8, with an explicit encoding of UTF-8:** the upgrade does not change them. They are a manual step.
- The readiness check on the first real application decides which rules are added or come first.
- Tycho changes only if its version cannot build for Java 21.
- Our own rules are used, not OpenRewrite. The research found no OSGi support in it, and its prebuilt recipes appear to be restricted for commercial use.

### Models

- One model for each run: the one that Claude Code is configured for.
- One session for each leftover. The session gets the problem, the related files and the limits of what it can change. It returns a structured answer: fixed or not fixed, and notes.
- The engine, not the model, decides if a fix is good. It runs verification, then commits or reverts.

### Stops, commits and undo

- The three stops are: before the first start of the application, plan approval, and the final review. The click-through is part of the final review.
- An upgrade uses one branch in each git repository of the application, with one commit for each rule or model fix.
- The state of a run and the backups of workspace settings are kept outside the application's repositories.

### Verification

- An application is upgraded when all five are true:
  1. It builds for Java 21.
  2. The same bundles become active as in the baseline.
  3. No bundle in use has a use of an API that Java 21 lacks and no other bundle provides, except in accepted problems.
  4. Each test that passed on Java 8 passes on Java 21.
  5. No exception appears that the upgrade caused.
- The check build uses the Tycho version that the developer has available, not a fixed version.
- To compare exceptions, the engine uses the exception type and the place in the code, not the line number or the time.

### Build order

1. Readiness check, and the Agent SDK test. (Done)
2. The developer runs both on the first real application and its network. (Done, ticket 09)
3. Corrections of the readiness check, from the decisions under "First real application". (Done, tickets 10 to 15)
4. The developer runs the check again on the first real application. The target platform can have folders of jars or Maven locations, because the check reads both. (Ticket 16)
5. Quirks application and the extension bundle, based on the results.
6. Baseline, plan, rules, verification, resume and undo.
7. Model sessions for leftovers.
8. Web page.

Step 4 can change steps 5 to 8. Make the tickets for step 5 after step 4.

## Testing Decisions

A good test uses the tool as a developer does: it gives an application to a command and checks the result. It does not check internal classes, so the code can change without changes to the tests.

There are two seams:

1. **The engine's commands.** A test makes a temporary copy of an application with its own git repository and workspace, runs a command, and checks the output, changed files, commits and exit code. It also checks that undo restores everything. This is the main seam.
2. **The model session.** A test replaces the session with a scripted fake that gives a good fix, a bad fix or no fix. It checks three tries, revert, commit and manual step. No test in the normal group calls a real model.

- **Fast and slow groups:** tests that run a real build or start an application are in a separate, slower group. All other tests stay in the fast group.
- **Quirks application:** each quirk has an expected result: the check finds it, and the upgrade fixes it or makes it a manual step. Both versions of the application are tested. The first version has a quirk for each rule in the first set, and these from the first real application:
  1. an old Equinox, and a bundle that sets a security manager
  2. a target bundle that uses JAXB, CORBA and SOAP without an import
  3. a bundle of the application that exchanges JAXB objects with the bundle in 2
  4. a bundle of the application with an old jar that calls `sun.audio`
  5. a target bundle with a missing API that is not in use
  6. a folder that git does not track, with copies of the start files
  7. a launcher script with one `java` command, and one that the upgrader must not change
  8. a source file that is not valid UTF-8, in a build that declares UTF-8
- **Acceptance:** v1 is finished when both versions of the quirks application, `g.greet.pde` and `p.osgi.ds` are upgraded on macOS, and one real application is upgraded on Windows 10. Tests use clones, never the original folders.
- **Prior art:** the `pde2tycho` tests run its commands in-process on small workspaces in a temporary folder, and check exit codes and output. The engine's tests follow the same pattern.
- The web page is checked by hand in v1.

## Out of Scope

- Changes that only use newer language features.
- Target versions other than Java 21, and support for Java 8 after an upgrade.
- Moving a PDE application to Tycho. `pde2tycho` does that as a separate step.
- PDE builds that run from Ant scripts.
- Changing `javax` packages to `jakarta` when a bundle still provides the `javax` package.
- Automatic upgrade of several applications that share bundles.
- Several models in one run, and a separate client for local models.
- Automated browser tests, and automated upgrades of real applications on Windows. The build and its tests run on Windows in GitHub Actions.
- Changes to p2 locations of a target platform. The readiness check reads them.
- Changes to the contents of a target bundle, and new versions of the jars inside a bundle of the application.
- Merging, releasing or deploying an upgraded application.
- An Eclipse plug-in as the user interface.

## Further Notes

### Tested facts

These come from tests on macOS with JDK 1.8.0_514 and JDK 21.0.13.1.

Equinox, with small test bundles on Java 21:

| `org.eclipse.osgi` | Bundle for Java 8 | Bundle for Java 21 | Bundle that uses JAXB |
|---|---|---|---|
| 3.10.100 | not resolved | not resolved | not resolved |
| 3.11.3 | framework fails at start | framework fails at start | framework fails at start |
| 3.12.100 | active | not resolved | resolved, then class not found |
| 3.13.0 and 3.23.0 | active | active | not resolved, missing package |

- **Lowest Equinox version:** 3.13.0 is the lowest tested version that works for an upgraded application.
- **Check builds:** `pde2tycho` generated builds of `g.greet.pde` with Tycho 4.0.13 and 5.0.4. Both built for Java 8 and for Java 21, with Maven 3.9.16 on JDK 21.
- **Default charset:** with a system locale that is not UTF-8, Java 8 used ISO-8859-1 and Java 21 used UTF-8. `-Dfile.encoding=COMPAT` restored the Java 8 result.
- **Date formats:** the US date and time format differs between Java 8 and Java 21. `-Djava.locale.providers=COMPAT` restored it, with a warning that this option will be removed.
- **More uses of the charset and of locale data:** ticket 05 has the results for each group of calls. A call that gives the locale can also have another result, because the data of the locale is different. The two `COMPAT` options do not restore everything. Ticket 05 has the exceptions.
- **Source files in another encoding:** `javac` 21 stops at a file in ISO-8859-9 if the build gives no encoding. The compiler of Eclipse (ecj 3.29.0 and 3.46.0) does not stop. It puts U+FFFD in the text. Tycho 4.0.13 does the same. With the explicit encoding UTF-8, the results are the same, and `javac` 8 also stops.
- **Encoding for Tycho:** Tycho 4.0.13 used the `encoding` of `tycho-compiler-plugin` from `plugins`, from `pluginManagement` and from the execution `default-compile`.
- **Source folders of a jar:** for `source.app.jar`, Tycho 4.0.13 writes the classes to `target/app.jar-classes` and the jar to the folder of the module.
- **Classes with errors:** the compiler of Eclipse writes a class also if the source has errors. The class does not have the code of the methods with errors.
- **Options that stop Java 21 from starting:** `-XX:MaxPermSize`, `-XX:PermSize`, `-XX:+UseConcMarkSweepGC`, `-XX:+UseParNewGC`, `-XX:+AggressiveOpts`, `-Djava.endorsed.dirs`, `-Djava.ext.dirs`. All of them start on Java 8. Ticket 06 has a test of all options of Java 8. More than 600 forms of them stop Java 21.
- **Exceptions for refused options:** with `-XX:+IgnoreUnrecognizedVMOptions`, Java 21 ignores the `-XX` options that it does not know. It still refuses `-Djava.endorsed.dirs` and `-Djava.ext.dirs`, but only if they have a value. The Eclipse launcher on macOS tells Java the same for the options in its `.ini` file: Java 21 started with `-XX:MaxPermSize` there, but not with `-Djava.ext.dirs`.
- **Security manager:** `System.setSecurityManager` fails on Java 21 unless `-Djava.security.manager=allow` is set. With this option, Equinox 3.13.0 to 3.16.200 did not start, because it reads the value `allow` as the name of a class. Equinox 3.16.300 to 3.24.200 started. The other uses of `SecurityManager` still work: `System.getSecurityManager()` gives `null`, and `getClassContext` of a subclass gives the call stack.
- **Packages that another bundle provides:** a Java 8 bundle that uses `javax.annotation` without an import works on Java 8. On Java 21 it fails with `NoClassDefFoundError`, also if another bundle exports the package. It works if it imports the package, also with `DynamicImport-Package`, or if it requires the bundle. A bundle that a required bundle re-exports also works, and a fragment of a required bundle.
- **Methods that always fail:** `stop`, `suspend` and `resume` of `Thread` and `ThreadGroup`, and `Thread.countStackFrames`, throw `UnsupportedOperationException` on Java 21.
- **JDK internals:** reflection into `java.lang.String` fails on Java 21 unless `--add-opens` is set.
- **JavaScript engine:** Java 8 has one and Java 21 has none.
- **Selected bundles of a target file:** Tycho 4.0.13 and 5.0.4 ignore the list `includeBundles`. They print a warning and use all bundles of the locations. Eclipse uses only the selected ones.
- **Files of p2:** Eclipse and Tycho keep the metadata of p2 sites on the computer. From these files, the readiness check chose the same versions as Eclipse for one real target file. Ticket 03 has the numbers.
- **Several versions of a Maven artifact:** Tycho 4.0.13 resolves each artifact in a Maven location alone. A location with `commons-lang3` 3.7, 3.8.1 and 3.12.0 gave all three versions. A location with `commons-text` 1.3 and `commons-lang3` 3.12.0 also gave version 3.7, which `commons-text` needs. The source code of m2e 2.1.300 has the same rule.
- **Dependencies in a POM:** Tycho 2.7.5 ignores them in the target platform, unless `pomDependencies` says something else. Tycho 4.0.4, 4.0.13, 5.0.3 and 5.0.4 use them. This is from their classes. Tycho 3 is not tested.
- **Target file of a parent POM:** the POM of the application can replace it. Offline builds with Tycho 4.0.13 and 5.0.4 then used only the target file of the application.
- **Workspace and Maven can disagree:** in `p.osgi.ds`, Maven builds 17 bundles and the Eclipse workspace has 7 of them. The application has 5 product files.

- **Agent SDK:** version 0.3.357 works with Claude, with the local model `openai/gpt-oss-20b`, and with a DeepSeek model on Windows 10. Each model corrected one small leftover in 5 of 5 sessions. The numbers are in tickets 08 and 09.

- **JAXB and CORBA for all bundles:** a Java 8 bundle without an import for them works on Java 21 if the option `-Xbootclasspath/a:` gives their jars, and the Eclipse launcher starts Equinox. The bundle does not change. An extension bundle gives the same result and does not depend on the folder of the start. Ticket 09 has the versions and what is not tested.
- **Imports with a version:** a small extension bundle exported `javax.xml.bind` without a version. On Java 21 with Equinox 3.17.200 and 3.24.300, a bundle with a mandatory import that needs version 2.2 did not start. Bundles without an import, with an import that accepts version 0.0.0, or with an optional or dynamic import that needs version 2.2 found the class. Java 8 with Equinox 3.17.200, without the extension bundle, gives the same results. Ticket 15 has the table.
- **Classes for the extension bundle:** the jars of GlassFish CORBA 4.2.5 do not have 6 classes that were in Java 8. They are in `javax.activity`, `org.omg.CosNaming` and `org.omg.PortableServer`. Ticket 15 has the names. The extension bundle needs a different source for them, or it cannot give them back.
- **JAXB from two places:** if two bundles get JAXB from different places, they fail with `LinkageError` when they exchange JAXB objects. This is the same on Java 8.

### First real application

Ticket 09 has the result of the readiness check on Windows 10. Some results did not agree with the design. The developer decided about them on 2026-12-27:

| Result | Decision |
|---|---|
| Equinox is 3.10.102 | Update it first, on Java 8, as a separate step |
| 478 of the 547 target bundles are not from a known public vendor. The developer owns approximately half of them. This is an estimate. | The upgrader does not need the owner. It does not change the contents of target bundles. |
| 84 target bundles use JAXB, `javax.activation` or `javax.transaction` without an import, and 50 use CORBA or other removed APIs | An extension bundle gives back the Java EE and CORBA APIs |
| 4 bundles of the application have third-party jars that use missing APIs | A manual step, or an accepted problem |
| The target platform probably has JavaFX 8 two times. The developer says that the application does not use it. | Target bundles that are not in use do not block the upgrade |
| All 18 blockers for JVM options are in folders that git does not track | The check reads only the start files that git tracks, and `.metadata` |
| The application has launcher scripts next to its product | They are start files, but not ways to start |
| 60 source files are not valid UTF-8, but the build declares UTF-8 | A manual step. The upgrade does not change them. |

- **Target platform:** it is mainly folders of jars, and the developer is replacing them with Maven locations. It never uses p2. This change must be complete before the upgrade starts.
- **Equinox 3.10.102 for this change:** it is not on Maven Central under `org.eclipse.platform`, `org.eclipse.tycho` or `org.eclipse.birt.runtime`. If the Maven repository of the network does not have it, the developer must upload the current jar.
- **Second check on 2026-12-28:** it could not calculate which target bundles are in use, because of an error in the check. The error is corrected. All 547 target bundles counted as in use. Of these, 117 miss an API. The extension bundle is sufficient for 81 and not sufficient for 36. These are thus the highest possible numbers, except for bundles that the check did not read. The product contains 423 target bundles. Issue 16 has the result.
- **Not known:** how many target bundles with a missing API are in use, and how many still have a problem with the extension bundle. A third check with the corrected tool shows this.

### Not tested

- The extension bundle on Windows, with JAX-WS, and with all APIs together. Packages without a version are tested only with one class of `javax.xml.bind`. Test these first when it is built.
- Leftovers that are larger than the one in the Agent SDK test, with a model that is not Claude. Anthropic does not officially support Claude Code with such models.
- An upgrade of a real application on Windows. Only the readiness check ran there.
- Builds through a repository mirror, without public internet access. The Maven build and the npm packages of the Agent SDK test were tested with local mirrors that had public internet access. On the network of the first real application, both used the mirrors there, but the Maven Wrapper could not download Maven. The installed Maven was used.

### Assumptions made in this spec

These points were not discussed. They are the simplest choice that fits the decisions, and can change:

- The rule that undo refuses when the branch has other commits.
- The place where run state and backups are kept.
- The list of known public vendors for the summary.
- The way exceptions are compared.
- The limit that a model session changes only files in the application's projects.
- The rules for source encoding, refused JVM options and `SecurityManager`, which come from the tests above.
