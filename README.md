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

On Windows, use `mvnw.cmd verify`.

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
- What the check cannot find. Only a test of the application on Java 21 can find these problems.
- The findings.
- The bundles in the workspace, with their versions and the execution environments that they declare.
- The ways to start the application: launch configurations, launch groups and product files.
- The projects that are not bundles.

A report without a blocker does not show that the application is ready for Java 21. The sections "Not checked yet" and "What the check cannot find" of the report list what is missing. In the JSON file, these lists are `notCheckedYet` and `cannotFind`.

A completed check has the exit code 0, also if it finds a problem that blocks the upgrade. To find such a problem in a program, read `severity` in the JSON file.

| Severity | `id` in the JSON file | Meaning |
|---|---|---|
| `blocks` | `equinox-too-old` | Equinox is lower than 3.13.0, the lowest version that worked in our tests with bundles for Java 21. |
| `blocks` | `api-gone` | A bundle uses classes, methods or fields that Java 21 does not have. The check found no other bundle that provides them. |
| `blocks` | `import-gone` | A bundle imports a package that Java 21 does not have. The check found no other bundle that exports it. Equinox does not start such a bundle. |
| `needs-change` | `api-not-imported` | Another bundle provides the missing classes, but the bundle that uses them does not import the package and does not require the other bundle. Equinox then does not find them. |
| `needs-change` | `api-refused` | A bundle calls a method that Java 21 has, but that always fails. Examples are `stop`, `suspend` and `resume` of `java.lang.Thread`. |
| `needs-change` | `javascript-engine` | A bundle requests the JavaScript engine. Java 21 does not have one, so the result of the request is `null`. |
| `needs-change` | `jdk-internal-blocked` | A bundle uses internal JDK classes that Java 21 has but blocks. The finding gives the `--add-exports` options that permit the access. |
| `needs-change` | `security-manager-set` | A bundle sets a security manager. Java 21 refuses this without the option `-Djava.security.manager=allow`. |
| `needs-change` | `equinox-too-old-for-security-manager` | A bundle sets a security manager, but Equinox is older than 3.16.300. Such an Equinox does not start with the option `-Djava.security.manager=allow`. Update Equinox before you add the option. |
| `needs-change` | `not-compiled` | A bundle in the workspace has Java source files but no compiled classes. |
| `needs-change` | `unreadable-classes` | The check could not read a class or a jar in a bundle. |
| `needs-change` | `equinox-not-found` | The check found no Equinox, so it cannot say if Equinox is new enough. |
| `needs-change` | `equinox-several-versions` | There is more than one version of Equinox. |
| `needs-change` | `equinox-version-unreadable` | The version of Equinox is not a valid version. |
| `needs-change` | `execution-environment` | Bundles do not declare `JavaSE-21`, or they also declare other environments. |
| `needs-change` | `unreadable-project` | The check could not read a project or a part of it, for example a linked folder of Eclipse. |
| `needs-change` | `unreadable-target-platform` | There is no active target platform file, or the check could not read a part of the target platform. |
| `needs-change` | `unreadable-start-file` | The check could not read a launch configuration or a product file. |
| `information` | `api-provided` | A bundle uses classes that Java 21 does not have, but another bundle provides them. |
| `information` | `api-gone-handled` | A class uses an API that Java 21 does not have, and also catches the error for a missing API. Logback 1.2 does this. |
| `information` | `script-engine-unknown` | A bundle uses script engines, but the check found no name of the JavaScript engine in the same class. |
| `information` | `security-manager-used` | Bundles use `SecurityManager` in a way that still works on Java 21. This is also for Equinox itself, which sets a security manager only if the application asks for it. |
| `information` | `no-classes` | Bundles have no compiled classes, for example bundles with only translations. |
| `information` | `target-locations-not-read` | The target platform has Maven or p2 locations. |
| `information` | `other-launch` | A launch configuration does not start the application, for example a JUnit test. |
| `information` | `maven-build` | Bundles have a `pom.xml`, so this can be a Tycho application. |

### Search for missing APIs

The check searches the compiled classes of the bundles in the workspace and in the target platform. It also searches the jars inside the bundles. It reads the classes as data and does not load them.

- For a project, the check reads what an export puts into the bundle. This is the compiler output of the source folders in `build.properties`, and the jars in `bin.includes` and `Bundle-ClassPath`. If there is no output of Eclipse, the check reads `target/classes`. Build the application before you run the check.
- The check does not read the jar of a binary project, which is a plug-in that Eclipse imported without its source. It adds the bundle to the `no-classes` finding.
- For a multi-release jar, the check reads the classes that Java 21 uses.
- For each use, the finding has the API and the classes that use it. In `security-manager-used`, it has the bundle in place of the API. The text form shows at most 5 classes for each package. The JSON file has all of them in `uses`.
- A target platform can have Maven or p2 locations, which the check does not read. A bundle from there can provide an API that the report shows as missing.

The list of missing APIs is `engine/src/main/resources/com/kk/jreupgrader/check/java-21-apis.txt`. The tool `engine/tools/ApiList.java` makes it from Java 8 and Java 21 runtimes for macOS, Windows and Linux. The comment in the tool shows how to run it.

### Limits

If the check cannot read something, it continues and adds a finding. The report is then not complete. If a file is damaged, correct it and run the check again.

This version has these limits:

- It reads only the workspace, not Maven modules. For each workspace, the report says "PDE application".
- It does not read bundles from Maven or p2 locations of the target platform.
- It does not read target platform files in the format of Eclipse 3.4, or the features that a target platform file selects. It adds a finding for both.
- It does not list projects with a name that starts with a dot, because Eclipse and its plug-ins use such names for internal projects.
- It does not list start scripts.
- It does not search for JVM options that Java 21 refuses, or for code that can behave differently.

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

## Work on this repository

Do these steps once in each clone:

1. Turn on the git hooks:

   ```sh
   git config core.hooksPath .githooks
   ```

2. Create the file `.git/info/private-words`. Write one word or phrase on each line: names of employers, applications, hosts and people.

The hooks then stop a commit that adds one of these words to a file, a file name or the commit message. Git does not put this list into the repository, because the list would publish the words.

After a change to the readiness check, run it on real bundles:

```sh
./mvnw verify
java engine/tools/CheckRealBundles.java <folder> --works <folder>
```

A folder is an Eclipse workspace, or it contains bundles. You can give several folders in each position. After `--works`, give applications that already work on Java 21, for example an Eclipse installation. A blocker there is a false alarm. The tool also compares the list of APIs with your JDK, and runs the check on damaged files. The exit code is 1 if it finds a problem.

## Tested and not tested

- Tested on macOS with JDK 21.0.13.1.
- The readiness check: tested on clones of one PDE application and one Tycho application. It was not tested while Eclipse was open. A test locks the file `.metadata/.lock` in place of Eclipse.
- The search for missing APIs: tested on the compiled classes of both applications and on 13 libraries from the time of Java 8. It was also tested on an Eclipse installation with 2,100 plug-ins.
- The effect of `api-not-imported`, `jdk-internal-blocked`, `security-manager-set` and `equinox-too-old-for-security-manager`: tested with small bundles in Equinox on Java 21. The last one was tested with 17 versions of Equinox.
- Tested with a local mirror and an empty Maven repository. All downloads used the mirror. The mirror had access to the public repository.
- Windows: tested with JDK 21.0.13 in GitHub Actions, only with the small workspaces of the tests. The job in `.github/workflows/build.yml` builds and tests after each push to `master`.
- Windows with a real application, and Windows 10: not tested. Windows can refuse symbolic links to a normal user. The tests that need links are then skipped, which is also not tested.
- A mirror without access to the public repository, or with a login: not tested.
