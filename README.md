# JRE Upgrader

This tool moves Java 8 OSGi applications with Swing user interfaces to Java 21. It is for applications that developers build with Eclipse PDE or with Maven Tycho.

The tool is not complete. The engine has one command, the readiness check for PDE applications and Tycho applications. The plan is in `.scratch/jreupgrader-v1/spec.md`. The open tickets are in the [GitHub issues](https://github.com/taetrus/j.jreupgrader/issues).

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
| 1 | Failure, for example the folder is not an Eclipse workspace and not a Tycho application |
| 2 | Incorrect use, for example no command |

## Readiness check

The readiness check lists what blocks the upgrade of an application to Java 21. It changes nothing in the application and does not start it. You can run it while Eclipse is open and with uncommitted changes. The check does not use the network.

If the projects are in git, install git on the computer that runs the check. The check asks git which start files belong to the application. The projects do not have to be in git. See [Start files](#start-files).

For a PDE application, give the check the Eclipse workspace:

```sh
java -jar engine/target/jreupgrader.jar check <workspace> -o <folder>
```

For a Tycho application, give the check the root folder of the Maven build. The workspace is optional:

```sh
java -jar engine/target/jreupgrader.jar check <root folder> --workspace <workspace> -o <folder>
```

The check writes a full report and a summary to the folder:

| File | Contents | Can you share it? |
|---|---|---|
| `readiness-report.md` | The full report, for people | No. It has names and paths of the application, and places in its code. |
| `readiness-report.json` | The full report, for programs. It also has all classes that the first file leaves out. | No |
| `summary-to-share.txt` | A short summary without private names | Read it completely, and then decide. See [Summary to share](#summary-to-share). |

Without `-o`, the files go to the current folder. The folder cannot be in the workspace, in the Maven build or in a project of the application.

If the target platform uses `${eclipse_home}`, add `--eclipse-home <folder>` with the folder of the Eclipse installation that contains `plugins`. On macOS, this is `Eclipse.app/Contents/Eclipse`.

The full report has these parts:

- A warning that the report is private.
- The kind of application: PDE application or Tycho application.
- For a Tycho application, the version of Tycho, and if it is known to build for Java 21. Tycho 4.0.13 and 5.0.4 did this in our tests.
- The version of Equinox in the target platform or in the application.
- What this version does not check yet.
- What the check cannot find. Only a test of the application on Java 21 can find these problems.
- How many bundles miss an API, and for how many of them the extension bundle will be sufficient. See [Extension bundle](#extension-bundle).
- The findings.
- The problems in target bundles that are not in use. See [Target bundles in use](#target-bundles-in-use).
- The bundles of the application, with their versions and the execution environments that they declare.
- The ways to start the application: launch configurations, launch groups and product files.
- The launcher scripts of the application, with the `java` commands in each one. See [Launcher scripts](#launcher-scripts).
- The projects that are not bundles.

A report without a blocker does not show that the application is ready for Java 21. The sections "Not checked yet" and "What the check cannot find" of the report list what is missing. In the JSON file, these lists are `notCheckedYet` and `cannotFind`.

A completed check has the exit code 0, also if it finds a problem that blocks the upgrade. To find such a problem in a program, read `severity` and `inUse` of each finding in the JSON file. A finding blocks the upgrade only if `severity` is `blocks` and `inUse` is `true`.

A target bundle is a bundle of the target platform that the application does not build. It can belong to your organization or to a third party. The check does not know who owns it. If the target platform has an exported copy of a bundle of the application, the check counts the copy as a target bundle.

| Severity | `id` in the JSON file | Meaning |
|---|---|---|
| `blocks` | `equinox-too-old` | Equinox is lower than 3.13.0, the lowest version that worked in our tests with bundles for Java 21. |
| `blocks` | `api-gone` | A bundle uses classes, methods or fields that Java 21 does not have. The check found no other bundle in use that provides them. |
| `blocks` | `import-gone` | A bundle imports a package that Java 21 does not have. The check found no other bundle in use that exports it. Equinox does not start such a bundle. |
| `blocks` | `jvm-option-refused` | A start file has JVM options that stop Java 21 from starting. Examples are `-XX:MaxPermSize` and `-Djava.ext.dirs`. |
| `needs-change` | `api-not-imported` | Another bundle provides the missing classes, but the bundle that uses them does not import the package and does not require the other bundle. Equinox then does not find them. |
| `needs-change` | `api-refused` | A bundle calls a method that Java 21 has, but that always fails. Examples are `stop`, `suspend` and `resume` of `java.lang.Thread`. |
| `needs-change` | `javascript-engine` | A bundle requests the JavaScript engine. Java 21 does not have one, so the result of the request is `null`. |
| `needs-change` | `jdk-internal-blocked` | A bundle uses internal JDK classes that Java 21 has but blocks. The finding gives the `--add-exports` options that permit the access. |
| `needs-change` | `security-manager-set` | A bundle sets a security manager. Java 21 refuses this without the option `-Djava.security.manager=allow`. |
| `needs-change` | `equinox-too-old-for-security-manager` | A bundle sets a security manager, but Equinox is older than 3.16.300. Such an Equinox does not start with the option `-Djava.security.manager=allow`. Update Equinox before you add the option. |
| `needs-change` | `not-compiled` | A bundle of the application has Java source files but no compiled classes, or Eclipse compiled classes with errors. |
| `needs-change` | `source-needs-encoding` | Java source files are not valid UTF-8, and the project has no explicit encoding for them. A build with Java 21 can stop there or damage the text in the classes. |
| `needs-change` | `unreadable-classes` | The check could not read a class or a jar in a bundle. |
| `needs-change` | `equinox-not-found` | The check found no Equinox, so it cannot say if Equinox is new enough. |
| `needs-change` | `tycho-not-found` | The check did not find the version of Tycho in the Maven build, or in one of its modules. |
| `needs-change` | `equinox-several-versions` | There is more than one version of Equinox. |
| `needs-change` | `equinox-version-unreadable` | The version of Equinox is not a valid version. |
| `needs-change` | `execution-environment` | Bundles do not declare `JavaSE-21`, or they also declare other environments. |
| `needs-change` | `unreadable-project` | The check could not read a project or a part of it, for example a linked folder of Eclipse. It can also be a module that has no manifest before the build, or a damaged settings file of Maven. |
| `needs-change` | `unreadable-target-platform` | There is no target platform file, or the check could not read a part of the target platform. The workspace of a Tycho application can also use a different target file than the Maven build. |
| `needs-change` | `target-bundles-missing` | Target bundles are not on this computer, so the check did not search them. They can have blockers that the report does not show. Build the application, and run the check again. |
| `needs-change` | `target-locations-not-read` | The build can take each bundle of a p2 site. The check reads only Equinox from there, and what Equinox needs. The other bundles can have blockers that the report does not show. The check can search them if a target file has a list of the units. |
| `needs-change` | `unreadable-start-file` | The check could not read a launch configuration, a product file, an `.ini` file or a script. It also does not search a file that is larger than 10 MB. |
| `needs-change` | `other-folder-in-workspace` | A project of the Maven modules is also in the workspace, but in a different folder. The check reads only the folder of the module. |
| `information` | `only-in-maven` | Bundles or other projects are in the Maven modules, but not in the workspace. |
| `information` | `only-in-workspace` | Bundles or other projects are in the workspace, but not in the Maven modules. The check does not search them. |
| `information` | `tycho-not-tested` | We did not test if this version of Tycho builds for Java 21. |
| `information` | `api-provided` | A bundle uses classes that Java 21 does not have, but another bundle provides them. |
| `information` | `api-gone-handled` | A class uses an API that Java 21 does not have, and also catches the error for a missing API. Logback 1.2 does this. |
| `information` | `script-engine-unknown` | A bundle uses script engines, but the check found no name of the JavaScript engine in the same class. |
| `information` | `security-manager-used` | Bundles use `SecurityManager` in a way that still works on Java 21. This is also for Equinox itself, which sets a security manager only if the application asks for it. |
| `information` | `default-charset` | Calls use the default charset, for example to read a text file. Java 21 uses UTF-8, and Java 8 uses the charset of the system. |
| `information` | `locale-data` | Calls use locale data to format or parse dates, times or numbers. This data is different in Java 21. |
| `information` | `jvm-option-warning` | A start file has JVM options that Java 21 ignores or gives a warning for. An example is `-XX:+PrintGCDetails`. |
| `information` | `source-not-utf8` | Java source files are not valid UTF-8, but the project has an explicit encoding for them. If this encoding is UTF-8, the current build probably has the damage already: U+FFFD in place of characters in the compiled classes. There is no damage if these characters are only in comments. The upgrade does not change these files. With a different encoding, the files can be correct. |
| `information` | `source-encoding-not-set` | Projects have Java source files with text outside ASCII, but no explicit encoding. |
| `information` | `no-classes` | Bundles have no compiled classes, for example bundles with only translations. |
| `information` | `start-files-not-read` | Folders have start files that git does not track. The check does not read these files. |
| `information` | `start-files-without-git` | The check could not ask git about the start files in these folders. A finding can thus be about a copy that does not belong to the application. The text gives the reason. |
| `information` | `bundles-in-use-not-known` | The check does not know which target bundles are in use, so it treats all of them as in use. The text gives the reason, and the start file if there is one. |
| `information` | `other-launch` | A launch configuration does not start the application, for example a JUnit test. It can also be a product file that is not in a Maven module. |
| `information` | `maven-build` | Bundles have a `pom.xml`, but no build with Tycho has them as modules. The finding is also for modules that are only in a Maven profile, and for profiles that the check does not read. It can also be for a workspace with more than one Maven build. |

### Summary to share

The summary helps other people to see which problems an application has. The check makes it only from this information:

- Counts, for example of bundles, findings and launcher scripts.
- The kind of application, and the versions of Tycho and Equinox.
- The numbers of target bundles in use and not in use. The findings about target bundles that are not in use are in their own section.
- The execution environments that Eclipse knows. The summary counts other ones as `other`.
- The numbers of bundles for which the extension bundle will be sufficient or not sufficient. For the second group, the summary has only the APIs that the extension bundle does not give back.
- The `id` of each kind of finding in the table above. The kind `other-launch` is not in the summary, because it does not show a problem with Java 21.
- The JDK APIs and JVM options that are in the lists of the check. An option has no value. For a class in a package that Java 21 blocks, the summary has only the package, because the list does not have the classes.
- The names and versions of target bundles, if the name matches the list of public vendors. The summary counts all others as "other bundles". A version has only its numbers.

The summary does not use the texts of the full report. It does not name the bundles of the application. This is also true if a bundle has the name of a public vendor, or if the target platform has a copy of it. If a finding is of a kind that nobody permitted, the summary only counts it.

**Read the summary completely before you share it. You decide if you can share it.** The check cannot know what is private for you:

- A private target bundle can have a name that starts like a public one, for example `org.apache.example`. The summary then shows this name.
- The versions of the public bundles, or the number of bundles, can be private in your company.

The summary shows the names with the most uses first. It shows at most 8 names in a list, and at most 20 packages or JVM options below each other. In `default-charset` and `locale-data`, the calls in jars inside bundles of the application are in the same list as the calls in target bundles. The line above the list has the number of target bundles and the number of jars.

The list of public vendors is `engine/src/main/resources/com/kk/jreupgrader/check/public-vendors.txt`. The permitted kinds of finding are in `Summary.java`.

### Tycho applications

The Maven modules decide which bundles belong to a Tycho application. The check follows the modules in each `pom.xml`, also modules in modules. It can also read modules without a `pom.xml`, if the build uses the pomless extension of Tycho.

If you also give the workspace, the report shows the differences between the modules and the workspace. You can also give only the workspace. The check then looks for the Maven build in the folders of the projects and in the folders above them. It also looks in the folders of the parent POMs. If a build with Tycho has one of the projects as a module, the application is a Tycho application.

Of the Maven profiles, the check reads only those that are active by default. If a different profile has modules, the check also reads the modules. If it has other settings that can change the result, the finding `maven-build` names the profile.

### Target platform

The check reads the target file that the application uses. For a PDE application, this is the active target platform of the workspace. For a Tycho application, these are the target files in the configuration of Tycho. The check also reads the dependencies and the p2 repositories in the POMs. It uses the dependencies only if the version of Tycho does. Tycho 2.7.5 does not use them without the option `pomDependencies`.

A target platform can get its bundles from Maven or from a p2 site. The check does not download them. It uses the files that Maven, Tycho and Eclipse keep on this computer:

| Files | Folder |
|---|---|
| Bundles and POMs from Maven | The local Maven repository |
| Bundles and metadata that Tycho keeps from p2 sites | `p2` and `.cache/tycho` in the local Maven repository |
| Bundles and metadata that Eclipse keeps from p2 sites | `.metadata/.plugins/org.eclipse.pde.core` in the workspace, and `.p2/pool` in your home folder |
| A p2 site in a local folder | The folder in the target file |

Build the application before you run the check, so that these files are there. If a file is missing, the report says which one.

Eclipse and Tycho resolve each artifact in a Maven location alone. A location can thus give several versions of the same artifact, and the check reads all of them.

The check finds the local Maven repository in `.mvn/maven.config` or in `.m2/settings.xml` in your home folder. The default is `.m2/repository`. To use a different one, add `--maven-repository <folder>`.

### Target bundles in use

A target platform can have bundles that the application does not start. A problem in such a bundle does not block the upgrade. A target bundle is in use if at least one way to start contains it. The report has the problems in all other target bundles in the section "Problems in target bundles that are not in use". The numbers of findings that block the upgrade, need a change or are for information do not include them.

In the JSON file, each finding has `inUse`. It is `false` only for a finding about target bundles that are not in use. The list `targetBundles` has each target bundle that the check could read, also with `inUse`.

The check reads the list of bundles in each launch configuration, also in the format of old Eclipse versions:

- If the list names a version of a bundle, only this version is in use. If it names no version, or a version that the target platform does not have, each version of the bundle is in use.
- A bundle that the list takes from the workspace is not a target bundle. If the application has no project with this name, the target bundle with the name is in use.
- `org.eclipse.equinox.launcher` and `org.eclipse.osgi` are always in use, also if the list does not have them. Eclipse can add more bundles to an Eclipse Application launch from an old version of Eclipse. The check treats all of them as in use: `org.eclipse.equinox.app`, `org.eclipse.equinox.common`, `org.eclipse.equinox.preferences`, `org.eclipse.equinox.registry`, `org.eclipse.core.jobs` and `org.eclipse.core.contenttype`.
- A launch group contains what its launch configurations contain. The check reads them as ways to start.

A product file names only some of the bundles of a product. Tycho adds the bundles that these bundles need, so the check calculates them:

- The type of the product decides if the check reads its plug-ins, its features or both. A feature can be a project of the application, or come from a folder, a p2 site or a Maven artifact in the target platform. The check also reads the features and bundles that a feature includes or needs.
- A bundle needs the packages, bundles and capabilities that its manifest names. A fragment needs its host. An optional requirement counts only if the manifest has the directive `x-installation:=greedy`.
- If several target bundles can give what a bundle needs, all of them are in use. The check does not know which of them Tycho takes. The result can thus have more bundles than the product.
- If a product names a version that the target platform does not have, each version of the bundle is in use.
- `org.eclipse.osgi`, `org.eclipse.equinox.launcher` with its fragments, and the bundles that have a start level in the product file are also in use. It is the same for the bundles that a `p2.inf` file of the product, a feature or a bundle names.
- The check uses the same rules for the product file of a PDE application.

A launch configuration can let Eclipse add the required bundles at the start. The check then uses the same calculation, with these differences:

- Eclipse adds each project to the launch configuration. The check does not count a project if the launch configuration excludes it, or if `automaticAdd` is `false`.
- Optional requirements count, if the launch configuration does not exclude them.
- The fragments of a bundle in use are also in use.
- The bundle of the product or application that the launch configuration starts is in use. It is the same for the implicit dependencies in the target platform file.
- Eclipse also starts if a target bundle needs something that is not there, so this is not a reason for a finding. If a project needs it, this is a reason, because another developer can have it.
- Eclipse does not read `p2.inf` files.

The baseline of the upgrade can find more bundles in use. The report says this too.

In these cases, the check does not know which target bundles are in use. All target bundles are then in use, and the finding `bundles-in-use-not-known` gives the reason:

- The check does not find a plug-in or a feature that a product names, or something that they need. If a bundle has only a start level, or only a `p2.inf` file names it, this is not a reason.
- A bundle of the product is not on this computer. The check then does not know what this bundle needs.
- A bundle of the product is a jar without a manifest of a bundle, and the target file has its own instructions for the jar.
- A `p2.inf` file has an expression (`matchExp`), or the check cannot read the file.
- A product has its own `config.ini` file, and this file can have a list of bundles. It is the same if the check does not find the file.
- The application has a product file, but the check does not know all bundles of the target platform. For example, a location is not read, a Maven artifact is missing, or the build can take each bundle of a p2 site.
- A product includes a Java runtime.
- A launch configuration lets Eclipse add the required bundles, and one of these conditions is true:
  - One of these bundles is not on this computer.
  - The check does not find a project that the launch configuration names, or something that a project needs.
  - The check does not find the product or application that the launch configuration starts, and a target bundle is not on this computer.
  - One of these bundles is a jar without a manifest of a bundle, and optional requirements count.
  - The check does not know all bundles of the target platform.
- A launch configuration selects all bundles, or it selects features.
- A launch configuration has its own `config.ini` file, or it has no list of bundles.
- The arguments of a launch configuration can replace its list. These are `-configuration` and `-Dosgi.bundles`.
- A launch group starts a launch configuration that is not one of the ways to start in the report, for example a JUnit test.
- The check could not read a start file.
- The check found no way to start the application.

A finding for several bundles, for example `default-charset` or `no-classes`, is there one time for the bundles in use and one time for the others. Only the versions of Equinox in use can cause `equinox-several-versions` and `equinox-too-old-for-security-manager`.

A target bundle can be missing on this computer. If the target platform gets it from Maven, the check does not know the name of the bundle, so the bundle is in use. It is the same for a jar without a manifest, if the target file gives a name to the bundle that Eclipse makes from it. The list `targetBundles` does not have the missing bundles. The finding `target-bundles-missing` names them, and it also has `inUse`.

### Search for missing APIs

The check searches the compiled classes of the bundles in the application and in the target platform. It also searches the jars inside the bundles. It reads the classes as data and does not load them.

- For a project, the check reads what an export puts into the bundle. This is the compiler output of the source folders in `build.properties`, and the jars in `bin.includes` and `Bundle-ClassPath`. Build the application before you run the check.
- For a PDE application, the check reads the output of Eclipse. If there is none, it reads the output of Maven in `target`. For a Tycho application, it reads `target` first, and the output of Eclipse only if `target` has no classes.
- If `build.properties` has source folders for a jar, for example `source.app.jar`, the check reads the compiled classes and not the jar.
- If a source file has errors, Eclipse writes a class without the code of the methods with errors. The check cannot search this code, so it adds a `not-compiled` finding. Build the application without errors, and run the check again.
- The check does not read the jar of a binary project, which is a plug-in that Eclipse imported without its source. It adds the bundle to the `no-classes` finding.
- For a multi-release jar, the check reads the classes that Java 21 uses.
- For each use, the finding has the API and the classes that use it. In `security-manager-used`, it has the bundle in place of the API. In `import-gone`, it has only the packages. In `not-compiled`, it has the start of the error message of Eclipse. The text form shows at most 5 classes for each package, but it shows each place in `default-charset` and `locale-data`. The JSON file has all of them in `uses`.
- A target bundle provides an API for another bundle only if it is in use. If only target bundles that are not in use have the API, the finding names them.
- A target bundle can be missing on this computer. If p2 metadata gives its packages, the check uses them. If not, such a bundle can provide an API that the report shows as missing.

The list of missing APIs is `engine/src/main/resources/com/kk/jreupgrader/check/java-21-apis.txt`. The tool `engine/tools/ApiList.java` makes it from Java 8 and Java 21 runtimes for macOS, Windows and Linux. The comment in the tool shows how to run it.

### Extension bundle

If a target bundle in use needs an API that Java 8 had, but does not import it, the upgrader will add an extension bundle. This bundle gives back JAXB, activation, JAX-WS, SOAP, CORBA, and the parts of `javax.annotation` and `javax.transaction` that Java 8 had. All bundles of the application will then see these APIs, also without an import. `docs/adr/0003-extension-bundle-for-removed-java-apis.md` has the reasons.

**The extension bundle does not exist yet. All information about it is an estimate.** A missing API keeps its severity until the extension bundle is there.

In the findings `api-gone`, `import-gone`, `api-not-imported` and `api-gone-handled`, each API has one of these results:

| Text form | `extensionBundleGivesBack` in the JSON file | Meaning |
|---|---|---|
| `extension bundle: yes` | `true` | The extension bundle will give the API back to this bundle. |
| `extension bundle: no` | `false` | The extension bundle will not have the API, for example `sun.audio`. The result is the same if the bundle cannot use the package from the extension bundle. |

The extension bundle will export its packages without a version. In OSGi, this is the version 0.0.0. If a bundle has a mandatory import that needs a higher version, for example `javax.xml.bind;version="2.2"`, Equinox does not start the bundle. The result is then `no`, also for the fragments of this bundle. An optional or dynamic import with a version does not change the result, because Equinox then finds the class without the import.

The check does not find these reasons why the extension bundle does not help:

- An import has a different attribute, for example `bundle-version` or `bundle-symbolic-name`.
- Another bundle exports only a part of the same package, and an import uses this bundle.
- The jars for the extension bundle do not have a class of Java 8. The jars of GlassFish CORBA 4.2.5 do not have 6 of the classes. Ticket 15 in `.scratch/jreupgrader-v1/issues` has their names.

In our tests of the first two reasons, the bundle also did not get the class on Java 8.

The report and the summary have two numbers for the target bundles in use, and two for the bundles of the application:

- The extension bundle is sufficient: it gives back all APIs that the bundle misses.
- The extension bundle is not sufficient: the bundle also misses other APIs, or only other APIs. The summary lists these APIs. It also lists a package here if a mandatory import needs a version higher than 0.0.0.

These numbers include the findings `api-gone`, `import-gone` and `api-not-imported`. They do not include `api-gone-handled`, because it does not show a problem. They also do not include other problems, for example `jdk-internal-blocked`, `api-refused` or `javascript-engine`. For a jar inside a bundle of the application, the bundle counts.

The list of packages is `engine/src/main/resources/com/kk/jreupgrader/check/extension-bundle-packages.txt`. The build of the extension bundle can use the same list. A test compares it with the list of missing APIs.

### Code that can behave differently

Some code builds and starts on Java 21, but gives another result. The upgrade keeps the Java 8 behaviour with two options, `-Dfile.encoding=COMPAT` and `-Djava.locale.providers=COMPAT`. The findings `default-charset` and `locale-data` show the code that depends on these options. They do not block the upgrade.

- For a bundle of the application, the finding has each place, for example `com.example.Reader:12`. The number is the line in the source file. If the class has no line numbers, the finding has only the class.
- The name of a constructor starts with `new`, for example `new java.io.FileReader`.
- For target bundles, and for jars inside bundles of the application, the finding has only the number of calls. Target bundles that are not in use have their own finding.
- A call that gives the charset is not a finding. If the code sets the charset later, for example with `setEncoding`, the call is a finding.
- A call that gives the locale is a finding, because Java 21 has other data for the same locale.
- For an object that formats, for example a `SimpleDateFormat`, the finding is the line that makes the object.
- `String.format` and similar methods are a finding if the format has a number or a date, for example `%d` or `%tY`. They are also a finding if the check does not know the format, for example because it is in a variable.

Not each call in `locale-data` gives another result. This depends on the locale and on the format. For example, `%d` was different for 14 of 159 locales in our tests. 13 of them are Arabic, and one is Hindi.

The list of these calls is `engine/src/main/resources/com/kk/jreupgrader/check/java-21-behaviour.txt`. Each call gave another result on Java 21 in a test, or is a variant of such a call.

The check also reads the Java source files of all projects, also those for tests. An explicit encoding comes from these settings:

| Application | Settings |
|---|---|
| PDE application | The encoding of the project, folder or file in `.settings/org.eclipse.core.resources.prefs`, or `javacDefaultEncoding` in `build.properties` (PDE reads this property, but such an export is not tested) |
| Tycho application | `project.build.sourceEncoding` in the POM, or `encoding` in the configuration of `tycho-compiler-plugin`. This can be in `plugins`, in `pluginManagement` or in the execution `default-compile`. |

An encoding that only the Eclipse workspace has is not explicit, because it is not a part of the project.

For a `source-needs-encoding` finding, set the encoding that the files have in one of these settings. The options `-Dfile.encoding=COMPAT` and `-Djava.locale.providers=COMPAT` do not help here, because the damaged text is in the compiled classes.

### Start files

A start file is a launch configuration, a product file, an `.ini` file or a script. The table in [JVM options](#jvm-options) has the names of these files.

An application folder can also contain copies of such files, for example in a runtime folder or in an install package. These copies do not belong to the application. The check reads only these start files:

- The start files that git tracks in the projects of the application. A file that you added with `git add` counts, also before the commit.
- The launch configurations that Eclipse keeps in the `.metadata` folder of the workspace. Git does not have to track them.

For a Tycho application, git must track the start file, and the start file must also be in a Maven module. A launch configuration that is not in a Maven project also counts, because Eclipse can keep it in any folder.

A start file that git does not track is not a way to start and has no findings of its own. The finding `start-files-not-read` names its folder. If a complete folder is not in git, the finding names only this folder, and not the folders in it. Look for a new file that you did not add to git yet. Add it, and run the check again.

Each project can have its own git repository, and a repository can be inside another one.

In these cases, the check cannot ask git. It then does not know which start files are copies, so it also reads the copies:

- The project is not in a git repository. It can also be a folder in the project, for example a symbolic link to a folder outside the repository.
- Git is not installed, or it is not on the `PATH`.
- Git refuses to read the repository, for example because the folder belongs to another user.

The finding `start-files-without-git` names the folders and gives the reason. The result for the other projects does not change. For a Tycho application, the rule for Maven modules also applies in these cases.

The only git command that the check runs is `git ls-files`. In our tests, the check did not change the repository or its index. The check also turns off the setting `core.fsmonitor` for this command. With this setting, git can start a program.

### Launcher scripts

The report lists each script of the application, because the upgrade must also change the scripts that start Java. A script is not a way to start, because the check does not know what the script is for. [Start files](#start-files) describes which scripts belong to the application. The table in [JVM options](#jvm-options) has the names of these files.

For each script, the list has the line of each `java` command, and one of these results:

| `startsEquinox` in the JSON file | Meaning |
|---|---|
| `yes` | The command starts Equinox. It has the jar `org.eclipse.osgi` or `org.eclipse.equinox.launcher` after `-jar`, or the main class of one of them. |
| `no` | The command has a different jar, or it starts no program, for example `java -version`. It can also have a different main class, if the names in the class path are known and none of them is similar to Equinox. |
| `unknown` | The check cannot know this. For example, the name of the jar is only in a variable, or the script perhaps only shows the command to the user. |

The list also says if exactly one `java` command in the script starts Equinox. In the JSON file, this is `exactlyOneStartsEquinox`. The upgrader will add JVM options only to a script with the result `yes`. The result is `unknown` if a command with the result `unknown` can change the answer.

- A script without a `java` command is also in the list, because it can start the launcher of the product.
- The check decides only from the names of the jars and of the main class. If the name of a different jar contains `osgi` or `equinox`, or is `startup.jar`, the result is `unknown`. For all other names, the result is `no`, also if the jar contains Equinox.
- The check does not calculate the values of variables. If the script sets `JAR=plugins/org.eclipse.osgi.jar` and starts `java -jar "$JAR"`, the result is `unknown`.
- The program can also be a variable, for example `"$JAVACMD"` or `%JAVA_EXE%`. If the name of the variable does not contain `java`, the command must have `-jar`, a class path or a main class of Equinox.
- A command in a comment does not count. A command that continues on the next line is one command, and its line is the line with the program.
- The check also finds a command in a part of the script that never runs.
- The result is never `yes` in these places, because the check does not know if the script starts the command:
  - the text of a variable, for example `CMD="java -jar app.jar"`
  - a text in quotes with more than one line, or a here-document
  - the arguments of a program that the check does not know, for example `setsid java -jar app.jar`
  - the arguments of `Start-Process` in PowerShell
- The check ignores the arguments of programs that only show or search text, for example `echo` and `grep`.
- If the first line of a script names a different program, for example Python, the check does not search the script. It also does not search a script that it cannot read. The report then says "not searched", and `javaCommands` in the JSON file is `null`.

The summary has only the number of scripts, and how many of them have exactly one `java` command that starts Equinox.

### JVM options

Java 21 does not start if it gets an option that it refuses. The check searches for such options in these files:

| File | Name of the file | Comments that the check ignores |
|---|---|---|
| Launch configuration | `*.launch` | `<!-- -->` |
| Product file | `*.product` | `<!-- -->` |
| File for the Eclipse launcher | `*.ini` | Lines that start with `#` or `;` |
| Script for Windows | `*.bat`, `*.cmd` | `rem`, and lines that start with `::` |
| PowerShell script | `*.ps1` | `#` and `<# #>` |
| Script for macOS | `*.sh`, `*.command`, and files without an extension that start with `#!` | `#` |

- The check reads these files as [Start files](#start-files) describes. It does not read the output of a build.
- Look at start files in other places yourself, for example a start script on a production computer. The report reminds you of this.
- A finding is for one file. In `uses`, it has each option, and its places with the line, for example `run.bat:12`.
- The check searches the text and does not run a script. It also finds an option in a part that never runs, or in a command for a different program. In a shell script, it can find an option in a comment after text in quotes that has more than one line.
- With `-XX:+IgnoreUnrecognizedVMOptions`, Java 21 ignores the options that it does not know, for example `-XX:MaxPermSize`. If a file has this option, they are `jvm-option-warning`. The check does not know if the option is in the same command, so look at each command. Java 21 still refuses some options, for example `-Djava.ext.dirs`.
- The Eclipse launcher tells Java the same for the options after `-vmargs` in its `.ini` file. In such a file, options that Java 21 does not know are thus also `jvm-option-warning`. We tested this only on macOS, and the finding says so. On Windows, start the application with Java 21 to make sure.
- The options of a product file go to such an `.ini` file, but Eclipse and other tools can also use them with the command `java`. In a product file, they are thus `jvm-option-refused`.
- Some options of Java 8 are diagnostic or experimental in Java 21. They are not a finding if the option that permits them is before them in the file, for example `-XX:+UnlockDiagnosticVMOptions`.
- `-Djava.ext.dirs` and `-Djava.endorsed.dirs` are a finding only if they have a value. Java 21 starts without one.

The list of options is `engine/src/main/resources/com/kk/jreupgrader/check/java-21-jvm-options.txt`. The test `JvmOptionListIT` starts Java 21 with each option in the list, and compares the result with the report. Options for only one kind of processor, for example `-XX:UseSSE`, are not in the list.

### Limits

If the check cannot read something, it continues and adds a finding. The report is then not complete. If a file is damaged, correct it and run the check again.

This version has these limits:

- It does not run Maven or p2. It calculates which bundles they choose, so the version of a bundle can be different.
- It does not read the options of the Maven command, or the profiles in the Maven settings.
- It does not read the filters in the target platform configuration of Tycho. It adds a finding.
- It does not read the mirrors in the Maven settings. If Maven uses a mirror for a p2 site, the check can fail to find the metadata of the site. The report then says so.
- It does not read target platform files in the format of Eclipse 3.4, or the features that a target platform file selects. It also does not read a target platform file that another one refers to. It adds a finding for each of these.
- It does not read the list of bundles in a `config.ini` file, or the features that a launch configuration selects. If the application starts with one of them, all target bundles are in use.
- It does not compare the versions of capabilities, or the conditions in a `p2.inf` file. More bundles can thus be in use than in the product.
- It does not know the target bundles that the application installs while it runs, or that only a file contains that is not in the list of ways to start. Examples are a script with its own `config.ini` file, and a launch configuration of another type. The report can say that these bundles are not in use.
- It does not list projects with a name that starts with a dot, because Eclipse and its plug-ins use such names for internal projects.
- It searches for JVM options only in the files of the table above. It does not search other files that can have them, for example `pom.xml`, `.mvn/jvm.config` and `Info.plist`.
- It does not find an option that Java 21 refuses only because of its value, for example `-Xss` with a small size.
- It does not find an option that Java 8 does not have, for example `--add-modules=java.se.ee`.
- It does not read the encoding that a Maven module gives only to `maven-compiler-plugin`.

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

Each test of the engine has a time limit of 30 seconds. If a test needs more time, find the reason first. The limit is in `engine/src/test/resources/junit-platform.properties`.

After a change to the readiness check, run it on real bundles:

```sh
./mvnw verify
java engine/tools/CheckRealBundles.java <folder> --works <folder>
```

A folder is an Eclipse workspace, the root folder of a Tycho application, or it contains bundles. You can give several folders in each position. After `--works`, give applications that already work on Java 21, for example an Eclipse installation. A blocker there is a false alarm. The tool also compares the list of APIs with your JDK, and runs the check on damaged files. The exit code is 1 if it finds a problem.

## Tested and not tested

- Tested on macOS with JDK 21.0.13.1.
- The readiness check: tested on clones of one PDE application and two Tycho applications, one with Tycho 4.0.13 and one with Tycho 5.0.4. It was not tested while Eclipse was open. A test locks the file `.metadata/.lock` in place of Eclipse.
- Target platforms with p2 locations: tested with one real target file with 5 p2 locations, and with the files that Eclipse kept for it. The check chose the same 318 bundles as Eclipse, with the same versions. It leaves out bundles that contain only source code. It also chose 10 bundles for macOS, because Eclipse made its list on Windows.
- Metadata that Tycho keeps from p2 sites: tested with the metadata of 3 Eclipse releases in a real local Maven repository. The application was a small one.
- The pomless extension, p2 repositories in a POM, profiles, and a target file from a different build: tested only with small applications.
- The default of `pomDependencies`: read from the classes of Tycho 2.7.5, 4.0.4, 4.0.13, 5.0.3 and 5.0.4. Tycho 3 is not tested.
- The `subprojects` of Maven 4: tested only with a small application, and not with Maven 4.
- The search for missing APIs: tested on the compiled classes of the three applications and on 13 libraries from the time of Java 8. It was also tested on an Eclipse installation with 2,100 plug-ins.
- The list of packages for the extension bundle: compared with the Java 8 and Java 21 runtimes on macOS (1.8.0_514 and 21.0.13.1). It has 51 packages. The list of Java 8 packages in Equinox 3.17.200 also has all of them.
- The rule for imports with a version: tested on macOS and Java 21 with Equinox 3.17.200 and 3.24.300. A small extension bundle exported `javax.xml.bind` without a version, and 8 bundles used one class of it. The 2 bundles with a mandatory import that needs version 2.2 did not start. The other 6 found the class. Java 8 with Equinox 3.17.200, without the extension bundle, gave the same results.
- The numbers for the extension bundle: tested on a folder with 1,564 jars from a local Maven repository. The check found 875 target bundles there. 9 of them missed an API, and the extension bundle was sufficient for 1 of them. One of the other 8 has an import that needs a version. The complete extension bundle does not exist, so these results are not tested with it.
- The effect of `api-not-imported`, `jdk-internal-blocked`, `security-manager-set` and `equinox-too-old-for-security-manager`: tested with small bundles in Equinox on Java 21. The last one was tested with 17 versions of Equinox.
- The calls in `default-charset` and `locale-data`: tested on macOS with Java 8 and Java 21, for 159 locales and with the system charset ISO-8859-9. The two `COMPAT` options restored the Java 8 results of these calls, with few exceptions. Ticket 05 in `.scratch/jreupgrader-v1/issues` has the numbers. Windows is not tested.
- Source files that are not UTF-8: tested with the compilers of Java 21 and of Eclipse (ecj 3.29 and 3.46), and with Tycho 4.0.13. The compiler of Java 21 stops. The compiler of Eclipse and Tycho damage the text and do not stop. The results are the same without an encoding and with the explicit encoding UTF-8. These tests ran on macOS.
- The list of JVM options: tested on macOS with JDK 1.8.0_514 (x86_64) and JDK 21.0.13.1 (arm64 and x86_64), and on Windows with JDK 21.0.13. The test `JvmOptionListIT` failed two times on one computer with Windows 10 and JDK 21.0.2, each time for other options. In the second run, Java did not start in 33 cases. In 27 of them, its message was about too little memory, because the test starts Java many times at the same time. The test now uses a small heap. This is not tested on that computer yet. Java 8 on Windows is not tested. For the options that Java 21 on macOS does not know, we searched its JVM library for Windows. The library does not have their names.
- JVM options in an `.ini` file: tested with the launcher of an Eclipse installation on macOS and JDK 21.0.13.1. The launcher for Windows is not tested.
- The start files that git tracks: tested on macOS with git 2.56.1. The tests have names with spaces and with characters outside ASCII, and a repository inside another one. They also have a computer without git, and a repository that git refuses. On a copy of a real application, we added a runtime folder and an install folder with start files. Before this rule, the report had 3 blockers from these copies. Now it has none. On Windows 10, the check of one real application read only the start files that git tracks. The developer confirmed that the 3 folders that it did not read do not belong to the application.
- The target bundles in use: the rules for launch configurations come from the source code of PDE 3.10.0 and 3.13.700. We compared only two launch configurations with a running Eclipse. On macOS, a separate script read 48 real launch configurations and applied the same rules. For each one, its result was the same as in the report. 7 have a list of bundles that the check can use, and 3 of these are in the old format. For 9 others, the check did not know the bundles, and the reason was the same too. This comparison is older than the calculation of the bundles that Eclipse adds, and 5 of the 9 let Eclipse add them. 32 are not a way to start, for example JUnit tests. That the arguments replace the list was tested with Equinox 3.24.200. We also used one of the lists with the 2,104 bundles of an Eclipse installation as the target platform. 13 bundles were in use. On Windows, only the tests of the build ran for this, and they passed.
- The target bundles of a product: the rules come from the source code of p2 (`org.eclipse.equinox.p2.publisher.eclipse` 1.6.400) and Tycho 4.0.13. On macOS, we built 11 products and compared their `plugins` folders with the result of the check. 10 came from a real application with Tycho 5.0.4. 5 of these had only a few plug-ins or one feature, so Tycho added most of their bundles. One came from an application with Tycho 4.0.13. No bundle was missing in the result. The result had 1 to 9 more bundles in the 10 products, and none in the other one. Ticket 14 has the numbers. We also built 6 small products with `config.ini` and `p2.inf` files, and no bundle was missing. A product with features from a p2 site is tested only with a small application. A product that Eclipse exported is not tested. On Windows, only the tests of the build ran for this, and they passed.
- The bundles that Eclipse adds at the start: compared with the `config.ini` files that Eclipse wrote for two real launch configurations. No bundle was missing in the result. For the second one, the target platform was an Eclipse installation with 2,104 bundles. Eclipse started 11 of them, and 18 were in use.
- The search for JVM options: tested on 879 real scripts, `.ini` files, launch configurations and product files. Ticket 06 has the result.
- The list of launcher scripts: tested on macOS with 129 real scripts, for example from Gradle, Ant, Kotlin and the Maven Wrapper. The check did not search 3 of them, because they start a different program. The result was never `yes`. Each script that starts Equinox has the name of the jar in a variable, so the result is `unknown`. We also added a command that starts Equinox to the end of a copy of each script. The check gave the result `yes` for this command in each of the 126 scripts that it searched. We did not start the scripts. On Windows 10, the list of one real application had 2 scripts. The developer confirmed that these are all scripts that start the application.
- The summary: tests put private markers in a PDE application and in a Tycho application. The markers were in names, versions, option values, settings and damaged files. No marker was in the summary. For a real Eclipse installation with 2,104 bundles, the summary had 104 lines.
- The list of public vendors: compared with the bundles in one local Maven repository and one Eclipse installation. Bundles of other vendors are only counted.
- Tested with a local mirror and an empty Maven repository. All downloads used the mirror. The mirror had access to the public repository.
- Windows: tested with JDK 21.0.13 in GitHub Actions, only with the small workspaces of the tests. The job in `.github/workflows/build.yml` builds and tests after each push to `master`.
- Windows 10: the readiness check ran on one real Tycho application with 26 bundles and 547 target bundles, with JDK 21.0.2. It took 50 seconds. Ticket 09 has the result. A second run on 2026-12-28 found an error in the check. If a Maven location has several versions of an artifact, the check read only the first one. The error is corrected, but not tested with this application yet. Issue 16 has the result. The build ran with an installed Maven 3.9.16 and a mirror. The Maven Wrapper could not download Maven, because the network does not permit access to `repo.maven.apache.org`, and we did not test `MVNW_REPOURL` there.
- Windows can refuse symbolic links to a normal user. The tests that need links are then skipped, which is not tested.
- A mirror without access to the public repository, or with a login: not tested.
