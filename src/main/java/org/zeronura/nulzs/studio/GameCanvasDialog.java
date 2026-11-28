package org.zeronura.nulzs.studio;

import org.zeronura.nulzs.graphics2d.Color;
import org.zeronura.nulzs.input.MouseButton;
import org.zeronura.nulzs.scene.ComponentFields;
import org.zeronura.nulzs.scene.GameCanvas;
import org.zeronura.nulzs.scene.GameCanvas.*;
import org.zeronura.nulzs.scene.SceneFile;
import org.zeronura.nulzs.ui.Rect;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/** Edits a draft, so applying a canvas is a single undoable scene edit. */
final class GameCanvasDialog extends Dialog {
    private final SceneDocument doc;
    private final GameCanvas draft;
    private final List<String> scenes;
    private Page page;
    private Widget selected;
    private boolean wide = true, dragging;
    private float grabX, grabY;
    private String message = "";

    GameCanvasDialog(SceneDocument doc, String projectName, Path assets) {
        super("Game UI Canvas", 1000, 580);
        this.doc = doc;
        GameCanvas original = doc.scene.gameCanvas();
        draft = original == null ? GameCanvas.starter(projectName) : GameCanvas.fromJson(original.toJson(), new ArrayList<>());
        selectPage(draft.start);
        List<String> files = new ArrayList<>();
        try (var paths = Files.walk(assets)) {
            paths.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(SceneFile.EXTENSION))
                    .map(p -> assets.relativize(p).toString().replace('\\', '/')).sorted().forEach(files::add);
        } catch (IOException e) {
            message = "Could not list scenes";
        }
        scenes = List.copyOf(files);
    }

    private void selectPage(Page next) {
        page = next;
        selected = draft.widgets.stream().filter(w -> w.page == page).findFirst().orElse(null);
        dragging = false;
    }

    @Override void body(Ui ui, Rect area) {
        float x = area.x(), y = area.y();
        float inspectorWidth = Math.min(238, area.width() * .34f);
        float left = area.width() - inspectorWidth - 14;
        float tab = Math.min(68, left / 5);
        for (Page p : Page.values()) {
            if (ui.flatButton("canvasPage" + p, label(p), new Rect(x, y, tab, 26), page == p)) selectPage(p);
            x += tab + 1;
        }
        Rect size = new Rect(x + 5, y, Math.min(132, area.x() + left - x - 5), 26);
        List<String> sizes = List.of("1280 x 720", "1024 x 768");
        ui.dropdown("canvasPreviewSize", size, sizes.get(wide ? 0 : 1), sizes, i -> wide = i == 0);
        Rect stage = new Rect(area.x(), y + 34, left, Math.max(20, area.height() - 110));
        ui.fill(stage, Theme.FIELD);
        float aspect = wide ? 1280f / 720 : 1024f / 768;
        float width = Math.min(stage.width() - 6, (stage.height() - 6) * aspect);
        float height = width / aspect;
        Rect frame = new Rect(stage.centerX() - width / 2, stage.centerY() - height / 2, width, height);
        ui.fill(frame, Color.rgb(0x303943));
        draft.draw(ui.gui, frame, page, false);
        ui.gui.outline(frame, 1, Theme.FIELD_BORDER);
        editPlacement(ui, frame);

        float bottom = stage.y() + stage.height() + 7;
        float buttonWidth = Math.min(126, (left - 15) / Kind.values().length);
        x = area.x();
        for (Kind kind : Kind.values()) {
            if (ui.button("canvasAdd" + kind, "+ " + label(kind), new Rect(x, bottom, buttonWidth, 26))) {
                selected = draft.add(page, kind, kind == Kind.HEALTH_BAR ? "Health" : label(kind),
                        Anchor.CENTER, 0, 0, 200, 52);
            }
            x += buttonWidth + 5;
        }
        inspector(ui, new Rect(area.x() + left + 14, y, inspectorWidth, area.height() - 42));
        if (doc.scene.gameCanvas() != null && ui.button("removeCanvas", "Remove Canvas",
                new Rect(area.x(), area.y() + area.height() - 30, 152, 30))) {
            doc.scene.setGameCanvas(null);
            doc.changed();
            close();
            return;
        }
        int result = buttons(ui, area, List.of("Cancel", "Apply Canvas"), 1);
        if (result == 0) close();
        if (result == 1) {
            ui.commitEdit();
            draft.show(draft.start);
            doc.scene.setGameCanvas(draft);
            doc.changed();
            close();
        }
    }

    private void editPlacement(Ui ui, Rect frame) {
        if (ui.pressed(frame)) {
            selected = null;
            for (Widget w : draft.widgets.reversed()) {
                if (w.page == page && GameCanvas.bounds(w, frame).contains(ui.mouseX(), ui.mouseY())) {
                    selected = w;
                    grabX = ui.mouseX();
                    grabY = ui.mouseY();
                    dragging = true;
                    break;
                }
            }
        }
        if (!ui.input.isMouseDown(MouseButton.LEFT)) dragging = false;
        if (selected == null) return;
        float scale = GameCanvas.scale(frame);
        if (dragging && scale > 0) {
            selected.x += (ui.mouseX() - grabX) / scale;
            selected.y += (ui.mouseY() - grabY) / scale;
            grabX = ui.mouseX();
            grabY = ui.mouseY();
        }
        ui.gui.pushClip(frame);
        ui.gui.outline(GameCanvas.bounds(selected, frame), 1.5f, Theme.ACCENT);
        ui.gui.popClip();
    }

    private void inspector(Ui ui, Rect area) {
        float x = area.x();
        float w = area.width() - 12;
        float scroll = ui.beginScroll("canvasInspector", area, 438);
        float y = area.y() - scroll;
        ui.text("Show on start", x, y, Theme.TEXT_MUTED);
        choice(ui, "canvasStart", new Rect(x, y + 19, w, 25), draft.start, Page.values(), p -> draft.start = p);
        List<Widget> items = draft.widgets.stream().filter(item -> item.page == page).toList();
        List<String> labels = items.stream().map(item -> label(item.kind) + " - " + item.text).toList();
        y += 55;
        ui.text("Element", x, y, Theme.TEXT_MUTED);
        ui.dropdown("canvasElements", new Rect(x, y + 18, w, 25), selected == null ? "Select element" :
                labels.get(items.indexOf(selected)), labels, i -> selected = items.get(i));
        Widget item = selected;
        if (item != null) {
            String id = "canvasWidget" + draft.widgets.indexOf(item);
            y += 51;
            ui.text("Text", x, y, Theme.TEXT_MUTED);
            ui.textField(id + "text", new Rect(x, y + 18, w, 25), item.text, "", v -> item.text = v);
            y += 51;
            ui.text("Anchor", x, y, Theme.TEXT_MUTED);
            choice(ui, id + "anchor", new Rect(x, y + 18, w, 25), item.anchor, Anchor.values(), a -> item.anchor = a);
            y += 51;
            float half = (w - 6) / 2;
            number(ui, id, "X", x, y, half, item.x, -4096, v -> item.x = v);
            number(ui, id, "Y", x + half + 6, y, half, item.y, -4096, v -> item.y = v);
            y += 49;
            number(ui, id, "Width", x, y, half, item.width, 1, v -> item.width = v);
            number(ui, id, "Height", x + half + 6, y, half, item.height, 1, v -> item.height = v);
            y += 49;
            if (item.kind == Kind.BUTTON) {
                ui.text("On click", x, y, Theme.TEXT_MUTED);
                choice(ui, id + "action", new Rect(x, y + 18, w, 25), item.action, Action.values(), a -> item.action = a);
                y += 49;
                if (item.action == Action.LOAD_SCENE) {
                    ui.dropdown(id + "scene", new Rect(x, y, w, 25), item.target.isBlank() ? "Choose scene..." : item.target,
                            scenes, i -> item.target = scenes.get(i));
                    y += 31;
                }
            } else if (item.kind == Kind.HEALTH_BAR || item.kind == Kind.CALLOUT) {
                ui.text("Value binding", x, y, Theme.TEXT_MUTED);
                ui.textField(id + "binding", new Rect(x, y + 18, w, 25), item.binding, "health", v -> item.binding = v);
                y += 49;
            }
            if (ui.button(id + "remove", "Remove Element", new Rect(x, y, w, 25))) {
                draft.widgets.remove(item);
                selectPage(page);
            }
        }
        if (!message.isEmpty()) ui.text(message, x, area.y() + 380 - scroll, Theme.WARNING);
        ui.endScroll("canvasInspector", area, 438);
    }

    private static void number(Ui ui, String id, String name, float x, float y, float w, float value,
                               float min, Consumer<Float> set) {
        ui.text(name, x, y, Theme.TEXT_MUTED);
        ui.number(id + name, new Rect(x, y + 17, w, 24), value, 1, min, 4096, true, v -> set.accept((float) v));
    }

    private static String label(Enum<?> value) { return value == Page.HUD ? "HUD" : ComponentFields.enumLabel(value); }

    private static <E extends Enum<E>> void choice(Ui ui, String id, Rect rect, E value, E[] options, Consumer<E> set) {
        ui.dropdown(id, rect, label(value), Arrays.stream(options).map(GameCanvasDialog::label).toList(), i -> set.accept(options[i]));
    }
}
