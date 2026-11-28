package org.zeronura.nulzs.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UpdateCheckerTest {

    @Test
    void parsesGitHubReleaseJsonAndPreferredSdkAsset() {
        String json = """
                {
                  "tag_name": "v0.2.0",
                  "name": "Ryu3D v0.2.0",
                  "body": "## What's New\\r\\n- Faster renderer\\r\\n- Auto updater",
                  "html_url": "https://github.com/tanmaysinghx/Ryu3D/releases/tag/v0.2.0",
                  "assets": [
                    {
                      "name": "ryu3d-0.2.0-sources.jar",
                      "browser_download_url": "https://example.com/ryu3d-0.2.0-sources.jar"
                    },
                    {
                      "name": "ryu3d-0.2.0.jar",
                      "browser_download_url": "https://example.com/ryu3d-0.2.0.jar"
                    },
                    {
                      "name": "ryu3d-0.2.0-sdk.zip",
                      "browser_download_url": "https://example.com/ryu3d-0.2.0-sdk.zip"
                    },
                    {
                      "name": "SHA256SUMS.txt",
                      "browser_download_url": "https://example.com/SHA256SUMS.txt"
                    }
                  ]
                }
                """;
        UpdateChecker.ReleaseInfo info = UpdateChecker.parseReleaseJson(json);
        assertEquals("v0.2.0", info.tag());
        assertEquals("0.2.0", info.version());
        assertEquals("Ryu3D v0.2.0", info.name());
        assertTrue(info.notes().contains("Auto updater"));
        assertEquals("ryu3d-0.2.0-sdk.zip", info.preferredAssetName());
        assertEquals("https://example.com/ryu3d-0.2.0-sdk.zip", info.preferredAssetUrl());
        assertEquals("https://example.com/SHA256SUMS.txt", info.checksumsUrl());
    }

    @Test
    void parsesChecksumsAndVerifiesSha256(@TempDir Path dir) throws IOException {
        Path sample = dir.resolve("ryu3d-test.zip");
        Files.writeString(sample, "hello ryu3d");
        String hash = UpdateChecker.sha256(sample);

        String sums = hash + "  ryu3d-test.zip\n"
                + "deadbeef  other.jar\n";
        Map<String, String> parsed = UpdateChecker.parseChecksums(sums);
        assertEquals(hash, parsed.get("ryu3d-test.zip"));
        assertEquals("deadbeef", parsed.get("other.jar"));
    }

    @Test
    void persistsSkippedVersion(@TempDir Path dir) {
        Path prefs = dir.resolve("update.properties");
        assertEquals("", UpdateChecker.skippedVersion(prefs));
        UpdateChecker.skipVersion(prefs, "v0.2.0");
        assertEquals("0.2.0", UpdateChecker.skippedVersion(prefs));
        assertTrue(UpdateChecker.isAutoCheckEnabled(prefs));
    }

    @Test
    void persistsTermsAgreement(@TempDir Path dir) {
        Path prefs = dir.resolve("update.properties");
        assertFalse(TermsAgreement.isAccepted(prefs));
        TermsAgreement.accept(prefs);
        assertTrue(TermsAgreement.isAccepted(prefs));
    }
}
