package org.zeronura.nulzs.input;

import org.zeronura.nulzs.data.Json;
import org.zeronura.nulzs.input.InputMap.Binding;
import org.zeronura.nulzs.input.InputMap.PadBinding;
import org.zeronura.nulzs.scene.SceneFile;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Project-owned action defaults, applied before personal bindings from the settings screen. */
public record ProjectInputActions(List<Action> actions) {
    public static final String FILE = "settings/input-actions.json";
    public record Action(String id, String label, List<Binding> keys, List<PadBinding> pad) {
        public Action {
            keys = List.copyOf(keys);
            pad = List.copyOf(pad);
            if (!id.matches("[a-z][a-z0-9_]*") || label.isBlank() || keys.size() > InputMap.SLOTS || pad.size() > InputMap.SLOTS) {
                throw new IllegalArgumentException("Invalid input action: " + id);
            }
        }
    }
    private static final List<String> STICKS = List.of("LEFT_STICK_LEFT", "LEFT_STICK_RIGHT", "LEFT_STICK_UP", "LEFT_STICK_DOWN",
            "RIGHT_STICK_LEFT", "RIGHT_STICK_RIGHT", "RIGHT_STICK_UP", "RIGHT_STICK_DOWN");

    public ProjectInputActions {
        actions = List.copyOf(actions);
        var ids = new HashSet<String>();
        for (Action action : actions) if (!ids.add(action.id)) throw new IllegalArgumentException("Duplicate action: " + action.id);
    }

    public static ProjectInputActions defaults() {
        InputMap map = new InputMap(null);
        StandardActions.define(map);
        map.bindPad(StandardActions.JUMP, Gamepad.A);
        return new ProjectInputActions(map.definitions().stream().map(d -> new Action(d.action(), d.label(),
                d.defaults(), map.padBindingsOf(d.action()))).toList());
    }

    public void apply(InputMap map) {
        for (Action a : actions) {
            String group = StandardActions.isMovement(a.id) ? StandardActions.MOVEMENT : "Project actions";
            map.define(a.id, a.label, group, a.keys.toArray(Binding[]::new));
            map.replacePadBindings(a.id, a.pad);
        }
    }

    public static String padName(PadBinding binding) {
        if (!binding.isStick()) return Gamepad.saveName(binding.button());
        return STICKS.get(binding.axis() * 2 + (binding.sign() > 0 ? 1 : 0));
    }

    public static PadBinding parsePad(String name) {
        int direction = STICKS.indexOf(name);
        if (direction >= 0) return PadBinding.stick(direction / 2, direction % 2 == 0 ? -1 : 1);
        int button = Gamepad.code(name);
        if (button < 0) throw new IllegalArgumentException("Unknown gamepad binding: " + name);
        return PadBinding.button(button);
    }

    public static List<String> padChoices() {
        List<String> choices = new ArrayList<>();
        for (int i = 0; i < Gamepad.BUTTON_COUNT; i++) choices.add(Gamepad.saveName(i));
        choices.addAll(STICKS);
        return List.copyOf(choices);
    }

    private static Binding parseKey(Object value) {
        Binding b = Binding.parse(String.valueOf(value));
        if (b == null || b.code() < 0 || b.code() >= (b.mouse() ? Input.MOUSE_BUTTON_COUNT : Input.KEY_COUNT)) {
            throw new IllegalArgumentException("Unknown key or mouse binding: " + value);
        }
        return b;
    }

    public static ProjectInputActions read(Path file) throws IOException {
        Map<String, Object> json = SceneFile.read(file);
        if (Json.integer(json, "format") != 1) throw new IllegalArgumentException("Unsupported input actions format");
        return new ProjectInputActions(Json.objects(json, "actions").stream().map(a -> new Action(
                Json.string(a, "id"), Json.string(a, "label"), Json.list(a, "keys").stream().map(ProjectInputActions::parseKey).toList(),
                Json.list(a, "gamepad").stream().map(v -> parsePad(String.valueOf(v))).toList())).toList());
    }

    public void write(Path file) throws IOException {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Action a : actions) {
            var row = new LinkedHashMap<String, Object>();
            row.put("id", a.id);
            row.put("label", a.label);
            row.put("keys", a.keys.stream().map(Binding::save).toList());
            row.put("gamepad", a.pad.stream().map(ProjectInputActions::padName).toList());
            rows.add(row);
        }
        SceneFile.write(file, Map.of("format", 1, "actions", rows));
    }
}
