package org.zeronura.nulzs.input;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.zeronura.nulzs.input.InputMap.Binding;
import org.zeronura.nulzs.input.InputMap.PadBinding;
import org.zeronura.nulzs.input.ProjectInputActions.Action;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ProjectInputActionsTest {
    @Test void editedBindingsDriveTheSameActionOnBothDevices(@TempDir Path dir) throws Exception {
        var profile = new ProjectInputActions(List.of(new Action("jump", "Jump", List.of(Binding.key(Key.J)),
                List.of(PadBinding.button(Gamepad.X), PadBinding.stick(Gamepad.RIGHT_Y, -1)))));
        Path file = dir.resolve(ProjectInputActions.FILE);
        profile.write(file);
        var reopened = ProjectInputActions.read(file);
        assertEquals(profile, reopened);
        var input = new Input();
        ProjectInputActions.defaults().apply(input.actions());
        reopened.apply(input.actions());
        input.beginFrame();
        input.setKey(Key.SPACE, true);
        input.gamepad().set(Gamepad.A, true);
        assertFalse(input.actions().isPressed("jump"));
        input.setKey(Key.J, true);
        assertTrue(input.actions().isPressed("jump"));
        input.setKey(Key.J, false);
        input.gamepad().set(Gamepad.X, true);
        assertTrue(input.actions().isPressed("jump"));
        input.gamepad().set(Gamepad.X, false);
        input.gamepad().setAxis(Gamepad.RIGHT_Y, -0.8f);
        assertEquals(0.8f, input.actions().strength("jump"));
    }

    @Test void switchingProjectDropsPreviousDefinitionsAndPersonalOverridesWin() {
        var map = new Input().actions();
        new ProjectInputActions(List.of(new Action("dash", "Dash", List.of(Binding.key(Key.E)),
                List.of(PadBinding.button(Gamepad.B))))).apply(map);
        map.clearForGame();
        ProjectInputActions.defaults().apply(map);
        assertTrue(map.bindingsOf("dash").isEmpty());
        assertTrue(map.padBindingsOf("dash").isEmpty());
        map.restore(Map.of("jump","J"));
        assertEquals(List.of(Binding.key(Key.J)), map.bindingsOf("jump"));
        map.resetToDefaults();
        assertEquals(List.of(Binding.key(Key.SPACE)), map.bindingsOf("jump"));
    }
}
