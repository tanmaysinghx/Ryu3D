package org.zeronura.nulzs.scene;

import org.zeronura.nulzs.data.Json;
import org.zeronura.nulzs.graphics2d.Color;
import org.zeronura.nulzs.gui.Gui;
import org.zeronura.nulzs.ui.Rect;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A scene's screen-space layout. Positions and sizes use a 1280 × 720 reference frame. */
public final class GameCanvas {
    public enum Page { TITLE, HUD, PAUSE }
    public enum Kind { LABEL, BUTTON, HEALTH_BAR, CALLOUT }
    public enum Action { PLAY, PAUSE, RESUME, RESTART, LOAD_SCENE }
    public enum Anchor {
        TOP_LEFT(0, 0), TOP_RIGHT(1, 0), CENTER(.5f, .5f), BOTTOM_LEFT(0, 1), BOTTOM_RIGHT(1, 1);
        final float x, y;
        Anchor(float x, float y) { this.x = x; this.y = y; }
    }

    public static final class Widget {
        public Page page = Page.HUD;
        public Kind kind = Kind.LABEL;
        public Anchor anchor = Anchor.CENTER;
        public String text = "Label";
        public float x, y;
        public float width = 200, height = 52;
        public Action action = Action.PLAY;
        public String target = "";
        public String binding = "health";
    }

    public Page start = Page.TITLE;
    public final List<Widget> widgets = new ArrayList<>();
    private final Map<String, Float> values = new java.util.HashMap<>();
    private Page page = Page.TITLE;
    private String error = "";

    public Page page() { return page; }
    public void show(Page next) { page = next; error = ""; }
    public boolean blocksSimulation() { return page != Page.HUD; }

    /** Game scripts can drive any number of bars by name. Values are fractions in [0, 1]. */
    public void setValue(String binding, float fraction) {
        if (Float.isFinite(fraction)) values.put(binding, Math.clamp(fraction, 0f, 1f));
    }

    public float value(String binding) { return values.getOrDefault(binding, 1f); }

    public static float scale(Rect view) { return Math.min(view.width() / 1280f, view.height() / 720f); }

    public static Rect bounds(Widget w, Rect view) {
        float scale = scale(view);
        float width = w.width * scale, height = w.height * scale;
        return new Rect(view.x() + (view.width() - width) * w.anchor.x + w.x * scale,
                view.y() + (view.height() - height) * w.anchor.y + w.y * scale, width, height);
    }

    public static GameCanvas starter(String title) {
        GameCanvas c = new GameCanvas();
        c.add(Page.TITLE, Kind.LABEL, title, Anchor.CENTER, 0, -54, 620, 76);
        c.add(Page.TITLE, Kind.BUTTON, "Play", Anchor.CENTER, 0, 42, 210, 54).action = Action.PLAY;
        c.add(Page.HUD, Kind.HEALTH_BAR, "Health", Anchor.TOP_LEFT, 24, 24, 210, 52);
        c.add(Page.HUD, Kind.BUTTON, "Pause", Anchor.TOP_RIGHT, -24, 24, 100, 42).action = Action.PAUSE;
        c.add(Page.PAUSE, Kind.LABEL, "Paused", Anchor.CENTER, 0, -80, 480, 76);
        c.add(Page.PAUSE, Kind.BUTTON, "Resume", Anchor.CENTER, 0, 8, 210, 50).action = Action.RESUME;
        c.add(Page.PAUSE, Kind.BUTTON, "Restart", Anchor.CENTER, 0, 72, 210, 50).action = Action.RESTART;
        return c;
    }

    public Widget add(Page page, Kind kind, String text, Anchor anchor, float x, float y, float width, float height) {
        Widget w = new Widget();
        w.page = page;
        w.kind = kind;
        w.text = text;
        w.anchor = anchor;
        w.x = x;
        w.y = y;
        w.width = width;
        w.height = height;
        widgets.add(w);
        return w;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("start", start.name());
        json.put("widgets", widgets.stream().map(w -> ComponentFields.save(w, e -> null)).toList());
        return json;
    }

    public static GameCanvas fromJson(Map<String, Object> json, List<String> problems) {
        GameCanvas canvas = new GameCanvas();
        ComponentFields.loadValues(canvas, json, problems);
        canvas.show(canvas.start);
        for (var fields : Json.objects(json, "widgets")) {
            Widget widget = new Widget();
            ComponentFields.loadValues(widget, fields, problems);
            widget.width = Math.max(1, widget.width);
            widget.height = Math.max(1, widget.height);
            canvas.widgets.add(widget);
        }
        return canvas;
    }

    /** A load button names a scene relative to the game's assets directory, using forward slashes on every platform. */
    public static String scenePath(String target) {
        Path path = Path.of(target.strip().replace('\\', '/')).normalize();
        String asset = path.toString().replace('\\', '/');
        if (path.getRoot() != null || path.startsWith("..") || asset.matches("[A-Za-z]:.*")
                || !asset.endsWith(SceneFile.EXTENSION)) {
            throw new IllegalArgumentException("Choose a .scene file inside the project assets folder");
        }
        return asset;
    }

    @FunctionalInterface
    public interface SceneChange {
        void load(boolean restart, String target) throws java.io.IOException;
    }

    public void activate(Widget widget, SceneChange change) {
        if (widget.kind != Kind.BUTTON || widget.page != page) return;
        error = "";
        try {
            switch (widget.action) {
                case PLAY, RESUME -> show(Page.HUD);
                case PAUSE -> show(Page.PAUSE);
                case LOAD_SCENE -> change.load(false, scenePath(widget.target));
                case RESTART -> change.load(true, "");
            }
        } catch (java.io.IOException | RuntimeException e) {
            error = "Could not open scene: " + e.getMessage();
        }
    }

    /** Draws the same layout in the game, Studio Play, and the canvas designer. */
    public Widget draw(Gui gui, Rect view, Page shown, boolean interactive) {
        if (view.width() <= 0 || view.height() <= 0) return null;
        gui.pushClip(view);
        if (shown != Page.HUD) gui.rect(view, Color.rgb(0x101822).withAlpha(shown == Page.TITLE ? .94f : .83f));
        float scale = scale(view);
        Widget pressed = null;
        for (int i = 0; i < widgets.size(); i++) {
            Widget w = widgets.get(i);
            if (w.page != shown) continue;
            Rect r = bounds(w, view);
            float font = Math.min((w.kind == Kind.LABEL ? 3.5f : 2f) * scale, r.height() / 13f);
            gui.pushClip(r);
            switch (w.kind) {
                case LABEL -> gui.textCentered(w.text, r, font, Color.WHITE);
                case CALLOUT -> {
                    gui.rounded(r, 4 * scale, Color.rgb(0x101F2B).withAlpha(.94f));
                    gui.rect(r.x(), r.y(), 3 * scale, r.height(), Color.rgb(0x72DAC6));
                    float pad = 14 * scale;
                    float size = Math.min(font, 2.1f * scale);
                    float measured = gui.textWidth(w.text, size);
                    if (measured > 0) size *= Math.clamp((r.width() - 2 * pad) / measured, .1f, 1f);
                    gui.text(w.text, r.x() + pad, r.centerY() - gui.textHeight(size) / 2, size, Color.WHITE);
                }
                case BUTTON -> {
                    boolean clickable = interactive && (shown != Page.HUD || !gui.input().usingGamepad());
                    boolean hover = clickable && gui.hovered(r);
                    gui.rounded(r, 6 * scale, Color.rgb(hover ? 0x365F85 : 0x25384A));
                    gui.roundedOutline(r, 6 * scale, scale, Color.rgb(hover ? 0x9ACBFA : 0x66809A));
                    gui.textCentered(w.text, r, font, Color.WHITE);
                    if (clickable) {
                        float left = Math.max(view.x(), r.x()), top = Math.max(view.y(), r.y());
                        float right = Math.min(view.x() + view.width(), r.x() + r.width());
                        float bottom = Math.min(view.y() + view.height(), r.y() + r.height());
                        if (right > left && bottom > top) {
                            Rect hit = new Rect(left, top, right - left, bottom - top);
                            gui.reservePointer(hit);
                            if (gui.clicked("gameCanvas:" + shown + i, hit)) pressed = w;
                        }
                    }
                }
                case HEALTH_BAR -> {
                    gui.rounded(r, 5 * scale, Color.rgb(0x16212B).withAlpha(.92f));
                    float pad = Math.min(10 * scale, r.width() * .1f);
                    gui.text(w.text, r.x() + pad, r.y() + 5 * scale, Math.min(font, r.height() / 22f), Color.WHITE);
                    Rect bar = new Rect(r.x() + pad, r.y() + r.height() * .65f, r.width() - 2 * pad, r.height() * .18f);
                    gui.rect(bar, Color.rgb(0x394750));
                    gui.rect(bar.x(), bar.y(), bar.width() * value(w.binding), bar.height(), Color.rgb(0x56C5A6));
                }
            }
            gui.popClip();
        }
        if (interactive && !error.isEmpty()) {
            Rect message = new Rect(view.x(), view.y() + view.height() - 40 * scale, view.width(), 40 * scale);
            gui.rect(message, Color.rgb(0x42262D));
            gui.textCentered(error, message, 1.65f * scale, Color.WHITE);
        }
        gui.popClip();
        return pressed;
    }
}
