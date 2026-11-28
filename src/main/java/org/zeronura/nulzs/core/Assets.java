package org.zeronura.nulzs.core;

import org.zeronura.nulzs.asset.AssetLoader;
import org.zeronura.nulzs.asset.Model;
import org.zeronura.nulzs.audio.AudioClip;
import org.zeronura.nulzs.render.Texture;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;

import static org.lwjgl.opengl.GL33.GL_CLAMP_TO_EDGE;
import static org.lwjgl.opengl.GL33.GL_REPEAT;

/**
 * Loads and caches a game's files. Textures, sounds and models can also be named by a stable project asset ID.
 *
 * <p>Paths are searched through the configured roots in order — the project's own {@code assets/} first,
 * then the engine's — so a project can override a shared asset by placing a file at the same path.
 * Everything loaded here is released by {@link #dispose}, which the engine calls when the game closes.
 */
public final class Assets {

    private final List<Path> roots;
    private final BooleanSupplier audioAvailable;
    private final ProjectAssetReferences references;
    private record TextureKey(Path path, boolean tiling, boolean pixelArt, int maxSide) {}
    private final Map<TextureKey, Texture> textures = new HashMap<>();
    private final List<Texture> retiredTextures = new ArrayList<>();
    private final Map<String, Path> texturePaths = new HashMap<>();
    private final Map<String, Path> modelPaths = new HashMap<>();
    private final Map<Path, Integer> revisions = new HashMap<>();
    private int revisionClock;
    private int locationRevision;
    private final Map<Path, AudioClip> sounds = new HashMap<>();
    private final Map<Path, AudioClip> stereoSounds = new HashMap<>();
    private final List<AudioClip> retiredSounds = new ArrayList<>();
    private final Map<String, Path> soundPaths = new HashMap<>();
    private final Map<Path, Model> models = new HashMap<>();
    private final List<Model> retiredModels = new ArrayList<>();

    public Assets(List<Path> roots, BooleanSupplier audioAvailable) {
        this.roots = List.copyOf(roots);
        this.audioAvailable = audioAvailable;
        references = new ProjectAssetReferences(this.roots.isEmpty() ? null : this.roots.getFirst());
    }

    /** The first existing file for {@code path} across the roots, or the path under the first root. */
    public Path resolve(String path) {
        if (ProjectAssetReferences.isReference(path)) {
            Path file = references.resolveId(path);
            if (file == null) {
                throw new IllegalArgumentException("Missing project asset " + path);
            }
            return file;
        }
        Path direct = Path.of(path);
        if (direct.isAbsolute()) {
            return direct;
        }
        for (Path root : roots) {
            Path candidate = root.resolve(path);
            if (Files.exists(candidate)) {
                return candidate;
            }
        }
        return roots.isEmpty() ? direct : roots.getFirst().resolve(path);
    }

    public boolean exists(String path) {
        if (ProjectAssetReferences.isReference(path)) {
            Path file = references.resolveId(path);
            return file != null && Files.isRegularFile(file);
        }
        return Files.exists(resolve(path));
    }

    /** A texture's current file, or null if a stable reference cannot be resolved. */
    public Path resolveTexture(String reference) {
        return texturePaths.computeIfAbsent(reference, this::lookupTexture);
    }

    private Path lookupTexture(String reference) {
        return lookupReference(reference, file -> !ProjectAssetReferences.isPrefab(file) && !ProjectAssetReferences.isModel(file) && !ProjectAssetReferences.isSound(file));
    }

    /** The current model file for a stable ID or a legacy path. Resolving never writes metadata. */
    public Path resolveModel(String reference) {
        return modelPaths.computeIfAbsent(reference, key -> lookupReference(key, ProjectAssetReferences::isModel));
    }

    public Path resolveSound(String reference) {
        return soundPaths.computeIfAbsent(reference, key -> lookupReference(key, ProjectAssetReferences::isSound));
    }

    private Path lookupReference(String reference, Predicate<Path> accepts) {
        if (ProjectAssetReferences.isReference(reference)) {
            Path file = references.resolveId(reference);
            return file != null && accepts.test(file) ? file : null;
        }
        Path path = Path.of(reference);
        if (!path.isAbsolute() && !roots.isEmpty()) {
            Path local = roots.getFirst().resolve(path);
            if (!Files.isRegularFile(local)) {
                Path moved = references.resolvePrevious(path.normalize());
                if (moved != null && accepts.test(moved)) {
                    return moved;
                }
            }
        }
        return resolve(reference).toAbsolutePath().normalize();
    }

    /** Turns a project texture path into a reference suitable for storing in a scene. Other paths still work. */
    public String trackTexture(String reference) throws IOException {
        if (reference == null || reference.isBlank() || ProjectAssetReferences.isReference(reference)) {
            return reference;
        }
        Path file = resolveTexture(reference);
        return ProjectAssetReferences.isPrefab(file) || ProjectAssetReferences.isModel(file) || ProjectAssetReferences.isSound(file) ? reference : references.track(file, reference);
    }

    public String trackModel(String reference) throws IOException {
        return trackTypedAsset(reference, modelPaths, ProjectAssetReferences::isModel);
    }

    public String trackSound(String reference) throws IOException {
        return trackTypedAsset(reference, soundPaths, ProjectAssetReferences::isSound);
    }

    private String trackTypedAsset(String reference, Map<String, Path> paths, Predicate<Path> accepts) throws IOException {
        if (reference == null || reference.isBlank() || ProjectAssetReferences.isReference(reference)) return reference;
        Path file = lookupReference(reference, accepts);
        paths.put(reference, file);
        if (!accepts.test(file)) return reference;
        String id = references.track(file, reference);
        if (ProjectAssetReferences.isReference(id) && !file.equals(references.resolveId(id))) {
            throw new IOException("Ambiguous asset identity: " + file);
        }
        return id;
    }

    /** Resolves a project prefab by stable ID or by a historical project-relative path. Read-only. */
    public Path resolvePrefab(String reference) {
        List<Path> files = references.prefabCandidates(reference);
        return files.size() == 1 ? files.getFirst() : null;
    }

    /** Legacy paths can name several assets after a move and path reuse. The prefab loader checks member IDs. */
    public List<Path> prefabCandidates(String reference) {
        return List.copyOf(references.prefabCandidates(reference));
    }

    /** Returns an existing unambiguous ID without creating metadata. */
    public String prefabId(Path file) {
        return ProjectAssetReferences.isPrefab(file) ? references.knownId(file.toAbsolutePath().normalize()) : null;
    }

    /** Registers the current project-relative path and returns the prefab's stable ID. */
    public String trackPrefab(Path file) throws IOException {
        Path absolute = file.toAbsolutePath().normalize();
        if (!ProjectAssetReferences.isPrefab(absolute)) throw new IOException("Expected a project prefab: " + file);
        String id = references.track(absolute, null);
        if (id != null && !absolute.equals(references.resolveId(id))) references.refresh();
        if (id == null || !absolute.equals(references.resolveId(id))) {
            throw new IOException("Missing or ambiguous prefab identity: " + file);
        }
        return id;
    }

    /** The current relative path displayed for an ID, or null if its image is missing. */
    public String textureLabel(String reference) {
        if (!ProjectAssetReferences.isReference(reference)) {
            return reference;
        }
        return projectLabel(resolveTexture(reference));
    }

    public String modelLabel(String reference) {
        return assetLabel(reference, this::resolveModel);
    }

    public String soundLabel(String reference) {
        return assetLabel(reference, this::resolveSound);
    }

    private String assetLabel(String reference, Function<String, Path> resolve) {
        if (reference == null || reference.isBlank()) return reference;
        if (ProjectAssetReferences.isReference(reference)) return projectLabel(resolve.apply(reference));
        try {
            if (roots.isEmpty() || Path.of(reference).isAbsolute()) return reference;
            Path file = resolve.apply(reference);
            Path root = roots.getFirst().toAbsolutePath().normalize();
            return file.startsWith(root) ? ProjectAssetReferences.portable(root.relativize(file)) : reference;
        } catch (java.nio.file.InvalidPathException e) {
            return reference;
        }
    }

    private String projectLabel(Path file) {
        return file == null ? null : ProjectAssetReferences.portable(roots.getFirst().toAbsolutePath().normalize().relativize(file));
    }

    /** The sampling preference stored beside this image. Older textures default to smooth sampling. */
    public boolean spritePixelArt(String reference) {
        return references.pixelArt(resolveTexture(reference));
    }

    /** Saves the sprite filter and signals existing sprites to acquire the matching cached sampler. */
    public void setSpritePixelArt(String reference, boolean pixelArt) throws IOException {
        Path file = resolveTexture(reference);
        references.setPixelArt(file, pixelArt);
        revisions.put(file, ++revisionClock);
    }

    /** A sprite can force nearest sampling even when its source image defaults to smooth. */
    public Texture spriteTexture(String reference, boolean forcePixelArt) {
        return forcePixelArt || spritePixelArt(reference) ? pixelTexture(reference) : texture(reference);
    }

    public static boolean hasAssetMetadata(Path file) {
        return ProjectAssetReferences.hasMetadata(file);
    }

    public static boolean isTextureMetadata(Path file) {
        return ProjectAssetReferences.isMetadata(file);
    }

    /** An image for sprites and UI: clamped at its edges, smoothly filtered. */
    public Texture texture(String path) {
        return texture(path, false, false, Texture.UNCAPPED);
    }

    /** An image for pixel art: sampled nearest-neighbour so pixels stay crisp when scaled up. */
    public Texture pixelTexture(String path) {
        return texture(path, false, true, Texture.UNCAPPED);
    }

    /** An image that tiles across a surface. */
    public Texture tilingTexture(String path) {
        return texture(path, true, false, Texture.UNCAPPED);
    }

    /** {@link #tilingTexture(String)}, halved on loading until no side is over {@code maxSide}. */
    public Texture tilingTexture(String path, int maxSide) {
        return texture(path, true, false, maxSide);
    }

    private Texture texture(String reference, boolean tiling, boolean pixelArt, int maxSide) {
        Path file = resolveTexture(reference);
        if (file == null) {
            throw new IllegalArgumentException("Missing project asset " + reference);
        }
        return textures.computeIfAbsent(new TextureKey(file, tiling, pixelArt, maxSide), key -> {
            Texture texture = Texture.fromFile(key.path().toString(), key.tiling() ? GL_REPEAT : GL_CLAMP_TO_EDGE,
                    !key.tiling(), key.maxSide());
            return key.pixelArt() ? texture.setNearestFiltering(true) : texture;
        });
    }

    /**
     * A sound effect (.ogg). Returns null when no audio device is open, so games can load and play sounds
     * unconditionally: {@code AudioSystem} already treats a null-free silent device as a working state.
     */
    public AudioClip sound(String path) { return sound(path, false); }

    /** Keeps the original mono or stereo channels when preserveStereo is requested for listener-relative playback. */
    public AudioClip sound(String path, boolean preserveStereo) {
        if (!audioAvailable.getAsBoolean()) {
            return null;
        }
        Path file = resolveSound(path);
        if (file == null) throw new IllegalArgumentException("Missing project sound " + path);
        return (preserveStereo ? stereoSounds : sounds).computeIfAbsent(file, key -> {
            try {
                return preserveStereo ? AudioClip.loadStereo(key) : AudioClip.load(key);
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to load sound " + path, e);
            }
        });
    }

    /** A 3D model (glTF, FBX, OBJ — anything Assimp reads), with materials and animations. */
    public Model model(String path) {
        Path file = resolveModel(path);
        if (file == null) throw new IllegalArgumentException("Missing project model " + path);
        return models.computeIfAbsent(file, key -> AssetLoader.loadModel(key.toString()));
    }

    /** A text file's contents, e.g. a level layout. Not cached. */
    public String text(String path) {
        try {
            return Files.readString(resolve(path));
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read " + path, e);
        }
    }

    /**
     * Drops the images already read from a file, so the next ask reads it again: for a tool that has just saved it, as
     * the editor's Sprite Editor does. What drew the old one asks again when it sees {@link #revision} change.
     */
    public void reloadTexture(String path) {
        Path file = resolveTexture(path);
        textures.entrySet().removeIf(entry -> {
            if (entry.getKey().path().equals(file)) {
                entry.getValue().delete();
                return true;
            }
            return false;
        });
        if (file != null) {
            revisions.put(file, ++revisionClock);
        }
    }

    /** Changes when a texture's contents or reference location is refreshed. */
    public int revision(String path) {
        if (path == null || path.isBlank()) {
            return locationRevision;
        }
        Path file = texturePaths.get(path);
        return Math.max(locationRevision, revisions.getOrDefault(file, 0));
    }

    /** Changes when the project asset index is refreshed. */
    public int locationRevision() {
        return locationRevision;
    }

    /** Moves an editor asset together with its identity metadata and cached resources. */
    public void moveProjectAsset(Path source, Path destination) throws IOException {
        Path from = source.toAbsolutePath().normalize();
        Path to = destination.toAbsolutePath().normalize();
        try {
            references.move(from, to);
            relocateCached(models, retiredModels, from, to);
            relocateCached(sounds, retiredSounds, from, to);
            relocateCached(stereoSounds, retiredSounds, from, to);
            Map<TextureKey, Texture> moved = new HashMap<>();
            textures.entrySet().removeIf(entry -> {
                TextureKey key = entry.getKey();
                if (!key.path().startsWith(from)) {
                    return false;
                }
                Path newPath = to.resolve(from.relativize(key.path()));
                moved.put(new TextureKey(newPath, key.tiling(), key.pixelArt(), key.maxSide()), entry.getValue());
                return true;
            });
            moved.forEach((key, texture) -> {
                Texture old = textures.put(key, texture);
                if (old != null) {
                    retiredTextures.add(old);
                }
            });
        } finally {
            refreshTextureReferences();
        }
    }

    private static <T> void relocateCached(Map<Path, T> cache, List<T> retired, Path from, Path to) {
        Map<Path, T> moved = new HashMap<>();
        cache.entrySet().removeIf(entry -> {
            if (!entry.getKey().startsWith(from)) return false;
            moved.put(to.resolve(from.relativize(entry.getKey())), entry.getValue());
            return true;
        });
        moved.forEach((path, value) -> {
            T old = cache.put(path, value);
            if (old != null) retired.add(old);
        });
    }

    public void removeTextureMetadata(Path deleted) throws IOException {
        try {
            references.removeMetadata(deleted.toAbsolutePath().normalize());
        } finally {
            refreshTextureReferences();
        }
    }

    /** Refreshes locations after asset-browser changes, including externally moved sidecars. */
    public void refreshTextureReferences() {
        references.refresh();
        texturePaths.clear();
        modelPaths.clear();
        soundPaths.clear();
        retireMissing(sounds, retiredSounds);
        retireMissing(stereoSounds, retiredSounds);
        retireMissing(models, retiredModels);
        locationRevision = ++revisionClock;
        textures.entrySet().removeIf(entry -> {
            if (Files.isRegularFile(entry.getKey().path())) {
                return false;
            }
            // Other components may still hold an uploaded texture. Release it when the project closes.
            retiredTextures.add(entry.getValue());
            return true;
        });
    }

    private static <T> void retireMissing(Map<Path, T> cache, List<T> retired) {
        cache.entrySet().removeIf(entry -> {
            if (Files.isRegularFile(entry.getKey())) return false;
            retired.add(entry.getValue());
            return true;
        });
    }

    public List<Path> roots() {
        return roots;
    }

    public void dispose() {
        textures.values().forEach(Texture::delete);
        retiredTextures.forEach(Texture::delete);
        sounds.values().forEach(AudioClip::delete);
        stereoSounds.values().forEach(AudioClip::delete);
        retiredSounds.forEach(AudioClip::delete);
        retiredSounds.clear();
        models.values().forEach(Model::delete);
        retiredModels.forEach(Model::delete);
        retiredModels.clear();
        textures.clear();
        retiredTextures.clear();
        sounds.clear();
        stereoSounds.clear();
        models.clear();
    }
}
