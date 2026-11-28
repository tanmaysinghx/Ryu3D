package org.zeronura.nulzs.core;

import org.zeronura.nulzs.data.Json;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.Writer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.function.Consumer;

/**
 * Checks GitHub Releases for newer Ryu3D versions without requiring a custom backend.
 */
public final class UpdateChecker {

    public static final String LATEST_RELEASE_URL = "https://api.github.com/repos/tanmaysinghx/Ryu3D/releases/latest";
    public static final String RELEASES_PAGE_URL = "https://github.com/tanmaysinghx/Ryu3D/releases";
    private static final Path PREFS_FILE = WorkspacePaths.resolve("saves", "update.properties");

    private UpdateChecker() {
    }

    public record AssetDetails(String sha256, long size) {}

    /** Metadata and downloadable asset URLs for a GitHub Release. */
    public record ReleaseInfo(
            String tag,
            String version,
            String name,
            String notes,
            String htmlUrl,
            String sdkZipUrl,
            String sdkZipName,
            String jarUrl,
            String jarName,
            String installerUrl,
            String installerName,
            String checksumsUrl,
            Map<String, AssetDetails> assetDetails) {

        public ReleaseInfo {
            assetDetails = Map.copyOf(assetDetails);
        }

        public ReleaseInfo(String tag, String version, String name, String notes, String htmlUrl,
                           String sdkZipUrl, String sdkZipName, String jarUrl, String jarName,
                           String installerUrl, String installerName, String checksumsUrl) {
            this(tag, version, name, notes, htmlUrl, sdkZipUrl, sdkZipName, jarUrl, jarName,
                    installerUrl, installerName, checksumsUrl, Map.of());
        }

        public String preferredAssetUrl() {
            if (Boolean.getBoolean("ryu3d.app") && installerUrl != null) {
                return installerUrl;
            }
            return sdkZipUrl != null ? sdkZipUrl : jarUrl;
        }

        public String manualDownloadUrl() {
            String url = preferredAssetUrl();
            return url == null ? htmlUrl : url;
        }

        public String preferredAssetName() {
            if (Boolean.getBoolean("ryu3d.app") && installerName != null) {
                return installerName;
            }
            return sdkZipUrl != null ? sdkZipName : jarName;
        }
    }

    /** Result of an update check. */
    public record CheckResult(ReleaseInfo updateAvailable, ReleaseInfo latest, String error) {
    }

    /** Runs a non-blocking update check on a daemon thread. */
    public static void checkAsync(boolean ignoreSkipped, Consumer<CheckResult> callback) {
        Thread thread = new Thread(() -> {
            try {
                ReleaseInfo latest = fetchLatest();
                String current = EngineVersion.current();
                String skipped = skippedVersion();
                boolean newer = EngineVersion.isNewer(latest.version(), current);
                boolean isSkipped = !ignoreSkipped && latest.version().equalsIgnoreCase(skipped);
                ReleaseInfo available = (newer && !isSkipped) ? latest : null;
                callback.accept(new CheckResult(available, latest, null));
            } catch (Exception e) {
                callback.accept(new CheckResult(null, null, e.getMessage() == null ? e.toString() : e.getMessage()));
            }
        }, "ryu3d-update-check");
        thread.setDaemon(true);
        thread.start();
    }

    /** Fetches the latest release metadata from GitHub. */
    public static ReleaseInfo fetchLatest() throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(4))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(LATEST_RELEASE_URL))
                .timeout(Duration.ofSeconds(6))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Ryu3D/" + EngineVersion.current())
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("GitHub API returned HTTP " + response.statusCode());
        }
        return parseReleaseJson(response.body());
    }

    /** Parses a GitHub Release JSON payload into a {@link ReleaseInfo}. */
    @SuppressWarnings("unchecked")
    public static ReleaseInfo parseReleaseJson(String json) {
        Map<String, Object> root = Json.parseObject(json);
        String tag = str(root.get("tag_name"));
        String version = EngineVersion.normalize(tag);
        String name = str(root.get("name"));
        if (name.isEmpty()) {
            name = "Ryu3D " + tag;
        }
        String notes = str(root.get("body")).replace("\r\n", "\n");
        String htmlUrl = str(root.get("html_url"));
        if (htmlUrl.isEmpty()) {
            htmlUrl = RELEASES_PAGE_URL;
        }
        String sdkZipUrl = null;
        String sdkZipName = null;
        String jarUrl = null;
        String jarName = null;
        String installerUrl = null;
        String installerName = null;
        String checksumsUrl = null;
        Map<String, AssetDetails> assetDetails = new LinkedHashMap<>();
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String wantedExt = os.contains("mac") ? ".dmg" : os.contains("win") ? ".exe" : ".deb";
        Object assetsObj = root.get("assets");
        if (assetsObj instanceof List<?> assets) {
            for (Object entry : assets) {
                if (!(entry instanceof Map<?, ?> asset)) {
                    continue;
                }
                String assetName = str(asset.get("name"));
                String url = str(asset.get("browser_download_url"));
                if (assetName.isEmpty() || url.isEmpty()) {
                    continue;
                }
                String digest = str(asset.get("digest"));
                String hash = digest.matches("sha256:[a-fA-F0-9]{64}") ? digest.substring("sha256:".length()) : null;
                long size = asset.get("size") instanceof Number bytes ? bytes.longValue() : -1L;
                assetDetails.put(assetName, new AssetDetails(hash, size));
                if (assetName.equals("SHA256SUMS.txt")) {
                    checksumsUrl = url;
                } else if (assetName.endsWith(wantedExt)) {
                    installerUrl = url;
                    installerName = assetName;
                } else if (assetName.endsWith("-sdk.zip")) {
                    sdkZipUrl = url;
                    sdkZipName = assetName;
                } else if (assetName.endsWith(".jar") && !assetName.endsWith("-sources.jar")) {
                    jarUrl = url;
                    jarName = assetName;
                }
            }
        }
        return new ReleaseInfo(tag, version, name, notes, htmlUrl, sdkZipUrl, sdkZipName,
                jarUrl, jarName, installerUrl, installerName, checksumsUrl, assetDetails);
    }

    /** Parses {@code SHA256SUMS.txt} lines ({@code <hex>  <filename>}) into a filename-to-hash map. */
    public static Map<String, String> parseChecksums(String text) {
        Map<String, String> map = new LinkedHashMap<>();
        if (text == null) {
            return map;
        }
        for (String line : text.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String[] parts = trimmed.split("\\s+", 2);
            if (parts.length == 2) {
                String file = parts[1].startsWith("*") ? parts[1].substring(1) : parts[1];
                map.put(file.trim(), parts[0].trim().toLowerCase(Locale.ROOT));
            }
        }
        return map;
    }

    /** Computes the lowercase hex SHA-256 digest of a file. */
    public static String sha256(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            try (InputStream in = Files.newInputStream(file)) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            byte[] hash = digest.digest();
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format(Locale.ROOT, "%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    // --- Preferences ------------------------------------------------------------------------------------------

    public static boolean isAutoCheckEnabled() {
        return isAutoCheckEnabled(PREFS_FILE);
    }

    static boolean isAutoCheckEnabled(Path file) {
        return Boolean.parseBoolean(loadPrefs(file).getProperty("autoCheck", "true"));
    }

    public static void setAutoCheckEnabled(boolean enabled) {
        Properties props = loadPrefs(PREFS_FILE);
        props.setProperty("autoCheck", Boolean.toString(enabled));
        savePrefs(PREFS_FILE, props);
    }

    public static String skippedVersion() {
        return skippedVersion(PREFS_FILE);
    }

    static String skippedVersion(Path file) {
        return loadPrefs(file).getProperty("skippedVersion", "").trim();
    }

    public static void skipVersion(String version) {
        skipVersion(PREFS_FILE, version);
    }

    static void skipVersion(Path file, String version) {
        Properties props = loadPrefs(file);
        props.setProperty("skippedVersion", EngineVersion.normalize(version));
        savePrefs(file, props);
    }

    private static Properties loadPrefs(Path file) {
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

    private static void savePrefs(Path file, Properties props) {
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

    private static String str(Object value) {
        return value == null ? "" : value.toString();
    }
}
