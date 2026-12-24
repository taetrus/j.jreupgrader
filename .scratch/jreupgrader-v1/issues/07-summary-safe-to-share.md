# 07: Summary that is safe to share

**What to build:** The readiness check writes a second file, a short summary that a developer can share without private names or code. The full report stays private. The summary has enough information to decide which problems the quirks application needs.

**Blocked by:** 03 (Readiness check for a Tycho application), 04 (Find APIs that Java 21 lacks or blocks), 05 (Find silent behaviour changes), 06 (Find JVM options that Java 21 refuses)

**Status:** resolved

**Spec:** user story 15

- [x] The summary has only counts, JDK API names, JVM option names, tool versions, and names and versions of known public bundles.
- [x] It has no names of the application, its bundles, packages, classes, files, folders, users or computers, and no source code or option values.
- [x] A third-party bundle is named only if its symbolic name matches a list of known public vendors. All others are only counted, as "other bundles".
- [x] The summary is built from a list of permitted information. It is not the full report with parts removed.
- [x] A test puts a private marker in every place that the check reads: bundle, package, class, file, folder and launch names, option values, versions, and damaged files. No marker is in the summary.
- [x] A new kind of finding is not in the summary until somebody permits it.
- [x] The summary is plain text and short enough to read completely before sharing it.
- [x] The two files have clearly different names, and the full report says at the top that it is private.
- [x] The README describes both files, and says that the developer must read the summary and decide if it can be shared.

## Comments

### 2026-12-24: result

The command `check` now writes a third file, `summary-to-share.txt`. The two files of the full report say at the top that they are private. The README describes all files.

How the summary is built:

- Each check gives the summary facts: a bundle, and the name of an API or JVM option. The summary does not use the texts of the findings.
- The summary shows a name only if one of the lists of the check has it. For other names it shows only a count.
- `Summary.java` has the list of permitted kinds of finding. The summary counts all other kinds together.

Tests:

| Test | Result |
|---|---|
| Different markers in a PDE application and in a Tycho application: in names of bundles, packages, classes, files, folders and launch configurations, in versions, option values, POMs, p2 metadata, settings of Maven and Eclipse, and damaged files | No marker in the summary. The full report has all markers, except those in places that it does not show, for example the value of an option. |
| The summary changed on purpose in 8 ways that show private or unpermitted information | The tests failed each time |
| Copies of 2 workspaces and 2 Tycho applications, and an Eclipse installation with 2,104 bundles | Each word of the summaries is from a public list or is fixed text. The summaries have 46 to 97 lines. |

Decisions:

- The kind `other-launch` is not permitted, because it does not show a problem with Java 21. The summary only counts it.
- The summary never names a bundle of the application, also if it has the name of a public vendor. The workspace can have a changed copy of a public bundle. The target platform can have an exported copy of a bundle of the application. The first version named such a copy, and the review found this.
- For a blocked package, for example `sun.swing`, the summary has only the package. The list has no classes for it, so the name of a class can come from the application.
- A version has only its numbers, because the qualifier can have any text.
- For Google, IBM, Microsoft and Oracle, the list of public vendors has only the names of single projects, for example `com.google.guava`. Such a company can have private bundles.
- The summary has at most 8 names in a list. Without this limit, the summary for the Eclipse installation had 33,000 characters. Now it has 5,400.
- The summary also has the kind of application, the `id` of each kind of finding, and the execution environments. The ticket does not name them. They are fixed words, and the execution environments are versions of Java.
- The summary does not have the encodings of source files and the types of launch configurations. They can have any text, and they are not necessary to choose the problems for the quirks application.

Limits:

- A private bundle that is only in the target platform can have a name that starts like a public one. The summary then shows the name. The README tells the developer to look for this.
- In the full report, the finding `api-gone` for a bundle of the application also includes the jars in the bundle. The summary does the same, so it does not show if the code of the application or a jar uses the API.
- The findings `no-classes` and `not-compiled` have no number of bundles or source folders in the summary, only the number of findings.
- `GLOSSARY.md` does not have the terms "full report" and "summary".
