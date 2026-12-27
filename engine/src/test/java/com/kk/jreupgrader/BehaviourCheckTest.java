package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.scan.TestWorkspace;

/** The search for code that still works on Java 21, but can give another result. */
class BehaviourCheckTest extends ClassesFixture {

	/** The comment in a line is the name in the finding. A line without a comment must not be a finding. */
	private static Map<String, List<Object>> comments(String type, String source) {
		Map<String, List<Object>> expected = new TreeMap<>();
		String[] lines = source.split("\n");
		for (int i = 0; i < lines.length; i++) {
			int comment = lines[i].indexOf("// ");
			if (comment >= 0) {
				expected.computeIfAbsent(lines[i].substring(comment + 3), n -> new ArrayList<>()).add(type + ":" + (i + 1));
			}
		}
		return expected;
	}

	@Test
	void aCallThatUsesTheDefaultCharsetIsAFindingWithItsLine() throws IOException {
		project("com.x.app", "", List.of(), """
				package com.x;
				import java.io.*;
				class Texts {
					Reader withDefault(String file) throws IOException {
						return new FileReader(file);
					}
					Reader withCharset(String file) throws IOException {
						return new InputStreamReader(new FileInputStream(file), "UTF-8");
					}
				}
				""");
		check();

		assertEquals(Map.of("new java.io.FileReader", List.of("com.x.Texts:5")), uses("default-charset", "information"));
		assertHas(text(), "- Bundle `com.x.app` 1.0.0 has calls that use the default charset. Java 21 uses UTF-8, and Java 8"
				+ " uses the charset of the system. File: " + ws.sources.resolve("com.x.app") + "\n"
				+ " - `new java.io.FileReader` in `com.x.Texts:5`\n");
	}

	@Test
	void onlyCallsThatGiveNoCharsetUseTheDefault() throws IOException {
		String source = """
				package com.x;
				import java.io.*;
				import java.net.*;
				import java.nio.channels.*;
				import java.nio.charset.*;
				import java.nio.file.*;
				import java.util.*;
				import java.util.logging.*;
				import javax.swing.*;
				import javax.swing.text.*;
				import javax.swing.text.html.*;
				import javax.xml.stream.*;
				import javax.xml.transform.*;
				import javax.xml.transform.stream.*;
				class Calls {
					void text(byte[] bytes, String text, Charset utf8) throws Exception {
						new String(bytes); // new java.lang.String
						new String(bytes, 0, 1); // new java.lang.String
						new String(bytes, "UTF-8");
						new String(bytes, utf8);
						new String(bytes, 0, 1, utf8);
						new String(new char[0]);
						text.getBytes(); // java.lang.String.getBytes
						text.getBytes("UTF-8");
						text.getBytes(utf8);
						URLEncoder.encode(text); // java.net.URLEncoder.encode
						URLEncoder.encode(text, "UTF-8");
						URLDecoder.decode(text); // java.net.URLDecoder.decode
						URLDecoder.decode(text, "UTF-8");
						Charset.defaultCharset(); // java.nio.charset.Charset.defaultCharset
						Charset.forName("UTF-8");
					}
					void read(InputStream in, File file, Path path, String name, ReadableByteChannel channel) throws Exception {
						new InputStreamReader(in); // new java.io.InputStreamReader
						new InputStreamReader(in, "UTF-8");
						new InputStreamReader(in, StandardCharsets.UTF_8);
						new InputStreamReader(in, StandardCharsets.UTF_8.newDecoder());
						new FileReader(name); // new java.io.FileReader
						new FileReader(file); // new java.io.FileReader
						new FileReader(FileDescriptor.in); // new java.io.FileReader
						new BufferedReader(new StringReader(name));
						new Scanner(in); // new java.util.Scanner
						new Scanner(file); // new java.util.Scanner
						new Scanner(path); // new java.util.Scanner
						new Scanner(channel); // new java.util.Scanner
						new Scanner(in, "UTF-8");
						new Scanner(file, "UTF-8");
						new Scanner(name);
						Files.readAllLines(path);
						new Properties().load(in);
					}
					void write(OutputStream out, File file, String name, Charset utf8, Writer writer) throws Exception {
						new OutputStreamWriter(out); // new java.io.OutputStreamWriter
						new OutputStreamWriter(out, "UTF-8");
						new OutputStreamWriter(out, utf8);
						new FileWriter(name); // new java.io.FileWriter
						new FileWriter(name, true); // new java.io.FileWriter
						new FileWriter(file); // new java.io.FileWriter
						new FileWriter(file, true); // new java.io.FileWriter
						new FileWriter(FileDescriptor.out); // new java.io.FileWriter
						new PrintStream(out); // new java.io.PrintStream
						new PrintStream(out, true); // new java.io.PrintStream
						new PrintStream(name); // new java.io.PrintStream
						new PrintStream(file); // new java.io.PrintStream
						new PrintStream(out, true, "UTF-8");
						new PrintStream(file, "UTF-8");
						new PrintWriter(out); // new java.io.PrintWriter
						new PrintWriter(out, true); // new java.io.PrintWriter
						new PrintWriter(name); // new java.io.PrintWriter
						new PrintWriter(file); // new java.io.PrintWriter
						new PrintWriter(name, "UTF-8");
						new PrintWriter(writer);
						new java.util.Formatter(out); // new java.util.Formatter
						new java.util.Formatter(name); // new java.util.Formatter
						new java.util.Formatter(file); // new java.util.Formatter
						new java.util.Formatter(file, "UTF-8");
						new java.util.Formatter(writer);
						ByteArrayOutputStream bytes = new ByteArrayOutputStream();
						bytes.toString(); // java.io.ByteArrayOutputStream.toString
						bytes.toString("UTF-8");
						new StreamHandler(out, null); // new java.util.logging.StreamHandler
						new SocketHandler(name, 1); // new java.util.logging.SocketHandler
						new ConsoleHandler();
						new FileHandler(); // new java.util.logging.FileHandler
						new FileHandler(name); // new java.util.logging.FileHandler
						new FileHandler(name, true); // new java.util.logging.FileHandler
						new FileHandler(name, 9, 1); // new java.util.logging.FileHandler
						new FileHandler(name, 9, 1, true); // new java.util.logging.FileHandler
						XMLOutputFactory xml = XMLOutputFactory.newInstance();
						xml.createXMLStreamWriter(out); // javax.xml.stream.XMLOutputFactory.createXMLStreamWriter
						xml.createXMLStreamWriter(out, "UTF-8");
						xml.createXMLEventWriter(out); // javax.xml.stream.XMLOutputFactory.createXMLEventWriter
						xml.createXMLEventWriter(writer);
						Result result = new StreamResult(out);
						xml.createXMLStreamWriter(result); // javax.xml.stream.XMLOutputFactory.createXMLStreamWriter
						xml.createXMLEventWriter(result); // javax.xml.stream.XMLOutputFactory.createXMLEventWriter
					}
					void swing(InputStream in, OutputStream out, Reader reader, URL url, String name, Document doc) throws Exception {
						new JEditorPane(name); // new javax.swing.JEditorPane
						new JEditorPane(url); // new javax.swing.JEditorPane
						new JEditorPane("text/html", name);
						JEditorPane editor = new JEditorPane();
						editor.setPage(name); // javax.swing.JEditorPane.setPage
						editor.setPage(url); // javax.swing.JEditorPane.setPage
						editor.read(in, doc); // javax.swing.JEditorPane.read
						editor.read(reader, doc);
						JTextPane pane = new JTextPane();
						pane.setPage(name); // javax.swing.JTextPane.setPage
						pane.setPage(url); // javax.swing.JTextPane.setPage
						pane.read(in, doc); // javax.swing.JTextPane.read
						new DefaultEditorKit().read(in, doc, 0); // javax.swing.text.DefaultEditorKit.read
						new DefaultEditorKit().read(reader, doc, 0);
						new DefaultEditorKit().write(out, doc, 0, 1); // javax.swing.text.DefaultEditorKit.write
						new StyledEditorKit().read(in, doc, 0); // javax.swing.text.StyledEditorKit.read
						new StyledEditorKit().write(out, doc, 0, 1); // javax.swing.text.StyledEditorKit.write
						new HTMLEditorKit().read(in, doc, 0); // javax.swing.text.html.HTMLEditorKit.read
						new HTMLEditorKit().write(out, doc, 0, 1);
						new javax.swing.text.rtf.RTFEditorKit().read(in, doc, 0);
						java.awt.datatransfer.DataFlavor.stringFlavor.getReaderForText(null); // java.awt.datatransfer.DataFlavor.getReaderForText
					}
				}
				""";
		project("com.x.app", "", List.of(), source);
		check();

		assertEquals(comments("com.x.Calls", source), uses("default-charset", "information"));
	}

	/** Java 21 has other locale data, so the result can change also if the call gives the locale. */
	@Test
	void callsThatFormatOrParseWithLocaleDataAreFound() throws IOException {
		String source = """
				package com.x;
				import java.text.*;
				import java.time.*;
				import java.time.format.*;
				import java.util.*;
				import javax.swing.*;
				import javax.swing.text.*;
				class Calls {
					void dates(Locale locale, Date date, Calendar calendar, TimeZone zone, DateFormatSymbols symbols) {
						DateFormat.getInstance(); // java.text.DateFormat.getInstance
						DateFormat.getDateInstance(); // java.text.DateFormat.getDateInstance
						DateFormat.getDateInstance(DateFormat.LONG); // java.text.DateFormat.getDateInstance
						DateFormat.getDateInstance(DateFormat.LONG, locale); // java.text.DateFormat.getDateInstance
						DateFormat.getTimeInstance(); // java.text.DateFormat.getTimeInstance
						DateFormat.getDateTimeInstance(); // java.text.DateFormat.getDateTimeInstance
						new SimpleDateFormat(); // new java.text.SimpleDateFormat
						new SimpleDateFormat("d MMM"); // new java.text.SimpleDateFormat
						new SimpleDateFormat("d MMM", Locale.ROOT); // new java.text.SimpleDateFormat
						new SimpleDateFormat("d MMM", symbols); // new java.text.SimpleDateFormat
						new DateFormatSymbols(locale); // new java.text.DateFormatSymbols
						DateFormatSymbols.getInstance(); // java.text.DateFormatSymbols.getInstance
						date.toLocaleString(); // java.util.Date.toLocaleString
						date.toString();
						calendar.getDisplayName(Calendar.MONTH, Calendar.SHORT, locale); // java.util.Calendar.getDisplayName
						calendar.getDisplayNames(Calendar.MONTH, Calendar.SHORT, locale); // java.util.Calendar.getDisplayNames
						new GregorianCalendar().getDisplayName(1, 1, locale); // java.util.GregorianCalendar.getDisplayName
						calendar.getTime();
						zone.getDisplayName(); // java.util.TimeZone.getDisplayName
						zone.getID();
					}
					void newDates(Locale locale, LocalDate date, ZoneId zone) {
						DateTimeFormatter.ofPattern("d MMM"); // java.time.format.DateTimeFormatter.ofPattern
						DateTimeFormatter.ofPattern("d MMM", locale); // java.time.format.DateTimeFormatter.ofPattern
						DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG); // java.time.format.DateTimeFormatter.ofLocalizedDate
						DateTimeFormatter.ofLocalizedTime(FormatStyle.LONG); // java.time.format.DateTimeFormatter.ofLocalizedTime
						DateTimeFormatter.ofLocalizedDateTime(FormatStyle.LONG); // java.time.format.DateTimeFormatter.ofLocalizedDateTime
						new DateTimeFormatterBuilder().toFormatter(); // java.time.format.DateTimeFormatterBuilder.toFormatter
						DateTimeFormatterBuilder.getLocalizedDateTimePattern(null, null, null, locale); // java.time.format.DateTimeFormatterBuilder.getLocalizedDateTimePattern
						Month.MAY.getDisplayName(TextStyle.FULL, locale); // java.time.Month.getDisplayName
						DayOfWeek.MONDAY.getDisplayName(TextStyle.FULL, locale); // java.time.DayOfWeek.getDisplayName
						zone.getDisplayName(TextStyle.FULL, locale); // java.time.ZoneId.getDisplayName
						DecimalStyle.of(locale); // java.time.format.DecimalStyle.of
						DecimalStyle.ofDefaultLocale(); // java.time.format.DecimalStyle.ofDefaultLocale
						DateTimeFormatter.ISO_DATE.format(date);
					}
					void numbers(Locale locale, DecimalFormatSymbols symbols, Currency currency, Scanner scanner) {
						NumberFormat.getInstance(); // java.text.NumberFormat.getInstance
						NumberFormat.getInstance(locale); // java.text.NumberFormat.getInstance
						NumberFormat.getNumberInstance(); // java.text.NumberFormat.getNumberInstance
						NumberFormat.getIntegerInstance(); // java.text.NumberFormat.getIntegerInstance
						NumberFormat.getPercentInstance(); // java.text.NumberFormat.getPercentInstance
						NumberFormat.getCurrencyInstance(); // java.text.NumberFormat.getCurrencyInstance
						new DecimalFormat(); // new java.text.DecimalFormat
						new DecimalFormat("0.0"); // new java.text.DecimalFormat
						new DecimalFormat("0.0", symbols);
						new DecimalFormatSymbols(); // new java.text.DecimalFormatSymbols
						DecimalFormatSymbols.getInstance(locale); // java.text.DecimalFormatSymbols.getInstance
						currency.getSymbol(); // java.util.Currency.getSymbol
						currency.getCurrencyCode();
						scanner.nextInt(); // java.util.Scanner.nextInt
						scanner.hasNextDouble(); // java.util.Scanner.hasNextDouble
						scanner.nextBigDecimal(); // java.util.Scanner.nextBigDecimal
						scanner.next();
						scanner.nextLine();
						Double.parseDouble("1.5");
						Integer.toString(5);
					}
					void inherited(Locale locale, java.sql.Timestamp time) {
						DecimalFormat.getInstance(); // java.text.DecimalFormat.getInstance
						DecimalFormat.getCurrencyInstance(locale); // java.text.DecimalFormat.getCurrencyInstance
						SimpleDateFormat.getDateTimeInstance(); // java.text.SimpleDateFormat.getDateTimeInstance
						Money.getInstance(); // java.text.DecimalFormat.getInstance
						time.toLocaleString(); // java.sql.Timestamp.toLocaleString
						ZoneOffset.UTC.getDisplayName(TextStyle.FULL, locale);
						new java.util.logging.SimpleFormatter(); // new java.util.logging.SimpleFormatter
					}
					static class Money extends DecimalFormat {
						Money(DecimalFormatSymbols symbols) {
							super("0.0", symbols);
						}
					}
					void messages(Locale locale, StringBuffer out) {
						new MessageFormat("{0}"); // new java.text.MessageFormat
						new MessageFormat("{0}", locale); // new java.text.MessageFormat
						MessageFormat.format("{0}", 1.5); // java.text.MessageFormat.format
					}
					void swing(JSpinner spinner, NumberFormat format) {
						new JSpinner.DateEditor(spinner); // new javax.swing.JSpinner$DateEditor
						new JSpinner.DateEditor(spinner, "d MMM"); // new javax.swing.JSpinner$DateEditor
						new JSpinner.NumberEditor(spinner); // new javax.swing.JSpinner$NumberEditor
						new DateFormatter(); // new javax.swing.text.DateFormatter
						new NumberFormatter(); // new javax.swing.text.NumberFormatter
						new NumberFormatter(format);
					}
				}
				""";
		project("com.x.app", "", List.of(), source);
		check();

		assertEquals(comments("com.x.Calls", source), uses("locale-data", "information"));
		assertHas(findings("locale-data", "information").get(0), "Bundle `com.x.app` 1.0.0 has calls that format or parse dates,"
				+ " times or numbers with locale data. This data is different in Java 21, also if the call gives the locale.");
		assertEquals(List.of(), findings("default-charset", "information"));
	}

	/** Of the conversions in a format, only those for numbers and dates use locale data. */
	@Test
	void aFormatIsAFindingOnlyIfItCanHaveANumberOrADate() throws IOException {
		String source = """
				package com.x;
				import java.io.*;
				import java.util.*;
				class Calls {
					static final String TEXT = "%s: %s";
					static final String NUMBER = "%s: %d";
					void format(String name, Date date, Locale locale, String variable, Object[] args, boolean yes) {
						String.format("%s", name);
						String.format("%1$s %2$-5S %x %o %c %b %h %a %n", name, name, 1, 1, 'c', yes, name, 1.5);
						String.format("100%% %%d");
						String.format("no conversion");
						String.format(locale, "%s", name);
						String.format(TEXT, name, name);
						String.format(NUMBER, name, 1); // java.lang.String.format
						String.format("%d", 1); // java.lang.String.format
						String.format("%-5d|", 1); // java.lang.String.format
						String.format("%s %1$,.2f", 1.5); // java.lang.String.format
						String.format("%e", 1.5); // java.lang.String.format
						String.format("%G", 1.5); // java.lang.String.format
						String.format("%tY-%<tm", date); // java.lang.String.format
						String.format("%2$TB", name, date); // java.lang.String.format
						String.format(Locale.US, "%d", 1); // java.lang.String.format
						String.format(variable, name); // java.lang.String.format
						String.format("%s" + variable, name); // java.lang.String.format
						String.format("%s", args);
						String.format("%d", args); // java.lang.String.format
						String.format(variable, args); // java.lang.String.format
						String.format(yes ? "%s" : "%d", 1); // java.lang.String.format
						String.format(yes ? "%d" : "%s", 1); // java.lang.String.format
						String.format(yes ? variable : "%s", 1); // java.lang.String.format
						if (yes) {
							name = "%d";
						} else {
							String.format("%s", name);
						}
						String.format("%s %s",
								String.format("%d", 1), // java.lang.String.format
								name);
						String.format("%d %s", 1, // java.lang.String.format
								String.format("%s", name));
						Object[] row = { "%d", name };
						String.format("%s", name);
						String.format("%d rows, %s", 1, // java.lang.String.format
								query("select name", new Object[] { name }, String.class));
						String.format("%d %s", 1, // java.lang.String.format
								query("a", new Object[0], null));
						String.format("%s %s", String.join("%d", new String[] { name }), name);
						String.format("%d %s", 1, Arrays.asList("a", new String[] { "b" })); // java.lang.String.format
					}
					String query(String sql, Object[] args, Class<?> type) {
						return sql;
					}
					void write(PrintStream stream, PrintWriter writer, Formatter formatter, Console console, Locale locale) {
						stream.printf("%d", 1); // java.io.PrintStream.printf
						stream.format(locale, "%d", 1); // java.io.PrintStream.format
						stream.printf("%s", "");
						writer.printf("%d", 1); // java.io.PrintWriter.printf
						writer.format("%d", 1); // java.io.PrintWriter.format
						formatter.format("%d", 1); // java.util.Formatter.format
						formatter.format("%s", 1);
						console.printf("%d", 1); // java.io.Console.printf
						console.format("%d", 1); // java.io.Console.format
					}
				}
				""";
		project("com.x.app", "", List.of(), source);
		check();

		assertEquals(comments("com.x.Calls", source), uses("locale-data", "information"));
	}

	@Test
	void aCallThroughAClassOfTheApplicationIsFound() throws IOException {
		String source = """
				package com.x;
				class Calls {
					void inherited(Buffer buffer, Sub sub, Own own) {
						buffer.toString(); // java.io.ByteArrayOutputStream.toString
						sub.toString(); // java.io.ByteArrayOutputStream.toString
						own.toString();
						sub.printf("%d", 1);
					}
				}
				class Buffer extends java.io.ByteArrayOutputStream {
				}
				class Sub extends Buffer {
					void printf(String format, Object... args) {
					}
				}
				class Own extends Buffer {
					public String toString() {
						return "";
					}
				}
				""";
		project("com.x.app", "", List.of(), source);
		check();

		assertEquals(comments("com.x.Calls", source), uses("default-charset", "information"));
		assertEquals(List.of(), findings("locale-data", "information"));
	}

	@Test
	void aMethodReferenceIsFound() throws IOException {
		String source = """
				package com.x;
				import java.util.function.*;
				class Calls {
					void references() {
						Function<String, byte[]> bytes = String::getBytes; // java.lang.String.getBytes
						Function<String, java.text.Format> dates = java.text.SimpleDateFormat::new;
						Function<String, String> trim = String::trim;
						Function<String, byte[]> lambda = text -> text.getBytes(); // java.lang.String.getBytes
					}
				}
				""";
		project("com.x.app", "", List.of(), source);
		check();

		assertEquals(comments("com.x.Calls", source), uses("default-charset", "information"));
		assertEquals(Map.of("new java.text.SimpleDateFormat", List.of("com.x.Calls:6")), uses("locale-data", "information"));
	}

	/** Only damaged or badly mixed classes have this. The check must complete. */
	@Test
	void classesThatExtendEachOtherDoNotStopTheCheck() throws IOException {
		String first = "package com.x; public class First extends Second { void end() { stop(); toString(); } }";
		Path bin = project("com.x.app", "", List.of("package com.x; public class Second { void stop() { } }"), first)
				.resolve("bin");
		TestClasses.compile(bin, "8", List.of("package com.x; public class First { }"),
				"package com.x; public class Second extends First { }");

		assertTimeoutPreemptively(Duration.ofSeconds(5), () -> check());
	}

	/** Tycho compiles the source of a jar to its own folder, and leaves the jar in the folder of the module. */
	@Test
	void aJarThatTheBuildMakesFromSourceBelongsToTheApplication() throws IOException {
		Path dir = project("com.x.app", "Bundle-ClassPath: ., app.jar\n", List.of(), ApiCheckTest.CLEAN);
		TestWorkspace.write(dir.resolve("build.properties"), "source.. = src/\nsource.app.jar = src2/\n");
		Files.delete(dir.resolve(".classpath"));
		Files.createDirectories(dir.resolve("target"));
		Files.move(dir.resolve("bin"), dir.resolve("target/classes"));
		Path classes = TestClasses.compile(dir.resolve("target/app.jar-classes"), TWO_CALLS);
		for (boolean withJar : List.of(false, true)) {
			if (withJar) {
				TestClasses.jar(dir.resolve("app.jar"), classes);
			}
			check();
			assertEquals(Map.of("java.lang.String.getBytes", List.of("com.x.Two:1", "com.x.Two:2")),
					uses("default-charset", "information"));
		}
		assertEquals(List.of(), findings("not-compiled", "needs-change"));

		Files.move(dir.resolve("target/app.jar-classes"), tmp.resolve("moved"));
		TestWorkspace.write(dir.resolve("src2/com/x/Two.java"), TWO_CALLS);
		check();
		assertHas(findings("not-compiled", "needs-change").get(0), "no compiled classes for the Java source files in `src2`");
	}

	@Test
	void aFolderOnTheClassPathIsSearchedOnce() throws IOException {
		Path dir = project("com.x.app", "Bundle-ClassPath: WEB-INF/classes/\n", List.of(), TWO_CALLS);
		TestWorkspace.write(dir.resolve(".classpath"), "<classpath><classpathentry kind=\"src\" path=\"src\"/>"
				+ "<classpathentry kind=\"output\" path=\"WEB-INF/classes\"/></classpath>");
		Files.createDirectories(dir.resolve("WEB-INF"));
		Files.move(dir.resolve("bin"), dir.resolve("WEB-INF/classes"));
		check();

		assertEquals(Map.of("java.lang.String.getBytes", List.of("com.x.Two:1", "com.x.Two:2")),
				uses("default-charset", "information"));
	}

	static final String TWO_CALLS = "package com.x; public class Two {"
			+ " byte[] a(String s) { return s.getBytes(); }\n byte[] b(String s) { return s.getBytes(); } }";

	@Test
	void aClassWithoutLineNumbersIsNamedOnce() throws IOException {
		Path bin = project("com.x.app", "", List.of(), ApiCheckTest.CLEAN).resolve("bin");
		TestClasses.compile(bin, List.of("--release", "8", "-g:none"), List.of(), TWO_CALLS);
		check();

		assertEquals(Map.of("java.lang.String.getBytes", List.of("com.x.Two")), uses("default-charset", "information"));
	}

	@Test
	void callsInTargetBundlesAndInJarsOfTheApplicationAreOnlyCounted() throws IOException {
		targetBundle("org.lib", "", List.of(), TWO_CALLS);
		targetBundle("org.other", "", List.of(), "package org.other; class One { String s = String.format(\"%d\", 1); }");
		Path app = project("com.x.app", "Bundle-ClassPath: ., lib/old.jar\n", List.of(), ApiCheckTest.CLEAN);
		TestClasses.jar(app.resolve("lib/old.jar"), TestClasses.compile(tmp.resolve("classes-old"), TWO_CALLS));
		check();

		assertEquals(List.of("Target bundles, or jars inside bundles of the application, have calls that use the default charset."
				+ " Java 21 uses UTF-8, and Java 8 uses the charset of the system. The number of calls: `com.x.app/lib/old.jar` (2),"
				+ " `org.lib` (2)."),
				findings("default-charset", "information"));
		assertEquals(Map.of(), uses("default-charset", "information"));
		assertEquals(1, findings("locale-data", "information").size());
		assertHas(findings("locale-data", "information").get(0), " The number of calls: `org.other` (1).");
	}

	/** A developer must look at each of these lines, so the form for people has all of them. */
	@Test
	void theTextFormDoesNotShortenTheListOfPlaces() throws IOException {
		StringBuilder source = new StringBuilder("package com.x; class Many { void m(String s) {\n");
		for (int i = 0; i < 12; i++) {
			source.append("s.getBytes();\n");
		}
		project("com.x.app", "", List.of(), source + "} }");
		check();

		assertHas(text(), "`java.lang.String.getBytes` in `com.x.Many:2`, `com.x.Many:3`, `com.x.Many:4`, `com.x.Many:5`,"
				+ " `com.x.Many:6`, `com.x.Many:7`, `com.x.Many:8`, `com.x.Many:9`, `com.x.Many:10`, `com.x.Many:11`,"
				+ " `com.x.Many:12`, `com.x.Many:13`\n");
	}

	@Test
	void theReportSaysWhichChangesTheSearchCannotFind() throws IOException {
		project("com.x.app", "", List.of(), ApiCheckTest.CLEAN);
		check();

		String notChecked = Json.asList(json().get("notCheckedYet")).toString();
		assertFalse(notChecked.contains("charset") || notChecked.contains("locale"), notChecked);
		String cannotFind = Json.asList(json().get("cannotFind")).toString();
		for (String limit : List.of("inside a method of another bundle", "through a variable of a parent type", "`JTable`",
				"names of countries", "`file.encoding`", "`.properties`", "arguments of a program", "`ConsoleHandler`",
				"`maven-compiler-plugin`")) {
			assertHas(cannotFind, limit);
		}
	}
}
