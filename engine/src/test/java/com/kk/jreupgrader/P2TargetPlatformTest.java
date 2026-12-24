package com.kk.jreupgrader;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.tukaani.xz.LZMA2Options;
import org.tukaani.xz.XZOutputStream;

import com.kk.pde2tycho.scan.TestJars;
import com.kk.pde2tycho.scan.TestWorkspace;

/** Target platforms that get their bundles from a p2 site. The metadata is in the form that p2 writes. */
class P2TargetPlatformTest extends TargetFixture {

	static final String SITE = "https://p2.example.com/updates/4.27";
	static final String ROOT = "org.eclipse.equinox.server.core.feature.group";
	static final String OSGI = "3.18.300.v20230220-1352";

	static String p2Location(String site, String... units) {
		StringBuilder text = new StringBuilder("<location includeAllPlatforms=\"false\" includeMode=\"planner\""
				+ " type=\"InstallableUnit\"><repository location=\"" + site + "\"/>");
		for (int i = 0; i < units.length; i += 2) {
			text.append("<unit id=\"" + units[i] + "\" version=\"" + units[i + 1] + "\"/>");
		}
		return text + "</location>";
	}

	/** {@code requires} has the elements that the unit needs. */
	static String feature(String id, String version, String... requires) {
		return "<unit id='" + id + "' version='" + version + "'><provides size='1'><provided"
				+ " namespace='org.eclipse.equinox.p2.iu' name='" + id + "' version='" + version + "'/></provides>"
				+ requires(requires) + "</unit>";
	}

	static String p2Bundle(String id, String version, String packages, String... requires) {
		return "<unit id='" + id + "' version='" + version + "'><provides size='2'>"
				+ "<provided namespace='org.eclipse.equinox.p2.iu' name='" + id + "' version='" + version + "'/>"
				+ "<provided namespace='osgi.bundle' name='" + id + "' version='" + version + "'/>"
				+ (packages.isEmpty() ? "" : "<provided namespace='java.package' name='" + packages + "' version='1.0.0'/>")
				+ "</provides>" + requires(requires) + "<artifacts size='1'><artifact classifier='osgi.bundle' id='" + id
				+ "' version='" + version + "'/></artifacts></unit>";
	}

	private static String requires(String... requires) {
		return "<requires size='" + requires.length + "'>" + String.join("", requires) + "</requires>";
	}

	static String required(String namespace, String name, String range, String more) {
		return "<required namespace='" + namespace + "' name='" + name + "' range='" + range + "' " + more + "/>";
	}

	static String exactly(String id, String version) {
		return required("org.eclipse.equinox.p2.iu", id, "[" + version + "," + version + "]", "");
	}

	static String metadata(String... units) {
		return "<?xml version='1.0' encoding='UTF-8'?>\n<?metadataRepository version='1.2.0'?>\n<repository name='x'"
				+ " type='org.eclipse.equinox.internal.p2.metadata.repository.LocalMetadataRepository' version='1'>"
				+ "<units size='" + units.length + "'>" + String.join("", units) + "</units></repository>";
	}

	static String composite(String... children) {
		StringBuilder text = new StringBuilder("<?xml version='1.0' encoding='UTF-8'?>\n<?compositeMetadataRepository"
				+ " version='1.0.0'?>\n<repository name='x' type='org.eclipse.equinox.internal.p2.metadata.repository"
				+ ".CompositeMetadataRepository' version='1.0.0'><children size='" + children.length + "'>");
		for (String child : children) {
			text.append("<child location='" + child + "'/>");
		}
		return text + "</children></repository>";
	}

	/** A site where a feature needs one of two versions of Equinox. */
	static String simple() {
		return metadata(p2Bundle("org.eclipse.osgi", "3.8.0.v2012", ""), p2Bundle("org.eclipse.osgi", OSGI, ""),
				p2Bundle("org.eclipse.osgi", "3.99.0.v2099", ""), feature(ROOT, "1.0.0", exactly("org.eclipse.osgi", OSGI)));
	}

	static byte[] bytes(String text) {
		return text.getBytes(StandardCharsets.UTF_8);
	}

	static byte[] xz(String text) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (XZOutputStream out = new XZOutputStream(bytes, new LZMA2Options())) {
			out.write(bytes(text));
		}
		return bytes.toByteArray();
	}

	static byte[] zip(String name, String text) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ZipOutputStream out = new ZipOutputStream(bytes)) {
			out.putNextEntry(new ZipEntry(name));
			out.write(bytes(text));
			out.closeEntry();
		}
		return bytes.toByteArray();
	}

	static void write(Path file, byte[] content) throws IOException {
		Files.createDirectories(file.getParent());
		Files.write(file, content);
	}

	/** The files that Tycho 4 and 5 keep from a site. */
	Path tychoCache(String path) {
		return tmp.resolve("home/.m2/repository/.cache/tycho/https/p2.example.com/updates").resolve(path);
	}

	/** The files that Eclipse keeps from a site. */
	Path eclipseCache(String name) {
		return ws.plugins().resolve("org.eclipse.pde.core/.p2/org.eclipse.equinox.p2.repository/cache").resolve(name);
	}

	@Test
	void equinoxCanComeFromALocalSite() throws IOException {
		Path site = tmp.resolve("site");
		TestWorkspace.write(site.resolve("content.xml"), simple());
		TestJars.bundle(site.resolve("plugins/org.eclipse.osgi_" + OSGI + ".jar"), "org.eclipse.osgi", OSGI);
		application(p2Location(site.toUri().toString(), ROOT, "1.0.0"));
		checkApplication();

		assertEquinox(OSGI);
		assertAllRead();
	}

	@Test
	void theCheckReadsTheMetadataThatTychoKeeps() throws IOException {
		application(p2Location(SITE, ROOT, "0.0.0"));
		write(tychoCache("4.27/content.xml.xz"), xz(simple()));
		checkApplication();
		assertEquinox(OSGI);
		assertEquals(List.of("org.eclipse.osgi " + OSGI), missing());

		// The jar that a build with Tycho leaves in the local Maven repository.
		TestJars.bundle(tmp.resolve("home/.m2/repository/p2/osgi/bundle/org.eclipse.osgi").resolve(OSGI)
				.resolve("org.eclipse.osgi-" + OSGI + ".jar"), "org.eclipse.osgi", OSGI);
		checkApplication();
		assertAllRead();
	}

	@Test
	void theCheckReadsTheMetadataThatEclipseKeeps() throws IOException {
		targetPlatform(p2Location(SITE + "/", ROOT, "1.0.0"));
		write(eclipseCache("content" + URI.create(SITE).hashCode() + ".jar"), zip("content.xml", simple()));
		TestJars.bundle(ws.plugins().resolve("org.eclipse.pde.core/.bundle_pool/plugins/org.eclipse.osgi_" + OSGI + ".jar"),
				"org.eclipse.osgi", OSGI);
		check();
		assertHas(text(), "- Application: PDE application\n");
		assertEquinox(OSGI);
		assertAllRead();
	}

	/** Eclipse gives a compressed file a name that is only a number. */
	@Test
	void theCheckReadsTheCompressedMetadataThatEclipseKeeps() throws IOException {
		targetPlatform(p2Location(SITE, ROOT, "1.0.0"));
		write(eclipseCache("" + URI.create(SITE + "/content.xml.xz").hashCode()), xz(simple()));
		check();
		assertEquinox(OSGI);
	}

	@Test
	void aSiteCanBeMadeOfOtherSites() throws IOException {
		application(p2Location(SITE, ROOT, "1.0.0"));
		write(tychoCache("4.27/compositeContent.jar"),
				zip("compositeContent.xml", composite("R-4.27-202303020300", "https://p2.example.com/updates/more/")));
		write(tychoCache("4.27/R-4.27-202303020300/content.xml.xz"),
				xz(metadata(feature(ROOT, "1.0.0", exactly("org.eclipse.osgi", OSGI)))));
		checkApplication();
		assertEquinox();
		// Only the cause is a finding, and not each unit that is missing because of it.
		assertEquals(1, findings("unreadable-target-platform", "needs-change").size());
		assertHas(findings("unreadable-target-platform", "needs-change").get(0), "https://p2.example.com/updates/more");

		write(tychoCache("more/content.jar"), zip("content.xml", metadata(p2Bundle("org.eclipse.osgi", OSGI, ""))));
		checkApplication();
		assertEquinox(OSGI);
		assertEquals(List.of(), findings("unreadable-target-platform", "needs-change"));
	}

	@Test
	void aSiteThatIsNotOnThisComputerIsAFinding() throws IOException {
		application(p2Location(SITE, ROOT, "1.0.0", "org.eclipse.osgi", "3.10.0.v2015"));
		checkApplication();

		assertHas(findings("unreadable-target-platform", "needs-change").get(0), SITE);
		// The target file itself gives this version.
		assertEquinox("3.10.0.v2015");
		assertEquals(1, findings("equinox-too-old", "blocks").size());
	}

	@Test
	void aUnitThatTheSiteDoesNotHaveIsAFinding() throws IOException {
		application(p2Location(SITE, ROOT, "2.0.0"));
		write(tychoCache("4.27/content.xml.xz"), xz(simple()));
		checkApplication();
		assertHas(findings("unreadable-target-platform", "needs-change").get(0), ROOT + " 2.0.0");
	}

	@Test
	void aRequirementThatTheSiteDoesNotHaveIsAFinding() throws IOException {
		application(p2Location(SITE, ROOT, "1.0.0"));
		write(tychoCache("4.27/content.xml.xz"), xz(metadata(feature(ROOT, "1.0.0",
				required("osgi.bundle", "org.y.gone", "[1.0.0,2.0.0)", ""), exactly("a.jre.javase", "17.0.0")))));
		checkApplication();
		assertEquals(1, findings("unreadable-target-platform", "needs-change").size());
		assertHas(findings("unreadable-target-platform", "needs-change").get(0), "org.y.gone [1.0.0,2.0.0)");
	}

	/** The packages of Java itself come from no bundle. The search for missing APIs reports those that Java 21 does not have. */
	@Test
	void aPackageThatNothingHasIsAFinding() throws IOException {
		application(p2Location(SITE, "org.y.start", "1.0.0"));
		write(tychoCache("4.27/content.xml.xz"), xz(metadata(p2Bundle("org.y.start", "1.0.0", "",
				required("java.package", "org.y.gone", "0.0.0", ""), required("java.package", "javax.swing", "0.0.0", ""),
				required("java.package", "javax.annotation", "0.0.0", "")))));
		checkApplication();
		assertEquals(1, findings("unreadable-target-platform", "needs-change").size());
		assertHas(findings("unreadable-target-platform", "needs-change").get(0), "org.y.gone");
	}

	@Test
	void aLocationWithoutASiteIsAFinding() throws IOException {
		application("<location type=\"InstallableUnit\"><unit id=\"org.y.start\" version=\"1.0.0\"/></location>");
		checkApplication();
		assertHas(findings("unreadable-target-platform", "needs-change").get(0), "org.y.start");
	}

	@Test
	void theAddressOfASiteCanHaveAWindowsPath() throws IOException {
		Path site = tmp.resolve("site");
		TestWorkspace.write(site.resolve("content.xml"), simple());
		application(p2Location(windowsAddress(site), ROOT, "1.0.0"));
		checkApplication();
		assertEquinox(OSGI);

		rootPom(modules("com.x.app") + "<repositories><repository><id>r</id><layout>p2</layout><url>" + windowsAddress(site)
				+ "</url></repository></repositories>" + build(tycho("5.0.4")));
		checkApplication();
		assertEquinox("3.99.0.v2099");
	}

	@Test
	void theAddressOfASiteCanHaveAVariable() throws IOException {
		application(p2Location("file:${project_loc:/com.x.target}/site", ROOT, "1.0.0"));
		TestWorkspace.write(app.resolve("com.x.target/site/content.xml"), simple());
		checkApplication();
		assertEquinox(OSGI);

		application(p2Location("file:${gone}/site", ROOT, "1.0.0"));
		checkApplication();
		assertHas(findings("unreadable-target-platform", "needs-change").get(0), "${gone}");
	}

	@Test
	void aDamagedFilterDoesNotStopTheCheck() throws IOException {
		application(p2Location(SITE, ROOT, "1.0.0"));
		for (String filter : List.of("()", "x", "(&amp;(a=b)", "(!)", "")) {
			write(tychoCache("4.27/content.xml.xz"), xz(metadata(
					p2Bundle("org.eclipse.osgi", OSGI, "").replace("<provides", "<filter>" + filter + "</filter><provides"),
					feature(ROOT, "1.0.0"))));
			checkApplication();
		}
	}

	@Test
	void damagedMetadataIsAFinding() throws IOException {
		application(p2Location(SITE, ROOT, "1.0.0"));
		for (byte[] damaged : List.of(bytes("no xz"), xz("<repository><units>"))) {
			write(tychoCache("4.27/content.xml.xz"), damaged);
			checkApplication();
			assertHas(findings("unreadable-target-platform", "needs-change").get(0),
					tychoCache("4.27/content.xml.xz").toString());
		}
	}

	/** The check follows the same requirements as p2, so that the report has no bundles that the application does not get. */
	@Test
	void onlyTheRequirementsThatP2FollowsCount() throws IOException {
		application(p2Location(SITE, ROOT, "1.0.0"));
		String linux = "<required namespace='osgi.bundle' name='org.y.linux' range='0.0.0'><filter>"
				+ "(&amp;(osgi.arch=x86_64)(osgi.os=linux)(osgi.ws=gtk)(!(org.eclipse.swt.buildtime=true)))</filter></required>";
		String mac = "<required namespace='osgi.bundle' name='org.y.mac' range='0.0.0'><filter>"
				+ "(&amp;(osgi.arch=x86_64)(osgi.os=macosx)(osgi.ws=cocoa))</filter></required>";
		String notMac = "<required namespace='osgi.bundle' name='org.y.other' range='0.0.0'><filter>"
				+ "(!(osgi.os=macosx))</filter></required>";
		write(tychoCache("4.27/content.xml.xz"), xz(metadata(
				feature(ROOT, "1.0.0", linux, mac, notMac, required("osgi.bundle", "org.y.start", "[1.0.0,2.0.0)", ""),
						required("osgi.bundle", "org.y.optional", "0.0.0", "optional='true' greedy='false'"),
						required("osgi.bundle", "org.y.forbidden", "0.0.0", "min='0' max='0'")),
				p2Bundle("org.y.linux", "1.0.0", ""), p2Bundle("org.y.mac", "1.0.0", ""),
				p2Bundle("org.y.other", "1.0.0", ""), p2Bundle("org.y.optional", "1.0.0", ""),
				p2Bundle("org.y.forbidden", "1.0.0", ""), p2Bundle("org.y.start", "1.0.0", ""),
				p2Bundle("org.y.start", "1.5.0", "", required("java.package", "org.y.api", "[1.0.0,2.0.0)", ""),
						required("osgi.bundle", "org.y.chosen", "0.0.0", "")),
				p2Bundle("org.y.start", "2.0.0", ""),
				// Two bundles have the package. One of them is necessary for another reason.
				p2Bundle("org.y.alternative", "9.0.0", "org.y.api"), p2Bundle("org.y.chosen", "1.0.0", "org.y.api"))));
		checkApplication();
		assertEquals(List.of("org.y.chosen 1.0.0", "org.y.mac 1.0.0", "org.y.other 1.0.0", "org.y.start 1.5.0"),
				missing().stream().sorted().toList());
	}

	/** The metadata gives the packages of a bundle, so the check does not need its jar to know that Equinox can start others. */
	@Test
	void aBundleWithoutAJarStillExportsItsPackages() throws IOException {
		application(p2Location(SITE, "org.y.annotation", "0.0.0"));
		write(tychoCache("4.27/content.xml.xz"),
				xz(metadata(p2Bundle("org.y.annotation", "1.3.5", "javax.annotation"))));
		Path app = bundle("com.x.app", "Import-Package: javax.annotation\n");
		TestClasses.compile(app.resolve("target/classes"), "8", List.of(), "package com.x; public class Start {"
				+ " @javax.annotation.PostConstruct void start() {} }");
		checkApplication();

		assertEquals(List.of(), findings("api-gone", "blocks"));
		assertEquals(List.of(), findings("import-gone", "blocks"));
		assertHas(findings("api-provided", "information").get(0),
				"Bundle `org.y.annotation` exports the packages, but it is not on this computer");
	}

	/** Eclipse can put the source code next to each bundle. There are no classes in it. */
	@Test
	void bundlesWithSourceCodeAreNotMissing() throws IOException {
		application(p2Location(SITE, "org.y.start.source", "0.0.0"));
		write(tychoCache("4.27/content.xml.xz"), xz(metadata(p2Bundle("org.y.start.source", "1.0.0", "").replace("</provides>",
				"<provided namespace='org.eclipse.equinox.p2.eclipse.type' name='source' version='1.0.0'/></provides>"))));
		checkApplication();
		assertEquals(List.of(), missing());
	}

	/** Without a target file, a build can use all of a site. Only Tycho knows which bundles it takes. */
	@Test
	void aMavenBuildCanUseASiteDirectly() throws IOException {
		rootPom(modules("com.x.app") + "<repositories><repository><id>r</id><layout>p2</layout><url>" + SITE
				+ "</url></repository><repository><id>m</id><url>https://maven.example.com</url></repository></repositories>"
				+ build(tycho("5.0.4")));
		bundle("com.x.app", "");
		write(tychoCache("4.27/content.xml.xz"),
				xz(metadata(p2Bundle("org.eclipse.osgi", "3.8.0.v2012", ""), p2Bundle("org.eclipse.osgi", OSGI, ""))));
		checkApplication();
		assertEquinox(OSGI);
		String finding = findings("target-locations-not-read", "needs-change").get(0);
		assertHas(finding, "can have blockers that this report does not show");
		assertHas(finding, SITE);
		assertEquals(List.of(), findings("unreadable-target-platform", "needs-change"));
	}

	/** Eclipse and Tycho can keep different states of a site. The last one is the state that the last build used. */
	@Test
	void theNewestMetadataIsUsed() throws IOException {
		targetPlatform(p2Location(SITE, "org.eclipse.osgi", "0.0.0"));
		Path eclipse = eclipseCache("content" + URI.create(SITE).hashCode() + ".xml");
		write(eclipse, bytes(metadata(p2Bundle("org.eclipse.osgi", "3.20.0", ""))));
		write(tychoCache("4.27/content.xml.xz"), xz(metadata(p2Bundle("org.eclipse.osgi", "3.21.0", ""))));
		Files.setLastModifiedTime(eclipse, java.nio.file.attribute.FileTime.fromMillis(0));
		check();
		assertEquinox("3.21.0");
	}
}
