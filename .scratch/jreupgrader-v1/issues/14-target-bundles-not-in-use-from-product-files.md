# 14: Separate the target bundles that are not in use, from product files

**What to build:** The check finds out which target bundles a product contains. For an application that has only a product file, the report then separates the target bundles that are not in use. The first real application is like this, and its target platform probably has JavaFX that it does not use.

**Blocked by:** 13 (Separate the target bundles that are not in use, from launch configurations)

**Status:** ready-for-agent

**Spec:** user story 81; "Which bundles belong to an application" in the implementation decisions; build step 3

- [ ] The check reads the plug-ins of a product file, and its features. A feature can be a module of the application or be in the target platform, and it can include other features.
- [ ] The bundles that these bundles need are also in use, because Tycho adds them to the product. If several target bundles can give a needed package, all of them are in use. The check must not say that a bundle is not in use if this is not sure.
- [ ] The same rule applies to a launch configuration that lets Eclipse add the required bundles at the start.
- [ ] If the check cannot find a feature or a bundle of the product, it adds a finding. All target bundles are then in use.
- [ ] Compare the result with real products: build products of `p.osgi.ds` with Tycho, in a clone, and compare the bundles in their `plugins` folders with the result of the check. No bundle of a product is missing in the result. Record the numbers in this ticket, also for bundles that are only in the result.
- [ ] A test has a product with plug-ins, and one with features. Each has a target bundle that comes only from a requirement, and one that is not in use.
- [ ] The report says that the check calculates this list, and that the baseline of the upgrade can find more bundles in use.
- [ ] `engine/tools/CheckRealBundles.java` finds no new problem.
- [ ] The README describes how the check finds the bundles of a product, and the limits.
