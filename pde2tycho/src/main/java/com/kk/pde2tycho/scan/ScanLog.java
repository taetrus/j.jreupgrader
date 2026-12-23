package com.kk.pde2tycho.scan;

import java.nio.file.FileSystemException;
import java.util.ArrayList;
import java.util.List;

/** Collects the warnings of a scan. What the scan could not read is a warning, and is also kept apart. */
final class ScanLog {

	final List<String> warnings = new ArrayList<>();
	final List<Unread> unread = new ArrayList<>();

	void unread(Unread.Kind kind, String text) {
		unread(kind, text, "");
	}

	/** {@code advice} is only for a migration, so it is only in the warning. */
	void unread(Unread.Kind kind, String text, String advice) {
		warnings.add(text + advice);
		unread.add(new Unread(kind, text));
	}

	/** The message of a file system exception is often only the path, so its name is necessary. */
	static String reason(Exception e) {
		return e instanceof FileSystemException ? e.getClass().getSimpleName() + ": " + e.getMessage()
				: e.getMessage();
	}
}
