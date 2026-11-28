package org.zeronura.nulzs.scene;

import org.zeronura.nulzs.core.Assets;
import org.zeronura.nulzs.data.Json;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Property inheritance for the serialized members of a placed scene prefab. */
public final class PrefabLinks {
    private PrefabLinks() {}

    public record Link(String asset, String node, boolean root, Map<String, Object> base, String assetId) {
        public Link(String asset, String node, boolean root, Map<String, Object> base) {
            this(asset, node, root, base, null);
        }

        public String reference() {
            return assetId == null ? asset : assetId;
        }

        Link at(String path, String id) {
            return new Link(path, node, root, base, id);
        }

        Map<String, Object> json() {
            Map<String, Object> json = new LinkedHashMap<>();
            json.put("asset", asset);
            if (assetId != null) json.put("assetId", assetId);
            json.put("node", node);
            json.put("root", root);
            json.put("base", base);
            return json;
        }
    }

    public static Link read(Map<String, Object> entity) {
        if (!(entity.get("prefab") instanceof Map<?, ?>)) return null;
        var link = Json.object(entity, "prefab");
        if (!(link.get("asset") instanceof String asset) || !(link.get("node") instanceof String node)
                || !(link.get("base") instanceof Map<?, ?>)) return null;
        return new Link(asset, node, Boolean.TRUE.equals(link.get("root")), Json.object(link, "base"), Json.string(link, "assetId", null));
    }

    static Link link(String asset, Map<String, Object> entry, ClassLoader loader) {
        boolean root = entry.get("parent") == null;
        return new Link(asset, Json.string(entry, "id"), root, values(properties(entry, root, loader)));
    }

    private record Slot(Map<String, Object> owner, String key) {
        Object get() { return owner.get(key); }
        void set(Object value) { owner.put(key, value); }
    }

    private static Map<String, Slot> properties(Map<String, Object> entry, boolean root, ClassLoader loader) {
        Map<String, Slot> slots = new LinkedHashMap<>();
        for (String key : root ? List.of("active", "tags") : List.of("active", "tags", "name", "position", "rotation", "scale")) {
            if (entry.containsKey(key)) slots.put(key, new Slot(entry, key));
        }
        var components = Json.objects(entry, "components");
        Set<String> types = new HashSet<>(), repeated = new HashSet<>();
        for (var component : components) {
            String type = SceneFile.currentClassName(Json.string(component, "type", ""));
            if (!types.add(type)) repeated.add(type);
        }
        for (var component : components) {
            String type = SceneFile.currentClassName(Json.string(component, "type", ""));
            // Repeated components have no persistent slot ID. Their values remain instance-specific.
            if (repeated.contains(type)) continue;
            var fields = Json.object(component, "fields");
            if (fields == null) continue;
            try {
                var cls = Class.forName(type, false, loader);
                for (var property : ComponentFields.of(cls)) {
                    if (!property.kind().isReference() && fields.containsKey(property.name())) {
                        slots.put(type + "/" + property.name(), new Slot(fields, property.name()));
                    }
                }
                if (component.containsKey("enabled")) slots.put(type + "/@enabled", new Slot(component, "enabled"));
            } catch (ClassNotFoundException | LinkageError ignored) {
                // Missing scripts keep their baked scene data until the project can load them.
            }
        }
        return slots;
    }

    private static Map<String, Object> values(Map<String, Slot> slots) {
        Map<String, Object> result = new LinkedHashMap<>();
        slots.forEach((key, slot) -> result.put(key, slot.get()));
        return result;
    }

    // In-memory scene integers/floats and parsed JSON longs/doubles use different Java types.
    private static boolean same(Object a, Object b) {
        if (Objects.equals(a, b)) return true;
        if (a instanceof Number x && b instanceof Number y) {
            return new BigDecimal(x.toString()).compareTo(new BigDecimal(y.toString())) == 0;
        }
        if (a instanceof List<?> x && b instanceof List<?> y && x.size() == y.size()) {
            for (int i = 0; i < x.size(); i++) if (!same(x.get(i), y.get(i))) return false;
            return true;
        }
        if (a instanceof Map<?, ?> x && b instanceof Map<?, ?> y && x.keySet().equals(y.keySet())) {
            for (var key : x.keySet()) if (!same(x.get(key), y.get(key))) return false;
            return true;
        }
        return false;
    }

    public record PropertyOverride(String label, Object inherited, Object local) {}

    public static List<PropertyOverride> overrides(Map<String, Object> entry, ClassLoader loader) {
        Link link = read(entry);
        List<PropertyOverride> changes = new ArrayList<>();
        properties(entry, link.root, loader).forEach((key, slot) -> {
            if (link.base.containsKey(key) && !same(slot.get(), link.base.get(key))) {
                int slash = key.indexOf('/');
                String field = ComponentFields.label(key.substring(slash + 1).replace("@", ""));
                String component = slash < 0 ? "" : key.substring(Math.max(key.lastIndexOf('.'), key.lastIndexOf('$')) + 1, slash) + " / ";
                changes.add(new PropertyOverride(component + field, link.base.get(key), slot.get()));
            }
        });
        return changes;
    }

    private record Source(Path file, String path, String assetId, Map<String, Object> json, Map<String, Map<String, Object>> nodes) {
        static Source open(Assets assets, Path file) throws IOException {
            Path root = assets.roots().getFirst().toAbsolutePath().normalize();
            if (!file.toRealPath().startsWith(root.toRealPath())) throw new IOException("Prefab is outside the project: " + file);
            var json = ScenePrefab.read(file);
            Map<String, Map<String, Object>> nodes = new HashMap<>();
            for (var entry : Json.objects(json, "entities")) nodes.put(Json.string(entry, "id"), entry);
            String id = assets.prefabId(file);
            if (id == null && Assets.hasAssetMetadata(file)) throw new IOException("Missing or ambiguous asset ID: " + file);
            return new Source(file, root.relativize(file).toString().replace('\\', '/'), id, json, nodes);
        }

        Map<String, Object> member(String id) throws IOException {
            var node = nodes.get(id);
            if (node == null) throw new IOException("Prefab member no longer exists in " + file.getFileName());
            return node;
        }
    }

    /** Load each candidate once. Member IDs disambiguate legacy links when an old filename has been reused. */
    private static final class Sources {
        private final Assets assets;
        private final Map<Path, Source> files = new HashMap<>();
        private final Map<Path, IOException> failures = new HashMap<>();

        Sources(Assets assets) {
            this.assets = assets;
        }

        Source find(Link link) throws IOException {
            Source match = null;
            for (Path file : assets.prefabCandidates(link.reference())) {
                if (failures.containsKey(file)) throw failures.get(file);
                Source source = files.get(file);
                if (source == null) {
                    try {
                        source = Source.open(assets, file);
                    } catch (IOException e) {
                        failures.put(file, e);
                        throw e;
                    }
                    files.put(file, source);
                }
                if (source.nodes.containsKey(link.node)) {
                    if (match != null) throw new IOException("Ambiguous prefab link: " + link.asset);
                    match = source;
                }
            }
            if (match == null) throw new IOException("Missing prefab or member: " + link.asset);
            return match;
        }
    }

    /** Upgrade old links during an explicit scene save. Unavailable sources retain their baked values and links. */
    public static void trackSources(List<Entity> entities, Assets assets) throws IOException {
        Sources sources = new Sources(assets);
        Map<Path, String> tracked = new HashMap<>();
        for (Entity entity : entities) {
            Link link = entity.prefab;
            if (link == null || entity.isDestroyed()) continue;
            Source source;
            try {
                source = sources.find(link);
            } catch (IOException | IllegalArgumentException e) {
                continue;
            }
            String id = tracked.get(source.file);
            if (id == null) {
                id = assets.trackPrefab(source.file);
                tracked.put(source.file, id);
            }
            entity.prefab = link.at(source.path, id);
        }
    }

    /** Writes only locally changed properties into the latest source on disk. */
    public static void apply(Map<String, Object> entry, Path assets, ClassLoader loader) throws IOException {
        apply(entry, new Assets(List.of(assets), () -> false), loader);
    }

    public static synchronized void apply(Map<String, Object> entry, Assets assets, ClassLoader loader) throws IOException {
        Link link = read(entry);
        Source source = new Sources(assets).find(link);
        var remote = properties(source.member(link.node), link.root, loader);
        var local = properties(entry, link.root, loader);
        for (var item : local.entrySet()) {
            String key = item.getKey();
            if (!link.base.containsKey(key) || same(item.getValue().get(), link.base.get(key))) continue;
            if (!remote.containsKey(key)) throw new IOException("Property no longer exists in the prefab: " + key);
            remote.get(key).set(item.getValue().get());
        }
        SceneFile.write(source.file, source.json);
    }

    /** Three-way merge against the last inherited values, or take the source for the one member being reverted. */
    private static boolean merge(Map<String, Object> entry, Link link, Map<String, Object> remote,
                                 ClassLoader loader, boolean revert) {
        var defaults = values(properties(remote, link.root, loader));
        var local = properties(entry, link.root, loader);
        boolean changed = !same(link.base, defaults);
        for (var item : local.entrySet()) {
            String key = item.getKey();
            Slot slot = item.getValue();
            if (!defaults.containsKey(key)) continue;
            if ((revert || (link.base.containsKey(key) && same(slot.get(), link.base.get(key))))
                    && !same(slot.get(), defaults.get(key))) {
                slot.set(defaults.get(key));
                changed = true;
            }
        }
        if (changed) entry.put("prefab", new Link(link.asset, link.node, link.root, defaults, link.assetId).json());
        return changed;
    }

    public record Refresh(boolean changed, List<String> problems) {}

    public static Refresh refresh(Map<String, Object> scene, Path assets, ClassLoader loader, String revertId) {
        return refresh(scene, new Assets(List.of(assets), () -> false), loader, revertId);
    }

    public static Refresh refresh(Map<String, Object> scene, Assets assets, ClassLoader loader, String revertId) {
        Sources sources = new Sources(assets);
        Map<String, String> errors = new LinkedHashMap<>();
        boolean changed = false;
        for (var entry : Json.objects(scene, "entities")) {
            Link link = read(entry);
            if (link == null || (revertId != null && !revertId.equals(entry.get("id")))) continue;
            try {
                Source source = sources.find(link);
                if (!link.asset.equals(source.path) || !Objects.equals(link.assetId, source.assetId)) {
                    link = link.at(source.path, source.assetId);
                    entry.put("prefab", link.json());
                    changed = true;
                }
                changed |= merge(entry, link, source.member(link.node), loader, revertId != null);
            } catch (IOException | IllegalArgumentException e) {
                errors.put(link.asset, "Could not update " + link.asset + ": " + e.getMessage());
            }
        }
        return new Refresh(changed, List.copyOf(errors.values()));
    }
}
