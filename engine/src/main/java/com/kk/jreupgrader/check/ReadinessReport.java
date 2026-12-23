package com.kk.jreupgrader.check;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.kk.pde2tycho.json.Json;
import com.kk.pde2tycho.model.Kind;
import com.kk.pde2tycho.model.Project;

/**
 * What the readiness check found, in a form for people and a form for programs.
 *
 * @param projectFolders the folder of each project of the application, also if the check could not read it
 */
public record ReadinessReport(Path workspace, List<Path> projectFolders, List<String> equinoxVersions,
		List<Bundle> bundles, List<Project> otherProjects, List<WayToStart> waysToStart, List<Finding> findings) {

	/** Remove an item when the check covers it. Until then, a report without a blocker is not a permission to upgrade. */
	private static final List<String> NOT_CHECKED_YET = List.of(
			"Uses of APIs that Java 21 lacks or blocks, in the application and in third-party bundles.",
			"JVM options that Java 21 refuses, in launch configurations, product files and scripts.",
			"Start scripts. They are not in the list of ways to start.",
			"Code that can behave differently on Java 21, because of the default charset, locale formats or the source encoding.",
			"Maven modules, and bundles from Maven or p2 locations of the target platform.");

	public long count(Severity severity) {
		return findings.stream().filter(f -> f.severity() == severity).count();
	}

	public String toMarkdown() {
		StringBuilder out = new StringBuilder("# Readiness report\n\n");
		out.append("- Application: PDE application\n");
		out.append("- Workspace: ").append(code(workspace.toString())).append('\n');
		out.append("- Equinox: ").append(equinoxVersions.isEmpty() ? "not found" : String.join(", ", equinoxVersions))
				.append('\n');
		out.append("\n## Not checked yet\n\nThis version of the check does not cover these points:\n\n");
		NOT_CHECKED_YET.forEach(item -> out.append("- ").append(item).append('\n'));
		out.append("\n## Findings\n");
		for (Severity severity : Severity.values()) {
			out.append("\n### ").append(severity.title).append(" (").append(count(severity)).append(")\n\n");
			if (count(severity) == 0) {
				out.append(severity == Severity.BLOCKS
						? "None found, but this version does not check everything. See \"Not checked yet\".\n"
						: "None.\n");
			}
			findings.stream().filter(f -> f.severity() == severity)
					.forEach(f -> out.append("- ").append(f.text()).append('\n'));
		}
		out.append("\n## Bundles (").append(bundles.size()).append(")\n\n");
		table(out, List.of("Bundle", "Version", "Execution environment"), bundles.stream()
				.map(b -> List.of(code(b.name()), b.version(), b.executionEnvironments().isEmpty() ? "not declared"
						: String.join(", ", b.executionEnvironments())))
				.toList());
		out.append("\n## Ways to start (").append(waysToStart.size()).append(")\n\n");
		table(out, List.of("Name", "Type", "File"),
				waysToStart.stream().map(w -> List.of(w.name(), w.type(), code(w.file()))).toList());
		out.append("\n## Projects that are not bundles (").append(otherProjects.size()).append(")\n\n");
		table(out, List.of("Project", "Type", "Folder"),
				otherProjects.stream().map(p -> List.of(p.name(), type(p), code(p.path()))).toList());
		return out.toString();
	}

	public String toJson() {
		Map<String, Object> root = new LinkedHashMap<>();
		root.put("applicationType", "pde");
		root.put("workspace", workspace.toString());
		root.put("equinoxVersions", equinoxVersions);
		root.put("notCheckedYet", NOT_CHECKED_YET);
		root.put("findings", findings.stream()
				.map(f -> object("id", f.type().id(), "severity", f.severity().id, "text", f.text())).toList());
		root.put("bundles", bundles.stream().map(b -> object("name", b.name(), "version", b.version(),
				"executionEnvironments", b.executionEnvironments(), "path", b.path())).toList());
		root.put("waysToStart", waysToStart.stream()
				.map(w -> object("name", w.name(), "type", w.type(), "file", w.file())).toList());
		root.put("otherProjects", otherProjects.stream()
				.map(p -> object("name", p.name(), "type", type(p), "path", p.path())).toList());
		return Json.stringifyPretty(root);
	}

	private static String type(Project project) {
		return project.kind() == Kind.TARGET ? "target platform" : project.kind().name().toLowerCase(Locale.ROOT);
	}

	private static Map<String, Object> object(Object... keysAndValues) {
		Map<String, Object> out = new LinkedHashMap<>();
		for (int i = 0; i < keysAndValues.length; i += 2) {
			out.put((String) keysAndValues[i], keysAndValues[i + 1]);
		}
		return out;
	}

	private static String code(String text) {
		return "`" + text + "`";
	}

	/** The columns have equal widths, so that the table is also readable as plain text. */
	private static void table(StringBuilder out, List<String> header, List<List<String>> rows) {
		if (rows.isEmpty()) {
			out.append("None.\n");
			return;
		}
		List<List<String>> lines = new ArrayList<>();
		lines.add(header);
		rows.forEach(row -> lines.add(row.stream().map(cell -> cell.replace("|", "\\|")).toList()));
		int[] widths = new int[header.size()];
		for (List<String> line : lines) {
			for (int i = 0; i < widths.length; i++) {
				widths[i] = Math.max(widths[i], line.get(i).length());
			}
		}
		lines.add(1, Arrays.stream(widths).mapToObj("-"::repeat).toList());
		for (List<String> line : lines) {
			for (int i = 0; i < widths.length; i++) {
				out.append("| ").append(line.get(i)).append(" ".repeat(widths[i] - line.get(i).length() + 1));
			}
			out.append("|\n");
		}
	}
}
