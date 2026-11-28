package org.zeronura.nulzs.studio;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.zeronura.nulzs.core.Engine;
import org.zeronura.nulzs.core.EngineConfig;
import org.zeronura.nulzs.scene.Component;
import org.zeronura.nulzs.scene.Entity;
import org.zeronura.nulzs.scene.SceneFile;
import org.zeronura.nulzs.scene.SceneSettings;
import org.zeronura.nulzs.scene.Signal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ScenePrefabTest {
    @TempDir Path directory;

    public static class Controller extends Component {
        public Entity child;
        public Controller receiver;
        public Entity external;
        public final Signal signal = new Signal();
        public int received;
        public void ping() { received++; }
    }

    private SceneDocument document(Path file) throws IOException {
        var engine = new Engine(EngineConfig.defaults().withAssetRoots(List.of(directory)));
        var catalog = new ComponentCatalog(directory, directory, "game");
        var settings = new SceneSettings();
        settings.mode = SceneSettings.Mode.FLAT_2D;
        return new SceneDocument(engine, catalog, file, file == null ? SceneFile.empty(settings) : SceneFile.read(file));
    }

    @Test
    void placementsKeepLocalReferencesThroughUndoRedoAndReopen() throws IOException {
        var source = document(null);
        var parent = source.createEntity("Stage", null);
        var player = source.createEntity("Player", parent);
        var child = source.createEntity("Hand", player);
        child.transform().position.set(2, 3, 4);
        var controller = source.addComponent(player, new Controller());
        controller.child = child;
        controller.receiver = source.addComponent(child, new Controller());
        controller.external = parent;
        controller.signal.connect(child, Controller.class.getName(), "ping");
        controller.signal.connect(parent, Controller.class.getName(), "ping");
        Path prefab = directory.resolve("prefabs/Player.prefab");
        source.savePrefab(player, prefab);
        assertEquals(AssetKind.PREFAB, AssetKind.of(prefab));
        assertSame(parent, player.parent());
        assertSame(parent, controller.external);
        var destination = document(null);
        destination.placePrefab(prefab, new Vector3f(1, 2, 3));
        Entity first = destination.primary();
        destination.placePrefab(prefab, new Vector3f(6, 7, 8));
        Entity second = destination.primary();
        assertEquals(new Vector3f(6, 7, 8), second.transform().position);
        assertNotEquals(destination.idOf(first), destination.idOf(second));
        assertNotEquals(destination.idOf(first.children().getFirst()), destination.idOf(second.children().getFirst()));
        assertLocal(first);
        assertLocal(second);
        second.get(Controller.class).signal.emit();
        assertEquals(1, second.get(Controller.class).receiver.received);
        assertEquals(0, first.get(Controller.class).receiver.received);
        destination.undo();
        assertEquals(1, destination.scene.roots().size());
        assertLocal(destination.scene.roots().getFirst());
        destination.redo();
        assertEquals(2, destination.scene.roots().size());
        Path scene = directory.resolve("Level.scene");
        destination.save(scene);
        var reopened = document(scene);
        assertEquals(List.of("Player", "Player (1)"), reopened.scene.roots().stream().map(Entity::name).toList());
        reopened.scene.roots().forEach(ScenePrefabTest::assertLocal);
    }

    private static void assertLocal(Entity root) {
        assertNull(root.parent());
        assertEquals(1, root.children().size());
        var child = root.children().getFirst();
        assertEquals(new Vector3f(2, 3, 4), child.transform().position);
        var controller = root.get(Controller.class);
        assertSame(child, controller.child);
        assertSame(child.get(Controller.class), controller.receiver);
        assertNull(controller.external);
        assertEquals(1, controller.signal.connections().size());
        assertSame(child, controller.signal.connections().getFirst().target());
    }

    @Test
    void conflictsAndInvalidPrefabsPreserveExistingWork() throws IOException {
        var document = document(null);
        var entity = document.createEntity("Original", null);
        document.select(entity);
        document.settle();
        String before = document.recorded();
        Path file = directory.resolve("Existing.prefab");
        Files.writeString(file, "existing contents");
        assertThrows(IOException.class, () -> document.savePrefab(entity, file));
        assertEquals("existing contents", Files.readString(file));
        Path broken = directory.resolve("Broken.prefab");
        document.savePrefab(entity, broken);
        var json = SceneFile.read(broken);
        json.put("entities", List.of(Map.of("id", "a"), Map.of("id", "b", "parent", "b")));
        SceneFile.write(broken, json);
        assertThrows(IOException.class, () -> document.placePrefab(broken, new Vector3f()));
        assertSame(entity, document.primary());
        assertEquals(before, document.recorded());
        assertEquals(1, document.scene.entities().size());
    }
}
