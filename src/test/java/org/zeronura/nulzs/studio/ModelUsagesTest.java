package org.zeronura.nulzs.studio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.zeronura.nulzs.core.Engine;
import org.zeronura.nulzs.core.EngineConfig;
import org.zeronura.nulzs.graphics3d.Model3D;
import org.zeronura.nulzs.scene.SceneFile;
import org.zeronura.nulzs.scene.SceneSettings;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ModelUsagesTest {
    @TempDir Path root;

    public static class Prop extends Model3D {}

    @Test
    @Timeout(10)
    void combinesLiveEditsAndSavedEntitiesAfterMovingAModel() throws Exception {
        var engine = new Engine(EngineConfig.defaults().withAssetRoots(List.of(root)));
        var assets = engine.assets();
        var catalog = new ComponentCatalog(root, root, "game");
        Path model = Files.createFile(root.resolve("stand.obj"));
        String id = assets.trackModel("stand.obj");
        var doc = new SceneDocument(engine, catalog, null, SceneFile.empty(new SceneSettings()));
        var old = doc.createEntity("Stand", null);
        doc.addComponent(old, new Model3D()).path = id;
        Path active = root.resolve("Active.scene");
        doc.save(active);
        Path other = root.resolve("Other.scene");
        var legacy = Map.of("type", "org.zeronura.engine.graphics3d.Model3D", "fields", Map.of("path", "stand.obj"));
        var prop = Map.of("type", Prop.class.getName(), "fields", Map.of("path", id));
        SceneFile.write(other, Map.of("entities", List.of(
                Map.of("id", "a", "name", "Stand", "components", List.of(legacy, prop)),
                Map.of("id", "b", "name", "Stand", "components", List.of(prop)),
                Map.of("id", "c", "components", List.of(Map.of("type", "MissingScript", "fields", Map.of("path", id)))))));

        try (var usages = new AssetUsages()) {
            assertEquals(3, results(usages, doc, model).size());
            doc.delete(List.of(old));
            var live = doc.createEntity("Unsaved stand", null);
            var component = doc.addComponent(live, new Prop());
            component.path = "stand.obj";
            var expected = List.of(new AssetUsages.Use(active, doc.idOf(live), live.name()),
                    new AssetUsages.Use(other, "a", "Stand"), new AssetUsages.Use(other, "b", "Stand"));
            assertEquals(expected, results(usages, doc, model));

            Path moved = Files.createDirectory(root.resolve("props")).resolve("lectern.obj");
            assets.moveProjectAsset(model, moved);
            assertEquals(expected, results(usages, doc, moved));
            assertTrue(AssetUsages.usesAsset(doc.byId.get(expected.getFirst().id()), moved, assets, AssetKind.MODEL));
            component.path = "";
            doc.changed();
            assertEquals(expected.subList(1, 3), results(usages, doc, moved));
            assertFalse(AssetUsages.usesAsset(live, moved, assets, AssetKind.MODEL));
        } finally {
            doc.dispose();
        }
    }

    private List<AssetUsages.Use> results(AssetUsages usages, SceneDocument doc, Path model) throws InterruptedException {
        while (true) {
            var result = usages.find(root, doc.scene.assets(), model, AssetKind.MODEL, doc, getClass().getClassLoader());
            if (!result.searching()) {
                assertTrue(result.unreadable().isEmpty());
                return result.uses();
            }
            Thread.sleep(5);
        }
    }
}
