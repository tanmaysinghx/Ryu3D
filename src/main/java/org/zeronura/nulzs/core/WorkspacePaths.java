package org.zeronura.nulzs.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Resolves writable workspace directories for projects, settings, and updates.
 * When running from a packaged native app bundle (where the app directory is read-only),
 * stores user data under {@code ~/Ryu3D}.
 */
public final class WorkspacePaths {

    private static final Path ROOT = resolveRoot();

    private WorkspacePaths() {
    }

    public static Path root() {
        return ROOT;
    }

    public static Path resolve(String first, String... more) {
        return ROOT.resolve(Path.of(first, more));
    }

    private static Path resolveRoot() {
        Path cwd = Path.of("").toAbsolutePath();
        if (Boolean.getBoolean("ryu3d.app") || !Files.isWritable(cwd)) {
            Path homeRoot = Path.of(System.getProperty("user.home", "."), "Ryu3D");
            try {
                Files.createDirectories(homeRoot);
            } catch (IOException ignored) {
                // Fall back to returning path even if creation is deferred.
            }
            return homeRoot;
        }
        return Path.of("");
    }
}
