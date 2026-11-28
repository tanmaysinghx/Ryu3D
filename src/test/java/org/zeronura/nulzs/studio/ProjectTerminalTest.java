package org.zeronura.nulzs.studio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.zeronura.nulzs.project.ProjectCreator;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

class ProjectTerminalTest {
    @TempDir Path temp;

    @Test
    void shellCanCreateGameFilesInTheSelectedProjectAndReportItsExit() throws Exception {
        var project = new ProjectCreator(temp.resolve("Game Projects"), null).createSceneProject("CoinHunt", "");
        Path folder = project.directory();
        String guide = Files.readString(folder.resolve("AGENTS.md"));
        assertTrue(guide.contains("org.zeronura.games.coinhunt.scripts"));
        assertTrue(guide.contains("assets/scenes/Main.scene"));
        assertEquals("@AGENTS.md", Files.readString(folder.resolve("CLAUDE.md")).trim());

        try (var session = new ProjectTerminal(folder, ProjectTerminal.Tool.SHELL, 90, 20)) {
            session.resize(80, 15);
            assertEquals(80, session.buffer.getWidth());
            String command = System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows")
                    ? "echo collectible> assets/game.txt" : "printf 'collectible' > assets/game.txt";
            session.sendString(command + "\r", true);
            await(() -> Files.isRegularFile(folder.resolve("assets/game.txt")));
            session.sendString("echo game-ready\r", true);
            session.sendString("exit 0\r", true);
            await(() -> session.finished);
            assertEquals("collectible", Files.readString(folder.resolve("assets/game.txt")).trim());
            assertTrue(session.buffer.getScreenLines().contains("game-ready"));
            assertEquals("Shell exited (0)", session.status);
        }
    }

    private static void await(BooleanSupplier condition) {
        assertTimeoutPreemptively(Duration.ofSeconds(12), () -> {
            while (!condition.getAsBoolean()) Thread.sleep(20);
        });
    }
}
