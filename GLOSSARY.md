# JRE Upgrader

Moves Java 8 OSGi applications with Swing user interfaces to Java 21. It covers applications that developers build with Eclipse PDE or with Maven Tycho.

## Language

### Applications

**Application**:
A set of OSGi bundles that are built together and upgraded as one unit. It has one or more ways to start.
_Avoid_: Project, product, program

**PDE application**:
An application whose bundles a developer exports by hand from the Eclipse IDE. It has no command-line build.
_Avoid_: PDE-built app, Ant build, legacy app

**Tycho application**:
An application whose bundles are built from the command line by Maven Tycho.
_Avoid_: Maven app

**Target bundle**:
A bundle that comes from the target platform and that the application does not build. It can belong to us, to another team or to a third party.
_Avoid_: Third-party bundle (that is only one of the owners), library, dependency

**Third-party bundle**:
A target bundle that comes from outside the organization that owns the application.
_Avoid_: External bundle, vendor bundle

**In use**:
The state of a target bundle that at least one way to start contains. A target bundle that is not in use does not block the upgrade.
_Avoid_: Active (that is a state of a bundle in a running application), needed, required

**Extension bundle**:
The bundle that the upgrader adds to an application to give back the APIs that Java 8 had and Java 21 lacks. All bundles of the application see these APIs, also without an import.
_Avoid_: Fragment, plug-in, compatibility layer

**Way to start**:
A product file or a launch configuration that starts the application.
_Avoid_: Entry point, launcher, start script

**Start file**:
A file of the application that has the JVM options for a start: each way to start, each `.ini` file and each launcher script.
_Avoid_: Way to start (a script is not one), launch file

**Workspace**:
The Eclipse workspace that a developer uses for one application. It refers to the application's projects and holds the workspace settings.
_Avoid_: Repo, folder

**Workspace settings**:
The four kinds of Eclipse setting that depend on the Java version: installed JREs with their execution environment mapping, compiler level, active target platform, and launch configurations. Other Eclipse preferences are not workspace settings.
_Avoid_: Metadata, preferences

### Upgrade

**Upgrade**:
The change of one application and its workspace settings, in place, from Java 8 to Java 21. An upgrade does not change how the application is built.
_Avoid_: Migration (that is the move from PDE to Tycho), modernization, port

**Upgraded**:
The state of an application that builds for Java 21, matches its baseline when it runs on Java 21, uses no API that Java 21 lacks except in accepted problems, and shows no exception that the upgrade caused. An upgraded application no longer runs on Java 8.
_Avoid_: Migrated, compatible, done

**Runs on Java 21**:
The state of an application whose Java 8 bundles start on Java 21 without a rebuild. This is a checkpoint and is not the same as upgraded.
_Avoid_: Upgraded, compatible

### Verification

**Readiness check**:
A read-only look at one application that lists what blocks its upgrade. It changes nothing and does not start the application.
_Avoid_: Scan, analysis, dry run

**Baseline**:
The record of how an application behaves on Java 8 before any change: which bundles become active, which tests pass, and which exceptions appear.
_Avoid_: Snapshot, reference run

**Check build**:
A temporary Tycho build of a PDE application, made only to verify the upgrade. It is never part of the application.
_Avoid_: Migration, Tycho version of the app

**Quirks application**:
The small Swing application in this repository that contains known Java 8 to Java 21 problems on purpose. It is the acceptance test for the upgrader.
_Avoid_: Sample app, demo, fixture

### Work

**Rule**:
A fixed, repeatable change for one known Java 8 to Java 21 problem.
_Avoid_: Recipe, fixer, script

**Leftover**:
A problem that remains after all rules have run.
_Avoid_: Residual, unknown error, edge case

**Accepted problem**:
A use of an API that Java 21 lacks, in a target bundle or in a jar inside a bundle of the application, that stays after the upgrade because the developer accepted it with the plan.
_Avoid_: Ignored finding, exception, known issue

**Manual step**:
Work that the upgrader finds but a person must do, such as a check by eye or a change outside the application's projects.
_Avoid_: Warning, to-do, problem point
