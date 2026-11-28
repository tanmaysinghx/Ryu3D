package org.zeronura.nulzs.studio;

import org.zeronura.nulzs.core.Engine;
import org.zeronura.nulzs.core.EngineConfig;
import org.zeronura.nulzs.core.Game;
import org.zeronura.nulzs.gui.Gui;
import org.zeronura.nulzs.project.ProjectInfo;

import java.util.List;

/**
 * The engine's editor, as a game the engine runs: {@code ./engine editor [Project]}, or the editor button on the
 * Project Hub. It opens one project — its scenes, assets and scripts — and edits it; see {@link StudioScene}.
 *
 * <p>The editor sizes the window to the desktop and scales its UI for the display.
 */
public final class Studio implements Game {

    private final ProjectInfo project;
    private float previousScale = Float.NaN;

    public Studio(ProjectInfo project) {
        this.project = project;
    }

    /** The window the editor opens in for a project: its own title and settings, the project's assets to load from. */
    public static EngineConfig configFor(ProjectInfo project) {
        return EngineConfig.defaults()
                .withTitle("Ryu3D Editor")
                .withSize(1280, 800)
                .withFullscreen(false)
                .withVsync(true)
                .withAssetRoots(project.toConfig().assetRoots());
    }

    /** The project the editor last had open, or null. */
    public static String lastProject() {
        return StudioPrefs.load().lastProject;
    }

    @Override
    public void configureWindow(Engine engine) {
        if (!Boolean.getBoolean("engine.fullscreen")) {
            engine.settings().setFullscreen(false);
        }
        engine.applySettings();
        if (!System.getProperty("engine.window", "").matches("\\d+x\\d+")) {
            engine.window().maximize();
        }
    }

    @Override
    public void start(Engine engine) {
        StudioPrefs prefs = StudioPrefs.load();
        previousScale = Gui.fixedScale();
        Gui.Style style = engine.gui().style();
        style.textScale = Theme.TEXT_SCALE;
        style.padding = 6f;
        style.radius = Theme.RADIUS;
        engine.scenes().set(new StudioScene(project, prefs));
    }

    @Override
    public void stop(Engine engine) {
        Gui.setFixedScale(previousScale);
        Gui.Style fresh = new Gui.Style();
        Gui.Style style = engine.gui().style();
        style.textScale = fresh.textScale;
        style.padding = fresh.padding;
        style.radius = fresh.radius;
    }

    /** The asset folders the editor's engine loads from, for a project: the project's own, then the engine's. */
    static List<java.nio.file.Path> assetRoots(ProjectInfo project) {
        return project.toConfig().assetRoots();
    }
}
