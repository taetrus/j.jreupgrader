package com.kk.jreupgrader.check;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

/**
 * Selects the start files that git tracks, and keeps what the report must say about the others. Asks git once for each
 * repository, and changes nothing there.
 */
final class TrackedFiles {

	/** With these variables, git reads another repository. It gives them to a hook. */
	private static final Set<String> OTHER_REPOSITORY = Set.of("GIT_DIR", "GIT_WORK_TREE", "GIT_COMMON_DIR", "GIT_INDEX_FILE");

	private final Map<Path, Repository> repositories = new HashMap<>();

	/** The folders with files that git does not track. */
	private final Set<Path> notRead = new TreeSet<>();

	/** Each file that is not in a repository, with the topmost folder around it that is also not in one. */
	private final Map<Path, Path> notInARepository = new HashMap<>();

	/**
	 * The tracked files of a repository, and the folders that have one at any depth, by their {@link #key}.
	 *
	 * @param problem why git does not give the files. Null if it does.
	 */
	private record Repository(Path root, String problem, Set<String> files, Set<String> folders) {

		static Repository read(Path root) {
			String output;
			try {
				output = list(root);
			} catch (IOException e) {
				return new Repository(root, e.getMessage(), Set.of(), Set.of());
			}
			Repository repository = new Repository(root, null, new HashSet<>(), new HashSet<>());
			for (String file : key(output).split("\0")) {
				repository.files.add(file);
				for (String path = file; !path.isEmpty();) {
					path = path.substring(0, Math.max(0, path.lastIndexOf('/')));
					repository.folders.add(path);
				}
			}
			return repository;
		}

		/**
		 * Git can have another form of a name than the disk: composed characters on macOS, and the old name after a change
		 * of only upper and lower case.
		 */
		private static String key(String path) {
			return Normalizer.normalize(path, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
		}

		String key(Path real) {
			return key(root.relativize(real).toString().replace(File.separatorChar, '/'));
		}

		boolean isWithoutTrackedFiles(Path real) {
			return real.startsWith(root) && !folders.contains(key(real));
		}
	}

	/**
	 * True if git tracks the file, also if it is added but not committed. Also true if git cannot say this, because a file
	 * that is not read can hide a problem.
	 */
	boolean select(Path file) {
		try {
			Path folder = file.getParent().toRealPath();
			Path real = folder.resolve(file.getFileName());
			Path root = root(folder);
			if (root == null) {
				notInARepository.put(file, topmost(file, parent -> root(parent) == null));
				return true;
			}
			Repository repository = repositories.computeIfAbsent(root, Repository::read);
			if (repository.problem != null || repository.files.contains(repository.key(real))) {
				return true;
			}
			notRead.add(topmost(file, repository::isWithoutTrackedFiles));
			return false;
		} catch (IOException e) {
			return true; // the code that reads the file reports the problem
		}
	}

	/** The root folder of the nearest repository, because a repository can be inside another one. */
	private static Path root(Path folder) {
		Path root = folder;
		while (root != null && !Files.exists(root.resolve(".git"))) {
			root = root.getParent();
		}
		return root;
	}

	/** The highest folder above a file that a finding can name in place of the folders in it. */
	private static Path topmost(Path file, Predicate<Path> isPossible) throws IOException {
		Path folder = file.getParent();
		while (folder.getParent() != null && isPossible.test(folder.getParent().toRealPath())) {
			folder = folder.getParent();
		}
		return folder;
	}

	/** With core.fsmonitor, git can start a program that the repository names, or a service that writes into the repository. */
	private static String list(Path root) throws IOException {
		ProcessBuilder command = new ProcessBuilder("git", "-C", root.toString(), "-c", "core.fsmonitor=", "ls-files", "-z");
		command.environment().keySet().removeAll(OTHER_REPOSITORY);
		Process git;
		try {
			git = command.start();
		} catch (IOException e) {
			throw new IOException("git does not start (" + e.getMessage() + ")", e);
		}
		CompletableFuture<String> message = CompletableFuture.supplyAsync(() -> text(git.getErrorStream()));
		String output = text(git.getInputStream());
		if (git.onExit().join().exitValue() != 0) {
			throw new IOException("git refuses to read the repository ("
					+ message.join().lines().findFirst().orElse("exit code " + git.exitValue()) + ")");
		}
		return output;
	}

	private static String text(InputStream stream) {
		try {
			return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** @param projects the folders of the projects. A finding does not name a folder above them that is not in a repository. */
	void report(List<Path> projects, List<Finding> findings) {
		if (!notRead.isEmpty()) {
			findings.add(finding(FindingType.START_FILES_NOT_READ, (notRead.size() == 1 ? "This folder has"
					: "These " + notRead.size() + " folders have") + " start files that git does not track. The check does not read"
					+ " these files, because git tracks the files of the application. If a file is new and belongs to the"
					+ " application, add it to git and run the check again.", notRead));
		}
		Map<String, Set<Path>> unknown = new TreeMap<>();
		notInARepository.forEach((file, folder) -> {
			Path project = projects.stream().map(p -> p.toAbsolutePath().normalize()).filter(file::startsWith)
					.min(Comparator.comparing(Path::getNameCount)).orElse(folder);
			unknown.computeIfAbsent("the files are not in a git repository", reason -> new TreeSet<>())
					.add(project.startsWith(folder) ? project : folder);
		});
		repositories.values().stream().filter(repository -> repository.problem != null).forEach(repository -> unknown
				.computeIfAbsent(repository.problem, reason -> new TreeSet<>()).add(repository.root));
		unknown.forEach((reason, folders) -> findings.add(finding(FindingType.START_FILES_WITHOUT_GIT,
				"The check does not know which start files in " + (folders.size() == 1 ? "this folder"
						: "these " + folders.size() + " folders") + " git tracks, because " + reason
						+ ". A finding can thus be about a copy that does not belong to the application.", folders)));
	}

	private static Finding finding(FindingType type, String text, Set<Path> folders) {
		return new Finding(type, text, folders.stream().map(folder -> new Use(folder.toString(), List.of())).toList());
	}
}
