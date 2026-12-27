# 14: Separate the target bundles that are not in use, from product files

**What to build:** The check finds out which target bundles a product contains. For an application that has only a product file, the report then separates the target bundles that are not in use. The first real application is like this, and its target platform probably has JavaFX that it does not use.

**Blocked by:** 13 (Separate the target bundles that are not in use, from launch configurations)

**Status:** resolved

**Spec:** user story 81; "Which bundles belong to an application" in the implementation decisions; build step 3

- [x] The check reads the plug-ins of a product file, and its features. A feature can be a module of the application or be in the target platform, and it can include other features.
- [x] The bundles that these bundles need are also in use, because Tycho adds them to the product. If several target bundles can give a needed package, all of them are in use. The check must not say that a bundle is not in use if this is not sure.
- [x] The same rule applies to a launch configuration that lets Eclipse add the required bundles at the start.
- [x] If the check cannot find a feature or a bundle of the product, it adds a finding. All target bundles are then in use.
- [x] Compare the result with real products: build products of `p.osgi.ds` with Tycho, in a clone, and compare the bundles in their `plugins` folders with the result of the check. No bundle of a product is missing in the result. Record the numbers in this ticket, also for bundles that are only in the result.
- [x] A test has a product with plug-ins, and one with features. Each has a target bundle that comes only from a requirement, and one that is not in use.
- [x] The report says that the check calculates this list, and that the baseline of the upgrade can find more bundles in use.
- [x] `engine/tools/CheckRealBundles.java` finds no new problem.
- [x] The README describes how the check finds the bundles of a product, and the limits.

## Comments

### 2026-12-27: result

The check now calculates which target bundles a product contains, and which ones Eclipse adds to a launch configuration at the start. The section "Target bundles in use" in the README describes the rules. The new classes are:

| Class | Purpose |
|---|---|
| `P2Publisher` | Makes the units of p2 from bundles and features that are not in a p2 site: from folders, projects and Maven artifacts. |
| `RequiredBundles` | Finds the bundles that a way to start contains because its other bundles need them. |

`P2Selection` does the calculation. Before, it was only for the p2 locations of a target platform. It can now also take each unit that p2 can choose.

Decisions that the ticket did not have:

- The type of a product decides if its plug-ins or its features count. This is the rule of p2.
- An optional requirement counts only if it is "greedy". For a launch configuration, it counts if `includeOptional` is not `false`.
- The bundles with a start level in a product file are in use, because Tycho adds them. The bundles that a `p2.inf` file names are also in use.
- `org.eclipse.equinox.launcher` and its fragments are in use, also if the product has no launcher.
- A part of a feature for Linux is in use if the target platform folder has it. It is no reason for a finding if it is missing.
- If the check does not know all bundles of the target platform, it does not know the bundles of a product. A bundle that it does not know can need each other bundle.
- It is the same if a bundle of the product is not on this computer. The check then does not know what this bundle needs.
- It is also the same if the target file has its own instructions for a jar without a manifest.
- Tycho also adds the bundles in the `config.ini` file of a product. If this file can have a list of bundles, all target bundles are in use. The real products have a file without a list.
- A launch configuration with required bundles also gets the bundle of its product or application, the fragments, and the implicit dependencies of the target file.
- It also gets each project that it does not exclude, because this is the default of Eclipse (`automaticAdd`).
- If such a launch configuration names or needs a project that the application does not have, another developer can have it. All target bundles are then in use.
- If only a target bundle needs something that is not there, Eclipse starts without it. This is no reason for a finding.
- A target platform from a p2 site must now also have the capabilities that its units need, because p2 requires this. In two Eclipse release sites (2024-03 and Photon), each such requirement has a unit that fulfils it.
- The finding for a target file of the workspace that the Maven build does not use is still there. It does not make the target platform of the build incomplete.

Products that Tycho built in clones, compared with the result of the check. Only target bundles count here. The bundles for Linux, Windows and macOS are together:

| Product | In the product | In use | Missing in the result | Only in the result |
|---|---|---|---|---|
| `p.osgi.ds`, main product | 33 | 34 | 0 | 1 |
| `p.osgi.ds`, two ECF products and two spike products, each | 32 | 41 | 0 | 9 |
| `p.osgi.ds`, new product with 1 plug-in | 8 | 9 | 0 | 1 |
| `p.osgi.ds`, new product with 2 plug-ins | 11 | 12 | 0 | 1 |
| `p.osgi.ds`, new product with 2 other plug-ins | 13 | 14 | 0 | 1 |
| `p.osgi.ds`, new product with a target bundle and 1 plug-in | 15 | 17 | 0 | 2 |
| `p.osgi.ds`, new product with 1 feature | 17 | 18 | 0 | 1 |
| `g.greet.tycho` | 10 | 10 | 0 | 0 |

- `p.osgi.ds` has 59 target bundles, and Tycho 5.0.4. `g.greet.tycho` has 10, and Tycho 4.0.13.
- The original products of `p.osgi.ds` name almost all of their bundles. So we added five products to the clone that name only a few, and Tycho added the others.
- One bundle that is only in the result is always `org.eclipse.equinox.launcher`. These products have no launcher.
- In the product with 15 target bundles, the second one is `org.osgi.service.event`. It has the same package as `org.apache.felix.eventadmin`, which the product names.
- The target platform has two versions of three Equinox bundles. Tycho took one version. In the check, both versions are in use, and also what they need. This gives the other 8 bundles of the ECF and spike products.

Launch configurations with required bundles, compared with the `config.ini` file that Eclipse wrote:

| Launch configuration | Target platform | Started by Eclipse | In use | Missing in the result |
|---|---|---|---|---|
| `p.osgi.ds`, with the commit of that day | 29 | 29 | 29 | 0 |
| A second application, with an Eclipse installation as target platform | 2,104 | 11 | 18 | 0 |

In the second one, Eclipse added a fragment of Equinox that the list does not have. The check found it too.

Other facts from runs on macOS:

- The full build has 441 tests. One is skipped, because it is only for Windows.
- `engine/tools/CheckRealBundles.java` ran on the clones of `p.osgi.ds` and `g.greet.tycho`, on the Eclipse workspaces of two applications and on an Eclipse installation. It found no problem.

The review found cases in which a bundle was wrongly "not in use". Each one has a test now:

- a project that Eclipse adds to a launch configuration without a name for it in the list
- a product with a list of bundles in its own `config.ini` file
- a `p2.inf` file with an expression, or with a package that a product needs
- a `p2.inf` file with a name in place of a number, or with a space after a name
- a jar without a manifest, if Eclipse adds what its classes use
- two projects with the same bundle name
- a launch configuration that starts an application in a bundle which is not on this computer
- a launch configuration with a project that needs a project which is not here

For the `config.ini` file and the forms of a `p2.inf` file, we built 6 small products with Tycho 4.0.13 in a clone of `g.greet.tycho`. In 5 of them, Tycho added a bundle that no product file names. The check did not miss it: 3 times it was in use, and 2 times the check said that it does not know the bundles. The sixth product has no such file, and the check did not add a bundle.

Limits:

- Features from a p2 site are tested only with a small application. Features from Maven are too.
- A product that Eclipse exported is not tested. The check uses the rules of Tycho for it.
- The check does not compare the versions of capabilities, or the conditions in a `p2.inf` file.
- The first real application is not tested with this version.
- On Windows, only the tests of the build ran. They passed in GitHub Actions on 2026-12-27. A real application is not tested there.
