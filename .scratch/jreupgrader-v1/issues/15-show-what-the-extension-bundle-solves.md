# 15: Show what the extension bundle will solve

**What to build:** For each missing API, the report says if the extension bundle will give it back. The developer sees how many target bundles still have a problem after that. This number decides how much work the rules must do.

**Blocked by:** 13 (Separate the target bundles that are not in use, from launch configurations)

**Status:** resolved

**Spec:** user story 86; "Readiness check" and "Extension bundle" in the implementation decisions; ADR 0003; build step 3

- [x] The check has a list of the packages that the extension bundle will give back: JAXB, activation, JAX-WS, SOAP, CORBA, and the parts of `javax.annotation` and `javax.transaction` that Java 8 had. The packages come from the Java 8 runtime. The later ticket for the extension bundle can use the same list.
- [x] Each use of a missing API in the report says if the extension bundle gives it back. This is for target bundles, bundles of the application and the jars inside them.
- [x] For an import without a provider, the extension bundle helps only if the import accepts a package without a version, because the extension bundle exports no versions.
- [x] The severity does not change. The problem still blocks the upgrade until the extension bundle is there.
- [x] The summary has two numbers for the target bundles in use with a missing API: those for which the extension bundle is sufficient, and those that also miss other APIs. For the second group, it lists only the other APIs, in the same form as now.
- [x] The summary has the same two numbers for the bundles of the application.
- [x] The summary still has only permitted information. The tests with private markers pass.
- [x] A test has a bundle that uses only JAXB, one that uses only `sun.audio`, and one that uses both.
- [x] The report says that the extension bundle does not exist yet, and that this is an estimate.
- [x] `engine/tools/CheckRealBundles.java` finds no new problem.
- [x] The README describes the new information.

## Comments

### 2026-12-27: result

The report has the section "Missing APIs and the extension bundle", and each use of a missing API has the note "extension bundle: yes" or "extension bundle: no". In the JSON file, this is `extensionBundleGivesBack`. The section "Extension bundle" in the README describes this. The new class `ExtensionBundle` has the rule and the numbers. The list of packages is `extension-bundle-packages.txt`, next to the list of missing APIs.

Decisions that the ticket did not have:

- A missing API is an API in the findings `api-gone`, `import-gone`, `api-not-imported` and `api-gone-handled`. For `api-provided`, the API is not missing, so there is no note.
- The two numbers do not include `api-gone-handled`, because this finding does not show a problem.
- The second number also has the bundles that miss only other APIs, for example only `sun.audio`.
- If a mandatory import needs a version higher than 0.0.0, the extension bundle is not sufficient for the bundle and for its fragments. The summary then lists this package too, and its text says why.
- Internal packages of the Java 8 implementations are not in the list, for example `com.sun.xml.internal.bind` and `com.sun.corba.se`.
- `org.omg.stub.javax.management.remote.rmi` is not in the list. It is a part of JMX, and Equinox does not export it on Java 8.
- In `import-gone`, `uses` in the JSON file now has the packages. Before, it was empty.

The rule for versions, tested on macOS with the launcher 1.6.900. A small extension bundle exported `javax.xml.bind` (jakarta.xml.bind-api 2.3.3) without a version. Eight bundles used the class `JAXBException`:

| Import of `javax.xml.bind` | Java 21, extension bundle, Equinox 3.17.200 and 3.24.300 | Java 21 without it, Equinox 3.17.200 | Java 8 without it, Equinox 3.17.200 |
|---|---|---|---|
| none | found | not found | found |
| without a version, with `0.0.0`, or with `[0,3)` | found | does not start | found |
| `2.2` or `[2.2,3)` | does not start | does not start | does not start |
| `2.2`, optional | found | not found | found |
| `2.2`, dynamic | found | not found | found |

So the extension bundle gave the same results as Java 8. This is why only a mandatory import decides.

In a second test, another bundle exported `javax.xml.bind` with the version 3.0, but without the class. The Java and Equinox versions were the same:

| Import of `javax.xml.bind` | Java 21, extension bundle | Java 8 without it |
|---|---|---|
| none, or without a version (mandatory or optional) | found | found |
| `3.0` (mandatory, optional or dynamic) | not found | not found |
| with `bundle-symbolic-name="javax.xml.bind"`, `bundle-version="[2.2,3)"` or `partial=true` | does not start | does not start |

The check says "yes" for the optional and dynamic import, and for the last row. An application that works on Java 8 does not depend on such an import, so this is only a limit in the report. The review found these cases. It also found that a fragment did not follow the import of its host. This has a test now.

Other facts from runs on macOS:

- All 449 tests passed, in three parts at the same time. One is skipped, because it is only for Windows.
- `engine/tools/CheckRealBundles.java` ran on copies of `p.osgi.ds` and `g.greet.tycho`, on two Eclipse workspaces and on an Eclipse installation. It found no problem. In the Eclipse installation, 1 bundle misses an API, and the extension bundle is sufficient for it.
- The check also ran on a folder with 1,564 jars from a local Maven repository. It found 875 target bundles there. 9 of them miss an API. The extension bundle is sufficient for 1 of them. The others use for example `Pack200` and JavaFX. One of them, Hibernate 6.6.39, imports `javax.transaction` with the version `[1.1,2)`.

For the ticket of the extension bundle:

- These classes were in Java 8, but not in the jars of GlassFish CORBA 4.2.5: `javax.activity.ActivityCompletedException`, `javax.activity.ActivityRequiredException`, `javax.activity.InvalidActivityException`, `org.omg.CosNaming._BindingIteratorImplBase`, `org.omg.CosNaming._NamingContextImplBase` and `org.omg.PortableServer.CurrentHelper`. The check says that the extension bundle gives them back.
- All JAXB classes of Java 8 are in jakarta.xml.bind-api 2.3.3, and all classes of `javax.annotation` are in javax.annotation-api 1.2. JAX-WS, SOAP, activation and `javax.transaction` are not compared.

Limits:

- On Windows, only the tests of the build ran. They passed in GitHub Actions on 2026-12-27. A real application is not tested there.
- The numbers are an estimate, because the complete extension bundle does not exist.
- The first real application is not checked again. Its next check shows the two numbers that the spec needs.
