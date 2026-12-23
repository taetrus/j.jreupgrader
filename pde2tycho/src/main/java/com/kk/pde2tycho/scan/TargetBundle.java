package com.kk.pde2tycho.scan;

import java.nio.file.Path;

/** A bundle in a folder of the target platform. {@code file} is a jar or an unpacked bundle. */
public record TargetBundle(Path file, String bsn, String version) {
}
