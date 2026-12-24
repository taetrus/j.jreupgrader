# 04: Find APIs that Java 21 lacks or blocks

**What to build:** The readiness report lists each use of an API that Java 21 lacks or blocks, in the application's bundles and in third-party bundles. A developer sees which bundle and class use it, and what the problem is. This finds bundles that become active on Java 21 and fail later.

**Blocked by:** 02 (Readiness check for a PDE application)

**Status:** resolved

**Spec:** user stories 8, 9 and 12

- [x] The check searches compiled classes, not only imports in manifests or source.
- [x] It finds uses of JDK packages and classes that Java 8 has and Java 21 does not, such as JAXB, JAX-WS, CORBA and `javax.annotation`.
- [x] If another bundle in the target platform provides the package, the finding says which bundle, and it is not a blocker.
- [x] It finds uses of JDK internals, such as `sun` packages. It says which ones are gone and which ones are only blocked.
- [x] It finds uses of `SecurityManager` and requests for the built-in JavaScript engine.
- [x] A bundle with no compiled classes is a finding. It is never skipped silently and never shown as free of problems.
- [x] Jars inside bundles are searched too.
- [x] The report says what this search cannot find, such as classes that the code loads by name.
- [x] The tests have a bundle for each kind of problem and one bundle with no problem. The clean bundle gives no finding.
- [x] The search does not start or load the application's classes.
- [x] The README describes the findings.
- [x] The section "Not checked yet" of the report no longer lists what this ticket adds.

## Comments

### 2026-12-23: result

The command `check` now also searches the compiled classes. All checks ran on macOS with JDK 21.0.13.1. The README lists the new findings.

Results:

| Searched | Blocks | What the search found |
|---|---|---|
| Clone of `g.greet.pde` with its compiled classes | 0 | No use of a missing API |
| Clone of `p.osgi.ds` with its compiled classes | 0 | No use of a missing API. The check cannot read its target platform, which comes from Maven and p2. |
| The 44 bundles of a `p.osgi.ds` product | 0 | Logback 1.2.13 uses `sun.reflect.Reflection`, but is prepared for its absence. Felix ConfigAdmin calls `Thread.stop`. |
| 13 libraries from the time of Java 8 | 4 | JAXB, JAX-WS and SOAP in Hibernate, CXF and JasperReports |
| An Eclipse installation with 2,100 plug-ins | 0 | It works on Java 21, so a blocker here is a false alarm. The first version had 4. |

- 80 tests are for the engine, and 111 tests are for `pde2tycho`. All pass, also in a clean checkout.
- 4000 damaged classes and 600 jars, of which half were damaged, did not stop the check.
- The files of both clones had the same hashes before and after the check.

Decisions:

- The list of missing APIs has classes, not only packages. Hibernate uses classes of `javax.transaction` that Java 8 did not have either.
- The list comes from real Java 8 and Java 21 runtimes for macOS, Windows and Linux. The tool `engine/tools/ApiList.java` makes it.
- If another bundle provides an API, the bundle that uses it must also have a dependency on it. Without this, Equinox does not find the class. This is a separate finding that needs a change.
- An import of a missing package blocks the upgrade, also if no class uses the package. Equinox does not start such a bundle.
- If a class catches the error for a missing API, the use is for information.
- The JavaScript engine and methods that always fail need a change. They do not block the upgrade, because the bundle still starts.
- Equinox older than 3.16.300 does not start with the option that a security manager needs on Java 21. The check warns about this. The spec now has the rule that the upgrader does not add the option in this case.

Limits:

- The report lists what the search cannot find.
- The check does not read the jar of a binary project. It says that the bundle has no classes.
- Not tested: Windows.

### 2026-12-24: correction

- The result above says that damaged classes did not stop the check. That was true only for the files of that run. A damaged class without a name ended the search of its bundle. The report then named only the folder of the classes, and the check skipped the other classes.
- The check now reports such a class and continues. Seven different sets of 4000 damaged classes and 600 jars pass.
- The tool `engine/tools/CheckRealBundles.java` now does these runs, and it checks that the search came to the last class.

### 2026-12-24: second correction

- The results above for `g.greet.pde` and `p.osgi.ds` are not complete. Eclipse compiled some of their classes with errors, and such a class does not have the code of the methods with errors. The report did not say so.
- The check now reports these classes. Ticket 05 has the details.
- For `p.osgi.ds`, the check also ran on the output of Maven, which has no such classes. It found no missing API there. `g.greet.pde` has only the output of Eclipse, so its result stays incomplete.
