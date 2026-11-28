package org.zeronura.nulzs.studio;

import org.zeronura.nulzs.input.InputMap;
import org.zeronura.nulzs.input.InputMap.Binding;
import org.zeronura.nulzs.input.InputMap.PadBinding;
import org.zeronura.nulzs.input.Key;
import org.zeronura.nulzs.input.StandardActions;
import org.zeronura.nulzs.input.ProjectInputActions;
import org.zeronura.nulzs.input.ProjectInputActions.Action;
import org.zeronura.nulzs.ui.Rect;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

final class InputActionsDialog extends Dialog {
    private final StudioScene studio;
    private final Path file;
    private final ProjectInputActions original;
    private final List<Action> rows;
    private final List<String> pads = new ArrayList<>(List.of("Unbound"));
    private final List<String> padLabels;
    private String waiting;
    private int slot;
    private String message = "";

    static void open(StudioScene studio) {
        Path file = studio.assetsRoot().resolve(ProjectInputActions.FILE);
        try {
            studio.dialog(new InputActionsDialog(studio, file, Files.exists(file) ? ProjectInputActions.read(file) : null));
        } catch (IOException | IllegalArgumentException e) {
            studio.status("Could not open input actions: " + e.getMessage(), true);
        }
    }

    private InputActionsDialog(StudioScene studio, Path file, ProjectInputActions original) {
        super("Project Input Actions", 790, 460);
        this.studio = studio;
        this.file = file;
        this.original = original;
        rows = new ArrayList<>((original == null ? ProjectInputActions.defaults() : original).actions());
        pads.addAll(ProjectInputActions.padChoices());
        padLabels = pads.stream().map(InputActionsDialog::padLabel).toList();
    }

    private static String padLabel(String name) {
        if (name.startsWith("LEFT_STICK_") || name.startsWith("RIGHT_STICK_")) {
            return (name.startsWith("LEFT_") ? "L stick " : "R stick ") + name.substring(name.lastIndexOf('_') + 1).toLowerCase(Locale.ROOT);
        }
        if (!name.contains("_")) return name;
        return name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    @Override void body(Ui ui, Rect area) {
        capture(ui);
        float x = area.x(), y = area.y(), w = area.width() - 12;
        float labelW = Math.min(150, w * 0.23f);
        float cell = (w - labelW) / 4;
        ui.text("Action", x, y, Theme.TEXT_MUTED);
        ui.text("Keyboard / mouse", x + labelW, y, Theme.TEXT_MUTED);
        ui.text("Gamepad", x + labelW + 2 * cell, y, Theme.TEXT_MUTED);
        Rect view = new Rect(x, y + 24, area.width(), Math.max(32, area.height() - 120));
        float height = rows.size() * 34f;
        float scroll = ui.beginScroll("inputActions", view, height);
        for (int i = 0; i < rows.size(); i++) {
            Action action = rows.get(i);
            float top = view.y() + i * 34f - scroll;
            boolean custom = !StandardActions.isMovement(action.id());
            Rect label = new Rect(x, top, labelW - (custom ? 29 : 5), 28);
            if (custom && ui.iconButton("removeAction:" + i, Icon.CLOSE,
                    new Rect(x + labelW - 27, top + 2, 22, 24), "Remove action", false)) {
                rows.remove(i);
                break;
            }
            ui.textIn(ui.fit(action.label(), label.width(), Theme.TEXT_SCALE), label, x, Theme.TEXT);
            ui.tooltip("actionID:" + i, label, action.id());
            for (int j = 0; j < InputMap.SLOTS; j++) {
                String id = action.id() + ":" + j;
                boolean listening = action.id().equals(waiting) && slot == j;
                String text = listening ? "Press key..." : j < action.keys().size() ? action.keys().get(j).label() : "Unbound";
                Rect key = new Rect(x + labelW + cell * j, top, cell - 4, 28);
                if (ui.button("key:" + id, ui.fit(text, key.width() - 8, Theme.TEXT_SCALE), key)) {
                    waiting = action.id();
                    slot = j;
                    message = "";
                }
                Rect pad = new Rect(x + labelW + cell * (2 + j), top, cell - 4, 28);
                String value = j < action.pad().size() ? ProjectInputActions.padName(action.pad().get(j)) : "Unbound";
                int row = i, index = j;
                ui.dropdown("pad:" + id, pad, padLabel(value), padLabels, choice -> {
                    Action a = rows.get(row);
                    PadBinding binding = choice == 0 ? null : ProjectInputActions.parsePad(pads.get(choice));
                    rows.set(row, new Action(a.id(), a.label(), a.keys(), replace(a.pad(), index, binding)));
                });
            }
        }
        ui.endScroll("inputActions", view, height);
        y = view.y() + view.height() + 6;
        if (ui.button("addAction", "Add Action...", new Rect(x, y, 126, 26))) addAction();
        String hint = waiting == null ? message : "Press a key or mouse button. Delete clears. Esc cancels.";
        ui.textIn(ui.fit(hint, w - 142, Theme.SMALL_SCALE), new Rect(x + 138, y, w - 138, 26),
                x + 138, Theme.SMALL_SCALE, Theme.TEXT_MUTED);
        int clicked = buttons(ui, area, List.of("Cancel", "Save Bindings"), 1);
        if (clicked == 0) close();
        if (clicked == 1) save();
    }

    private void capture(Ui ui) {
        if (waiting == null) return;
        int key = ui.input.pressedKey(), mouse = ui.input.pressedMouseButton();
        if (key < 0 && mouse < 0) return;
        if (key >= 0) ui.input.consumeKey(key);
        if (mouse >= 0) ui.input.consumeMouse(mouse);
        if (key != Key.ESCAPE) {
            Binding value = key == Key.DELETE || key == Key.BACKSPACE ? null : key >= 0 ? Binding.key(key) : Binding.mouse(mouse);
            for (int i = 0; i < rows.size(); i++) {
                Action a = rows.get(i);
                if (a.id().equals(waiting)) {
                    rows.set(i, new Action(a.id(), a.label(), replace(a.keys(), slot, value), a.pad()));
                    break;
                }
            }
        }
        waiting = null;
    }

    private static <T> List<T> replace(List<T> bindings, int slot, T value) {
        var result = new ArrayList<>(bindings);
        if (slot < result.size()) {
            if (value == null) result.remove(slot);
            else result.set(slot, value);
        } else if (value != null) result.add(value);
        return result.stream().distinct().toList();
    }

    private void addAction() {
        studio.dialog(Dialog.prompt("New Input Action", "Action ID used in scripts", "", id -> {
            if (!id.matches("[a-z][a-z0-9_]*")) return "Use lowercase letters, digits and underscores.";
            return rows.stream().anyMatch(a -> a.id().equals(id)) ? "This action already exists." : null;
        }, id -> rows.add(new Action(id, id.substring(0, 1).toUpperCase(Locale.ROOT) + id.substring(1).replace('_', ' '),
                List.of(), List.of()))));
    }

    private void save() {
        try {
            ProjectInputActions disk = Files.exists(file) ? ProjectInputActions.read(file) : null;
            if (!Objects.equals(disk, original)) {
                message = "Bindings changed on disk. Reopen Input Actions.";
                return;
            }
            new ProjectInputActions(rows).write(file);
            studio.engine().reloadProjectInputActions();
            studio.assets.refresh();
            studio.status("Saved project input actions", false);
            close();
        } catch (IOException | IllegalArgumentException e) {
            message = "Could not save: " + e.getMessage();
        }
    }
}
