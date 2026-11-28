package org.zeronura.nulzs.studio;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.zeronura.nulzs.input.MouseButton;
import org.zeronura.nulzs.animation.Animator;
import org.zeronura.nulzs.animation.RigAnimation;
import org.zeronura.nulzs.asset.Model;
import org.zeronura.nulzs.asset.SkeletonNode;
import org.zeronura.nulzs.graphics3d.Model3D;
import org.zeronura.nulzs.ui.Rect;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

final class RigAnimatorInspector {
    private Model skeleton;
    private final Map<String, SkeletonNode> nodes = new LinkedHashMap<>();
    private List<String> joints = List.of();
    private String editing = "";
    private String owner = "", joint = "", middle = "", root = "";
    private boolean ik;
    private int frame;
    private Model3D previewModel;
    private Animator lastAnimator;
    private boolean playingPreview;
    private double previewStart;
    private int lastPreview = -1;

    private RigAnimation.Channel visibleTrack;
    private boolean dragging;
    private final Vector3f dragAnchor = new Vector3f();
    private float pressX, pressY;

    void beginInspector(SceneDocument doc) {
        if (visibleTrack == null) playingPreview = false;
        visibleTrack = null;
        if (previewModel != null && (doc == null || doc.primary() != previewModel.entity())) {
            previewModel = null;
            skeleton = null;
            nodes.clear();
            editing = "";
            dragging = false;
        }
    }

    void draw(Ui ui, InspectorPanel panel, Model3D model, String id, Runnable changed) {
        if (!id.equals(editing)) {
            Rect row = panel.nextFieldRow();
            if (!panel.visible(row.y(), row.height()) || !ui.button(id + ":editRig", "Edit Animation", row)) return;
            editing = id;
        }
        if (model.loaded() != skeleton || !id.equals(owner)) {
            dragging = false;
            playingPreview = false;
            owner = id;
            skeleton = model.loaded();
            nodes.clear();
            collect(skeleton.getRootNode());
            joints = List.copyOf(nodes.keySet());
            joint = nodes.values().stream().filter(node -> node.boneIndex >= 0).map(node -> node.name)
                    .findFirst().orElse(joints.isEmpty() ? "" : joints.getFirst());
            middle = root = "";
            frame = 0;
            lastPreview = -1;
        }
        if (joints.isEmpty()) return;
        var animation = model.rigAnimation();
        if (playingPreview) frame = (int) (((ui.time() - previewStart) * RigAnimation.FPS) % (animation.lastFrame() + 1.0));
        if (model != previewModel || model.animator != lastAnimator || frame != lastPreview) {
            model.previewRigFrame(frame);
            previewModel = model;
            lastAnimator = model.animator;
            lastPreview = frame;
        }
        Rect modes = panel.nextFieldRow();
        float half = modes.width() / 2;
        if (panel.visible(modes.y(), modes.height())) {
            if (ui.flatButton(id + ":fk", "FK Rotation", new Rect(modes.x(), modes.y(), half, modes.height()), !ik)) ik = false;
            if (ui.flatButton(id + ":ik", "IK Target", new Rect(modes.x() + half, modes.y(), half, modes.height()), ik)) ik = true;
        }
        pick(ui, panel, id + ":joint", ik ? "End joint" : "Joint", joint, joints, value -> {
            joint = value;
            middle = root = "";
        });
        RigAnimation.Channel channel = RigAnimation.Channel.fk(joint);
        Vector3f initial = new Vector3f();
        if (ik) {
            List<String> ancestors = ancestors(joint);
            if (ancestors.size() < 2) {
                panel.note(ui, "Choose an end joint with two ancestors.", Theme.TEXT_MUTED);
                return;
            }
            List<String> middles = ancestors.subList(0, ancestors.size() - 1);
            var saved = animation.ikFor(joint);
            if (middle.isEmpty() && saved != null) {
                middle = saved.middle();
                root = saved.root();
            }
            if (!middles.contains(middle)) middle = middles.getFirst();
            pick(ui, panel, id + ":middle", "Middle joint", middle, middles, value -> {
                middle = value;
                var parents = ancestors(middle);
                if (!parents.contains(root)) root = parents.getFirst();
                rebind(model, changed);
            });
            List<String> roots = ancestors(middle);
            if (!roots.contains(root)) root = roots.getFirst();
            pick(ui, panel, id + ":root", "Root joint", root, roots, value -> {
                root = value;
                rebind(model, changed);
            });
            channel = new RigAnimation.Channel(joint, middle, root);
            model.animator.nodePosition(joint, initial);
        }
        visibleTrack = channel;
        Rect time = panel.nextFieldRow();
        if (panel.visible(time.y(), time.height())) {
            panel.label(ui, "Frame", time, "30 frames per second");
            ui.number(id + ":frame", panel.valueRect(time), frame, 1, 0, Integer.MAX_VALUE, true,
                    value -> seek((int) Math.round(value)));
        }
        if (frame != lastPreview) {
            model.previewRigFrame(frame);
            lastPreview = frame;
            if (ik) model.animator.nodePosition(joint, initial);
        }
        var track = channel;
        var pose = animation.pose(channel, frame, initial);
        Consumer<RigAnimation.Pose> key = next -> {
            playingPreview = false;
            animation.key(track, frame, next.value(), next.pole());
            model.previewRigFrame(frame);
            changed.run();
        };
        vector(ui, panel, id + ":value", ik ? "Target (model)" : "Rotation (deg)", pose.value(), ik ? 0.01 : 0.5,
                value -> key.accept(new RigAnimation.Pose(value, pose.pole())));
        if (ik) {
            vector(ui, panel, id + ":pole", "Bend direction", pose.pole(), 0.02,
                    pole -> key.accept(new RigAnimation.Pose(pose.value(), pole)));
        }
        List<Integer> keys = animation.frames(track);
        Rect actions = panel.nextFieldRow();
        if (panel.visible(actions.y(), actions.height())) {
            float width = (actions.width() - 4) / 2;
            if (ui.button(id + ":addKey", "Set Key", new Rect(actions.x(), actions.y(), width, actions.height()))) key.accept(pose);
            if (keys.contains(frame) && ui.button(id + ":removeKey", "Delete Key",
                    new Rect(actions.x() + width + 4, actions.y(), width, actions.height()))) {
                playingPreview = false;
                animation.remove(track, frame);
                model.previewRigFrame(frame);
                changed.run();
            }
        }
        if (!keys.isEmpty()) {
            pick(ui, panel, id + ":keys", "Go to key", keys.contains(frame) ? String.valueOf(frame) : "Choose frame",
                    keys.stream().map(String::valueOf).toList(), value -> seek(Integer.parseInt(value)));
        }
        if (animation.lastFrame() > 0) {
            Rect scrub = panel.nextFieldRow();
            if (panel.visible(scrub.y(), scrub.height())) {
                panel.label(ui, "Scrub", scrub, "Preview the authored animation");
                ui.slider(id + ":scrub", panel.valueRect(scrub), Math.min(frame, animation.lastFrame()), 0,
                        animation.lastFrame(), true, value -> seek((int) Math.round(value)));
            }
        }
        if (animation.lastFrame() > 0) {
            Rect play = panel.nextFieldRow();
            if (panel.visible(play.y(), play.height()) && ui.button(id + ":previewPlay",
                    playingPreview ? "Pause Preview" : "Play Preview", play)) {
                playingPreview = !playingPreview;
                previewStart = ui.time() - frame / (double) RigAnimation.FPS;
            }
        }
    }

    int selectedFrame(Model3D model) { return model == previewModel ? frame : 0; }

    private void seek(int frame) {
        playingPreview = false;
        this.frame = frame;
    }

    private void rebind(Model3D model, Runnable changed) {
        if (model.rigAnimation().rebindIk(new RigAnimation.Channel(joint, middle, root))) {
            model.previewRigFrame(frame);
            changed.run();
        }
    }

    /** Shows the edited joints over the mesh. IK drags preserve viewport depth and key model-space coordinates. */
    boolean viewport(Ui ui, ViewContext view, SceneDocument doc, boolean enabled, boolean free) {
        boolean held = ui.input.isMouseDown(MouseButton.LEFT);
        if (!held) dragging = false;
        var model = previewModel;
        if (!enabled || visibleTrack == null || model == null || model.animator == null || doc.primary() == null
                || !doc.primary().components().contains(model) || model.loaded() != skeleton) {
            dragging = false;
            return false;
        }
        Matrix4f world = model.transform().worldMatrix(new Matrix4f());
        Vector3f end = new Vector3f();
        if (model.animator.nodePosition(joint, end) == null) return false;
        Vector3f screen = new Vector3f();
        if (!view.project(world.transformPosition(end, new Vector3f()), screen)) return false;
        ui.gui.circle(screen.x, screen.y, 4, Theme.HIGHLIGHT);
        if (!visibleTrack.ik()) {
            SkeletonNode selected = nodes.get(visibleTrack.joint());
            for (SkeletonNode child : selected.children) bone(ui, view, world, joint, child.name);
            if (selected.parent != null) bone(ui, view, world, selected.parent.name, joint);
            return false;
        }
        bone(ui, view, world, root, middle);
        bone(ui, view, world, middle, joint);
        var animation = model.rigAnimation();
        var pose = animation.pose(visibleTrack, frame, end);
        if (!view.project(world.transformPosition(pose.value(), new Vector3f()), screen)) return false;
        Rect handle = new Rect(screen.x - 6, screen.y - 6, 12, 12);
        ui.gui.outline(handle, 2, Theme.WARNING);
        if (free && !playingPreview && !ui.input.altDown() && ui.pressed(handle) && Math.abs(world.determinant3x3()) > 1e-12f) {
            dragAnchor.set(screen);
            pressX = ui.mouseX();
            pressY = ui.mouseY();
            dragging = true;
        }
        if (!dragging || !held) return false;
        float dx = ui.mouseX() - pressX, dy = ui.mouseY() - pressY;
        if (dx != 0 || dy != 0) {
            float nx = (dragAnchor.x + dx - view.rect.x()) / view.rect.width() * 2 - 1;
            float ny = 1 - (dragAnchor.y + dy - view.rect.y()) / view.rect.height() * 2;
            var target = view.inverse.transformProject(new Vector3f(nx, ny, dragAnchor.z));
            world.invert().transformPosition(target);
            if (target.isFinite() && target.distanceSquared(pose.value()) > 1e-14f) {
                animation.key(visibleTrack, frame, target, pose.pole());
                model.previewRigFrame(frame);
                doc.changed();
            }
        }
        return true;
    }

    private void bone(Ui ui, ViewContext view, Matrix4f world, String from, String to) {
        Vector3f a = previewModel.animator.nodePosition(from, new Vector3f());
        Vector3f b = previewModel.animator.nodePosition(to, new Vector3f());
        if (a != null && b != null && view.project(world.transformPosition(a), a) && view.project(world.transformPosition(b), b)) {
            ui.gui.line(a.x, a.y, b.x, b.y, 2, Theme.HIGHLIGHT);
        }
    }

    private void collect(SkeletonNode node) {
        if (!node.name.isBlank()) nodes.putIfAbsent(node.name, node);
        for (SkeletonNode child : node.children) collect(child);
    }

    private List<String> ancestors(String name) {
        List<String> names = new ArrayList<>();
        for (SkeletonNode node = nodes.get(name).parent; node != null; node = node.parent) {
            if (nodes.get(node.name) == node) names.add(node.name);
        }
        return names;
    }

    private static void pick(Ui ui, InspectorPanel panel, String id, String label, String current,
                             List<String> names, Consumer<String> set) {
        Rect row = panel.nextFieldRow();
        if (!panel.visible(row.y(), row.height())) return;
        panel.label(ui, label, row, null);
        ui.dropdown(id, panel.valueRect(row), current, names, index -> set.accept(names.get(index)));
    }

    private static void vector(Ui ui, InspectorPanel panel, String id, String label, Vector3f value,
                               double speed, Consumer<Vector3f> set) {
        panel.vectorRow(ui, id, label, new float[]{value.x, value.y, value.z}, speed, v -> set.accept(new Vector3f(v)));
    }
}
