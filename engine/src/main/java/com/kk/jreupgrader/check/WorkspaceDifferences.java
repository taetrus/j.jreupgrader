package com.kk.jreupgrader.check;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.kk.pde2tycho.model.Project;
import com.kk.pde2tycho.scan.ProjectReader;

/** Compares the modules of a Maven build with the projects of the workspace. The modules decide what belongs to the application. */
final class WorkspaceDifferences {

	private final List<Project> modules;
	private final List<Project> notInWorkspace;
	private final List<Project> notInMaven;
	private final List<Finding> findings;

	/**
	 * @param notInWorkspace the modules whose folder is not in the workspace
	 * @param notInMaven     the projects of the workspace whose folder is not a module
	 */
	WorkspaceDifferences(List<Project> modules, List<Project> notInWorkspace, List<Project> notInMaven,
			List<Finding> findings) {
		this.modules = modules;
		this.notInWorkspace = notInWorkspace;
		this.notInMaven = notInMaven;
		this.findings = findings;
	}

	void report() {
		report(p -> p.kind().isBundle(), "1 bundle is", " bundles are");
		report(p -> !p.kind().isBundle(), "1 project that is not a bundle is", " projects that are not bundles are");
	}

	private void report(Predicate<Project> kind, String one, String several) {
		List<Project> otherFolder = notInMaven.stream().filter(kind).filter(p -> has(modules, p)).toList();
		add(FindingType.ONLY_IN_MAVEN, notInWorkspace.stream().filter(kind).filter(p -> !has(otherFolder, p)).toList(), one,
				several, " only in the Maven modules, and not in the workspace.");
		add(FindingType.ONLY_IN_WORKSPACE, notInMaven.stream().filter(kind).filter(p -> !has(modules, p)).toList(), one,
				several, " only in the workspace. The Maven modules decide what belongs to the application, so the check did not"
						+ " search there.");
		add(FindingType.OTHER_FOLDER_IN_WORKSPACE, otherFolder, one, several,
				" in the Maven modules and in the workspace, but the workspace has another folder: "
						+ otherFolder.stream().map(p -> "`" + p.path() + "`").collect(Collectors.joining(", "))
						+ ". The check read only the folders of the Maven modules.");
	}

	private static boolean has(List<Project> projects, Project project) {
		return projects.stream().anyMatch(p -> p.kind().isBundle() == project.kind().isBundle() && name(p).equals(name(project)));
	}

	/** The name of the bundle or feature, because Eclipse can have another name for the project. */
	private static String name(Project project) {
		return project.bsn() != null ? project.bsn() : ProjectReader.name(Path.of(project.path()));
	}

	private void add(FindingType type, List<Project> projects, String one, String several, String text) {
		if (!projects.isEmpty()) {
			findings.add(new Finding(type, (projects.size() == 1 ? one : projects.size() + several) + text,
					projects.stream().map(p -> new Use(name(p), List.of())).toList()));
		}
	}
}
