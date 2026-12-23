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
The state of an application that builds for Java 21, matches its baseline when it runs on Java 21, uses no API that Java 21 lacks, and shows no exception that the upgrade caused. An upgraded application no longer runs on Java 8.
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

**Manual step**:
Work that the upgrader finds but a person must do, such as a check by eye or a change outside the application's projects.
_Avoid_: Warning, to-do, problem point
