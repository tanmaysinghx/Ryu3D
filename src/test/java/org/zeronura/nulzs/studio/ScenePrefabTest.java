package org.zeronura.nulzs.studio;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.zeronura.nulzs.core.Assets;
import org.zeronura.nulzs.core.Engine;
import org.zeronura.nulzs.core.EngineConfig;
import org.zeronura.nulzs.data.Json;
import org.zeronura.nulzs.scene.Component;
import org.zeronura.nulzs.scene.Entity;
import org.zeronura.nulzs.scene.FileScene;
import org.zeronura.nulzs.scene.SceneHost;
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
        public float speed = 2f;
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

    @Test
    void applyUpdatesPeersAndRuntimeWhileKeepingLocalFieldsPlacementAndWiring() throws IOException {
        var doc = document(null);
        var root = doc.createEntity("Player", null);
        var child = doc.createEntity("Hand", root);
        var script = doc.addComponent(root, new Controller());
        script.child = child;
        Path prefab = directory.resolve("Player.prefab");
        doc.savePrefab(root, prefab);
        String firstId = doc.idOf(root);
        doc.placePrefab(prefab, new Vector3f(7, 8, 9));
        var second = doc.primary();
        String secondId = doc.idOf(second);
        second.get(Controller.class).received = 17;
        var target = doc.createEntity("Camera", null);
        second.get(Controller.class).external = target;
        doc.changed();
        Path level = directory.resolve("Level.scene");
        doc.save(level);
        script.speed = 5f;
        doc.changed();
        assertEquals(1, doc.prefabOverrides(root).size());
        doc.applyPrefabOverrides(root);
        var updated = doc.byId.get(secondId);
        assertEquals(5f, updated.get(Controller.class).speed);
        assertEquals(17, updated.get(Controller.class).received);
        assertEquals(new Vector3f(7, 8, 9), updated.transform().position);
        assertSame(updated.children().getFirst(), updated.get(Controller.class).child);
        assertSame(doc.scene.find("Camera"), updated.get(Controller.class).external);
        assertTrue(doc.prefabOverrides(doc.byId.get(firstId)).isEmpty());
        assertEquals(1, doc.prefabOverrides(updated).size());

        // This scene was saved before Apply. Both loading paths must resolve the updated source.
        var reopened = document(level);
        assertEquals(5f, reopened.byId.get(secondId).get(Controller.class).speed);
        assertEquals(17, reopened.byId.get(secondId).get(Controller.class).received);
        var runtime = new FileScene("Level.scene");
        SceneHost.attach(runtime, new Engine(EngineConfig.defaults().withAssetRoots(List.of(directory))));
        SceneHost.start(runtime);
        assertEquals(5f, runtime.entityById(secondId).get(Controller.class).speed);
        assertSame(runtime.find("Camera"), runtime.entityById(secondId).get(Controller.class).external);
        SceneHost.detach(runtime);

        doc.refreshPrefabs(updated);
        assertEquals(0, doc.byId.get(secondId).get(Controller.class).received);
        doc.undo();
        assertEquals(17, doc.byId.get(secondId).get(Controller.class).received);
        assertEquals(5f, doc.byId.get(secondId).get(Controller.class).speed);
        doc.redo();
        assertEquals(0, doc.byId.get(secondId).get(Controller.class).received);
    }

    @Test
    void childOverridesSurviveRefreshAndMissingPrefabKeepsTheSavedScenePlayable() throws IOException {
        var doc = document(null);
        var root = doc.createEntity("Door", null);
        var child = doc.createEntity("Handle", root);
        Path prefab = directory.resolve("Door.prefab");
        doc.savePrefab(root, prefab);
        doc.placePrefab(prefab, new Vector3f());
        String placedChild = doc.idOf(doc.primary().children().getFirst());
        doc.byId.get(placedChild).transform().scale.set(3f);
        child.transform().position.set(1, 2, 3);
        doc.changed();
        doc.applyPrefabOverrides(child);
        assertEquals(new Vector3f(1, 2, 3), doc.byId.get(placedChild).transform().position);
        assertEquals(new Vector3f(3f), doc.byId.get(placedChild).transform().scale);
        Path scene = directory.resolve("Door.scene");
        doc.save(scene);
        Files.delete(prefab);
        var opened = document(scene);
        assertEquals(new Vector3f(3f), opened.byId.get(placedChild).transform().scale);
        assertFalse(opened.problems.isEmpty());
        assertThrows(IOException.class, () -> opened.applyPrefabOverrides(opened.byId.get(placedChild)));
        assertFalse(Files.exists(prefab));
    }

    @Test
    void refreshMergesExternalSourceEditsWithConflictingLocalOverrides() throws IOException {
        var doc = document(null);
        var player = doc.createEntity("Player", null);
        doc.addComponent(player, new Controller());
        Path prefab = directory.resolve("Player.prefab");
        doc.savePrefab(player, prefab);
        String original = doc.idOf(player);
        doc.placePrefab(prefab, new Vector3f());
        String copy = doc.idOf(doc.primary());
        doc.primary().get(Controller.class).speed = 9f;
        doc.changed();

        var json = SceneFile.read(prefab);
        var node = Json.objects(json, "entities").getFirst();
        var component = Json.objects(node, "components").getFirst();
        var fields = Json.object(component, "fields");
        fields.put("speed", 4); // JSON written by hand can use an integer for a float property.
        fields.put("received", 11);
        SceneFile.write(prefab, json);
        assertTrue(doc.refreshPrefabs(null).isEmpty());
        assertEquals(4f, doc.byId.get(original).get(Controller.class).speed);
        assertTrue(doc.prefabOverrides(doc.byId.get(original)).isEmpty());
        assertEquals(9f, doc.byId.get(copy).get(Controller.class).speed);
        assertEquals(11, doc.byId.get(copy).get(Controller.class).received);
        assertEquals(1, doc.prefabOverrides(doc.byId.get(copy)).size());
        doc.refreshPrefabs(doc.byId.get(copy));
        assertEquals(4f, doc.byId.get(copy).get(Controller.class).speed);
    }

    @Test
    void usagesGroupChildOverridesByNearestPlacementAndOverlayUnsavedEdits() throws Exception {
        var doc = document(null);
        var original = doc.createEntity("Player", null);
        var hand = doc.createEntity("Hand", original);
        doc.addComponent(hand, new Controller());
        Path asset = directory.resolve("Player.prefab");
        doc.savePrefab(original, asset);
        doc.placePrefab(asset, new Vector3f());
        Entity nested = doc.primary();
        nested.setName("Player");
        doc.reparent(nested, original, Integer.MAX_VALUE);
        nested.children().getFirst().get(Controller.class).speed = 9f;
        nested.children().getFirst().tag("modified");
        Path level = directory.resolve("Level.scene");
        doc.save(level);
        Path other = directory.resolve("Other.scene");
        Files.copy(level, other);
        var originalRow = new AssetUsages.Use(level, doc.idOf(original), "Player", 0, false);
        var nestedRow = new AssetUsages.Use(level, doc.idOf(nested), "Player", 2, false);
        var resolver = new org.zeronura.nulzs.core.Assets(List.of(directory), () -> false);
        var loader = getClass().getClassLoader();
        assertEquals(List.of(originalRow, nestedRow), PrefabUsages.live(resolver, asset, doc));
        var index = AssetUsages.scan(directory, resolver, loader);
        assertEquals(List.of(originalRow, nestedRow), index.of(AssetKind.PREFAB).get(asset).stream()
                .filter(use -> level.equals(use.scene())).toList());

        doc.delete(List.of(nested));
        hand.get(Controller.class).speed = 7f;
        doc.changed();
        try (var usages = new AssetUsages()) {
            AssetUsages.Results result;
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
            do {
                result = usages.find(directory, resolver, asset, AssetKind.PREFAB, doc, loader);
                if (!result.searching()) break;
                Thread.sleep(5);
            } while (System.nanoTime() < deadline);
            assertFalse(result.searching());
            assertEquals(List.of(new AssetUsages.Use(level, originalRow.id(), "Player", 1, false),
                    new AssetUsages.Use(other, originalRow.id(), "Player", 0, false),
                    new AssetUsages.Use(other, nestedRow.id(), "Player", 2, false)), result.uses());
        }

        // An old saved override that now equals the prefab default is inherited when the scene opens.
        hand.get(Controller.class).speed = 9f;
        doc.changed();
        doc.applyPrefabOverrides(hand);
        var updated = AssetUsages.scan(directory, resolver, loader);
        assertEquals(1, updated.of(AssetKind.PREFAB).get(asset).stream()
                .filter(use -> other.equals(use.scene()) && nestedRow.id().equals(use.id())).findFirst().orElseThrow().overrides());
    }

    @Test
    void stableIdSurvivesFileAndFolderMovesAcrossEditorRuntimeAndUsedBy() throws IOException {
        var author = document(null);
        Entity player = author.createEntity("Player", null);
        Entity hand = author.createEntity("Hand", player);
        author.addComponent(player, new Controller()).child = hand;
        Path prefab = directory.resolve("Player.prefab");
        author.savePrefab(player, prefab);
        String id = player.prefabLink().assetId();
        assertTrue(id.startsWith("asset:"));
        Path first = directory.resolve("First.scene");
        author.save(first);
        var level = document(null);
        level.placePrefab(prefab, new Vector3f(7, 8, 9));
        level.primary().get(Controller.class).received = 17;
        level.changed();
        Path second = directory.resolve("Second.scene");
        level.save(second);
        String savedFirst = Files.readString(first), savedSecond = Files.readString(second);

        var assets = new Assets(List.of(directory), () -> false);
        Path folder = Files.createDirectory(directory.resolve("Actors"));
        assets.moveProjectAsset(prefab, folder.resolve("Hero.prefab"));
        Path characters = directory.resolve("Characters");
        assets.moveProjectAsset(folder, characters);
        Path hero = characters.resolve("Hero.prefab");
        assertEquals(hero, assets.resolvePrefab(id));
        assertEquals(savedFirst, Files.readString(first));
        assertEquals(savedSecond, Files.readString(second));
        // The old path is free for a completely different asset.
        var replacementDoc = document(null);
        var replacement = replacementDoc.createEntity("NPC", null);
        replacementDoc.savePrefab(replacement, prefab);
        assertNotEquals(id, replacement.prefabLink().assetId());
        assets.refreshTextureReferences();

        author = document(first);
        player = author.scene.find("Player");
        assertEquals("Characters/Hero.prefab", player.prefabLink().asset());
        player.get(Controller.class).speed = 5;
        author.changed();
        author.applyPrefabOverrides(player);
        level = document(second);
        var heroInstance = level.scene.find("Player");
        assertEquals(id, heroInstance.prefabLink().assetId());
        assertEquals(5f, heroInstance.get(Controller.class).speed);
        assertEquals(17, heroInstance.get(Controller.class).received);
        assertSame(heroInstance.children().getFirst(), heroInstance.get(Controller.class).child);
        assertEquals(new Vector3f(7, 8, 9), heroInstance.transform().position);
        var usages = AssetUsages.scan(directory, assets, getClass().getClassLoader()).of(AssetKind.PREFAB);
        assertEquals(List.of(first, second), usages.get(hero).stream().map(AssetUsages.Use::scene).toList());
        assertEquals(List.of(0, 1), usages.get(hero).stream().map(AssetUsages.Use::overrides).toList());
        assertFalse(usages.containsKey(prefab));
        assertEquals(1, PrefabUsages.live(assets, hero, level).size());
        assertTrue(level.refreshPrefabs(heroInstance).isEmpty());
        assertEquals(0, level.scene.find("Player").get(Controller.class).received);
        var runtime = new FileScene("Second.scene");
        SceneHost.attach(runtime, new Engine(EngineConfig.defaults().withAssetRoots(List.of(directory))));
        SceneHost.start(runtime);
        assertEquals(5f, runtime.find("Player").get(Controller.class).speed);
        assertEquals(17, runtime.find("Player").get(Controller.class).received);
        SceneHost.detach(runtime);
    }

    @Test
    void oldPathOnlySceneUpgradesWithoutManualRelinkingEvenWhenTheOldPathIsReused() throws IOException {
        var doc = document(null);
        var player = doc.createEntity("Player", null);
        doc.addComponent(player, new Controller());
        Path prefab = directory.resolve("Player.prefab");
        Path scene = directory.resolve("Legacy.scene");
        doc.savePrefab(player, prefab);
        doc.save(scene);
        // Reproduce a project from before prefab IDs: baked fields, only a source path, and no sidecar.
        var json = SceneFile.read(scene);
        var link = Json.object(Json.objects(json, "entities").getFirst(), "prefab");
        link.remove("assetId");
        SceneFile.write(scene, json);
        Files.delete(directory.resolve("Player.prefab.nulzs-asset"));
        assertNull(document(scene).scene.find("Player").prefabLink().assetId());
        assertFalse(Assets.hasAssetMetadata(prefab));

        var assets = new Assets(List.of(directory), () -> false);
        Path renamed = directory.resolve("Hero.prefab");
        assets.moveProjectAsset(prefab, renamed);
        var replacementDoc = document(null);
        replacementDoc.savePrefab(replacementDoc.createEntity("Other", null), prefab);
        var upgraded = document(scene);
        var instance = upgraded.scene.find("Player");
        assertEquals("Hero.prefab", instance.prefabLink().asset());
        assertEquals(assets.prefabId(renamed), instance.prefabLink().assetId());
        assertNotNull(instance.prefabLink().assetId());
        upgraded.save(scene);
        assertEquals(instance.prefabLink().assetId(), Json.object(Json.objects(SceneFile.read(scene), "entities")
                .getFirst(), "prefab").get("assetId"));

        // A missing or duplicated stable ID must never resolve via the stored display path.
        Path duplicate = directory.resolve("Duplicate.prefab");
        Files.copy(renamed, duplicate);
        Files.copy(directory.resolve("Hero.prefab.nulzs-asset"), directory.resolve("Duplicate.prefab.nulzs-asset"));
        assertFalse(document(scene).problems.isEmpty());
        Files.delete(renamed);
        Files.delete(duplicate);
        var missing = document(scene);
        assertFalse(missing.problems.isEmpty());
        assertThrows(IOException.class, () -> missing.applyPrefabOverrides(missing.scene.find("Player")));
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
        assertEquals(before, document.recorded());
        Path broken = directory.resolve("Broken.prefab");
        document.savePrefab(entity, broken);
        before = document.recorded();
        var json = SceneFile.read(broken);
        json.put("entities", List.of(Map.of("id", "a"), Map.of("id", "b", "parent", "b")));
        SceneFile.write(broken, json);
        assertThrows(IOException.class, () -> document.placePrefab(broken, new Vector3f()));
        assertSame(entity, document.primary());
        assertEquals(before, document.recorded());
        assertEquals(1, document.scene.entities().size());
    }
}
