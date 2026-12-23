# 05: Find silent behaviour changes

**What to build:** The readiness report lists code that still builds and starts on Java 21, but can behave differently. A developer sees each place that depends on the default charset or on locale formats, and each source file that a Java 21 build could read incorrectly.

ADR 0002 explains why the upgrade keeps the Java 8 behaviour. This list is the work that remains after that.

**Blocked by:** 04 (Find APIs that Java 21 lacks or blocks)

**Status:** ready-for-agent

**Spec:** user stories 10 and 13

- [ ] The report lists each call that uses the default charset, such as reading a text file or changing text to bytes without a charset.
- [ ] A call that gives the charset is not a finding.
- [ ] The report lists each call that formats or parses dates, times or numbers with locale data.
- [ ] Each finding has the bundle, the class and the line number, if the compiled class has line numbers.
- [ ] Only the application's bundles are listed one by one. For third-party bundles the report gives counts, so that the list stays readable.
- [ ] The report lists source files that are not valid UTF-8, and projects with text outside ASCII and no explicit encoding.
- [ ] These findings are for information and do not block the upgrade.
- [ ] The tests have calls that depend on the default and calls that do not. Only the first kind is found.
- [ ] The README describes the findings.
- [ ] The section "Not checked yet" of the report no longer lists what this ticket adds.
