package org.zeronura.nulzs.studio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.zeronura.nulzs.core.Assets;
import org.zeronura.nulzs.graphics2d.Sprite2D;
import org.zeronura.nulzs.scene.SceneFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SpriteUsagesTest {
    @TempDir Path root;

    @Test
    void indexesSpriteIdentityAcrossScenesAndIsolatesUnreadableFiles() throws IOException {
        Assets assets = new Assets(List.of(root), () -> false);
        Path original = Files.createFile(root.resolve("hero.png"));
        String id = assets.trackTexture("hero.png");
        Path moved = root.resolve("player.png");
        assets.moveProjectAsset(original, moved);
        Path other = Files.createFile(Files.createDirectory(root.resolve("other")).resolve("player.png"));
        Path first = root.resolve("levels/First.scene");
        Path second = root.resolve("Second.scene");
        var legacy = Map.of("type", "org.zeronura.engine.graphics2d.Sprite2D", "fields", Map.of("image", "hero.png"));
        var sprite = Map.of("type", Sprite2D.class.getName(), "fields", Map.of("image", id));
        SceneFile.write(first, Map.of("entities", List.of(
                Map.of("id", "1", "name", "Hero", "components", List.of(sprite, legacy)),
                Map.of("id", "2", "name", "Hero", "active", false, "components", List.of(legacy)),
                Map.of("id", "3", "components", List.of(Map.of("type", "Script", "fields", Map.of("image", id)))))));
        SceneFile.write(second, Map.of("entities", List.of(
                Map.of("id", "4", "name", "Tile", "components", List.of(
                        Map.of("type", Sprite2D.class.getName(), "fields", Map.of("image", " other/player.png ")))))));
        Path broken = Files.writeString(root.resolve("Broken.scene"), "[");
        var index = AssetUsages.scan(root, new Assets(List.of(root), () -> false), getClass().getClassLoader());
        assertEquals(List.of(new AssetUsages.Use(first, "1", "Hero"), new AssetUsages.Use(first, "2", "Hero")),
                index.of(AssetKind.IMAGE).get(moved));
        assertEquals(List.of(new AssetUsages.Use(second, "4", "Tile")), index.of(AssetKind.IMAGE).get(other));
        assertEquals(List.of(broken), index.unreadable());
        assertFalse(Files.exists(other.resolveSibling("player.png.nulzs-asset")));
    }
}
