package com.kk.pde2tycho.scan;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;

/**
 * Reads OSGi headers from MANIFEST.MF files, jars and unpacked bundle directories. The rules are those of
 * Equinox (ManifestElement.parseBundleManifest). java.util.jar.Manifest refuses files that Eclipse accepts,
 * for example with a long line, and silently drops the last header if the file does not end with a newline.
 */
public final class Manifests {

	private static final Pattern QUOTED = Pattern.compile("\"([^\"]*)\"");

	private Manifests() {
	}

	static Map<String, String> ofFile(Path manifest) throws IOException {
		try {
			return parse(Files.readAllBytes(manifest));
		} catch (IOException e) {
			throw new IOException(manifest + ": " + ScanLog.reason(e), e);
		}
	}

	static Map<String, String> ofJar(Path jar) throws IOException {
		try (JarFile file = new JarFile(jar.toFile())) {
			ZipEntry entry = file.getEntry(JarFile.MANIFEST_NAME);
			if (entry == null) {
				return Map.of();
			}
			try (InputStream in = file.getInputStream(entry)) {
				return parse(in.readAllBytes());
			}
		}
	}

	/** A bundle given as a jar or as a directory (how PDE runs workspace projects). */
	public static Map<String, String> ofBundle(Path bundle) throws IOException {
		if (Files.isDirectory(bundle)) {
			Path manifest = bundle.resolve(JarFile.MANIFEST_NAME);
			return Files.isRegularFile(manifest) ? ofFile(manifest) : Map.of();
		}
		return ofJar(bundle);
	}

	/** The headers up to the first blank line. Their names ignore case. */
	public static Map<String, String> parse(byte[] bytes) throws IOException {
		Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		// A line can continue in the middle of a UTF-8 character, so join the lines before decoding them.
		String joined = new String(bytes, StandardCharsets.ISO_8859_1).replaceAll("(\r\n|\r|\n) ", "");
		int number = 0;
		for (String raw : joined.split("\r\n|\r|\n")) {
			number++;
			if (raw.isEmpty()) {
				break;
			}
			String line = new String(raw.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
			int colon = line.indexOf(':');
			if (colon < 0) {
				throw new IOException("header " + number + " has no colon");
			}
			headers.put(line.substring(0, colon).trim(), line.substring(colon + 1).trim());
		}
		return headers;
	}

	/** One clause of a header: a;b;version="1.0";resolution:=optional. The name of a directive ends with a colon. */
	public record Clause(List<String> names, Map<String, String> attributes) {
	}

	public static List<Clause> clauses(String header) {
		List<Clause> clauses = new ArrayList<>();
		if (header == null) {
			return clauses;
		}
		// A quoted value can contain the separators.
		String plain = QUOTED.matcher(header)
				.replaceAll(m -> Matcher.quoteReplacement(m.group(1).replace(',', ' ').replace(';', ' ')));
		for (String text : plain.split(",")) {
			Clause clause = new Clause(new ArrayList<>(), new TreeMap<>());
			for (String part : text.split(";")) {
				int equals = part.indexOf('=');
				if (equals >= 0) {
					clause.attributes().put(part.substring(0, equals).replace(" ", ""), part.substring(equals + 1).trim());
				} else if (!part.isBlank()) {
					clause.names().add(part.trim());
				}
			}
			clauses.add(clause);
		}
		return clauses;
	}

	/** All names in a header, without attributes and directives: "a;b;version="[1,2)",c" → a, b, c. */
	public static List<String> names(String header) {
		return clauses(header).stream().flatMap(clause -> clause.names().stream()).toList();
	}

	/** First clause of a header without directives: "a.b;singleton:=true" → "a.b". */
	static String clause(String header) {
		if (header == null) {
			return null;
		}
		String first = header.split("[;,]", 2)[0].trim();
		return first.isEmpty() ? null : first;
	}
}
