package org.zeronura.nulzs.core;

import org.zeronura.nulzs.Window;
import org.zeronura.nulzs.graphics2d.Color;
import org.zeronura.nulzs.gui.Gui;
import org.zeronura.nulzs.input.Input;
import org.zeronura.nulzs.render.Texture;
import org.zeronura.nulzs.ui.Rect;
import org.zeronura.nulzs.ui.Typeface;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;

/** The editor and Project Hub's startup animation. */
final class StartupSplash {

    // Logical screen units. The framebuffer can be larger on a high-density display.
    static final int WIDTH = 640;
    static final int HEIGHT = 360;
    private static final double DURATION_SECONDS = 8.0;
    private static final Color TITLE = Color.rgb(0xF1F1F2);
    private static final Color STATUS = Color.rgb(0xA3A3A3);

    private StartupSplash() {
    }

    static void show(Window window, Input input, String message) {
        Gui gui = new Gui(input);
        Texture outline = null;
        try {
            outline = Branding.loadMark();
            draw(gui, window.getWidth(), window.getHeight(), outline, message, 0f);
            window.show();
            window.swapBuffers();
            double started = glfwGetTime();
            while (!window.shouldClose()) {
                window.pollEvents();
                if (window.shouldClose()) {
                    break;
                }
                float progress = (float) Math.min(1.0, (glfwGetTime() - started) / DURATION_SECONDS);
                if (window.getWidth() > 0 && window.getHeight() > 0) {
                    draw(gui, window.getWidth(), window.getHeight(), outline, message, progress);
                    window.swapBuffers();
                } else {
                    glfwWaitEventsTimeout(0.05);
                }
                if (progress >= 1f) {
                    break;
                }
            }
        } finally {
            if (outline != null) {
                outline.delete();
            }
            gui.delete();
        }
    }

    static void draw(Gui gui, int width, int height, Texture outline, String message, float progress) {
        if (width <= 0 || height <= 0) {
            return;
        }
        boolean culling = glIsEnabled(GL_CULL_FACE);
        glClearColor(0f, 0f, 0f, 1f);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        gui.beginOverlay(width, height);
        try {
            drawReveal(gui, outline, message, progress);
        } finally {
            gui.endOverlay();
            if (!culling) {
                glDisable(GL_CULL_FACE);
            }
        }
    }

    private static void drawReveal(Gui gui, Texture outline, String message, float progress) {
        float seconds = (float) (progress * DURATION_SECONDS);
        float unit = Math.min(gui.width() / WIDTH, gui.height() / HEIGHT);
        float settle = ease(0.15f, 4.5f, seconds);
        float size = (183f - 9f * settle) * unit;
        Rect mark = new Rect((gui.width() - size) * 0.5f,
                (gui.height() - size) * 0.5f + (1f - settle) * 4f * unit, size, size);
        float opacity = 1f - 0.28f * ease(7.35f, 8f, seconds);
        if (outline != null) {
            drawOutline(gui, outline, mark, seconds, opacity);
        } else {
            gui.textCentered("Ryu3D", mark, 3.2f * unit,
                    TITLE.withAlpha(ease(0.15f, 2.8f, seconds) * opacity), Typeface.HEADING);
        }

        float statusOpacity = ease(0.8f, 1.6f, seconds) * (1f - ease(5.8f, 7.1f, seconds));
        if (statusOpacity > 0f) {
            float margin = 15f * unit;
            float statusScale = 9f * unit / gui.textHeight(1f);
            String label = fitMessage(gui, message, gui.width() - 2f * margin, statusScale);
            gui.text(label, margin, gui.height() - margin - gui.textHeight(statusScale), statusScale,
                    STATUS.withAlpha(statusOpacity));
        }

        float barHeight = 2f * unit;
        gui.rect(0f, gui.height() - barHeight, gui.width() * progress, barHeight, Color.WHITE);
    }

    /** A soft sweep picks out the linework of the original transparent dragon. */
    private static void drawOutline(Gui gui, Texture outline, Rect mark, float seconds, float opacity) {
        if (seconds >= 4.4f) {
            gui.image(outline, mark, Color.WHITE.withAlpha(opacity));
            return;
        }
        float front = -0.18f + 1.4f * ease(0.15f, 4.4f, seconds);
        float foundation = 0.10f * ease(0.15f, 1.1f, seconds);
        int strips = 96;
        for (int i = 0; i < strips; i++) {
            float u = (float) i / strips;
            float end = (float) (i + 1) / strips;
            float distance = front - (u + end) * 0.5f;
            float revealed = ease(-0.12f, 0.12f, distance);
            float alpha = foundation + (1f - foundation) * revealed;
            if (alpha > 0f) {
                float x = mark.x() + mark.width() * u;
                float right = mark.x() + mark.width() * end;
                gui.image(outline, new Rect(x, mark.y(), right - x, mark.height()), u, 0f, end, 1f,
                        Color.WHITE.withAlpha(alpha * opacity));
            }
        }
    }

    private static float ease(float start, float end, float seconds) {
        float t = Math.clamp((seconds - start) / (end - start), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static String fitMessage(Gui gui, String message, float width, float scale) {
        if (gui.textWidth(message, scale) <= width) {
            return message;
        }
        int end = message.length();
        while (end > 0 && gui.textWidth(message.substring(0, end) + "...", scale) > width) {
            end = message.offsetByCodePoints(end, -1);
        }
        return message.substring(0, end) + "...";
    }
}
