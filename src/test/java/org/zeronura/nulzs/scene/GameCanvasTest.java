package org.zeronura.nulzs.scene;

import org.junit.jupiter.api.Test;
import org.zeronura.nulzs.data.Json;
import org.zeronura.nulzs.ui.Rect;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.zeronura.nulzs.scene.GameCanvas.*;

class GameCanvasTest {
    @Test void layoutUsesTheViewportOriginAndAnchorsAtBothAspectRatios() {
        GameCanvas canvas = GameCanvas.starter("Game");
        Widget pause = canvas.widgets.stream().filter(w -> w.action == Action.PAUSE).findFirst().orElseThrow();
        for (Rect view : List.of(new Rect(0, 0, 1280, 720), new Rect(176, 81, 1024, 768))) {
            float scale = GameCanvas.scale(view);
            Rect button = bounds(pause, view);
            assertEquals(view.x() + view.width() - 24 * scale, button.x() + button.width(), .001f);
            assertEquals(view.y() + 24 * scale, button.y(), .001f);
            assertTrue(button.contains(button.centerX(), button.centerY()));
        }
    }

    @Test void sceneRoundTripKeepsAuthoredDataAndResetsRuntimeState() {
        Scene scene = new Scene();
        SceneSettings settings = new SceneSettings();
        settings.mode = SceneSettings.Mode.FLAT_2D;
        GameCanvas canvas = GameCanvas.starter("Tower");
        canvas.start = Page.HUD;
        canvas.setValue("health", .3f);
        canvas.show(Page.PAUSE);
        scene.setGameCanvas(canvas);
        var document = SceneFile.serialize(scene, new HashMap<>(), settings, Map.of());
        Scene copy = new Scene();
        var loaded = SceneFile.instantiate(Json.parseObject(Json.compact(document)), copy, getClass().getClassLoader());
        assertTrue(loaded.problems().isEmpty(), loaded.problems().toString());
        assertEquals(canvas.toJson(), copy.gameCanvas().toJson());
        assertEquals(Page.HUD, copy.gameCanvas().page());
        assertEquals(1f, copy.gameCanvas().value("health"));
        Scene legacy = new Scene();
        SceneFile.instantiate(SceneFile.empty(settings), legacy, getClass().getClassLoader());
        assertNull(legacy.gameCanvas());
        assertFalse(SceneFile.serialize(legacy, new HashMap<>(), settings, Map.of()).containsKey("canvas"));
    }

    @Test void buttonsOnlyActOnTheVisiblePageAndBadTargetsLeaveItOpen() {
        GameCanvas c = GameCanvas.starter("Tower");
        List<String> loads = new ArrayList<>();
        SceneChange load = (restart, target) -> loads.add(restart ? "restart" : target);
        Widget transition = c.add(Page.HUD, Kind.BUTTON, "Next", Anchor.CENTER, 0, 0, 210, 50);
        transition.action = Action.LOAD_SCENE;
        transition.target = "scenes/Tower.scene";
        c.activate(transition, load);
        assertTrue(loads.isEmpty());
        assertTrue(c.blocksSimulation());
        c.activate(button(c, Action.PLAY), load);
        assertFalse(c.blocksSimulation());
        c.activate(transition, load);
        transition.target = "../outside.scene";
        c.activate(transition, load);
        c.activate(button(c, Action.PAUSE), load);
        assertTrue(c.blocksSimulation());
        c.activate(button(c, Action.RESTART), load);
        c.activate(button(c, Action.RESUME), load);
        assertEquals(Page.HUD, c.page());
        assertEquals(List.of("scenes/Tower.scene", "restart"), loads);
    }

    @Test void sceneTargetsUsePortableAssetPaths() {
        assertEquals("scenes/Tower.scene", scenePath("scenes\\old\\..\\Tower.scene"));
        assertEquals("scenes/Tower.scene", scenePath("scenes/./Tower.scene"));
        assertThrows(IllegalArgumentException.class, () -> scenePath("..\\outside.scene"));
        assertThrows(IllegalArgumentException.class, () -> scenePath("C:\\levels\\Tower.scene"));
        assertThrows(IllegalArgumentException.class, () -> scenePath("C:Tower.scene"));
    }

    private static Widget button(GameCanvas canvas, Action action) {
        return canvas.widgets.stream().filter(w -> w.kind == Kind.BUTTON && w.action == action).findFirst().orElseThrow();
    }
}
