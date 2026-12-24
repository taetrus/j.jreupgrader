# 05: Find silent behaviour changes

**What to build:** The readiness report lists code that still builds and starts on Java 21, but can behave differently. A developer sees each place that depends on the default charset or on locale formats, and each source file that a Java 21 build could read incorrectly.

ADR 0002 explains why the upgrade keeps the Java 8 behaviour. This list is the work that remains after that.

**Blocked by:** 04 (Find APIs that Java 21 lacks or blocks)

**Status:** resolved

**Spec:** user stories 10 and 13

- [x] The report lists each call that uses the default charset, such as reading a text file or changing text to bytes without a charset.
- [x] A call that gives the charset is not a finding.
- [x] The report lists each call that formats or parses dates, times or numbers with locale data.
- [x] Each finding has the bundle, the class and the line number, if the compiled class has line numbers.
- [x] Only the application's bundles are listed one by one. For third-party bundles the report gives counts, so that the list stays readable.
- [x] The report lists source files that are not valid UTF-8, and projects with text outside ASCII and no explicit encoding.
- [x] These findings are for information and do not block the upgrade.
- [x] The tests have calls that depend on the default and calls that do not. Only the first kind is found.
- [x] The README describes the findings.
- [x] The section "Not checked yet" of the report no longer lists what this ticket adds.

## Comments

### 2026-12-24: result

The command `check` now has five more findings: `default-charset`, `locale-data`, `source-needs-encoding`, `source-not-utf8` and `source-encoding-not-set`. The README describes them. All checks ran on macOS with JDK 1.8.0_514 and JDK 21.0.13.1.

The candidates for the list of calls came from the Java 8 class library. Each one then ran on both Java versions.

Default charset, with the system locale `tr_TR.ISO8859-9`:

- The listed calls, tested in groups of similar variants, gave another result on Java 21. With `-Dfile.encoding=COMPAT`, they gave the Java 8 result.
- `Files.readAllLines`, `Properties.load`, `RTFEditorKit.read`, `HTMLEditorKit.write` and a `Transformer` to a stream gave the same result, so they are not in the list.
- These cases had another result, and `COMPAT` did not restore it:
  - a `PrintStream` around another `PrintStream` with a different charset
  - a `ConsoleHandler`, if the application replaced `System.err` with a stream in another charset. With the normal `System.err`, the result was the same.
  - a `PropertyResourceBundle` that reads UTF-8 text. Java 21 reads it as UTF-8, and Java 8 as ISO-8859-1.
  - arguments outside ASCII for a program that `ProcessBuilder` starts, on macOS

Locale data, number of locales with another result, of the 159 locales that both Java versions have. The last column is the number of locales that `-Djava.locale.providers=COMPAT` did not restore. For numbers, these are 4 Serbian locales with Latin letters. For percent, it is Swedish.

| Call in the list | Other result | Not restored |
|---|---|---|
| `new JSpinner.NumberEditor` | 159 |  |
| `new JSpinner.DateEditor` | 159 |  |
| `DateTimeFormatterBuilder.getLocalizedDateTimePattern` | 158 | 2 |
| `Date.toLocaleString()` | 150 |  |
| `DateFormat.getDateTimeInstance()` | 150 |  |
| `DateTimeFormatter.ofLocalizedDateTime` | 149 |  |
| `SimpleDateFormat() ` | 149 |  |
| `DateFormat.getInstance()` | 145 |  |
| `DecimalFormatSymbols()` | 140 | 4 |
| `NumberFormat.getCurrencyInstance()` | 140 | 4 |
| `Currency.getSymbol()` | 131 |  |
| `DateTimeFormatter.ofLocalizedDate` | 122 |  |
| `DateFormat.getDateInstance()` | 120 |  |
| `DateFormatter()` | 120 |  |
| `MessageFormat {0,date}` | 120 |  |
| `DateFormat.getTimeInstance()` | 104 |  |
| `DateTimeFormatter.ofLocalizedTime` | 104 |  |
| `NumberFormat.getPercentInstance()` | 82 | 1 |
| `DateFormatSymbols.getInstance()` | 64 |  |
| `Month.getDisplayName()` | 64 |  |
| `SimpleDateFormat(dd MMM)` | 63 |  |
| `DateTimeFormatter.ofPattern(dd MMM)` | 61 |  |
| `Calendar.getDisplayName()` | 59 |  |
| `DayOfWeek.getDisplayName()` | 56 |  |
| `DecimalFormat()` | 56 | 4 |
| `MessageFormat {0}` | 56 | 4 |
| `NumberFormat.getInstance()` | 56 | 4 |
| `NumberFormat.getNumberInstance()` | 56 | 4 |
| `NumberFormatter()` | 56 | 4 |
| `NumberFormat.getIntegerInstance()` | 55 | 4 |
| `DecimalFormat(#,##0.00)` | 54 | 4 |
| `DecimalStyle.of()` | 41 | 4 |
| `String.format(%,d)` | 36 | 4 |
| `Calendar.getDisplayNames()` | 28 |  |
| `String.format(%.2f)` | 26 | 4 |
| `String.format(%e)` | 26 | 4 |
| `String.format(%g)` | 26 | 4 |
| `Scanner.nextDouble(1.5)` | 25 | 4 |
| `Scanner.nextInt()` | 24 | 4 |
| `DateFormatSymbols()` | 23 |  |
| `SimpleDateFormat(ww)` | 18 |  |
| `DateTimeFormatterBuilder.appendText.toFormatter()` | 16 |  |
| `String.format(%tB)` | 16 |  |
| `Scanner.nextBigDecimal` | 15 | 4 |
| `DecimalFormat(0)` | 14 |  |
| `SimpleDateFormat(yyyy-MM-dd HH:mm)` | 14 |  |
| `String.format(%05d)` | 14 |  |
| `String.format(%d)` | 14 |  |
| `String.format(%tY-%tm)` | 14 |  |
| `SimpleDateFormat.parse(12 May 2020)` | 5 |  |
| `SimpleDateFormat(z)` | 2 |  |
| `TimeZone.getDisplayName()` | 2 |  |
| `ZoneId.getDisplayName()` | 2 |  |

`Scanner` and the parse methods depend on the text. `Scanner.nextInt` had these results for `1,234`. The `getInstance` methods that `DecimalFormat`, `ChoiceFormat` and `SimpleDateFormat` inherit are the same methods. `new SimpleFormatter()` of `java.util.logging` was tested with 4 locales. German and Turkish had another result, and `COMPAT` restored it.

| Not in the list | Other result | Not restored |
|---|---|---|
| `JFormattedTextField(Object)` | 120 |  |
| `Currency.getDisplayName()` | 100 | 11 |
| `JProgressBar.getString()` | 82 | 1 |
| `WeekFields.of()` | 62 | 3 |
| `Calendar.getFirstDayOfWeek()` | 57 |  |
| `ChronoField.getDisplayName()` | 47 | 42 |
| `Locale.getDisplayLanguage()` | 30 | 32 |
| `Calendar.getMinimalDaysInFirstWeek()` | 28 |  |
| `Locale.getDisplayCountry()` | 13 | 11 |
| `IsoEra.getDisplayName()` | 5 | 5 |
| `Calendar WEEK_OF_YEAR` | 4 |  |

These had the same result in all locales: `Date.toString()`, `MessageFormat text`, `IsoChronology.getDisplayName()`, `DateTimeFormatter.ofPattern(yyyy-MM-dd)`, `DateTimeFormatter.ISO`, `String.format(%s)`, `String.format(%s,number)`, `String.format(%s,date)`, `String.format(%x big)`, `String.format(%a)`, `Scanner.nextDouble()`, `Scanner.nextInt() plain`, `Scanner.nextInt() negative`, `NumberFormat.parse`, `Collator`, `BreakIterator`, `String.toUpperCase()`, and `ZoneOffset.getDisplayName` in 147 locales.

Examples:

- Turkish date: `31.Ara.2014`, then `31 Ara 2014`
- US English time: U+202F before `AM`
- German percent: `50%`, then `50 %` with a no-break space
- German month: `Dez`, then `Dez.`
- French number: U+00A0, then U+202F between the thousands

Encoding of source files, with a file in ISO-8859-9:

| Build | Text in the class |
|---|---|
| `javac` 21 without an encoding | None. The compiler stops. |
| ecj 3.29.0 and 3.46.0, and Tycho 4.0.13, without an encoding | U+FFFD, and the build completes |
| Tycho 4.0.13 with `encoding` for `tycho-compiler-plugin` in `plugins`, in `pluginManagement` or in the execution `default-compile` | Correct |

The search and real code:

| Searched | Result |
|---|---|
| The sources of the tests, compiled with ecj 3.29.0 and 3.46.0 | The same calls and lines as with `javac` |
| 4000 damaged classes and 600 jars | The check continued to the last class |
| Clone of `p.osgi.ds`, output of Maven | 6 calls in 4 bundles. A text search for the usual names of such calls, in the source files of all 17 bundles, found no other one. |
| Clone of `p.osgi.ds`, old output of Eclipse | 3 of these 6 calls. The classes with the other 3 were compiled with errors. The report did not say so, and now it does. |
| An Eclipse installation, and 19 older libraries | The report has only counts for them |

Decisions:

- The jars inside a bundle of the application are counted with the third-party bundles. This assumes that they are libraries.
- A call that gives the locale is a finding, because the data changed for the same locale.
- `String.format` is a finding only if the format has a number or a date, or if the check does not know the format.
- The places in `default-charset` and `locale-data` are not shortened in the text form.
- For a Tycho application, `javacDefaultEncoding` is not an explicit encoding. Tycho 2.7.5, 4.0.4, 4.0.13, 5.0.3 and 5.0.4 read it, but do not give it to the compiler. This is from their classes.
- Classes that Eclipse compiled with errors are a `not-compiled` finding, although this ticket did not ask for it. Without it, the list of calls can be incomplete and the report does not say so.
- A jar that the build makes from source folders in `build.properties` belongs to the application, so its calls are listed one by one.
- The list has an entry for each public class of Java 8 that inherits a listed method. Without these entries, the check did not find `DecimalFormat.getInstance()`. The review found this.

Limits:

- The report lists what the search cannot find.
- Not tested: Windows, and an export with PDE that uses `javacDefaultEncoding`.

### 2026-12-24: decision

- A file that is not UTF-8 in a project without an explicit encoding for it now needs a change. The finding is `source-needs-encoding`. It still does not block the upgrade.
- This replaces the criterion above that all findings of this ticket are for information. The reason is the table "Encoding of source files": Tycho 4.0.13 completed the build and put U+FFFD in the class. No start option can correct this.
- The finding `source-not-utf8` stays for information. It is now only for files with an explicit encoding.

### 2026-12-24: decision on the output of the compiler

- For a Tycho application, the check now reads the output of Maven in `target` first. It reads the output of Eclipse only if `target` has no classes. This replaces the order from ticket 04. The build with Tycho writes to `target`, and the output of Eclipse can be older.
- For a PDE application, the order is the same as before: Eclipse first, and then Maven.
- The clone of `p.osgi.ds` has both outputs. The check now finds all 6 calls in it, and no classes with errors.
