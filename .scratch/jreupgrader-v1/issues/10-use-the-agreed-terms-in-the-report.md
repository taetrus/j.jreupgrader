# 10: Use the agreed terms in the report

**What to build:** The report, the summary and the README use the terms of the glossary. A developer who owns half of the target bundles no longer reads that they are "third-party bundles". For source files with an incorrect explicit encoding, the report says that the current build probably has the damage already.

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

**Spec:** "Readiness check" in the implementation decisions; build step 3

- [ ] The report, the summary and the README say "target bundle" for each bundle of the target platform, no matter who owns it. The names in the code and in the tests agree with this.
- [ ] "Third-party" stays only where it means code from outside the organization, for example for the list of public vendors.
- [ ] The text and the README are correct for the jars inside a bundle of the application. The check counts them together with the target bundles in `default-charset` and `locale-data`, but such a jar is not a target bundle.
- [ ] The finding `source-not-utf8` says that the current build probably has the damage already, and that the upgrade does not change these files. It stays "information". It says this only if the explicit encoding is UTF-8. For another encoding, the files can be correct.
- [ ] The `id` values in the JSON file do not change.
- [ ] The summary still has only permitted information. The tests with private markers pass.
- [ ] The README agrees with the new texts.
