package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.scan.TestJars;
import com.kk.pde2tycho.scan.TestWorkspace;

/** Which target bundles are in use, and what the reports say about the others. */
class TargetBundlesInUseTest extends ClassesFixture {

	/** A list of bundles in a launch configuration. An entry is for example "org.lib*1.0.0@default:true". */
	static String bundles(String key, String... entries) {
		return Stream.of(entries).map(entry -> "<setEntry value=\"" + entry + "\"/>")
				.collect(Collectors.joining("", "<setAttribute key=\"" + key + "\">", "</setAttribute>"));
	}

	/** An OSGi Framework launch with these target bundles. */
	void launchWith(String... targetBundles) throws IOException {
		ws.launch("App", launch(CheckTest.OSGI, bundles("selected_target_bundles", targetBundles)));
	}

	/** The names of the target bundles that the JSON file has as in use, or as not in use. */
	List<String> targetBundles(boolean inUse) throws IOException {
		return Json.asList(json().get("targetBundles")).stream().filter(b -> Json.get(b, "inUse").equals(inUse))
				.map(b -> Json.getString(b, "name") + " " + Json.getString(b, "version")).sorted().toList();
	}

	/** The texts of the findings with this id about target bundles that are in use, or that are not in use. */
	List<String> findings(String id, boolean inUse) throws IOException {
		return Json.asList(json().get("findings")).stream()
				.filter(f -> id.equals(Json.getString(f, "id")) && Json.get(f, "inUse").equals(inUse))
				.map(f -> Json.getString(f, "text")).toList();
	}

	@Test
	void onlyATargetBundleInUseBlocksTheUpgrade() throws IOException {
		targetBundle("org.used", "", List.of(), ApiCheckTest.JAXB);
		targetBundle("org.unused", "", List.of(), ApiCheckTest.JAXB);
		launchWith("org.eclipse.osgi@-1:true", "org.used@default:default");
		check();

		assertEquals(List.of("org.eclipse.osgi 3.13.0", "org.used 1.0.0"), targetBundles(true));
		assertEquals(List.of("org.unused 1.0.0"), targetBundles(false));
		assertEquals(1, findings("api-gone", true).size());
		assertHas(findings("api-gone", true).get(0), "Target bundle `org.used` 1.0.0 uses APIs");
		assertEquals(1, findings("api-gone", false).size());
		assertHas(findings("api-gone", false).get(0), "Target bundle `org.unused` 1.0.0 uses APIs");
		assertHas(out.toString(), " Findings: 1 block(s) the upgrade, 0 need(s) a change, ");
	}

	void targetBundles(String bsn, String... versions) throws IOException {
		for (String version : versions) {
			TestJars.bundle(lib.resolve(bsn + "_" + version + ".jar"), bsn, version);
		}
	}

	/** Eclipse writes the version only if the target platform has more than one version of the bundle. */
	@Test
	void onlyTheNamedVersionOfABundleIsInUse() throws IOException {
		targetBundles("org.named", "1.0.0", "1.0.0.v2", "1.1", "2.0.0");
		targetBundles("org.all", "1.0.0", "2.0.0");
		launchWith("org.eclipse.osgi", "org.named*1.0.0.v2@default:default", "org.named*1.1.0", "org.all@2:true");
		check();

		assertEquals(List.of("org.all 1.0.0", "org.all 2.0.0", "org.eclipse.osgi 3.13.0", "org.named 1.0.0.v2",
				"org.named 1.1"), targetBundles(true));
		assertEquals(List.of("org.named 1.0.0", "org.named 2.0.0"), targetBundles(false));
	}

	/** Eclipse then uses another version if it is the only one. */
	@Test
	void ifTheNamedVersionIsNotInTheTargetPlatformEachVersionIsInUse() throws IOException {
		targetBundles("org.lib", "1.0.0", "2.0.0");
		targetBundles("org.unused", "1.0.0");
		launchWith("org.eclipse.osgi*3.12.0", "org.lib*1.5.0", "org.gone*1.0.0");
		check();

		assertEquals(List.of("org.eclipse.osgi 3.13.0", "org.lib 1.0.0", "org.lib 2.0.0"), targetBundles(true));
		assertEquals(List.of("org.unused 1.0.0"), targetBundles(false));
	}

	static String attribute(String key, boolean value) {
		return "<booleanAttribute key=\"" + key + "\" value=\"" + value + "\"/>";
	}

	/** Expects that all target bundles are in use, and one finding for each of these texts. */
	void assertAllInUse(String... reasons) throws IOException {
		check();
		assertEquals(List.of(), targetBundles(false));
		List<String> found = findings("bundles-in-use-not-known", "information");
		assertEquals(reasons.length, found.size(), found.toString());
		for (int i = 0; i < reasons.length; i++) {
			assertHas(found.get(i), reasons[i] + " So all target bundles are in use.");
		}
	}

	/** Expects that a launch with a list of bundles and this attribute makes all target bundles in use. */
	void assertNotKnown(String type, String attributes, String reason) throws IOException {
		String list = bundles("selected_target_bundles", "org.eclipse.osgi@default:default");
		ws.launch("App", launch(type, attributes + list));
		assertAllInUse("The check does not know which target bundles `" + ws.plugins().resolve("org.eclipse.debug.core/.launches/App.launch") + "` contains, because " + reason + ".");
	}

	@Test
	void allTargetBundlesAreInUseIfALaunchDoesNotNameItsBundles() throws IOException {
		targetBundle("org.lib", "", List.of(), ApiCheckTest.CLEAN);
		String selected = attribute("default", false);

		// Without the attribute, Eclipse uses the value true.
		assertNotKnown(CheckTest.ECLIPSE, "", "it selects all bundles");
		assertNotKnown(CheckTest.ECLIPSE, attribute("default", true), "it selects all bundles");
		String required = "it lets Eclipse add the required bundles at the start";
		assertNotKnown(CheckTest.ECLIPSE, selected + attribute("automaticIncludeRequirements", true), required);
		assertNotKnown(CheckTest.OSGI, attribute("automaticIncludeRequirements", true), required);
		assertNotKnown(CheckTest.ECLIPSE, selected + attribute("useCustomFeatures", true), "it selects features and not bundles");
		assertNotKnown(CheckTest.ECLIPSE, selected + attribute("useDefaultConfig", false), "it has its own `config.ini` file");

		// These launches have a list that is complete. Eclipse ignores "default" for an OSGi Framework launch.
		String list = bundles("selected_target_bundles", "org.eclipse.osgi");
		for (String launch : List.of(launch(CheckTest.OSGI, attribute("default", true) + list),
				launch(CheckTest.ECLIPSE, selected + attribute("automaticIncludeRequirements", false) + list))) {
			ws.launch("App", launch);
			check();
			assertEquals(List.of("org.lib 1.0.0"), targetBundles(false));
			assertEquals(List.of(), findings("bundles-in-use-not-known", "information"));
		}
	}

	@Test
	void allTargetBundlesAreInUseIfAWayToStartHasNoList() throws IOException {
		targetBundle("org.lib", "", List.of(), ApiCheckTest.CLEAN);
		launchWith("org.eclipse.osgi");
		Path app = project("com.x.app", "", List.of(), ApiCheckTest.CLEAN);
		TestWorkspace.write(app.resolve("a.product"), "<product/>");
		TestWorkspace.write(app.resolve("b.launch"), launch(CheckTest.OSGI, ""));
		TestWorkspace.write(app.resolve("c.launch"), launch("org.eclipse.jdt.launching.localJavaApplication", ""));

		assertAllInUse("`" + app.resolve("a.product") + "` contains, because the check does not read the bundles of a product file yet.",
				"`" + app.resolve("b.launch") + "` contains, because it has no list of bundles.",
				"`" + app.resolve("c.launch") + "` contains, because it has no list of bundles.");
	}

	@Test
	void allTargetBundlesAreInUseIfTheCheckFindsNoWayToStart() throws IOException {
		targetBundle("org.lib", "", List.of(), ApiCheckTest.CLEAN);
		ws.launch("Tests", launch("org.eclipse.pde.ui.JunitLaunchConfig", bundles("selected_target_bundles", "org.eclipse.osgi")));
		assertAllInUse("The check found no way to start the application.");
	}

	/** The file can be a way to start that contains any bundle. */
	@Test
	void allTargetBundlesAreInUseIfAStartFileIsDamaged() throws IOException {
		targetBundle("org.lib", "", List.of(), ApiCheckTest.CLEAN);
		launchWith("org.eclipse.osgi");
		ws.launch("Bad", "not XML");
		assertAllInUse("The check did not read a start file, which can contain any target bundle.");
		assertHas(findings("bundles-in-use-not-known", "information").get(0),
				" Launch " + ws.plugins().resolve("org.eclipse.debug.core/.launches/Bad.launch") + " skipped: ");
	}

	static String text(String key, String value) {
		return "<stringAttribute key=\"" + key + "\" value=\"" + value + "\"/>";
	}

	/** Old versions of Eclipse wrote each list as one text. The name of the attribute depends on the type of the launch. */
	@Test
	void theListsOfOldEclipseVersionsAreRead() throws IOException {
		targetBundles("org.one", "1.0.0", "2.0.0");
		targetBundles("org.two", "1.0.0");
		targetBundles("org.unused", "1.0.0");
		String list = "org.one*2.0.0@default:default,org.two@4:true,org.eclipse.osgi@-1:true";
		for (String launch : List.of(launch(CheckTest.OSGI, text("target_bundles", list) + text("workspace_bundles", "com.x.app")),
				launch(CheckTest.ECLIPSE, attribute("default", false) + text("pde.version", "3.3")
						+ text("selected_target_plugins", list)))) {
			ws.launch("App", launch);
			check();
			assertEquals(List.of("org.eclipse.osgi 3.13.0", "org.one 2.0.0", "org.two 1.0.0"), targetBundles(true));
			assertEquals(List.of("org.one 1.0.0", "org.unused 1.0.0"), targetBundles(false));
		}
	}

	/** Eclipse adds Equinox to a launch that does not select it, and always starts Java with the launcher of Equinox. */
	@Test
	void theBundlesThatEachLaunchNeedsAreInUse() throws IOException {
		equinox("3.12.0", "3.13.0");
		targetBundles("org.eclipse.equinox.launcher", "1.5.0");
		targetBundles("org.lib", "1.0.0");
		launchWith("org.lib@default:default");
		check();
		assertEquals(List.of(), targetBundles(false));

		launchWith("org.eclipse.osgi*3.13.0");
		check();
		assertEquals(List.of("org.eclipse.osgi 3.12.0", "org.lib 1.0.0"), targetBundles(false));
	}

	/** Eclipse adds these bundles to a launch from an old version of Eclipse. */
	@Test
	void theBundlesThatEclipseAddsToAnOldLaunchAreInUse() throws IOException {
		targetBundles("org.eclipse.equinox.app", "1.3.0");
		targetBundles("org.eclipse.equinox.registry", "3.5.0");
		String list = attribute("default", false) + bundles("selected_target_bundles", "org.eclipse.osgi");
		ws.launch("App", launch(CheckTest.ECLIPSE, list + text("pde.version", "3.3")));
		check();
		assertEquals(List.of("org.eclipse.equinox.app 1.3.0", "org.eclipse.equinox.registry 3.5.0"), targetBundles(false));

		ws.launch("App", launch(CheckTest.ECLIPSE, list));
		check();
		assertEquals(List.of(), targetBundles(false));
	}

	/** The target platform can have an exported copy of a bundle of the application. */
	@Test
	void aWorkspaceBundleOfALaunchIsNotTheCopyInTheTargetPlatform() throws IOException {
		project("com.x.app", "", List.of(), ApiCheckTest.CLEAN);
		targetBundles("com.x.app", "1.0.0");
		targetBundles("com.x.closed", "1.0.0");
		ws.launch("App", launch(CheckTest.OSGI, bundles("selected_target_bundles", "org.eclipse.osgi")
				+ bundles("selected_workspace_bundles", "com.x.app@default:default", "com.x.closed@default:default")));
		check();

		assertEquals(List.of("com.x.app 1.0.0"), targetBundles(false));
		// The workspace has no such project, so it can only come from the target platform.
		assertEquals(List.of("com.x.closed 1.0.0", "org.eclipse.osgi 3.13.0"), targetBundles(true));
	}

	@Test
	void aLaunchWithOnlyWorkspaceBundlesHasAList() throws IOException {
		targetBundles("org.unused", "1.0.0");
		ws.launch("App", launch(CheckTest.OSGI, bundles("selected_workspace_bundles", "com.x.app")));
		check();
		assertEquals(List.of("org.unused 1.0.0"), targetBundles(false));
	}

	String group(boolean... enabled) {
		StringBuilder members = new StringBuilder();
		for (int i = 0; i < enabled.length; i++) {
			String prefix = "org.eclipse.debug.core.launchGroup." + i + ".";
			members.append(text(prefix + "name", "Member" + i)).append(attribute(prefix + "enabled", enabled[i]));
		}
		return launch("org.eclipse.debug.core.groups.GroupLaunchConfigurationType", members.toString());
	}

	/** A launch configuration in the group is itself a way to start, so the check reads its list there. */
	@Test
	void aLaunchGroupContainsWhatItsLaunchConfigurationsContain() throws IOException {
		targetBundles("org.one", "1.0.0");
		targetBundles("org.unused", "1.0.0");
		ws.launch("Member0", launch(CheckTest.OSGI, bundles("selected_target_bundles", "org.eclipse.osgi")));
		ws.launch("Member1", launch(CheckTest.OSGI, bundles("selected_target_bundles", "org.one")));
		ws.launch("Group", group(true, true, false));
		check();
		assertEquals(List.of("org.unused 1.0.0"), targetBundles(false));
	}

	/** The check does not read the bundles of such a launch configuration, for example of a test. */
	@Test
	void aLaunchGroupCanStartALaunchConfigurationThatTheCheckDoesNotRead() throws IOException {
		targetBundles("org.unused", "1.0.0");
		ws.launch("Member0", launch(CheckTest.OSGI, bundles("selected_target_bundles", "org.eclipse.osgi")));
		String reason = "Group.launch` contains, because it starts the launch configuration `Member1`, which is not one of the"
				+ " ways to start in this report.";
		ws.launch("Group", group(true, true));
		assertAllInUse(reason);

		ws.launch("Member1", launch("org.eclipse.pde.ui.JunitLaunchConfig", bundles("selected_target_bundles", "org.unused")));
		assertAllInUse(reason);
	}

	@Test
	void anEmptyLaunchGroupStartsNothing() throws IOException {
		ws.launch("Group", launch("org.eclipse.debug.core.groups.GroupLaunchConfigurationType", ""));
		assertAllInUse("The check found no way to start the application.");
	}

	static final String ANNOTATION = "package javax.annotation; public @interface PostConstruct { }";
	static final String USES_ANNOTATION = "package com.x; public class Service { @javax.annotation.PostConstruct void init() { } }";

	/** On Java 21, only a bundle that starts with the application can give it a package. */
	@Test
	void onlyATargetBundleInUseProvidesAMissingApi() throws IOException {
		targetBundle("org.api", "Export-Package: javax.annotation\n", List.of(), ANNOTATION);
		project("com.x.imports", "Import-Package: javax.annotation\n", List.of(ANNOTATION), USES_ANNOTATION);
		project("com.x.requires", "Require-Bundle: org.api\n", List.of(ANNOTATION), USES_ANNOTATION);
		project("com.x.nothing", "", List.of(ANNOTATION), USES_ANNOTATION);
		launchWith("org.eclipse.osgi", "org.api");
		check();
		assertEquals(2, findings("api-provided", "information").size());
		assertEquals(1, findings("api-not-imported", "needs-change").size());
		assertEquals(List.of(), findings("api-gone", "blocks"));

		launchWith("org.eclipse.osgi");
		check();
		assertEquals(List.of(), findings("api-provided", "information"));
		assertEquals(List.of(), findings("api-not-imported", "needs-change"));
		assertEquals(3, findings("api-gone", true).size());
		assertHas(findings("api-gone", true).get(0), "Bundle `com.x.imports` 1.0.0 uses APIs that Java 21 does not have. No"
				+ " bundle in use that the check can read provides them. Target bundles that are not in use provide some of them:"
				+ " `org.api`. File: ");
	}

	@Test
	void anImportFromATargetBundleThatIsNotInUseBlocksTheUpgrade() throws IOException {
		targetBundle("org.api", "Export-Package: javax.annotation, javax.xml.ws\n", List.of(), ANNOTATION);
		project("com.x.app", "Import-Package: javax.annotation, javax.jws\n", List.of(), ApiCheckTest.CLEAN);
		launchWith("org.eclipse.osgi", "org.api");
		check();
		assertHas(findings("import-gone", true).get(0), " no bundle that the check can read exports them: `javax.jws`. Equinox");

		launchWith("org.eclipse.osgi");
		check();
		assertEquals(1, findings("import-gone", true).size());
		assertHas(findings("import-gone", true).get(0), " no bundle in use that the check can read exports them:"
				+ " `javax.annotation`, `javax.jws`. Equinox does not start the bundle. Target bundles that are not in use export"
				+ " some of them: `org.api`. File: ");
	}

	/** Equinox adds the classes of a fragment to its host only if the fragment starts too. */
	@Test
	void aFragmentOrAReexportThatIsNotInUseDoesNotHelp() throws IOException {
		targetBundle("org.host", "", List.of(ANNOTATION), USES_ANNOTATION);
		targetBundle("org.fragment", "Fragment-Host: org.host\n", List.of(), ANNOTATION);
		targetBundle("org.api", "Export-Package: javax.xml.bind\n", List.of(),
				"package javax.xml.bind; public class JAXBContext { }");
		targetBundle("org.reexports", "Require-Bundle: org.api;visibility:=reexport\n", List.of(), ApiCheckTest.CLEAN);
		targetBundle("org.requires", "Require-Bundle: org.reexports\n", List.of(),
				"package com.x; class Uses { Object context = javax.xml.bind.JAXBContext.class; }");
		launchWith("org.eclipse.osgi", "org.host", "org.fragment", "org.api", "org.reexports", "org.requires");
		check();
		assertEquals(List.of(), findings("api-gone", "blocks"));
		assertEquals(1, findings("api-provided", true).size());

		launchWith("org.eclipse.osgi", "org.host", "org.api", "org.requires");
		check();
		assertEquals(1, findings("api-gone", true).size());
		assertHas(findings("api-gone", true).get(0), "`org.host`");
		assertEquals(1, findings("api-not-imported", true).size());
		assertHas(findings("api-not-imported", true).get(0), "`org.requires`");
	}

	/** One text for a finding about bundles in use, and one for a finding about the others. */
	void assertSeparate(String id, String inUse, String notInUse) throws IOException {
		assertEquals(1, findings(id, true).size(), json().toString());
		assertHas(findings(id, true).get(0), inUse);
		assertEquals(1, findings(id, false).size(), json().toString());
		assertHas(findings(id, false).get(0), notInUse);
	}

	@Test
	void theCallsInTargetBundlesThatAreNotInUseAreCountedSeparately() throws IOException {
		String locale = "package com.x; class Text { String text(int number) { return String.format(\"%d\", number); } }";
		targetBundle("org.used", "", List.of(), BehaviourCheckTest.TWO_CALLS, locale);
		targetBundle("org.unused", "", List.of(), BehaviourCheckTest.TWO_CALLS, locale);
		launchWith("org.eclipse.osgi", "org.used");
		check();

		assertSeparate("default-charset", "The number of calls: `org.used` (2).", "The number of calls: `org.unused` (2).");
		assertSeparate("locale-data", "The number of calls: `org.used` (1).", "The number of calls: `org.unused` (1).");
		assertHas(findings("default-charset", false).get(0), "Target bundles that are not in use have calls that use the");
	}

	@Test
	void theFindingsThatListBundlesAreSeparate() throws IOException {
		for (String bsn : List.of("org.used", "org.unused")) {
			targetBundle(bsn, "", List.of(), "package com.x; class Uses { SecurityManager manager; }");
			targetBundles(bsn + ".empty", "1.0.0");
			Path damaged = TestClasses.compile(tmp.resolve("damaged-" + bsn), ApiCheckTest.CLEAN);
			TestWorkspace.write(damaged.resolve("META-INF/MANIFEST.MF"), manifest(bsn + ".damaged", ""));
			TestWorkspace.write(damaged.resolve("Damaged.class"), "not a class");
			TestClasses.jar(lib.resolve(bsn + ".damaged.jar"), damaged);
		}
		launchWith("org.eclipse.osgi", "org.used", "org.used.empty", "org.used.damaged");
		check();

		assertSeparate("security-manager-used", "1 bundle uses `SecurityManager`", "1 bundle uses `SecurityManager`");
		assertEquals(List.of("org.used", "org.unused"), listed("security-manager-used"));
		assertSeparate("no-classes", "2 bundles have no compiled classes, so the check cannot search there:"
				+ " `org.eclipse.osgi`, `org.used.empty`.", "1 bundle has no compiled classes, so the check cannot search there:"
						+ " `org.unused.empty`.");
		assertSeparate("unreadable-classes", "Target bundle `org.used.damaged`", "Target bundle `org.unused.damaged`");
	}

	@Test
	void anEquinoxThatIsNotInUseDoesNotAffectTheUpgrade() throws IOException {
		equinox("3.10.102", "3.13.0", "3.23.0");
		targetBundles("org.eclipse.osgi", "private");
		String sets = "package com.x; class Main { void start() { System.setSecurityManager(null); } }";
		targetBundle("org.sets", "", List.of(), sets);
		launchWith("org.eclipse.osgi*3.23.0");
		check();

		assertEquals(List.of("3.23.0"), json().get("equinoxVersions"));
		for (String id : List.of("equinox-too-old", "equinox-several-versions", "equinox-version-unreadable",
				"equinox-too-old-for-security-manager", "security-manager-set")) {
			assertEquals(List.of(), findings(id, true));
		}
		assertHas(findings("equinox-too-old", false).get(0), "Equinox 3.10.102 is too old");
		assertHas(findings("equinox-version-unreadable", false).get(0), ": private File: ");
		assertHas(findings("security-manager-set", false).get(0), "`org.sets`");

		// The bundle is now in use, but the Equinox that is too old for its option is not.
		launchWith("org.eclipse.osgi*3.23.0", "org.sets");
		check();
		assertEquals(1, findings("security-manager-set", true).size());
		assertEquals(List.of(), findings("equinox-too-old-for-security-manager", "needs-change"));

		launchWith("org.eclipse.osgi*3.13.0");
		check();
		assertEquals(List.of(), findings("equinox-too-old-for-security-manager", "needs-change"));
	}

	@Test
	void missingTargetBundlesThatAreNotInUseAreSeparate() throws IOException {
		Path site = tmp.resolve("site");
		TestWorkspace.write(site.resolve("content.xml"), P2TargetPlatformTest.metadata(
				P2TargetPlatformTest.p2Bundle("org.used", "1.0.0", "javax.annotation"),
				P2TargetPlatformTest.p2Bundle("org.unused", "1.0.0", "javax.jws")));
		targetPlatform("<location path=\"${project_loc:/com.x.target}/lib\" type=\"Directory\"/>"
				+ P2TargetPlatformTest.p2Location(site.toUri().toString(), "org.used", "1.0.0")
				+ P2TargetPlatformTest.p2Location(site.toUri().toString(), "org.unused", "1.0.0")
				+ TargetFixture.mavenLocation("none", TargetFixture.dependency("com.y", "artifact", "1.0.0", "")));
		project("com.x.app", "Import-Package: javax.annotation, javax.jws\n", List.of(ANNOTATION), USES_ANNOTATION);
		launchWith("org.eclipse.osgi", "org.used");
		check();

		// The name of a bundle can be different from the name of its Maven artifact, so the check does not know if it is in use.
		assertSeparate("target-bundles-missing", "2 target bundles are not on this computer",
				"1 target bundle that is not in use is not on this computer");
		assertEquals(List.of("com.y:artifact:1.0.0", "org.used 1.0.0", "org.unused 1.0.0"), listed("target-bundles-missing"));
		assertEquals(1, findings("api-provided", true).size());
		assertHas(findings("import-gone", true).get(0), "exports them: `javax.jws`. Equinox does not start the bundle. Target"
				+ " bundles that are not in use export some of them: `org.unused`.");

		launchWith("org.eclipse.osgi");
		check();
		assertHas(findings("api-gone", true).get(0), "Target bundles that are not in use provide some of them: `org.used`.");
	}

	/** Only the jar has the name of the bundle, so the artifact does not show which bundle a launch configuration names. */
	@Test
	void aMissingMavenArtifactIsAlwaysInUse() throws IOException {
		targetPlatform("<location path=\"${project_loc:/com.x.target}/lib\" type=\"Directory\"/>"
				+ TargetFixture.mavenLocation("none", TargetFixture.dependency("com.y", "org.eclipse.osgi", "3.10.0", ""),
						TargetFixture.dependency("com.y", "org.lib", "2.0.0", "")));
		targetBundles("org.lib", "1.0.0");
		launchWith("org.eclipse.osgi*3.13.0", "org.lib*2.0.0");
		check();

		assertEquals(List.of("3.10.0", "3.13.0"), json().get("equinoxVersions"));
		assertEquals(1, findings("equinox-too-old", true).size());
		assertEquals(List.of(), findings("equinox-too-old", false));
		assertEquals(List.of(), targetBundles(false));
	}

	@Test
	void theProblemsInTargetBundlesThatAreNotInUseHaveTheirOwnSection() throws IOException {
		targetBundle("org.used", "", List.of(), ApiCheckTest.JAXB);
		targetBundle("org.unused", "", List.of(ApiCheckTest.BASE64_STUB), ApiCheckTest.BASE64, BehaviourCheckTest.TWO_CALLS);
		launchWith("org.eclipse.osgi", "org.used");
		check();

		String title = "\n## Problems in target bundles that are not in use (2)\n";
		assertHas(text(), title);
		String findings = text().substring(text().indexOf("\n## Findings\n"), text().indexOf(title));
		String section = text().substring(text().indexOf(title), text().indexOf("\n## Bundles ("));
		assertHas(findings, "\n### Blocks the upgrade (1)\n\n- Target bundle `org.used` 1.0.0 uses APIs");
		assertHas(findings, "\n### For information (1)\n\n- 1 bundle has no compiled classes");
		assertFalse(findings.contains("org.unused"), findings);
		assertHas(section, "Target bundles in use: 2. Not in use: 1.");
		assertHas(section, "\n- Target bundle `org.unused` 1.0.0 uses APIs that Java 21 does not have.");
		assertHas(section, "\n - `sun.misc.BASE64Encoder` in `com.x.Codec`\n");
		assertHas(section, "\n- Target bundles that are not in use have calls that use the default charset.");
	}

	@Test
	void theSectionIsAlsoThereWithoutAProblem() throws IOException {
		launchWith("org.eclipse.osgi");
		check();
		assertHas(text(), "\n## Problems in target bundles that are not in use (0)\n\nNone. Target bundles in use: 1. Not in use: 0.\n");
		assertHas(text(), "\n- Target bundles that the application installs while it runs, or that");
	}

	/** Equinox then does not use the list that Eclipse writes for the launch. */
	@Test
	void argumentsCanReplaceTheListOfBundles() throws IOException {
		String program = "org.eclipse.jdt.launching.PROGRAM_ARGUMENTS";
		String vm = "org.eclipse.jdt.launching.VM_ARGUMENTS";
		String reason = "its arguments can replace the list of bundles";
		assertNotKnown(CheckTest.OSGI, text(program, "-console -configuration /opt/conf"), reason);
		assertNotKnown(CheckTest.OSGI, text(vm, "-Xmx1g -Dosgi.bundles=org.lib@start"), reason);

		ws.launch("App", launch(CheckTest.OSGI, bundles("selected_target_bundles", "org.eclipse.osgi")
				+ text(program, "-console -configurationFile=a -os ${target.os}") + text(vm, "-Dosgi.noShutdown=true")));
		targetBundles("org.unused", "1.0.0");
		check();
		assertHas(targetBundles(false).toString(), "org.unused 1.0.0");
	}

	/** Eclipse makes a bundle from a jar without a manifest. The target file can give the bundle a name. */
	@Test
	void aWrappedJarWithItsOwnNameIsAlwaysInUse() throws IOException {
		Path jar = tmp.resolve("home/.m2/repository/com/y/plain/1.0.0/plain-1.0.0.jar");
		TestClasses.jar(jar, TestClasses.compile(tmp.resolve("plain"), ApiCheckTest.CLEAN));
		TestWorkspace.write(jar.resolveSibling("plain-1.0.0.pom"), "<project><modelVersion>4.0.0</modelVersion><groupId>com.y"
				+ "</groupId><artifactId>plain</artifactId><version>1.0.0</version></project>");
		String maven = TargetFixture.mavenLocation("none", TargetFixture.dependency("com.y", "plain", "1.0.0", ""));
		String folder = "<location path=\"${project_loc:/com.x.target}/lib\" type=\"Directory\"/>";
		launchWith("org.eclipse.osgi", "com.y.custom");

		for (String name : List.of("wrapped.${mvnGroupId}.${mvnArtifactId}", "com.y.custom")) {
			targetPlatform(folder + maven.replace("</location>", "<instructions><![CDATA[\nBundle-Name: Plain\n"
					+ "Bundle-SymbolicName:   " + name + "\nBundle-Version: 1\n]]></instructions></location>"));
			check();
			assertEquals(name.equals("com.y.custom") ? List.of() : List.of("wrapped.com.y.plain 1.0.0"), targetBundles(false));
		}
	}
}
