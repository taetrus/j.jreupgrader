# 19: Compare the report with real products in each run of the tool

**What to build:** `engine/tools/CheckRealBundles.java` compares the report with the products that Tycho built. If a product contains a target bundle that the report shows as not in use, the tool reports a problem. Such an error hides a blocker, and it now needs a comparison by hand to find it.

**Blocked by:** 16 (Run the check again on the first real application). Its result can show what the comparison must also do.

**Status:** ready-for-agent

**Spec:** none. The retro of tickets 10 to 15 on 2026-12-27 found this.

`.scratch/jreupgrader-v1/CompareProduct.java` already compares one report with one product. Ticket 14 has the results of such comparisons with real products. In the reviews of tickets 13 and 14, bundles that were wrongly not in use were the most important errors.

- [ ] For the root folder of a Tycho application, the tool finds each product in `target/products` of a module. For Windows and Linux, the bundles are in `<id>/<os>/<ws>/<arch>/plugins`. For macOS, they are in `<id>/macosx/cocoa/<arch>/Eclipse.app/Contents/Eclipse/plugins`. The name of the `.app` folder can be different.
- [ ] A target bundle that is in a product, but not in use in the report, is a `PROBLEM`. The tool names the bundle and the product, and its exit code is 1.
- [ ] For each product, the tool shows two numbers: the target bundles in use, and the bundles that are not target bundles in the report. The second number is not a problem. These are usually bundles of the application.
- [ ] If an application has no product, the tool says this. It is not a problem.
- [ ] The comparison is shown to work: in a trial with one bundle changed to not in use, the tool reports this bundle. The result has the output.
- [ ] The comment in the tool and the documents that have its command describe the comparison and its limit: it finds errors only for the products that exist on the computer.
- [ ] `.scratch/jreupgrader-v1/CompareProduct.java` is removed, if ticket 16 is resolved.

The tool has no parser for JSON. `CompareProduct.java` uses the class `Json` from the jar of the engine, so its command needs `-cp engine/target/jreupgrader.jar`.
