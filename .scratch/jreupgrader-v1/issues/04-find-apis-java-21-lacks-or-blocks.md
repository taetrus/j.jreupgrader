# 04: Find APIs that Java 21 lacks or blocks

**What to build:** The readiness report lists each use of an API that Java 21 lacks or blocks, in the application's bundles and in third-party bundles. A developer sees which bundle and class use it, and what the problem is. This finds bundles that become active on Java 21 and fail later.

**Blocked by:** 02 (Readiness check for a PDE application)

**Status:** ready-for-agent

**Spec:** user stories 8, 9 and 12

- [ ] The check searches compiled classes, not only imports in manifests or source.
- [ ] It finds uses of JDK packages and classes that Java 8 has and Java 21 does not, such as JAXB, JAX-WS, CORBA and `javax.annotation`.
- [ ] If another bundle in the target platform provides the package, the finding says which bundle, and it is not a blocker.
- [ ] It finds uses of JDK internals, such as `sun` packages. It says which ones are gone and which ones are only blocked.
- [ ] It finds uses of `SecurityManager` and requests for the built-in JavaScript engine.
- [ ] A bundle with no compiled classes is a finding. It is never skipped silently and never shown as free of problems.
- [ ] Jars inside bundles are searched too.
- [ ] The report says what this search cannot find, such as classes that the code loads by name.
- [ ] The tests have a bundle for each kind of problem and one bundle with no problem. The clean bundle gives no finding.
- [ ] The search does not start or load the application's classes.
- [ ] The README describes the findings.
- [ ] The section "Not checked yet" of the report no longer lists what this ticket adds.
