# JRE Upgrader

This tool moves Java 8 OSGi applications with Swing user interfaces to Java 21. It is for applications that developers build with Eclipse PDE or with Maven Tycho.

The tool is not complete. The engine has one command, the readiness check for PDE applications. The plan is in `.scratch/jreupgrader-v1/spec.md`.

| Folder | Contents |
|---|---|
| `engine/` | The command-line program, one jar |
| `pde2tycho/` | A tool that reads Eclipse workspaces and generates Tycho builds. The engine jar contains it. |
| `agent-sdk-test/` | A separate npm program that tests if a model works with the Claude Agent SDK. See its [README](agent-sdk-test/README.md). |

## Build

You must have JDK 21. Set `JAVA_HOME` to its path. With an older JDK, the build stops with the message `release version 21 not supported`. You do not have to install Maven, because the Maven Wrapper downloads Maven 3.9.16.

Run this command in the root folder of the repository:

```sh
./mvnw verify
```

On Windows, use `mvnw.cmd verify` (not tested).

The command builds and tests all Java modules. The result is `engine/target/jreupgrader.jar`. To run the jar, you need only JDK 21. Make sure that the `java` on the `PATH` is from JDK 21:

```sh
java -jar engine/target/jreupgrader.jar --help
```

| Exit code | Meaning |
|---|---|
| 0 | Success |
| 1 | Failure, for example the folder is not an Eclipse workspace |
| 2 | Incorrect use, for example no command |

## Readiness check

The readiness check lists what blocks the upgrade of an application to Java 21. It changes nothing in the application and does not start it. You can run it while Eclipse is open and with uncommitted changes. The projects do not have to be in git. The check does not use the network.

Give the check the Eclipse workspace of the application:

```sh
java -jar engine/target/jreupgrader.jar check <workspace> -o <folder>
```

The check writes two files to the folder. Both have the same findings:

- `readiness-report.md` is for people.
- `readiness-report.json` is for programs.

Without `-o`, the files go to the current folder. The folder cannot be in the workspace or in a project of the application. The reports contain names and paths of the application, so read them before you share them.

If the target platform uses `${eclipse_home}`, add `--eclipse-home <folder>` with the folder of the Eclipse installation that contains `plugins`. On macOS, this is `Eclipse.app/Contents/Eclipse`.

The report has these parts:

- The version of Equinox in the target platform or in the workspace.
- What this version does not check yet.
- The findings.
- The bundles in the workspace, with their versions and the execution environments that they declare.
- The ways to start the application: launch configurations, launch groups and product files.
- The projects that are not bundles.

A report without a blocker does not show that the application is ready for Java 21. At this time, only an Equinox version that is too old can block the upgrade. The section "Not checked yet" of the report lists what is missing. In the JSON file, this list is `notCheckedYet`.

A completed check has the exit code 0, also if it finds a problem that blocks the upgrade. To find such a problem in a program, read `severity` in the JSON file.

| Severity | `id` in the JSON file | Meaning |
|---|---|---|
| `blocks` | `equinox-too-old` | Equinox is lower than 3.13.0, the lowest version that worked in our tests with bundles for Java 21. |
| `needs-change` | `equinox-not-found` | The check found no Equinox, so it cannot say if Equinox is new enough. |
| `needs-change` | `equinox-several-versions` | There is more than one version of Equinox. |
| `needs-change` | `equinox-version-unreadable` | The version of Equinox is not a valid version. |
| `needs-change` | `execution-environment` | Bundles do not declare `JavaSE-21`, or they also declare other environments. |
| `needs-change` | `unreadable-project` | The check could not read a project or a part of it, for example a linked folder of Eclipse. |
| `needs-change` | `unreadable-target-platform` | There is no active target platform file, or the check could not read a part of the target platform. |
| `needs-change` | `unreadable-start-file` | The check could not read a launch configuration or a product file. |
| `information` | `target-locations-not-read` | The target platform has Maven or p2 locations. |
| `information` | `other-launch` | A launch configuration does not start the application, for example a JUnit test. |
| `information` | `maven-build` | Bundles have a `pom.xml`, so this can be a Tycho application. |

If the check cannot read something, it continues and adds a finding. The report is then not complete. If a file is damaged, correct it and run the check again.

This version has these limits:

- It reads only the workspace, not Maven modules. For each workspace, the report says "PDE application".
- It does not read bundles from Maven or p2 locations of the target platform.
- It does not read target platform files in the format of Eclipse 3.4, or the features that a target platform file selects. It adds a finding for both.
- It does not list projects with a name that starts with a dot, because Eclipse and its plug-ins use such names for internal projects.
- It does not list start scripts.
- It does not search for APIs that Java 21 lacks, for JVM options that Java 21 refuses, or for code that can behave differently.

## Build through a repository mirror

Two downloads must use the mirror: Maven itself, and the packages that the build needs.

1. Set the environment variable `MVNW_REPOURL` to the address of the mirror. The Maven Wrapper then downloads Maven from there:

   ```sh
   export MVNW_REPOURL=https://repo.example.com/repository/maven-group
   ```

   In the Windows command prompt, use `set MVNW_REPOURL=...` (not tested).

2. Add the mirror to the file `.m2/settings.xml` in your home folder:

   ```xml
   <settings>
     <mirrors>
       <mirror>
         <id>mirror</id>
         <mirrorOf>*</mirrorOf>
         <url>https://repo.example.com/repository/maven-group</url>
       </mirror>
     </mirrors>
   </settings>
   ```

3. Run `./mvnw verify`.

For the npm packages of the Agent SDK test, see its [README](agent-sdk-test/README.md#packages).

## Tested and not tested

- Tested on macOS with JDK 21.0.13.1.
- The readiness check: tested on clones of one PDE application and one Tycho application. It was not tested while Eclipse was open. A test locks the file `.metadata/.lock` in place of Eclipse.
- Tested with a local mirror and an empty Maven repository. All downloads used the mirror. The mirror had access to the public repository.
- A checkout with Windows line endings: tested on macOS.
- Windows: not tested.
- A mirror without access to the public repository, or with a login: not tested.
