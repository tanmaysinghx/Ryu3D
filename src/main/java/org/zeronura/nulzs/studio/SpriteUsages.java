package org.zeronura.nulzs.studio;

import org.zeronura.nulzs.core.Assets;
import org.zeronura.nulzs.data.Json;
import org.zeronura.nulzs.graphics2d.Sprite2D;
import org.zeronura.nulzs.scene.Entity;
import org.zeronura.nulzs.scene.SceneFile;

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

/** Read-only sprite dependencies. The worker reads saved JSON, while the editor owns the live document. */
final class SpriteUsages implements AutoCloseable {
    record Use(Path scene, String id, String name) {}
    record Index(Map<Path, List<Use>> images, List<Path> unreadable) {}
    record Results(List<Use> uses, boolean searching, List<Path> unreadable) {}

    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("sprite-usage-index").daemon().factory());
    private Future<Index> pending;
    private Index index;
    private int assetRevision = -1;
    private SceneDocument cachedDoc;
    private int docRevision;
    private Path cachedFile;
    private Path cachedImage;
    private Results cached;

    Results find(Path root, Assets assets, Path image, SceneDocument doc) {
        int revision = assets.revision("");
        if (assetRevision != revision) {
            if (pending != null) pending.cancel(true);
            List<Path> roots = assets.roots();
            pending = worker.submit(() -> scan(root, new Assets(roots, () -> false)));
            index = null;
            cached = null;
            assetRevision = revision;
        }
        if (pending != null && pending.isDone()) {
            try {
                index = pending.get();
            } catch (ExecutionException e) {
                index = new Index(Map.of(), List.of(root));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CancellationException();
            }
            pending = null;
            cached = null;
        }
        Path file = normalize(doc.file);
        image = normalize(image);
        if (cached == null || !doc.recording || cachedDoc != doc || docRevision != doc.revision
                || !Objects.equals(file, cachedFile) || !image.equals(cachedImage)) {
            List<Use> uses = new ArrayList<>();
            for (Entity entity : doc.scene.entities()) {
                if (usesImage(entity, image, assets)) {
                    uses.add(new Use(file, doc.idOf(entity), entity.name()));
                }
            }
            if (index != null) {
                for (Use use : index.images.getOrDefault(image, List.of())) {
                    if (!use.scene.equals(file)) uses.add(use);
                }
            }
            cached = new Results(List.copyOf(uses), index == null, index == null ? List.of()
                    : index.unreadable.stream().filter(path -> !path.equals(file)).toList());
            cachedImage = image;
            cachedFile = file;
            cachedDoc = doc;
            docRevision = doc.revision;
        }
        return cached;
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

    static Index scan(Path root, Assets resolver) {
        Map<Path, List<Use>> images = new HashMap<>();
        List<Path> unreadable = new ArrayList<>();
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    if (Thread.currentThread().isInterrupted()) return FileVisitResult.TERMINATE;
                    if (file.toString().endsWith(SceneFile.EXTENSION) && Files.isRegularFile(file)) {
                        try {
                            indexScene(normalize(file), resolver, images);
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
        return new Index(images, List.copyOf(unreadable));
    }

    private static void indexScene(Path scene, Assets resolver, Map<Path, List<Use>> images) throws IOException {
        var saved = SceneFile.read(scene);
        var ids = new HashSet<String>();
        for (var entity : Json.objects(saved, "entities")) {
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
