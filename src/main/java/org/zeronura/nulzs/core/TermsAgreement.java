package org.zeronura.nulzs.core;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Manages user acceptance of the Ryu3D License &amp; Software Update Terms.
 */
public final class TermsAgreement {

    public static final String TERMS_VERSION = "1.0";
    private static final Path PREFS_FILE = WorkspacePaths.resolve("saves", "update.properties");

    public static final String TEXT = """
            # Ryu3D End-User License & Terms Agreement
            
            By installing, launching, or updating Ryu3D, you agree to the following terms:
            
            1. License Grant (MIT)
            Ryu3D is provided free of charge under the MIT License. You may use, copy, modify, merge, publish, and distribute games and projects built with Ryu3D, subject to keeping the copyright and permission notices in engine source distributions.
            
            2. Software Updates
            When automatic update checks are enabled, Ryu3D queries GitHub Releases (api.github.com) for newer official releases. No personal data, telemetry, or project files are transmitted. Downloaded updates are verified using SHA-256 checksums before installation.
            
            3. Third-Party Components
            - LWJGL 3 (BSD 3-Clause License)
            - JOML (MIT License)
            - JNoise (MIT License)
            - Montserrat & Grandstander fonts (SIL Open Font License 1.1)
            - DejaVu Sans Mono font (Bitstream Vera / DejaVu License)
            
            4. Warranty Disclaimer
            THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.""";

    private TermsAgreement() {
    }

    public static boolean isAccepted() {
        return isAccepted(PREFS_FILE);
    }

    static boolean isAccepted(Path file) {
        Properties props = load(file);
        return Boolean.parseBoolean(props.getProperty("termsAccepted", "false"));
    }

    public static void accept() {
        accept(PREFS_FILE);
    }

    static void accept(Path file) {
        Properties props = load(file);
        props.setProperty("termsAccepted", "true");
        props.setProperty("termsVersion", TERMS_VERSION);
        save(file, props);
    }

    private static Properties load(Path file) {
        Properties props = new Properties();
        if (Files.isRegularFile(file)) {
            try (Reader reader = Files.newBufferedReader(file)) {
                props.load(reader);
            } catch (IOException ignored) {
                // Use defaults if unreadable.
            }
        }
        return props;
    }

    private static void save(Path file, Properties props) {
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            try (Writer writer = Files.newBufferedWriter(file)) {
                props.store(writer, "Ryu3D update preferences");
            }
        } catch (IOException ignored) {
            // Non-fatal if preferences cannot be written.
        }
    }
}
