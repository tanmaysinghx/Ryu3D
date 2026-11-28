package org.zeronura.nulzs.studio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.zeronura.nulzs.audio.AudioSource;
import org.zeronura.nulzs.core.Engine;
import org.zeronura.nulzs.core.EngineConfig;
import org.zeronura.nulzs.scene.Entity;
import org.zeronura.nulzs.scene.Scene;
import org.zeronura.nulzs.scene.SceneFile;
import org.zeronura.nulzs.scene.SceneHost;
import org.zeronura.nulzs.scene.SceneSettings;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AudioSourceTest {
    @TempDir Path root;

    @Test
    void playsOnlyOnTheFirstEnabledSimulationStep() {
        class CountingSource extends AudioSource {
            int plays;
            @Override public void play() { plays++; }
        }
        Scene scene = new Scene();
        Entity bell = new Entity("Bell");
        var automatic = bell.add(new CountingSource());
        automatic.setEnabled(false);
        var manual = bell.add(new CountingSource());
        manual.playOnStart = false;
        scene.add(bell);
        SceneHost.start(scene);
        SceneHost.preRender(scene, 1);
        assertEquals(0, automatic.plays);
        SceneHost.update(scene, 0.01f);
        assertEquals(0, automatic.plays);
        automatic.setEnabled(true);
        SceneHost.fixedUpdate(scene, 0.01f);
        SceneHost.update(scene, 0.01f);
        assertEquals(1, automatic.plays);
        assertEquals(0, manual.plays);
    }

    @Test
    @Timeout(10)
    void savedAndLiveUsagesSurviveRenameFolderMoveAndReopen() throws Exception {
        Path folder = Files.createDirectory(root.resolve("sounds"));
        Path clip = Files.createFile(folder.resolve("bell.ogg"));
        var config = EngineConfig.defaults().withAssetRoots(List.of(root));
        var engine = new Engine(config);
        var catalog = new ComponentCatalog(root, root, "game");
        var level = root.resolve("Village.scene");
        var gate = root.resolve("Gate.scene");
        var doc = new SceneDocument(engine, catalog, null, SceneFile.empty(new SceneSettings()));
        String id;
        try {
            var entity = doc.createEntity("Bell", null);
            var source = doc.addComponent(entity, new AudioSource());
            source.clip = "sounds/bell.ogg";
            source.volume = 0.4f;
            source.playOnStart = false;
            SceneFile.write(gate, doc.toJson()); // project-relative reference
            doc.savePrefab(entity, root.resolve("Bell.prefab"));
            doc.save(level);
            id = source.clip;
            assertTrue(id.startsWith("asset:"));
            engine.assets().moveProjectAsset(clip, folder.resolve("chime.ogg"));
            engine.assets().moveProjectAsset(folder, root.resolve("audio"));
        } finally {
            doc.dispose();
        }

        var reopened = new Engine(config);
        var assets = reopened.assets();
        Path moved = root.resolve("audio/chime.ogg");
        assertEquals(moved, assets.resolveSound(id));
        assertEquals("audio/chime.ogg", assets.soundLabel("sounds/bell.ogg"));
        assertNull(assets.resolveTexture(id));
        assertNull(assets.resolveModel(id));
        assertFalse(Files.readString(moved.resolveSibling("chime.ogg.nulzs-asset")).contains("spritePixelArt"));
        doc = new SceneDocument(reopened, catalog, level, SceneFile.read(level));
        try (var usages = new AssetUsages()) {
            var entity = doc.scene.find("Bell");
            var source = entity.get(AudioSource.class);
            assertEquals(id, source.clip);
            assertEquals(0.4f, source.volume);
            assertFalse(source.playOnStart);
            var used = new AssetUsages.Use(level, doc.idOf(entity), "Bell");
            var legacy = new AssetUsages.Use(gate, used.id(), "Bell");
            AssetUsages.Results result;
            do {
                result = usages.find(root, assets, moved, AssetKind.AUDIO, doc, catalog.loader());
                if (result.searching()) Thread.sleep(5);
            } while (result.searching());
            assertEquals(List.of(used, legacy), result.uses());
            assertTrue(AssetUsages.usesAsset(entity, moved, assets, AssetKind.AUDIO));
            source.clip = "";
            doc.changed();
            assertEquals(List.of(legacy), usages.find(root, assets, moved, AssetKind.AUDIO, doc, catalog.loader()).uses());
        } finally {
            doc.dispose();
        }
    }
}
