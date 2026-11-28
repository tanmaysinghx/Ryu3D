package org.zeronura.nulzs.studio;

import org.zeronura.nulzs.core.Assets;
import org.zeronura.nulzs.data.Json;
import org.zeronura.nulzs.graphics2d.Sprite2D;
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

/** Scene usages for sprites and linked prefabs. The worker reads saved JSON, while the editor owns the live document. */
final class AssetUsages implements AutoCloseable {
    record Use(Path scene, String id, String name, int overrides, boolean detached) {
        Use(Path scene, String id, String name) { this(scene, id, name, 0, false); }
    }
    record Index(Map<Path, List<Use>> images, Map<Path, List<Use>> prefabs, List<Path> unreadable) {}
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
                index = new Index(Map.of(), Map.of(), List.of(root));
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
                    if (usesImage(entity, asset, assets)) uses.add(new Use(file, doc.idOf(entity), entity.name()));
                }
            }
            if (index != null) {
                var entries = kind == AssetKind.PREFAB ? index.prefabs : index.images;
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

    static boolean usesImage(Entity entity, Path image, Assets assets) {
        if (entity == null || entity.isDestroyed()) return false;
        for (var component : entity.components()) {
            if (component instanceof Sprite2D sprite && image.equals(resolve(assets, sprite.image))) return true;
        }
        return false;
    }

    private static Path resolve(Assets assets, String reference) {
        if (reference == null || reference.isBlank()) return null;
        try {
            return assets.resolveTexture(reference.trim());
        } catch (InvalidPathException e) {
            return null;
        }
    }

    static Path normalize(Path file) {
        return file == null ? null : file.toAbsolutePath().normalize();
    }

    static Index scan(Path root, Assets resolver, ClassLoader loader) {
        Map<Path, List<Use>> images = new HashMap<>();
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
                            indexImages(normalize(file), entities, resolver, images);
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
        prefabs.values().forEach(uses -> uses.sort(Comparator.comparing(Use::scene)));
        return new Index(images, prefabs, List.copyOf(unreadable));
    }

    private static void indexImages(Path scene, List<Map<String, Object>> entities, Assets resolver, Map<Path, List<Use>> images) {
        var ids = new HashSet<String>();
        for (var entity : entities) {
            String id = Json.string(entity, "id", "");
            // The scene loader assigns a fresh ID to duplicates and missing IDs.
            Use use = new Use(scene, ids.add(id) ? id : "", Json.string(entity, "name", "Entity"));
            var seen = new HashSet<Path>();
            for (var component : Json.objects(entity, "components")) {
                String type = SceneFile.currentClassName(Json.string(component, "type", ""));
                if (!Sprite2D.class.getName().equals(type)) continue;
                var fields = Json.object(component, "fields");
                if (fields == null) continue;
                Path image = resolve(resolver, Json.string(fields, "image", ""));
                if (image != null && seen.add(image)) {
                    images.computeIfAbsent(image, ignored -> new ArrayList<>()).add(use);
                }
            }
        }
    }

    @Override
    public void close() {
        worker.shutdownNow();
    }
}
