# Raiders of ARCs (RoA)

A Minecraft 1.21.1 NeoForge gun mod inspired by ARC Raiders, featuring realistic weapon mechanics, attachment systems, and smooth animations powered by AzureLib.

## Project Overview

**Mod ID:** `roa`  
**Version:** 0.1.0-alpha  
**Minecraft Version:** 1.21.1  
**Mod Loader:** NeoForge 21.1.268
**Animation Library:** AzureLib 3.2.11

## Tech Stack & Dependencies

- **NeoForge 21.1.268** - Mod loader
- **AzureLib 3.2.11** - 3D model animation library
- **Photon 2.2.13** - Visual effects runtime and editor, includes KilaGraph
- **LDLib2 2.2.51** - Required library for the effects integration
- **MixinExtras** - Enhanced mixin capabilities
- **Java 21** - Language version

## Core Design Philosophy

### Data-Driven Architecture
- All gun properties stored in **Data Components** (Minecraft 1.21's new system)
- Datapack-friendly for easy customization
- Network-synchronized for multiplayer compatibility
- Component-based approach for modularity

### Realistic FPS Mechanics
- **Client-side rendering** - Smooth FOV transitions, recoil, ADS
- **Server-authoritative gameplay** - All damage/firing handled server-side
- **No invulnerability frames** - Guns can rapid-fire without damage cooldowns
- **Physics-based projectiles** - Range-based gravity simulation

## Item displays

Use the **Display** tab in Blockbench for all AzureLib weapons and ammo. Set each view where you want it, including the inventory GUI. Leave a default slot empty if it needs no transform.

1. Save the project and export the AzureLib item model to `assets/roa/models/item/<id>.json`. Keep the matching `<id>.geo.json` and `<id>.bbmodel` together under `geo/item/<category>/`.
2. Run `gradlew.bat processResources` and press **F3+T** in a running development client. Normal builds do the same conversion automatically.

The AzureLib Blockbench exporter subtracts 8 from explicit Y translations. Leave the exported JSON untouched. Gradle restores those 8 pixels in the runtime copy for matching `builtin/entity` models and resolves bare particle texture names. Omitted translations stay at zero. Both renderers use `useNewOffset(true)`. For a resource pack, use the processed JSON under `build/resources/main/assets/roa/models/item/`.

## Ammo models

Open the [AzureLib ammo projects](src/main/resources/assets/roa/geo/item/ammo/) in Blockbench. Export each `.geo.json` beside its `.bbmodel`, save the [texture](src/main/resources/assets/roa/textures/item/ammo/) at 64 × 64 pixels or smaller, and export the [item display JSON](src/main/resources/assets/roa/models/item/) with parent `builtin/entity`. Use the same item ID for all four files. The static renderer uses the same AzureLib display offset as the weapons. Ammo stacks need no animator or per-stack animation ID.

The [Minecraft inventory preview](art/ammo/preview.png) shows heavy, medium and light ammo above the energy clip, launcher ammo and shotgun ammo. Run `gradlew.bat runMotionClient` to check the loaded display heights against the saved projects and render `ammo.png` and `weapons.png` in `build/motion-checks/motionClient/` after resource reload.

## First-person animation

RoA bundles [CtrlMotion](ctrlmotion/) as a separate NeoForge mod inside the RoA JAR. Install RoA, AzureLib, [Photon](https://modrinth.com/mod/photon-editor/version/nnAJpwl4) and [LDLib2](https://modrinth.com/mod/ldlib/version/DrfVVKAZ) on the server and every client. Choose the NeoForge builds for Minecraft 1.21.1. Gradle resolves all three external dependencies for development. Leave the standalone CtrlMotion JAR out of the mods folder when using this bundle.

Run `gradlew.bat build` for the normal headless checks. Before distributing a build, run `gradlew.bat checkMotionRelease` with Java 21 and a graphical desktop. This also tests version selection, starts a dedicated GameTest server, then opens and closes a test client. The runs use `build/motion-checks/` and leave development saves alone. The conflict test deliberately triggers a NeoForge loading error and checks its cause.

Run `gradlew.bat checkMotionPeers --configuration-cache --parallel --max-workers=5` separately to test multiplayer interruptions. This needs a graphical desktop and enough memory for two Minecraft clients and a local GameTest server. The [playtest notes](sidenotes/animation-playtests.md) describe the sequence and logs.

The client blends `weapon.idle`, `weapon.sprinting` and `weapon.aim`. Sprint and aim keep their current pose and velocity when you reverse input. Draw plays locally. The server confirms shots and owns reload timing and inventory changes. The first-person renderer samples reloads from synchronized item state, including when returning from third person mid-action. Author one `weapon.reload` clip for a one-shot reload or a `weapon.reload.<count>round` clip for each sequential variant. CtrlMotion blends the first and last poses with the underlying layers. Aim, sprint and reload need no separate transition clips.

### Playback lifetime

CtrlMotion tracks the holder, rig, stack ID, hand and view for each [playback instance](plans/animation-library.md#small-public-api). RoA samples aim, sprint and camera motion from the selected item. Switching to another copy starts a fresh draw and clears the previous pose, even when both copies use the same model. Inventory sync preserves the pose when the stack ID stays the same. Switching camera perspective keeps the selection alive. Only first-person items play clips.

### Rig profiles

Each RoA item using `.gunRenderer()` gets a CtrlMotion registration under its item ID. For a new item, copy [Kettle](src/main/resources/assets/roa/ctrlmotion/rigs/kettle.json) or [Rattler](src/main/resources/assets/roa/ctrlmotion/rigs/rattler.json) to `assets/roa/ctrlmotion/rigs/<item_id>.json` and set the asset paths and bindings. A JSON file customizes an existing registration. Adding an item still requires the normal RoA item builder.

- Set `version` to 1. Use namespaced resource paths for `geometry`, `texture` and `animations`. Set `root` to the bone that moves the entire item.
- List each RoA role once in evaluation order. Later layers override the channels they key. The shipped order is `idle`, `sprint`, `aim`, `draw`, `fire`, `reload`. Each role maps to a `clip`. Set `optional` to true for a clip the rig can omit. Idle is required. A `mask` includes the listed bones and their descendants. Fire requires a mask. The client resolves the clip from the profile when the owner receives a shot event. Sequential reloads append `.<count>round` to the base clip name.
- Under `transitions`, each of `aim`, `sprint` and `action` accepts a `curve` of `linear` or `smoothstep` and optional `seconds`. Omitting seconds preserves item and client settings. For example, `"sprint": {"seconds": 0.28, "curve": "smoothstep"}` reshapes the damped sprint blend. Aim still uses the client speed multiplier. Aim and sprint retain a half-tick minimum. Action fades cover draw exit and reload entry and exit, from 0 to 0.2 seconds.
- Map `sockets.aim` to the positional pivot and `sockets.camera` to the camera track. Omit unused entries. Use the optional top-level `aim_socket` for the [oriented binding](#oriented-sockets-and-optics). Each entry in `hands` supplies a target and local wrist offset. See [Hand targets and IK](#hand-targets-and-ik).

Restart once after updating Java. For subsequent asset edits in development run `gradlew.bat processResources`, then press **F3+T**. The highest-priority resource pack supplies the complete file. A missing profile uses the legacy rig. An invalid profile logs its ID and keeps the last valid settings for that rig. Check the exported geometry, clips and texture as well. Reverting a profile does not restore separately replaced assets.

### Animated sockets and markers

Any group can be a socket. Use an empty child group for an independently positioned pivot, or bind an existing bone directly. Choose a stable name for the binding so different models can expose the same socket. The following fields belong in the rig profile. Keep the other bindings you already use.

```json
{
  "sockets": {"aim": "roa_aim", "camera": "roa_camera", "support": "leftArm"},
  "markers": [
    {"clip": "weapon.sprinting", "time": 0.0667, "name": "stride", "socket": "support"},
    {"clip": "weapon.sprinting", "time": 0.3667, "name": "stride", "socket": "support"}
  ]
}
```

Use the actual clip name and time in **seconds**. A marker may omit `socket`. Use a distinct entry for each beat, including sequential clip variants. A marker requires its clip to exist even if the corresponding layer is optional. Invalid references, duplicate entries and times outside an explicitly declared clip length reject the profile.

RoA publishes local first-person main-hand cues on the render thread. This example records the model-space positions of the two stride beats. Register once during client setup and close the subscription when the listener is no longer needed.

```java
var subscription = GunAnimationStateManager.onMarker(event -> {
    if (event.marker().name().equals("stride")) {
        event.socket().ifPresent(socket -> LogUtils.getLogger().debug("Stride at {}", socket.origin()));
    }
});
```

For continuous motion, read `GunAnimationStateManager.frame()` and look up `frame.sockets().get("support")`. The frame can be absent without an active item. Missing or collapsed sockets have no entry. Each snapshot includes animated parents and hand fitting. Coordinates are in model space before item display, view alignment and projection. `origin()` returns blocks, `point(offset)` takes local model pixels, and `direction(axis)` returns a normalized direction. Use `inSpace(parentMatrix)` to apply an additional host transform.

Markers are cosmetic. RoA sends no extra packets and plays no sound or particle effect by default. If a frame skips several markers, each callback receives the same finished pose for that frame. See [CtrlMotion marker sampling](plans/animation-library.md#marker-sampling) for the playback rules.

### Inspecting animation playback

Hold a registered item in first person and enter `/ctrlmotion` to toggle the local inspector. It starts off. No server permissions or packets are required.

| Command | Result |
| --- | --- |
| `/ctrlmotion layers` | Show the frame, tick, pose weights, FOV multiplier, camera rotation, impulses, most recent cue and each layer's actual clip, weight, status and local time in seconds. |
| `/ctrlmotion sockets` | Show socket names, bones and model-space coordinates in pixels. An unavailable transform can mean a missing or collapsed bone. |
| `/ctrlmotion freeze` | Hold the inspector on the last captured frame while the game continues playing. |
| `/ctrlmotion back 10` or `/ctrlmotion next` | Step through the last 240 captured frames. The count defaults to one. |
| `/ctrlmotion live` | Resume capture. |
| `/ctrlmotion dump` | Write the inspected frame, masks, socket matrices and hand bindings to the client log at `logs/latest.log`. |
| `/ctrlmotion off` | Hide the panel and discard the history. |

An absent optional clip is allowed. A muted loop keeps advancing at zero weight. If a pack fails validation, the inspector displays the error while the previous profile stays active. Changing item, hiding the first-person rig or reloading resources clears the history. Disconnecting turns off capture.

### First-person visual effects

To preview [Photon effect profiles](plans/first-person-effects.md#photon-effect-profiles), run `./gradlew.bat runClient`. Edit [Rattler's bindings](src/photon/resources/assets/roa/weapon_fx/rattler.json) to assign effects to animation markers and sockets. Hold the item in first person and run `/weaponfx` to list its effects or `/weaponfx preview eject_smoke` to try one. Open the [flash, cartridge and trail projects](art/vfx/rattler) with `/photon_editor` in creative single-player.

For Kettle, open the [steam projects](art/vfx/kettle) and [effect bindings](src/photon/resources/assets/roa/weapon_fx/kettle.json). Try `/weaponfx preview bottle_steam` to isolate the puff, then reload to see it travel from the moving bottle nozzle. The [Kettle guide](plans/first-person-effects.md#kettle-steam) covers timing, color and export.

Ferro has its own [Photon projects](art/vfx/ferro/) and [bindings](src/photon/resources/assets/roa/weapon_fx/ferro.json). While holding Ferro, try `/weaponfx preview flash` and `/weaponfx preview burst` separately. See [Ferro's effect settings](plans/first-person-effects.md#ferro-heavy-shot) for timing and export.

Use `/weaponfx trail` while holding any of the three items to preview its trail. The [projectile trail guide](plans/first-person-effects.md#projectile-trails) covers the Photon curves, export and per-item binding.

Look at a block within reach and run `/weaponfx impact` to preview its particles and cooling decal locally. Kettle, Rattler and Ferro share a [material table](src/photon/resources/assets/roa/impact_profiles/standard.json). Open the [impact projects](art/vfx/impact) in Photon to edit sparks, chips, dust, splinters, soil or shards. The [impact guide](plans/first-person-effects.md#block-impacts-and-cooling-decals) covers material matching, glow timing, export and client settings.

All three weapons show the Photon flash and smoke burst in both F5 views and for nearby players. Set `"visibility": ["first_person", "third_person"]` on a fire binding to opt in. Omitting the field keeps it first-person-only. [World playback and limits](plans/first-person-effects.md#third-person-and-multiplayer-effects) explains how the two views share an event.

Kettle and Rattler bind the `action_start` marker on their fire layer to the `muzzle` socket. Move the empty `roa_muzzle` group in Blockbench to change the effect origin. Export the geometry after moving a group. Change the marker time or selected socket in **Sockets & markers**, then export the rig profile.

The flash follows the animated pivot. Smoke leaves that position in world space, subject to Minecraft's particle settings. Under `[accessibility]` in `roa-client.toml`, set `flashStrength` from 0 to 1 (default 0.85) or disable `firstPersonSmoke` independently. Use `/weaponfx off` for simpler built-in visuals and `/weaponfx on` to restore Photon. The command saves your choice in `[visualEffects]`. Both dependencies remain required. Photon uses the same accessibility settings in both views.

For less screen brightening, lower `visualEffects.exposureStrength`. Set `showTrails = false` to hide tracers or `particleQuality = "REDUCED"` to lower the cartridge, trail and impact budgets. See [client effects settings and benchmarks](plans/first-person-effects.md#client-effects-settings) for defaults and limits.

Kettle and Rattler use the `shell_eject` marker for a spinning cartridge. Ferro uses it to vent smoke during reload. The fire cue uses the `eject` socket at 0.05 seconds on Kettle and 0.03333 seconds on Rattler. In **RoA Preview → Sockets & markers**, select the fire clip and jump to that cue. Move or rotate the empty `roa_eject` group to change the origin or direction, then export the geometry. To retime it, replace the marker and export the profile. Use `/ctrlmotion sockets` in Minecraft to check the binding.

Set `firstPersonShells = false` under `[accessibility]` to disable shells independently. Minecraft's **All**, **Decreased** and **Minimal** particle settings allow 30, 10 and 0 simultaneous Photon cartridges by default. The built-in renderer allows 24, 8 and 0. Its shells bounce against nearby blocks, settle and shrink away after 1.6 seconds. They have no inventory, damage or networking behavior.

### Tuning the motion

Start the updated client once to generate the **[animation]** section of `config/roa-client.toml` (under `run/` in development). Use matching builds on the server and client. The new `roa:shot_motion` payload replaces the separate recoil packet and AzureLib fire command.

| Setting | Default | Range | Effect |
| --- | ---: | ---: | --- |
| `aimBlendScale` | 1.0 | 0.25–3 | Multiplies the item's aim duration for pose, zoom and mouse sensitivity |
| `sprintBlendSeconds` | 0.22 | 0.05–0.8 | Seconds to reach 98% of the sprint pose or return to rest |
| `actionBlendSeconds` | 0.10 | 0–0.2 | Crossfade at draw exit, reload entrance and reload exit |
| `handFitStrength` | 1.0 | 0–1 | Influence of hand targets in first person. Zero restores the authored arm tracks. |
| `itemKick` | 1.0 | 0–2 | Strength of the first-person model impulse |
| `itemKickRiseSeconds` | 0.055 | 0.015–0.15 | Seconds to peak model displacement |
| `itemKickReturnSeconds` | 0.24 | 0.08–0.6 | Seconds from peak through the small rebound to rest |
| `kickRiseSeconds` | 0.055 | 0.015–0.15 | Seconds for the camera impulse to peak |
| `kickReturnSeconds` | 0.60 | 0.1–1.2 | Seconds for the camera to settle after the peak |

For a softer feel, try 1.25 for aim, 0.28 seconds for sprint and 0.14 seconds for actions. Set `itemKick` to zero to isolate camera recovery. The separate `accessibility.cameraMotion` control scales the authored camera track.

Both hip and aimed playback use `weapon.fire`. The layer reads only `trigger` and `blowback_slider`. The current pose and procedural impulse supply the rest of the motion. Existing `weapon.aim_fire` clips remain available for authoring reference. New models can omit them. Edit the actual clip length in Blockbench for detail timing. The Java duration metadata does not retime the animation.

The per-item pitch and yaw amplitudes come from the third and fourth arguments of `.stats(...)` in [RoaItems.java](src/main/java/dev/ctrlneo/roa/foundation/RoaItems.java). They affect player look and also feed the model impulse. Use `itemKick` for visual-only strength changes. [RecoilManager](src/main/java/dev/ctrlneo/roa/foundation/client/RecoilManager.java) samples the timing settings when each event arrives.

### Hand targets and IK

Rattler demonstrates one-piece fitting. Its empty `roa_left_hand` group under `weapon` matches the original idle wrist, so the resting pose should look unchanged. Kettle still uses its original arm animation.

1. Add an empty `roa_left_hand` or `roa_right_hand` group to the moving part the hand should follow. Keep it outside the arm hierarchy.
2. Position the target pivot at the desired contact point. The default wrist point sits two model pixels along the arm's local +Y axis from its pivot. Fitting moves the arm while preserving its keyed rotation and scale.
3. Select the target in [Hands & IK](#previewing-hand-targets) and compare 0%, 50% and 100% fit. The corresponding `animation.handFitStrength` values in `roa-client.toml` are 0, 0.5 and 1.
4. Save the bindings with **Rig profile → Export**. Export geometry separately with **Export Empty Groups** enabled, run `gradlew.bat processResources` and reload resources with **F3+T**.

Draw and reload fade the target influence out with their own layer weights. The original clips continue to run underneath. A missing target leaves the arm alone.

In `hands.left` or `hands.right`, set `arm`, `target`, `wrist` and optionally `strength` (0–1, multiplied by the global fit setting). For a segmented arm, set `arm` to the upper arm and add `forearm` and a model-space `pole`. The forearm must descend from the upper arm. The wrist offset is relative to the forearm. Use a custom mesh for these segments and omit the corresponding vanilla arm. The bundled models keep their single-piece arms.

CtrlMotion's [HandFitting](ctrlmotion/src/main/java/dev/ctrlneo/ctrlmotion/api/client/HandFitting.java) exposes separate rigid and two-bone pose modifiers. Each takes a local wrist offset in Blockbench pixels. The two-bone solver also accepts a model-space pole point to guide the elbow. See [HandFittingCheck](ctrlmotion/src/test/java/dev/ctrlneo/ctrlmotion/api/client/HandFittingCheck.java) for the segmented example.

### Authoring an aim socket

Keep the model and arms under the `transform` root. Add one empty group named `roa_aim` under the animated body, as in Kettle. Move its pivot to the point you want centered. With **Export Empty Groups** enabled, export geometry along with your animation edits. On `weapon.aim`, the RoA preview and game center that pivot horizontally and vertically. The pose still sets rotation, depth and arm placement. Models without this group use their authored pose.

### Oriented sockets and optics

Use `.aimSocket(new SocketBinding("roa_aim"))` on a new gun builder to align both the position and the orientation. An optic can supply a different binding through the `roa:aim_socket` component on its own ItemStack. The named bone must belong to the host model under the rig root. Only the local player's first-person main hand uses this fit.

The component accepts the following JSON. Only `bone` is required.

```json
{
  "bone": "roa_aim",
  "forward": [0, 0, -1],
  "up": [0, 1, 0],
  "eye_offset": [0, 0, 0]
}
```

Set `forward` and `up` in the animated bone's local AzureLib axes. They must be finite, nonzero and independent. At full aim, forward points into the screen and up sets roll. The view centers the point `pivot + eye_offset` at the original pivot depth. The offset is in bone-local model pixels (16 per block). For example, `[0, 1, 0]` centers a point one pixel above the pivot. No left-hand sign changes are needed in the data.

The renderer tries the optic, the host item's component, the profile's oriented binding, then its positional pivot. Missing component bones fall through to the next choice. With no usable socket, the animation plays as authored. Reload reduces the fit weight. Procedural motion runs after alignment. Use the [RoA Preview panel](#roa-preview-panel) to compare socket settings before testing in Minecraft.

For a development test, use a vanilla stack as a stand-in for a future optic in a test world. This exercises the binding without registering new content or adding a menu.

```mcfunction
/give @s roa:kettle[roa:gun_attachments={muzzle:{},underbarrel:{},magazine:{},stock:{},optic:{id:"minecraft:spyglass",count:1,components:{"roa:aim_socket":{bone:"roa_aim",eye_offset:[0.0d,1.0d,0.0d]}}}}]
```

Existing saves load with an empty optic slot. Use matching RoA builds on client and server because the attachment stream includes a fifth stack. Only first-person hand views play animation clips. The firing layer reads only `trigger` and `blowback_slider` tracks. Third-person players hold a static model with the vanilla crossbow pose. Sprinting or reloading releases both arms to their normal movement. Inventory and ground views also use the static model.

After exporting from Blockbench, run `gradlew.bat processResources` and use **F3+T** in the development client. Gradle sorts numeric keyframes in the packaged copy so whole-second keys cannot jump ahead of fractional ones. Run `gradlew.bat checkAnimationPlayback` for a headless AzureLib check. Restart the client after Java changes.

See the [animation plan](plans/animation-system.md), [CtrlMotion migration and build checks](plans/animation-library.md), [visual effects proposal](plans/first-person-effects.md) and [playtest notes](sidenotes/animation-playtests.md).

## Previewing an item in Blockbench

1. In Blockbench, choose **File → Plugins → Load Plugin from File** and select [roa_kettle_view.js](tools/blockbench/roa_kettle_view.js).
2. Open an AzureLib project such as [kettle.bbmodel](src/main/resources/assets/roa/geo/item/weapons/kettle.bbmodel) and switch to **Animate**.
3. Click the viewport you want to use, then choose **View → Toggle RoA First Person**. Run it again to restore the previous view. In split screen you can keep one view locked while posing in the other.

Play or scrub the timeline. White corners mark the fixed frame. The amber plus signs move with the view so you can see the camera motion even against an empty background. Use **View → Toggle RoA Camera Motion** to compare with the level view and **View → Toggle RoA Frame Guides** to hide the guides.

### RoA Preview panel

In Animate mode, choose **View → Show RoA Preview Panel** (v1.4.1 or later). This starts the preview if needed and reveals the dockable panel, normally above **Bone** in the right sidebar. If you hid both sidebars, press **Ctrl+B** to bring them back.

If an older pinned camera button shows guides without a panel, turn it off using that same button before reloading **RoA First Person View** in **File → Plugins**. Version 1.4.1 reconnects pinned actions on reload.

- **Rig profile** (v1.6.0) reads the matching [profile](#rig-profiles) for desktop projects saved under `assets/<namespace>/geo/item/weapons/`. Use **Import** for other paths or web projects. **Edit JSON → Apply** changes the preview. **Export** opens a save dialog on desktop and includes the pivot, host socket, per-hand settings and JSON edits. **Reset preview** rereads the saved profile. For new rigs, check the generated asset names and set a valid fire mask before exporting.
- **Sockets & markers** (v1.7.0) displays the selected socket's axes while the section is open. Choose a bone, name it and click **Bind socket**. Select the animation, scrub to the desired time, enter a marker name and click **Add at playhead**. Choose **None** for an unbound cue. **Jump to** pauses at the selected marker and shows its socket. Save via **Rig profile → Export**. These edits stay in the profile and leave the model and keyframes unchanged.
- **Selected clip** follows Blockbench playback and scrubbing. The profile's aim clip and `weapon.aim_fire` use full aim alignment. Use this mode for editing individual clips, including reload.
- **Blend layers** samples idle, sprint and aim in profile order with their masks at the timeline time. Sliders represent the effective pose weights. Drag either slider or click **Idle**, **Sprint** or **Aim** for a preset. The selected animation and keyframes stay unchanged. Missing clips are reported in the panel.
- **[Actions](#previewing-actions)** (v1.8.0) plays shots, reloads and unholsters over the current blend. You can compare authored fire with procedural gun and camera kick at any ADS weight.
- **[Hands & IK](#previewing-hand-targets)** shows both wrist positions, hand targets and elbow bends. Use **Orbit rig** to see outside the first-person frame.
- **Pivot** defaults to `roa_aim` for positional centering. Enable **Show socket axes** to see the gold pivot, white eye ring, red right, green up and blue forward directions. At full alignment the forward line can appear as a point. Reduce ADS to inspect it from an angle.
- **Host socket** and **Optic override** let you choose groups under `transform` and enter the X, Y and Z components of `eye_offset` (model pixels), `forward` and `up`. Choose **None** to disable either binding. The status shows which binding resolved. Invalid axes and missing groups fall back in the [game's order](#oriented-sockets-and-optics).
- **Camera & framing** adjusts the full-aim FOV multiplier, motion strength and guides. **Reset preview** restores the defaults and keeps the item JSON override.

For a quick Kettle comparison, click **Aim**, enable **Show socket axes** and choose `roa_aim` under **Host socket**. Set the optic bone to the same group and its eye Y to 1. Move ADS from 100% to 50% to see the offset during the blend. Switch the optic back to **None** to compare the host.

Optic overrides, framing, global Fit and pose sliders are preview-only. Enter equipped component values manually. The plugin checks bindings against the open project. Check exported assets, input transitions and procedural effects in Minecraft.

### Previewing actions

Open Ferro, click **Aim**, then click **Actions → Fire**. Both **Authored fire** and **Procedural** start enabled. Try **Speed → 0.25×** and drag the action time slider to pause at peak kick. Toggle either source while paused to compare them at the same instant. The action has its own clock and leaves the Blockbench playhead and keyframes alone.

- **Authored fire** samples the rig profile's fire clip and bone mask. Ferro's mask lets the weapon and arms kick while the parent keeps the aiming pose. For partial ADS, adjust the aim slider before firing.
- **Procedural recoil** sets pitch and signed yaw per shot, plus separate strength, rise and return for the gun and camera. Full ADS halves procedural kick. **Camera & framing → Motion** switches both sources of camera movement on or off. Use first person with guides enabled to see the camera move.
- **Auto** repeats at the chosen RPM. Each shot restarts the authored clip and adds to any recoil still settling. **Cease** lets the last shot finish. **Stop** clears the action immediately.
- **Reload** and **Unholster** use the profile's clips when available. To preview a particular reload variant, select its clip first. Switch back to **Selected clip** for normal timeline editing.

Recoil settings are local to the project preview and stay out of rig exports. The defaults are 2° pitch, +0.5° yaw and 400 RPM. Enter weapon values manually for comparisons. The preview uses repeatable shots and does not read live Minecraft stats or randomize recoil.

### Previewing hand targets

With **RoA First Person View v1.5.0** or later, open **Animate → View → Show RoA Preview Panel**. Expand **Hands & IK** and enable **Show hand guides**. Try Rattler's idle clip first. The cyan **L** wrist circle should sit inside the gold target diamond. The **R** circle shows the authored right wrist. **Orbit rig** lets you rotate and zoom around both arms while scrubbing or blending. Turn it off to return to first person.

- **Fit** controls both arms. At 0% you see the authored pose. The dashed line shows the path from the original wrist through its fitted position to the target. The panel reports the remaining gap in model pixels. Hiding the guides leaves fitting active.
- **Hand** selects which side to configure. Scroll within the panel for the bone selectors and XYZ fields. **One piece** shifts the arm while retaining its rotation. **Two-bone IK** bends the upper arm and forearm toward the target. The purple plus is the elbow pole. Move it to change the bend direction. **Out of reach** means the chain has reached its length limit. Choose **Off** to disable one side.
- **Target** uses the profile binding. Projects without profiles look for `roa_left_hand` or `roa_right_hand`. An unbound wrist stays on its authored track. Try **Pin current wrist** on Kettle, move **Point** by a few pixels and drag **Fit** to compare poses. Select **None** to release the pin.
- **Wrist** is an offset from the arm or forearm pivot in that bone's local axes. **Point** and **Pole** use model coordinates. The preview looks for `leftArm` or a `leftUpperArm` and `leftForearm` pair, with equivalent names on the right. Map custom names in the panel and export the rig profile.

Selected reload clips keep their authored hand motion. Draw restores fitting over the profile's action fade (0.1 seconds by default). Check live interruptions and crossfades in Minecraft. Replace a temporary preview point with a named target or disable that side before exporting. The plugin never creates bones or bakes keyframes.

### Editing camera motion

Select the **roa_camera** root group in the Outliner and keyframe its **Rotation** in degrees. X controls pitch, Y controls yaw, and Z controls roll. Keep it separate from the item hierarchy. Match the first and last poses of looping clips. When exporting geometry, keep **Export Empty Groups** enabled so the camera bone survives export.

RoA Preview v1.9.0 reads the open project's **Display → First Person Right** transform, including unsaved edits. Toggle the preview off and on to refresh it. **View → RoA First Person Settings** lets you override the display with a different item JSON. Leave **Override is a raw AzureLib export** checked for source exports. Uncheck it for processed Minecraft JSON. Clear the override to resume using the project's Display settings.

The preview uses a 16:9 frame, the AzureLib renderer offset and a 70° vertical field of view. The default aim multiplier of 0.8 blends with ADS for a 56° field of view at full weight.

In game, CtrlMotion samples the first-person pose before the world camera. The camera, FOV and hand draw use that frame's sample. Minecraft adds its own movement and equip motion. Set **accessibility.cameraMotion** in the client config to a value from 0 (off) to 1 (full motion). The frame guides only appear in Blockbench.

### Testing the preview

From the repository root, use Node 20+ and PowerShell to run the DOM and Three.js regression tests. These dependencies are for tests only.

```powershell
npm install --prefix build/preview-test --no-save --ignore-scripts three@0.129.0 jsdom@26.1.0
$env:NODE_PATH = (Resolve-Path build/preview-test/node_modules).Path
node tools/blockbench/preview.test.cjs
```

## Credits
Inspiration:
- ARC Raiders (game by Embark Studios)
- Simple Animated Guns (Fabric mod by elidhan) - Mixin patterns

Libraries:
- NeoForge Team
- AzureLib Team
- LlamaLad7 (MixinExtras)
