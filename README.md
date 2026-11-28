<div align="center">

<img src="src/main/resources/branding/nulzs-icon.png" width="112" height="112" alt="Ryu3D outlined dragon logo">

# Ryu3D

**A Java 25 & OpenGL 3.3 game engine with an integrated 2D/3D Studio editor.**

![Java 25](https://img.shields.io/badge/Java-25-orange?style=flat-square)
![OpenGL 3.3](https://img.shields.io/badge/OpenGL-3.3-5586A4?style=flat-square)
![LWJGL 3.4](https://img.shields.io/badge/LWJGL-3.4.1-4B8BBE?style=flat-square)
![2D & 3D](https://img.shields.io/badge/Engine-2D%20%26%203D-9ABDFF?style=flat-square)

[Product website](website/README.md) · [Quick Start](#quick-start) · [CLI](#launcher-commands) · [Ryu3D Studio](#ryu3d-studio) · [Writing a Game](#writing-a-game) · [Architecture](#architecture)

</div>

---

**Ryu3D** is a desktop game engine built on Java 25 and LWJGL. Its built-in editor lets you assemble 2D and 3D scenes, edit Java components with live recompilation, author Blender-compatible shader and geometry node graphs, sculpt terrain, paint tilemaps, and playtest directly inside the viewport. Each game lives in its own isolated Maven project.

## Highlights

- **2D & 3D Scene Runtime**: Entity-component architecture with `World3D` (lighting, shadows, instanced meshes, skeletal models, character controllers) and `Camera2D` / `SpriteBatch` / `Physics2DWorld`.
- **Ryu3D Studio**: Dockable workspace with 3D/2D viewport, transform gizmos, Hierarchy, Inspector, Connections node graph, Code Editor, Asset Browser, Console, Problems, and Performance profiler.
- **Node-Based Tools**: Blender 5-compatible **Shader Tool** (71 nodes) and **Geometry Nodes Tool** (204 nodes) with live 3D previews.
- **World & Art Tools**: **Terrain Tool**, **Tile Map Tool**, **Path Tool** (roads, walls, railings), **Tree Tool**, and a pixel **Sprite Editor**.
- **Hot Script Reloading**: Edit Java components in the built-in editor or your IDE; compile in-editor (`Ctrl+B`) and reload into the live scene immediately.

---

## Quick Start

**Requirements:** JDK 25, Maven, and an OpenGL 3.3-capable graphics driver.

From the repository root, create a project and open it in **Ryu3D Studio**:

```sh
./engine new MyGame
./engine editor MyGame
```

Press **Play** (`Ctrl+P`) in the editor to test inside the viewport, or launch the standalone game window:

```sh
./engine run MyGame
```

Running `./engine` or the IntelliJ `GameEngine` configuration with no arguments opens the compact **Project Hub**. Choose **Studio** to edit a project or **Play** to run it.

### Play the Skyglass Relay tutorial

![The Skyglass courier on the relay deck, facing the armillary transmitter above the mountains](samples/Skyglass/preview.jpg)

In **Project Hub → Learn Ryu3D**, choose **Open Skyglass Relay tutorial**, then press **Play**. Restore the observatory’s three relays, dodge a patrol drone, and time three transmissions at the radio desk. Collect all three optional weather capsules in a clean run to earn *Master courier*.

Open **Field guide** in the Studio dock to follow twelve exercises alongside your scene. Choose **Show in Studio** with Play stopped to select the object, then **Mark complete** after checking your change. Studio remembers where you left off. The bundled sample works offline and reopens your own workshop copy. [Read the field guide](samples/Skyglass/FIELD_GUIDE.md)

From a source checkout, run `./engine sample` to create the project, then `./engine run Skyglass` or `./engine editor Skyglass`. If that folder name is taken, the sample command prints the name of the copy it used.

### Launcher Commands

| Command | Description |
| --- | --- |
| `./engine run [Project]` | Build and launch a project (or default / last edited project) |
| `./engine editor [Project]` | Open a project in **Ryu3D Studio** (or the last edited project) |
| `./engine hub` | Build all projects and open the **Project Hub** |
| `./engine new <Project> [desc]` | Create a blank project in `projects/<Project>/` |
| `./engine list` | List all projects |
| `./engine default <Project>` / `--clear` | Set or clear the default game for `./engine run` |
| `./engine screenshot <Project> <file.png> [frame]` | Launch, capture one frame to PNG, and exit |
| `./engine export <Project> <linux\|windows\|android>` | Package a game into `exports/<system>/` via `tools/export.sh` |
| `./engine rig <folder\|file.psd>...` | Generate 2.5D rigs (`.rig.json`) from layered `.psd` files |
| `./engine test [Project\|--all]` | Run unit tests for the engine, a project, or all projects |
| `./engine install` | Install the engine artifact into the local Maven repository |

> [!NOTE]
> Every project consumes Ryu3D as a Maven library (`mvn install` runs automatically whenever engine sources change). You can also launch the hub or editor via `mvn compile exec:exec`.

The **Project Hub** lists your projects, launches or opens them in the editor, creates new projects, and sets the default launch target. Games started from the hub return to it with `Esc`.

---

## Ryu3D Studio

`./engine editor MyGame` (or **Edit** in the Project Hub) opens the workspace:

```text
 File  Edit  Create  Assets  View  Tools  Build  Debug  Options  Help        MyGame
 [Save] [Undo Redo]           [Play Pause Step]                 [Compile] [Run Game]
+--------------------------------------------------------------+-----------------+
| Scene | Connections | Door.java x | Shader: Rock            | Hierarchy       |
| Tools | 3D / 2D viewport, gizmos, grid and XYZ compass        |                 |
|       | or the Connections graph, script, or node editor     +-----------------+
|       |                                                      | Inspector       |
+--------------------------------------------------------------+ name, tags      |
| Project | Console | Problems | Performance | Terminal        | components      |
+--------------------------------------------------------------+-----------------+
```

**Build a game with an AI agent.** Create a project in the Hub, open Studio, and select **Terminal** in the bottom tray.
Choose **Codex** or **Claude Code** to start an installed CLI in the game folder using its usual sign-in and permissions.
Choose **Shell** to run project commands yourself. Drag the tray divider up for more room.
A first prompt could be “Build a playable coin hunt in the starter scene. Add player movement, five collectible coins,
a score counter and a win condition. Compile it and tell me how to play.”
New projects include `AGENTS.md` and `CLAUDE.md` with the engine layout and build instructions.
After the agent writes files, choose **Assets → Refresh**, click **Compile**, reopen the changed scene, and press **Play**.

**Audio Source.** Drag an Ogg Vorbis (`.ogg`) clip from the Project tray onto an entity, or choose **Add Component → Audio → Audio Source** and pick a clip. Use **Preview Clip** to audition it at the component's volume. **Play On Start** plays it once when the entity first runs. The default SFX group positions sounds at the entity in 3D. Music and UI play at the listener and preserve stereo. Scripts can trigger it again with `source.play()`. Select the clip file to see **Inspector → Used By** and jump to an entity. Clips renamed or moved in the Project tray retain their scene and prefab references.

**Mix project audio.** Open **Tools → Audio Mixer**, choose an Ogg clip, and click **Audition** beside Music, SFX, or UI. Adjust each group from 0 to 100 while listening. **Save Mix** writes `assets/settings/audio-mixer.json`. Choose **Cancel** to restore the previous levels. Each Audio Source has a **Group** field. Streamed music uses the same Music level. The player's volume settings apply on top of the project mix.

**Time a footstep and dust puff.**

1. On a skinned **Model 3D**, open **3D Animator → Add Frame Event**. In the new Animation Event component, choose the walking clip and enter the foot-contact frame. The editor counts from zero at 30 frames per second. For a standalone FK/IK track, choose **Authored rig**.
2. Add an **Audio Source** at the footstep location, assign an Ogg clip, choose **SFX**, and clear **Play On Start**. Add a **Particle Emitter 3D** there and use **Preview Burst** to check its shape, tint, speed, and lifetime.
3. Wire the marker's **Triggered** signal to `AudioSource.play()` and `ParticleEmitter3D.emit()` in the Inspector or Connections view. Save and press **Play**. Each time playback crosses that frame, both effects fire. During a controller crossfade, the incoming clip owns the markers.

**Start with a playable character.** In the Project Hub, leave **Third-person starter** checked. Open the project in Studio and press **Play**. WASD or the left stick moves, Shift or L3 sprints, and Space or gamepad A jumps. Click the game view to orbit with the mouse and press Escape to release it. The player is a linked prefab in `assets/prefabs/ThirdPersonPlayer.prefab`. To add it to an existing 3D scene, choose **Create → Third-Person Player**. This command disables the scene's fixed Camera View 3D components so the follow camera controls the view.

**Create an NPC patrol.** In a 3D scene, choose **Create → NPC Patrol**, then press **Play**. Studio adds a capsule NPC, two patrol points, and a baked navigation surface if the scene needs one. The NPC moves between the points in hierarchy order. Select a numbered point in the Scene view and use the Move tool to change its position. Add an empty child under **Patrol Route** to extend the route. The agent Inspector controls speed, waiting time, and looping.

**Bake navigation after editing the level.** Select the navigation surface and set its cell size, row and column counts, agent clearance, and maximum step. **Tools → Bake Navigation** samples the ground and static colliders within that area. **View → Navigation Overlay** shows walkable cells, excluded cells, and the selected patrol path. When a point is outside the bake, obstructed, or disconnected, the overlay identifies the failing point. Save the scene to use the same bake in the standalone game. This first version supports one ground height per cell. Moving walls and changes to the ground require a new bake.

**Edit the project's controls.** Stop Play, then open **Tools → Input Actions**. Click a keyboard slot and press a key or mouse button. Delete clears the slot and Escape cancels capture. Choose buttons or stick directions in the gamepad columns, even without a controller connected. **Save Bindings** writes `assets/settings/input-actions.json` for Studio and the standalone game. Personal keyboard overrides take precedence. Custom actions added here are available to scripts through `input().actions().isPressed("interact")`.

**Build a game interface.** Open **Tools → Game UI Canvas** with Play stopped. The starter layout has Title, HUD, and Pause pages. Select a page, drag an element in the preview, and set its anchor, size, or text. Switch between 1280 × 720 and 1024 × 768 to check placement. **Apply Canvas** makes one undoable scene edit. Save the scene to use it in the standalone game.

- Choose **Show on start → HUD** for a level that begins immediately. A **Load Scene** button opens the selected project scene. **Restart** reloads the current level and returns to its HUD. In Studio, Stop returns you to the scene you were editing.
- Escape or the controller Menu button pauses and resumes gameplay. To drive the starter health bar from a component, call `scene().gameCanvas().setValue("health", currentHealth / (float) maxHealth)` on a scene with a canvas. Bars start full and accept fractions from 0 to 1.

**Animate a character in Play mode.** Select a skinned model with imported clips and open **Model 3D → 3D Animator → Create Animator Controller**. Name the asset, check the **Idle** and **Walk** clip assignments, and choose **Save Controller**. Save the scene or prefab to keep its assignment. The reusable file lives in `assets/animations/`. Other models and prefabs can pick it in the **Controller** field.

- Click a state to change its name, clip, or outgoing transitions. Drag a clip from the graph's clip selector onto a state to replace its clip, or onto the empty graph to add a state. The first state is the entry. When multiple conditions match, the first matching transition wins. Use the up button on a transition to test it earlier.
- **Speed** is horizontal movement in world units per second. The starter graph enters Walk above 0.1. Recognized Run and Jump clips add running and airborne states. Adjust the speed thresholds and fade durations for your character.
- Press **Play** and open **Open Animator Controller** to see the active state highlighted. A Character Controller 3D on the model or a parent supplies velocity and ground contact. Other models use their horizontal movement and default to grounded. Scripts can drive both inputs with `model.setAnimationMotion(speed, grounded)` and restore automatic inputs with `model.useCharacterMotion()`.

**Animate a 3D rig.** Drop a skinned model into the scene, select its entity, then open **Model 3D → 3D Animator → Edit Animation** in the Inspector.

- For **FK Rotation**, choose a joint and rotate it in degrees. Its children follow. To animate a shoulder raise, set a key at frame 0, change **Frame** to 30, then rotate the shoulder.
- For **IK Target**, choose an end joint such as a hand. Check that **Middle joint** is the elbow and **Root joint** is the shoulder. Drag the outlined target in the Scene view or enter a model-space position. **Bend direction** controls which way the elbow points. A zero direction uses the current bend.
- Editing a value sets a key on the current frame. **Set Key** records the displayed pose. Use **Go to key**, **Delete Key**, **Scrub**, and **Play Preview** to refine it. Tracks share a 30 fps timeline that loops after the last keyed frame. A single key holds a pose.
- Save the scene to keep the animation on that model instance. Studio Play and the game use the same keys, layered over the bind pose or the imported clip selected in **Clip**. Use the model's baked materials for skinned playback.

**3D model references.** Place a model from the Project tray or select it in a Model3D component. Select the model file and open **Inspector > Used By** to see which entities use it, including unsaved edits in the current scene. Click a row to open its scene and select the entity. Rename the model or move its folder in the Project tray to preserve scene and prefab references. Existing path-based scenes can resolve the previous path and acquire the stable ID on save. For multi-file models, move the containing folder so external buffers and textures keep their relative paths.

**Scene prefabs.** Right-click an entity in the Hierarchy and choose **Save as Prefab**.
Drag the resulting file from the Project tray into a scene, or choose **Add to Scene** in the Inspector.
The original and each new placement link to a stable prefab ID. Renaming a prefab or moving its folder
in the Project tray preserves its instances, overrides, and **Used By** results across scenes.
When moving files outside the editor, keep the adjacent `.nulzs-asset` sidecar with the prefab and refresh
the Project tray. Existing path-based links upgrade when the scene is saved. Each placement has its own
entity IDs and internal wiring. Undo removes the whole placement in one step.

Select a linked entity or child to see its **Prefab Instance** section. **Apply to Prefab** writes that member’s
listed overrides to the source. Other instances inherit those properties unless they have their own overrides.
**Revert** restores that member’s inherited values and supports Undo. The editor and game load current defaults
when opening a scene. After editing a prefab file externally, right-click in the Project tray and choose **Refresh**.

Select a prefab in the Project tray to see **Inspector > Used By**. Each row opens one linked placement.
The override count includes the root and its linked children. Nested placements have their own rows.
Results include unsaved changes in the current scene.

Linked properties include tags, active state, child names and transforms, and the enabled state and ordinary
editable fields of a component type that occurs once on the entity. Each instance keeps its root name and
transform, hierarchy, component layout, entity references, and signals. Older placements without link metadata
remain independent. If a source file is unavailable, the scene opens with its last saved values.

| Panel | Purpose |
| --- | --- |
| **Menu Bar & Toolbar** | Scene/project management, undo/redo, Play/Pause/Step (`Ctrl+P`), Compile (`Ctrl+B`), Run Game (`F5`), Debug, and Layout options |
| **Scene View** | Orbit/fly in 3D or pan/zoom in 2D. Click the 6-sided XYZ compass to snap views; use the left tool shelf for Select, Hand (`H` to pan, Alt-drag to orbit in 3D), Move (`W`), Rotate (`E`), Scale (`R`), Local/World (`X`), Snap, and creation tools; drop assets directly into the scene |
| **Hierarchy** | Entity tree with search, `F2` rename, drag-to-parent/reorder, and context actions |
| **Inspector** | Entity name, tags, transform, and every component's public fields (sliders, enums, color picker, asset pickers, entity references, signals) plus **Add Component** |
| **Connections** | Visual node graph of entity references, parent-child links, and wired `Signal` callbacks |
| **Code Editor** | Multi-tab script editor with Java syntax highlighting, line numbers, auto-indent, `Ctrl+/` comments, `Ctrl+F` find, and inline compile error underlines |
| **Project** | Folder tree + thumbnail/list browser with search, drag-and-drop into scenes/fields, and `.nulzs-asset` sidecar management for stable image, model, and prefab IDs |
| **Console & Problems** | Filterable logs and diagnostics; click any `File.java:12` location to jump straight to that line |
| **Performance** | Live 120-frame interval graph, mean/peak frame time, and JVM heap readout (click the FPS readout in the status bar to open) |

### Scene & Asset Tools

Access tools from the **Tools** menu or the Scene view's left shelf (`Esc` or **Tools > Stop Drawing** exits the active drawing tool):

| Tool | What it does |
| --- | --- |
| **Path Tool** | Draw `PathSpline` roads, footpaths, walls, and railings point-by-point (`Shift+click` for sharp corners, `Enter` to finish, `Backspace` to undo a point). |
| **Shader Tool** | Blender 5-style material node editor (71 nodes) with live lit preview (sphere, cube, cylinder, plane) and compiler diagnostics. Saves to `assets/materials/<Name>.nodes.json`. |
| **Geometry Nodes Tool** | Blender 5-style procedural geometry editor (204 nodes) running asynchronously with live vertex/face/curve stats and exposed `Group Input` parameters. Saves to `assets/geometry/<Name>.nodes.json`. |
| **Terrain Tool** *(3D)* | Sculpt (`Raise`, `Lower`, `Smooth`, `Flatten`, `Roughen`) and paint up to 8 ground layers on `Terrain3D` or `WorldMap3D` (`[` / `]` resizes brush, `Shift` inverts raise, `Ctrl+click` samples height). |
| **Tile Map Tool** *(2D)* | Paint multi-layer `TileMap2D` levels with stamp selection, solid collision layers, opacity, lock/hide, fill, and rectangle tools. |
| **Sprite Editor** | Pixel-art editor with pencil, eraser, fill, line, rectangle, color picker, palette history, and sprite-sheet grid overlay. |
| **Tree Tool** | Plant and shape procedural `SplineTree` trunks and branches with live sliders for splits, foliage density, bark/leaf textures, and seed. |

<details>
<summary><strong>Materials, Textures & Map Integration Details</strong></summary>

- **Materials (`WearsMaterial`)**: Models (`Model3D`) and shapes (`Shape3D`) support **Baked / Plain colour**, **Own shader** (embedded in the scene), or a shared `.nodes.json` shader in `assets/materials/`. Multi-material models can override individual parts independently.
- **Stable Sprite IDs**: Images carry `.nulzs-asset` sidecars storing stable texture IDs and **Smooth** vs **Pixel Art** filtering. Renaming/moving images in the Project panel preserves references across scenes, and the image Inspector's **Used By** list shows every `Sprite2D` referencing that texture.
- **World Maps (`WorldMap3D`)**: Load `.map` files at world origin, sculpt/paint them with the Terrain Tool, and save changes back to the `.map` file (automatically backing up the first session edit as `<name>-before-editor.map`).
- **Regenerating Node Catalogs & Tree Textures**:
  ```sh
  blender --background --factory-startup --python tools/blender_nodes/make_shader_catalog.py -- \
      --out src/main/resources/nodes/shader_nodes.json
  python3 tools/tree_textures.py --out assets/tree
  ```

</details>

### Exposing Component Settings in the Inspector

Any `public` field on a `Component` is automatically editable in the Inspector and serialized with the scene (`@HideInEditor` or `transient` excludes a field):

```java
public class PressurePlate extends Component {
    @Tooltip("What presses the plate")
    public Entity watched;                       // entity picker or Connections wire
    @Range(min = 0, max = 5)
    public float radius = 1.2f;                  // range slider
    @Asset({"ogg"})
    public String clickSound = "";               // asset picker / drag-drop target
    public final Signal pressed = new Signal();  // wire to another entity's method

    protected void update(float dt) {
        if (watched != null && watched.transform().position.distance(transform().position) < radius) {
            pressed.emit();
        }
    }
}
```

In any running game: **`F3`** toggles stats, **`F11`** toggles fullscreen, and **`F12`** saves a screenshot to `screenshots/`.

---

## Writing a Game

Each project in `projects/<Name>/` is self-contained with its own `pom.xml`, `project.properties`, `src/`, `assets/`, and optional `tools/export.sh`:

```java
public final class MyGameGame implements Game {
    public void start(Engine engine) {
        engine.scenes().set(new FileScene("scenes/Main.scene"));
    }
}

public class MainScene extends Scene {
    protected void onStart()               { /* initialize entities and world */ }
    protected void onUpdate(float dt)      { /* per-frame input and game logic */ }
    protected void onFixedUpdate(float dt) { /* fixed 60 Hz simulation */ }
    protected void onRender3D()            { /* custom 3D passes */ }
    protected void onDraw(SpriteBatch b)   { /* immediate 2D world drawing */ }
    protected void onGui(Gui gui)          { /* immediate-mode HUD and menus */ }
}
```

### 2D, UI & Physics

| API | Purpose |
| --- | --- |
| `SpriteRenderer`, `TextureRegion` | Sprites and sprite-sheet frames with layers, pivots, and flipping |
| `SpriteAnimator`, `Animation` | Loop, once, and ping-pong sprite animations |
| `Tilemap`, `TilemapRenderer` | Grid levels including `Tilemap.fromAscii` |
| `Camera2D` | Follow, zoom, rotation, bounds, and `setVisibleHeight` |
| `Body2D`, `Physics2DWorld` | Dynamic/kinematic/static boxes & circles, triggers, one-way platforms, raycasts |
| `SpriteBatch` | Immediate-mode 2D sprites, lines, rects, and circles |
| `PointerHandler` | World-space sprite click and drag handling |
| `Gui`, `Tweens`, `Ease`, `Scheduler` | Immediate-mode UI widgets, easing animations, and timed callbacks |

### 3D, Worlds & Platforms

| API | Purpose |
| --- | --- |
| `World3D`, `Lighting` | Camera, sun/sky, shadows, terrain, 3D collision, raycasts, and lighting presets |
| `Primitives`, `MeshBuilder3D`, `MeshRenderer` | Procedural shapes, combined meshes, and instanced lit rendering |
| `ModelRenderer` | glTF / FBX models via `assets().model(...)` with skeletal animation |
| `BoxCollider3D`, `CharacterController3D` | 3D collisions and character movement; `FirstPersonController`, `ThirdPersonController`, `FlyCameraController` |
| `ScreenEffects` | Ambient occlusion, bloom, FXAA, and 2x supersampling |
| `Terrain`, `NoiseHeights`, `HeightmapHeights` | Endless chunk-streamed terrain or authored heightmaps |
| `WorldMap`, `MapEditorScene`, `TileMapEditorScene` | Hand-crafted sculpted/tiled worlds with splines, road junctions, zones, and markers |
| `Platform`, `SteamPlatform`, `LocalPlatform` | Storefront/platform abstraction (achievements, cloud saves, friends, `PeerLinks` networking) |

---

## Repository & Architecture

```text
pom.xml, src/          Ryu3D engine library (Maven artifact: org.zeronura:nulzs-game-engine)
assets/                Shared engine assets (UI fonts, default Tree Tool textures)
tools/                 Asset & catalog generators (Blender node catalogs, baking, tree textures)
engine                 CLI launcher for running, editing, testing, and exporting projects
projects/<Name>/       Isolated game projects (git-ignored)
exports/<system>/      Packaged player builds for linux, windows, and android (git-ignored)
saves/                 Local settings and save data (git-ignored)
```

### Package Layout (`org.zeronura.nulzs`)

```text
core         Engine, Game, EngineConfig, Time, Scheduler, Assets, Branding, StartupSplash
scene        Scene, SceneManager, Entity, Component, Transform, SceneFile, FileScene, Signal, ComponentFields
studio       Ryu3D Studio editor (Studio, StudioScene, ViewportPanel, HierarchyPanel, InspectorPanel, etc.)
input        Input, InputMap, Key, MouseButton
graphics2d   SpriteBatch, SpriteRenderer, Sprite2D, Camera2D, Tilemap, Animation, Color
physics2d    Physics2DWorld, Body2D, triggers, raycasts
gui          Gui, Tweens, Ease
graphics3d   World3D, MeshRenderer, ModelRenderer, CharacterController3D, Primitives
terrain      Terrain, NoiseHeights, HeightmapHeights, Noise, TerrainSurface
worldmap     WorldMap, MapTerrain, Brushes, PrefabCatalog, IslandGenerator, WorldMapIO
editor       MapEditorScene, MapEditorConfig, EditorHistory
project      ProjectHub, ProjectCreator, Projects
platform     Platform, LocalPlatform, PeerLinks, SteamPlatform
render, physics, animation, asset, audio, fluid, ui   Low-level subsystems
```

## Using Ryu3D as a Library

Run `./engine install` (or `mvn install`) to install `org.zeronura:nulzs-game-engine:1.0-SNAPSHOT` into your local Maven repository:

```xml
<dependency>
    <groupId>org.zeronura</groupId>
    <artifactId>nulzs-game-engine</artifactId>
    <version>1.0-SNAPSHOT</version>
</dependency>
```

The main launcher entry point is `org.zeronura.nulzs.GameEngine`, which accepts:
- *(no args)* — open the **Project Hub**
- `--run` — play the default project, or open the editor if no default is set
- `MyGame` or `MyGame --scene scenes/Level.scene` — launch a project directly
- `--editor [MyGame]` — open **Ryu3D Studio**
- `--hub` — open the **Project Hub**

## Testing

```sh
./engine test              # Engine unit tests (add STEAMWORKS_SDK=<sdk/> to test Steam integration)
./engine test --all        # Engine + all project tests
```
