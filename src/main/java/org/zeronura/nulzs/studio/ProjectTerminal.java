package org.zeronura.nulzs.studio;

import com.jediterm.core.util.TermSize;
import com.jediterm.terminal.CursorShape;
import com.jediterm.terminal.ProcessTtyConnector;
import com.jediterm.terminal.RequestOrigin;
import com.jediterm.terminal.TerminalDisplay;
import com.jediterm.terminal.TerminalOutputStream;
import com.jediterm.terminal.TtyBasedArrayDataStream;
import com.jediterm.terminal.emulator.JediEmulator;
import com.jediterm.terminal.emulator.mouse.MouseFormat;
import com.jediterm.terminal.emulator.mouse.MouseMode;
import com.jediterm.terminal.model.JediTerminal;
import com.jediterm.terminal.model.StyleState;
import com.jediterm.terminal.model.TerminalSelection;
import com.jediterm.terminal.model.TerminalTextBuffer;
import com.pty4j.PtyProcess;
import com.pty4j.PtyProcessBuilder;
import com.pty4j.WinSize;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One interactive PTY for the current project. The reader and writer never block the Studio render loop. */
final class ProjectTerminal implements AutoCloseable, TerminalDisplay, TerminalOutputStream {
    enum Tool {
        SHELL("Shell", ""), CODEX("Codex", "codex"), CLAUDE("Claude Code", "claude");

        final String title;
        final String command;

        Tool(String title, String command) {
            this.title = title;
            this.command = command;
        }

        String[] launchCommand() {
            if (System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows")) {
                String shell = System.getenv().getOrDefault("ComSpec", "cmd.exe");
                return this == SHELL ? new String[]{shell, "/d"} : new String[]{shell, "/d", "/c", command};
            }
            String shell = System.getenv().getOrDefault("SHELL", "/bin/sh");
            return this == SHELL ? new String[]{shell, "-l"} : new String[]{shell, "-lic", "exec " + command};
        }
    }

    final TerminalTextBuffer buffer;
    final JediTerminal terminal;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());
    private final CountDownLatch ready = new CountDownLatch(1);
    private volatile ProcessTtyConnector connection;
    private PtyProcess process;
    private volatile boolean closed;
    volatile boolean finished;
    volatile boolean cursorVisible = true;
    volatile boolean bracketedPaste;
    volatile String status = "Starting...";
    private volatile String title = "";

    ProjectTerminal(Path directory, Tool tool, int columns, int rows) {
        StyleState style = new StyleState();
        buffer = new TerminalTextBuffer(columns, rows, style, 3000);
        terminal = new JediTerminal(this, buffer, style);
        terminal.setTerminalOutput(this);
        Thread.ofPlatform().daemon().name("Studio terminal reader").start(() -> run(directory, tool, columns, rows));
    }

    private void run(Path directory, Tool tool, int columns, int rows) {
        var environment = new HashMap<>(System.getenv());
        environment.put("TERM", "xterm-256color");
        var builder = new PtyProcessBuilder(tool.launchCommand()).setEnvironment(environment)
                .setDirectory(directory.toAbsolutePath().normalize().toString()).setUseWinConPty(true)
                .setInitialColumns(columns).setInitialRows(rows);
        try {
            PtyProcess child = builder.start();
            var tty = new ProcessTtyConnector(child, StandardCharsets.UTF_8) {
                @Override public String getName() { return tool.title; }
            };
            synchronized (this) {
                process = child;
                connection = tty;
                if (closed) return;
                child.setWinSize(new WinSize(buffer.getWidth(), buffer.getHeight()));
                status = tool.title;
                ready.countDown();
            }
            var emulator = new JediEmulator(new TtyBasedArrayDataStream(tty), terminal);
            while (emulator.hasNext()) emulator.next();
            int code = child.waitFor();
            if (closed) return;
            status = code == 127 || code == 9009 ? "Command unavailable. Install " + tool.title + " on your PATH."
                    : tool.title + " exited (" + code + ")";
        } catch (Exception | LinkageError e) {
            if (!closed) status = "Terminal error: " + e.getMessage();
        } finally {
            close();
            finished = true;
        }
    }

    void resize(int columns, int rows) {
        if (closed || (columns == buffer.getWidth() && rows == buffer.getHeight())) return;
        terminal.resize(new TermSize(columns, rows), RequestOrigin.User);
        synchronized (this) {
            if (!closed && process != null && process.isAlive()) {
                try {
                    process.setWinSize(new WinSize(columns, rows));
                } catch (IllegalStateException e) {
                    status = "Could not resize terminal: " + e.getMessage();
                }
            }
        }
    }

    @Override public synchronized void sendBytes(byte[] bytes, boolean userInput) {
        if (closed || bytes == null || bytes.length == 0) return;
        writer.execute(() -> {
            try {
                ready.await();
                var target = connection;
                if (target != null) target.write(bytes);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException e) {
                if (!closed) status = "Terminal input failed: " + e.getMessage();
            }
        });
    }

    @Override public void sendString(String text, boolean userInput) {
        sendBytes(text.getBytes(StandardCharsets.UTF_8), userInput);
    }

    @Override public synchronized void close() {
        closed = true;
        writer.shutdownNow();
        if (connection != null) {
            if (process.isAlive()) {
                ProcessHandle.of(process.pid()).ifPresent(handle -> handle.descendants().forEach(ProcessHandle::destroy));
            }
            connection.close();
            if (process.isAlive()) process.destroyForcibly();
            connection = null;
        }
    }

    // The dock reads cursor position, styled cells and scrollback directly from the terminal model.
    @Override public void setCursorVisible(boolean visible) { cursorVisible = visible; }
    @Override public void setBracketedPasteMode(boolean enabled) { bracketedPaste = enabled; }
    @Override public String getWindowTitle() { return title; }
    @Override public void setWindowTitle(String title) { this.title = title; }
    @Override public boolean ambiguousCharsAreDoubleWidth() { return false; }
    @Override public TerminalSelection getSelection() { return null; }
    @Override public void setCursor(int x, int y) {}
    @Override public void setCursorShape(CursorShape shape) {}
    @Override public void scrollArea(int top, int size, int dy) {}
    @Override public void useAlternateScreenBuffer(boolean active) {}
    @Override public void terminalMouseModeSet(MouseMode mode) {}
    @Override public void setMouseFormat(MouseFormat format) {}
    @Override public void beep() {}
}
