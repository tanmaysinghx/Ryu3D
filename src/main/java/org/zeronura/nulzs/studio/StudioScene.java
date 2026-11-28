package org.zeronura.nulzs.studio;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.zeronura.nulzs.Window;
import org.zeronura.nulzs.core.AppUpdater;
import org.zeronura.nulzs.core.Engine;
import org.zeronura.nulzs.core.EngineVersion;
import org.zeronura.nulzs.core.Branding;
import org.zeronura.nulzs.core.TermsAgreement;
import org.zeronura.nulzs.core.UpdateChecker;
import org.zeronura.nulzs.render.Texture;
import org.zeronura.nulzs.data.Json;
import org.zeronura.nulzs.graphics2d.CameraView2D;
import org.zeronura.nulzs.graphics2d.Color;
import org.zeronura.nulzs.graphics2d.Sprite2D;
import org.zeronura.nulzs.graphics3d.BoxCollider3D;
import org.zeronura.nulzs.graphics3d.CameraView3D;
import org.zeronura.nulzs.audio.AudioSource;
import org.zeronura.nulzs.audio.AudioMixer;
import org.zeronura.nulzs.graphics3d.Model3D;
import org.zeronura.nulzs.graphics3d.WearsMaterial;
import org.zeronura.nulzs.graphics3d.Shape3D;
import org.zeronura.nulzs.gui.Gui;
import org.zeronura.nulzs.navigation.BakedNavMesh;
import org.zeronura.nulzs.navigation.NavigationAgent;
import org.zeronura.nulzs.navigation.NavigationSurface;
import org.zeronura.nulzs.input.Key;
import org.zeronura.nulzs.input.MouseButton;
import org.zeronura.nulzs.input.ProjectInputActions;
import org.zeronura.nulzs.project.ProjectCreator;
import org.zeronura.nulzs.project.ProjectHub;
import org.zeronura.nulzs.project.ProjectInfo;
import org.zeronura.nulzs.project.Projects;
import org.zeronura.nulzs.scene.Component;
import org.zeronura.nulzs.scene.ComponentFields;
import org.zeronura.nulzs.scene.Entity;
import org.zeronura.nulzs.scene.Scene;
import org.zeronura.nulzs.scene.SceneFile;
import org.zeronura.nulzs.scene.GameCanvas;
import org.zeronura.nulzs.scene.ScenePrefab;
import org.zeronura.nulzs.scene.SceneHost;
import org.zeronura.nulzs.scene.SceneSettings;
import org.zeronura.nulzs.ui.Rect;
import org.zeronura.nulzs.studio.StudioPrefs.Tray;

import javax.lang.model.SourceVersion;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.Stream;

/**
 * The editor's window: a menu bar and toolbar along the top; the Hierarchy and Inspector docked on the right; in
 * the middle the Scene view, the Connections graph and open scripts as tabs; the developer trays along the
 * bottom; and a status bar. Every divider can be dragged, and every panel hidden from the View menu.
 *
 * <p>It edits one scene of one project at a time. Scenes are files in the project's {@code assets/scenes}; scripts are
 * the project's Java classes, compiled in the editor and loaded afresh each time, so a script changed and saved is
 * running in the scene a moment later. Play runs the scene in the viewport and puts it back on Stop; Run Game starts the
 * real game in its own window.
 */
final class StudioScene extends Scene {

    /** Which part of the editor has the keyboard: where shortcuts like Delete and Ctrl+C go. */
    enum Focus { VIEWPORT, HIERARCHY, INSPECTOR, PROJECT, CODE, GRAPH, CONSOLE, TERMINAL, PERFORMANCE, GUIDE, SHADER, GEOMETRY, SPRITE, PRESETS, RIG }

    private static final Object SCENE_TAB = "scene";
    private static final Object RIG_TAB = "rig";
    private static final Object GRAPH_TAB = "graph";
    private static final Object SHADER_TAB = "shader";
    private static final Object GEOMETRY_TAB = "geometry";
    private static final Object SPRITE_TAB = "sprite";
    private static final Object PRESET_TAB = "presets";
    private static final Object DEBUG_TAB = "debug";
    private static final float FIXED_STEP = 1f / 60f;

    final ProjectInfo project;
    final StudioPrefs prefs;
    final ConsoleLog console = new ConsoleLog();
    final ComponentCatalog catalog;
    private final Path engineRoot = Path.of("").toAbsolutePath();

    private Texture brandBadge;
    Ui ui;
    ViewportPanel viewport;
    HierarchyPanel hierarchy;
    InspectorPanel inspector;
    final AssetUsages assetUsages = new AssetUsages();
    AssetBrowser assets;
    CodeEditor codeEditor;
    ConnectionsPanel connections;
    ConsolePanel consolePanel;
    private final TerminalTray terminalTray = new TerminalTray(this);
    PathTool pathTool;
    TreeTool treeTool;
    ShaderPanel shaderPanel;
    private boolean shaderVisible;
    GeometryPanel geometryPanel;
    private boolean geometryVisible;
    SpritePanel spritePanel;
    private boolean spriteVisible;
    RigPanel rigPanel;
    private boolean rigVisible;
    PresetPanel presetPanel;
    private boolean presetVisible;
    PlaceTool placeTool;
    private final DebugLink debugLink = new DebugLink();
    private DebugPanel debugPanel;
    private boolean debugVisible;
    /** Whether a game run in debug mode has every OpenGL call traced: the most there is to see, but slower. */
    private boolean debugTraceCalls = true;
    /** Whether -Dstudio.start has had its turn. */
    private boolean startedRun;
    TerrainTool terrainTool;
    TileMapTool tileMapTool;
    private List<SceneTool> sceneTools = List.of();

    private SceneDocument doc;
    private final List<CodeDocument> codeDocs = new ArrayList<>();
    private Object centerTab = SCENE_TAB;
    private final PerformanceTray performance = new PerformanceTray();
    private Focus focus = Focus.VIEWPORT;
    private Path selectedAsset;
    private boolean inspectScene = true;
    private TransformGizmo.Mode tool = TransformGizmo.Mode.MOVE;
    private enum PointerMode { SELECT, HAND, TRANSFORM }

    private PointerMode pointerMode = PointerMode.SELECT;

    private boolean playing;
    private boolean paused;
    private boolean stepOnce;
    private String playSnapshot;
    private SceneDocument playOrigin;
    private boolean originalView2D;
    private float fixedAccumulator;

    private FieldGuide fieldGuide;
    private final java.util.ArrayDeque<Dialog> dialogs = new java.util.ArrayDeque<>();
    private final AppUpdater updater = new AppUpdater();
    private final StudioUpdateChecks updateChecks = new StudioUpdateChecks();
    private String status;
    private boolean statusError;
    private double statusTime;

    private volatile boolean compiling;
    private final ConcurrentLinkedQueue<Runnable> mainThread = new ConcurrentLinkedQueue<>();
    private final ProcessRunner gameRunner;
    private final ProcessRunner buildRunner;
    private boolean quitting;
    private String lastTitle;

    // Layout, worked out each frame before the scene is drawn.
    private Rect menuBar;
    private Rect toolbar;
    private Rect hierarchyArea;
    private Rect sideDock;
    private Rect right;
    private Rect center;
    private Rect bottom;
    private Rect statusBar;
    private String splitterDrag;

    private record TopMenu(String title, Icon icon, List<Menu.Item> items) {
        String id() {
            return "menu:" + title;
        }
    }

    private List<TopMenu> topMenus;
    private TopMenu allMenus;
    private final List<Menu.Command> shortcuts = new ArrayList<>();

    StudioScene(ProjectInfo project, StudioPrefs prefs) {
        this.project = project;
        this.prefs = prefs;
        String gameClass = project.gameClass();
        String projectPackage = gameClass.contains(".") ? gameClass.substring(0, gameClass.lastIndexOf('.')) : "";
        this.catalog = new ComponentCatalog(project.classesDirectory().toAbsolutePath(),
                project.sourceRoot().toAbsolutePath(), projectPackage);
        this.gameRunner = new ProcessRunner(console, "Game");
        this.buildRunner = new ProcessRunner(console, "Build");
    }

    // --- Accessors the panels use -----------------------------------------------------------------------------------

    SceneDocument doc() {
        return doc;
    }

    float uiScale() {
        return Gui.uiScale(engine().width(), engine().height());
    }

    private void applyInterfaceScale() {
        int width = engine().width();
        int height = engine().height();
        if (width > 0 && height > 0) {
            Gui.setFixedScale(interfaceScale(width, height, engine().window().contentScale(), prefs.uiScale));
        }
    }

    static float interfaceScale(int width, int height, float displayScale, float override) {
        // Keep standard-DPI text readable and use a denser layout on high-DPI displays.
        float nativeScale = 1f + 0.6f * (Math.max(1f, displayScale) - 1f);
        float preferred = Float.isNaN(override) ? nativeScale : override;
        // Compact windows can shrink the UI to keep the toolbar and panels usable.
        float fit = Math.min(width / 1240f, height / 700f);
        return Math.max(0.5f, Math.min(preferred, fit));
    }

    boolean playing() {
        return playing;
    }

    boolean paused() {
        return paused;
    }

    TransformGizmo.Mode tool() {
        return tool;
    }

    boolean snapping() {
        return prefs.snap != ui.input.ctrlDown();
    }

    Focus focus() {
        return focus;
    }

    void setFocus(Focus focus) {
        this.focus = focus;
    }

    Path selectedAsset() {
        return selectedAsset;
    }

    boolean inspectingScene() {
        return inspectScene;
    }

    void inspectScene() {
        inspectScene = true;
        selectedAsset = null;
    }

    void selectAsset(Path path) {
        selectedAsset = path;
        if (path != null && doc != null) {
            doc.select(null);
        }
    }

    void selectionChanged() {
        if (doc != null && !doc.selection.isEmpty()) {
            selectedAsset = null;
            inspectScene = false;
            for (Entity entity : doc.selection) {
                hierarchy.reveal(entity);
            }
        }
    }

    Path assetsRoot() {
        return project.assetsDirectory().toAbsolutePath();
    }

    Path scriptsRoot() {
        return catalog.scriptsFolder();
    }

    Path scenesFolder() {
        return assetsRoot().resolve("scenes");
    }

    /** A file's path as a scene file or component field names it: relative to the project's assets, with slashes. */
    String assetPath(Path file) {
        Path absolute = file.toAbsolutePath().normalize();
        Path root = assetsRoot().normalize();
        if (!absolute.startsWith(root)) {
            return null;
        }
        return root.relativize(absolute).toString().replace('\\', '/');
    }

    String assetReference(String path, AssetKind kind) {
        String value = path == null ? "" : path.trim();
        try {
            return switch (kind) {
                case MODEL -> engine().assets().trackModel(value);
                case AUDIO -> engine().assets().trackSound(value);
                case IMAGE -> engine().assets().trackTexture(value);
                default -> value;
            };
        } catch (IOException | IllegalArgumentException e) {
            status("Could not assign an asset ID: " + e.getMessage(), true);
            return path;
        }
    }

    /** A path as short as it can be shown: from the engine folder. */
    String displayPath(Path file) {
        Path absolute = file.toAbsolutePath().normalize();
        return absolute.startsWith(engineRoot) ? engineRoot.relativize(absolute).toString() : absolute.toString();
    }

    void status(String message, boolean error) {
        status = message;
        statusError = error;
        statusTime = ui == null ? 0 : ui.time();
        console.add(error ? ConsoleLog.Level.WARNING : ConsoleLog.Level.INFO, "Editor", message);
    }

    void dialog(Dialog dialog) {
        dialogs.push(dialog);
        if (ui != null) {
            ui.closePopups();
            ui.commitEdit();
        }
    }

    // --- Starting and stopping ----------------------------------------------------------------------------------------

    @Override
    protected void onStart() {
        setBackgroundColor(Theme.WINDOW);
        console.captureSystemStreams();
        brandBadge = Branding.loadBadge();
        ui = new Ui(engine().gui(), input());
        viewport = new ViewportPanel(this);
        hierarchy = new HierarchyPanel(this);
        inspector = new InspectorPanel(this);
        codeEditor = new CodeEditor(this);
        connections = new ConnectionsPanel(this);
        consolePanel = new ConsolePanel(this);
        pathTool = new PathTool(this);
        treeTool = new TreeTool(this);
        terrainTool = new TerrainTool(this);
        tileMapTool = new TileMapTool(this);
        placeTool = new PlaceTool(this);
        sceneTools = List.of(pathTool, treeTool, terrainTool, tileMapTool, placeTool);
        shaderPanel = new ShaderPanel(this);
        geometryPanel = new GeometryPanel(this);
        spritePanel = new SpritePanel(this);
        rigPanel = new RigPanel(this);
        presetPanel = new PresetPanel(this);
        debugPanel = new DebugPanel(this, debugLink);
        List<Path> roots = new ArrayList<>(List.of(assetsRoot()));
        List<String> names = new ArrayList<>(List.of("Assets"));
        if (!catalog.projectPackage().isEmpty()) {
            try {
                Files.createDirectories(scriptsRoot());
            } catch (IOException ignored) {
                // shown missing
            }
            roots.add(scriptsRoot());
            names.add("Scripts");
        }
        assets = new AssetBrowser(this, roots, names);
        try {
            fieldGuide = FieldGuide.load(assetsRoot(), prefs);
        } catch (IOException | IllegalArgumentException ex) {
            console.warn("Could not read the project field guide: " + ex.getMessage());
        }
        if (fieldGuide == null && prefs.tray == Tray.GUIDE) prefs.tray = Tray.PROJECT;
        buildMenus();
        catalog.scanAsync();
        console.info("Opened " + project.name() + " in the editor. Scripts: " + displayPath(scriptsRoot()));
        if (!ScriptCompiler.available()) {
            console.warn("This Java runtime has no compiler: scripts can only be built with Build > Full Build (Maven).");
        }
        prefs.lastProject = project.name();
        prefs.save();
        openStartingScene();
        if (!TermsAgreement.isAccepted()) {
            showTermsDialog(this::startUpdatePolling);
        } else {
            startUpdatePolling();
        }
    }

    private void startUpdatePolling() {
        if (UpdateChecker.isAutoCheckEnabled()) updateChecks.startPolling(System.nanoTime());
    }

    private void openStartingScene() {
        String last = prefs.lastScene(project.name());
        Path lastFile = last == null ? null : engineRoot.resolve(last);
        if (lastFile != null && Files.isRegularFile(lastFile)) {
            openScene(lastFile);
            return;
        }
        Path main = scenesFolder().resolve("Main" + SceneFile.EXTENSION);
        if (Files.isRegularFile(main)) {
            openScene(main);
            return;
        }
        // A project with no scene yet starts with one ready to save.
        replaceDocument(new SceneDocument(engine(), catalog, null, SceneDocument.emptyScene(false)));
        fillNewScene(false);
        doc.select(null);
        inspectScene = true;
    }

    @Override
    protected void onExit() {
        terminalTray.close();
        assetUsages.close();
        ui.icons.delete();
        if (brandBadge != null) brandBadge.delete();
        stopPlaying();
        if (doc != null) {
            doc.dispose();
        }
        // The maps scenes showed are kept between them, with what they're drawn in; the project is done with them.
        org.zeronura.nulzs.graphics3d.WorldMap3D.releaseAll();
        viewport.delete();
        shaderPanel.delete();
        geometryPanel.delete();
        spritePanel.delete();
        rigPanel.delete();
        presetPanel.delete();
        assets.delete();
        gameRunner.stop();
        buildRunner.stop();
        debugLink.close();
        prefs.save();
        console.releaseSystemStreams();
    }

    private void replaceDocument(SceneDocument next) {
        if (doc != null) {
            doc.dispose();
        }
        doc = next;
        boolean twoD = doc.settings.mode == SceneSettings.Mode.FLAT_2D;
        viewport.twoD = twoD;
        if (twoD) {
            viewport.reset2D();
        }
        Object camera = doc.editorData.get("camera");
        if (camera instanceof Map<?, ?> saved) {
            float[] pivot = ComponentFields.floats(saved.get("pivot"), 3);
            viewport.camera3D.pivot.set(pivot[0], pivot[1], pivot[2]);
            if (saved.get("distance") instanceof Number n) {
                viewport.camera3D.distance = n.floatValue();
            }
            if (saved.get("yaw") instanceof Number n) {
                viewport.camera3D.yaw = n.floatValue();
            }
            if (saved.get("pitch") instanceof Number n) {
                viewport.camera3D.pitch = n.floatValue();
            }
        }
        if (!doc.problems.isEmpty()) {
            for (String problem : doc.problems) {
                console.warn(problem);
            }
        }
        inspectScene = doc.selection.isEmpty();
    }

    // --- Each frame ---------------------------------------------------------------------------------------------

    @Override
    protected void onUpdate(float dt) {
        long now = System.nanoTime();
        performance.frame(now);
        if (updateChecks.begin(now, false)) fetchStudioUpdate();
        for (Runnable task; (task = mainThread.poll()) != null; ) {
            task.run();
        }
        if (!startedRun) {
            startedRun = true;
            // For a script: -Dstudio.start=debug runs the game in debug mode as the editor opens (run: as it is; presets:
            // opens the Preset Maker; place: starts the Place Tool; rig: opens -Dstudio.rig in the Rig Tool).
            switch (System.getProperty("studio.start", "")) {
                case "debug" -> runGameInDebugMode(null);
                case "run" -> runGame(null);
                case "presets" -> openPresetMaker();
                case "place" -> startPlaceTool(null);
                // -Dstudio.start=rig -Dstudio.rig=rigs/pyrup/front.rig.json opens that rig (or layered .psd) in the Rig Tool.
                case "rig" -> openRigFile(assetsRoot().resolve(System.getProperty("studio.rig", "")));
                default -> {
                }
            }
        }
        guardWindowClose();
        applyInterfaceScale();
        layout();
        if (playing && doc != null) {
            stepPlay(dt);
        } else if (doc != null && doc.scene.has3D()) {
            doc.scene.world3D().updateParticles(dt);
        }
        String title = "Ryu3D - " + project.name() + " - " + (doc == null ? "" : doc.name() + (doc.dirty() ? "*" : ""))
                + (playing ? "  [Playing]" : "");
        if (!title.equals(lastTitle)) {
            engine().window().setTitle(title);
            lastTitle = title;
        }
    }

    private void stepPlay(float dt) {
        try {
            if (!paused || stepOnce) {
                fixedAccumulator += paused ? FIXED_STEP : dt;
                int steps = 0;
                while (fixedAccumulator >= FIXED_STEP && steps < 5) {
                    SceneHost.fixedUpdate(doc.scene, FIXED_STEP);
                    fixedAccumulator -= FIXED_STEP;
                    steps++;
                }
                SceneHost.update(doc.scene, paused ? FIXED_STEP : dt);
                stepOnce = false;
            }
        } catch (RuntimeException | LinkageError e) {
            scriptFailed("while playing", e);
            paused = true;
        }
        if (ui.input.isKeyPressed(Key.ESCAPE) && ui.input.isCursorCaptured()) {
            ui.input.setCursorCaptured(false);
            ui.input.consumeKey(Key.ESCAPE);
        }
    }

    /** A script threw: the editor keeps going, and says where. */
    void scriptFailed(String when, Throwable error) {
        console.error("A script failed " + when + ": " + error);
        for (StackTraceElement frame : error.getStackTrace()) {
            console.add(ConsoleLog.Level.ERROR, "Editor", "    at " + frame);
            if (frame.getClassName().startsWith("org.zeronura.nulzs.studio")) {
                break;
            }
        }
        status("A script failed " + when + " - see the Console", true);
        if (prefs.consoleOnErrors) {
            showConsole();
        }
    }

    @Override
    protected void onRenderFrame() {
        if (centerTab == GEOMETRY_TAB) {
            try {
                geometryPanel.renderPreview(engine(), uiScale(), engine().time().unscaledTotal());
            } catch (RuntimeException e) {
                org.lwjgl.opengl.GL33.glDisable(org.lwjgl.opengl.GL33.GL_SCISSOR_TEST);
                org.lwjgl.opengl.GL33.glViewport(0, 0, engine().width(), engine().height());
                console.error("The geometry preview failed: " + e);
            }
            return;
        }
        if (centerTab == PRESET_TAB) {
            try {
                presetPanel.renderPreview(engine(), uiScale(), engine().time().unscaledTotal());
            } catch (RuntimeException e) {
                org.lwjgl.opengl.GL33.glDisable(org.lwjgl.opengl.GL33.GL_SCISSOR_TEST);
                org.lwjgl.opengl.GL33.glViewport(0, 0, engine().width(), engine().height());
                console.error("The preset preview failed: " + e);
            }
            return;
        }
        if (centerTab == SHADER_TAB) {
            try {
                shaderPanel.renderPreview(engine(), uiScale(), engine().time().unscaledTotal());
            } catch (RuntimeException e) {
                org.lwjgl.opengl.GL33.glDisable(org.lwjgl.opengl.GL33.GL_SCISSOR_TEST);
                org.lwjgl.opengl.GL33.glViewport(0, 0, engine().width(), engine().height());
                console.error("The material preview failed: " + e);
            }
            return;
        }
        if (doc == null || centerTab != SCENE_TAB || center == null) {
            return;
        }
        try {
            viewport.render(engine(), uiScale());
        } catch (RuntimeException e) {
            org.lwjgl.opengl.GL33.glDisable(org.lwjgl.opengl.GL33.GL_SCISSOR_TEST);
            org.lwjgl.opengl.GL33.glViewport(0, 0, engine().width(), engine().height());
            scriptFailed("while drawing", e);
            if (playing) {
                paused = true;
            }
        }
    }

    @Override
    protected void onGui(Gui gui) {
        ui.beginFrame(engine().time().unscaledTotal());
        layout();
        drawMenuBar();
        drawToolbar();
        drawPanels();
        drawStatusBar();
        splitters();
        Dialog top = dialogs.peek();
        if (top != null) {
            top.draw(ui);
            if (top.closed) {
                dialogs.remove(top);
            }
        }
        if (dialogs.isEmpty() && !ui.anyPopup() && !ui.modal()
                && !(focus == Focus.TERMINAL && prefs.bottomVisible && prefs.tray == Tray.TERMINAL)) {
            if (!toolKeys()) {
                shortcuts();
            }
        }
        if (doc != null && !ui.busy() && !ui.input.isMouseDown(MouseButton.LEFT)) {
            doc.settle();
        }
        ui.endFrame();
        if (quitting) {
            quitting = false;
            engine().quit();
        }
    }

    // --- Layout -------------------------------------------------------------------------------------------------

    private void layout() {
        float scale = uiScale();
        float width = engine().width() / scale;
        float height = engine().height() / scale;
        menuBar = new Rect(0f, 0f, width, Theme.MENU_BAR_HEIGHT);
        toolbar = new Rect(0f, Theme.MENU_BAR_HEIGHT, width, Theme.TOOLBAR_HEIGHT);
        float top = Theme.MENU_BAR_HEIGHT + Theme.TOOLBAR_HEIGHT;
        float statusY = height - Theme.STATUS_HEIGHT;
        statusBar = new Rect(0f, statusY, width, Theme.STATUS_HEIGHT);
        boolean dockVisible = prefs.hierarchyVisible || prefs.inspectorVisible;
        float sideWidth = dockVisible ? Math.clamp(prefs.rightWidth, 220f, Math.max(220f, width * 0.45f)) : 0f;
        float sideHeight = Math.max(0f, statusY - top);
        sideDock = new Rect(width - sideWidth, top, sideWidth, sideHeight);
        float hierarchyHeight = 0f;
        if (prefs.hierarchyVisible) {
            hierarchyHeight = prefs.inspectorVisible
                    ? Math.clamp(prefs.hierarchyHeight, Math.min(110f, sideHeight * 0.5f),
                            Math.max(sideHeight * 0.5f, sideHeight - 170f))
                    : sideHeight;
        }
        hierarchyArea = new Rect(sideDock.x(), top, sideWidth, hierarchyHeight);
        right = new Rect(sideDock.x(), top + hierarchyHeight, sideWidth, sideHeight - hierarchyHeight);
        float availableHeight = sideHeight - Theme.TAB_HEIGHT - ViewportPanel.HEADER_HEIGHT;
        float bottomH = prefs.bottomVisible
                ? Math.clamp(prefs.bottomHeight, 120f, Math.max(120f, availableHeight - 300f)) : Theme.TAB_HEIGHT;
        bottom = new Rect(0f, statusY - bottomH, sideDock.x(), bottomH);
        center = new Rect(0f, top, sideDock.x(), sideHeight - bottomH);
        float headers = Theme.TAB_HEIGHT + ViewportPanel.HEADER_HEIGHT;
        viewport.layout(new Rect(center.x(), center.y() + headers, center.width(), center.height() - headers));
    }

    private void splitters() {
        if (ui.modal()) {
            return;
        }
        if (sideDock.width() > 0f) {
            splitter("dock", new Rect(sideDock.x() - 3f, sideDock.y(), 6f, sideDock.height()), true,
                    d -> prefs.rightWidth = sideDock.width() - d);
        }
        if (prefs.hierarchyVisible && prefs.inspectorVisible) {
            splitter("dockPanels", new Rect(sideDock.x() + 3f, right.y() - 3f, sideDock.width() - 3f, 6f), false,
                    d -> prefs.hierarchyHeight = hierarchyArea.height() + d);
        }
        if (prefs.bottomVisible) {
            splitter("bottom", new Rect(bottom.x(), bottom.y() - 3f, bottom.width(), 6f), false,
                    d -> prefs.bottomHeight = bottom.height() - d);
        }
        if (splitterDrag != null && !ui.input.isMouseDown(MouseButton.LEFT)) {
            splitterDrag = null;
            prefs.save();
        }
    }

    private void splitter(String id, Rect rect, boolean vertical, java.util.function.Consumer<Float> move) {
        boolean hover = ui.hover(rect) && splitterDrag == null;
        if (hover || id.equals(splitterDrag)) {
            ui.cursor(vertical ? Window.CursorShape.RESIZE_HORIZONTAL : Window.CursorShape.RESIZE_VERTICAL);
            ui.gui.rect(vertical ? new Rect(rect.centerX() - 1f, rect.y(), 2f, rect.height())
                    : new Rect(rect.x(), rect.centerY() - 1f, rect.width(), 2f), Theme.ACCENT.withAlpha(0.7f));
        }
        if (hover && ui.input.isMousePressed(MouseButton.LEFT)) {
            splitterDrag = id;
        }
        if (id.equals(splitterDrag) && ui.input.isMouseDown(MouseButton.LEFT)) {
            float delta = (vertical ? ui.input.mouseDeltaX() : ui.input.mouseDeltaY()) / ui.gui.scale();
            if (delta != 0f) {
                move.accept(delta);
            }
        }
    }

    // --- Menu bar -----------------------------------------------------------------------------------------------

    private void drawMenuBar() {
        ui.fill(menuBar, Theme.MENU_BAR);
        Rect brand = new Rect(5f, menuBar.centerY() - 13f, 26f, 26f);
        if (brandBadge != null) ui.gui.image(brandBadge, brand, Color.WHITE);
        ui.vline(35f, brand.y() + 2f, brand.height() - 4f, Theme.DIVIDER);

        float x = 41f;
        float menuWidth = 0f;
        for (TopMenu menu : topMenus) {
            menuWidth += ui.width(menu.title()) + 18f;
        }
        UpdateChecker.ReleaseInfo update = updateChecks.notice();
        String updateLabel = update == null ? "" : "Update available · " + update.tag();
        float end = menuBar.width() - 8f;
        if (update != null) {
            float available = end - x - ui.width(allMenus.title()) - 24f;
            float width = Math.min(ui.width(updateLabel, Theme.SMALL_SCALE) + 42f, available);
            if (width >= 64f) {
                Rect notice = new Rect(end - width, menuBar.y() + 2f, width, menuBar.height() - 4f);
                drawUpdateNotice(update, updateLabel, notice);
                end = notice.x() - 6f;
            }
        }
        boolean compact = x + menuWidth > end;
        List<TopMenu> visibleMenus = compact ? List.of(allMenus) : topMenus;
        boolean anyOpen = visibleMenus.stream().anyMatch(menu -> ui.popupOpen(menu.id()));
        for (TopMenu menu : visibleMenus) {
            String id = menu.id();
            float width = ui.width(menu.title()) + 16f;
            Rect r = new Rect(x, menuBar.y() + 2f, width, menuBar.height() - 4f);
            boolean open = ui.popupOpen(id);
            boolean hover = ui.hover(r);
            if (open || hover) {
                ui.gui.rounded(r, Theme.RADIUS, Theme.HOVER);
            }
            if (open) {
                ui.hline(r.x() + 6f, r.y() + r.height() - 2f, r.width() - 12f, Theme.ACCENT);
            }
            ui.textCentered(menu.title(), r, open || hover ? Theme.TEXT_BRIGHT : Theme.TEXT);
            if (ui.pressed(r)) {
                ui.closePopups();
                if (!open) {
                    Menu.open(ui, id, r.x(), menuBar.y() + menuBar.height(), menu::items);
                }
            } else if (hover && anyOpen && !open) {
                ui.closePopups();
                Menu.open(ui, id, r.x(), menuBar.y() + menuBar.height(), menu::items);
            }
            x += width + 2f;
        }
        String name = project.name();
        float badgeWidth = Math.min(172f, ui.width(name, Theme.SMALL_SCALE) + 18f);
        if (x + badgeWidth <= end) {
            Rect badge = new Rect(end - badgeWidth, menuBar.y() + 4f, badgeWidth, menuBar.height() - 8f);
            if (ui.hover(badge)) {
                ui.gui.rounded(badge, Theme.RADIUS, Theme.HOVER);
            }
            ui.textCentered(ui.fit(name, badgeWidth - 12f, Theme.SMALL_SCALE), badge, Theme.SMALL_SCALE, Theme.TEXT_MUTED);
            if (ui.clicked("projectBadge", badge)) {
                openProjectDialog(false);
            }
            ui.tooltip("projectBadge", badge, "Open another project");
        }
        ui.hline(0f, menuBar.y() + menuBar.height() - 1f, menuBar.width(), Theme.BORDER);
    }

    private void drawUpdateNotice(UpdateChecker.ReleaseInfo release, String label, Rect bounds) {
        float side = bounds.height();
        Rect details = new Rect(bounds.x(), bounds.y(), bounds.width() - side, side);
        Rect dismiss = new Rect(details.x() + details.width(), bounds.y(), side, side);
        ui.gui.rounded(bounds, Theme.RADIUS, Theme.CONTROL_ACTIVE);
        ui.textCentered(ui.fit(label, details.width() - 10f, Theme.SMALL_SCALE), details, Theme.SMALL_SCALE, Theme.ACCENT);
        ui.tooltip("menuUpdate", details, "View release notes for Ryu3D " + release.tag());
        if (ui.clicked("menuUpdate", details)) showUpdateDialog(release);
        ui.vline(dismiss.x(), dismiss.y() + 4f, side - 8f, Theme.DIVIDER);
        if (ui.iconButton("dismissUpdate", Icon.CLOSE, dismiss, "Dismiss this version for this session", false)) {
            updateChecks.dismiss(release);
        }
    }

    // --- Toolbar ------------------------------------------------------------------------------------------------

    private void drawToolbar() {
        ui.fill(toolbar, Theme.TOOLBAR);
        ui.hline(0f, toolbar.y() + toolbar.height() - 1f, toolbar.width(), Theme.BORDER);
        float s = Theme.CONTROL_SIZE;
        float y = toolbar.centerY() - s * 0.5f;
        boolean gameRunning = gameRunner.running();
        boolean busy = compiling || buildRunner.running();
        String state = busy ? "Compiling" + ".".repeat(1 + (int) (ui.time() * 3) % 3)
                : catalog.scanning() ? "Loading..." : "Compile";
        float fullRunWidth = Math.max(ui.width("Run Game"), ui.width("Stop Game")) + Theme.ICON_SIZE + 18f;
        float fullBuildWidth = ui.width("Compiling...") + Theme.ICON_SIZE + 18f;
        float fullLeftEnd = 8f + 76f + 8f + 6f + 2f * s + 12f;
        float fullRightStart = toolbar.width() - 8f - fullRunWidth - 6f - fullBuildWidth - 12f;
        float playGroupWidth = s * 3f + 12f;
        boolean compact = toolbar.width() < 560f || (fullRightStart - fullLeftEnd) < playGroupWidth + 16f;

        Rect save = new Rect(8f, y, compact ? s : 76f, s);
        if (toolbarAction("toolbarSave", Icon.SAVE, "Save", "Save (Ctrl+S)", save, Theme.MENU_ICON, compact)) {
            saveActive();
        }

        if (toolbar.width() >= 420f) {
            float x = save.x() + save.width() + 8f;
            ui.vline(x, toolbar.y() + 9f, toolbar.height() - 18f, Theme.DIVIDER);
            historyButton("toolbarUndo", Icon.UNDO, "Undo (Ctrl+Z)", new Rect(x + 5f, y, s, s), canUndo(), this::undo);
            historyButton("toolbarRedo", Icon.REDO, "Redo (Ctrl+Y)", new Rect(x + 6f + s, y, s, s), canRedo(), this::redo);
        }

        // Play, pause and step in the middle.
        float cx = toolbar.width() * 0.5f;
        Rect playGroup = new Rect(cx - s * 1.5f - 6f, y - 1f, playGroupWidth, s + 2f);
        ui.gui.rounded(playGroup, Theme.RADIUS, playing ? Theme.PLAYING_TINT : Theme.FIELD);
        ui.gui.roundedOutline(playGroup, Theme.RADIUS, 1f, playing ? Theme.PLAY.withAlpha(0.45f) : Theme.FIELD_BORDER);
        float guideWidth = ui.width("Field guide") + 40f;
        if (fieldGuide != null && fullLeftEnd + guideWidth + 8f < playGroup.x()) {
            if (ui.button("projectFieldGuide", Icon.BOOK, "Field guide",
                    new Rect(fullLeftEnd, y, guideWidth, s), Theme.ACCENT)) showFieldGuide();
        }
        Rect play = new Rect(cx - s * 1.5f - 2f, y, s, s);
        if (ui.iconButton("play", playing ? Icon.STOP : Icon.PLAY, play, playing ? "Stop (Ctrl+P)" : "Play the scene here (Ctrl+P)",
                false, playing ? Theme.TEXT_BRIGHT : Theme.PLAY)) {
            togglePlay();
        }
        if (ui.iconButton("pause", Icon.PAUSE, new Rect(cx - s * 0.5f, y, s, s), "Pause (Ctrl+Shift+P)", paused)) {
            togglePause();
        }
        if (ui.iconButton("step", Icon.STEP, new Rect(cx + s * 0.5f + 2f, y, s, s), "One step", false)) {
            step();
        }

        // Building and running on the right.
        float rx = toolbar.width() - 8f;
        float runWidth = compact ? s : fullRunWidth;
        Rect run = new Rect(rx - runWidth, y, runWidth, s);
        if (toolbarAction("runGame", gameRunning ? Icon.STOP : Icon.RUN, gameRunning ? "Stop Game" : "Run Game",
                gameRunning ? "Stop the game (Shift+F5)" : "Compile and run the game in its own window (F5)",
                run, gameRunning ? Theme.ERROR : Theme.PLAY, compact)) {
            if (gameRunning) {
                gameRunner.stop();
            } else {
                runGame(null);
            }
        }
        float buildWidth = compact ? s : fullBuildWidth;
        Rect build = new Rect(run.x() - buildWidth - 6f, y, buildWidth, s);
        if (toolbarAction("compile", Icon.HAMMER, state, "Compile scripts (Ctrl+B)", build,
                busy ? Theme.WARNING : Theme.MENU_ICON, compact)) {
            compileScripts(null);
        }
    }

    private void historyButton(String id, Icon icon, String name, Rect rect, boolean enabled, Runnable action) {
        if (enabled) {
            if (ui.iconButton(id, icon, rect, name, false)) action.run();
        } else {
            icon.drawCentered(ui, rect, Theme.ICON_SIZE, Theme.TEXT_DISABLED);
            ui.tooltip(id, rect, name);
        }
    }

    private boolean toolbarAction(String id, Icon icon, String label, String tooltip, Rect control, Color color, boolean compact) {
        if (compact) {
            return ui.iconButton(id, icon, control, tooltip, false, color);
        }
        ui.tooltip(id, control, tooltip);
        return ui.button(id, icon, label, control, color);
    }

    /** The Scene view's left tool shelf. Its own strip keeps its input separate from the scene canvas. */
    void drawViewportTools(Ui ui, Rect shelf) {
        ui.fill(shelf, Theme.TOOLBAR);
        ui.vline(shelf.x() + shelf.width() - 1f, shelf.y(), shelf.height(), Theme.BORDER);
        if (doc == null || shelf.width() < 28f || shelf.height() < 28f) {
            return;
        }
        float button = Theme.CONTROL_SIZE;
        float row = button + 4f;
        float x = shelf.centerX() - button * 0.5f;
        float contentHeight = 14f * row + 26f;
        boolean scrolls = contentHeight > shelf.height();
        float scroll = scrolls ? ui.beginScroll("viewportTools", shelf, contentHeight) : 0f;
        float y = shelf.y() + 5f - scroll;
        if (ui.iconButton("viewportSelect", Icon.SELECT, new Rect(x, y, button, button), "Select or box-select",
                pointerMode == PointerMode.SELECT && drawingTool() == null)) {
            finishTools();
            pointerMode = PointerMode.SELECT;
        }
        y += row;
        String handTip = playing ? "Stop playback to navigate the scene" : viewport.twoD
                ? "Hand (H): drag to pan" : "Hand (H): drag to pan, Alt-drag to orbit";
        if (ui.iconButton("viewportHand", Icon.PAN, new Rect(x, y, button, button), handTip,
                handMode(), playing ? Theme.TEXT_MUTED : Theme.TEXT) && !playing) {
            activateHand();
        }
        y += row;
        TransformGizmo.Mode[] modes = TransformGizmo.Mode.values();
        Icon[] icons = {Icon.MOVE, Icon.ROTATE, Icon.SCALE};
        String[] tips = {"Move (W)", "Rotate (E)", "Scale (R)"};
        for (int i = 0; i < modes.length; i++) {
            if (ui.iconButton("tool:" + i, icons[i], new Rect(x, y, button, button), tips[i],
                    transformMode() && tool == modes[i] && drawingTool() == null)) {
                finishTools();
                setTool(modes[i]);
            }
            y += row;
        }

        ui.hline(x + 2f, y + 3f, button - 4f, Theme.DIVIDER);
        y += 8f;
        if (ui.iconButton("space", prefs.localSpace ? Icon.LOCAL : Icon.GLOBAL, new Rect(x, y, button, button),
                prefs.localSpace ? "Local axes (X)" : "World axes (X)", prefs.localSpace)) {
            toggleSpace();
        }
        y += row;
        if (ui.iconButton("snap", Icon.SNAP, new Rect(x, y, button, button), "Snap while dragging", prefs.snap)) {
            prefs.snap = !prefs.snap;
        }
        y += row;
        ui.hline(x + 2f, y + 3f, button - 4f, Theme.DIVIDER);
        y += 8f;

        if (ui.iconButton("toolPath", Icon.PATH, new Rect(x, y, button, button), "Path Tool", pathTool.drawing(), AssetKind.MODEL.tint())) {
            toggleTool(pathTool);
        }
        y += row;
        if (ui.iconButton("toolShader", Icon.SHADER, new Rect(x, y, button, button), "Shader Tool", shaderToolOpen(), AssetKind.MATERIAL.tint())) {
            openShaderTool();
        }
        y += row;
        if (ui.iconButton("toolGeometry", Icon.GEOMETRY, new Rect(x, y, button, button), "Geometry Nodes Tool", geometryToolOpen(), AssetKind.GEOMETRY.tint())) {
            openGeometryTool();
        }
        y += row;
        if (ui.iconButton("toolTree", Icon.TREE, new Rect(x, y, button, button), "Tree Tool", treeTool.drawing(), AssetKind.PRESET.tint())) {
            toggleTool(treeTool);
        }
        y += row;
        SceneTool surface = scene2D() ? tileMapTool : terrainTool;
        Icon surfaceIcon = scene2D() ? Icon.TILEMAP : Icon.TERRAIN;
        if (ui.iconButton("toolSurface", surfaceIcon, new Rect(x, y, button, button), surface.name(), surface.drawing(), AssetKind.PRESET.tint())) {
            toggleTool(surface);
        }
        y += row;
        if (ui.iconButton("toolSprite", Icon.PENCIL, new Rect(x, y, button, button), "Sprite Editor", false, AssetKind.IMAGE.tint())) {
            openSpriteEditor();
        }
        y += row;
        if (ui.iconButton("toolRig", Icon.RIG, new Rect(x, y, button, button), "Rig Tool", false, AssetKind.SHADER.tint())) {
            openRigTool();
        }
        if (scrolls) {
            ui.endScroll("viewportTools", shelf, contentHeight);
        }
    }

    boolean transformMode() {
        return pointerMode == PointerMode.TRANSFORM;
    }

    boolean handMode() {
        return pointerMode == PointerMode.HAND && !playing;
    }

    private void activateHand() {
        finishTools();
        pointerMode = PointerMode.HAND;
        focus = Focus.VIEWPORT;
    }

    // --- Panels -------------------------------------------------------------------------------------------------

    private void drawPanels() {
        guarded("center", this::drawCenter);
        if (bottom.height() > 0f) {
            guarded("bottom", this::drawBottom);
        }
        if (prefs.hierarchyVisible && hierarchyArea.height() > 0f) {
            ui.fill(hierarchyArea, Theme.PANEL);
            guarded("Hierarchy", () -> hierarchy.draw(ui, hierarchyArea));
            ui.hline(hierarchyArea.x(), hierarchyArea.y() + hierarchyArea.height() - 1f, hierarchyArea.width(), Theme.BORDER);
        }
        if (prefs.inspectorVisible && right.height() > 0f) {
            ui.fill(right, Theme.PANEL);
            guarded("Inspector", () -> inspector.draw(ui, right));
        }
        if (sideDock.width() > 0f) {
            ui.vline(sideDock.x(), sideDock.y(), sideDock.height(), Theme.BORDER);
        }
    }

    private final java.util.Set<String> reportedFailures = new java.util.HashSet<>();

    /**
     * Draws a panel so that a failure in it — the editor's own bug, or a script's getter throwing — costs that panel a
     * frame, not the editor: it is reported once in the Console and the rest of the window carries on.
     */
    private void guarded(String panel, Runnable draw) {
        try {
            draw.run();
        } catch (RuntimeException | LinkageError e) {
            ui.gui.resetClips();
            String key = panel + ":" + e;
            if (reportedFailures.add(key)) {
                console.error("The " + panel + " panel failed: " + e);
                for (StackTraceElement frame : e.getStackTrace()) {
                    console.add(ConsoleLog.Level.ERROR, "Editor", "    at " + frame);
                    if (frame.getClassName().equals(StudioScene.class.getName())) {
                        break;
                    }
                }
            }
        }
    }

    private record CenterTab(String id, String label, Icon icon, boolean active, boolean closable,
                             Runnable select, Runnable close) {
        float width(Ui ui) {
            return ui.width(label) + 40f + (closable ? 18f : 0f);
        }
    }

    private void drawCenter() {
        Rect tabs = new Rect(center.x(), center.y(), center.width(), Theme.TAB_HEIGHT);
        ui.fill(tabs, Theme.PANEL_HEADER);
        List<CenterTab> allTabs = new ArrayList<>();
        allTabs.add(new CenterTab("tab:scene", "Scene", Icon.SCENE, centerTab == SCENE_TAB, false,
                () -> centerTab = SCENE_TAB, null));
        allTabs.add(new CenterTab("tab:graph", "Connections", Icon.GRAPH, centerTab == GRAPH_TAB, false,
                () -> centerTab = GRAPH_TAB, null));
        if (shaderVisible) {
            allTabs.add(new CenterTab("tab:shader", "Shader: " + shaderPanel.title(), Icon.SHADER, centerTab == SHADER_TAB,
                    true, () -> {
                        centerTab = SHADER_TAB;
                        focus = Focus.SHADER;
                    }, () -> confirmShaderSaved(() -> {
                        shaderVisible = false;
                        if (centerTab == SHADER_TAB) centerTab = SCENE_TAB;
                    })));
        }
        if (geometryVisible) {
            allTabs.add(new CenterTab("tab:geometry", "Geometry: " + geometryPanel.title(), Icon.GEOMETRY,
                    centerTab == GEOMETRY_TAB, true, () -> {
                        centerTab = GEOMETRY_TAB;
                        focus = Focus.GEOMETRY;
                    }, () -> confirmGeometrySaved(() -> {
                        geometryVisible = false;
                        if (centerTab == GEOMETRY_TAB) centerTab = SCENE_TAB;
                    })));
        }
        if (presetVisible) {
            allTabs.add(new CenterTab("tab:presets", "Presets: " + presetPanel.title(), Icon.TREE,
                    centerTab == PRESET_TAB, true, () -> {
                        centerTab = PRESET_TAB;
                        focus = Focus.PRESETS;
                    }, () -> presetPanel.confirmSaved(() -> {
                        presetVisible = false;
                        if (centerTab == PRESET_TAB) centerTab = SCENE_TAB;
                    })));
        }
        if (debugVisible) {
            allTabs.add(new CenterTab("tab:debug", "Debug", Icon.DEBUG, centerTab == DEBUG_TAB, true,
                    () -> centerTab = DEBUG_TAB, () -> {
                        debugVisible = false;
                        if (centerTab == DEBUG_TAB) centerTab = SCENE_TAB;
                    }));
        }
        if (spriteVisible) {
            allTabs.add(new CenterTab("tab:sprite", "Sprite: " + spritePanel.title(), Icon.PENCIL,
                    centerTab == SPRITE_TAB, true, () -> {
                        centerTab = SPRITE_TAB;
                        focus = Focus.SPRITE;
                    }, () -> confirmSpriteSaved(() -> {
                        spriteVisible = false;
                        if (centerTab == SPRITE_TAB) centerTab = SCENE_TAB;
                    })));
        }
        if (rigVisible) {
            allTabs.add(new CenterTab("tab:rig", "Rig: " + rigPanel.title(), Icon.RIG, centerTab == RIG_TAB, true,
                    () -> centerTab = RIG_TAB, () -> confirmRigSaved(() -> {
                        rigVisible = false;
                        if (centerTab == RIG_TAB) centerTab = SCENE_TAB;
                    })));
        }
        for (CodeDocument code : List.copyOf(codeDocs)) {
            String label = code.name() + (code.dirty() ? " *" : "");
            allTabs.add(new CenterTab("tab:" + code.file, label, AssetKind.of(code.file).icon(), centerTab == code, true,
                    () -> {
                        centerTab = code;
                        focus = Focus.CODE;
                    }, () -> closeCode(code)));
        }

        float totalWidth = 4f;
        for (CenterTab t : allTabs) {
            totalWidth += t.width(ui) + 2f;
        }
        boolean overflow = totalWidth > tabs.width();
        float clipWidth = Math.max(0f, tabs.width() - (overflow ? 30f : 0f));
        ui.gui.pushClip(new Rect(tabs.x(), tabs.y(), clipWidth, tabs.height()));
        float x = tabs.x() + 4f;
        for (CenterTab t : allTabs) {
            float w = t.width(ui);
            if (x > tabs.x() + clipWidth) {
                break;
            }
            x = tab(t.id(), t.label(), t.icon(), x, tabs, t.active(), t.closable(), t.select(), t.close());
        }
        ui.gui.popClip();
        if (overflow) {
            Rect more = new Rect(tabs.x() + tabs.width() - 28f, tabs.centerY() - 12f, 24f, 24f);
            if (ui.iconButton("tabOverflow", Icon.CHEVRON_DOWN, more, "Open tabs", ui.popupOpen("tabOverflowMenu"))) {
                List<Menu.Item> items = new ArrayList<>();
                for (CenterTab t : allTabs) {
                    items.add(new Menu.Command(t.icon(), t.label(), t.select()).checkedWhen(t::active));
                }
                Menu.open(ui, "tabOverflowMenu", more.x(), tabs.y() + tabs.height(), () -> items);
            }
        }
        ui.hline(tabs.x(), tabs.y() + tabs.height() - 1f, tabs.width(), Theme.BORDER);
        Rect body = new Rect(center.x(), center.y() + tabs.height(), center.width(), center.height() - tabs.height());
        if (centerTab == SCENE_TAB) {
            viewport.gui(ui, body);
        } else if (centerTab == GRAPH_TAB) {
            connections.draw(ui, body);
        } else if (centerTab == SHADER_TAB) {
            shaderPanel.draw(ui, body);
        } else if (centerTab == GEOMETRY_TAB) {
            geometryPanel.draw(ui, body);
        } else if (centerTab == SPRITE_TAB) {
            spritePanel.draw(ui, body);
        } else if (centerTab == RIG_TAB) {
            rigPanel.draw(ui, body);
        } else if (centerTab == PRESET_TAB) {
            presetPanel.draw(ui, body);
        } else if (centerTab == DEBUG_TAB) {
            debugPanel.draw(ui, body);
        } else if (centerTab instanceof CodeDocument code) {
            codeEditor.draw(ui, body, code);
        }
    }

    /** A tab; returns the x after it. */
    private float tab(String id, String label, Icon icon, float x, Rect bar, boolean active, boolean closable,
                      Runnable select, Runnable close) {
        float w = ui.width(label) + 40f + (closable ? 18f : 0f);
        Rect r = new Rect(x, bar.y() + 3f, w, bar.height() - 3f);
        Rect closeRect = closable ? new Rect(r.x() + r.width() - 22f, r.centerY() - 8f, 16f, 16f) : null;
        boolean closeHover = closeRect != null && ui.hover(closeRect);
        boolean hover = ui.hover(r);
        if (active) {
            ui.fill(r, Theme.PANEL);
            ui.gui.rect(r.x() + 7f, r.y() + r.height() - 3f, r.width() - 14f, 2f, Theme.ACCENT);
        } else if (hover) {
            ui.gui.rounded(new Rect(r.x(), r.y(), r.width(), r.height() + 4f), 4f, Theme.HOVER.withAlpha(0.6f));
        }
        icon.drawInRow(ui, r.x() + 9f, r, active ? Theme.TEXT_BRIGHT : Theme.MENU_ICON);
        ui.textIn(label, r, r.x() + 30f, active ? Theme.TEXT_BRIGHT : Theme.TEXT_MUTED);
        if (closable) {
            if (ui.iconButton(id + ":close", Icon.CLOSE, closeRect, null, false, Theme.TEXT_MUTED)) {
                close.run();
                return x + w + 2f;
            }
            if (hover && ui.input.isMousePressed(MouseButton.MIDDLE)) {
                close.run();
                return x + w + 2f;
            }
        }
        if (ui.pressed(r) && !closeHover) {
            select.run();
        }
        return x + w + 2f;
    }

    private void drawBottom() {
        ui.fill(bottom, Theme.PANEL);
        Rect tabs = new Rect(bottom.x(), bottom.y(), bottom.width(), Theme.TAB_HEIGHT);
        ui.fill(tabs, Theme.PANEL_HEADER);
        float x = tabs.x() + 5f;
        float side = Theme.CONTROL_SIZE;
        int visibleTrays = Tray.values().length - (fieldGuide == null ? 1 : 0);
        float labelWidth = 0;
        for (Tray tray : Tray.values()) {
            if (tray != Tray.GUIDE || fieldGuide != null) labelWidth += ui.width(tray.title) + 42f;
        }
        float tabSpace = tabs.width() - side - 12f;
        boolean compact = tabSpace < labelWidth;
        boolean activeLabelFits = (visibleTrays - 1) * (side + 3f) + ui.width(prefs.tray.title) + 42f <= tabSpace;
        for (Tray tray : Tray.values()) {
            if (tray == Tray.GUIDE && fieldGuide == null) continue;
            boolean active = prefs.bottomVisible && prefs.tray == tray;
            String id = "tray:" + tray.name();
            if (compact && !(active && activeLabelFits)) {
                Rect r = new Rect(x, tabs.centerY() - side * 0.5f, side, side);
                if (ui.iconButton(id, tray.icon, r, tray.title, active)) selectTray(tray);
                x += side + 3f;
            } else {
                x = tab(id, tray.title, tray.icon, x, tabs, active, false, () -> selectTray(tray), null);
            }
        }
        Rect collapse = new Rect(tabs.x() + tabs.width() - side - 4f, tabs.centerY() - side * 0.5f, side, side);
        if (collapse.x() >= x && ui.iconButton("toggleTray", prefs.bottomVisible ? Icon.TRAY_DOWN : Icon.TRAY_UP,
                collapse, prefs.bottomVisible ? "Collapse tray" : "Expand tray", false)) {
            prefs.bottomVisible = !prefs.bottomVisible;
        }
        ui.hline(tabs.x(), tabs.y(), tabs.width(), Theme.BORDER);
        ui.hline(tabs.x(), tabs.y() + tabs.height() - 1f, tabs.width(), Theme.BORDER);
        if (!prefs.bottomVisible || bottom.height() <= tabs.height()) return;
        Rect body = new Rect(bottom.x(), bottom.y() + tabs.height(), bottom.width(), bottom.height() - tabs.height());
        switch (prefs.tray) {
            case PROJECT -> assets.draw(ui, body);
            case CONSOLE -> consolePanel.draw(ui, body);
            case TERMINAL -> terminalTray.draw(ui, body);
            case GUIDE -> {
                if (ui.pressed(body)) setFocus(Focus.GUIDE);
                fieldGuide.draw(ui, body, playing, this::inspectLesson);
            }
            case PROBLEMS -> consolePanel.drawProblems(ui, body);
            case PERFORMANCE -> {
                if (ui.pressed(body)) setFocus(Focus.PERFORMANCE);
                performance.draw(ui, body);
            }
        }
    }

    private void openTray(Tray tray) {
        prefs.tray = tray;
        prefs.bottomVisible = true;
    }

    private void selectTray(Tray tray) {
        openTray(tray);
        setFocus(switch (tray) {
            case PROJECT -> Focus.PROJECT;
            case CONSOLE, PROBLEMS -> Focus.CONSOLE;
            case PERFORMANCE -> Focus.PERFORMANCE;
            case TERMINAL -> Focus.TERMINAL;
            case GUIDE -> Focus.GUIDE;
        });
    }

    private Menu.Command trayCommand(Tray tray) {
        return new Menu.Command(tray.icon, tray.title, () -> {
            prefs.bottomVisible = !(prefs.bottomVisible && prefs.tray == tray);
            prefs.tray = tray;
        }).checkedWhen(() -> prefs.bottomVisible && prefs.tray == tray);
    }

    void showConsole() {
        openTray(Tray.CONSOLE);
    }

    private void drawStatusBar() {
        ui.fill(statusBar, playing ? Theme.PLAYING_TINT : Theme.MENU_BAR);
        ui.hline(0f, statusBar.y(), statusBar.width(), Theme.BORDER);
        float end = statusBar.width() - 4f;
        String fps = performance.rateLabel();
        end = statusAction("statusFrames", Icon.PERFORMANCE, fps, end, Theme.MENU_ICON, Tray.PERFORMANCE);
        int errors = console.errors();
        int warnings = console.warnings();
        end = statusAction("statusErrors", Icon.ERROR, Integer.toString(errors), end,
                errors > 0 ? Theme.ERROR : playing ? Theme.TEXT : Theme.TEXT_MUTED, Tray.PROBLEMS);
        end = statusAction("statusWarnings", Icon.WARNING, Integer.toString(warnings), end,
                warnings > 0 ? Theme.WARNING : playing ? Theme.TEXT : Theme.TEXT_MUTED, Tray.PROBLEMS);
        ui.vline(end, statusBar.y() + 5f, statusBar.height() - 10f, Theme.DIVIDER);
        String state = compiling || buildRunner.running() ? "Building" : gameRunner.running() ? "Game running"
                : playing ? (paused ? "Paused" : "Playing") : "Ready";
        boolean recent = status != null && ui.time() - statusTime < 8.0;
        String message = recent ? status : state;
        if (!recent && doc != null && !doc.selection.isEmpty()) {
            message += "   |   " + doc.selection.size() + (doc.selection.size() == 1 ? " selected" : " selected");
        }
        Rect feedback = new Rect(5f, statusBar.y(), Math.max(0f, end - 10f), statusBar.height());
        Color dotColor = recent && statusError ? Theme.WARNING : Theme.SUCCESS;
        Color textColor = recent && statusError ? Theme.WARNING : playing ? Theme.TEXT_BRIGHT : Theme.TEXT_MUTED;
        Icon.CIRCLE.drawInRow(ui, feedback.x(), feedback, Theme.SMALL_ICON_SIZE, dotColor);
        ui.textIn(ui.fit(message, Math.max(0f, feedback.width() - 22f), Theme.SMALL_SCALE), feedback,
                feedback.x() + 17f, Theme.SMALL_SCALE, textColor);
        if (ui.clicked("statusBar", feedback)) showConsole();
    }

    private float statusAction(String id, Icon icon, String label, float end, Color color, Tray tray) {
        float width = ui.width(label, Theme.SMALL_SCALE) + Theme.SMALL_ICON_SIZE + 20f;
        Rect r = new Rect(end - width, statusBar.y() + 1f, width, statusBar.height() - 1f);
        if (ui.hover(r)) ui.fill(r, Theme.HOVER);
        icon.drawInRow(ui, r.x() + 7f, r, Theme.SMALL_ICON_SIZE, color);
        ui.textIn(label, r, r.x() + 11f + Theme.SMALL_ICON_SIZE, Theme.SMALL_SCALE,
                playing ? Theme.TEXT_BRIGHT : Theme.TEXT_MUTED);
        ui.tooltip(id, r, "Open " + tray.title);
        if (ui.clicked(id, r)) selectTray(tray);
        return r.x();
    }

    // --- Menus and shortcuts --------------------------------------------------------------------------------------

    private void buildMenus() {
        List<Menu.Item> fileMenu = List.of(
                command(Icon.SCENE, "New Scene...", Key.N, true, false, () -> newSceneDialog(scenesFolder())),
                command(Icon.FOLDER_OPEN, "Open Scene...", Key.O, true, false, this::openSceneDialog),
                Menu.SEPARATOR,
                command(Icon.SAVE, "Save", Key.S, true, false, this::saveActive).whileTyping(),
                command(Icon.SAVE, "Save Scene As...", Key.S, true, true, this::saveSceneAs),
                new Menu.Command(Icon.SAVE, "Save All", this::saveAll),
                Menu.SEPARATOR,
                new Menu.Command(Icon.FOLDER, "New Project...", () -> openProjectDialog(true)),
                new Menu.Command(Icon.FOLDER_OPEN, "Open Project...", () -> openProjectDialog(false)),
                new Menu.Command(Icon.PANELS, "Project Hub", this::openHub),
                Menu.SEPARATOR,
                command(Icon.LOG_OUT, "Exit", Key.Q, true, false, this::requestQuit));
        List<Menu.Item> editMenu = List.of(
                command(Icon.UNDO, "Undo", Key.Z, true, false, this::undo).enabledWhen(this::canUndo),
                command(Icon.REDO, "Redo", Key.Y, true, false, this::redo).enabledWhen(this::canRedo),
                Menu.SEPARATOR,
                command(Icon.CUT, "Cut", Key.X, true, false, this::cut),
                command(Icon.COPY, "Copy", Key.C, true, false, this::copy),
                command(Icon.PASTE, "Paste", Key.V, true, false, this::paste),
                command(Icon.COPY, "Duplicate", Key.D, true, false, this::duplicate),
                command(Icon.TRASH, "Delete", Key.DELETE, false, false, this::deleteSelection),
                Menu.SEPARATOR,
                command(Icon.CHECK, "Select All", Key.A, true, false, this::selectAll),
                command(Icon.PENCIL, "Rename", Key.F2, false, false, this::renameSelection),
                command(Icon.FRAME, "Frame Selected", Key.F, false, false, this::frameSelected),
                Menu.SEPARATOR,
                command(Icon.PAN, "Hand Tool", Key.H, false, false, this::activateHand)
                        .checkedWhen(this::handMode).enabledWhen(() -> centerTab == SCENE_TAB && !playing && !ui.input.isMouseDown(MouseButton.LEFT)),
                command(Icon.MOVE, "Move Tool", Key.W, false, false, () -> setTool(TransformGizmo.Mode.MOVE)),
                command(Icon.ROTATE, "Rotate Tool", Key.E, false, false, () -> setTool(TransformGizmo.Mode.ROTATE)),
                command(Icon.SCALE, "Scale Tool", Key.R, false, false, () -> setTool(TransformGizmo.Mode.SCALE)),
                command(Icon.GLOBAL, "Toggle Local/World Axes", Key.X, false, false, this::toggleSpace));
        List<Menu.Item> createMenu = createMenuItems();
        List<Menu.Item> assetsMenu = List.of(
                new Menu.Command(Icon.SCRIPT, "New Script...", () -> newScriptDialog("NewScript", null)),
                new Menu.Command(Icon.SCENE, "New Scene...", () -> newSceneDialog(scenesFolder())),
                new Menu.Command(Icon.FOLDER, "New Folder...", () -> newFolderDialog(assets.current())),
                Menu.SEPARATOR,
                new Menu.Command(Icon.FOLDER_OPEN, "Show Project in File Manager", () -> revealInFileManager(project.directory())),
                command(Icon.REFRESH, "Refresh", Key.R, true, false, assets::refresh));
        List<Menu.Item> viewMenu = List.of(
                new Menu.Command(Icon.EYE, "Scene", () -> centerTab = SCENE_TAB).checkedWhen(() -> centerTab == SCENE_TAB),
                new Menu.Command(Icon.GRAPH, "Connections", () -> centerTab = GRAPH_TAB).checkedWhen(() -> centerTab == GRAPH_TAB),
                Menu.SEPARATOR,
                new Menu.Command(Icon.HIERARCHY, "Hierarchy", () -> prefs.hierarchyVisible = !prefs.hierarchyVisible)
                        .checkedWhen(() -> prefs.hierarchyVisible),
                new Menu.Command(Icon.GEAR, "Inspector", () -> prefs.inspectorVisible = !prefs.inspectorVisible)
                        .checkedWhen(() -> prefs.inspectorVisible),
                trayCommand(Tray.PROJECT), trayCommand(Tray.CONSOLE), trayCommand(Tray.PROBLEMS), trayCommand(Tray.PERFORMANCE), trayCommand(Tray.TERMINAL),
                Menu.SEPARATOR,
                new Menu.Command(Icon.SHAPE, "3D View", () -> viewport.twoD = false).checkedWhen(() -> !viewport.twoD),
                new Menu.Command(Icon.IMAGE, "2D View", () -> viewport.twoD = true).checkedWhen(() -> viewport.twoD),
                new Menu.Command(Icon.PATH, "Navigation Overlay", () -> viewport.navigation.visible = !viewport.navigation.visible)
                        .checkedWhen(() -> viewport.navigation.visible).enabledWhen(this::scene3D),
                new Menu.Command(Icon.GRID, "Grid", () -> viewport.showGrid = !viewport.showGrid).checkedWhen(() -> viewport.showGrid),
                new Menu.Command(Icon.MOVE, "Gizmos", () -> viewport.showGizmos = !viewport.showGizmos).checkedWhen(() -> viewport.showGizmos),
                Menu.SEPARATOR,
                new Menu.Command(Icon.PANELS, "Reset Layout", this::resetLayout),
                new Menu.Command(Icon.FULLSCREEN, "Fullscreen  (F11)", () -> {
                    engine().settings().setFullscreen(!engine().window().isFullscreen());
                    engine().applySettings();
                }).checkedWhen(() -> engine().window().isFullscreen()));
        List<Menu.Item> toolsMenu = List.of(
                new Menu.Command(Icon.PANELS, "Game UI Canvas...", () -> dialog(new GameCanvasDialog(doc, project.name(), assetsRoot())))
                        .enabledWhen(() -> doc != null && !playing),
                new Menu.Command(Icon.AUDIO, "Audio Mixer...", () -> {
                    try {
                        dialog(new AudioMixerDialog(this));
                    } catch (IOException e) {
                        status("Could not open audio mixer: " + e.getMessage(), true);
                    }
                }),
                new Menu.Command(Icon.GEAR, "Input Actions...", () -> InputActionsDialog.open(this)).enabledWhen(() -> !playing),
                new Menu.Command(Icon.PATH, "Bake Navigation", this::bakeNavigation)
                        .enabledWhen(() -> scene3D() && !playing),
                new Menu.Command(Icon.PATH, "Path Tool", () -> startTool(pathTool)).checkedWhen(pathTool::drawing),
                new Menu.Command(Icon.SHADER, "Shader Tool", this::openShaderTool).checkedWhen(this::shaderToolOpen),
                new Menu.Command(Icon.GEOMETRY, "Geometry Nodes Tool", this::openGeometryTool).checkedWhen(this::geometryToolOpen),
                new Menu.Command(Icon.TREE, "Tree Tool", () -> startTool(treeTool)).checkedWhen(treeTool::drawing),
                new Menu.Command(Icon.TERRAIN, "Terrain Tool  (3D scenes)", () -> startTool(terrainTool)).checkedWhen(terrainTool::drawing)
                        .enabledWhen(this::scene3D),
                Menu.SEPARATOR,
                new Menu.Command(Icon.TREE, "Preset Maker  (trees, foliage)", this::openPresetMaker).checkedWhen(() -> centerTab == PRESET_TAB),
                new Menu.Command(Icon.TERRAIN, "Place Tool  (presets on a map)", () -> startPlaceTool(null)).checkedWhen(placeTool::drawing)
                        .enabledWhen(this::scene3D),
                Menu.SEPARATOR,
                new Menu.Command(Icon.TILEMAP, "Tile Map Tool  (2D scenes)", () -> startTool(tileMapTool)).checkedWhen(tileMapTool::drawing)
                        .enabledWhen(this::scene2D),
                new Menu.Command(Icon.PENCIL, "Sprite Editor", this::openSpriteEditor).checkedWhen(() -> centerTab == SPRITE_TAB),
                new Menu.Command(Icon.SPRITE, "Rig Tool  (2.5D, Live2D-style)", this::openRigTool).checkedWhen(() -> centerTab == RIG_TAB),
                Menu.SEPARATOR,
                new Menu.Command(Icon.STOP, "Stop Drawing  (Esc)", this::finishTools).enabledWhen(() -> drawingTool() != null));
        List<Menu.Item> buildMenu = List.of(
                command(Icon.HAMMER, "Compile Scripts", Key.B, true, false, () -> compileScripts(null)).whileTyping(),
                Menu.SEPARATOR,
                command(Icon.PLAY, "Play", Key.P, true, false, this::togglePlay).checkedWhen(() -> playing),
                command(Icon.PAUSE, "Pause", Key.P, true, true, this::togglePause).checkedWhen(() -> paused),
                new Menu.Command(Icon.STEP, "Step", this::step).enabledWhen(() -> playing),
                Menu.SEPARATOR,
                command(Icon.RUN, "Run Game", Key.F5, false, false, () -> runGame(null)),
                command(Icon.RUN, "Run This Scene", Key.F5, true, false, this::runThisScene).enabledWhen(() -> doc != null),
                command(Icon.STOP, "Stop Game", Key.F5, false, true, gameRunner::stop).enabledWhen(gameRunner::running),
                Menu.SEPARATOR,
                new Menu.Command(Icon.HAMMER, "Full Build (Maven)", this::mavenBuild),
                new Menu.Sub(Icon.PACKAGE, "Package for Players", () -> List.of(
                        new Menu.Command(Icon.CONSOLE, "Linux", () -> packageGame("linux")),
                        new Menu.Command(Icon.WINDOWS, "Windows", () -> packageGame("windows")),
                        new Menu.Command(Icon.PHONE, "Android", () -> packageGame("android")))));
        List<Menu.Item> debugMenu = List.of(
                command(Icon.DEBUG, "Run Game in Debug Mode", Key.F6, false, false, () -> runGameInDebugMode(null)),
                command(Icon.DEBUG, "Run This Scene in Debug Mode", Key.F6, true, false, this::runThisSceneInDebugMode)
                        .enabledWhen(() -> doc != null),
                command(Icon.STOP, "Stop Game", Key.F6, false, true, this::stopGame).enabledWhen(gameRunner::running),
                Menu.SEPARATOR,
                new Menu.Command(Icon.DEBUG, "Debug Panel", this::toggleDebugPanel).checkedWhen(() -> debugVisible && centerTab == DEBUG_TAB),
                new Menu.Command(Icon.PAUSE, "Freeze Readings", () -> debugPanel.setFrozen(!debugPanel.frozen()))
                        .checkedWhen(() -> debugPanel.frozen()).enabledWhen(() -> debugLink.readings() != null),
                new Menu.Command(Icon.SAVE, "Save Debug Report", this::saveDebugReport).enabledWhen(() -> debugPanel.readings() != null),
                Menu.SEPARATOR,
                new Menu.Command(Icon.SIGNAL, "Trace Every OpenGL Call", () -> debugTraceCalls = !debugTraceCalls)
                        .checkedWhen(() -> debugTraceCalls));
        List<Menu.Item> optionsMenu = List.of(
                new Menu.Sub(Icon.SCALE, "Interface Size", () -> {
                    List<Menu.Item> sizes = new ArrayList<>();
                    sizes.add(new Menu.Command(Icon.MONITOR, "Auto", () -> setUiScale(Float.NaN))
                            .checkedWhen(() -> Float.isNaN(prefs.uiScale)));
                    for (float size : new float[]{0.75f, 0.9f, 1f, 1.1f, 1.25f, 1.5f, 1.75f, 2f}) {
                        sizes.add(new Menu.Command(Icon.SCALE, Math.round(size * 100) + "%", () -> setUiScale(size))
                                .checkedWhen(() -> Math.abs(prefs.uiScale - size) < 0.01f));
                    }
                    return sizes;
                }),
                new Menu.Sub(Icon.SNAP, "Snap Steps", () -> {
                    List<Menu.Item> steps = new ArrayList<>();
                    for (float step : new float[]{0.1f, 0.25f, 0.5f, 1f, 2f}) {
                        steps.add(new Menu.Command(Icon.MOVE, "Move " + Ui.format(step, false) + " m", () -> prefs.moveSnap = step)
                                .checkedWhen(() -> prefs.moveSnap == step));
                    }
                    steps.add(Menu.SEPARATOR);
                    for (float step : new float[]{5f, 15f, 45f, 90f}) {
                        steps.add(new Menu.Command(Icon.ROTATE, "Rotate " + Ui.format(step, false) + " deg", () -> prefs.rotateSnap = step)
                                .checkedWhen(() -> prefs.rotateSnap == step));
                    }
                    steps.add(Menu.SEPARATOR);
                    for (float step : new float[]{0.05f, 0.1f, 0.25f}) {
                        steps.add(new Menu.Command(Icon.SCALE, "Scale " + Ui.format(step, false), () -> prefs.scaleSnap = step)
                                .checkedWhen(() -> prefs.scaleSnap == step));
                    }
                    return steps;
                }),
                new Menu.Command(Icon.SNAP, "Snap While Dragging", () -> prefs.snap = !prefs.snap).checkedWhen(() -> prefs.snap),
                new Menu.Command(Icon.LOCAL, "Gizmo in Local Axes", this::toggleSpace).checkedWhen(() -> prefs.localSpace),
                Menu.SEPARATOR,
                new Menu.Command(Icon.HAMMER, "Compile Scripts on Save", () -> prefs.compileOnSave = !prefs.compileOnSave)
                        .checkedWhen(() -> prefs.compileOnSave),
                new Menu.Command(Icon.CONSOLE, "Show Console on Errors", () -> prefs.consoleOnErrors = !prefs.consoleOnErrors)
                        .checkedWhen(() -> prefs.consoleOnErrors),
                new Menu.Command(Icon.SIGNAL, "Show Frame Rate  (F3)", () -> engine().settings().setShowFps(!engine().settings().showFps()))
                        .checkedWhen(() -> engine().settings().showFps()),
                new Menu.Command(Icon.REFRESH, "Vertical Sync", () -> {
                    engine().settings().setVsync(!engine().settings().vsync());
                    engine().applySettings();
                }).checkedWhen(() -> engine().settings().vsync()));
        List<Menu.Item> helpMenu = List.of(
                command(Icon.KEYBOARD, "Keyboard Shortcuts", Key.F1, false, false, this::showShortcuts),
                new Menu.Command(Icon.SCRIPT, "Writing Scripts", this::showScriptingHelp),
                new Menu.Command(Icon.TEXT, "Engine README", () -> openCode(engineRoot.resolve("README.md"), 1)),
                Menu.SEPARATOR,
                new Menu.Command(Icon.REFRESH, "Check for Updates...", this::checkForUpdatesNow),
                new Menu.Command(Icon.TEXT, "License & Terms", () -> showTermsDialog(null)),
                new Menu.Command(Icon.INFO, "About Ryu3D", this::showAbout));
        if (fieldGuide != null) {
            helpMenu = new ArrayList<>(helpMenu);
            helpMenu.addFirst(new Menu.Command(Icon.BOOK, "Project Field Guide", this::showFieldGuide));
        }
        topMenus = List.of(
                new TopMenu("File", Icon.FILE, fileMenu),
                new TopMenu("Edit", Icon.PENCIL, editMenu),
                new TopMenu("Create", Icon.PLUS, createMenu),
                new TopMenu("Assets", Icon.FOLDER, assetsMenu),
                new TopMenu("View", Icon.EYE, viewMenu),
                new TopMenu("Tools", Icon.TOOLS, toolsMenu),
                new TopMenu("Build", Icon.HAMMER, buildMenu),
                new TopMenu("Debug", Icon.DEBUG, debugMenu),
                new TopMenu("Options", Icon.GEAR, optionsMenu),
                new TopMenu("Help", Icon.INFO, helpMenu));
        allMenus = new TopMenu("Menus", Icon.LIST, topMenus.stream()
                .<Menu.Item>map(menu -> new Menu.Sub(menu.icon(), menu.title(), menu::items)).toList());
        shortcuts.clear();
        for (TopMenu menu : topMenus) {
            for (Menu.Command command : Menu.commands(menu.items())) {
                if (command.key >= 0) {
                    shortcuts.add(command);
                }
            }
        }
    }

    private static Menu.Command command(Icon icon, String label, int key, boolean ctrl, boolean shift, Runnable run) {
        return new Menu.Command(icon, label, key, ctrl, shift, run);
    }

    List<Menu.Item> createMenuItems() {
        return List.of(
                command(Icon.ENTITY, "Empty", Key.N, true, true, () -> create("Entity", null)),
                new Menu.Command(Icon.ENTITY, "Empty Child", () -> create("Entity", doc == null ? null : doc.primary()))
                        .enabledWhen(() -> doc != null && doc.primary() != null),
                Menu.SEPARATOR,
                new Menu.Command(Icon.PATH, "NPC Patrol", this::createPatrol).enabledWhen(() -> scene3D() && !playing),
                new Menu.Command(Icon.ENTITY, "Third-Person Player", this::placeStarterPlayer)
                        .enabledWhen(() -> scene3D() && !playing),
                new Menu.Sub(Icon.SHAPE, "3D Object", () -> List.of(
                        new Menu.Command(Icon.SHAPE, "Cube", () -> createShape(Shape3D.Kind.CUBE)),
                        new Menu.Command(Icon.SPHERE, "Sphere", () -> createShape(Shape3D.Kind.SPHERE)),
                        new Menu.Command(Icon.CYLINDER, "Cylinder", () -> createShape(Shape3D.Kind.CYLINDER)),
                        new Menu.Command(Icon.CAPSULE, "Capsule", () -> createShape(Shape3D.Kind.CAPSULE)),
                        new Menu.Command(Icon.CONE, "Cone", () -> createShape(Shape3D.Kind.CONE)),
                        new Menu.Command(Icon.PLANE, "Plane", () -> createShape(Shape3D.Kind.PLANE)),
                        Menu.SEPARATOR,
                        new Menu.Command(Icon.MODEL, "Model from File...", this::createModelFromFile))),
                new Menu.Sub(Icon.IMAGE, "2D Object", () -> List.of(
                        new Menu.Command(Icon.SPRITE, "Sprite", () -> createSprite(null)),
                        new Menu.Command(Icon.IMAGE, "Sprite from Image...", this::createSpriteFromFile))),
                Menu.SEPARATOR,
                new Menu.Command(Icon.CAMERA, "Camera 3D", () -> {
                    Entity camera = create("Camera", null);
                    if (camera != null) {
                        doc.addComponent(camera, new CameraView3D());
                    }
                }),
                new Menu.Command(Icon.CAMERA, "Camera 2D", () -> {
                    Entity camera = create("Camera", null);
                    if (camera != null) {
                        doc.addComponent(camera, new CameraView2D());
                    }
                }));
    }

    private NavigationSurface navigationSurface() {
        Entity selected = doc.primary();
        if (selected != null) {
            NavigationSurface surface = selected.get(NavigationSurface.class);
            if (surface != null) return surface;
            NavigationAgent agent = selected.get(NavigationAgent.class);
            if (agent != null && agent.surface != null) return agent.surface;
        }
        var surfaces = doc.scene.components(NavigationSurface.class);
        if (!surfaces.isEmpty()) return surfaces.getFirst();
        Entity area = doc.createEntity("Navigation Surface", null);
        area.transform().position.set(viewport.spawnPoint());
        return doc.addComponent(area, new NavigationSurface());
    }

    private void bakeNavigation() {
        NavigationSurface surface = navigationSurface();
        try {
            surface.bake();
            doc.changed();
            doc.select(surface.entity());
            selectionChanged();
            viewport.navigation.visible = true;
            centerTab = SCENE_TAB;
            status("Baked navigation for " + surface.entity().name(), false);
        } catch (IllegalArgumentException e) {
            status("Could not bake navigation: " + e.getMessage(), true);
        }
    }

    private void createPatrol() {
        NavigationSurface surface = navigationSurface();
        if (surface.mesh() == null) {
            try {
                surface.bake();
                doc.changed();
            } catch (IllegalArgumentException e) {
                status("Could not bake navigation: " + e.getMessage(), true);
                return;
            }
        }
        viewport.navigation.visible = true;
        centerTab = SCENE_TAB;
        var mesh = surface.mesh();
        Vector3f pivot = viewport.spawnPoint();
        int first = nearestWalkable(mesh, pivot.x - 3, pivot.z);
        int last = mesh.nearestReachableNeighbor(first, pivot.x + 3, pivot.z);
        if (first < 0 || last < 0) {
            doc.select(surface.entity());
            selectionChanged();
            status("The patrol needs connected walkable cells. Check ground and obstacles, then bake again.", true);
            return;
        }
        Entity route = doc.createEntity("Patrol Route", null);
        doc.createEntity("Point A", route).transform().position.set(mesh.center(first));
        doc.createEntity("Point B", route).transform().position.set(mesh.center(last));
        Entity npc = doc.createEntity("Patrol NPC", null);
        npc.transform().position.set(mesh.center(first));
        NavigationAgent agent = doc.addComponent(npc, new NavigationAgent());
        agent.surface = surface;
        agent.patrolRoute = route;
        Entity body = doc.createEntity("Body", npc);
        body.transform().position.y = .8f;
        doc.addComponent(body, new Shape3D(Shape3D.Kind.CAPSULE, .6f, 1.6f, .6f, Color.rgb(0x82B7AB)));
        doc.select(npc);
        selectionChanged();
        status("Created NPC patrol. Move the route points in the Scene view.", false);
    }

    private static int nearestWalkable(BakedNavMesh mesh, float x, float z) {
        int best = -1;
        float distance = Float.POSITIVE_INFINITY;
        for (int i = 0; i < mesh.size(); i++) {
            if (mesh.cell(i) != BakedNavMesh.Cell.WALKABLE) continue;
            float dx = mesh.x(i) - x, dz = mesh.z(i) - z;
            float d = dx * dx + dz * dz;
            if (d < distance) {
                distance = d;
                best = i;
            }
        }
        return best;
    }

    private void placeStarterPlayer() {
        try {
            Path prefab = ProjectCreator.ensurePlayerPrefab(assetsRoot());
            Path bindings = assetsRoot().resolve(ProjectInputActions.FILE);
            if (!Files.exists(bindings)) {
                ProjectInputActions.defaults().write(bindings);
                engine().reloadProjectInputActions();
            }
            doc.placePrefab(prefab, viewport.spawnPoint(), true);
            assets.refresh();
            selectionChanged();
            centerTab = SCENE_TAB;
            status("Placed player with follow camera", false);
        } catch (IOException | RuntimeException e) {
            status("Could not place player: " + e.getMessage(), true);
        }
    }

    /** The right-click menu for selected entities, in the hierarchy and the viewport. */
    List<Menu.Item> entityContextItems() {
        if (doc != null && doc.mapPick() != null) {
            return mapItemContextItems();
        }
        boolean any = doc != null && !doc.selection.isEmpty();
        List<Menu.Item> items = new ArrayList<>();
        items.add(new Menu.Command(Icon.PENCIL, "Rename", this::renameSelection).enabledWhen(() -> any));
        items.add(new Menu.Command(AssetKind.PREFAB.icon(), "Save as Prefab...", this::savePrefabDialog)
                .enabledWhen(() -> doc != null && doc.selection.size() == 1 && !playing));
        items.add(new Menu.Command(Icon.COPY, "Duplicate", this::duplicate).enabledWhen(() -> any));
        items.add(new Menu.Command(Icon.COPY, "Copy", this::copyEntities).enabledWhen(() -> any));
        items.add(new Menu.Command(Icon.PASTE, "Paste", this::pasteEntities));
        items.add(new Menu.Command(Icon.TRASH, "Delete", this::deleteEntities).enabledWhen(() -> any));
        items.add(Menu.SEPARATOR);
        items.add(new Menu.Command(Icon.FRAME, "Frame", this::frameSelected).enabledWhen(() -> any));
        items.add(new Menu.Command(Icon.UNLINK, "Unparent", () -> {
            for (Entity entity : doc.selectedTops()) {
                doc.reparent(entity, null, Integer.MAX_VALUE);
            }
        }).enabledWhen(() -> any));
        items.add(Menu.SEPARATOR);
        items.add(new Menu.Sub(Icon.PLUS, "Create", this::createMenuItems));
        return items;
    }

    /** The right-click menu for an object or a tree picked on a map. */
    private List<Menu.Item> mapItemContextItems() {
        List<Menu.Item> items = new ArrayList<>();
        items.add(new Menu.Command(Icon.COPY, "Duplicate", this::duplicateMapItem));
        items.add(new Menu.Command(Icon.TRASH, "Delete", this::deleteMapItem));
        items.add(Menu.SEPARATOR);
        items.add(new Menu.Command(Icon.FRAME, "Frame", this::frameSelected));
        items.add(new Menu.Command(Icon.SCENE, "Select the Map", () -> {
            MapPick pick = doc.mapPick();
            if (pick != null) {
                doc.select(pick.entity(doc));
                selectionChanged();
            }
        }));
        return items;
    }

    /**
     * Puts a copy of what is picked on a map beside it, and picks the copy: to its side by its width and a little, so a row
     * of houses is made by duplicating again — or to its other side, its front or its back, if something already stands
     * there or a road or wall would hide it there.
     */
    void duplicateMapItem() {
        MapPick pick = doc == null ? null : doc.mapPick();
        if (pick == null) {
            return;
        }
        org.zeronura.nulzs.graphics3d.WorldMap3D shown = pick.shown(doc);
        Entity entity = pick.entity(doc);
        org.joml.Matrix4f world = new org.joml.Matrix4f();
        org.joml.Vector3f min = new org.joml.Vector3f();
        org.joml.Vector3f max = new org.joml.Vector3f();
        org.joml.Vector3f size = new org.joml.Vector3f(2f, 0f, 2f);
        if (pick.box(doc, world, min, max)) {
            org.joml.Vector3f scale = world.getScale(new org.joml.Vector3f());
            size.set((max.x - min.x) * scale.x, 0f, (max.z - min.z) * scale.z);
        }
        org.joml.Vector3f right = flat(world.transformDirection(new org.joml.Vector3f(1f, 0f, 0f)), 1f, 0f);
        org.joml.Vector3f forward = flat(world.transformDirection(new org.joml.Vector3f(0f, 0f, 1f)), 0f, 1f);
        // Beside it first, then a step further out on each side.
        org.joml.Vector3f[] offsets = new org.joml.Vector3f[8];
        for (int ring = 0; ring < 2; ring++) {
            float reach = ring + 1f;
            offsets[ring * 4] = new org.joml.Vector3f(right).mul((size.x + 0.5f) * reach);
            offsets[ring * 4 + 1] = new org.joml.Vector3f(right).mul(-(size.x + 0.5f) * reach);
            offsets[ring * 4 + 2] = new org.joml.Vector3f(forward).mul((size.z + 0.5f) * reach);
            offsets[ring * 4 + 3] = new org.joml.Vector3f(forward).mul(-(size.z + 0.5f) * reach);
        }
        float width = shown.map().worldWidth();
        float depth = shown.map().worldDepth();
        float room = 0.5f * Math.min(size.x, size.z);
        shown.beginEdit();
        Object copy;
        if (pick.tree) {
            org.zeronura.nulzs.worldmap.MapTree source = pick.tree(doc);
            org.zeronura.nulzs.worldmap.MapTree tree = source.copy();
            placeFirstSeen(offsets, source.x, source.z, width, depth, (x, z) -> !taken(shown.map(), x, z, room), (x, z) -> {
                tree.x = x;
                tree.z = z;
                return !shown.wouldHide(tree);
            });
            copy = shown.addTree(tree);
        } else {
            org.zeronura.nulzs.worldmap.MapObject source = pick.object(doc);
            org.zeronura.nulzs.worldmap.MapObject object = source.copy();
            // A copy is the editor's, not the spline's that laid what it was copied from.
            object.owner = 0;
            placeFirstSeen(offsets, source.x, source.z, width, depth, (x, z) -> !taken(shown.map(), x, z, room), (x, z) -> {
                object.x = x;
                object.z = z;
                return !shown.wouldHide(object);
            });
            copy = shown.addObject(object);
        }
        String name = pick.name(doc);
        doc.pickOnMap(entity, copy);
        doc.changed();
        status("Duplicated " + name + " on " + entity.name(), false);
    }

    /** Whether an object or a tree on a map stands within {@code room} of a point. */
    private static boolean taken(org.zeronura.nulzs.worldmap.WorldMap map, float x, float z, float room) {
        if (org.zeronura.nulzs.worldmap.Brushes.nearestObject(map, x, z, room) != null) {
            return true;
        }
        for (org.zeronura.nulzs.worldmap.MapTree tree : map.trees()) {
            float dx = tree.x - x;
            float dz = tree.z - z;
            if (dx * dx + dz * dz <= room * room) {
                return true;
            }
        }
        return false;
    }

    /**
     * Puts a copy at the first offset from a point that is {@code free} and where it is {@code seen} (which also moves
     * it there); failing that, at the first that is free; failing that, at the first.
     */
    private static void placeFirstSeen(org.joml.Vector3f[] offsets, float x, float z, float width, float depth,
                                       java.util.function.BiPredicate<Float, Float> free,
                                       java.util.function.BiPredicate<Float, Float> seen) {
        org.joml.Vector3f firstFree = null;
        for (org.joml.Vector3f offset : offsets) {
            float px = Math.clamp(x + offset.x, 0f, width);
            float pz = Math.clamp(z + offset.z, 0f, depth);
            if (!free.test(px, pz)) {
                continue;
            }
            if (seen.test(px, pz)) {
                return;
            }
            if (firstFree == null) {
                firstFree = offset;
            }
        }
        org.joml.Vector3f fallback = firstFree != null ? firstFree : offsets[0];
        seen.test(Math.clamp(x + fallback.x, 0f, width), Math.clamp(z + fallback.z, 0f, depth));
    }

    /** A direction laid flat on the ground and made a unit long, or the fallback if it points straight up or down. */
    private static org.joml.Vector3f flat(org.joml.Vector3f direction, float fallbackX, float fallbackZ) {
        direction.y = 0f;
        return direction.lengthSquared() < 1e-6f ? direction.set(fallbackX, 0f, fallbackZ) : direction.normalize();
    }

    /** Takes what is picked on a map off it, and selects the map. */
    void deleteMapItem() {
        MapPick pick = doc == null ? null : doc.mapPick();
        if (pick == null) {
            return;
        }
        org.zeronura.nulzs.graphics3d.WorldMap3D shown = pick.shown(doc);
        Entity entity = pick.entity(doc);
        String name = pick.name(doc);
        shown.beginEdit();
        boolean removed = pick.tree ? shown.removeTree(pick.tree(doc)) : shown.removeObject(pick.object(doc));
        doc.select(entity);
        if (removed) {
            doc.changed();
            status("Deleted " + name + " from " + entity.name() + " - Ctrl+Z brings it back", false);
        }
    }

    private void shortcuts() {
        boolean typing = ui.typing();
        for (Menu.Command command : shortcuts) {
            if (!ui.input.isKeyPressed(command.key) || ui.input.ctrlDown() != command.ctrl
                    || ui.input.shiftDown() != command.shift || ui.input.altDown()) {
                continue;
            }
            if (typing && !command.whileTyping) {
                continue;
            }
            if (!command.ctrl && !plainKeysAllowed(command.key)) {
                continue;
            }
            if (command.enabled.getAsBoolean()) {
                command.run.run();
                return;
            }
        }
        if (ui.input.ctrlDown() && ui.input.shiftDown() && ui.input.isKeyPressed(Key.Z) && !typing) {
            redo();
        }
    }

    /** Whether a shortcut that is a plain key — W, Delete, F — is meant for the part of the editor with the focus. */
    private boolean plainKeysAllowed(int key) {
        if (key >= Key.F1 && key <= Key.F12 && key != Key.F2) {
            return true;
        }
        if (viewport.flying()) {
            return false;
        }
        return focus == Focus.VIEWPORT || focus == Focus.HIERARCHY || focus == Focus.GRAPH
                || (focus == Focus.INSPECTOR && key != Key.DELETE);
    }

    private void setTool(TransformGizmo.Mode mode) {
        pointerMode = PointerMode.TRANSFORM;
        tool = mode;
    }

    private void toggleSpace() {
        prefs.localSpace = !prefs.localSpace;
    }

    private CodeDocument activeCode() {
        return centerTab instanceof CodeDocument code && focus == Focus.CODE ? code : null;
    }

    private boolean shaderFocused() {
        return centerTab == SHADER_TAB && focus == Focus.SHADER;
    }

    private boolean geometryFocused() {
        return centerTab == GEOMETRY_TAB && focus == Focus.GEOMETRY;
    }

    private boolean spriteFocused() {
        return centerTab == SPRITE_TAB && focus == Focus.SPRITE;
    }

    private boolean rigFocused() {
        return centerTab == RIG_TAB && focus == Focus.RIG;
    }

    private boolean presetsFocused() {
        return centerTab == PRESET_TAB && focus == Focus.PRESETS;
    }

    private boolean canUndo() {
        if (shaderFocused() || geometryFocused() || spriteFocused() || presetsFocused()) {
            return true;
        }
        CodeDocument code = activeCode();
        return code != null || (doc != null && doc.canUndo());
    }

    private boolean canRedo() {
        if (shaderFocused() || geometryFocused() || spriteFocused() || presetsFocused()) {
            return true;
        }
        CodeDocument code = activeCode();
        return code != null || (doc != null && doc.canRedo());
    }

    private void undo() {
        if (shaderFocused()) {
            shaderPanel.undo();
            return;
        }
        if (geometryFocused()) {
            geometryPanel.undo();
            return;
        }
        if (spriteFocused()) {
            spritePanel.undo();
            return;
        }
        if (rigFocused()) {
            rigPanel.undo();
            return;
        }
        if (presetsFocused()) {
            presetPanel.undo();
            return;
        }
        CodeDocument code = activeCode();
        if (code != null) {
            code.undo();
        } else if (doc != null && !playing) {
            doc.undo();
        }
    }

    private void redo() {
        if (shaderFocused()) {
            shaderPanel.redo();
            return;
        }
        if (geometryFocused()) {
            geometryPanel.redo();
            return;
        }
        if (spriteFocused()) {
            spritePanel.redo();
            return;
        }
        if (rigFocused()) {
            rigPanel.redo();
            return;
        }
        if (presetsFocused()) {
            presetPanel.redo();
            return;
        }
        CodeDocument code = activeCode();
        if (code != null) {
            code.redo();
        } else if (doc != null && !playing) {
            doc.redo();
        }
    }

    private void cut() {
        CodeDocument code = activeCode();
        if (code != null) {
            codeEditor.cut(ui, code);
        } else if (doc != null && doc.mapPick() != null) {
            status("Objects and trees on a map can't be cut and pasted yet: Duplicate (Ctrl+D) and Delete them", true);
        } else if (focus == Focus.HIERARCHY || focus == Focus.VIEWPORT) {
            copyEntities();
            deleteEntities();
        }
    }

    private void copy() {
        CodeDocument code = activeCode();
        if (code != null) {
            codeEditor.copy(ui, code);
        } else if (focus == Focus.HIERARCHY || focus == Focus.VIEWPORT || focus == Focus.GRAPH) {
            copyEntities();
        }
    }

    private void paste() {
        CodeDocument code = activeCode();
        if (code != null) {
            codeEditor.paste(ui, code);
        } else if (focus == Focus.HIERARCHY || focus == Focus.VIEWPORT || focus == Focus.GRAPH) {
            pasteEntities();
        }
    }

    private void duplicate() {
        if (shaderFocused()) {
            shaderPanel.duplicateSelected();
            return;
        }
        if (geometryFocused()) {
            geometryPanel.duplicateSelected();
            return;
        }
        CodeDocument code = activeCode();
        if (code != null) {
            codeEditor.duplicateLine(code);
        } else if (doc != null && doc.mapPick() != null) {
            duplicateMapItem();
        } else if (doc != null && !doc.selection.isEmpty()) {
            List<Entity> copies = doc.duplicate(doc.selection);
            status("Duplicated " + (copies.size() == 1 ? copies.getFirst().name() : copies.size() + " entities"), false);
        }
    }

    private void deleteSelection() {
        if (focus == Focus.CODE || focus == Focus.SHADER || focus == Focus.GEOMETRY || focus == Focus.SPRITE
                || focus == Focus.PRESETS) {
            return;
        }
        deleteEntities();
    }

    private void selectAll() {
        CodeDocument code = activeCode();
        if (code != null) {
            code.selectAll();
        } else if (doc != null && (focus == Focus.HIERARCHY || focus == Focus.VIEWPORT)) {
            doc.selection.clear();
            doc.selection.addAll(doc.entitiesInOrder());
            selectionChanged();
        }
    }

    private void copyEntities() {
        if (doc != null && doc.mapPick() != null) {
            status("Objects and trees on a map can't be copied yet: Duplicate them (Ctrl+D)", true);
            return;
        }
        if (doc != null && !doc.selection.isEmpty()) {
            ui.input.setClipboard(doc.copy(doc.selection));
            status("Copied " + doc.selection.size() + (doc.selection.size() == 1 ? " entity" : " entities"), false);
        }
    }

    private void pasteEntities() {
        if (doc == null) {
            return;
        }
        Entity parent = doc.primary() == null ? null : doc.primary().parent();
        List<Entity> made = doc.paste(ui.input.clipboard(), parent);
        if (!made.isEmpty()) {
            selectionChanged();
            status("Pasted " + made.size() + (made.size() == 1 ? " entity" : " entities"), false);
        }
    }

    private void deleteEntities() {
        if (doc != null && doc.mapPick() != null) {
            deleteMapItem();
            return;
        }
        if (doc != null && !doc.selection.isEmpty()) {
            int count = doc.selection.size();
            doc.delete(doc.selectedTops());
            status("Deleted " + count + (count == 1 ? " entity" : " entities") + " - Ctrl+Z brings them back", false);
        }
    }

    private void renameSelection() {
        if (doc != null && doc.primary() != null && doc.mapPick() == null) {
            prefs.hierarchyVisible = true;
            hierarchy.rename(doc.primary());
        }
    }

    private void frameSelected() {
        centerTab = SCENE_TAB;
        viewport.frameSelection();
    }

    private void resetLayout() {
        prefs.hierarchyHeight = 220f;
        prefs.rightWidth = 360f;
        prefs.bottomHeight = 220f;
        prefs.tray = Tray.PROJECT;
        prefs.hierarchyVisible = true;
        prefs.inspectorVisible = true;
        prefs.bottomVisible = true;
        prefs.save();
    }

    private void setUiScale(float scale) {
        prefs.uiScale = scale;
        prefs.save();
    }

    // --- Tools --------------------------------------------------------------------------------------------------

    boolean shaderToolOpen() {
        return centerTab == SHADER_TAB;
    }

    /** Shows the Shader Tool, on the material it had, or a new one. */
    void openShaderTool() {
        finishTools();
        shaderVisible = true;
        centerTab = SHADER_TAB;
        focus = Focus.SHADER;
    }

    /** Shows the Preset Maker: the window trees and foliage are made and kept as presets in. */
    void openPresetMaker() {
        finishTools();
        presetVisible = true;
        centerTab = PRESET_TAB;
        focus = Focus.PRESETS;
    }

    /** Shows the Preset Maker on a preset's file. */
    void openPresetFile(Path file) {
        openPresetMaker();
        presetPanel.openFile(file);
    }

    /** Shows the Preset Maker on a preset, by name. */
    void openPreset(String name) {
        openPresetMaker();
        presetPanel.open(name);
    }

    /** Starts the Place Tool in the Scene view, with only {@code preset} chosen when one is named. */
    void startPlaceTool(String preset) {
        if (!scene3D()) {
            status("The Place Tool works in 3D scenes, on a map", true);
            return;
        }
        centerTab = SCENE_TAB;
        focus = Focus.VIEWPORT;
        if (preset != null) {
            placeTool.choose(preset);
        }
        startTool(placeTool);
    }

    void startPlaceTool() {
        startPlaceTool(null);
    }

    boolean geometryToolOpen() {
        return centerTab == GEOMETRY_TAB;
    }

    /** Shows the Geometry Nodes Tool, on the tree it had, or a new one. */
    void openGeometryTool() {
        finishTools();
        geometryVisible = true;
        centerTab = GEOMETRY_TAB;
        focus = Focus.GEOMETRY;
    }

    void openGeometryFile(Path file) {
        confirmGeometrySaved(() -> {
            if (geometryPanel.open(file)) {
                openGeometryTool();
                status("Opened the geometry nodes " + file.getFileName(), false);
            }
        });
    }

    /** Edits the tree an entity's geometry nodes run, or starts a new one for it (put on it once it is saved). */
    void editGeometryOf(org.zeronura.nulzs.graphics3d.GeometryNodes3D geometry) {
        String chosen = geometry.nodes == null ? "" : geometry.nodes.trim();
        Path file = chosen.isEmpty() ? null : assetsRoot().resolve(chosen);
        if (file != null && Files.isRegularFile(file)) {
            if (geometryPanel.file != null && geometryPanel.file.equals(file.toAbsolutePath().normalize())) {
                openGeometryTool();
            } else {
                openGeometryFile(file);
            }
            return;
        }
        confirmGeometrySaved(() -> {
            geometryPanel.newTree(geometry.entity() == null ? "Geometry" : geometry.entity().name() + " Geometry");
            openGeometryTool();
            status("A new tree: Save it, then Add to Selected puts it on the selected entities", false);
        });
    }

    /** A tree was saved: the open scene's geometry nodes run theirs again. */
    void geometryChanged() {
        if (doc == null) {
            return;
        }
        for (Entity entity : doc.entitiesInOrder()) {
            org.zeronura.nulzs.graphics3d.GeometryNodes3D geometry = entity.get(org.zeronura.nulzs.graphics3d.GeometryNodes3D.class);
            if (geometry != null) {
                geometry.rerun();
            }
        }
    }

    /** Asks about an unsaved geometry tree before {@code then} replaces it. */
    void confirmGeometrySaved(Runnable then) {
        if (!geometryPanel.dirty()) {
            then.run();
            return;
        }
        dialog(Dialog.question("Unsaved Geometry Nodes", "Save the changes to the tree " + geometryPanel.graph.materialName + "?",
                List.of("Cancel", "Don't Save", "Save"), 2, i -> {
                    if (i == 1) {
                        then.run();
                    } else if (i == 2) {
                        geometryPanel.save(then);
                    }
                }));
    }

    void openGeometryDialog() {
        List<Path> found = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(assetsRoot())) {
            walk.filter(p -> AssetKind.of(p) == AssetKind.GEOMETRY).sorted().forEach(found::add);
        } catch (IOException ignored) {
            // none found
        }
        if (found.isEmpty()) {
            dialog(Dialog.question("Open Geometry Nodes", "This project has no geometry node trees yet: make one and Save it.",
                    List.of("Close"), 0, i -> {
                    }));
            return;
        }
        dialog(new Dialog("Open Geometry Nodes", 560f, Math.min(560f, 150f + found.size() * 28f)) {
            @Override
            void body(Ui ui, Rect content) {
                Rect list = new Rect(content.x(), content.y(), content.width(), content.height() - 42f);
                float height = found.size() * 28f;
                float scroll = ui.beginScroll("openGeometryList", list, height);
                for (int i = 0; i < found.size(); i++) {
                    Path tree = found.get(i);
                    Rect row = new Rect(list.x(), list.y() + i * 28f - scroll, list.width(), 26f);
                    if (ui.hover(row)) {
                        ui.gui.rounded(row, 4f, Theme.ACCENT_DIM);
                    }
                    Icon.GEOMETRY.drawInRow(ui, row.x() + 8f, row, AssetKind.GEOMETRY.tint());
                    ui.textIn(tree.getFileName().toString().replace(".nodes.json", ""), row, row.x() + 32f, Theme.TEXT_BRIGHT);
                    ui.textRight(assetPath(tree), row, row.x() + row.width() - 10f, Theme.SMALL_SCALE, Theme.TEXT_MUTED);
                    if (ui.clicked("openGeometry:" + i, row)) {
                        close();
                        openGeometryFile(tree);
                    }
                }
                ui.endScroll("openGeometryList", list, height);
                if (buttons(ui, content, List.of("Cancel"), -1) == 0) {
                    close();
                }
            }
        });
    }

    void openShaderFile(Path file) {
        confirmShaderSaved(() -> {
            if (shaderPanel.open(file)) {
                openShaderTool();
                status("Opened the material " + file.getFileName(), false);
            }
        });
    }

    /**
     * Edits a model's or shape's own shader — or one part's of a model (null for the whole) — in the Shader Tool, giving
     * it one from how it looks if it has none.
     */
    void editOwnShader(Component component, String part) {
        if (doc == null || !(component instanceof WearsMaterial wearer) || component.entity() == null) {
            return;
        }
        Entity entity = component.entity();
        if (shaderPanel.isOwnOf(entity, wearer, part)) {
            openShaderTool();
            return;
        }
        SceneDocument editing = doc;
        confirmShaderSaved(() -> {
            shaderPanel.openOwn(editing, entity, wearer, part);
            openShaderTool();
        });
    }

    /** Edits what a model or shape (or a part) wears: its own shader, made if need be, or the saved one, shared. */
    void editMaterialOf(Component component, String part) {
        if (!(component instanceof WearsMaterial wearer)) {
            return;
        }
        String chosen = ShaderPanel.choiceOf(wearer, part);
        String value = chosen == null ? "" : chosen.trim();
        if (value.isEmpty() || WearsMaterial.OWN.equals(value)) {
            editOwnShader(component, part);
            return;
        }
        Path file = assetsRoot().resolve(value);
        if (Files.isRegularFile(file)) {
            if (shaderPanel.file != null && shaderPanel.file.equals(file.toAbsolutePath().normalize())) {
                openShaderTool();
            } else {
                openShaderFile(file);
            }
        } else {
            status("There's no shader at " + value, true);
        }
    }

    /** Keeps an own shader under a name, to put on anything; what had it then wears the saved one. */
    void saveOwnShader(Component component, String part) {
        if (doc == null || !(component instanceof WearsMaterial wearer) || component.entity() == null) {
            return;
        }
        Entity entity = component.entity();
        if (shaderPanel.isOwnOf(entity, wearer, part)) {
            openShaderTool();
            shaderPanel.saveAs(null);
            return;
        }
        SceneDocument editing = doc;
        confirmShaderSaved(() -> {
            shaderPanel.openOwn(editing, entity, wearer, part);
            openShaderTool();
            shaderPanel.saveAs(null);
        });
    }

    /** Shows the Rig Tool, on the rig it had (or asking for one). */
    void openRigTool() {
        finishTools();
        rigVisible = true;
        centerTab = RIG_TAB;
        focus = Focus.RIG;
    }

    /** Opens a .rig.json, or a layered .psd (rigging it if it has no rig yet), in the Rig Tool. */
    void openRigFile(Path file) {
        Path rigFile = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".psd")
                ? org.zeronura.nulzs.rig2d.RigFiles.rigFile(file) : file;
        if (rigPanel.file != null && rigPanel.file.equals(rigFile.toAbsolutePath().normalize())) {
            openRigTool();
            return;
        }
        confirmRigSaved(() -> {
            if (rigPanel.open(file)) {
                openRigTool();
                status("Opened " + file.getFileName() + " in the Rig Tool", false);
            }
        });
    }

    /** Asks about an unsaved rig before {@code then} replaces it. */
    void confirmRigSaved(Runnable then) {
        if (!rigPanel.dirty()) {
            then.run();
            return;
        }
        dialog(Dialog.question("Unsaved Rig", "Save the changes to " + rigPanel.name() + "?",
                List.of("Cancel", "Don't Save", "Save"), 2, i -> {
                    if (i == 1) {
                        then.run();
                    } else if (i == 2) {
                        rigPanel.save(then);
                    }
                }));
    }

    /** Shows the Sprite Editor, on the picture it had, or a new one. */
    void openSpriteEditor() {
        finishTools();
        spriteVisible = true;
        centerTab = SPRITE_TAB;
        focus = Focus.SPRITE;
    }

    void openSpriteFile(Path file) {
        if (spritePanel.file != null && spritePanel.file.equals(file.toAbsolutePath().normalize())) {
            openSpriteEditor();
            return;
        }
        confirmSpriteSaved(() -> {
            if (spritePanel.open(file)) {
                openSpriteEditor();
                status("Opened " + file.getFileName() + " in the Sprite Editor", false);
            }
        });
    }

    /** Asks about an unsaved sprite before {@code then} replaces it. */
    void confirmSpriteSaved(Runnable then) {
        if (!spritePanel.dirty()) {
            then.run();
            return;
        }
        dialog(Dialog.question("Unsaved Sprite", "Save the changes to " + spritePanel.name() + "?",
                List.of("Cancel", "Don't Save", "Save"), 2, i -> {
                    if (i == 1) {
                        then.run();
                    } else if (i == 2) {
                        spritePanel.save(then);
                    }
                }));
    }

    /** Whether the open scene is a 3D one (so the 3D tools make sense in it) or a 2D one. */
    private boolean scene3D() {
        return doc != null && doc.settings.mode == org.zeronura.nulzs.scene.SceneSettings.Mode.WORLD_3D;
    }

    private boolean scene2D() {
        return doc != null && doc.settings.mode == org.zeronura.nulzs.scene.SceneSettings.Mode.FLAT_2D;
    }

    /** Asks about an unsaved material before {@code then} replaces it. */
    void confirmShaderSaved(Runnable then) {
        if (!shaderPanel.dirty()) {
            then.run();
            return;
        }
        dialog(Dialog.question("Unsaved Material", "Save the changes to the material " + shaderPanel.graph.materialName + "?",
                List.of("Cancel", "Don't Save", "Save"), 2, i -> {
                    if (i == 1) {
                        then.run();
                    } else if (i == 2) {
                        shaderPanel.save(then);
                    }
                }));
    }

    void openMaterialDialog() {
        List<Path> found = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(assetsRoot())) {
            walk.filter(p -> AssetKind.of(p) == AssetKind.MATERIAL).sorted().forEach(found::add);
        } catch (IOException ignored) {
            // none found
        }
        if (found.isEmpty()) {
            dialog(Dialog.question("Open Material", "This project has no materials yet: make one and Save it.", List.of("Close"),
                    0, i -> {
                    }));
            return;
        }
        dialog(new Dialog("Open Material", 560f, Math.min(560f, 150f + found.size() * 28f)) {
            @Override
            void body(Ui ui, Rect content) {
                Rect list = new Rect(content.x(), content.y(), content.width(), content.height() - 42f);
                float height = found.size() * 28f;
                float scroll = ui.beginScroll("openMaterialList", list, height);
                for (int i = 0; i < found.size(); i++) {
                    Path material = found.get(i);
                    Rect row = new Rect(list.x(), list.y() + i * 28f - scroll, list.width(), 26f);
                    if (ui.hover(row)) {
                        ui.gui.rounded(row, 4f, Theme.ACCENT_DIM);
                    }
                    Icon.SHADER.drawInRow(ui, row.x() + 8f, row, AssetKind.MATERIAL.tint());
                    ui.textIn(material.getFileName().toString().replace(".nodes.json", ""), row, row.x() + 32f, Theme.TEXT_BRIGHT);
                    ui.textRight(assetPath(material), row, row.x() + row.width() - 10f, Theme.SMALL_SCALE, Theme.TEXT_MUTED);
                    if (ui.clicked("openMaterial:" + i, row)) {
                        close();
                        openShaderFile(material);
                    }
                }
                ui.endScroll("openMaterialList", list, height);
                if (buttons(ui, content, List.of("Cancel"), -1) == 0) {
                    close();
                }
            }
        });
    }

    List<SceneTool> sceneTools() {
        return sceneTools;
    }

    /** The tool drawing something new now, or null. */
    SceneTool drawingTool() {
        for (SceneTool tool : sceneTools) {
            if (tool.drawing()) {
                return tool;
            }
        }
        return null;
    }

    /** Starts a tool drawing, in the 3D Scene view, stopping any other. */
    void startTool(SceneTool tool) {
        if (doc == null) {
            return;
        }
        if (playing) {
            stopPlaying();
        }
        finishTools();
        centerTab = SCENE_TAB;
        if (pointerMode == PointerMode.HAND) {
            pointerMode = PointerMode.SELECT;
        }
        viewport.twoD = tool.twoD();
        focus = Focus.VIEWPORT;
        tool.start();
        status(tool.hint(), false);
    }

    private void toggleTool(SceneTool tool) {
        if (tool.drawing()) {
            tool.finish();
        } else {
            startTool(tool);
        }
    }

    void finishTools() {
        for (SceneTool tool : sceneTools) {
            tool.finish();
        }
    }

    /** Enter and Escape finish a tool's drawing, Backspace takes its last point back. Whether a key was used. */
    private boolean toolKeys() {
        SceneTool tool = drawingTool();
        if (tool == null || ui.typing() || (focus != Focus.VIEWPORT && focus != Focus.HIERARCHY)) {
            return false;
        }
        if (ui.input.isKeyPressed(Key.ENTER) || ui.input.isKeyPressed(Key.ESCAPE)) {
            ui.input.consumeKey(Key.ESCAPE);
            tool.finish();
            return true;
        }
        if (ui.input.isKeyTyped(Key.BACKSPACE)) {
            tool.back();
            return true;
        }
        return false;
    }

    // --- Creating -----------------------------------------------------------------------------------------------

    Entity create(String name, Entity parent) {
        if (doc == null) {
            return null;
        }
        Entity entity = doc.createEntity(name, parent);
        if (parent == null) {
            Vector3f at = viewport.spawnPoint();
            entity.transform().position.set(viewport.twoD ? new Vector3f(at.x, at.y, 0f) : snapped(at));
        }
        doc.select(entity);
        selectionChanged();
        centerTab = centerTab == GRAPH_TAB ? GRAPH_TAB : SCENE_TAB;
        return entity;
    }

    private Vector3f snapped(Vector3f at) {
        return new Vector3f(Math.round(at.x * 2f) / 2f, Math.max(0f, Math.round(at.y * 2f) / 2f), Math.round(at.z * 2f) / 2f);
    }

    private void createShape(Shape3D.Kind kind) {
        String name = ComponentFields.label(kind.name());
        Entity entity = create(name, null);
        if (entity == null) {
            return;
        }
        Shape3D shape = new Shape3D();
        shape.shape = kind;
        if (kind == Shape3D.Kind.PLANE) {
            shape.size.set(10f, 1f, 10f);
            entity.transform().position.y = 0f;
        } else {
            entity.transform().position.y = Math.max(entity.transform().position.y, 0.5f);
        }
        doc.addComponent(entity, shape);
        if (kind == Shape3D.Kind.CUBE) {
            doc.addComponent(entity, new BoxCollider3D());
        }
    }

    private void createSprite(String image) {
        Entity entity = create(image == null ? "Sprite" : stem(Path.of(image)), null);
        if (entity == null) {
            return;
        }
        Sprite2D sprite = new Sprite2D();
        if (image != null) {
            sprite.image = assetReference(image, AssetKind.IMAGE);
            sprite.nativeSize = true;
        } else {
            sprite.color = Color.rgb(0x4C8DF6);
        }
        doc.addComponent(entity, sprite);
        if (doc.settings.mode == SceneSettings.Mode.FLAT_2D || viewport.twoD) {
            viewport.twoD = true;
        }
    }

    private void createModelFromFile() {
        AssetPicker.open(ui, this, "createModel", ui.gui.width() * 0.5f - 200f, 120f, 400f,
                new String[]{"glb", "gltf", "fbx", "obj", "dae", "blend"},
                path -> {
                    if (!path.isEmpty()) {
                        dropAsset(assetsRoot().resolve(path), viewport.spawnPoint(), null);
                    }
                });
    }

    private void createSpriteFromFile() {
        AssetPicker.open(ui, this, "createSprite", ui.gui.width() * 0.5f - 200f, 120f, 400f,
                new String[]{"png", "jpg", "jpeg", "bmp", "tga"}, path -> {
                    if (!path.isEmpty()) {
                        createSprite(path);
                    }
                });
    }

    void refreshLinkedPrefabs() {
        if (doc == null || playing) return;
        for (String message : doc.refreshPrefabs(null)) status(message, true);
    }

    void updatePrefabMember(Entity member, boolean apply) {
        if (playing || member.prefabLink() == null) return;
        try {
            if (apply) assetUsages.invalidate();
            var issues = apply ? doc.applyPrefabOverrides(member) : doc.refreshPrefabs(member);
            if (!issues.isEmpty()) {
                for (String issue : issues) status(issue, true);
                return;
            }
            selectionChanged();
            status((apply ? "Applied overrides to " : "Restored defaults from ") + member.prefabLink().asset(), false);
        } catch (IOException | RuntimeException e) {
            status("Could not update prefab: " + e.getMessage(), true);
        }
    }

    private void savePrefabDialog() {
        Entity root = doc.primary();
        if (root == null) return;
        Path folder = assetsRoot().resolve("prefabs");
        dialog(Dialog.prompt("Save as Prefab", "Name, in " + displayPath(folder), root.name(), name -> {
            String problem = fileNameProblem(name);
            if (problem != null) return problem;
            return Files.exists(folder.resolve(name.trim() + ScenePrefab.EXTENSION)) ? "A prefab with this name exists" : null;
        }, name -> {
            Path file = folder.resolve(name.trim() + ScenePrefab.EXTENSION);
            try {
                doc.savePrefab(root, file);
                selectTray(Tray.PROJECT);
                assets.refresh();
                assets.reveal(file);
                selectAsset(file);
                status("Saved " + displayPath(file), false);
            } catch (IOException | RuntimeException e) {
                status("Could not save prefab: " + e.getMessage(), true);
            }
        }));
    }

    /** Puts a dropped file in the scene: a model or picture as a new entity, a script onto the entity it fell on. */
    void dropAsset(Path file, Vector3f at, Entity onto) {
        if (doc == null) {
            return;
        }
        AssetKind kind = AssetKind.of(file);
        String path = assetPath(file);
        switch (kind) {
            case SCENE -> openScene(file);
            case PREFAB -> {
                try {
                    doc.placePrefab(file, at);
                    selectionChanged();
                    centerTab = SCENE_TAB;
                    status("Placed " + doc.primary().name(), false);
                } catch (IOException | RuntimeException e) {
                    status("Could not place prefab: " + e.getMessage(), true);
                }
            }
            case SCRIPT -> {
                if (onto != null) {
                    addScript(onto, file);
                } else {
                    status("Drop a script onto an entity to add it", true);
                }
            }
            case AUDIO -> {
                if (path == null || !AssetKind.extension(file).equals("ogg")) {
                    status("Choose an Ogg Vorbis (.ogg) clip in the project assets.", true);
                    return;
                }
                Entity entity = onto;
                if (entity == null) {
                    entity = doc.createEntity(stem(file), null);
                    entity.transform().position.set(at);
                }
                AudioSource source = new AudioSource();
                source.clip = assetReference(path, kind);
                doc.addComponent(entity, source);
                doc.select(entity);
                selectionChanged();
                centerTab = SCENE_TAB;
                status("Added audio source to " + entity.name(), false);
            }
            case MODEL -> {
                if (path == null) {
                    status("Only files in the project's assets can go in the scene", true);
                    return;
                }
                Entity entity = doc.createEntity(stem(file), null);
                entity.transform().position.set(at);
                Model3D model = new Model3D(assetReference(path, AssetKind.MODEL));
                doc.addComponent(entity, model);
                doc.select(entity);
                selectionChanged();
                centerTab = SCENE_TAB;
                status("Placed " + file.getFileName(), false);
            }
            case IMAGE -> {
                if (path == null) {
                    status("Only files in the project's assets can go in the scene", true);
                    return;
                }
                String reference = assetReference(path, AssetKind.IMAGE);
                if (onto != null && onto.get(Sprite2D.class) != null) {
                    Sprite2D sprite = onto.get(Sprite2D.class);
                    sprite.image = reference;
                    sprite.color = Color.WHITE;
                    doc.changed();
                    status(onto.name() + " now shows " + file.getFileName(), false);
                    return;
                }
                Entity entity = doc.createEntity(stem(file), null);
                entity.transform().position.set(at.x, at.y, viewport.twoD ? 0f : at.z);
                Sprite2D sprite = new Sprite2D(reference, 100f, 100f);
                sprite.nativeSize = true;
                doc.addComponent(entity, sprite);
                doc.select(entity);
                selectionChanged();
                centerTab = SCENE_TAB;
            }
            case MATERIAL -> {
                List<WearsMaterial> wearers = onto == null ? List.of() : ShaderPanel.wearers(onto);
                if (path == null || wearers.isEmpty()) {
                    status("Drop a shader onto a model or shape to put it on", true);
                    return;
                }
                for (WearsMaterial wearer : wearers) {
                    wearer.setMaterial(path);
                }
                doc.changed();
                status(onto.name() + " wears " + ShaderPanel.shaderName(file), false);
            }
            default -> status("There's nothing to place for a " + kind.label().toLowerCase(Locale.ROOT) + " yet", true);
        }
    }

    void previewSound(String clip, float volume, AudioMixer.Group group) {
        if (clip == null || clip.isBlank()) {
            status("Choose a clip to preview.", false);
            return;
        }
        try {
            var sound = engine().assets().sound(clip.trim(), group != AudioMixer.Group.SFX);
            if (sound == null) {
                status("No audio output device available.", true);
                return;
            }
            engine().audio().playRelative(sound, Math.clamp(volume, 0f, 1f), 1f, group);
        } catch (java.io.UncheckedIOException | IllegalArgumentException e) {
            status("Could not preview clip: " + e.getMessage(), true);
        }
    }

    private static String stem(Path file) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    void addComponent(Entity entity, Class<?> type) {
        if (doc == null) {
            return;
        }
        try {
            Component component = ComponentFields.create(type);
            doc.addComponent(entity, component);
            status("Added " + type.getSimpleName() + " to " + entity.name(), false);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Throwable cause = e instanceof java.lang.reflect.InvocationTargetException ite ? ite.getCause() : e;
            scriptFailed("making " + type.getSimpleName(), cause);
        }
    }

    /** Adds the component a script file holds, compiling it first if it isn't yet. */
    void addScript(Entity entity, Path file) {
        String className = catalog.sourceRoot().relativize(file.toAbsolutePath().normalize()).toString()
                .replace('\\', '/').replaceAll("\\.java$", "").replace('/', '.');
        Runnable add = () -> {
            Class<?> type = catalog.find(className);
            if (type == null) {
                status(className + " isn't compiled - check the Console", true);
            } else if (!ComponentFields.isCreatable(type)) {
                status(type.getSimpleName() + " isn't a component an entity can have (it needs to extend Component and be public)", true);
            } else if (!entity.isDestroyed()) {
                addComponent(entity, type);
            }
        };
        if (catalog.find(className) == null || !ScriptCompiler.stale(file.getParent(), catalog.sourceRoot(), catalog.classes()).isEmpty()) {
            compileScripts(add);
        } else {
            add.run();
        }
    }

    void moveComponent(Entity entity, int index, int direction) {
        editEntityJson(entity, saved -> {
            @SuppressWarnings("unchecked")
            List<Object> components = (List<Object>) saved.get("components");
            int other = index + direction;
            if (other >= 0 && other < components.size()) {
                java.util.Collections.swap(components, index, other);
            }
        });
    }

    void resetComponent(Entity entity, int index) {
        editEntityJson(entity, saved -> {
            @SuppressWarnings("unchecked")
            List<Object> components = (List<Object>) saved.get("components");
            if (index < components.size() && components.get(index) instanceof Map<?, ?> component) {
                @SuppressWarnings("unchecked")
                Map<String, Object> map = (Map<String, Object>) component;
                map.put("fields", new java.util.LinkedHashMap<>());
            }
        });
    }

    /** Changes an entity by changing it as saved and building the scene again: for edits a live entity can't take. */
    private void editEntityJson(Entity entity, java.util.function.Consumer<Map<String, Object>> change) {
        String id = doc.idOf(entity);
        Map<String, Object> json = doc.toJson();
        for (Map<String, Object> saved : Json.objects(json, "entities")) {
            if (id.equals(saved.get("id"))) {
                change.accept(saved);
            }
        }
        doc.build(json);
        doc.changed();
        Entity again = doc.byId.get(id);
        doc.select(again);
    }

    // --- Scenes -------------------------------------------------------------------------------------------------

    void revealAssetUsage(AssetUsages.Use use, Path asset, AssetKind kind) {
        java.util.function.Predicate<Entity> matches = kind == AssetKind.PREFAB
                ? e -> PrefabUsages.matches(e, engine().assets(), asset) && e.prefabLink().root() != use.detached()
                : e -> AssetUsages.usesAsset(e, asset, engine().assets(), kind);
        Runnable select = () -> {
            Entity entity = doc.byId.get(use.id());
            if (use.id().isEmpty()) {
                // Older hand-authored scenes can omit IDs. Select only an unambiguous match.
                var candidates = doc.scene.entities().stream().filter(e -> e.name().equals(use.name())
                        && matches.test(e)).limit(2).toList();
                entity = candidates.size() == 1 ? candidates.getFirst() : null;
            }
            if (!matches.test(entity)) {
                status("Could not identify this entity. Refresh the Project panel to update usages.", true);
                return;
            }
            doc.select(entity);
            selectionChanged();
            centerTab = SCENE_TAB;
            setFocus(Focus.HIERARCHY);
        };
        if (java.util.Objects.equals(use.scene(), AssetUsages.normalize(doc.file))) {
            select.run();
        } else {
            openScene(use.scene(), select);
        }
    }

    private void showFieldGuide() {
        selectTray(Tray.GUIDE);
    }

    private void inspectLesson(FieldGuide.Lesson lesson) {
        Runnable select = () -> {
            Entity entity = doc.byId.get(lesson.entity());
            if (entity == null) {
                status("This exercise's object was removed from the scene.", true);
                return;
            }
            prefs.hierarchyVisible = true;
            prefs.inspectorVisible = true;
            centerTab = SCENE_TAB;
            doc.select(entity);
            selectionChanged();
            frameSelected();
            setFocus(Focus.HIERARCHY);
        };
        Path file = assetsRoot().resolve(lesson.scene());
        if (AssetUsages.normalize(file).equals(AssetUsages.normalize(doc.file))) select.run();
        else openScene(file, select);
    }

    void openScene(Path file) {
        openScene(file, () -> {});
    }

    private void openScene(Path file, Runnable afterOpen) {
        confirmUnsavedScene(() -> {
            stopPlaying();
            try {
                Map<String, Object> json = SceneFile.read(file);
                replaceDocument(new SceneDocument(engine(), catalog, file, json));
                prefs.setLastScene(project.name(), engineRoot.relativize(file.toAbsolutePath().normalize()).toString());
                prefs.save();
                centerTab = SCENE_TAB;
                status("Opened " + displayPath(file), false);
                afterOpen.run();
            } catch (IOException | RuntimeException e) {
                status("Could not open " + file.getFileName() + ": " + e.getMessage(), true);
            }
        });
    }

    private void openSceneDialog() {
        List<Path> scenes = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(assetsRoot())) {
            walk.filter(p -> p.toString().endsWith(SceneFile.EXTENSION)).sorted().forEach(scenes::add);
        } catch (IOException ignored) {
            // none found
        }
        if (scenes.isEmpty()) {
            dialog(Dialog.question("Open Scene", "This project has no scenes yet.", List.of("Close", "New Scene..."), 1, i -> {
                if (i == 1) {
                    newSceneDialog(scenesFolder());
                }
            }));
            return;
        }
        dialog(new Dialog("Open Scene", 560f, Math.min(560f, 150f + scenes.size() * 28f)) {
            @Override
            void body(Ui ui, Rect content) {
                Rect list = new Rect(content.x(), content.y(), content.width(), content.height() - 42f);
                float height = scenes.size() * 28f;
                float scroll = ui.beginScroll("openSceneList", list, height);
                for (int i = 0; i < scenes.size(); i++) {
                    Path scene = scenes.get(i);
                    Rect row = new Rect(list.x(), list.y() + i * 28f - scroll, list.width(), 26f);
                    boolean current = doc != null && scene.equals(doc.file);
                    if (ui.hover(row) || current) {
                        ui.gui.rounded(row, 4f, ui.hover(row) ? Theme.ACCENT_DIM : Theme.SECTION);
                    }
                    Icon.SCENE.drawInRow(ui, row.x() + 8f, row, AssetKind.SCENE.tint());
                    ui.textIn(stem(scene), row, row.x() + 32f, Theme.TEXT_BRIGHT);
                    ui.textRight(assetPath(scene), row, row.x() + row.width() - 10f, Theme.SMALL_SCALE, Theme.TEXT_MUTED);
                    if (ui.clicked("openScene:" + i, row)) {
                        close();
                        openScene(scene);
                    }
                }
                ui.endScroll("openSceneList", list, height);
                if (buttons(ui, content, List.of("Cancel"), -1) == 0) {
                    close();
                }
            }
        });
    }

    void newSceneDialog(Path folder) {
        dialog(new Dialog("New Scene", 500f, 250f) {
            private String name = "Level";
            private boolean twoD = doc != null && doc.settings.mode == SceneSettings.Mode.FLAT_2D;
            private boolean focused;

            @Override
            void body(Ui ui, Rect content) {
                if (!focused) {
                    ui.focus("newSceneName");
                    focused = true;
                }
                ui.text("Name", content.x(), content.y(), Theme.TEXT_MUTED);
                Rect field = new Rect(content.x(), content.y() + 22f, content.width(), 28f);
                boolean wasEditing = ui.editing("newSceneName");
                name = ui.liveField("newSceneName", field, name, null);
                ui.text("Kind", content.x(), content.y() + 64f, Theme.TEXT_MUTED);
                if (ui.flatButton("newScene3D", "3D world", new Rect(content.x(), content.y() + 86f, 110f, 26f), !twoD)) {
                    twoD = false;
                }
                if (ui.flatButton("newScene2D", "2D", new Rect(content.x() + 116f, content.y() + 86f, 110f, 26f), twoD)) {
                    twoD = true;
                }
                String problem = fileNameProblem(name);
                Path file = folder.resolve(name.trim() + SceneFile.EXTENSION);
                if (problem == null && Files.exists(file)) {
                    problem = "A scene with that name is already there";
                }
                if (problem != null) {
                    ui.text(problem, content.x(), content.y() + 122f, Theme.SMALL_SCALE, Theme.ERROR);
                }
                boolean enter = wasEditing && !ui.editing("newSceneName") && ui.input.isKeyPressed(Key.ENTER);
                int pressed = buttons(ui, content, List.of("Cancel", "Create"), 1);
                if (pressed == 0) {
                    close();
                } else if ((pressed == 1 || enter) && problem == null) {
                    close();
                    createScene(file, twoD);
                }
            }
        });
    }

    private void createScene(Path file, boolean twoD) {
        confirmUnsavedScene(() -> {
            stopPlaying();
            replaceDocument(new SceneDocument(engine(), catalog, null, SceneDocument.emptyScene(twoD)));
            fillNewScene(twoD);
            try {
                doc.save(file);
                prefs.setLastScene(project.name(), engineRoot.relativize(file.toAbsolutePath().normalize()).toString());
                prefs.save();
                assets.refresh();
                status("Made " + displayPath(file), false);
            } catch (IOException e) {
                status("Could not save " + file.getFileName() + ": " + e.getMessage(), true);
            }
        });
    }

    /** What a new scene starts with: a camera, and for 3D a floor and a cube to see the light on. */
    private void fillNewScene(boolean twoD) {
        if (twoD) {
            Entity camera = doc.createEntity("Main Camera", null);
            doc.addComponent(camera, new CameraView2D());
            Entity sprite = doc.createEntity("Sprite", null);
            Sprite2D square = new Sprite2D();
            square.color = Color.rgb(0x4C8DF6);
            doc.addComponent(sprite, square);
            viewport.twoD = true;
        } else {
            Entity camera = doc.createEntity("Main Camera", null);
            camera.transform().position.set(0f, 2.5f, 8f);
            camera.transform().rotation.set(new Quaternionf().rotationX((float) Math.toRadians(-12)));
            doc.addComponent(camera, new CameraView3D());
            Entity ground = doc.createEntity("Ground", null);
            Shape3D floor = new Shape3D(Shape3D.Kind.PLANE, 20f, 1f, 20f, Color.rgb(0x7D8590));
            doc.addComponent(ground, floor);
            Entity cube = doc.createEntity("Cube", null);
            cube.transform().position.set(0f, 0.5f, 0f);
            doc.addComponent(cube, new Shape3D(Shape3D.Kind.CUBE, 1f, 1f, 1f, Color.rgb(0xD0D4DC)));
            doc.addComponent(cube, new BoxCollider3D());
            viewport.twoD = false;
        }
        doc.settle();
    }

    private void saveScene() {
        stopPlaying();
        if (doc == null) {
            return;
        }
        if (doc.file == null) {
            saveSceneAs();
            return;
        }
        rememberCamera();
        try {
            doc.save(doc.file);
            assets.refresh();
            status("Saved " + displayPath(doc.file), false);
        } catch (IOException e) {
            status("Could not save the scene: " + e.getMessage(), true);
        }
    }

    private void rememberCamera() {
        Map<String, Object> camera = new java.util.LinkedHashMap<>();
        camera.put("pivot", ComponentFields.vector(viewport.camera3D.pivot));
        camera.put("distance", ComponentFields.decimal(viewport.camera3D.distance));
        camera.put("yaw", ComponentFields.decimal(viewport.camera3D.yaw));
        camera.put("pitch", ComponentFields.decimal(viewport.camera3D.pitch));
        doc.editorData.put("camera", camera);
    }

    private void saveSceneAs() {
        saveSceneAs(() -> {});
    }

    private void saveSceneAs(Runnable afterSave) {
        stopPlaying();
        if (doc == null) {
            return;
        }
        String suggested = doc.file == null ? "Main" : doc.name();
        dialog(Dialog.prompt("Save Scene As", "Name, in " + displayPath(scenesFolder()), suggested, this::fileNameProblem,
                name -> {
                    Path file = scenesFolder().resolve(name.trim() + SceneFile.EXTENSION);
                    Runnable save = () -> {
                        rememberCamera();
                        try {
                            doc.save(file);
                            prefs.setLastScene(project.name(), engineRoot.relativize(file.toAbsolutePath().normalize()).toString());
                            prefs.save();
                            assets.refresh();
                            status("Saved " + displayPath(file), false);
                            afterSave.run();
                        } catch (IOException e) {
                            status("Could not save the scene: " + e.getMessage(), true);
                        }
                    };
                    if (Files.exists(file) && !file.equals(doc.file)) {
                        dialog(Dialog.question("Replace Scene", name + " already exists. Replace it?", List.of("Cancel", "Replace"),
                                1, i -> {
                                    if (i == 1) {
                                        save.run();
                                    }
                                }));
                    } else {
                        save.run();
                    }
                }));
    }

    private void saveActive() {
        if (centerTab == SHADER_TAB && focus == Focus.SHADER) {
            shaderPanel.save(null);
            return;
        }
        if (geometryFocused()) {
            geometryPanel.save(null);
            return;
        }
        if (spriteFocused()) {
            spritePanel.save(null);
            return;
        }
        if (rigFocused()) {
            rigPanel.save(null);
            return;
        }
        if (presetsFocused()) {
            presetPanel.save();
            return;
        }
        CodeDocument code = centerTab instanceof CodeDocument c ? c : null;
        if (code != null && focus == Focus.CODE) {
            saveCode(code);
        } else {
            saveScene();
        }
    }

    private void saveAll() {
        for (CodeDocument code : codeDocs) {
            if (code.dirty()) {
                saveCode(code);
            }
        }
        if (rigPanel.dirty() && rigPanel.file != null) {
            rigPanel.save(null);
        }
        if (spritePanel.dirty() && spritePanel.file != null) {
            spritePanel.save(null);
        }
        if (geometryPanel.dirty() && geometryPanel.file != null) {
            geometryPanel.save(null);
        }
        if (doc != null && doc.dirty()) {
            saveScene();
        }
    }

    /** Asks about unsaved changes to the scene before {@code then} throws it away. */
    private void confirmUnsavedScene(Runnable then) {
        stopPlaying();
        if (doc == null || !doc.dirty()) {
            then.run();
            return;
        }
        dialog(Dialog.question("Unsaved Changes", "Save the changes to " + doc.name() + " first?",
                List.of("Cancel", "Don't Save", "Save"), 2, i -> {
                    if (i == 1) {
                        then.run();
                    } else if (i == 2) {
                        if (doc.file == null) {
                            saveSceneAs(then);
                        } else {
                            saveScene();
                            if (!doc.dirty()) then.run();
                        }
                    }
                }));
    }

    /** Null if a name can be a file name here, otherwise why not. */
    String fileNameProblem(String name) {
        String trimmed = name.trim();
        if (trimmed.isEmpty()) {
            return "Give it a name";
        }
        if (!trimmed.matches("[A-Za-z0-9 _()\\-]+")) {
            return "Use letters, digits, spaces, - and _";
        }
        return null;
    }

    // --- Playing ------------------------------------------------------------------------------------------------

    private void togglePlay() {
        if (playing) {
            stopPlaying();
        } else {
            startPlaying();
        }
    }

    private void startPlaying() {
        if (doc == null) {
            return;
        }
        ui.commitEdit();
        finishTools();
        if (doc.scene.has3D()) doc.scene.world3D().clearParticles();
        playSnapshot = doc.recorded();
        playOrigin = doc;
        originalView2D = viewport.twoD;
        doc.recording = false;
        playing = true;
        paused = false;
        fixedAccumulator = 0f;
        centerTab = SCENE_TAB;
        // The game's camera starts where the editor's was, for a scene with no camera of its own.
        if (doc.scene.has3D()) {
            viewport.camera3D.applyTo(doc.scene.world3D().camera(), 16f / 9f);
        }
        doc.scene.camera2D().position.set(viewport.camera2D.position);
        doc.scene.camera2D().setZoom(viewport.camera2D.zoom());
        console.info("Playing " + doc.name());
    }

    private void stopPlaying() {
        if (!playing) {
            return;
        }
        playing = false;
        paused = false;
        ui.input.setCursorCaptured(false);
        engine().audio().stopEffects();
        if (doc != playOrigin) doc.dispose();
        doc = playOrigin;
        playOrigin = null;
        viewport.twoD = originalView2D;
        doc.recording = true;
        doc.restore(playSnapshot);
        playSnapshot = null;
        console.info("Stopped playing; the scene is as it was");
    }

    void changePlayScene(boolean restart, String target) throws IOException {
        Path file = restart ? doc.file : assetsRoot().resolve(target).normalize();
        boolean origin = java.util.Objects.equals(file == null ? null : file.toAbsolutePath().normalize(),
                playOrigin.file == null ? null : playOrigin.file.toAbsolutePath().normalize());
        Map<String, Object> json = origin ? Json.parseObject(playSnapshot) : SceneFile.read(file);
        SceneDocument next = new SceneDocument(engine(), catalog, file, json);
        next.recording = false;
        if (restart && next.scene.gameCanvas() != null) {
            next.scene.gameCanvas().show(GameCanvas.Page.HUD);
        }
        if (doc != playOrigin) doc.dispose();
        doc = next;
        viewport.twoD = next.settings.mode == SceneSettings.Mode.FLAT_2D;
        fixedAccumulator = 0;
        engine().audio().stopEffects();
    }

    private void togglePause() {
        if (!playing) {
            startPlaying();
        }
        paused = !paused;
    }

    private void step() {
        if (!playing) {
            startPlaying();
            paused = true;
        }
        stepOnce = true;
    }

    // --- Scripts ------------------------------------------------------------------------------------------------

    /**
     * Compiles the scripts changed since they were last compiled, then loads them afresh and rebuilds the scene with
     * them; {@code then} runs after a compile that worked.
     */
    void compileScripts(Runnable then) {
        if (compiling) {
            if (then != null) {
                mainThread.add(() -> compileScripts(then));
            }
            return;
        }
        for (CodeDocument code : codeDocs) {
            if (code.dirty() && code.extension.equals("java")) {
                saveCodeQuietly(code);
            }
        }
        if (playing) {
            stopPlaying();
        }
        compiling = true;
        List<Path> files = ScriptCompiler.stale(catalog.scriptsFolder(), catalog.sourceRoot(), catalog.classes());
        if (files.isEmpty()) {
            compiling = false;
            if (then != null) {
                then.run();
            } else {
                status("Scripts are up to date", false);
            }
            return;
        }
        console.info("Compiling " + files.size() + (files.size() == 1 ? " script..." : " scripts..."));
        String classpath = System.getProperty("java.class.path");
        Thread thread = new Thread(() -> {
            ScriptCompiler.Result result = ScriptCompiler.compile(files, catalog.sourceRoot(), catalog.classes(), classpath);
            mainThread.add(() -> finishCompile(result, then));
        }, "editor-compile");
        thread.setDaemon(true);
        thread.start();
    }

    private void finishCompile(ScriptCompiler.Result result, Runnable then) {
        compiling = false;
        for (CodeDocument code : codeDocs) {
            code.problems.clear();
            code.errorLines.clear();
        }
        int errors = 0;
        for (ScriptCompiler.Problem problem : result.problems()) {
            String where = problem.file() == null ? "" : displayPath(problem.file()) + ":" + problem.line() + ": ";
            console.add(problem.error() ? ConsoleLog.Level.ERROR : ConsoleLog.Level.WARNING, "Compiler",
                    where + problem.message().replace("\n", " "));
            if (problem.error()) {
                errors++;
            }
            for (CodeDocument code : codeDocs) {
                if (problem.file() != null && code.file.toAbsolutePath().normalize().equals(problem.file().toAbsolutePath().normalize())) {
                    code.problems.merge((int) problem.line() - 1, problem.message(), (a, b) -> a + "\n" + b);
                    if (problem.error()) {
                        code.errorLines.add((int) problem.line() - 1);
                    }
                }
            }
        }
        if (result.note() != null) {
            console.add(result.ok() ? ConsoleLog.Level.INFO : ConsoleLog.Level.ERROR, "Compiler", result.note());
        }
        if (!result.ok()) {
            status("Compile failed: " + errors + (errors == 1 ? " error" : " errors") + " - see the Console", true);
            if (prefs.consoleOnErrors) {
                showConsole();
            }
            return;
        }
        reloadScripts();
        status("Compiled " + result.files() + (result.files() == 1 ? " script" : " scripts") + " in " + result.millis() + " ms", false);
        if (then != null) {
            then.run();
        }
    }

    /** Loads the scripts afresh and builds the scene again with them, keeping its undo history. */
    private void reloadScripts() {
        String snapshot = doc == null ? null : Json.compact(doc.toJson());
        catalog.reload();
        if (doc != null) {
            try {
                doc.build(Json.parseObject(snapshot));
            } catch (RuntimeException | LinkageError e) {
                scriptFailed("while reloading the scene", e);
            }
        }
    }

    void newScriptDialog(String suggested, Entity addTo) {
        dialog(Dialog.prompt("New Script", "Class name, in " + displayPath(scriptsRoot().resolve("scripts")),
                suggested.isEmpty() ? "NewScript" : suggested, this::scriptNameProblem, name -> createScript(name.trim(), addTo)));
    }

    private String scriptNameProblem(String name) {
        String trimmed = name.trim();
        if (trimmed.isEmpty()) {
            return "Give it a name";
        }
        if (!SourceVersion.isIdentifier(trimmed) || SourceVersion.isKeyword(trimmed)) {
            return "A class name: letters and digits, starting with a letter";
        }
        if (!Character.isUpperCase(trimmed.charAt(0))) {
            return "Class names start with a capital letter";
        }
        if (Files.exists(scriptsRoot().resolve("scripts").resolve(trimmed + ".java"))) {
            return "There is already a script called " + trimmed;
        }
        return null;
    }

    private void createScript(String name, Entity addTo) {
        if (catalog.projectPackage().isEmpty()) {
            status("This project's game class has no package, so scripts have nowhere to go", true);
            return;
        }
        String packageName = catalog.projectPackage() + ".scripts";
        Path file = scriptsRoot().resolve("scripts").resolve(name + ".java");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, scriptTemplate(packageName, name), StandardCharsets.UTF_8);
        } catch (IOException e) {
            status("Could not write " + file.getFileName() + ": " + e.getMessage(), true);
            return;
        }
        assets.refresh();
        assets.reveal(file);
        openCode(file, 12);
        status("Made " + displayPath(file), false);
        compileScripts(addTo == null ? null : () -> {
            Class<?> type = catalog.find(packageName + "." + name);
            if (type != null && !addTo.isDestroyed()) {
                addComponent(addTo, type);
            }
        });
    }

    static String scriptTemplate(String packageName, String name) {
        return """
                package %1$s;

                import org.zeronura.nulzs.scene.Component;
                import org.zeronura.nulzs.scene.Signal;
                import org.zeronura.nulzs.scene.Tooltip;

                /**
                 * %2$s: add it to an entity with Add Component in the Inspector. Its public fields show up there to set, and
                 * are saved with the scene.
                 */
                public class %2$s extends Component {

                    @Tooltip("How fast the entity turns, in degrees a second")
                    public float spinSpeed = 45f;

                    /** Raised once when the scene starts playing: wire it to another entity's method in the Inspector. */
                    public final Signal started = new Signal();

                    @Override
                    protected void start() {
                        started.emit();
                    }

                    @Override
                    protected void update(float dt) {
                        transform().rotation.rotateY((float) Math.toRadians(spinSpeed) * dt);
                    }
                }
                """.formatted(packageName, name);
    }

    // --- Code files ---------------------------------------------------------------------------------------------

    void openCode(Path file, int line) {
        Path normal = file.toAbsolutePath().normalize();
        for (CodeDocument code : codeDocs) {
            if (code.file.equals(normal)) {
                centerTab = code;
                focus = Focus.CODE;
                codeEditor.goToLine(ui, code, line);
                return;
            }
        }
        try {
            CodeDocument code = new CodeDocument(normal);
            codeDocs.add(code);
            centerTab = code;
            focus = Focus.CODE;
            codeEditor.goToLine(ui, code, line);
        } catch (IOException | RuntimeException e) {
            status("Could not open " + file.getFileName() + ": " + e.getMessage(), true);
        }
    }

    void openAsset(Path file) {
        if (file.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".rig.json")) {
            openRigFile(file);
            return;
        }
        AssetKind kind = AssetKind.of(file);
        switch (kind) {
            case SCENE -> openScene(file);
            case MATERIAL -> openShaderFile(file);
            case GEOMETRY -> openGeometryFile(file);
            case PRESET -> openPresetFile(file);
            case SCRIPT, SHADER, DATA, TEXT -> openCode(file, 1);
            case FOLDER -> assets.navigate(file);
            default -> {
                selectAsset(file);
                prefs.inspectorVisible = true;
            }
        }
    }

    void saveCode(CodeDocument code) {
        if (saveCodeQuietly(code)) {
            status("Saved " + displayPath(code.file), false);
            if (prefs.compileOnSave && code.extension.equals("java") && code.file.startsWith(scriptsRoot())) {
                compileScripts(null);
            }
        }
    }

    private boolean saveCodeQuietly(CodeDocument code) {
        try {
            code.save();
            codeEditor.saved(code);
            return true;
        } catch (IOException e) {
            status("Could not save " + code.name() + ": " + e.getMessage(), true);
            return false;
        }
    }

    private void closeCode(CodeDocument code) {
        Runnable close = () -> {
            int index = codeDocs.indexOf(code);
            codeDocs.remove(code);
            if (centerTab == code) {
                centerTab = codeDocs.isEmpty() ? SCENE_TAB : codeDocs.get(Math.max(0, index - 1));
            }
        };
        if (!code.dirty()) {
            close.run();
            return;
        }
        dialog(Dialog.question("Unsaved Changes", "Save the changes to " + code.name() + "?",
                List.of("Cancel", "Don't Save", "Save"), 2, i -> {
                    if (i == 1) {
                        close.run();
                    } else if (i == 2) {
                        saveCode(code);
                        close.run();
                    }
                }));
    }

    // --- Running ------------------------------------------------------------------------------------------------

    /** Compiles, then starts the game in its own window, beginning at {@code scene} if given (an asset path). */
    private void runGame(String scene) {
        runGame(scene, false);
    }

    /**
     * Compiles, then starts the game in its own window, beginning at {@code scene} if given (an asset path); with
     * {@code debug}, in debug mode, its readings shown in the Debug tab ({@link DebugPanel}).
     */
    private void runGame(String scene, boolean debug) {
        saveAll();
        compileScripts(() -> {
            List<String> command = new ArrayList<>(List.of(javaCommand(), "--enable-native-access=ALL-UNNAMED",
                    "--sun-misc-unsafe-memory-access=allow"));
            if (debug) {
                try {
                    command.addAll(debugLink.javaArguments(debugTraceCalls));
                } catch (IOException e) {
                    status("Debug mode could not start: " + e.getMessage(), true);
                    return;
                }
                debugLink.starting(project.name());
                debugPanel.setFrozen(false);
                debugVisible = true;
                centerTab = DEBUG_TAB;
            }
            command.addAll(List.of("-cp", gameClasspath(), "org.zeronura.nulzs.GameEngine", project.name()));
            if (scene != null) {
                command.add("--scene");
                command.add(scene);
            }
            console.info("Running " + project.name() + (scene == null ? "" : " from " + scene) + (debug ? " in debug mode" : ""));
            if (!debug) {
                showConsole();
            }
            gameRunner.start(command, engineRoot, code -> {
                if (debug) {
                    debugLink.gameEnded();
                }
                console.add(code == 0 ? ConsoleLog.Level.INFO : ConsoleLog.Level.WARNING,
                        "Game", "The game closed" + (code == 0 ? "" : " with code " + code));
            });
        });
    }

    /** The game in debug mode, from {@code scene} if given: Debug > Run Game in Debug Mode. */
    void runGameInDebugMode(String scene) {
        runGame(scene, true);
    }

    private void runThisSceneInDebugMode() {
        if (doc == null) {
            return;
        }
        if (doc.file == null) {
            status("Save the scene before running it", true);
            saveSceneAs();
            return;
        }
        saveScene();
        runGame(assetPath(doc.file), true);
    }

    boolean gameRunning() {
        return gameRunner.running();
    }

    void stopGame() {
        gameRunner.stop();
    }

    private void toggleDebugPanel() {
        if (debugVisible && centerTab == DEBUG_TAB) {
            debugVisible = false;
            centerTab = SCENE_TAB;
        } else {
            debugVisible = true;
            centerTab = DEBUG_TAB;
        }
    }

    /** The readings on show, as text, into the project's debug-reports folder. */
    void saveDebugReport() {
        Map<String, Object> readings = debugPanel.readings();
        if (readings == null) {
            status("No readings to save yet: run the game in debug mode first", true);
            return;
        }
        Path folder = project.directory().resolve("debug-reports");
        Path file = folder.resolve("debug-" + java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")) + ".txt");
        try {
            Files.createDirectories(folder);
            Files.writeString(file, org.zeronura.nulzs.debug.DebugReport.text(readings));
            console.info("Debug report saved to " + displayPath(file));
            status("Debug report saved to " + displayPath(file), false);
        } catch (IOException e) {
            status("Could not save the debug report: " + e.getMessage(), true);
        }
    }

    private void runThisScene() {
        if (doc == null) {
            return;
        }
        if (doc.file == null) {
            status("Save the scene before running it", true);
            saveSceneAs();
            return;
        }
        saveScene();
        runGame(assetPath(doc.file));
    }

    private static String javaCommand() {
        return ProcessHandle.current().info().command().orElse("java");
    }

    /** The editor's own classpath, with the open project's compiled classes on it if they aren't already. */
    private String gameClasspath() {
        String classpath = System.getProperty("java.class.path");
        String classes = project.classesDirectory().toAbsolutePath().toString();
        for (String entry : classpath.split(java.io.File.pathSeparator)) {
            if (Path.of(entry).toAbsolutePath().normalize().equals(Path.of(classes).normalize())) {
                return classpath;
            }
        }
        return classes + java.io.File.pathSeparator + classpath;
    }

    private void mavenBuild() {
        saveAll();
        showConsole();
        // A project with a build of its own is built in its folder; the engine it uses is the one installed.
        Path folder = project.hasOwnBuild() ? project.directory().toAbsolutePath() : engineRoot;
        console.info("Building " + (project.hasOwnBuild() ? project.name() : "everything") + " with Maven...");
        compiling = true;
        buildRunner.start(List.of("mvn", "-q", "compile"), folder, code -> mainThread.add(() -> {
            compiling = false;
            if (code == 0) {
                reloadScripts();
                status("Maven build finished", false);
            } else {
                status("Maven build failed with code " + code + " - see the Console", true);
            }
        }));
    }

    /**
     * Runs the project's own export script, {@code tools/export.sh <platform>} in its folder, which builds the game for
     * players into the engine's {@code exports/<platform>/} ({@code android}, {@code linux} or {@code windows}).
     */
    private void packageGame(String platform) {
        Path script = project.directory().resolve("tools/export.sh");
        if (!Files.isRegularFile(script)) {
            status(project.name() + " has no tools/export.sh to build it for players with", true);
            return;
        }
        saveAll();
        showConsole();
        String exports = "exports/" + platform + "/";
        console.info("Packaging " + project.name() + " for " + platform + " into " + exports + " ...");
        buildRunner.start(List.of("bash", script.toAbsolutePath().toString(), platform), engineRoot,
                code -> mainThread.add(() -> status(code == 0 ? "Packaged into " + exports : "Packaging failed - see the Console",
                        code != 0)));
    }

    // --- Files --------------------------------------------------------------------------------------------------

    void revealInFileManager(Path path) {
        Path folder = Files.isDirectory(path) ? path : path.getParent();
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        List<String> command = os.contains("win") ? List.of("explorer", folder.toString())
                : os.contains("mac") ? List.of("open", folder.toString()) : List.of("xdg-open", folder.toString());
        try {
            new ProcessBuilder(command).start();
        } catch (IOException e) {
            status("Could not open a file manager: " + e.getMessage(), true);
        }
    }

    void newFolderDialog(Path parent) {
        dialog(Dialog.prompt("New Folder", "Name, in " + displayPath(parent), "New Folder", name -> {
            String problem = fileNameProblem(name);
            return problem == null && Files.exists(parent.resolve(name.trim())) ? "That folder is already there" : problem;
        }, name -> {
            try {
                Path folder = Files.createDirectories(parent.resolve(name.trim()));
                assets.refresh();
                assets.navigate(folder);
            } catch (IOException e) {
                status("Could not make the folder: " + e.getMessage(), true);
            }
        }));
    }

    private void assetMoved(Path from, Path to) {
        Path oldPath = from.toAbsolutePath().normalize();
        Path newPath = to.toAbsolutePath().normalize();
        assets.refresh();
        if (doc != null && doc.file != null && doc.file.toAbsolutePath().normalize().startsWith(oldPath)) {
            doc.file = newPath.resolve(oldPath.relativize(doc.file.toAbsolutePath().normalize()));
        }
        if (selectedAsset != null && selectedAsset.toAbsolutePath().normalize().startsWith(oldPath)) {
            selectedAsset = newPath.resolve(oldPath.relativize(selectedAsset.toAbsolutePath().normalize()));
            assets.reveal(selectedAsset);
        }
        if (Files.isDirectory(newPath) || AssetKind.of(newPath) == AssetKind.PREFAB) refreshLinkedPrefabs();
    }

    void renameFileDialog(Path file) {
        String name = file.getFileName().toString();
        dialog(Dialog.prompt("Rename", "New name for " + name, name, text -> {
            String trimmed = text.trim();
            if (trimmed.isEmpty() || trimmed.contains("/") || trimmed.contains("\\")) {
                return "A name, without slashes";
            }
            return !trimmed.equals(name) && Files.exists(file.resolveSibling(trimmed)) ? "Something has that name already" : null;
        }, text -> {
            try {
                Path renamed = file.resolveSibling(text.trim());
                if (renamed.equals(file)) {
                    return;
                }
                engine().assets().moveProjectAsset(file, renamed);
                assetMoved(file, renamed);
                if (selectedAsset == null || !selectedAsset.startsWith(renamed)) assets.reveal(renamed);
                status("Renamed to " + renamed.getFileName()
                        + (AssetKind.of(file) == AssetKind.SCRIPT ? " - rename the class inside to match" : ""), false);
            } catch (IOException e) {
                status("Could not rename: " + e.getMessage(), true);
            }
        }));
    }

    void deleteFileDialog(Path file) {
        boolean folder = Files.isDirectory(file);
        dialog(Dialog.question("Delete", "Delete " + file.getFileName() + (folder ? " and everything in it" : "") + "?\n"
                        + "It goes to the trash if the system has one.", List.of("Cancel", "Delete"), 1, i -> {
                    if (i == 1) {
                        deleteFile(file);
                    }
                }));
    }

    private void deleteFile(Path file) {
        boolean folder = Files.isDirectory(file);
        boolean trashed = false;
        try {
            Process trash = new ProcessBuilder("gio", "trash", file.toAbsolutePath().toString()).start();
            trashed = trash.waitFor() == 0;
        } catch (IOException e) {
            trashed = false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!trashed) {
            try (Stream<Path> walk = Files.walk(file)) {
                for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(p);
                }
            } catch (IOException e) {
                status("Could not delete " + file.getFileName() + ": " + e.getMessage(), true);
                return;
            }
        }
        codeDocs.removeIf(code -> code.file.startsWith(file.toAbsolutePath().normalize()));
        if (centerTab instanceof CodeDocument code && !codeDocs.contains(code)) {
            centerTab = SCENE_TAB;
        }
        if (file.equals(selectedAsset)) {
            selectedAsset = null;
        }
        assets.refresh();
        if (!folder) {
            try {
                engine().assets().removeTextureMetadata(file);
            } catch (IOException e) {
                status("Deleted the file, but could not remove its asset metadata: " + e.getMessage(), true);
                return;
            }
        }
        status((trashed ? "Moved to the trash: " : "Deleted ") + file.getFileName(), false);
    }

    void moveFile(Path file, Path folder) {
        if (file.getParent() != null && file.getParent().equals(folder)) {
            return;
        }
        if (Files.isDirectory(file) && folder.startsWith(file)) {
            status("A folder can't go inside itself", true);
            return;
        }
        Path target = folder.resolve(file.getFileName());
        if (Files.exists(target)) {
            status(folder.getFileName() + " already has a " + file.getFileName(), true);
            return;
        }
        try {
            engine().assets().moveProjectAsset(file, target);
            assetMoved(file, target);
            status("Moved " + file.getFileName() + " to " + displayPath(folder)
                    + (AssetKind.of(file) == AssetKind.SCRIPT ? " - its package line needs changing to match" : ""), false);
        } catch (IOException e) {
            status("Could not move it: " + e.getMessage(), true);
        }
    }

    // --- Projects and quitting -------------------------------------------------------------------------------------

    private void openProjectDialog(boolean createTab) {
        List<ProjectInfo> projects = Projects.list(Projects.DEFAULT_ROOT);
        dialog(new Dialog(createTab ? "New Project" : "Open Project", 640f, 520f) {
            private String newName = "";
            private boolean creating = createTab;

            @Override
            void body(Ui ui, Rect content) {
                if (ui.flatButton("projectsOpen", "Open", new Rect(content.x(), content.y(), 100f, 26f), !creating)) {
                    creating = false;
                }
                if (ui.flatButton("projectsNew", "New", new Rect(content.x() + 106f, content.y(), 100f, 26f), creating)) {
                    creating = true;
                    ui.focus("newProjectName");
                }
                Rect area = new Rect(content.x(), content.y() + 40f, content.width(), content.height() - 84f);
                if (!creating) {
                    float height = projects.size() * 52f;
                    float scroll = ui.beginScroll("projectList", area, height);
                    for (int i = 0; i < projects.size(); i++) {
                        ProjectInfo info = projects.get(i);
                        Rect row = new Rect(area.x(), area.y() + i * 52f - scroll, area.width() - 10f, 48f);
                        boolean current = info.name().equals(project.name());
                        if (ui.hover(row) || current) {
                            ui.gui.rounded(row, 5f, ui.hover(row) ? Theme.ACCENT_DIM : Theme.SECTION);
                        }
                        Icon.FOLDER.drawInRow(ui, row.x() + 10f, row, AssetKind.FOLDER.tint());
                        ui.text(info.name() + (current ? "  (open)" : ""), row.x() + 42f, row.y() + 8f, Theme.TEXT_BRIGHT);
                        String description = info.description().isEmpty() ? info.gameClass() : info.description();
                        ui.text(ui.fit(description, row.width() - 60f, Theme.SMALL_SCALE), row.x() + 42f, row.y() + 28f,
                                Theme.SMALL_SCALE, Theme.TEXT_MUTED);
                        if (ui.clicked("project:" + info.name(), row) && !current) {
                            close();
                            switchProject(info);
                        }
                    }
                    ui.endScroll("projectList", area, height);
                    if (buttons(ui, content, List.of("Cancel"), -1) == 0) {
                        close();
                    }
                } else {
                    ui.text("Project name", area.x(), area.y(), Theme.TEXT_MUTED);
                    boolean wasEditing = ui.editing("newProjectName");
                    newName = ui.liveField("newProjectName", new Rect(area.x(), area.y() + 22f, area.width(), 28f), newName,
                            "MyGame");
                    boolean enter = wasEditing && !ui.editing("newProjectName") && ui.input.isKeyPressed(Key.ENTER);
                    String problem = ProjectCreator.validateName(newName);
                    if (problem != null && !newName.isEmpty()) {
                        ui.text(problem, area.x(), area.y() + 58f, Theme.SMALL_SCALE, Theme.ERROR);
                    }
                    ui.text("A blank project with a 3D scene to start from. It opens here once made.", area.x(),
                            area.y() + 84f, Theme.SMALL_SCALE, Theme.TEXT_MUTED);
                    int pressed = buttons(ui, content, List.of("Cancel", "Create"), 1);
                    if (pressed == 0) {
                        close();
                    } else if ((pressed == 1 || enter) && problem == null) {
                        close();
                        createProject(newName);
                    }
                }
            }
        });
    }

    private void createProject(String name) {
        try {
            ProjectInfo made = ProjectCreator.forWorkingDirectory().createSceneProject(name, "");
            console.info("Made the project " + name + "; compiling it...");
            ProjectInfo created = made;
            // Its game class has to be compiled before it can run; the editor needs nothing more to open it.
            Thread thread = new Thread(() -> {
                String packageDir = ProjectCreator.packageFor(name).replace('.', '/');
                Path sources = made.sourceRoot().toAbsolutePath();
                Path classes = made.classesDirectory().toAbsolutePath();
                ScriptCompiler.Result result = ScriptCompiler.compile(
                        ScriptCompiler.stale(sources.resolve(packageDir), sources, classes),
                        sources, classes, System.getProperty("java.class.path"));
                mainThread.add(() -> {
                    if (!result.ok()) {
                        console.error("Compiling the new project failed; build it with Build > Full Build (Maven)");
                    }
                    switchProject(created);
                });
            }, "editor-new-project");
            thread.setDaemon(true);
            thread.start();
        } catch (IOException | IllegalArgumentException e) {
            status("Could not make the project: " + e.getMessage(), true);
        }
    }

    private void switchProject(ProjectInfo next) {
        confirmEverythingSaved(() -> {
            prefs.lastProject = next.name();
            prefs.save();
            engine().switchGame(new Studio(next), Studio.configFor(next));
        });
    }

    private void openHub() {
        confirmEverythingSaved(() -> {
            var hubConfig = ProjectHub.config();
            engine().switchGame(new ProjectHub(Projects.DEFAULT_ROOT, hubConfig, null), hubConfig);
        });
    }

    private void requestQuit() {
        confirmEverythingSaved(() -> quitting = true);
    }

    private void guardWindowClose() {
        if (!engine().window().shouldClose()) {
            return;
        }
        SceneDocument authored = playing ? playOrigin : doc;
        boolean unsaved = (authored != null && authored.dirty()) || codeDocs.stream().anyMatch(CodeDocument::dirty)
                || shaderPanel.dirty() || geometryPanel.dirty() || spritePanel.dirty() || presetPanel.dirty()
                || rigPanel.dirty();
        if (!unsaved) {
            return;
        }
        engine().window().cancelClose();
        if (dialogs.isEmpty()) {
            requestQuit();
        }
    }

    /** Asks about every unsaved scene and script, then runs {@code then} unless cancelled. */
    private void confirmEverythingSaved(Runnable then) {
        stopPlaying();
        List<String> unsaved = new ArrayList<>();
        if (doc != null && doc.dirty() && !playing) {
            unsaved.add(doc.name() + " (scene)");
        }
        for (CodeDocument code : codeDocs) {
            if (code.dirty()) {
                unsaved.add(code.name());
            }
        }
        if (shaderPanel.dirty()) {
            unsaved.add(shaderPanel.graph.materialName + " (material)");
        }
        if (geometryPanel.dirty()) {
            unsaved.add(geometryPanel.graph.materialName + " (geometry nodes)");
        }
        if (spritePanel.dirty()) {
            unsaved.add(spritePanel.name() + " (sprite)");
        }
        if (rigPanel.dirty()) {
            unsaved.add(rigPanel.name() + " (rig)");
        }
        if (presetPanel.dirty()) {
            unsaved.add(presetPanel.editing().name + " (preset)");
        }
        if (unsaved.isEmpty()) {
            stopPlaying();
            then.run();
            return;
        }
        dialog(Dialog.question("Unsaved Changes", "These have changes that aren't saved:\n  " + String.join("\n  ", unsaved),
                List.of("Cancel", "Don't Save", "Save All"), 2, i -> {
                    if (i == 1) {
                        stopPlaying();
                        for (CodeDocument code : codeDocs) {
                            try {
                                code.reload();
                            } catch (IOException ignored) {
                                // dropped anyway
                            }
                        }
                        if (doc != null) {
                            doc.restore(doc.recorded());
                        }
                        then.run();
                    } else if (i == 2) {
                        stopPlaying();
                        if (doc != null && doc.file == null && doc.dirty()) {
                            saveSceneAs();
                            return;
                        }
                        saveAll();
                        then.run();
                    }
                }));
    }

    // --- Help ---------------------------------------------------------------------------------------------------

    private void showShortcuts() {
        dialog(Dialog.text("Keyboard Shortcuts", List.of(
                "# Scene view",
                "Right drag\tLook around; add W A S D, Q E to fly, Shift to go faster",
                "H\tHand tool: left drag to pan in 2D or 3D",
                "Middle drag\tPan",
                "Alt + left drag\tOrbit round what you look at",
                "Wheel\tZoom (with the right button held: fly speed)",
                "F\tFrame what is selected",
                "W  E  R\tMove, rotate and scale tools",
                "X\tSwitch the gizmo between world and local axes",
                "Ctrl while dragging\tSnap to steps",
                "Click, drag a box\tSelect; Ctrl or Shift to add",
                "",
                "# Editing",
                "Ctrl+Z / Ctrl+Y\tUndo / redo",
                "Ctrl+C / Ctrl+V\tCopy and paste entities, or text in a script",
                "Ctrl+D\tDuplicate",
                "Delete\tDelete",
                "F2\tRename",
                "Ctrl+Shift+N\tNew empty entity",
                "",
                "# Files",
                "Ctrl+N / Ctrl+O\tNew scene / open a scene",
                "Ctrl+S\tSave the scene, or the script being edited",
                "Ctrl+Shift+S\tSave the scene as",
                "Ctrl+R\tRefresh the Project panel",
                "",
                "# Scripts",
                "Ctrl+B\tCompile scripts",
                "Ctrl+F, F3\tFind, find next",
                "Ctrl+/\tComment lines in or out",
                "Tab / Shift+Tab\tIndent / outdent",
                "",
                "# Playing",
                "Ctrl+P\tPlay or stop the scene in the viewport",
                "Ctrl+Shift+P\tPause",
                "F5\tRun the game in its own window",
                "Ctrl+F5\tRun the game from this scene",
                "Shift+F5\tStop the game",
                "Escape\tLet go of the mouse while playing",
                "",
                "# Anywhere",
                "F1\tThis list",
                "F11\tFullscreen",
                "F12\tScreenshot"), 760f));
    }

    private void showScriptingHelp() {
        dialog(Dialog.text("Writing Scripts", List.of(
                "A script is a Java class that extends Component. Make one with Assets > New Script, or with",
                "New Script at the bottom of Add Component. It is saved in the project's scripts folder and",
                "compiled when you save it; the scene picks up the new version straight away.",
                "",
                "# What shows in the Inspector",
                "Public fields: numbers, true/false, text, enums, colours, vectors. They are saved with the scene.",
                "@Range(min = 0, max = 10) makes a slider; @Tooltip(\"...\") explains a field;",
                "@Asset({\"png\"}) makes a String a file picker; @HideInEditor leaves a field out.",
                "",
                "# Linking entities",
                "A public Entity field, or a field of any component type, points at another entity: set it in",
                "the Inspector, drag an entity onto it, or draw the wire in the Connections view.",
                "A public final Signal field is an event: call emit() in code, and wire it to a method of",
                "another entity's component in the Inspector or the Connections view.",
                "",
                "# The lifecycle",
                "start()\tonce, before the first update",
                "update(float dt)\tevery frame",
                "fixedUpdate(float dt)\t60 times a second, for physics",
                "transform()\tthe entity's position, rotation and scale",
                "entity(), scene()\twhat the component is on",
                "input()\tkeys and mouse: input().isKeyDown(Key.SPACE)",
                "",
                "# Playing the game itself",
                "A game made in the editor starts its first scene with",
                "    engine.scenes().set(new FileScene(\"scenes/Main.scene\"));",
                "Run Game (F5) compiles everything and starts it in its own window."), 780f));
    }

    private void showAbout() {
        dialog(Dialog.text("About Ryu3D", List.of(
                "# Ryu3D",
                "A Java engine for 2D and 3D games, with its own editor.",
                "",
                "Version\t" + EngineVersion.current(),
                "Project\t" + project.name(),
                "Folder\t" + displayPath(project.directory()),
                "Scripts\t" + displayPath(scriptsRoot()),
                "Java\t" + Runtime.version(),
                "Graphics\tOpenGL 3.3 through LWJGL",
                "",
                "Fonts: Montserrat and Grandstander (SIL Open Font License),",
                "DejaVu Sans Mono (Bitstream Vera license); see fonts/ in the engine's jar."), 560f));
    }

    private void checkForUpdatesNow() {
        status("Checking GitHub for updates...", false);
        if (updateChecks.begin(System.nanoTime(), true)) fetchStudioUpdate();
    }

    private void fetchStudioUpdate() {
        UpdateChecker.checkAsync(false, result -> mainThread.add(() -> {
            if (!updateChecks.finish(result)) return;
            if (result.error() != null) {
                status("Update check failed: " + result.error(), true);
                dialog(Dialog.question("Update Check Failed",
                        "Could not reach GitHub Releases:\n" + result.error(),
                        List.of("Close"), 0, ignored -> {}));
                return;
            }
            // An explicit Help menu check also shows releases the user previously skipped.
            if (result.latest() != null && EngineVersion.isNewer(result.latest().version(), EngineVersion.current())) {
                showUpdateDialog(result.latest());
            } else {
                String latest = result.latest() == null ? EngineVersion.current() : result.latest().version();
                status("Ryu3D is up to date (v" + EngineVersion.current() + ")", false);
                dialog(Dialog.question("Ryu3D is Up to Date",
                        "You are running Ryu3D v" + EngineVersion.current() + " (latest release: v" + latest + ").",
                        List.of("OK"), 0, ignored -> {}));
            }
        }));
    }

    private void showTermsDialog(Runnable onAccepted) {
        boolean required = !TermsAgreement.isAccepted();
        dialog(new Dialog("Ryu3D License & Terms Agreement", 620f, 500f) {
            @Override
            void body(Ui ui, Rect content) {
                Rect box = new Rect(content.x(), content.y(), content.width(), content.height() - 44f);
                ui.gui.rounded(box, 5f, Theme.FIELD);
                ui.gui.roundedOutline(box, 5f, 1f, Theme.FIELD_BORDER);
                drawReleaseNotes(ui, box, TermsAgreement.TEXT);
                if (required) {
                    int pressed = buttons(ui, content, List.of("Decline & Quit", "I Accept"), 1);
                    if (pressed == 0) {
                        close();
                        quitting = true;
                    } else if (pressed == 1) {
                        TermsAgreement.accept();
                        close();
                        if (onAccepted != null) onAccepted.run();
                    }
                } else {
                    if (buttons(ui, content, List.of("Close"), 0) == 0) {
                        close();
                    }
                }
            }

            @Override
            void cancel() {
                if (required) {
                    close();
                    quitting = true;
                } else {
                    close();
                }
            }
        });
    }

    private void showUpdateDialog(UpdateChecker.ReleaseInfo release) {
        if (!updater.busy()) updater.reset();
        dialog(new Dialog("Software Update", 620f, 560f) {
            private boolean viewingTerms;
            private boolean updateLinkCopied;
            private boolean termsChecked = TermsAgreement.isAccepted();
            private boolean termsWarning;

            @Override
            void body(Ui ui, Rect content) {
                ui.heading("Ryu3D " + release.tag() + " is available", content.x(), content.y(), Theme.TEXT_BRIGHT);
                ui.text("Current version: v" + EngineVersion.current() + "   ->   New version: " + release.tag(),
                        content.x(), content.y() + 26f, Theme.SMALL_SCALE, Theme.ACCENT);

                if (ui.flatButton("updTabNotes", "Release Notes", new Rect(content.x(), content.y() + 48f, 120f, 24f), !viewingTerms)) {
                    viewingTerms = false;
                }
                if (ui.flatButton("updTabTerms", "Terms & License", new Rect(content.x() + 126f, content.y() + 48f, 136f, 24f), viewingTerms)) {
                    viewingTerms = true;
                }

                float footerReserve = updater.busy() || updater.state() == AppUpdater.State.FAILED ? 106f : 74f;
                Rect notesBox = new Rect(content.x(), content.y() + 78f, content.width(),
                        Math.max(120f, content.height() - 78f - footerReserve));
                ui.gui.rounded(notesBox, 5f, Theme.FIELD);
                ui.gui.roundedOutline(notesBox, 5f, 1f, Theme.FIELD_BORDER);
                drawReleaseNotes(ui, notesBox, viewingTerms ? TermsAgreement.TEXT : release.notes());

                if (updater.busy() || updater.state() == AppUpdater.State.FAILED) {
                    float barY = notesBox.y() + notesBox.height() + 12f;
                    String statusLine = updater.state() == AppUpdater.State.FAILED
                            ? "Update failed: " + updater.errorMessage()
                            : updater.statusText();
                    Color statusColor = updater.state() == AppUpdater.State.FAILED ? Theme.ERROR : Theme.TEXT;
                    float statusWidth = content.width();
                    if (updater.state() == AppUpdater.State.DOWNLOADING && updater.totalBytes() > 0) statusWidth -= 120f;
                    ui.text(ui.fit(statusLine, statusWidth, Theme.SMALL_SCALE),
                            content.x(), barY, Theme.SMALL_SCALE, statusColor);
                    if (updater.state() == AppUpdater.State.DOWNLOADING && updater.totalBytes() > 0) {
                        int pct = Math.round(updater.progress() * 100f);
                        String sizeText = AppUpdater.formatBytes(updater.downloadedBytes()) + " / "
                                + AppUpdater.formatBytes(updater.totalBytes()) + " (" + pct + "%)";
                        ui.textRight(sizeText, new Rect(content.x(), barY - 2f, content.width(), 18f),
                                content.x() + content.width(), Theme.SMALL_SCALE, Theme.TEXT_MUTED);
                    }
                    Rect bar = new Rect(content.x(), barY + 22f, content.width(), 10f);
                    ui.gui.rounded(bar, 5f, Theme.FIELD);
                    ui.gui.roundedOutline(bar, 5f, 1f, Theme.FIELD_BORDER);
                    if (updater.progress() > 0f) {
                        ui.gui.rounded(new Rect(bar.x(), bar.y(), bar.width() * updater.progress(), bar.height()),
                                5f, Theme.ACCENT);
                    }
                } else {
                    float checkY = notesBox.y() + notesBox.height() + 10f;
                    termsChecked = ui.checkbox("updAcceptTerms", new Rect(content.x(), checkY, 340f, 22f), termsChecked);
                    if (termsChecked) termsWarning = false;
                    ui.textIn("I agree to the Ryu3D License & Update Terms", new Rect(content.x(), checkY, 340f, 22f),
                            content.x() + 24f, Theme.SMALL_SCALE, termsWarning ? Theme.ERROR : Theme.TEXT);
                }

                if (updater.busy()) {
                    if (buttons(ui, content, List.of("Cancel"), 0) == 0) {
                        updater.cancel();
                    }
                } else if (updater.state() == AppUpdater.State.FAILED) {
                    String copyLabel = updateLinkCopied ? "Link copied" : "Copy download link";
                    int pressed = buttons(ui, content, List.of(copyLabel, "Close", "Retry"), 2);
                    if (pressed == 0) {
                        ui.input.setClipboard(release.manualDownloadUrl());
                        updateLinkCopied = true;
                    } else if (pressed == 1) {
                        close();
                    } else if (pressed == 2) {
                        updateLinkCopied = false;
                        updater.start(release, List.of("editor", project.name()),
                                () -> mainThread.add(() -> quitting = true));
                    }
                } else {
                    int pressed = buttons(ui, content, List.of("Skip Version", "Later", "Update & Restart"), 2);
                    if (pressed == 0) {
                        UpdateChecker.skipVersion(release.version());
                        updateChecks.dismiss(release);
                        close();
                    } else if (pressed == 1) {
                        close();
                    } else if (pressed == 2) {
                        if (!termsChecked) {
                            termsWarning = true;
                        } else {
                            TermsAgreement.accept();
                            updater.start(release, List.of("editor", project.name()),
                                    () -> mainThread.add(() -> quitting = true));
                        }
                    }
                }
            }

            @Override
            void cancel() {
                if (updater.busy()) {
                    updater.cancel();
                } else {
                    close();
                }
            }
        });
    }

    private static void drawReleaseNotes(Ui ui, Rect box, String rawNotes) {
        String text = (rawNotes == null || rawNotes.isBlank()) ? "No release notes provided." : rawNotes;
        Rect view = new Rect(box.x() + 10f, box.y() + 8f, box.width() - 20f, box.height() - 16f);
        List<String[]> lines = new ArrayList<>();
        for (String raw : text.split("\n")) {
            String trimmed = raw.trim();
            if (trimmed.isEmpty()) {
                lines.add(new String[]{"", ""});
            } else if (trimmed.startsWith("#")) {
                String heading = trimmed.replaceFirst("^#+\\s*", "");
                for (String w : ui.wrap(heading, view.width() - 12f, Theme.TEXT_SCALE)) {
                    lines.add(new String[]{"h", w});
                }
            } else if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                String bullet = "• " + trimmed.substring(2);
                for (String w : ui.wrap(bullet, view.width() - 16f, Theme.SMALL_SCALE)) {
                    lines.add(new String[]{"b", w});
                }
            } else {
                for (String w : ui.wrap(trimmed, view.width() - 12f, Theme.SMALL_SCALE)) {
                    lines.add(new String[]{"p", w});
                }
            }
        }
        float lineHeight = 20f;
        float contentHeight = lines.size() * lineHeight + 8f;
        float scroll = ui.beginScroll("updateReleaseNotes", view, contentHeight);
        float y = view.y() - scroll;
        for (String[] entry : lines) {
            if (y + lineHeight >= view.y() && y <= view.y() + view.height()) {
                switch (entry[0]) {
                    case "h" -> ui.text(entry[1], view.x(), y + 2f, Theme.TEXT_SCALE, Theme.TEXT_BRIGHT);
                    case "b" -> ui.text(entry[1], view.x() + 6f, y + 3f, Theme.SMALL_SCALE, Theme.TEXT);
                    case "p" -> ui.text(entry[1], view.x(), y + 3f, Theme.SMALL_SCALE, Theme.TEXT_MUTED);
                    default -> { }
                }
            }
            y += lineHeight;
        }
        ui.endScroll("updateReleaseNotes", view, contentHeight);
    }
}
