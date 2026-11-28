package org.zeronura.nulzs.scene;

import org.zeronura.nulzs.core.Assets;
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
        save(file, root, treeIds, null, null);
    }

    public static void save(Path file, Entity root, Map<Entity, String> treeIds, String sourceAsset,
                            ClassLoader loader) throws IOException {
        save(file, root, treeIds, sourceAsset, loader, null);
    }

    public static void save(Path file, Entity root, Map<Entity, String> treeIds, String sourceAsset,
                            ClassLoader loader, Assets assets) throws IOException {
        if (assets != null && Assets.hasAssetMetadata(file)) {
            throw new IOException("Asset metadata already exists for " + file.getFileName());
        }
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
        if (sourceAsset != null) {
            String id;
            try {
                id = assets == null ? null : assets.trackPrefab(file);
            } catch (IOException e) {
                Files.deleteIfExists(file);
                throw e;
            }
            Map<String, Entity> members = new HashMap<>();
            treeIds.forEach((entity, memberId) -> members.put(memberId, entity));
            bind(sourceAsset, id, Json.objects(Map.of("entities", entities), "entities"), members, loader);
        }
    }

    /** Builds the tree detached so the editor can position it before components enter the scene. */
    public static Entity load(Path file, ClassLoader loader) throws IOException {
        return load(file, loader, null);
    }

    public static Entity load(Path file, ClassLoader loader, String sourceAsset) throws IOException {
        return load(file, loader, sourceAsset, null);
    }

    public static Entity load(Path file, ClassLoader loader, String sourceAsset, Assets assets) throws IOException {
        var entries = Json.objects(read(file), "entities");
        List<String> problems = new ArrayList<>();
        Map<String, Entity> members = new HashMap<>();
        var roots = SceneFile.buildEntities(entries, loader, members, new HashMap<>(), false, problems);
        if (!problems.isEmpty()) throw new IOException(problems.getFirst());
        if (sourceAsset != null) {
            bind(sourceAsset, assets == null ? null : assets.trackPrefab(file), entries, members, loader);
        }
        return roots.getFirst();
    }

    private static void bind(String asset, String id, List<Map<String, Object>> entries, Map<String, Entity> members, ClassLoader loader) {
        for (var entry : entries) {
            var link = PrefabLinks.link(asset, entry, loader);
            members.get(link.node()).prefab = link.at(asset, id);
        }
    }

    static Map<String, Object> read(Path file) throws IOException {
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
        return json;
    }
}
