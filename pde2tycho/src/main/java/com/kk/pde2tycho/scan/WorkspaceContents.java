package com.kk.pde2tycho.scan;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.kk.pde2tycho.model.Inventory;

/**
 * All that a scan found. The inventory has only what a migration needs.
 *
 * @param projectFolders        the folder of each project, also if the scan could not read the project
 * @param executionEnvironments all that a bundle declares, by project name. {@code Project.bree} is only the first.
 * @param targetBundles         the bundles that the target file selects from its folders, also the unpacked ones
 * @param startFiles            also the launches that carry no bundle list, and the product files
 * @param unread                what is missing because the scan could not read it
 */
public record WorkspaceContents(Inventory inventory, List<Path> projectFolders,
		Map<String, List<String>> executionEnvironments, List<TargetBundle> targetBundles, List<StartFile> startFiles,
		List<Unread> unread) {
}
