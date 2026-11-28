package org.zeronura.nulzs.core;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Provides the running Ryu3D version embedded at build time and compares semantic version tags.
 */
public final class EngineVersion {

    private static final String RESOURCE = "/ryu3d-version.properties";
    private static final String FALLBACK = "0.0.0-SNAPSHOT";
    private static final String CURRENT = loadCurrent();

    private EngineVersion() {
    }

    /** Returns the running Ryu3D version (without a leading {@code v}). */
    public static String current() {
        return CURRENT;
    }

    /** Strips a leading {@code v} or {@code V} and surrounding whitespace. */
    public static String normalize(String version) {
        if (version == null) {
            return "";
        }
        String trimmed = version.trim();
        if (trimmed.startsWith("v") || trimmed.startsWith("V")) {
            return trimmed.substring(1);
        }
        return trimmed;
    }

    /** Returns {@code true} if {@code candidate} is strictly newer than {@code current}. */
    public static boolean isNewer(String candidate, String current) {
        if (candidate == null || candidate.isBlank()) {
            return false;
        }
        if (current == null || current.isBlank()) {
            return true;
        }
        return compare(candidate, current) > 0;
    }

    /** Compares two semantic versions (e.g. {@code 0.2.0} vs {@code 0.1.0-SNAPSHOT}). */
    public static int compare(String left, String right) {
        Parsed a = parse(left);
        Parsed b = parse(right);
        if (a.major != b.major) return Integer.compare(a.major, b.major);
        if (a.minor != b.minor) return Integer.compare(a.minor, b.minor);
        if (a.patch != b.patch) return Integer.compare(a.patch, b.patch);
        // A release without a pre-release suffix (e.g. 0.1.0) is newer than 0.1.0-SNAPSHOT / 0.1.0-rc.1.
        if (a.qualifier.isEmpty() && !b.qualifier.isEmpty()) return 1;
        if (!a.qualifier.isEmpty() && b.qualifier.isEmpty()) return -1;
        return a.qualifier.compareToIgnoreCase(b.qualifier);
    }

    private record Parsed(int major, int minor, int patch, String qualifier) {
    }

    private static Parsed parse(String raw) {
        String norm = normalize(raw);
        int dash = norm.indexOf('-');
        String core = dash >= 0 ? norm.substring(0, dash) : norm;
        String qualifier = dash >= 0 ? norm.substring(dash + 1) : "";
        String[] parts = core.split("\\.");
        int major = parts.length > 0 ? parseInt(parts[0]) : 0;
        int minor = parts.length > 1 ? parseInt(parts[1]) : 0;
        int patch = parts.length > 2 ? parseInt(parts[2]) : 0;
        return new Parsed(major, minor, patch, qualifier);
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9].*$", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String loadCurrent() {
        try (InputStream in = EngineVersion.class.getResourceAsStream(RESOURCE)) {
            if (in != null) {
                Properties props = new Properties();
                props.load(in);
                String v = props.getProperty("version", "").trim();
                if (!v.isEmpty() && !v.contains("${")) {
                    return normalize(v);
                }
            }
        } catch (IOException ignored) {
            // Fall back to default when running outside a packaged build.
        }
        return FALLBACK;
    }
}
