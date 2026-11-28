package org.zeronura.nulzs.core;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class AppUpdaterTest {

    @Test
    void retriesTimedOutRequest() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var attempts = new AtomicInteger();
        server.createContext("/", exchange -> {
            if (attempts.incrementAndGet() == 1) return; // Leave the first request unanswered.
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try (var client = HttpClient.newHttpClient()) {
            var uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            var request = HttpRequest.newBuilder(uri).timeout(Duration.ofMillis(500)).build();
            assertEquals(200, new AppUpdater().sendWithRetry(client, request,
                    HttpResponse.BodyHandlers.discarding(), "Connecting").statusCode());
            assertEquals(2, attempts.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void usesAssetDigestAndPreservesPreviousDownloadOnMismatch(@TempDir Path dir) throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var attempts = new AtomicInteger();
        server.createContext("/app", exchange -> {
            int status = attempts.incrementAndGet() == 1 ? 503 : 200;
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
        try (var client = HttpClient.newHttpClient()) {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            String json = """
                    {"tag_name":"v1","assets":[
                      {"name":"app.jar","browser_download_url":"%s/app","digest":"sha256:%s"},
                      {"name":"SHA256SUMS.txt","browser_download_url":"%s/missing"}]}
                    """;
            Path target = dir.resolve("app.jar");
            Files.createFile(target);
            String digest = UpdateChecker.sha256(target);
            var update = new AppUpdater();
            var release = UpdateChecker.parseReleaseJson(json.formatted(base, digest, base));
            assertEquals(target, update.downloadVerified(client, release, dir));
            assertEquals(2, attempts.get());

            Files.writeString(target, "prior package");
            var mismatched = UpdateChecker.parseReleaseJson(json.formatted(base, "0".repeat(64), base));
            IOException failure = assertThrows(IOException.class, () -> update.downloadVerified(client, mismatched, dir));
            assertTrue(failure.getMessage().contains("Checksum mismatch"));
            assertEquals("prior package", Files.readString(target));
            try (var files = Files.list(dir)) {
                assertEquals(1, files.count());
            }
        } finally {
            server.stop(0);
        }
    }
}
