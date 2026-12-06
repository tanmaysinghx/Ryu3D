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
    private static final Color BACKDROP = Color.rgb(0x0B0D11);
    private static final Color TITLE = Color.rgb(0xECEEF2);
    private static final Color STATUS = Color.rgb(0x8D95A3);

    private StartupSplash() {
    }

    static void show(Window window, Input input, String message) {
        Gui gui = new Gui(input);
        Texture outline = null;
        Texture background = null;
        try {
            outline = Branding.loadMark();
            background = Branding.loadSplashBackground();
            draw(gui, window.getWidth(), window.getHeight(), outline, background, message, 0f);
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
                    draw(gui, window.getWidth(), window.getHeight(), outline, background, message, progress);
                    window.swapBuffers();
                } else {
                    glfwWaitEventsTimeout(0.05);
                }
                if (progress >= 1f) {
                    break;
                }
            }
        } finally {
            if (background != null) {
                background.delete();
            }
            if (outline != null) {
                outline.delete();
            }
            gui.delete();
        }
    }

    static void draw(Gui gui, int width, int height, Texture outline, String message, float progress) {
        draw(gui, width, height, outline, null, message, progress);
    }

    static void draw(Gui gui, int width, int height, Texture outline, Texture background, String message, float progress) {
        if (width <= 0 || height <= 0) {
            return;
        }
        boolean culling = glIsEnabled(GL_CULL_FACE);
        glClearColor(BACKDROP.r(), BACKDROP.g(), BACKDROP.b(), 1f);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        gui.beginOverlay(width, height);
        try {
            drawReveal(gui, outline, background, message, progress);
        } finally {
            gui.endOverlay();
            if (!culling) {
                glDisable(GL_CULL_FACE);
            }
        }
    }

    private static void drawReveal(Gui gui, Texture outline, Texture background, String message, float progress) {
        float seconds = (float) (progress * DURATION_SECONDS);
        float unit = Math.min(gui.width() / WIDTH, gui.height() / HEIGHT);
        float centerX = gui.width() * 0.5f;
        float centerY = gui.height() * 0.46f;

        float fadeOut = 1f - 0.30f * ease(7.35f, 8f, seconds);
        if (background != null) {
            drawBackground(gui, background, seconds, fadeOut);
        }

        float settle = ease(0.15f, 4.5f, seconds);
        float size = (178f - 8f * settle) * unit;
        Rect mark = new Rect(centerX - size * 0.5f,
                centerY - size * 0.5f + (1f - settle) * 5f * unit, size, size);
        if (outline != null) {
            drawOutline(gui, outline, mark, seconds, fadeOut);
        } else {
            gui.textCentered("Ryu3D", mark, 3.2f * unit,
                    TITLE.withAlpha(ease(0.15f, 2.8f, seconds) * fadeOut), Typeface.HEADING);
        }

        float wordIn = ease(2.6f, 4.4f, seconds);
        if (wordIn > 0f) {
            float titleScale = 2.0f * unit;
            String title = "Ryu3D";
            float titleW = gui.textWidth(title, titleScale, Typeface.HEADING);
            float wordY = mark.y() + mark.height() + 8f * unit + (1f - wordIn) * 4f * unit;
            gui.text(title, centerX - titleW * 0.5f, wordY, titleScale,
                    TITLE.withAlpha(0.90f * wordIn * fadeOut), Typeface.HEADING);
        }

        float statusOpacity = ease(0.8f, 1.6f, seconds) * (1f - ease(5.9f, 7.2f, seconds));
        if (statusOpacity > 0f) {
            float margin = 16f * unit;
            float statusScale = 9f * unit / gui.textHeight(1f);
            String label = fitMessage(gui, message, gui.width() - 2f * margin, statusScale);
            gui.text(label, margin, gui.height() - margin - gui.textHeight(statusScale), statusScale,
                    STATUS.withAlpha(statusOpacity));
        }

        float barHeight = 1.5f * unit;
        float barY = gui.height() - barHeight;
        gui.rect(0f, barY, gui.width(), barHeight, Color.WHITE.withAlpha(0.06f));
        gui.rect(0f, barY, gui.width() * progress, barHeight, TITLE.withAlpha(0.92f * fadeOut));
    }

    /** Draws a per-release full-bleed background with a gentle zoom-in and dark readability scrim. */
    private static void drawBackground(Gui gui, Texture background, float seconds, float fadeOut) {
        float bgIn = ease(0f, 1.4f, seconds);
        float zoom = 1.04f - 0.04f * ease(0f, (float) DURATION_SECONDS, seconds);
        float viewW = gui.width();
        float viewH = gui.height();
        float texAspect = (float) background.getWidth() / Math.max(1, background.getHeight());
        float viewAspect = viewW / Math.max(1f, viewH);

        float drawW;
        float drawH;
        if (texAspect > viewAspect) {
            drawH = viewH * zoom;
            drawW = drawH * texAspect;
        } else {
            drawW = viewW * zoom;
            drawH = drawW / Math.max(0.01f, texAspect);
        }
        Rect full = new Rect((viewW - drawW) * 0.5f, (viewH - drawH) * 0.5f, drawW, drawH);
        gui.image(background, full, Color.WHITE.withAlpha(0.88f * bgIn * fadeOut));
        // Subtle dark scrim keeps the dragon outline, wordmark, and status text crisp over any artwork.
        gui.rect(0f, 0f, viewW, viewH, BACKDROP.withAlpha(0.42f * bgIn));
    }

    /** A soft sweep picks out the linework of the original transparent dragon. */
    private static void drawOutline(Gui gui, Texture outline, Rect mark, float seconds, float opacity) {
        if (seconds >= 4.4f) {
            gui.image(outline, mark, Color.WHITE.withAlpha(opacity));
            return;
        }
        float front = -0.18f + 1.4f * ease(0.15f, 4.4f, seconds);
        float foundation = 0.08f * ease(0.15f, 1.1f, seconds);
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
