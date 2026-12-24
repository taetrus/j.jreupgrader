package com.kk.jreupgrader.check;

/** The command line is not correct. The message is null if the usage text is sufficient. */
public final class UsageException extends Exception {

	public UsageException(String message) {
		super(message);
	}
}
