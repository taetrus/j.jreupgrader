package com.kk.jreupgrader.check;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.w3c.dom.Element;

import com.kk.pde2tycho.xml.Xml;

/** What Maven has on this computer: its options for one build, and the local repository with the files of earlier builds. */
final class LocalMaven {

	private static final Pattern VARIABLE = Pattern.compile("\\$\\{([^}]+)}");

	/** The folder that has the folder .mvn, or the root folder of the build. */
	final Path folder;

	/** The properties that the file .mvn/maven.config sets. They come before the properties in the POMs. */
	final Map<String, String> options = new HashMap<>();

	final Path repository;

	/** A text for each file with settings that is damaged. */
	final List<String> unreadable = new ArrayList<>();

	/** {@code repository} is null if the developer did not give it. */
	LocalMaven(Path root, Path repository) throws IOException {
		Path with = root;
		while (with != null && !Files.isDirectory(with.resolve(".mvn"))) {
			with = with.getParent();
		}
		folder = with == null ? root : with;
		Path config = folder.resolve(".mvn/maven.config");
		if (Files.isRegularFile(config)) {
			Matcher option = Pattern.compile("(?:^|\\s)(?:-D|--define[\\s=])\\s*([^\\s=]+)=(\\S*)").matcher(Files.readString(config));
			while (option.find()) {
				options.put(option.group(1), option.group(2));
			}
		}
		this.repository = repository != null ? repository : configuredRepository();
	}

	private Path configuredRepository() {
		Path maven = Path.of(System.getProperty("user.home"), ".m2");
		if (options.containsKey("maven.repo.local")) {
			return folder.resolve(options.get("maven.repo.local"));
		}
		Element settings = read(maven.resolve("settings.xml"));
		String standard = maven.resolve("repository").toString();
		return Path.of(settings == null ? standard : replace(Pom.text(settings, "localRepository", standard)));
	}

	/** Returns null if the file does not exist or is damaged. */
	private Element read(Path file) {
		if (!Files.isRegularFile(file)) {
			return null;
		}
		try {
			return Xml.parse(file).getDocumentElement();
		} catch (IOException e) {
			unreadable.add("The settings of Maven in " + file + " are not read: " + e.getMessage());
			return null;
		}
	}

	/**
	 * The version of a Tycho extension in .mvn/extensions.xml. Returns null if the build does not have the extension, or if
	 * the file is damaged.
	 */
	String extension(Set<String> artifactIds) {
		Element extensions = read(folder.resolve(".mvn/extensions.xml"));
		return extensions == null ? null : Pom.find(extensions, "extension")
				.filter(e -> Pom.text(e, "groupId", "").startsWith(Pom.TYCHO)
						&& artifactIds.contains(Pom.text(e, "artifactId", "")))
				.map(e -> replace(Pom.text(e, "version", "${version}"))).findFirst().orElse(null);
	}

	private String replace(String text) {
		return VARIABLE.matcher(text).replaceAll(m -> {
			String name = m.group(1);
			String value = options.containsKey(name) ? options.get(name)
					: name.startsWith("env.") ? System.getenv(name.substring(4)) : System.getProperty(name);
			return Matcher.quoteReplacement(value == null ? m.group() : value);
		});
	}

	/** The place of a file in the local repository. The file does not have to exist. */
	Path file(String groupId, String artifactId, String version, String ending) {
		return repository.resolve(groupId.replace('.', '/')).resolve(artifactId).resolve(version)
				.resolve(artifactId + "-" + version + ending);
	}
}
