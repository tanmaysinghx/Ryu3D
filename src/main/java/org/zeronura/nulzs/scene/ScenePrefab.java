package org.zeronura.nulzs.scene;

import org.zeronura.nulzs.data.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** A reusable entity tree. IDs inside the file only identify members of this prefab. */
public final class ScenePrefab {
    public static final String EXTENSION = ".prefab";
    private static final String FORMAT = "scene-prefab-v1";

    private ScenePrefab() {}

    /** Writes a new prefab, including only references inside the supplied tree. */
    public static void save(Path file, Entity root, Map<Entity, String> treeIds) throws IOException {
        List<Object> entities = new ArrayList<>();
        SceneFile.serialize(root, treeIds::get, entities);
        Path folder = file.toAbsolutePath().getParent();
        Files.createDirectories(folder);
        Path temp = Files.createTempFile(folder, ".prefab-", ".saving");
        try {
            Files.writeString(temp, Json.pretty(Map.of("format", FORMAT, "entities", entities)));
            Files.move(temp, file);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** Builds the tree detached so the editor can position it before components enter the scene. */
    public static Entity load(Path file, ClassLoader loader) throws IOException {
        var json = SceneFile.read(file);
        if (!FORMAT.equals(json.get("format"))) throw new IOException("Unrecognized prefab format");
        var entries = Json.objects(json, "entities");
        if (entries.isEmpty()) throw new IOException("The prefab has no root entity");
        var ids = new HashSet<String>();
        for (var entry : entries) {
            Object parent = entry.get("parent");
            if (ids.isEmpty() ? parent != null : !ids.contains(parent)) {
                throw new IOException("Expected one root with its children listed after their parents");
            }
            if (!(entry.get("id") instanceof String id) || id.isBlank() || !ids.add(id)) {
                throw new IOException("Missing or duplicate prefab entity ID");
            }
        }
        List<String> problems = new ArrayList<>();
        var roots = SceneFile.buildEntities(entries, loader, new HashMap<>(), new HashMap<>(), false, problems);
        if (!problems.isEmpty()) throw new IOException(problems.getFirst());
        return roots.getFirst();
    }
}
