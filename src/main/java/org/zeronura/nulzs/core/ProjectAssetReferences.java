package org.zeronura.nulzs.core;

import org.zeronura.nulzs.data.Json;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/** Project-local image, model, sound and prefab identities and the previous relative paths that legacy scenes can still use. */
final class ProjectAssetReferences {

    private static final String PREFIX = "asset:";
    private static final String SUFFIX = ".nulzs-asset";
    private static final Set<String> EXTENSIONS = Set.of("png", "jpg", "jpeg", "bmp", "tga", "gif", "hdr", "psd");

    private static final Set<String> MODEL_EXTENSIONS = Set.of("glb", "gltf", "fbx", "obj", "dae", "blend", "3ds", "ply", "stl");

    static boolean isModel(Path file) {
        if (file == null || file.getFileName() == null) return false;
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot >= 0 && MODEL_EXTENSIONS.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    static boolean isSound(Path file) {
        return file != null && file.getFileName() != null
                && file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".ogg");
    }

    private record Metadata(UUID id, List<String> paths, boolean pixelArt) {}
    private record Index(Map<String, Path> ids, Map<String, Path> paths, Map<Path, String> fileIds, Map<String, List<Path>> prefabAliases) {}

    private final Path root;
    private Index index;
    private final Map<Path, Boolean> pixelArtByFile = new HashMap<>();

    ProjectAssetReferences(Path root) {
        this.root = root == null ? null : root.toAbsolutePath().normalize();
    }

    static boolean isReference(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    static boolean isMetadata(Path path) {
        return path.getFileName() != null && path.getFileName().toString().endsWith(SUFFIX);
    }

    Path resolveId(String reference) {
        return index().ids().get(reference);
    }

    Path resolvePrevious(Path relative) {
        return index().paths().get(portable(relative));
    }

    void refresh() {
        index = null;
        pixelArtByFile.clear();
    }

    static boolean isPrefab(Path file) {
        return file != null && file.getFileName() != null
                && file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".prefab");
    }

    List<Path> prefabCandidates(String reference) {
        if (reference == null || root == null) return List.of();
        if (isReference(reference)) {
            Path file = resolveId(reference);
            return isPrefab(file) ? List.of(file) : List.of();
        }
        Path relative;
        try {
            relative = Path.of(reference).normalize();
        } catch (java.nio.file.InvalidPathException e) {
            return List.of();
        }
        Path file = root.resolve(relative).normalize();
        if (relative.isAbsolute() || !isPrefab(relative) || !insideProject(file) || crossesSymbolicLink(file)) return List.of();
        List<Path> previous = index().prefabAliases.getOrDefault(portable(relative), List.of());
        if (!Files.isRegularFile(file)) return previous;
        if (previous.isEmpty()) return List.of(file);
        List<Path> candidates = new ArrayList<>(previous);
        candidates.add(file);
        return candidates;
    }

    String knownId(Path file) {
        return index().fileIds.get(file);
    }

    boolean pixelArt(Path file) {
        if (file == null || !insideProject(file)) return false;
        return pixelArtByFile.computeIfAbsent(file, path -> {
            Path metadata = sidecar(path);
            if (!Files.isRegularFile(metadata, LinkOption.NOFOLLOW_LINKS) || crossesSymbolicLink(path)) return false;
            try {
                return read(metadata).pixelArt();
            } catch (IOException e) {
                System.err.println("[Assets] " + e.getMessage());
                return false;
            }
        });
    }

    void setPixelArt(Path file, boolean pixelArt) throws IOException {
        if (file == null || isPrefab(file) || isModel(file) || isSound(file) || !managedAsset(file)) {
            throw new IOException("Choose an image inside the project assets folder.");
        }
        remember(file, pixelArt);
        pixelArtByFile.put(file, pixelArt);
    }

    String track(Path file, String original) throws IOException {
        if (!managedAsset(file)) {
            return original;
        }
        Metadata metadata = remember(file);
        return PREFIX + metadata.id();
    }

    /** A directory carries its sidecars with it. A file's destination sidecar is in place before the file moves. */
    void move(Path from, Path to) throws IOException {
        if (!insideProject(from) || !insideProject(to)) {
            Files.move(from, to);
            return;
        }
        if (Files.exists(to)) {
            throw new FileAlreadyExistsException(to.toString());
        }
        if (Files.isDirectory(from, LinkOption.NOFOLLOW_LINKS)) {
            List<Path> tracked;
            try (Stream<Path> files = Files.walk(from)) {
                tracked = files.filter(this::managedAsset).toList();
            } catch (UncheckedIOException e) {
                throw e.getCause();
            }
            if (!tracked.isEmpty()) {
                requireIndexedPath(to);
                for (Path file : tracked) {
                    remember(file);
                }
            }
            Files.move(from, to);
        } else if (managedAsset(from)) {
            requireIndexedPath(to);
            moveTrackedFile(from, to);
        } else {
            Files.move(from, to);
        }
        refresh();
    }

    void removeMetadata(Path file) throws IOException {
        if (insideProject(file) && !crossesSymbolicLink(file)) {
            Files.deleteIfExists(sidecar(file));
        }
        refresh();
    }

    private void moveTrackedFile(Path from, Path to) throws IOException {
        remember(from);
        Path oldMetadata = sidecar(from);
        Path newMetadata = sidecar(to);
        Files.copy(oldMetadata, newMetadata);
        try {
            Files.move(from, to);
        } catch (IOException e) {
            removeAfterFailure(newMetadata, e);
            throw e;
        }
        try {
            Files.delete(oldMetadata);
        } catch (IOException e) {
            try {
                Files.move(to, from);
                removeAfterFailure(newMetadata, e);
            } catch (IOException rollback) {
                e.addSuppressed(rollback);
            }
            throw e;
        }
    }

    private static void removeAfterFailure(Path file, IOException failure) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException cleanup) {
            failure.addSuppressed(cleanup);
        }
    }

    private boolean insideProject(Path file) {
        return root != null && file.startsWith(root) && !file.equals(root);
    }

    private boolean managedAsset(Path file) {
        if (!insideProject(file) || !Files.isRegularFile(file) || isMetadata(file) || crossesSymbolicLink(file)) {
            return false;
        }
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return isPrefab(file) || isModel(file) || isSound(file) || Files.isRegularFile(sidecar(file))
                || dot >= 0 && EXTENSIONS.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    private boolean crossesSymbolicLink(Path file) {
        for (Path part = file; part != null && part.startsWith(root); part = part.getParent()) {
            if (Files.isSymbolicLink(part)) {
                return true;
            }
        }
        return false;
    }

    private void requireIndexedPath(Path file) throws IOException {
        if (crossesSymbolicLink(file)) {
            throw new IOException("Asset references cannot follow a move through a symbolic link: " + file);
        }
    }

    static boolean hasMetadata(Path file) {
        return Files.exists(sidecar(file), LinkOption.NOFOLLOW_LINKS);
    }

    private static Path sidecar(Path file) {
        return file.resolveSibling(file.getFileName() + SUFFIX);
    }

    private Metadata remember(Path file) throws IOException {
        return remember(file, null);
    }

    private Metadata remember(Path file, Boolean pixelArt) throws IOException {
        if (!file.toRealPath().startsWith(root.toRealPath())) {
            throw new IOException("Asset is outside the project asset folder: " + file);
        }
        Path sidecar = sidecar(file);
        String relative = portable(root.relativize(file));
        boolean exists = Files.exists(sidecar, LinkOption.NOFOLLOW_LINKS);
        Metadata stored = exists ? read(sidecar) : new Metadata(UUID.randomUUID(), List.of(), false);
        boolean nearest = pixelArt != null ? pixelArt : stored.pixelArt();
        boolean knownPath = stored.paths().contains(relative);
        if (knownPath && nearest == stored.pixelArt()) {
            return stored;
        }
        List<String> paths = new ArrayList<>(stored.paths());
        if (!knownPath) paths.add(relative);
        Metadata updated = new Metadata(stored.id(), List.copyOf(paths), nearest);
        try {
            write(file, updated, exists);
        } catch (FileAlreadyExistsException e) {
            // Another editor may have registered this texture while we were writing the candidate.
            if (exists) throw e;
            return remember(file, pixelArt);
        }
        refresh();
        return updated;
    }

    private static Metadata read(Path sidecar) throws IOException {
        if (Files.isSymbolicLink(sidecar)) throw new IOException("Cannot use symbolic link as asset metadata: " + sidecar);
        try {
            var json = Json.parseObject(Files.readString(sidecar));
            UUID id = UUID.fromString(Json.string(json, "id", ""));
            List<String> paths = new ArrayList<>();
            if (json.get("paths") instanceof List<?> values) {
                for (Object value : values) {
                    if (value instanceof String path) {
                        paths.add(path);
                    }
                }
            }
            return new Metadata(id, List.copyOf(paths), Json.bool(json, "spritePixelArt", false));
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid asset metadata " + sidecar, e);
        }
    }

    private static void write(Path asset, Metadata metadata, boolean replace) throws IOException {
        Path sidecar = sidecar(asset);
        Path temporary = Files.createTempFile(sidecar.getParent(), ".nulzs-asset-", ".saving");
        try {
            Map<String, Object> fields = new java.util.LinkedHashMap<>();
            fields.put("id", metadata.id().toString());
            fields.put("paths", metadata.paths());
            if (!isPrefab(asset) && !isModel(asset) && !isSound(asset)) {
                fields.put("spritePixelArt", metadata.pixelArt());
            }
            Files.writeString(temporary, Json.pretty(fields));
            if (replace) {
                try {
                    Files.move(temporary, sidecar, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temporary, sidecar, StandardCopyOption.REPLACE_EXISTING);
                }
            } else {
                Files.move(temporary, sidecar);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private Index index() {
        if (index != null) {
            return index;
        }
        Map<String, Path> ids = new HashMap<>();
        Map<String, Path> paths = new HashMap<>();
        Map<String, List<Path>> prefabAliases = new HashMap<>();
        if (root != null && Files.isDirectory(root)) {
            Set<String> duplicateIds = new HashSet<>();
            Set<String> duplicatePaths = new HashSet<>();
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(ProjectAssetReferences::isMetadata).filter(Files::isRegularFile).forEach(sidecar -> {
                    String name = sidecar.getFileName().toString();
                    if (name.length() == SUFFIX.length()) {
                        return;
                    }
                    Path image = sidecar.resolveSibling(name.substring(0, name.length() - SUFFIX.length()));
                    if (!Files.isRegularFile(image) || Files.isSymbolicLink(image)) {
                        return;
                    }
                    try {
                        Metadata metadata = read(sidecar);
                        indexEntry(ids, duplicateIds, PREFIX + metadata.id(), image);
                        for (String path : metadata.paths()) {
                            indexEntry(paths, duplicatePaths, path, image);
                            if (isPrefab(image) && !path.equals(portable(root.relativize(image)))) {
                                prefabAliases.computeIfAbsent(path, ignored -> new ArrayList<>()).add(image);
                            }
                        }
                    } catch (IOException e) {
                        System.err.println("[Assets] " + e.getMessage());
                    }
                });
            } catch (IOException | UncheckedIOException e) {
                System.err.println("[Assets] Could not index assets in " + root + ": " + e.getMessage());
            }
            duplicateIds.forEach(ids::remove);
            duplicatePaths.forEach(paths::remove);
        }
        Map<Path, String> fileIds = new HashMap<>();
        ids.forEach((id, file) -> fileIds.put(file, id));
        index = new Index(ids, paths, fileIds, prefabAliases);
        return index;
    }

    private static void indexEntry(Map<String, Path> indexed, Set<String> duplicates, String key, Path file) {
        Path other = indexed.putIfAbsent(key, file);
        if (other != null && !other.equals(file)) {
            duplicates.add(key);
        }
    }

    static String portable(Path path) {
        return path.toString().replace('\\', '/');
    }
}
