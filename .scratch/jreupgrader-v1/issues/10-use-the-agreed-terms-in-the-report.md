# 10: Use the agreed terms in the report

**What to build:** The report, the summary and the README use the terms of the glossary. A developer who owns half of the target bundles no longer reads that they are "third-party bundles". For source files with an incorrect explicit encoding, the report says that the current build probably has the damage already.

**Blocked by:** None (can start immediately)

**Status:** resolved

**Spec:** "Readiness check" in the implementation decisions; build step 3

- [x] The report, the summary and the README say "target bundle" for each bundle of the target platform, no matter who owns it. The names in the code and in the tests agree with this.
- [x] "Third-party" stays only where it means code from outside the organization, for example for the list of public vendors.
- [x] The text and the README are correct for the jars inside a bundle of the application. The check counts them together with the target bundles in `default-charset` and `locale-data`, but such a jar is not a target bundle.
- [x] The finding `source-not-utf8` says that the current build probably has the damage already, and that the upgrade does not change these files. It stays "information". It says this only if the explicit encoding is UTF-8. For another encoding, the files can be correct.
- [x] The `id` values in the JSON file do not change.
- [x] The summary still has only permitted information. The tests with private markers pass.
- [x] The README agrees with the new texts.

## Comments

### 2026-12-27: result

The report, the summary and the README now say "target bundle". The `id` values, the severities and the number of findings did not change.

| Text | Before | Now |
|---|---|---|
| Summary, size | `Bundles of the target platform: 3` | `Target bundles: 3` |
| Summary, uses | `In 2 third-party bundles (org.apache.lib 1.0.0, 1 other bundle)` | `In 1 target bundle (org.apache.lib 1.0.0) and 1 jar inside bundles of the application` |
| Report, one bundle | ``Bundle `org.old` 1.0.0 from the target platform uses`` | ``Target bundle `org.old` 1.0.0 uses`` |
| Report, number of calls | `Third-party bundles and jars have` | `Target bundles, or jars inside bundles of the application, have` |

- In `default-charset` and `locale-data`, the calls in the jars stay in one list with the calls in target bundles, as ticket 05 decided. The summary now gives the number of jars separately. It does not name a jar.
- The helper `library` in the tests is now `targetBundle`.

The text of `source-not-utf8` needed a new test, because ticket 05 tested the compilers only without an encoding. A file in ISO-8859-9 with the explicit encoding UTF-8, on macOS:

| Build | Text in the class |
|---|---|
| ecj 3.29.0 and 3.46.0, and Tycho 4.0.13 | U+FFFD, and the build completes |
| `javac` 8 and 21 | None. The compiler stops. |
| ecj 3.46.0 with the encoding ISO-8859-9 | Correct |
| ecj 3.29.0 and 3.46.0, if the characters are only in a comment | No U+FFFD in the class |

With the names `utf-8` and `UTF8`, the results of ecj and Tycho were the same as with `UTF-8`. The check knows only these names. For other names, for example `unicode-1-1-utf-8`, the finding does not have the text about the damage.

Runs on real bundles with `engine/tools/CheckRealBundles.java`: copies of `p.osgi.ds` and `g.greet.tycho`, and an Eclipse installation with 2,104 target bundles. There was no false alarm. The summary for Eclipse differs from an older one only in the new terms.

Limits:

- If the target platform has an exported copy of a bundle of the application, the check counts the copy as a target bundle. The README says so.
- If `Bundle-ClassPath` has a folder with classes that is not the output of the compiler, the summary counts the folder as a jar. This is from the code and not tested.
- Not tested: an export with PDE that has the explicit encoding UTF-8, and Windows.
