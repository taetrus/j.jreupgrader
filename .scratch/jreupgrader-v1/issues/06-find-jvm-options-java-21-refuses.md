# 06: Find JVM options that Java 21 refuses

**What to build:** The readiness report lists each JVM option that stops Java 21 from starting, with the file that has it. A developer knows which launch configurations, product files and start scripts would fail before trying them.

**Blocked by:** 02 (Readiness check for a PDE application)

**Status:** resolved

**Spec:** user story 11

- [x] The check reads launch configurations, product files, launcher `.ini` files, and start scripts for Windows and macOS in the application's projects.
- [x] It finds at least the options that failed in the tests in the spec: `-XX:MaxPermSize`, `-XX:PermSize`, `-XX:+UseConcMarkSweepGC`, `-XX:+UseParNewGC`, `-XX:+AggressiveOpts`, `-Djava.endorsed.dirs` and `-Djava.ext.dirs`.
- [x] An option that stops Java 21 blocks the upgrade. An option that only gives a warning, such as `-XX:+PrintGCDetails`, is for information.
- [x] A slow test starts the real Java 21 with each option in the list, to prove that the list is correct.
- [x] Each finding has the file, the line and the option.
- [x] Options in comments are not findings.
- [x] The report reminds the developer that start files outside the application's projects are not checked.
- [x] The README describes the findings.
- [x] The section "Not checked yet" of the report no longer lists what this ticket adds.

## Comments

### 2026-12-24: result

The command `check` now has two more findings: `jvm-option-refused` blocks the upgrade, and `jvm-option-warning` is for information. The README describes them. All starts of Java were on macOS, with JDK 1.8.0_514 (x86_64) and JDK 21.0.13.1 (arm64 and x86_64).

How the list was made:

1. The names came from `-XX:+PrintFlagsFinal` of Java 8 (885 options), and from the texts in its JVM library. The second source gave 22 options that Java 8 accepts and ignores, for example `MaxPermSize`, and 24 old names of other options.
2. Java 8 and Java 21 started with each option, with `+` and with `-`, or with its default value.
3. An option is in the list only if Java 21 did the same on arm64 and on x86_64.

| Result on Java 21 | Forms in the list | Example |
|---|---|---|
| It does not start | 6 | `-Djava.ext.dirs=x` |
| It does not start, but ignores the option with `-XX:+IgnoreUnrecognizedVMOptions` | 571 | `-XX:MaxPermSize=64m` |
| It does not start without `-XX:+UnlockDiagnosticVMOptions` or `-XX:+UnlockExperimentalVMOptions` | 35 | `-XX:-BytecodeVerificationRemote` |
| It starts and gives a warning | 36 | `-XX:+PrintGCDetails` |

Not in the list:

- Options that only one kind of processor has, for example `-XX:UseSSE` and `-XX:UseAVX`. Java 21 refused them on arm64 and accepted them on x86_64.
- `-XX:+UseOSErrorReporting`. Java 21 on macOS does not know it, but the JVM library for Windows has the name. `-XX:+DeoptimizeRandom` is not in the list for the same reason.
- `-XX:-UseG1GC`. Java 21 refuses it alone, but starts if there is another garbage collector.
- `-Djava.security.manager`. Java 21 gives a warning for it, but not for the value `allow`, which an upgraded application can need.
- `-prof` and `-oss`, the short forms of `-Xprof` and `-Xoss`. Other programs can have options with these names.

The slow test `JvmOptionListIT` starts Java 21 with each option in the list, and compares the result with the report. It takes 1.2 seconds. With three wrong entries in the list, it failed.

The Eclipse launcher is different from the command `java`. The launcher of an Eclipse installation on macOS started Java 21 with one more option in its `.ini` file:

| Option after `-vmargs` | Result |
|---|---|
| `-XX:MaxPermSize=64m`, `-XX:+UseConcMarkSweepGC` | Java 21 starts, because the launcher tells it to ignore options that it does not know |
| `-Djava.ext.dirs=lib`, `-XX:hashCode=5` | Java 21 does not start |
| A line that starts with `#` or `;` | No effect |

Real files:

| Searched | Result |
|---|---|
| The sources of Eclipse ECF, and copies of the scripts, `.ini` files, launch configurations and product files on one Mac, 879 files | One launch configuration has `-XX:MaxPermSize` and `-XX:PermSize`. One script has `-noverify`, which gives a warning. |
| The same files with a plain text search | 3 more lines, all for other programs, for example `git tag --sort=-version:refname`. The first version of the check reported two of them as blockers. Now a test has this line. |
| Clone of `p.osgi.ds` | No JVM option finding |
| 3000 damaged start files | The check completed |

Decisions:

- A finding is for one file and has the options without their values. Ticket 07 permits the names of options in the summary, but not the values.
- For a Tycho application, the check searches the start files of the modules, and launch configurations as before. It does not search files in projects that are not modules.
- Launch configurations for tests are searched too, because the tests must also run on Java 21.
- In an `.ini` file with `-vmargs`, options that Java 21 does not know are thus `jvm-option-warning`. In a product file they are `jvm-option-refused`, because other tools can use them with the command `java`. How Eclipse starts a product was not tested.
- `-XX:+IgnoreUnrecognizedVMOptions` counts for the full file, because the check cannot separate the commands of a script. The finding tells the developer to look at each command.
- Scripts are not in the list of ways to start, because the check does not know what a script is for.
- The section "Not checked yet" stays. It has the reminder about start files in other places, and the files that the check does not search.

Limits:

- The report lists what the search cannot find.
- In a shell script, the check can find an option in a comment after text in quotes that has more than one line.
- The job on GitHub starts Java 21 on Windows with each option in the list after each push. JDK 21.0.13 did what the report says. The Eclipse launcher for Windows is not tested, and no job tests it. The finding for an `.ini` file says so.
