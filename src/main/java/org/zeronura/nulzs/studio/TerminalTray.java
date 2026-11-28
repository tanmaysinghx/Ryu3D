package org.zeronura.nulzs.studio;

import com.jediterm.core.input.InputEvent;
import com.jediterm.core.input.KeyEvent;
import com.jediterm.terminal.TerminalColor;
import com.jediterm.terminal.TextStyle.Option;
import com.jediterm.terminal.emulator.ColorPaletteImpl;
import org.zeronura.nulzs.graphics2d.Color;
import org.zeronura.nulzs.input.Input;
import org.zeronura.nulzs.input.Key;
import org.zeronura.nulzs.ui.Rect;
import org.zeronura.nulzs.ui.Typeface;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SUPER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SUPER;

final class TerminalTray {
    private static final float SCALE = 1.40f;
    private static final float ROW = 17f;
    private final StudioScene studio;
    private ProjectTerminal session;
    private int scrollBack;

    TerminalTray(StudioScene studio) {
        this.studio = studio;
    }

    void close() {
        if (session != null) session.close();
    }

    void draw(Ui ui, Rect area) {
        Rect bar = new Rect(area.x(), area.y(), area.width(), 29f);
        Rect body = new Rect(area.x(), area.y() + bar.height(), area.width(), Math.max(0, area.height() - bar.height()));
        ui.fill(bar, Theme.PANEL_HEADER);
        ui.fill(body, Theme.FIELD);
        ui.hline(area.x(), body.y() - 1, area.width(), Theme.BORDER);
        float cell = ui.gui.textWidth("M", SCALE, Typeface.MONO);
        int columns = Math.max(8, (int) ((body.width() - 12) / cell));
        int rows = Math.max(2, (int) ((body.height() - 6) / ROW));
        float x = bar.x() + 6;
        if (session == null || session.finished) {
            for (var tool : ProjectTerminal.Tool.values()) {
                float width = ui.width(tool.title) + 18;
                if (ui.button("terminal:" + tool.name(), tool.title, new Rect(x, bar.y() + 3, width, 22))) {
                    session = new ProjectTerminal(studio.project.directory(), tool, columns, rows);
                    scrollBack = 0;
                    studio.setFocus(StudioScene.Focus.TERMINAL);
                    break;
                }
                x += width + 4;
            }
        } else {
            float width = ui.width("Stop") + 18;
            if (ui.button("terminalStop", "Stop", new Rect(x, bar.y() + 3, width, 22))) {
                session.status = "Stopped";
                close();
            }
            x += width + 6;
        }
        String label = (session == null ? "" : session.status + "   ") + studio.project.directory();
        ui.textIn(ui.fit(label, Math.max(0, bar.x() + bar.width() - x - 6), Theme.SMALL_SCALE),
                bar, x, Theme.SMALL_SCALE, Theme.TEXT_MUTED);
        if (session == null) {
            ui.textIn("Start a shell or coding agent in this game project.", new Rect(body.x(), body.y(), body.width(), 32),
                    body.x() + 9, Theme.SMALL_SCALE, Theme.TEXT_MUTED);
            return;
        }
        session.resize(columns, rows);
        if (ui.pressed(body)) studio.setFocus(StudioScene.Focus.TERMINAL);
        boolean focused = studio.focus() == StudioScene.Focus.TERMINAL && !ui.modal() && !ui.anyPopup() && !ui.typing();
        if (focused && !session.finished && keyboard(ui.input)) scrollBack = 0;
        if (ui.takeScroll(body)) scrollBack += Math.round(ui.input.scroll() * 3);
        ui.gui.pushClip(body);
        session.buffer.lock();
        try {
            scrollBack = Math.clamp(scrollBack, 0, session.buffer.getHistoryLinesCount());
            int visible = Math.min(rows, session.buffer.getHeight());
            for (int row = 0; row < visible; row++) {
                float left = body.x() + 6;
                float top = body.y() + 3 + row * ROW;
                var line = session.buffer.getLine(row - scrollBack);
                for (var entry : line.getEntries()) {
                    var chars = entry.getText();
                    var style = entry.getStyle();
                    boolean inverse = style.hasOption(Option.INVERSE);
                    Color fore = color(style.getForeground(), Theme.TEXT);
                    Color back = color(style.getBackground(), Theme.FIELD);
                    if (inverse || style.getBackground() != null) {
                        ui.fill(new Rect(left, top, cell * chars.length(), ROW), inverse ? fore : back);
                    }
                    if (!chars.isNul() && !style.hasOption(Option.HIDDEN)) {
                        ui.gui.text(chars.toString(), left, top, SCALE, inverse ? back : fore, Typeface.MONO);
                    }
                    left += cell * chars.length();
                }
            }
            if (focused && !session.finished && session.cursorVisible && scrollBack == 0) {
                float left = body.x() + 6 + (session.terminal.getCursorX() - 1) * cell;
                float top = body.y() + 3 + session.terminal.getCursorY() * ROW - 2;
                ui.fill(new Rect(left, top, cell, 2), Theme.TEXT);
            }
        } finally {
            session.buffer.unlock();
            ui.gui.popClip();
        }
    }

    private static Color color(TerminalColor value, Color fallback) {
        return value == null ? fallback : Color.rgb(ColorPaletteImpl.XTERM_PALETTE.getForeground(value).getRGB());
    }

    private boolean keyboard(Input input) {
        boolean command = input.isKeyDown(GLFW_KEY_LEFT_SUPER) || input.isKeyDown(GLFW_KEY_RIGHT_SUPER);
        boolean ctrl = input.ctrlDown();
        if ((command || ctrl && input.shiftDown()) && input.isKeyPressed(Key.V)) {
            String text = input.clipboard().replace("\r\n", "\n");
            if (session.bracketedPaste) text = "\033[200~" + text + "\033[201~";
            session.sendString(text, true);
            return true;
        }
        if (command) return false;
        int modifiers = input.shiftDown() ? InputEvent.SHIFT_DOWN_MASK : 0;
        if (ctrl) modifiers |= InputEvent.CTRL_DOWN_MASK;
        if (input.altDown()) modifiers |= InputEvent.ALT_DOWN_MASK;
        String text = input.typedText();
        if (!ctrl && !text.isEmpty()) session.sendString(text, true);
        for (int key = Key.A; ctrl && key <= Key.Z; key++) {
            if (input.isKeyTyped(key)) {
                session.sendBytes(new byte[]{(byte) (key - Key.A + 1)}, true);
                return true;
            }
        }
        for (int[] mapping : SPECIAL_KEYS) {
            if (input.isKeyTyped(mapping[0])) {
                byte[] sequence = session.terminal.getCodeForKey(mapping[1], modifiers);
                if (sequence == null && (mapping[0] == Key.TAB || mapping[0] == Key.ESCAPE)) {
                    sequence = new byte[]{(byte) mapping[1]};
                }
                session.sendBytes(sequence, true);
                return true;
            }
        }
        return !text.isEmpty();
    }

    private static final int[][] SPECIAL_KEYS = {
            {Key.ENTER, KeyEvent.VK_ENTER}, {Key.ESCAPE, KeyEvent.VK_ESCAPE}, {Key.BACKSPACE, KeyEvent.VK_BACK_SPACE},
            {Key.TAB, KeyEvent.VK_TAB}, {Key.DELETE, KeyEvent.VK_DELETE}, {Key.LEFT, KeyEvent.VK_LEFT},
            {Key.RIGHT, KeyEvent.VK_RIGHT}, {Key.UP, KeyEvent.VK_UP}, {Key.DOWN, KeyEvent.VK_DOWN},
            {Key.HOME, KeyEvent.VK_HOME}, {Key.END, KeyEvent.VK_END}, {Key.PAGE_UP, KeyEvent.VK_PAGE_UP},
            {Key.PAGE_DOWN, KeyEvent.VK_PAGE_DOWN}
    };
}
