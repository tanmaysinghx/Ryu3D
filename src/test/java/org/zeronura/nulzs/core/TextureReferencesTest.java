package org.zeronura.nulzs.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.zeronura.nulzs.graphics2d.Sprite2D;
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

class TextureReferencesTest {

    @TempDir Path directory;

    private Assets assets() {
        return new Assets(List.of(directory), () -> false);
    }

    private Path image(String relative) throws IOException {
        Path file = directory.resolve(relative);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, "texture data");
    }

    @Test
    void aSavedSpriteKeepsItsTextureAfterRenameMoveFolderRenameAndRestart() throws IOException {
        Path original = image("hero.png");
        Assets editor = assets();
        String reference = editor.trackTexture("hero.png");
        assertTrue(reference.startsWith("asset:"));
        assertEquals(reference, editor.trackTexture("hero.png"));

        Scene scene = new Scene();
        Entity hero = new Entity("Hero");
        hero.add(new Sprite2D(reference, 64f, 64f));
        scene.add(hero);
        Path saved = directory.resolve("Scene.scene");
        SceneFile.write(saved, SceneFile.serialize(scene, new HashMap<>(), new SceneSettings(), null));

        int before = editor.revision(reference);
        Path renamed = original.resolveSibling("hero-idle.png");
        editor.moveProjectAsset(original, renamed);
        assertEquals(renamed, editor.resolveTexture(reference));
        assertNotEquals(before, editor.revision(reference));
        Path folder = Files.createDirectory(directory.resolve("sprites"));
        editor.moveProjectAsset(renamed, folder.resolve(renamed.getFileName()));
        Path movedFolder = directory.resolve("characters");
        editor.moveProjectAsset(folder, movedFolder);

        Scene restored = new Scene();
        SceneFile.instantiate(SceneFile.read(saved), restored, getClass().getClassLoader());
        String restoredReference = restored.find("Hero").get(Sprite2D.class).image;
        Assets restarted = assets();
        Path texture = movedFolder.resolve(renamed.getFileName());
        assertEquals(reference, restoredReference);
        assertEquals(texture, restarted.resolveTexture(restoredReference));
        assertEquals("characters/hero-idle.png", restarted.textureLabel(restoredReference));
        assertEquals(texture, restarted.resolveTexture("hero.png"));
        assertEquals(texture, restarted.resolveTexture("hero-idle.png"));
        assertEquals(texture, restarted.resolveTexture("sprites/hero-idle.png"));

        int beforeReimport = restarted.revision(restoredReference);
        restarted.reloadTexture("characters/hero-idle.png");
        assertNotEquals(beforeReimport, restarted.revision(restoredReference));
    }

    @Test
    void movingAnUntrackedFolderKeepsLegacyPathsAndOtherRootsStillWork() throws IOException {
        Path original = image("sprites/box.png");
        Path common = Files.createDirectory(directory.resolve("common"));
        Path shared = Files.writeString(common.resolve("shared.png"), "shared texture");
        Assets editor = new Assets(List.of(directory, common), () -> false);
        assertEquals(shared, editor.resolveTexture("shared.png"));
        editor.moveProjectAsset(original.getParent(), directory.resolve("tiles"));

        Assets restarted = assets();
        Path moved = directory.resolve("tiles/box.png");
        assertEquals(moved, restarted.resolveTexture("sprites/box.png"));
        assertEquals(moved, restarted.resolveTexture(restarted.trackTexture("sprites/box.png")));
        assertEquals(directory.resolve("sprites/box.png"), restarted.resolve("sprites/box.png"),
                "General file resolution still follows literal paths");
    }

    @Test
    void anExternalMoveWithTheSidecarIsFoundAfterRefresh() throws IOException {
        Path original = image("art/hero.png");
        Assets editor = assets();
        String reference = editor.trackTexture("art/hero.png");
        assertEquals(original, editor.resolveTexture(reference));
        Files.move(original.getParent(), directory.resolve("new-art"));
        editor.refreshTextureReferences();

        assertEquals(directory.resolve("new-art/hero.png"), editor.resolveTexture(reference));
        assertEquals(directory.resolve("new-art/hero.png"), editor.resolveTexture("art/hero.png"));
    }

    @Test
    void aFailedMoveLeavesTheOriginalAndItsIDInPlace() throws IOException {
        Path original = image("original.png");
        Path existing = image("existing.png");
        Assets editor = assets();
        String reference = editor.trackTexture("original.png");
        String existingReference = editor.trackTexture("existing.png");

        assertThrows(IOException.class, () -> editor.moveProjectAsset(original, existing));
        assertEquals(original, assets().resolveTexture(reference));
        assertEquals(existing, assets().resolveTexture(existingReference));
    }

    @Test
    void legacySidecarsDefaultToSmoothAndSpriteFilteringFollowsTheImage() throws IOException {
        Path image = image("art/hero.png");
        String id = "74623876-3dc2-4047-9786-e78a7f2cd902";
        String reference = "asset:" + id;
        Path metadata = image.resolveSibling("hero.png.nulzs-asset");
        Files.writeString(metadata, "{\"id\":\"" + id + "\",\"paths\":[\"old.png\"]}");
        Assets editor = assets();
        assertFalse(editor.spritePixelArt(reference));
        int revision = editor.revision(reference);
        editor.setSpritePixelArt("art/hero.png", true);
        assertTrue(editor.spritePixelArt(reference));
        assertTrue(editor.revision(reference) > revision);
        assertTrue(editor.spritePixelArt("old.png"));
        editor.moveProjectAsset(image, directory.resolve("renamed.png"));

        Assets runtime = assets();
        assertEquals(reference, runtime.trackTexture("renamed.png"));
        assertTrue(runtime.spritePixelArt(reference));
        assertTrue(runtime.spritePixelArt("art/hero.png"));
        editor.setSpritePixelArt(reference, false);
        runtime.refreshTextureReferences();
        assertFalse(runtime.spritePixelArt(reference));
        assertFalse(runtime.spritePixelArt("old.png"));
    }

    @Test
    void inspectingAnUntrackedImageDoesNotWriteMetadataAndSharedTexturesStayReadOnly() throws IOException {
        Path local = image("pixel.png");
        Assets editor = assets();
        assertFalse(editor.spritePixelArt("pixel.png"));
        assertFalse(Files.exists(local.resolveSibling("pixel.png.nulzs-asset")));
        editor.setSpritePixelArt("pixel.png", true);
        assertTrue(assets().spritePixelArt("pixel.png"));

        Path projectRoot = Files.createDirectory(directory.resolve("project"));
        Assets sharedReader = new Assets(List.of(projectRoot, directory), () -> false);
        assertFalse(sharedReader.spritePixelArt("pixel.png"));
        assertThrows(IOException.class, () -> sharedReader.setSpritePixelArt("pixel.png", false));
        assertTrue(assets().spritePixelArt("pixel.png"));
    }

    @Test
    void replacementAtADeletedPathDoesNotInheritTheDeletedTextureId() throws IOException {
        Path image = image("hero.png");
        Assets editor = assets();
        String reference = editor.trackTexture("hero.png");
        Files.delete(image);
        editor.removeTextureMetadata(image);
        image("hero.png");
        String replacement = editor.trackTexture("hero.png");

        assertNotEquals(reference, replacement);
        assertNull(assets().resolveTexture(reference));
        assertEquals(image, assets().resolveTexture(replacement));
    }
}
