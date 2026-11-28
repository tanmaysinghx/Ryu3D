package org.zeronura.nulzs.studio;

import org.zeronura.nulzs.core.Assets;
import org.zeronura.nulzs.data.Json;
import org.zeronura.nulzs.graphics2d.Sprite2D;
import org.zeronura.nulzs.graphics3d.Model3D;
import org.zeronura.nulzs.scene.Entity;
import org.zeronura.nulzs.scene.SceneFile;
import org.zeronura.nulzs.scene.PrefabLinks;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Scene usages for sprites, models and linked prefabs. The worker reads saved JSON, while the editor owns the live document. */
final class AssetUsages implements AutoCloseable {
    record Use(Path scene, String id, String name, int overrides, boolean detached) {
        Use(Path scene, String id, String name) { this(scene, id, name, 0, false); }
    }
    record Index(Map<Path, List<Use>> images, Map<Path, List<Use>> models, Map<Path, List<Use>> prefabs, List<Path> unreadable) {}
    record Results(List<Use> uses, boolean searching, List<Path> unreadable) {}

    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("asset-usage-index").daemon().factory());
    private Future<Index> pending;
    private Index index;
    private int assetRevision = -1;
    private SceneDocument cachedDoc;
    private int docRevision;
    private Path cachedFile;
    private Path cachedAsset;
    private ClassLoader indexedLoader;
    private Results cached;

    Results find(Path root, Assets assets, Path asset, AssetKind kind, SceneDocument doc, ClassLoader loader) {
        int revision = assets.revision("");
        if (assetRevision != revision || indexedLoader != loader) {
            indexedLoader = loader;
            if (pending != null) pending.cancel(true);
            List<Path> roots = assets.roots();
            pending = worker.submit(() -> scan(root, new Assets(roots, () -> false), loader));
            index = null;
            cached = null;
            assetRevision = revision;
        }
        if (pending != null && pending.isDone()) {
            try {
                index = pending.get();
            } catch (ExecutionException e) {
                index = new Index(Map.of(), Map.of(), Map.of(), List.of(root));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CancellationException();
            }
            pending = null;
            cached = null;
        }
        Path file = normalize(doc.file);
        asset = normalize(asset);
        if (cached == null || !doc.recording || cachedDoc != doc || docRevision != doc.revision
                || !Objects.equals(file, cachedFile) || !asset.equals(cachedAsset)) {
            List<Use> uses = new ArrayList<>();
            if (kind == AssetKind.PREFAB) {
                uses.addAll(PrefabUsages.live(assets, asset, doc));
            } else {
                for (Entity entity : doc.scene.entities()) {
                    if (usesAsset(entity, asset, assets, kind)) uses.add(new Use(file, doc.idOf(entity), entity.name()));
                }
            }
            if (index != null) {
                var entries = switch (kind) {
                    case MODEL -> index.models;
                    case PREFAB -> index.prefabs;
                    case IMAGE -> index.images;
                    default -> throw new IllegalArgumentException("Unsupported usage kind: " + kind);
                };
                for (Use use : entries.getOrDefault(asset, List.of())) {
                    if (!use.scene.equals(file)) uses.add(use);
                }
            }
            cached = new Results(List.copyOf(uses), index == null, index == null ? List.of()
                    : index.unreadable.stream().filter(path -> !path.equals(file)).toList());
            cachedAsset = asset;
            cachedFile = file;
            cachedDoc = doc;
            docRevision = doc.revision;
        }
        return cached;
    }

    void invalidate() {
        assetRevision = -1;
    }

    static boolean usesAsset(Entity entity, Path asset, Assets assets, AssetKind kind) {
        if (entity == null || entity.isDestroyed()) return false;
        for (var component : entity.components()) {
            if (kind == AssetKind.IMAGE && component instanceof Sprite2D sprite
                    && asset.equals(resolve(assets, sprite.image, kind))) return true;
            if (kind == AssetKind.MODEL && component instanceof Model3D model
                    && asset.equals(resolve(assets, model.path, kind))) return true;
        }
        return false;
    }

    private static Path resolve(Assets assets, String reference, AssetKind kind) {
        if (reference == null || reference.isBlank()) return null;
        try {
            return kind == AssetKind.MODEL ? assets.resolveModel(reference.trim()) : assets.resolveTexture(reference.trim());
        } catch (InvalidPathException e) {
            return null;
        }
    }

    static Path normalize(Path file) {
        return file == null ? null : file.toAbsolutePath().normalize();
    }

    static Index scan(Path root, Assets resolver, ClassLoader loader) {
        Map<Path, List<Use>> images = new HashMap<>();
        Map<Path, List<Use>> models = new HashMap<>();
        Map<String, AssetKind> componentKinds = new HashMap<>();
        Map<Path, List<Use>> prefabs = new HashMap<>();
        List<Path> unreadable = new ArrayList<>();
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    if (Thread.currentThread().isInterrupted()) return FileVisitResult.TERMINATE;
                    if (file.toString().endsWith(SceneFile.EXTENSION) && Files.isRegularFile(file)) {
                        try {
                            var saved = SceneFile.read(file);
                            PrefabLinks.refresh(saved, resolver, loader, null);
                            var entities = Json.objects(saved, "entities");
                            indexComponents(normalize(file), entities, resolver, loader, componentKinds, images, models);
                            PrefabUsages.index(resolver, normalize(file), entities, loader, prefabs);
                        } catch (IOException | IllegalArgumentException e) {
                            unreadable.add(normalize(file));
                        }
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    unreadable.add(normalize(file));
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            unreadable.add(root);
        }
        images.values().forEach(uses -> uses.sort(Comparator.comparing(Use::scene)));
        models.values().forEach(uses -> uses.sort(Comparator.comparing(Use::scene)));
        prefabs.values().forEach(uses -> uses.sort(Comparator.comparing(Use::scene)));
        return new Index(images, models, prefabs, List.copyOf(unreadable));
    }

    private static void indexComponents(Path scene, List<Map<String, Object>> entities, Assets resolver,
                                        ClassLoader loader, Map<String, AssetKind> componentKinds,
                                        Map<Path, List<Use>> images, Map<Path, List<Use>> models) {
        var ids = new HashSet<String>();
        for (var entity : entities) {
            String id = Json.string(entity, "id", "");
            // The scene loader assigns a fresh ID to duplicates and missing IDs.
            Use use = new Use(scene, ids.add(id) ? id : "", Json.string(entity, "name", "Entity"));
            for (var component : Json.objects(entity, "components")) {
                String type = SceneFile.currentClassName(Json.string(component, "type", ""));
                var fields = Json.object(component, "fields");
                if (fields == null || !(fields.containsKey("image") || fields.containsKey("path"))) continue;
                AssetKind kind = componentKinds.computeIfAbsent(type, name -> componentAssetKind(name, loader));
                if (kind == AssetKind.MODEL) {
                    addUse(models, resolve(resolver, Json.string(fields, "path", ""), kind), use);
                } else if (kind == AssetKind.IMAGE) {
                    addUse(images, resolve(resolver, Json.string(fields, "image", ""), kind), use);
                }
            }
        }
    }

    private static void addUse(Map<Path, List<Use>> index, Path asset, Use use) {
        if (asset == null) return;
        List<Use> rows = index.computeIfAbsent(asset, ignored -> new ArrayList<>());
        // Components of one entity are visited together and share the same row.
        if (rows.isEmpty() || rows.getLast() != use) rows.add(use);
    }

    private static AssetKind componentAssetKind(String type, ClassLoader loader) {
        try {
            Class<?> component = Class.forName(type, false, loader);
            if (Model3D.class.isAssignableFrom(component)) return AssetKind.MODEL;
            if (Sprite2D.class.isAssignableFrom(component)) return AssetKind.IMAGE;
        } catch (ClassNotFoundException | LinkageError ignored) {
            // A missing project script cannot identify a model or sprite component.
        }
        return AssetKind.OTHER;
    }

    @Override
    public void close() {
        worker.shutdownNow();
    }
}
