package com.kk.pde2tycho.scan;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

import com.kk.pde2tycho.model.Inventory;

/**
 * All that a scan found. The inventory has only what a migration needs.
 *
 * @param projectFolders        the folder of each project, also if the scan could not read the project
 * @param workspaceFolders      those that the workspace names. The others are only modules of the Maven build.
 * @param executionEnvironments all that a bundle declares, by project name. {@code Project.bree} is only the first.
 * @param targetFolders         the folders of the target platform that the scan could find
 * @param targetBundles         the bundles that the target file selects from its folders, also the unpacked ones
 * @param selectedInTarget      true for a bundle that the target file uses. The scan does not know the bundles of its Maven
 *                              and p2 locations, so {@code targetBundles} does not have them.
 * @param implicitDependencies  the names of the bundles that Eclipse adds to a launch, because the target file says so
 * @param targetVariables       replaces variables such as ${project_loc} in the text of a target file. Gives null if one of
 *                              them has no value.
 * @param startFiles            also the launches that carry no bundle list, the product files, .ini files and
 *                              scripts. Without the files that the caller of the scan does not want.
 * @param unread                what is missing because the scan could not read it
 */
public record WorkspaceContents(Inventory inventory, List<Path> projectFolders, List<Path> workspaceFolders,
		Map<String, List<String>> executionEnvironments, List<Path> targetFolders, List<TargetBundle> targetBundles,
		Predicate<TargetBundle> selectedInTarget, List<String> implicitDependencies, UnaryOperator<String> targetVariables,
		List<StartFile> startFiles, List<Unread> unread) {
}
