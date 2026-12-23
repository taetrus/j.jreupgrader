package com.kk.jreupgrader.check;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.kk.pde2tycho.model.Project;
import com.kk.pde2tycho.resolve.ArtifactResolver;
import com.kk.pde2tycho.scan.StartFile;
import com.kk.pde2tycho.scan.TargetBundle;
import com.kk.pde2tycho.scan.Unread;
import com.kk.pde2tycho.scan.WorkspaceContents;
import com.kk.pde2tycho.scan.WorkspaceScanner;

/** Lists what blocks the upgrade of one application. Only reads: it changes nothing and starts nothing. */
public final class ReadinessCheck {

	private static final String JAVA_21 = "JavaSE-21";

	private ReadinessCheck() {
	}

	/** {@code eclipseHome} is the Eclipse installation, for a target platform that names it. It can be null. */
	public static ReadinessReport run(Path workspace, Path eclipseHome) throws IOException {
		WorkspaceContents contents = new WorkspaceScanner(ArtifactResolver.OFFLINE, eclipseHome, List.of(), progress -> {
		}).read(workspace);
		List<Project> projects = contents.inventory().projects();
		List<Bundle> bundles = projects.stream().filter(p -> p.kind().isBundle()).map(p -> new Bundle(p.bsn(),
				p.version(), contents.executionEnvironments().get(p.name()), p.path())).toList();
		List<Finding> findings = new ArrayList<>();
		contents.unread().forEach(unread -> findings.add(new Finding(type(unread.kind()), unread.text())));
		List<String> equinoxVersions = EquinoxCheck.run(allBundles(bundles, contents.targetBundles()), findings);
		int downloads = contents.inventory().target().locations().size();
		if (downloads > 0) {
			findings.add(new Finding(FindingType.TARGET_LOCATIONS_NOT_READ, "The target platform has " + downloads
					+ (downloads == 1 ? " Maven or p2 location" : " Maven or p2 locations")
					+ ". The check does not read the bundles from there."));
		}
		ApiCheck.run(bundles, contents.targetBundles(), equinoxVersions, findings);
		mavenBuild(bundles, findings);
		executionEnvironments(bundles, findings);
		return new ReadinessReport(workspace, contents.projectFolders(), equinoxVersions, bundles,
				projects.stream().filter(p -> !p.kind().isBundle()).toList(),
				waysToStart(contents.startFiles(), findings), findings);
	}

	private static FindingType type(Unread.Kind kind) {
		return switch (kind) {
			case PROJECT -> FindingType.UNREADABLE_PROJECT;
			case TARGET_PLATFORM -> FindingType.UNREADABLE_TARGET_PLATFORM;
			case START_FILE -> FindingType.UNREADABLE_START_FILE;
		};
	}

	/** An application can use a bundle from the workspace in place of the one in the target platform. */
	private static List<TargetBundle> allBundles(List<Bundle> workspace, List<TargetBundle> target) {
		return Stream.concat(workspace.stream().map(b -> new TargetBundle(Path.of(b.path()), b.name(), b.version())),
				target.stream()).toList();
	}

	private static void mavenBuild(List<Bundle> bundles, List<Finding> findings) {
		long withPom = bundles.stream().filter(b -> Files.isRegularFile(Path.of(b.path(), "pom.xml"))).count();
		if (withPom > 0) {
			findings.add(new Finding(FindingType.MAVEN_BUILD, withPom + " of " + bundles.size()
					+ " bundles have a pom.xml. If Maven Tycho builds the application, it is a Tycho application."
					+ " This version of the check reads only the workspace, not the Maven modules."));
		}
	}

	private static void executionEnvironments(List<Bundle> bundles, List<Finding> findings) {
		Map<String, Long> counts = bundles.stream()
				.map(b -> b.executionEnvironments().isEmpty() ? "no execution environment"
						: String.join(", ", b.executionEnvironments()))
				.collect(Collectors.groupingBy(b -> b, TreeMap::new, Collectors.counting()));
		counts.remove(JAVA_21);
		counts.forEach((environment, count) -> findings.add(new Finding(FindingType.EXECUTION_ENVIRONMENT,
				(count == 1 ? "1 bundle declares " : count + " bundles declare ") + environment
						+ ". An upgraded bundle declares " + JAVA_21 + ".")));
	}

	private static List<WayToStart> waysToStart(List<StartFile> startFiles, List<Finding> findings) {
		List<WayToStart> ways = new ArrayList<>();
		for (StartFile start : startFiles) {
			String type = switch (start.type()) {
				case "org.eclipse.pde.ui.EquinoxLauncher" -> "OSGi Framework launch";
				case "org.eclipse.pde.ui.RuntimeWorkbench" -> "Eclipse Application launch";
				case "org.eclipse.jdt.launching.localJavaApplication" -> "Java Application launch";
				case "org.eclipse.debug.core.groups.GroupLaunchConfigurationType" -> "Launch group";
				case StartFile.PRODUCT -> "Product file";
				default -> null;
			};
			if (type != null) {
				ways.add(new WayToStart(start.name(), type, start.file().toString()));
			} else {
				findings.add(new Finding(FindingType.OTHER_LAUNCH, "Launch " + start.file()
						+ " is not listed as a way to start the application. Its type is " + start.type() + "."));
			}
		}
		return ways;
	}
}
