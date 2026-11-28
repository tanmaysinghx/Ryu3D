# Ryu3D

Ryu3D is a Java 25 and LWJGL game engine with a custom 2D and 3D editor. The editor lives in `src/main/java/org/zeronura/nulzs/studio`. Run the suite with `mvn test` and open a project with `./engine editor <Project>`.

## Editor design

- Use a compact, legible layout suited to long editing sessions. Unity and Blender are references for clarity, density, and recognizable controls. Keep the Ryu3D visual identity original.
- Keep ordinary command icons neutral. Use graphite surfaces, cool blue focus and selection, and the outlined dragon as the engine mark. Preserve meaningful colors for axes, asset types, playback, and diagnostics.
- Reuse the shared editor icons and theme. Give new commands a recognizable glyph, keep labels and shortcuts legible, and check the result at 100% and Retina interface scales.
- Keep project data and existing editor workflows intact when changing the presentation.

## Work tracker

| Area | Status |
| --- | --- |
| Product website | The Angular app in `website/` includes an interactive color/outline concept-art hero, a Studio screenshot tour with reduced-motion support, an in-site manual covering installation through scripting and prefabs, and resolves desktop downloads from the published Ryu3D GitHub release. Use `npm start`, `npm test`, and `npm run build` from that folder. |
| Playable tutorial | Skyglass Relay ships in the engine JAR with editable sources and compiled scripts. Project Hub → Learn Ryu3D and `./engine sample` open a personal copy. The Hub has project filtering and a gameplay preview. The Field Guide dock keeps the exercise visible during editing and Play, and saves selection and completion in local editor preferences. Maintain the sample assets, three scenes and twelve linked Studio exercises under `samples/Skyglass/`. |
| Software updates | Studio checks at startup and every 30 minutes while open. Available releases appear in a dismissible top-bar notice. Help can check manually. The Hub and Studio retry timed-out connections and temporary gateway failures. macOS uses the system curl for HTTPS transfers. Downloads use the release asset digest when available, with SHA256SUMS support for older releases. Failed updates offer Retry and Copy download link. |
| Startup branding | The eight-second splash uses a centered 640 × 360 window with a feathered reveal across the dragon outline and a small project label. A thin white bar fills the bottom edge over the eight-second reveal. The splash has its own native window. The maximized workspace takes over after its first frame has been drawn and swapped. A no-argument launch opens the Project Hub in a centered, fixed-size 960 × 600 window that fits smaller displays. Opening Studio from the Hub keeps that window compact until the first editor frame is presented. The Hub uses the same mark. A dark-backed version with heavier contours is used for the desktop icon and menu bar. |
| Menu coverage | One brand icon leads the text-only menu bar. Command rows, submenus, and context menus use the shared icons. Very narrow windows group the menus under Menus. |
| Editor icon redesign | The menus, toolbar, tabs, hierarchy, asset browser, inspector, and pickers share an antialiased, optically sized icon atlas. Standard icons and controls align across panels. Blue marks focused or checked states. Scene tools and entity types use semantic tints. |
| Editor workspace | The Scene view has a left tool shelf with a Hand tool (H) for panning and Alt-drag orbit in 3D, a neutral editing background, and a six-sided camera compass. The Hierarchy and Inspector share a resizable right dock. The collapsible bottom dock remembers its selected tray and size. Problems shows searchable warnings and errors with source links. Performance charts the last 120 editor frames and reports frame time and JVM heap usage. |
| 3D Animator | The Model 3D Inspector authors scene-owned joint rotation and two-bone IK target tracks on imported skins. The Scene view displays the selected joints and supports dragging a model-space IK target. The shared runtime animator samples these keys in preview and gameplay. |
| Project terminal | The Terminal tray opens a PTY in the current game folder for a shell, Codex, or Claude Code. New standalone projects include agent guides for building games with Ryu3D. |
| Phase 1 · Asset pipeline | Sprite textures have stable IDs, move and rename support, legacy path resolution, and per-image Smooth or Pixel Art filtering in the Inspector. The image Inspector lists Sprite2D usages across project scenes, includes unsaved edits, and opens the selected entity. Model3D fields use stable IDs in scenes and prefabs and resolve historical paths after Project tray moves. The model Inspector lists entities using a model across saved scenes and unsaved edits, and opens the selected entity. Audio Source supports Ogg Vorbis clips, Inspector preview, volume and Play On Start. Sound IDs survive project file and folder moves, and the clip Inspector lists scene usages. Additional import settings are pending. |
| Scene prefabs · Create and place | Save a selected entity tree as a project prefab, drag copies into a scene, and undo each placement. Internal entity, component and signal references stay within each copy. Saved originals and new placements link by stable prefab asset and member IDs. Project file and folder moves preserve links, and historical paths migrate older scenes on save. The Inspector lists property overrides and supports Apply to Prefab and Revert. Scene open, runtime load, and Project Refresh update inherited properties. The prefab Inspector lists linked placements across scenes, totals child overrides per placement, and includes unsaved changes. |

## Game development roadmap

- [x] **1. Character animation.** Reusable Animator Controller assets, editable state graphs, Speed and Grounded conditions, timed crossfades, and active-state highlighting in Play. The first milestone uses the same character prefab and controller in two scenes.
- [x] **2. Player setup.** Project Hub offers a playable third-person starter, and Create can place its linked prefab in an existing scene. Tools → Input Actions edits keyboard, mouse, gamepad buttons, and stick directions for Studio Play and the standalone game.
- [x] **3. Game UI and scene flow.** Tools → Game UI Canvas authors anchored labels, buttons, and script-driven health bars on Title, HUD, and Pause pages. Studio Play and standalone games share the layout and scene actions. Verified pause, restart, and loading another scene at 1280 × 720 and 1024 × 768.
- [x] **4. NPC navigation and patrols.** Create → NPC Patrol places an agent and ordered patrol points. Tools → Bake Navigation saves a bounded, single-layer ground mesh with static collider clearance. The Scene overlay shows the route, selectable point numbers, excluded cells, and unreachable-point diagnostics. Verified obstacle detours in Studio Play and the standalone game.
- [x] **5. Sound and effects.** Tools → Audio Mixer auditions and saves project Music, SFX, and UI levels. Particle Emitter 3D previews bursts in the Scene view. Model 3D frame events trigger connected sounds and particle bursts during clip, rig, and controller playback. Verified a saved footstep and burst in Studio Play and standalone.
- [ ] **6. Build and ship.** Desktop game build profiles, startup scene selection, missing-asset checks, subsystem CPU profiling, and a build report. Verify an exported game on a clean machine.

## Updating the icons

Edit the 24-unit glyph paths in `Icon.java` and regenerate `src/main/resources/editor/icons.png` from the repository root.

```sh
mvn -q -DskipTests compile dependency:build-classpath -Dmdep.outputFile=target/classpath.txt
java -Djava.awt.headless=true -cp "target/classes:$(cat target/classpath.txt)" org.zeronura.nulzs.studio.IconAtlas
```
