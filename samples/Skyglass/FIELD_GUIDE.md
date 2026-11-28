# Skyglass Relay

A storm has cut the observatory off from base. Restore its three deck relays, then transmit on all three radio bands. You can replay either leg and use the garden to experiment with the tools.

## Fly the route

Open **Project Hub → Learn Ryu3D → Open Skyglass Relay tutorial**. Press **Play** in Studio. You can also choose **Play** on the Skyglass project card to launch the game.

- **Deck.** WASD or the left stick moves. Shift or L3 sprints. Space or gamepad A jumps. Follow the suspended mint chevron and stand inside its ring until the relay charges. Jump the copper strip and give the drone’s red scan ring room. A safety recall returns you to the last charged relay.
- **Master courier.** Collect the three gold weather capsules and finish with zero recalls to earn the title. Capsules are optional. Your deck report shows your time, samples and recalls.
- **Uplink.** Choose **Tune the uplink** after powering the dish. Press E or gamepad X as the white needle crosses the mint receiver. Gold bands are locked. A miss lets you retry the same band.
- **Garden.** Visit the wind tree, spindle and waving marshal in any order. Each workbench reveals its authoring exercise. The garden is also available through **Field notes** during a run. Changing scenes starts a fresh exercise.
- **Pause and replay.** Escape or gamepad Menu pauses the simulation. Resume continues the run. Restart resets that scene. Stopping Studio Play restores the editor scene.

## Learn in Studio

Open **Field guide** in the bottom dock, toolbar, or Help menu. Pick an exercise and choose **Show in Studio** with Play stopped. Studio opens its scene, frames the object, and selects it in the Inspector. The instructions stay visible while you edit or play. Choose **Mark complete** after you see the expected result. Studio remembers your progress for this project. Save your changes to keep them in your workshop copy. The guide below gives each exercise an observable result.

### 1. Player and input

**Main · Pilot**

Set Pilot’s Move Speed to 6. Press Play and run to the west relay. The courier walks faster. Shift still switches to a sprint.

### 2. Animation and signals

**Main · Courier suit**

Select a Walk frame event. Change its frame from 6 to 10. Walk slowly. Dust and boot audio now land later in each stride.

### 3. Prefabs and asset references

**Main · West relay**

Change the West relay burst tint. Apply it to the Relay prefab. Preview Burst on East relay. It inherits the new color.

### 4. Navigation and obstacles

**Main · East turn**

Move East turn toward the crate. Use Tools → Bake Navigation. Turn on Navigation Overlay and watch the drone follow the new route.

### 5. Particle preview and the mix

**Main · Dish relay**

Preview Burst. Open Tools → Audio Mixer and audition RelayChime on UI. Lower UI, save, and charge a pad. Footsteps keep their SFX level.

### 6. Game UI and scene flow

**Main · Deck mission**

Open Tools → Game UI Canvas. Move the network bar on the HUD. Play the deck. The bar fills at each relay and Pause freezes the timer.

### 7. 2D physics and input

**Uplink · Signal desk**

Raise Tolerance to 32. Rebind Transmit under Tools → Input Actions. The receivers widen. Use your new key to lock all three bands.

### 8. Pixel art and tiles

**Uplink · Circuit board**

Open CircuitTiles.png in Sprite Editor and recolor one copper trace. Paint that tile with Tile Map Tool. The new trace appears on the desk.

### 9. Terrain, trees and paths

**Garden · Terrace**

Raise a hill on Terrace. Bend the Survey trail and change Wind tree’s seed. Walk the hill, follow your new path and inspect the changed branches.

### 10. Geometry and shader nodes

**Garden · Calibration spindle**

Raise the spindle Height input. Open Verdigris.nodes.json and recolor its BSDF. The spindle grows taller and the plinth takes the new color.

### 11. Forward and inverse kinematics

**Garden · Signal marshal**

Open 3D Animator. At frame 30 move Hand.R’s IK target or rotate Helmet. Scrub the rig. The elbow bends toward the pole and the helmet turns.

### 12. Scripts and diagnostics

**Main · Deck mission**

Open RelayMission.java. Set a new charge time on Deck mission and play. Open Performance for frame times. Stop Play to return to your saved setup.

## Practice the developer workflow

| Try this in your workshop copy | What to look for |
| --- | --- |
| Select Courier.glb in the Project tray. Use **Used By** to find its scene placements. Rename the model in the tray, save, then reopen the deck. | Both the player and the marshal still render. |
| Select Courier suit and open **Connections**. Follow a frame event to its sound and particle receivers. | Each effect has its own connection. Disconnect one, play, then undo your edit. |
| Open RelayMission.java from Scripts. Edit the first objective sentence, save, and choose **Compile**. | The new prompt appears the next time you play the deck. The Console shows the compiler result. |
| Pause Studio Play beside the drone and press **Step**. Open **Performance**, then launch a standalone game in **Debug → Run Game in Debug Mode**. | Step advances one simulation tick. The debug panel receives readings from the separate game. |
| In the standalone game, use **F3** to inspect stats, **F11** to test fullscreen, and **F12** to capture your edited scene. | The HUD stays anchored and the capture appears in the screenshots folder. |
| Open Studio’s **Terminal → Shell**. Inspect the game package and its scene files, then use **Assets → Refresh** after an external asset edit. | The Terminal starts inside the workshop copy and Studio picks up the changed asset. |

## Inside the project

The three scene files live in `assets/scenes/`. The deck and garden share the rigged Courier prefab and animation controller. `RelayMission.java` handles checkpoint recovery and scoring. `SignalDesk.java` uses the authored Transmit action and tests the sweeping needle against real 2D receiver bodies. `GardenTour.java` tracks visited workbenches. The scene canvases own all screen layouts.

The courier rig, observatory, instrument graphics, score and effects were authored for this sample. The bundled project plays offline.
