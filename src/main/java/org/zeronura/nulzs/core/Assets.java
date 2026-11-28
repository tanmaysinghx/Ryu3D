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

import static org.lwjgl.opengl.GL33.GL_CLAMP_TO_EDGE;
import static org.lwjgl.opengl.GL33.GL_REPEAT;

/**
 * Loads and caches a game's files. Textures can also be named by a stable project asset ID.
 *
 * <p>Paths are searched through the configured roots in order — the project's own {@code assets/} first,
 * then the engine's — so a project can override a shared asset by placing a file at the same path.
 * Everything loaded here is released by {@link #dispose}, which the engine calls when the game closes.
 */
public final class Assets {

    private final List<Path> roots;
    private final BooleanSupplier audioAvailable;
    private final TextureReferences textureReferences;
    private record TextureKey(Path path, boolean tiling, boolean pixelArt, int maxSide) {}
    private final Map<TextureKey, Texture> textures = new HashMap<>();
    private final List<Texture> retiredTextures = new ArrayList<>();
    private final Map<String, Path> texturePaths = new HashMap<>();
    private final Map<Path, Integer> revisions = new HashMap<>();
    private int revisionClock;
    private int locationRevision;
    private final Map<String, AudioClip> sounds = new HashMap<>();
    private final Map<String, Model> models = new HashMap<>();

    public Assets(List<Path> roots, BooleanSupplier audioAvailable) {
        this.roots = List.copyOf(roots);
        this.audioAvailable = audioAvailable;
        textureReferences = new TextureReferences(this.roots.isEmpty() ? null : this.roots.getFirst());
    }

    /** The first existing file for {@code path} across the roots, or the path under the first root. */
    public Path resolve(String path) {
        if (TextureReferences.isReference(path)) {
            Path file = resolveTexture(path);
            if (file == null) {
                throw new IllegalArgumentException("Missing texture asset " + path);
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
        if (TextureReferences.isReference(path)) {
            Path file = resolveTexture(path);
            return file != null && Files.isRegularFile(file);
        }
        return Files.exists(resolve(path));
    }

    /** A texture's current file, or null if a stable reference cannot be resolved. */
    public Path resolveTexture(String reference) {
        return texturePaths.computeIfAbsent(reference, this::lookupTexture);
    }

    private Path lookupTexture(String reference) {
        if (TextureReferences.isReference(reference)) {
            return textureReferences.resolveId(reference);
        }
        Path path = Path.of(reference);
        if (!path.isAbsolute() && !roots.isEmpty()) {
            Path local = roots.getFirst().resolve(path);
            if (!Files.isRegularFile(local)) {
                Path moved = textureReferences.resolvePrevious(path.normalize());
                if (moved != null) {
                    return moved;
                }
            }
        }
        return resolve(reference).toAbsolutePath().normalize();
    }

    /** Turns a project texture path into a reference suitable for storing in a scene. Other paths still work. */
    public String trackTexture(String reference) throws IOException {
        if (reference == null || reference.isBlank() || TextureReferences.isReference(reference)) {
            return reference;
        }
        Path file = resolveTexture(reference);
        return textureReferences.track(file, reference);
    }

    /** The current relative path displayed for an ID, or null if its image is missing. */
    public String textureLabel(String reference) {
        if (!TextureReferences.isReference(reference)) {
            return reference;
        }
        Path file = resolveTexture(reference);
        return file == null ? null : TextureReferences.portable(roots.getFirst().toAbsolutePath().normalize().relativize(file));
    }

    /** The sampling preference stored beside this image. Older textures default to smooth sampling. */
    public boolean spritePixelArt(String reference) {
        return textureReferences.pixelArt(resolveTexture(reference));
    }

    /** Saves the sprite filter and signals existing sprites to acquire the matching cached sampler. */
    public void setSpritePixelArt(String reference, boolean pixelArt) throws IOException {
        Path file = resolveTexture(reference);
        textureReferences.setPixelArt(file, pixelArt);
        revisions.put(file, ++revisionClock);
    }

    /** A sprite can force nearest sampling even when its source image defaults to smooth. */
    public Texture spriteTexture(String reference, boolean forcePixelArt) {
        return forcePixelArt || spritePixelArt(reference) ? pixelTexture(reference) : texture(reference);
    }

    public static boolean isTextureMetadata(Path file) {
        return TextureReferences.isMetadata(file);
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
            throw new IllegalArgumentException("Missing texture asset " + reference);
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
    public AudioClip sound(String path) {
        if (!audioAvailable.getAsBoolean()) {
            return null;
        }
        return sounds.computeIfAbsent(path, key -> {
            try {
                return AudioClip.load(resolve(path));
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to load sound " + path, e);
            }
        });
    }

    /** A 3D model (glTF, FBX, OBJ — anything Assimp reads), with materials and animations. */
    public Model model(String path) {
        return models.computeIfAbsent(path, key -> AssetLoader.loadModel(resolve(path).toString()));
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

    /** Moves an editor asset together with any texture metadata. */
    public void moveProjectAsset(Path source, Path destination) throws IOException {
        Path from = source.toAbsolutePath().normalize();
        Path to = destination.toAbsolutePath().normalize();
        try {
            textureReferences.move(from, to);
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

    public void removeTextureMetadata(Path deleted) throws IOException {
        try {
            textureReferences.removeMetadata(deleted.toAbsolutePath().normalize());
        } finally {
            refreshTextureReferences();
        }
    }

    /** Refreshes locations after asset-browser changes, including externally moved sidecars. */
    public void refreshTextureReferences() {
        textureReferences.refresh();
        texturePaths.clear();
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

    public List<Path> roots() {
        return roots;
    }

    public void dispose() {
        textures.values().forEach(Texture::delete);
        retiredTextures.forEach(Texture::delete);
        sounds.values().forEach(AudioClip::delete);
        models.values().forEach(Model::delete);
        textures.clear();
        retiredTextures.clear();
        sounds.clear();
        models.clear();
    }
}
