package com.kk.pde2tycho.scan;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

/**
 * Reads OSGi headers from MANIFEST.MF files, jars and unpacked bundle directories. The rules are those of
 * Equinox (ManifestElement.parseBundleManifest). java.util.jar.Manifest refuses files that Eclipse accepts,
 * for example with a long line, and silently drops the last header if the file does not end with a newline.
 */
final class Manifests {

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
	static Map<String, String> ofBundle(Path bundle) throws IOException {
		if (Files.isDirectory(bundle)) {
			Path manifest = bundle.resolve(JarFile.MANIFEST_NAME);
			return Files.isRegularFile(manifest) ? ofFile(manifest) : Map.of();
		}
		return ofJar(bundle);
	}

	/** The headers up to the first blank line. Their names ignore case. */
	private static Map<String, String> parse(byte[] bytes) throws IOException {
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

	/** First clause of a header without directives: "a.b;singleton:=true" → "a.b". */
	static String clause(String header) {
		if (header == null) {
			return null;
		}
		String first = header.split("[;,]", 2)[0].trim();
		return first.isEmpty() ? null : first;
	}
}
