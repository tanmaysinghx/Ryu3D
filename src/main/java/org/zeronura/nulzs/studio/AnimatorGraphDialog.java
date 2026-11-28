package org.zeronura.nulzs.studio;

import org.zeronura.nulzs.animation.AnimatorController;
import org.zeronura.nulzs.animation.AnimatorController.Condition;
import org.zeronura.nulzs.animation.AnimatorController.Player;
import org.zeronura.nulzs.animation.AnimatorController.State;
import org.zeronura.nulzs.animation.AnimatorController.Transition;
import org.zeronura.nulzs.asset.AnimationClip;
import org.zeronura.nulzs.graphics3d.Model3D;
import org.zeronura.nulzs.scene.SceneFile;
import org.zeronura.nulzs.ui.Rect;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

final class AnimatorGraphDialog extends Dialog {
    private record DragClip(int index) {}
    private final StudioScene studio;
    private final Model3D model;
    private final Path file;
    private final AnimatorController original;
    private final List<State> states;
    private final List<Transition> edges;
    private final List<AnimationClip> clips;
    private final List<String> clipLabels;
    private final boolean creating;
    private int selected, palette;
    private String error = "";

    static void open(StudioScene studio, Model3D model) {
        if (model.controller == null || model.controller.isBlank()) {
            Path dir = studio.assetsRoot().resolve("animations");
            studio.dialog(Dialog.prompt("New Animator Controller", "Asset name in animations/", "Locomotion", name -> {
                String problem = studio.fileNameProblem(name);
                if (problem != null) return problem;
                return Files.exists(dir.resolve(name.trim() + AnimatorController.EXTENSION)) ? "That controller already exists." : null;
            }, name -> studio.dialog(new AnimatorGraphDialog(studio, model, dir.resolve(name.trim() + AnimatorController.EXTENSION),
                    AnimatorController.locomotion(model.loaded().getAnimationClips()), true))));
        } else if (model.controllerGraph() != null) {
            Path file = studio.engine().assets().resolve(model.controller).toAbsolutePath().normalize();
            if (!file.startsWith(studio.assetsRoot().toAbsolutePath().normalize())) {
                studio.status("Choose a controller inside the project to edit it.", true);
                return;
            }
            studio.dialog(new AnimatorGraphDialog(studio, model, file, model.controllerGraph(), false));
        }
    }

    private AnimatorGraphDialog(StudioScene studio, Model3D model, Path file, AnimatorController graph, boolean creating) {
        super("Animator Controller - " + file.getFileName(), 740,
                studio.playing() ? Math.min(558, 205 + 54 * ((graph.states().size() + 1) / 2)) : 558);
        this.studio = studio;
        this.model = model;
        this.file = file;
        this.original = graph;
        this.creating = creating;
        states = new ArrayList<>(graph.states());
        edges = new ArrayList<>(graph.transitions());
        clips = model.loaded().getAnimationClips();
        clipLabels = new ArrayList<>();
        for (int i = 0; i < clips.size(); i++) {
            String name = clips.get(i).name;
            clipLabels.add((i + 1) + ". " + (name == null || name.isBlank() ? "Untitled" : name));
        }
    }

    @Override void body(Ui ui, Rect area) {
        boolean live = studio.playing();
        int columns = Math.min(area.width() < 460 ? 2 : 3, (int) Math.ceil(Math.sqrt(states.size())));
        float graphHeight = 54 * ((states.size() + columns - 1) / columns) + 18;
        long outgoing = edges.stream().filter(t -> t.from() == selected).count();
        Rect view = new Rect(area.x(), area.y(), area.width(), Math.max(30, area.height() - 64));
        float height = graphHeight + (live ? 40 : 216 + outgoing * 35);
        float scroll = ui.beginScroll("animGraph", view, height);
        float x = view.x() + 4, y = view.y() + 2 - scroll, w = view.width() - 18;
        if (!live) {
            float picker = w * 0.46f;
            ui.dropdown("graphPalette", new Rect(x, y, picker, 25), clipLabels.get(palette), clipLabels, i -> palette = i);
            Rect drag = new Rect(x + picker + 5, y, w - picker - 5, 25);
            ui.gui.rounded(drag, 3, Theme.SECTION);
            ui.textCentered("Drag clip into graph", drag, Theme.TEXT);
            if (ui.pressed(drag)) ui.offerDrag(new DragClip(palette), clipLabels.get(palette), Icon.RIG);
            y += 32;
        }
        Rect graph = new Rect(x, y, w, graphHeight);
        ui.fill(graph, Theme.FIELD);
        List<Rect> nodes = new ArrayList<>();
        float cell = w / columns;
        for (int i = 0; i < states.size(); i++) {
            nodes.add(new Rect(x + cell * (i % columns) + 12, y + 10 + 54 * (i / columns), cell - 24, 32));
        }
        for (Transition edge : edges) drawEdge(ui, nodes.get(edge.from()), nodes.get(edge.to()));
        for (int i = 0; i < nodes.size(); i++) {
            Rect node = nodes.get(i);
            boolean active = live && model.activeAnimationState() == i;
            ui.gui.rounded(node, 4, active ? Theme.PLAYING_TINT : i == selected ? Theme.SELECTION : Theme.SECTION);
            ui.gui.roundedOutline(node, 4, 1, active ? Theme.PLAY : i == selected ? Theme.ACCENT : Theme.DIVIDER);
            String label = (i == 0 ? "Entry: " : "") + states.get(i).name();
            ui.textCentered(ui.fit(label, node.width() - 8, Theme.SMALL_SCALE), node, Theme.SMALL_SCALE, Theme.TEXT_BRIGHT);
            if (ui.clicked("animNode" + i, node)) selected = i;
            DragClip drop = ui.dropped(node, DragClip.class);
            if (!live && drop != null) states.set(i, State.forClip(states.get(i).name(), clips, drop.index));
        }
        y += graphHeight + 8;
        if (live) {
            int active = model.activeAnimationState();
            String label = active >= 0 && active < states.size() ? states.get(active).name() : "Waiting for playback";
            ui.text("Active state: " + label, x, y, Theme.PLAY);
        } else {
            DragClip drop = ui.dropped(graph, DragClip.class);
            if (drop != null) addState(drop.index);
            drawState(ui, x, y, w);
        }
        ui.endScroll("animGraph", view, height);
        if (!error.isEmpty()) {
            Rect message = new Rect(area.x(), view.y() + view.height() + 2, area.width(), 22);
            ui.textIn(ui.fit(error, message.width(), Theme.SMALL_SCALE), message, message.x(), Theme.SMALL_SCALE, Theme.ERROR);
            ui.tooltip("animError", message, error);
        }
        if (live) {
            if (buttons(ui, area, List.of("Close"), 0) == 0) close();
        } else {
            int pressed = buttons(ui, area, List.of("Cancel", "Save Controller"), 1);
            if (pressed == 0) close();
            if (pressed == 1) save();
        }
    }

    private static void drawEdge(Ui ui, Rect from, Rect to) {
        float dx = to.centerX() - from.centerX(), dy = to.centerY() - from.centerY();
        float distance = (float) Math.hypot(dx, dy);
        float ux = dx / distance, uy = dy / distance;
        float inset = Math.min(to.width() / (2 * Math.abs(ux)), to.height() / (2 * Math.abs(uy)));
        float ex = to.centerX() - ux * inset - uy * 4, ey = to.centerY() - uy * inset + ux * 4;
        ui.gui.line(from.centerX() - uy * 4, from.centerY() + ux * 4, ex, ey, 1, Theme.MENU_ICON);
        ui.gui.line(ex, ey, ex - ux * 6 - uy * 3, ey - uy * 6 + ux * 3, 1, Theme.MENU_ICON);
        ui.gui.line(ex, ey, ex - ux * 6 + uy * 3, ey - uy * 6 - ux * 3, 1, Theme.MENU_ICON);
    }

    private void drawState(Ui ui, float x, float y, float w) {
        float half = (w - 6) / 2;
        if (ui.button("animAdd", "Add State", new Rect(x, y, half, 24))) addState(palette);
        if (states.size() > 1 && ui.button("animRemove", "Remove State", new Rect(x + half + 6, y, half, 24))) {
            removeState();
        }
        int index = selected;
        State state = states.get(index);
        y += 32;
        ui.text("State name", x, y, Theme.TEXT_MUTED);
        ui.text("Animation clip", x + half + 6, y, Theme.TEXT_MUTED);
        y += 20;
        ui.textField("stateName" + index, new Rect(x, y, half, 25), state.name(), "Name", name -> {
            if (index < states.size()) {
                State current = states.get(index);
                states.set(index, new State(name.trim(), current.clipName(), current.clipIndex()));
            }
        });
        int bound = state.resolve(clips);
        ui.dropdown("stateClip" + index, new Rect(x + half + 6, y, half, 25),
                bound < 0 ? "Missing: " + state.clipName() : clipLabels.get(bound), clipLabels,
                i -> states.set(index, State.forClip(states.get(index).name(), clips, i)));
        y += 37;
        float target = w * 0.32f, condition = w * 0.23f, number = (w - target - condition - 56) / 2;
        ui.text("Transition to", x, y, Theme.TEXT_MUTED);
        ui.text("When", x + target, y, Theme.TEXT_MUTED);
        ui.text("Speed", x + target + condition, y, Theme.TEXT_MUTED);
        ui.text("Fade (s)", x + target + condition + number, y, Theme.TEXT_MUTED);
        y += 21;
        List<Integer> destinations = new ArrayList<>();
        for (int i = 0; i < states.size(); i++) if (i != selected) destinations.add(i);
        int previous = -1;
        for (int i = 0; i < edges.size(); i++) {
            Transition t = edges.get(i);
            if (t.from() != selected) continue;
            final int slot = i;
            String id = "edge" + slot;
            ui.dropdown(id + "to", new Rect(x, y, target - 5, 24), states.get(t.to()).name(),
                    destinations.stream().map(n -> states.get(n).name()).toList(),
                    n -> edges.set(slot, new Transition(index, destinations.get(n), t.condition(), t.threshold(), t.fadeSeconds())));
            ui.dropdown(id + "when", new Rect(x + target, y, condition - 5, 24), t.condition().label,
                    Arrays.stream(Condition.values()).map(c -> c.label).toList(),
                    n -> edges.set(slot, new Transition(index, t.to(), Condition.values()[n], t.threshold(), t.fadeSeconds())));
            if (t.condition().usesSpeed()) ui.number(id + "value", new Rect(x + target + condition, y, number - 5, 24),
                    t.threshold(), 0.02, 0, Float.MAX_VALUE, false,
                    v -> edges.set(slot, new Transition(index, t.to(), t.condition(), (float)v, t.fadeSeconds())));
            ui.number(id + "fade", new Rect(x + target + condition + number, y, number - 5, 24),
                    t.fadeSeconds(), 0.01, 0, Float.MAX_VALUE, false,
                    v -> edges.set(slot, new Transition(index, t.to(), t.condition(), t.threshold(), (float)v)));
            if (previous >= 0 && ui.iconButton(id + "priority", Icon.UP,
                    new Rect(x + w - 52, y, 24, 24), "Test this transition earlier", false)) {
                Collections.swap(edges, previous, i);
            }
            previous = i;
            if (ui.iconButton(id + "delete", Icon.CLOSE, new Rect(x + w - 26, y, 24, 24), "Remove transition", false)) {
                edges.remove(i);
                break;
            }
            y += 35;
        }
        if (!destinations.isEmpty() && ui.button("animConnect", "Add Transition", new Rect(x, y, Math.min(w, 165), 24))) {
            edges.add(new Transition(index, destinations.getFirst(), Condition.ABOVE, 0.1f, 0.15f));
        }
    }

    private void addState(int clip) {
        String base = clips.get(clip).name;
        if (base == null || base.isBlank()) base = "State";
        List<String> names = states.stream().map(State::name).toList();
        String name = base;
        for (int n = 2; names.contains(name); n++) name = base + " " + n;
        states.add(State.forClip(name, clips, clip));
        selected = states.size() - 1;
    }

    private void removeState() {
        states.remove(selected);
        edges.removeIf(t -> t.from() == selected || t.to() == selected);
        edges.replaceAll(t -> new Transition(t.from() > selected ? t.from() - 1 : t.from(),
                t.to() > selected ? t.to() - 1 : t.to(), t.condition(), t.threshold(), t.fadeSeconds()));
        selected = Math.min(selected, states.size() - 1);
    }

    private void save() {
        try {
            AnimatorController graph = new AnimatorController(states, edges);
            new Player(graph, clips);
            if (creating ? Files.exists(file) : !original.equals(AnimatorController.load(SceneFile.read(file)))) {
                error = "The asset changed on disk. Reopen the graph to edit the latest version.";
                return;
            }
            SceneFile.write(file, graph.save());
            if (creating) {
                model.controller = studio.assetPath(file);
                studio.doc().changed();
            }
            studio.assets.refresh();
            model.reload();
            studio.status("Saved " + model.controller, false);
            close();
        } catch (RuntimeException | IOException e) {
            error = e.getMessage() == null ? "Could not save animator controller." : e.getMessage();
        }
    }
}
