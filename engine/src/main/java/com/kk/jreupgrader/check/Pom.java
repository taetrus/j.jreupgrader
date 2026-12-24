package com.kk.jreupgrader.check;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.w3c.dom.Element;

import com.kk.pde2tycho.xml.Xml;

/** A pom.xml and the parents that it inherits from. Gives only what the check needs, and does not run Maven. */
final class Pom {

	static final String TYCHO = "org.eclipse.tycho";

	private static final Pattern PROPERTY = Pattern.compile("\\$\\{([^${}]+)}");

	/** Properties can refer to each other in a circle. */
	private static final int MOST_REPLACEMENTS = 100;

	final Path file;
	private final Element project;
	private final LocalMaven maven;

	/** Null if the POM has no parent, or if the parent is not on this computer. */
	private final Pom parent;

	private final String packaging;

	/** The profiles that are active by default, and then the POM itself, because a profile replaces values of the POM. */
	private final List<Element> parts;

	private Pom(Path file, Element project, LocalMaven maven, Pom parent, String packaging) {
		this.file = file;
		this.project = project;
		this.maven = maven;
		this.parent = parent;
		this.packaging = packaging;
		parts = Stream.concat(profiles(true), Stream.of(project)).toList();
	}

	private Stream<Element> profiles(boolean activeByDefault) {
		return find(project, "profiles", "profile").filter(p -> activeByDefault == find(p, "activation")
				.anyMatch(a -> text(a, "activeByDefault", "").equals("true")));
	}

	/** {@code missing} gets a text for each parent that the check cannot read. */
	static Pom read(Path file, LocalMaven maven, Consumer<String> missing) throws IOException {
		return read(file, maven, missing, Set.of());
	}

	/** {@code children} are the files that already have this one as a parent. */
	private static Pom read(Path file, LocalMaven maven, Consumer<String> missing, Set<Path> children) throws IOException {
		Set<Path> files = new HashSet<>(children);
		files.add(file.toRealPath());
		Element project = Xml.parse(file).getDocumentElement();
		Element reference = find(project, "parent").findFirst().orElse(null);
		Pom parent = reference == null ? null : parent(file, reference, maven, missing, files);
		return new Pom(file, project, maven, parent, text(project, "packaging", "jar"));
	}

	/** A module without a pom.xml. Tycho makes a POM for it that has this one as its parent. */
	Pom pomless(Path folder, String packaging) {
		return new Pom(folder.resolve("pom.xml"), project, maven, parent, packaging);
	}

	private static Pom parent(Path child, Element reference, LocalMaven maven, Consumer<String> missing,
			Set<Path> children) throws IOException {
		String artifactId = text(reference, "artifactId", "");
		boolean remote = find(reference, "relativePath").anyMatch(e -> e.getTextContent().isBlank());
		if (!remote) {
			Path path = child.getParent().resolve(text(reference, "relativePath", "../pom.xml")).normalize();
			Path near = Files.isDirectory(path) ? path.resolve("pom.xml") : path;
			if (Files.isRegularFile(near) && children.contains(near.toRealPath())) {
				missing.accept("The POM " + near + " is its own parent");
				return null;
			}
			if (Files.isRegularFile(near)) {
				Pom pom = read(near, maven, missing, children);
				if (artifactId.equals(pom.artifactId())) {
					return pom;
				}
			}
		}
		String groupId = text(reference, "groupId", "");
		String version = text(reference, "version", "");
		Path far = maven.file(groupId, artifactId, version, ".pom");
		if (Files.isRegularFile(far)) {
			return read(far, maven, missing, children);
		}
		missing.accept("The parent POM " + groupId + ":" + artifactId + ":" + version + " is not in the local Maven repository "
				+ maven.repository + ", so the check does not know what the modules inherit from it");
		return null;
	}

	Path folder() {
		return file.getParent();
	}

	String groupId() {
		return replace(text(project, "groupId", inParentReference("groupId")));
	}

	String artifactId() {
		return text(project, "artifactId", "");
	}

	private String version() {
		return text(project, "version", inParentReference("version"));
	}

	private String inParentReference(String tag) {
		return find(project, "parent").findFirst().map(e -> text(e, tag, "")).orElse("");
	}

	String packaging() {
		return packaging;
	}

	List<Path> modules() {
		return modules(parts.stream());
	}

	/** The modules that only a profile has, if it is not active by default. */
	List<Path> modulesOfProfiles() {
		return modules(profiles(false)).stream().filter(m -> !modules().contains(m)).toList();
	}

	private List<Path> modules(Stream<Element> parents) {
		// Maven 4 has the second name.
		return parents.flatMap(p -> Stream.concat(find(p, "modules", "module"), find(p, "subprojects", "subproject")))
				.map(e -> folder().resolve(replace(e.getTextContent().trim())).normalize()).toList();
	}

	/**
	 * Adds a text for this POM and each parent with a profile that the check does not read, although it can change the
	 * bundles, Tycho or the target platform.
	 */
	void addUnreadProfiles(Set<String> texts) {
		List<String> ids = profiles(false).filter(p -> Stream.of("properties", "dependencies", "dependencyManagement",
				"repositories", "build").anyMatch(tag -> find(p, tag).findAny().isPresent())).map(p -> text(p, "id", "?")).toList();
		if (!ids.isEmpty()) {
			texts.add("`" + String.join("`, `", ids) + "` in " + file);
		}
		if (parent != null) {
			parent.addUnreadProfiles(texts);
		}
	}

	/** The folders of the parents that are not in the local Maven repository. */
	List<Path> parentFolders() {
		return parent == null || parent.file.startsWith(maven.repository) ? List.of()
				: Stream.concat(Stream.of(parent.folder()), parent.parentFolders().stream()).toList();
	}

	/**
	 * Each place where this POM or a parent configures a plugin of Tycho. Maven uses the first value that it finds in this
	 * order. The management of plugins comes last, and counts only if the build has the plugin.
	 */
	List<Element> tychoPlugins(String artifactId) {
		return tychoPlugins(artifactId, "build", "plugins", "plugin").findAny().isEmpty() ? List.of()
				: tychoPluginsOfPackaging(artifactId);
	}

	/** The same for a plugin that each build of a bundle has, also if no POM names it. */
	List<Element> tychoPluginsOfPackaging(String artifactId) {
		return Stream.concat(tychoPlugins(artifactId, "build", "plugins", "plugin"),
				tychoPlugins(artifactId, "build", "pluginManagement", "plugins", "plugin")).toList();
	}

	private Stream<Element> tychoPlugins(String artifactId, String... path) {
		Stream<Element> own = parts.stream().flatMap(p -> find(p, path))
				.filter(p -> TYCHO.equals(text(p, "groupId", "")) && artifactId.equals(text(p, "artifactId", "")));
		return parent == null ? own : Stream.concat(own, parent.tychoPlugins(artifactId, path));
	}

	/** The addresses of the p2 sites that this POM and its parents have as repositories. */
	List<String> p2Repositories() {
		return p2Repositories(this::replace).toList();
	}

	private Stream<String> p2Repositories(UnaryOperator<String> values) {
		Stream<String> own = parts.stream().flatMap(p -> find(p, "repositories", "repository"))
				.filter(e -> values.apply(text(e, "layout", "")).equals("p2")).map(e -> values.apply(text(e, "url", "")));
		return parent == null ? own : Stream.concat(own, parent.p2Repositories(values));
	}

	/** The dependencies of this POM and its parents. */
	List<Dependency> dependencies() {
		return dependencies(this::replace).toList();
	}

	private Stream<Dependency> dependencies(UnaryOperator<String> values) {
		Stream<Dependency> own = parts.stream().flatMap(p -> find(p, "dependencies", "dependency")).map(e -> {
			Dependency dependency = dependency(e, values);
			Dependency managed = managed(dependency, values, new HashSet<>());
			// A POM can leave out what the management gives, but the scope "compile" is also the default.
			return managed == null ? dependency
					: new Dependency(dependency.groupId(), dependency.artifactId(),
							dependency.version().isEmpty() ? managed.version() : dependency.version(), dependency.type(),
							dependency.classifier(), find(e, "scope").findAny().isPresent() ? dependency.scope() : managed.scope(),
							dependency.optional(), union(dependency.exclusions(), managed.exclusions()));
		});
		return parent == null ? own : Stream.concat(own, parent.dependencies(values));
	}

	private static Set<String> union(Set<String> a, Set<String> b) {
		Set<String> all = new HashSet<>(a);
		all.addAll(b);
		return all;
	}

	/** What a dependencyManagement says about a dependency, or null. {@code boms} are the imported POMs that are already read. */
	private Dependency managed(Dependency wanted, UnaryOperator<String> values, Set<Path> boms) {
		List<Dependency> all = parts.stream().flatMap(p -> find(p, "dependencyManagement", "dependencies", "dependency"))
				.map(e -> dependency(e, values)).toList();
		for (Dependency managed : all) {
			if (managed.key().equals(wanted.key())) {
				return managed;
			}
		}
		Dependency inherited = parent == null ? null : parent.managed(wanted, values, boms);
		if (inherited != null) {
			return inherited;
		}
		for (Dependency bom : all) {
			Path path = maven.file(bom.groupId(), bom.artifactId(), bom.version(), ".pom");
			if (bom.scope().equals("import") && Files.isRegularFile(path) && boms.add(path)) {
				try {
					Pom imported = read(path, maven, text -> { // the version is then missing, and the report has that
					});
					Dependency managed = imported.managed(wanted, imported::replace, boms);
					if (managed != null) {
						return managed;
					}
				} catch (IOException e) {
					// The version is then missing, and the report has that.
				}
			}
		}
		return null;
	}

	/** {@code values} replaces the properties. */
	static Dependency dependency(Element e, UnaryOperator<String> values) {
		Set<String> exclusions = find(e, "exclusions", "exclusion")
				.map(x -> values.apply(text(x, "groupId", "*") + ":" + text(x, "artifactId", "*"))).collect(Collectors.toSet());
		return new Dependency(values.apply(text(e, "groupId", "")), values.apply(text(e, "artifactId", "")),
				values.apply(text(e, "version", "")), values.apply(text(e, "type", "jar")),
				values.apply(text(e, "classifier", "")), values.apply(text(e, "scope", "compile")),
				text(e, "optional", "").equals("true"), exclusions);
	}

	/** Replaces the properties. One that has no value stays as it is. */
	String replace(String text) {
		String out = text;
		int from = 0;
		for (int i = 0; i < MOST_REPLACEMENTS; i++) {
			Matcher m = PROPERTY.matcher(out);
			if (!m.find(from)) {
				break;
			}
			String value = property(m.group(1));
			if (value == null) {
				from = m.end();
			} else {
				out = out.substring(0, m.start()) + value + out.substring(m.end());
				from = 0;
			}
		}
		return out;
	}

	/** Returns null if there is no such property. */
	private String property(String name) {
		if (maven.options.containsKey(name)) {
			return maven.options.get(name);
		}
		return switch (name) {
			case "basedir", "project.basedir", "pom.basedir" -> folder().toString();
			case "maven.multiModuleProjectDirectory", "session.executionRootDirectory" -> maven.folder.toString();
			case "version", "project.version", "pom.version" -> version();
			case "groupId", "project.groupId", "pom.groupId" -> text(project, "groupId", inParentReference("groupId"));
			case "artifactId", "project.artifactId", "pom.artifactId" -> artifactId();
			case "parent.version", "project.parent.version" -> inParentReference("version");
			case "parent.groupId", "project.parent.groupId" -> inParentReference("groupId");
			case "user.home" -> System.getProperty(name);
			default -> name.startsWith("env.") ? System.getenv(name.substring(4)) : declared(name);
		};
	}

	private String declared(String name) {
		return parts.stream().flatMap(p -> find(p, "properties", name)).map(e -> e.getTextContent().trim()).findFirst()
				.orElseGet(() -> parent == null ? null : parent.declared(name));
	}

	/** The elements at the end of a path of tags. */
	static Stream<Element> find(Element from, String... path) {
		Stream<Element> found = Stream.of(from);
		for (String tag : path) {
			found = found.flatMap(e -> Xml.children(e, tag).stream());
		}
		return found;
	}

	static String text(Element parent, String tag, String other) {
		return find(parent, tag).map(e -> e.getTextContent().trim()).filter(t -> !t.isEmpty()).findFirst().orElse(other);
	}
}
