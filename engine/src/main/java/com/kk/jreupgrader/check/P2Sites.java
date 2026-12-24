package com.kk.jreupgrader.check;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.tukaani.xz.XZInputStream;

import com.kk.jreupgrader.check.P2Unit.Capability;
import com.kk.jreupgrader.check.P2Unit.Requirement;

/**
 * The p2 sites that are on this computer: local update sites, and what Eclipse and Tycho keep from sites on the network.
 */
final class P2Sites {

	/** A site has one of these. The second kind of site is made of other sites. */
	private static final List<String> NAMES = List.of("content", "compositeContent");
	private static final List<String> ENDINGS = List.of(".xml.xz", ".jar", ".xml");

	private final Path mavenRepository;

	/** Folders where Eclipse and older versions of Tycho keep files with a number in place of the address. */
	private final List<Path> numbered = new ArrayList<>();

	/** Folders with jars that have the name id_version.jar. */
	private final Set<Path> pools = new LinkedHashSet<>();

	/** {@code workspace} can be null. */
	P2Sites(Path mavenRepository, Path workspace) {
		this.mavenRepository = mavenRepository;
		numbered.add(mavenRepository.resolve(".cache/tycho/p2-repository-metadata"));
		if (workspace != null) {
			Path pde = workspace.resolve(".metadata/.plugins/org.eclipse.pde.core");
			numbered.add(pde.resolve(".p2/org.eclipse.equinox.p2.repository/cache"));
			pools.add(pde.resolve(".bundle_pool/plugins"));
		}
		pools.add(Path.of(System.getProperty("user.home"), ".p2/pool/plugins"));
	}

	/**
	 * Corrects an address in the same way as Tycho (TargetDefinitionResolver.convertRawToUri). On Windows, the value of a
	 * variable in "file:${variable}" is a path such as C:\folder, which is not permitted in an address.
	 */
	static String address(String text) {
		return text.replace('\\', '/').replaceFirst("(?i)^file:(?!/)", "file:/");
	}

	/** Reads a site and the sites that it is made of. Tells {@code unread} what is not on this computer. */
	List<P2Unit> units(String location, Consumer<String> unread) {
		List<P2Unit> units = new ArrayList<>();
		Set<String> visited = new HashSet<>();
		Deque<String> locations = new ArrayDeque<>(List.of(location));
		while (!locations.isEmpty()) {
			String site = address(locations.remove()).replaceAll("/+$", "");
			if (!visited.add(site)) {
				continue;
			}
			Path file = null;
			try {
				file = metadata(site);
				if (file == null) {
					unread.accept("The metadata of the p2 site " + site + " is not on this computer. Build the application, and"
							+ " run the check again");
					continue;
				}
				for (String child : read(file, units)) {
					locations.add(URI.create(site + "/").resolve(child).toString());
				}
			} catch (IOException | XMLStreamException | IllegalArgumentException e) {
				unread.accept("Cannot read the metadata of the p2 site " + site + (file == null ? "" : " in " + file) + " ("
						+ e.getMessage() + ")");
			}
		}
		return units;
	}

	/** The jar or the folder of a bundle, or null if it is not on this computer. */
	Path bundle(String id, String version) {
		Path ofTycho = mavenRepository.resolve("p2/osgi/bundle").resolve(id).resolve(version)
				.resolve(id + "-" + version + ".jar");
		if (Files.isRegularFile(ofTycho)) {
			return ofTycho;
		}
		for (Path pool : pools) {
			for (String name : List.of(id + "_" + version + ".jar", id + "_" + version)) {
				if (Files.exists(pool.resolve(name))) {
					return pool.resolve(name);
				}
			}
		}
		return null;
	}

	/** The newest file with the metadata, because that is what the last build used. Returns null if there is none. */
	private Path metadata(String site) throws IOException {
		List<Path> files = new ArrayList<>();
		URI address = URI.create(site);
		if ("file".equals(address.getScheme())) {
			Path folder = Path.of(address);
			pools.add(folder.resolve("plugins"));
			forEachName(name -> files.add(folder.resolve(name)));
		} else {
			// Tycho 4 and 5 make a path from the address.
			Path folder = mavenRepository.resolve(".cache/tycho")
					.resolve(address.toASCIIString().replaceAll("[:?&*]", "/").replaceAll("/+", "/"));
			forEachName(name -> files.add(folder.resolve(name)));
			for (Path cache : numbered) {
				for (String form : List.of(site, site + "/")) {
					int number = URI.create(form).hashCode();
					NAMES.forEach(name -> ENDINGS.forEach(ending -> files.add(cache.resolve(name + number + ending))));
				}
				files.add(cache.resolve(String.valueOf(URI.create(site + "/content.xml.xz").hashCode())));
			}
		}
		Path newest = null;
		FileTime time = null;
		for (Path file : files) {
			if (Files.isRegularFile(file)) {
				FileTime other = Files.getLastModifiedTime(file);
				if (newest == null || other.compareTo(time) > 0) {
					newest = file;
					time = other;
				}
			}
		}
		return newest;
	}

	private static void forEachName(Consumer<String> action) {
		NAMES.forEach(name -> ENDINGS.forEach(ending -> action.accept(name + ending)));
	}

	/** Adds the units of the file. Returns the addresses of the sites that the site is made of. */
	private static List<String> read(Path file, List<P2Unit> units) throws IOException, XMLStreamException {
		String name = file.getFileName().toString();
		try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
			if (name.endsWith(".xml")) {
				return parse(in, units);
			}
			if (name.endsWith(".jar")) {
				ZipInputStream zip = new ZipInputStream(in);
				for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
					if (NAMES.contains(entry.getName().replaceAll("\\.xml$", ""))) {
						return parse(zip, units);
					}
				}
				throw new IOException("the jar has no metadata");
			}
			return parse(new XZInputStream(in), units);
		}
	}

	private static List<String> parse(InputStream in, List<P2Unit> units) throws XMLStreamException {
		XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
		factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
		XMLStreamReader xml = factory.createXMLStreamReader(in);
		List<String> children = new ArrayList<>();
		while (xml.hasNext()) {
			if (xml.next() == XMLStreamConstants.START_ELEMENT) {
				switch (xml.getLocalName()) {
					case "child" -> children.add(attribute(xml, "location", ""));
					case "unit" -> units.add(unit(xml));
					default -> {
						// the parents of these, and the properties of the site
					}
				}
			}
		}
		return children;
	}

	/** Reads to the end of the unit. */
	private static P2Unit unit(XMLStreamReader xml) throws XMLStreamException {
		String id = attribute(xml, "id", "");
		OsgiVersion version = version(attribute(xml, "version", ""));
		String filter = "";
		boolean bundle = false;
		List<Capability> provides = new ArrayList<>();
		List<Requirement> requires = new ArrayList<>();
		Deque<String> path = new ArrayDeque<>();
		for (int event = xml.next(); event != XMLStreamConstants.END_ELEMENT || !path.isEmpty(); event = xml.next()) {
			if (event == XMLStreamConstants.END_ELEMENT) {
				path.pop();
			} else if (event == XMLStreamConstants.START_ELEMENT) {
				String parent = path.isEmpty() ? "" : path.peek();
				String element = xml.getLocalName();
				if (element.equals("filter") && parent.isEmpty()) {
					filter = xml.getElementText();
				} else if (element.equals("required") && parent.equals("requires")) {
					Requirement required = required(xml);
					if (required != null) {
						requires.add(required);
					}
				} else {
					if (element.equals("provided") && parent.equals("provides")) {
						provides.add(new Capability(attribute(xml, "namespace", ""), attribute(xml, "name", ""),
								version(attribute(xml, "version", ""))));
					} else if (element.equals("artifact") && attribute(xml, "classifier", "").equals("osgi.bundle")) {
						bundle = true;
					}
					path.push(element);
				}
			}
		}
		return new P2Unit(id, version, filter, bundle, provides, requires);
	}

	/** Reads to the end of the requirement. Returns null if p2 does not add a unit for it. */
	private static Requirement required(XMLStreamReader xml) throws XMLStreamException {
		String namespace = attribute(xml, "namespace", "");
		VersionRange range = VersionRange.parse(attribute(xml, "range", "0.0.0"));
		Requirement required = new Requirement(namespace, attribute(xml, "name", ""), range == null ? P2Unit.EACH : range,
				attribute(xml, "optional", "false").equals("true") || attribute(xml, "min", "1").equals("0"));
		// Without a namespace, it is an expression. p2 writes those for units that must not be there.
		boolean ignored = namespace.isEmpty() || attribute(xml, "max", "1").equals("0")
				|| required.optional() && attribute(xml, "greedy", "true").equals("false");
		while (xml.next() != XMLStreamConstants.END_ELEMENT) {
			if (xml.getEventType() == XMLStreamConstants.START_ELEMENT) {
				String name = xml.getLocalName();
				String text = xml.getElementText();
				ignored |= name.equals("filter") && P2Unit.isForOtherSystem(text);
			}
		}
		return ignored ? null : required;
	}

	private static String attribute(XMLStreamReader xml, String name, String defaultValue) {
		String value = xml.getAttributeValue(null, name);
		return value == null ? defaultValue : value;
	}

	private static OsgiVersion version(String text) {
		OsgiVersion version = OsgiVersion.parse(text);
		return version == null ? OsgiVersion.parse("0.0.0") : version;
	}
}
