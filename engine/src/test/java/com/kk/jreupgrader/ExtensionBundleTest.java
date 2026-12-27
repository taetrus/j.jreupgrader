package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

import com.kk.pde2tycho.json.Json;

/** What the report says about the missing APIs that the extension bundle will give back. */
class ExtensionBundleTest extends ClassesFixture {

	static final String JAXB = ApiCheckTest.JAXB;
	static final String AUDIO = "package com.x; public class Sound { sun.audio.AudioPlayer player; }";
	static final String AUDIO_STUB = "package sun.audio; public class AudioPlayer { }";

	/** Each API in the findings with this id, and if the extension bundle gives it back. Null if the report does not say it. */
	Map<String, Object> givenBack(String id) throws IOException {
		Map<String, Object> answers = new TreeMap<>();
		Json.asList(json().get("findings")).stream().filter(f -> id.equals(Json.getString(f, "id")))
				.flatMap(f -> Json.asList(Json.get(f, "uses")).stream())
				.forEach(use -> answers.put(Json.getString(use, "name"), Json.get(use, "extensionBundleGivesBack")));
		return answers;
	}

	@Test
	void eachUseSaysIfTheExtensionBundleGivesTheApiBack() throws IOException {
		targetBundle("org.jaxb", "", List.of(), JAXB);
		targetBundle("org.audio", "", List.of(AUDIO_STUB), AUDIO);
		Path both = project("com.x.both", "Bundle-ClassPath: ., lib/old.jar\n", List.of(), JAXB);
		TestClasses.jar(both.resolve("lib/old.jar"),
				TestClasses.compile(tmp.resolve("old"), "8", List.of(AUDIO_STUB), AUDIO));
		check();

		assertEquals(3, findings("api-gone", "blocks").size());
		assertEquals(Map.of("javax.xml.bind.{JAXBContext, Unmarshaller}", true, "sun.audio.AudioPlayer", false),
				givenBack("api-gone"));
		assertHas(text(), " - `javax.xml.bind.{JAXBContext, Unmarshaller}` in `com.x.Reader` (extension bundle: yes)\n"
				+ " - `sun.audio.AudioPlayer` in `com.x.Sound (lib/old.jar)` (extension bundle: no)\n");
	}

	/** Tests in Equinox showed this: the extension bundle exports no versions, so an import can refuse its packages. */
	@Test
	void anImportThatNeedsAVersionDoesNotGetThePackage() throws IOException {
		project("com.x.app", "Import-Package: javax.xml.bind, javax.activation;version=\"0.0.0\", javax.jws;version=\"[0,3)\","
				+ " javax.xml.ws;version=\"2.2\", javax.xml.soap;javax.rmi;version=\"[1.3,2)\", sun.audio\n", List.of(),
				ApiCheckTest.CLEAN);
		check();

		assertEquals(Map.of("javax.xml.bind", true, "javax.activation", true, "javax.jws", true, "javax.xml.ws", false,
				"javax.xml.soap", false, "javax.rmi", false, "sun.audio", false), givenBack("import-gone"));
		assertHas(text(), "\n - `javax.xml.bind` (extension bundle: yes)\n");
		assertHas(text(), "\n - `javax.xml.ws` (extension bundle: no)\n");
	}

	/** Equinox does not start a bundle without a mandatory import. For the other imports, it finds the class without them. */
	@Test
	void onlyAMandatoryImportDecidesAboutTheClassesOfABundle() throws IOException {
		String version = "javax.xml.bind;version=\"2.2\"";
		Map<String, Boolean> imports = Map.of("Import-Package: " + version, false, "Import-Package: " + version
				+ ";resolution:=optional", true, "DynamicImport-Package: " + version, true, "Import-Package: org.x", true);
		for (Map.Entry<String, Boolean> header : imports.entrySet()) {
			targetBundle("org.jaxb", header.getKey() + "\n", List.of(), JAXB);
			check();
			assertEquals(Map.of("javax.xml.bind.{JAXBContext, Unmarshaller}", header.getValue()), givenBack("api-gone"),
					header.getKey());
		}
	}

	/** Equinox does not start the host, and then the fragment has no class loader. The host does not need the fragment. */
	@Test
	void anImportOfTheHostAlsoDecidesAboutItsFragments() throws IOException {
		String version = "Import-Package: javax.xml.bind;version=\"2.2\"\n";
		targetBundle("org.host", version, List.of(), ApiCheckTest.CLEAN);
		targetBundle("org.fragment", "Fragment-Host: org.host\n", List.of(), JAXB);
		targetBundle("org.other", "", List.of(), "package com.x; public class Other { javax.jws.WebService service; }");
		targetBundle("org.other.fragment", "Fragment-Host: org.other\n" + version.replace("xml.bind", "jws"), List.of(),
				ApiCheckTest.CLEAN);
		check();

		assertEquals(Map.of("javax.xml.bind.{JAXBContext, Unmarshaller}", false, "javax.jws.WebService", true),
				givenBack("api-gone"));
		assertEquals(Map.of("javax.xml.bind", false, "javax.jws", false), givenBack("import-gone"));
	}

	/**
	 * The list of missing APIs comes from the Java 8 runtime. All of its javax and org.omg packages are Java EE or CORBA, but
	 * one: the last one is a part of JMX.
	 */
	@Test
	void theExtensionBundleGivesBackAllJavaEeAndCorbaPackagesOfJava8() throws IOException {
		List<String> gone;
		try (BufferedReader list = new BufferedReader(new InputStreamReader(
				Main.class.getResourceAsStream("check/java-21-apis.txt"), StandardCharsets.UTF_8))) {
			gone = list.lines().filter(line -> line.startsWith("gone-package ")).map(line -> line.split(" ")[1].replace('/', '.'))
					.toList();
		}
		project("com.x.app", "Import-Package: " + String.join(",", gone) + "\n", List.of(), ApiCheckTest.CLEAN);
		check();

		Map<String, Object> expected = new TreeMap<>();
		gone.forEach(name -> expected.put(name, name.matches("(javax|org\\.omg)\\..*")
				&& !name.equals("org.omg.stub.javax.management.remote.rmi")));
		assertEquals(51, expected.values().stream().filter(Boolean.TRUE::equals).count());
		assertEquals(expected, givenBack("import-gone"));
	}

	/** The bundles that the ticket asks for: only JAXB, only sun.audio, and both. */
	@Test
	void theSummaryCountsTheBundlesThatStillHaveAProblem() throws IOException {
		targetBundle("org.apache.jaxb", "", List.of(), JAXB);
		targetBundle("org.apache.audio", "", List.of(AUDIO_STUB), AUDIO);
		targetBundle("org.apache.both", "Import-Package: sun.applet, javax.jws\n", List.of(AUDIO_STUB), JAXB, AUDIO);
		targetBundle("com.y.zqversionqz", "Import-Package: javax.xml.ws;version=\"2.2\"\n", List.of(), ApiCheckTest.CLEAN);
		targetBundle("org.apache.unused", "", List.of(AUDIO_STUB), JAXB, AUDIO);
		targetBundle("org.apache.prepared", "", List.of(AUDIO_STUB), "package com.x; public class Prepared { Object find() {"
				+ " try { return sun.audio.AudioPlayer.class; } catch (NoClassDefFoundError e) { return null; } } }");
		targetBundle("org.apache.annotation", "Export-Package: javax.annotation\n", List.of(), ApiCheckTest.POST_CONSTRUCT);
		targetBundle("org.apache.nothing", "", List.of(), ApiCheckTest.ANNOTATED);
		project("com.x.jaxb", "", List.of(), JAXB);
		project("com.x.nothing", "", List.of(), ApiCheckTest.ANNOTATED);
		Path both = project("com.x.both", "Bundle-ClassPath: ., lib/old.jar\n", List.of(), JAXB);
		TestClasses.jar(both.resolve("lib/old.jar"),
				TestClasses.compile(tmp.resolve("old"), "8", List.of(AUDIO_STUB), AUDIO));
		ws.launch("App", launch(CheckTest.OSGI, TargetBundlesInUseTest.bundles("selected_target_bundles", "org.eclipse.osgi",
				"org.apache.jaxb", "org.apache.audio", "org.apache.both", "com.y.zqversionqz", "org.apache.prepared",
				"org.apache.annotation", "org.apache.nothing")));
		check();

		assertHas(summary(), """

				Missing APIs and the extension bundle

				  The extension bundle does not exist yet, so this is an estimate. It is not sufficient for a bundle
				  that misses other APIs, or that has a mandatory import with a version higher than 0.0.0.

				  Target bundles in use that miss an API: 5
				    The extension bundle is sufficient: 2
				    The extension bundle is not sufficient: 3
				  Bundles of the application that miss an API: 3
				    The extension bundle is sufficient: 2
				    The extension bundle is not sufficient: 1

				  APIs that the extension bundle does not give back:
				    In 1 bundle of the application:
				      sun.audio (1 use): AudioPlayer
				    In 3 target bundles (org.apache.both 1.0.0, org.apache.audio 1.0.0, 1 other bundle):
				      sun.audio (2 uses): AudioPlayer
				      javax.xml.ws (1 use)
				      sun.applet (1 use)

				Problems in target bundles that are not in use (1)
				""");
		assertEquals(List.of(), Markers.linesWithMarkers(summary()));
	}

	@Test
	void theReportSaysThatThisIsAnEstimate() throws IOException {
		targetBundle("org.jaxb", "", List.of(), JAXB);
		targetBundle("org.audio", "", List.of(AUDIO_STUB), AUDIO);
		project("com.x.app", "", List.of(), JAXB);
		check();

		String section = text().split("\n## Missing APIs and the extension bundle\n")[1].split("\n## Findings\n")[0];
		assertHas(section, "The extension bundle does not exist yet, so this is an estimate.");
		assertHas(section, """
				| Bundles that miss an API | Extension bundle is sufficient | Extension bundle is not sufficient |
				""");
		assertHas(section, "\n| Target bundles in use | 1 | 1 |\n| Bundles of the application | 1 | 0 |\n");
		assertHas(Json.getString(json(), "extensionBundle"), "The extension bundle does not exist yet, so this is an estimate.");
	}

	/** Such a bundle needs no import for the extension bundle. If another bundle provides the API, it is not missing. */
	@Test
	void theOtherFindingsAboutMissingApisSayItToo() throws IOException {
		targetBundle("jakarta.annotation-api", "Export-Package: javax.annotation, sun.audio\n", List.of(),
				ApiCheckTest.POST_CONSTRUCT, AUDIO_STUB);
		targetBundle("org.nothing", "", List.of(AUDIO_STUB), ApiCheckTest.ANNOTATED, AUDIO);
		targetBundle("org.imports", "Import-Package: javax.annotation\n", List.of(), ApiCheckTest.ANNOTATED);
		targetBundle("org.prepared", "", List.of(), "package com.x; public class Prepared { Object find() { try {"
				+ " return javax.xml.bind.JAXBContext.class; } catch (NoClassDefFoundError e) { return null; } } }");
		check();

		assertEquals(Map.of("javax.annotation.PostConstruct", true, "sun.audio.AudioPlayer", false),
				givenBack("api-not-imported"));
		assertEquals(Map.of("javax.xml.bind.JAXBContext", true), givenBack("api-gone-handled"));
		assertHas(text(), "\n - `javax.annotation.PostConstruct` in `com.x.Service`\n");
	}
}
