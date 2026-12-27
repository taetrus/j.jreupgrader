# Keep Java 8 runtime behaviour with flags

Some changes between Java 8 and Java 21 do not cause a build error or a start error, but they change what an application does. The default charset is now UTF-8, and date formats use different locale data. The upgrader keeps the Java 8 behaviour with `-Dfile.encoding=COMPAT` and `-Djava.locale.providers=COMPAT`, and it lists each affected line of the application's code in the report. For target bundles, and for jars inside bundles of the application, the report has only the number of calls.

The alternative was to accept the new behaviour and only warn. We rejected it because the damage is silent: an old text file can be read incorrectly, and no build, test or start shows it.

## Consequences

- The flags must be in each place that starts the application: launch configurations, and the start scripts and product files in the application's projects. Start files outside the projects are manual steps.
- The flags are temporary. Java 21 prints a warning that the `COMPAT` locale provider will be removed in a future release, so the listed code must be corrected before a later Java upgrade.
- A test on macOS with Java 8 and Java 21 showed both changes, and showed that the flags restore the Java 8 results. Windows is not tested.
- Later tests with more calls and 159 locales found exceptions, which the flags do not restore. Ticket 05 has the list and the numbers. The report names the cases that its search cannot find.
