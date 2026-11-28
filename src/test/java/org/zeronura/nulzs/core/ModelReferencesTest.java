package org.zeronura.nulzs.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.zeronura.nulzs.graphics3d.Model3D;
import org.zeronura.nulzs.scene.Entity;
import org.zeronura.nulzs.scene.Scene;
import org.zeronura.nulzs.scene.SceneFile;
import org.zeronura.nulzs.scene.SceneSettings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ModelReferencesTest {
    @TempDir Path project;

    private Assets assets() {
        return new Assets(List.of(project), () -> false);
    }

    private void saveScene(Path file, String reference) throws IOException {
        Scene scene = new Scene();
        Entity lantern = new Entity("Lantern");
        lantern.add(new Model3D(reference));
        scene.add(lantern);
        SceneFile.write(file, SceneFile.serialize(scene, new HashMap<>(), new SceneSettings(), null));
    }

    private String readModelPath(Path file) throws IOException {
        Scene scene = new Scene();
        SceneFile.instantiate(SceneFile.read(file), scene, getClass().getClassLoader());
        return scene.find("Lantern").get(Model3D.class).path;
    }

    @Test
    void twoScenesKeepTheirModelAfterFileRenameFolderMoveAndRestart() throws IOException {
        Path models = Files.createDirectory(project.resolve("models"));
        Path lantern = Files.createFile(models.resolve("Lantern.glb"));
        Assets editor = assets();
        String id = editor.trackModel("models/Lantern.glb");
        assertTrue(id.startsWith("asset:"));
        Path first = project.resolve("Courtyard.scene");
        Path second = project.resolve("Gate.scene");
        saveScene(first, id);
        saveScene(second, "models/Lantern.glb");
        editor.moveProjectAsset(lantern, models.resolve("Stone.glb"));
        editor.moveProjectAsset(models, project.resolve("props"));

        Assets restarted = assets();
        Path expected = project.resolve("props/Stone.glb");
        assertEquals(expected, restarted.resolveModel(readModelPath(first)));
        assertEquals(expected, restarted.resolveModel(readModelPath(second)));
        assertEquals(id, restarted.trackModel(readModelPath(second)));
        assertEquals("props/Stone.glb", restarted.modelLabel(id));
        assertEquals("props/Stone.glb", restarted.modelLabel("models/Lantern.glb"));

        Files.createDirectory(models);
        Files.createFile(lantern);
        String replacement = restarted.trackModel("models/Lantern.glb");
        assertNotEquals(id, replacement);
        assertEquals(expected, restarted.resolveModel(id));
        assertEquals(lantern, restarted.resolveModel(replacement));
    }

    @Test
    void movingAnUntrackedFolderRegistersLegacyModelsWithoutWritingIntoSharedRoots() throws IOException {
        Path content = Files.createDirectories(project.resolve("assets/set"));
        Files.createFile(content.resolve("stand.OBJ"));
        Files.createFile(project.resolve("shared.obj"));
        Assets editor = new Assets(List.of(content.getParent(), project), () -> false);
        editor.moveProjectAsset(content, content.resolveSibling("garden"));

        assertEquals(content.resolveSibling("garden/stand.OBJ"), editor.resolveModel("set/stand.OBJ"));
        assertEquals("shared.obj", editor.trackModel("shared.obj"));
        assertFalse(Assets.hasAssetMetadata(project.resolve("shared.obj")));
        assertEquals("missing.glb", editor.trackModel("missing.glb"));
    }

    @Test
    void modelIdsAreSeparateFromTextureAndPrefabIds() throws IOException {
        Path file = Files.createFile(project.resolve("tree.glb"));
        Files.createFile(project.resolve("icon.png"));
        Assets editor = assets();
        String id = editor.trackModel("tree.glb");
        assertNull(editor.resolveTexture(id));
        assertNull(editor.resolvePrefab(id));
        assertNull(editor.resolveModel(editor.trackTexture("icon.png")));
        assertEquals("icon.png", editor.trackModel("icon.png"));
        assertFalse(Files.readString(project.resolve("tree.glb.nulzs-asset")).contains("spritePixelArt"));
        Files.delete(file);
        editor.refreshTextureReferences();
        assertNull(editor.resolveModel(id));
        assertNull(editor.modelLabel(id));
    }
}
