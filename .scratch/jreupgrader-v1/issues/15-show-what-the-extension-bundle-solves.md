# 15: Show what the extension bundle will solve

**What to build:** For each missing API, the report says if the extension bundle will give it back. The developer sees how many target bundles still have a problem after that. This number decides how much work the rules must do.

**Blocked by:** 13 (Separate the target bundles that are not in use, from launch configurations)

**Status:** ready-for-agent

**Spec:** user story 86; "Readiness check" and "Extension bundle" in the implementation decisions; ADR 0003; build step 3

- [ ] The check has a list of the packages that the extension bundle will give back: JAXB, activation, JAX-WS, SOAP, CORBA, and the parts of `javax.annotation` and `javax.transaction` that Java 8 had. The packages come from the Java 8 runtime. The later ticket for the extension bundle can use the same list.
- [ ] Each use of a missing API in the report says if the extension bundle gives it back. This is for target bundles, bundles of the application and the jars inside them.
- [ ] For an import without a provider, the extension bundle helps only if the import accepts a package without a version, because the extension bundle exports no versions.
- [ ] The severity does not change. The problem still blocks the upgrade until the extension bundle is there.
- [ ] The summary has two numbers for the target bundles in use with a missing API: those for which the extension bundle is sufficient, and those that also miss other APIs. For the second group, it lists only the other APIs, in the same form as now.
- [ ] The summary has the same two numbers for the bundles of the application.
- [ ] The summary still has only permitted information. The tests with private markers pass.
- [ ] A test has a bundle that uses only JAXB, one that uses only `sun.audio`, and one that uses both.
- [ ] The report says that the extension bundle does not exist yet, and that this is an estimate.
- [ ] `engine/tools/CheckRealBundles.java` finds no new problem.
- [ ] The README describes the new information.
