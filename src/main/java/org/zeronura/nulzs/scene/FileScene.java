package org.zeronura.nulzs.scene;

import org.zeronura.nulzs.core.Engine;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * A scene built from a scene file made in the editor: its entities, their components and settings, and the signals
 * wired between them. The path is an asset path, so {@code new FileScene("scenes/Main.scene")} finds
 * {@code projects/MyGame/assets/scenes/Main.scene}.
 *
 * <pre>{@code
 * public void start(Engine engine) {
 *     engine.scenes().set(new FileScene("scenes/Main.scene"));
 * }
 * }</pre>
 *
 * <p>Subclass it to add a scene's own logic on top of what the file holds; call {@code super.onStart()} first, then
 * find what was loaded with {@link #find} or {@link #entityById}.
 */
public class FileScene extends Scene {

    private final String path;
    private SceneFile.Loaded loaded;
    private Map<String, Object> prepared;
    private boolean restarting;

    static void open(Engine engine, String path, boolean restart) throws IOException {
        FileScene next = new FileScene(path);
        next.prepared = SceneFile.read(engine.assets().resolve(path));
        next.restarting = restart;
        engine.scenes().set(next);
    }

    @Override
    protected void changeCanvasScene(boolean restart, String target) throws IOException {
        open(engine(), restart ? path : target, restart);
    }

    public FileScene(String path) {
        this.path = path;
    }

    /** The asset path the scene is read from. */
    public String path() {
        return path;
    }

    @Override
    protected void onStart() {
        Path file = assets().resolve(path);
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException("No scene file at " + file.toAbsolutePath());
        }
        Map<String, Object> json;
        try {
            json = prepared != null ? prepared : SceneFile.read(file);
            prepared = null;
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the scene " + file, e);
        }
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        if (loader == null) loader = FileScene.class.getClassLoader();
        if (!assets().roots().isEmpty()) {
            var refreshed = PrefabLinks.refresh(json, assets(), loader, null);
            refreshed.problems().forEach(message -> System.err.println("[FileScene] " + path + ": " + message));
        }
        loaded = SceneFile.instantiate(json, this, loader);
        if (restarting && gameCanvas() != null) gameCanvas().show(GameCanvas.Page.HUD);
        for (String problem : loaded.problems()) {
            System.err.println("[FileScene] " + path + ": " + problem);
        }
    }

    /** The entity saved with this id, or null. Ids are shown in the editor's Inspector. */
    public Entity entityById(String id) {
        return loaded == null ? null : loaded.byId().get(id);
    }

    /** The scene's settings as loaded. */
    public SceneSettings settings() {
        return loaded == null ? null : loaded.settings();
    }
}
