package org.zeronura.nulzs.core;

import org.zeronura.nulzs.core.UpdateChecker.ReleaseInfo;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Downloads, verifies, and applies a GitHub Release update in the background, then restarts Ryu3D after exit.
 */
public final class AppUpdater {

    public enum State {
        IDLE, DOWNLOADING, VERIFYING, APPLYING, FAILED
    }

    private volatile State state = State.IDLE;
    private volatile float progress;
    private volatile long downloadedBytes;
    private volatile long totalBytes;
    private volatile String statusText = "";
    private volatile String errorMessage;
    private volatile boolean cancelled;

    public State state() {
        return state;
    }

    public float progress() {
        return progress;
    }

    public long downloadedBytes() {
        return downloadedBytes;
    }

    public long totalBytes() {
        return totalBytes;
    }

    public String statusText() {
        return statusText;
    }

    public String errorMessage() {
        return errorMessage;
    }

    public boolean busy() {
        return state == State.DOWNLOADING || state == State.VERIFYING || state == State.APPLYING;
    }

    public void cancel() {
        cancelled = true;
    }

    public void reset() {
        progress = 0f;
        downloadedBytes = 0L;
        totalBytes = 0L;
        statusText = "";
        errorMessage = null;
        cancelled = false;
        state = State.IDLE;
    }

    /**
     * Starts downloading and verifying {@code release}, then spawns a detached updater script and invokes
     * {@code onReadyToExit} so the running application can quit and be relaunched.
     */
    public void start(ReleaseInfo release, List<String> relaunchArgs, Runnable onReadyToExit) {
        if (busy()) {
            return;
        }
        cancelled = false;
        errorMessage = null;
        progress = 0f;
        downloadedBytes = 0L;
        totalBytes = 0L;
        state = State.DOWNLOADING;
        statusText = "Connecting to GitHub...";

        Thread thread = new Thread(() -> {
            try {
                runUpdate(release, relaunchArgs, onReadyToExit);
            } catch (Exception e) {
                if (cancelled) {
                    reset();
                } else {
                    errorMessage = e.getMessage() == null ? e.toString() : e.getMessage();
                    statusText = "Update failed";
                    state = State.FAILED;
                }
            }
        }, "ryu3d-updater");
        thread.setDaemon(true);
        thread.start();
    }

    private void runUpdate(ReleaseInfo release, List<String> relaunchArgs, Runnable onReadyToExit)
            throws IOException, InterruptedException {
        String assetUrl = release.preferredAssetUrl();
        String assetName = release.preferredAssetName();
        if (assetUrl == null || assetName == null) {
            throw new IOException("Release " + release.tag() + " has no downloadable package");
        }

        Path stageDir = WorkspacePaths.resolve("saves", "updates", release.version()).toAbsolutePath();
        Files.createDirectories(stageDir);

        Path targetFile;
        try (HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build()) {
            targetFile = downloadVerified(client, release, stageDir);
        }
        if (cancelled) {
            reset();
            return;
        }

        state = State.APPLYING;
        statusText = "Preparing restart...";
        if (assetName.endsWith(".dmg")) {
            new ProcessBuilder("open", targetFile.toString()).start();
        } else if (assetName.endsWith(".exe")) {
            new ProcessBuilder("cmd.exe", "/c", "start", "", targetFile.toString()).start();
        } else {
            Path appDir = Path.of("").toAbsolutePath();
            launchDetachedUpdater(stageDir, appDir, targetFile, assetName, relaunchArgs);
        }
        statusText = "Restarting Ryu3D...";
        if (onReadyToExit != null) {
            onReadyToExit.run();
        }
    }

    Path downloadVerified(HttpClient client, ReleaseInfo release, Path stageDir)
            throws IOException, InterruptedException {
        String assetName = release.preferredAssetName();
        var details = release.assetDetails().get(assetName);
        String expectedHash = details == null ? null : details.sha256();
        Path partial = Files.createTempFile(stageDir, "download-", ".part");
        try {
            if (expectedHash == null && release.checksumsUrl() != null) {
                fetchFile(client, release.checksumsUrl(), "Fetching checksums", partial, -1);
                expectedHash = UpdateChecker.parseChecksums(Files.readString(partial)).get(assetName);
            }
            fetchFile(client, release.preferredAssetUrl(), "Downloading " + assetName, partial,
                    details == null ? -1 : details.size());
            if (cancelled) {
                throw new InterruptedException();
            }
            if (expectedHash != null) {
                state = State.VERIFYING;
                statusText = "Verifying SHA-256 checksum...";
                if (!expectedHash.equalsIgnoreCase(UpdateChecker.sha256(partial))) {
                    throw new IOException("Checksum mismatch for " + assetName);
                }
            }
            Path destination = stageDir.resolve(assetName);
            return Files.move(partial, destination, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(partial);
        }
    }

    <T> HttpResponse<T> sendWithRetry(HttpClient client, HttpRequest request,
                                      HttpResponse.BodyHandler<T> handler, String stage)
            throws IOException, InterruptedException {
        for (int attempt = 1; ; attempt++) {
            if (cancelled) {
                throw new InterruptedException();
            }
            statusText = stage + (attempt == 1 ? "..." : " (attempt " + attempt + " of 3)...");
            try {
                HttpResponse<T> response = client.send(request, handler);
                int status = response.statusCode();
                if (status >= 200 && status < 300) {
                    return response;
                }
                if (response.body() instanceof InputStream stream) {
                    stream.close();
                }
                if (attempt == 3 || (status != 502 && status != 503 && status != 504)) {
                    throw new IOException(stage + " failed (HTTP " + status + ")");
                }
            } catch (HttpTimeoutException e) {
                if (attempt == 3) {
                    throw new IOException(stage + " timed out", e);
                }
            }
            Thread.sleep(500L * attempt);
        }
    }

    private void fetchFile(HttpClient client, String url, String stage, Path destination, long expectedSize)
            throws IOException, InterruptedException {
        if (cancelled) throw new InterruptedException();
        progress = 0f;
        downloadedBytes = 0;
        totalBytes = expectedSize;
        statusText = stage + "...";
        if (System.getProperty("os.name", "").startsWith("Mac") && url.startsWith("https://")
                && Files.isExecutable(Path.of("/usr/bin/curl"))) {
            fetchOnMac(url, destination);
            return;
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMinutes(5))
                .header("User-Agent", "Ryu3D/" + EngineVersion.current())
                .GET().build();
        HttpResponse<InputStream> res = sendWithRetry(client, req, HttpResponse.BodyHandlers.ofInputStream(), stage);
        long length = res.headers().firstValueAsLong("Content-Length").orElse(-1L);
        totalBytes = length;
        downloadedBytes = 0L;
        statusText = stage + "...";

        byte[] buffer = new byte[16384];
        try (InputStream in = res.body(); OutputStream out = Files.newOutputStream(destination)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (cancelled) {
                    throw new InterruptedException();
                }
                out.write(buffer, 0, read);
                downloadedBytes += read;
                if (length > 0) {
                    progress = Math.clamp(downloadedBytes / (float) length, 0f, 1f);
                }
            }
        }
        progress = 1f;
    }

    private void fetchOnMac(String url, Path destination) throws IOException, InterruptedException {
        Process transfer = new ProcessBuilder("/usr/bin/curl", "--disable", "--fail", "--silent",
                "--location", "--proto", "=https", "--proto-redir", "=https", "--connect-timeout", "20",
                "--max-time", "300", "--retry", "2", "--output", destination.toString(), "--", url)
                .start();
        try {
            while (!transfer.waitFor(150, TimeUnit.MILLISECONDS)) {
                if (cancelled) throw new InterruptedException();
                downloadedBytes = Files.size(destination);
                if (totalBytes > 0) progress = Math.clamp(downloadedBytes / (float) totalBytes, 0f, 1f);
            }
            if (transfer.exitValue() == 28) throw new IOException("Download timed out");
            if (transfer.exitValue() != 0) throw new IOException("Download failed (curl " + transfer.exitValue() + ")");
            downloadedBytes = Files.size(destination);
            progress = 1f;
        } finally {
            if (transfer.isAlive()) transfer.destroyForcibly().waitFor();
        }
    }

    private static void launchDetachedUpdater(Path stageDir, Path appDir, Path archive, String assetName,
                                              List<String> relaunchArgs) throws IOException {
        long pid = ProcessHandle.current().pid();
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        StringBuilder argsJoined = new StringBuilder();
        for (String arg : relaunchArgs) {
            if (!argsJoined.isEmpty()) argsJoined.append(' ');
            argsJoined.append('"').append(arg.replace("\"", "\\\"")).append('"');
        }

        if (windows) {
            Path script = stageDir.resolve("apply-update.bat");
            String body = "@echo off\r\n"
                    + ":waitloop\r\n"
                    + "tasklist /FI \"PID eq " + pid + "\" 2>NUL | find /I \"" + pid + "\" >NUL\r\n"
                    + "if not errorlevel 1 (\r\n"
                    + "  timeout /t 1 /nobreak >NUL\r\n"
                    + "  goto waitloop\r\n"
                    + ")\r\n"
                    + (assetName.endsWith(".zip")
                        ? "powershell -NoProfile -Command \"Expand-Archive -Force -Path '" + archive + "' -DestinationPath '" + stageDir.resolve("unpacked") + "'\"\r\n"
                          + "xcopy /E /Y /I \"" + stageDir.resolve("unpacked") + "\\*\\*\" \"" + appDir + "\\\" >NUL\r\n"
                        : "copy /Y \"" + archive + "\" \"" + appDir.resolve(assetName) + "\" >NUL\r\n")
                    + "cd /d \"" + appDir + "\"\r\n"
                    + "start \"\" sh engine " + argsJoined + "\r\n";
            Files.writeString(script, body, StandardCharsets.UTF_8);
            new ProcessBuilder("cmd.exe", "/c", "start", "/b", "", script.toString())
                    .directory(appDir.toFile())
                    .start();
        } else {
            Path script = stageDir.resolve("apply-update.sh");
            String extractCmd = assetName.endsWith(".zip")
                    ? "rm -rf \"" + stageDir.resolve("unpacked") + "\" && mkdir -p \"" + stageDir.resolve("unpacked") + "\"\n"
                      + "unzip -oq \"" + archive + "\" -d \"" + stageDir.resolve("unpacked") + "\"\n"
                      + "cp -R \"" + stageDir.resolve("unpacked") + "\"/*/* \"" + appDir + "/\"\n"
                    : "cp -f \"" + archive + "\" \"" + appDir.resolve(assetName) + "\"\n";
            String relaunchCmd = Files.isRegularFile(appDir.resolve("engine"))
                    ? "nohup \"" + appDir.resolve("engine") + "\" " + argsJoined + " >/dev/null 2>&1 &\n"
                    : "nohup java -jar \"" + appDir.resolve(assetName) + "\" " + argsJoined + " >/dev/null 2>&1 &\n";
            String body = "#!/usr/bin/env sh\n"
                    + "while kill -0 " + pid + " 2>/dev/null; do sleep 0.25; done\n"
                    + extractCmd
                    + "cd \"" + appDir + "\"\n"
                    + relaunchCmd;
            Files.writeString(script, body, StandardCharsets.UTF_8);
            script.toFile().setExecutable(true);
            new ProcessBuilder("sh", script.toString())
                    .directory(appDir.toFile())
                    .start();
        }
    }

    /** Formats a byte count cleanly (e.g. {@code 4.2 MB}). */
    public static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
