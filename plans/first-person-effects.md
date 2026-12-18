# RoA first-person visual effects

The first milestone covers the local first-person flash and smoke puff for Kettle and Rattler. The [authoring and accessibility controls](../README.md#first-person-visual-effects) allow per-rig placement and separate visual preferences.

The `fire` layer's `action_start` cue selects an animated socket from the same frame as the pose. [FirstPersonEffects](../src/main/java/dev/ctrlneo/roa/foundation/client/renderer/FirstPersonEffects.java) reads its position after view alignment and item motion, then submits a short emissive sprite and square rays after AzureLib finishes drawing. A second draw of the same sample cannot submit another flash or puff.

The world pass records the current projection and view before Minecraft changes the projection for the hand. The renderer projects the anchor through the hand projection, then unprojects through the combined world matrices and adds the camera position. The vanilla particle engine takes ownership at that point. New item selections, resource reloads and hidden views discard pending visuals.

The [peer test](../src/motionProbe/java/dev/ctrlneo/motionprobe/PeerClient.java) duplicates the action notification, checks the local effect and saves `first-person-flash.png` under `build/motion-checks/peers/`. The headless projection check covers three aspect ratios and two zoom weights. The built-in path keeps the observer's static pose. The [Photon world pass](#third-person-and-multiplayer-effects) adds effects to that pose.

## Ejected shells

Kettle and Rattler use a second marker, `shell_eject`, bound to an empty animated group. Rattler's group follows its moving slider. The renderer unprojects two points from the aligned and animated socket to get a world position and a direction. The flash can expire before a shell appears. Each effect has independent timing and accessibility controls.

[Shells](../src/main/java/dev/ctrlneo/roa/foundation/client/renderer/Shells.java) advances in half-tick steps and interpolates for rendering. One playback owns up to 24 shells and reuses the oldest at capacity. A shell lasts 32 ticks. Collision checks stop beyond six blocks and shells beyond twelve blocks are discarded. [ShellRenderer](../src/main/java/dev/ctrlneo/roa/foundation/client/renderer/ShellRenderer.java) batches the faceted meshes in the world pass with local lighting. The owner sees them in first person only. Switching items, hiding the rig or reloading resources clears them.

`checkAnimationPlayback` covers duplicate cues, fixed-step motion, settling, expiry and the budget. `checkMotionPeers` captures `first-person-shell.png` and `rattler-shell.png` under `build/motion-checks/peers/` and checks owner-only delivery.

## Photon effect profiles

Run `./gradlew.bat runClient` with Java 21. Gradle resolves Photon and LDLib2 automatically. For a packaged installation, see the [dependency policy](#4-photon-production-integration).

### Assign effects to an item

Add `src/photon/resources/assets/<namespace>/weapon_fx/<item-path>.json` using the registered item ID. For example, `roa:rattler` uses [weapon_fx/rattler.json](../src/photon/resources/assets/roa/weapon_fx/rattler.json). Each entry under `effects` connects a CtrlMotion marker to a logical socket from the [rig](../src/main/resources/assets/roa/ctrlmotion/rigs/rattler.json) and a Photon definition. The same definition can be shared by many items.

For example, this profile plays one puff on the support hand on each visible sprint stride. It deliberately omits all other effects.

```json
{
  "version": 1,
  "effects": {
    "step_puff": {
      "layer": "sprint",
      "event": "stride",
      "socket": "support",
      "type": "particle",
      "fx": "roa:rattler/muzzle_burst_smoke",
      "orientation": "world"
    }
  }
}
```

- Each key under `effects` is a preview name. Use lowercase letters, digits, dots, underscores and hyphens. Several entries can listen to the same event.
- `event` matches the marker name. The optional `layer` restricts it to a single animation layer. The required `socket` selects the attachment point independently of the marker's own socket. The rig must expose this name. Add new markers in the rig profile.
- `fx` resolves to `assets/<namespace>/fx/<path>.fx`. Use `flash` for an emissive hand effect, `cartridge` for a budgeted model, `smoke` for world particles controlled by the smoke setting, or `particle` for other world particles. All world effects respect Minimal particle quality.
- `orientation` defaults to `socket`. The optional local `direction` defaults to `[0, 0, -1]`. RoA aligns the emitter's +Y axis to that direction (+X for flash layers). Smoke and particles also accept `world` for upright effects or `camera` with an optional `roll` in degrees.
- For smoke and particles, `follow_ticks` keeps the emitter attached while emitted particles remain in world space. Omit it for a one-shot. An optional `release_delay_ticks` waits for attack release, then delays the start. Pressing attack again interrupts the plume. Durations use 20 ticks per second.
- The profile replaces default marker effects for that item. Omit a binding to skip it, or use an empty `effects` object to suppress all effects. An item without a profile keeps RoA's built-in visuals. F3+T reloads the profiles. Invalid JSON retains the last valid profile if one exists. An invalid socket or effect disables only its binding until reload.

### Ferro heavy shot

Open the [Ferro projects](../art/vfx/ferro/) in `/photon_editor`. Export **FX (Definition Only)** under the same name in [fx/ferro](../src/photon/resources/assets/roa/fx/ferro/). Edit the [Ferro sprites](../src/photon/resources/assets/roa/textures/fx/ferro/) independently of Rattler. Run `.\gradlew.bat processResources` and press F3+T. The isolated `.\gradlew.bat runMotionClient` check compares all five projects against the packaged definitions.

| Project | Intent and controls |
| --- | --- |
| `muzzle_fire` | Three animated axial sheets with four frames each and a perpendicular crown. The longest sheet has a start size of 0.79 along X, up from Rattler's 0.375. Tune the front burst separately for ADS. The [binding](../src/photon/resources/assets/roa/weapon_fx/ferro.json) sets warm exposure to `#351e0b`. |
| `muzzle_burst_smoke` | Eight puffs at ignition, four more two ticks later. Each has a start size of 0.225 and lasts 10–16 ticks. The ring expands and thins under world lighting. |
| `muzzle_residue_smoke` | After 30 ticks of trigger release the emitter follows the socket for 60 ticks. Released wisps drift in world space. |
| `cartridge_eject_smoke` | A brief vent through the open breech on the reload marker `shell_eject`. The animated `spent_case` supplies the brass. |
| `tracer` | A wider warm ribbon from the muzzle. Impacts still use the shared material table. |

### Kettle steam

[Kettle's profile](../src/photon/resources/assets/roa/weapon_fx/kettle.json) uses four white flash layers and a pale tracer. On flash bindings, `exposure_color` controls how much each screen color channel brightens in first person. Kettle uses equal channels (`#1c1c1c`). Rattler uses the warm default (`#281608`). Edit the flash sprites and gradients in Photon to change the flash itself. Kettle shares Rattler's cartridge model and has its own ejection smoke.

The opening steam burst lasts 8–13 ticks at 53% initial opacity. The residual emitter starts 30 ticks after release and follows the muzzle for 70 ticks. Each wisp starts at 35% opacity and drifts independently for 18–26 ticks. Smoke receives world lighting.

The [Kettle rig](../src/main/resources/assets/roa/ctrlmotion/rigs/kettle.json) fires `bottle_release` at 0.8 seconds in `weapon.reload`. The `bottle_nozzle` socket follows `compressed_air_bottle`. Move its child `roa_bottle_nozzle` in Blockbench to change the origin. The six-particle burst plays once in first person, where the bottle removal is animated.

1. Hold Kettle and run `/weaponfx preview bottle_steam` for the isolated puff. Reload to judge timing. Try `/weaponfx preview burst`, `/weaponfx preview residual` and `/weaponfx trail` for the other previews.
2. In creative single-player, open a [Kettle project](../art/vfx/kettle) with `/photon_editor`. Save the project and use **File → Export → Export FX (Definition Only)** to replace the matching [Kettle definition](../src/photon/resources/assets/roa/fx/kettle).
3. Run `./gradlew.bat processResources` and press F3+T.

### Third-person and multiplayer effects

Each binding defaults to `"visibility": ["first_person"]`. Use `["third_person"]` for the held world model alone or both names for both perspectives. Rattler uses both for the flash and burst smoke. Its cartridge, ejection smoke and delayed plume retain the default.

```json
{
  "layer": "fire",
  "event": "action_start",
  "socket": "muzzle",
  "type": "flash",
  "fx": "roa:rattler/muzzle_fire",
  "visibility": ["first_person", "third_person"]
}
```

World playback supports markers on the rig's `fire` clip. Use the `fire` layer or omit the layer. Input-release conditions stay local to the first-person path. The preview command exercises first-person bindings. To check the world placement, use either F5 perspective or a second client with Photon enabled.

[WorldEffects](../src/photon/java/dev/ctrlneo/roa/photon/WorldEffects.java) reads the owner's accepted event and the observer's synchronized `lastFireTime` component. No extra packets are required. The first observed value establishes a baseline on equip, reconnect and return to range. Repeated values do not start a second effect. If several updates arrive between rendered frames, only the latest timestamp is visible.

The world pass captures the main hand's camera-relative model matrix during the player draw. It samples the held rig's static sockets, then renders and emits once after entity rendering. The flash uses depth-tested local sheets without owner screen exposure. Smoke receives a world position and uses environmental light. Hidden, untracked and distant players outside 48 blocks produce no new effects. Missing transforms are discarded each frame. Changing view cannot replay an old burst.

### Projectile trails

Hold Rattler and run `/weaponfx trail` facing open space. A preview crosses the view five blocks ahead for one second. It runs locally without spawning a projectile. Use `/weaponfx` to see the current trail ID.

1. Open [tracer.fxproj](../art/vfx/rattler/tracer.fxproj) in `/photon_editor` and select **Tracer ribbon**.
2. Adjust **Color Over Trail** including alpha, **Width Over Trail**, or the material texture. The gradient runs from the oldest point to the head. Rattler starts with a transparent orange tail and a pale gold tip. **Time** retains four ticks of history. **Max Length** limits it to six blocks. **Length Fade** softens the cut at that limit.
3. Save the project, then use **File → Export → Export FX (Definition Only)** to replace [tracer.fx](../src/photon/resources/assets/roa/fx/rattler/tracer.fx). Run `./gradlew.bat processResources`, press F3+T and run `/weaponfx trail` again.

To assign a trail, put `tracer` alongside `effects` in the item profile. A trail-only profile keeps the built-in marker effects.

```json
{
  "version": 1,
  "tracer": "roa:rattler/tracer",
  "tracer_socket": "muzzle"
}
```

Use the rig’s logical socket name in `tracer_socket` (default `muzzle`). For example, Rattler maps `muzzle` to the `roa_muzzle` bone. The standalone preview shows the ribbon in open space. To check alignment, use the actual item.

During the launch tick the owner uses the animated hand socket after aim alignment and camera effects. Minecraft renders the hand after world particles, so RoA submits that initial ribbon in the hand pass using the world projection. F5 and other players use both the position and the local −Z axis of the held model’s socket. Author that axis along the barrel. The ribbon follows it for three blocks, then blends toward the tracked direction through nine blocks. The position offset in either view eases out from eight to 32 blocks. After the launch tick the reference pose stays fixed in world space as the camera or item moves. Late tracking, a missing socket or an unavailable owner falls back to the entity position.

The item ID travels with each tracked tracer and survives slot changes. Minecraft caps the motion components in its entity spawn packet. RoA includes the original visual displacement in the initial entity data so a diagonal launch keeps its direction. After that, the renderer uses the server position samples Minecraft already sends. No extra per-frame or per-tick effect packets are sent. [ProjectileRibbon](../src/photon/java/dev/ctrlneo/roa/photon/ProjectileRibbon.java) uses Photon’s CPU trail renderer with a local origin for precision. Keep one Trail Emitter in Window mode with positive time, zero start delay, a material and no timeline. The entity controls the lifetime and position. The adapter samples once per tick, interpolates the head per frame and limits history to 16 ticks.

[ProjectileTrails](../src/photon/java/dev/ctrlneo/roa/photon/ProjectileTrails.java) allows up to 64 ribbons on All or 24 on Decreased, including the preview. Minimal, hidden trails and a full Photon budget suppress new ribbons. `/weaponfx off`, missing or unsupported definitions, unknown tracer sockets and unbound items use simple particles when trails are visible. Each launch waits for its own hand draw or world socket before releasing the first segment, with one extra tick for a missed frame. A position jump over 16 blocks starts fresh. Entity removal, world unload and resource reload clear the relevant history.

### Block impacts and cooling decals

Hold Kettle or Rattler, look at a nearby block and run `/weaponfx impact`. This local preview reads the block under the crosshair and lists the material and effect IDs in chat. It leaves the block intact. Compare iron, oak planks, stone, glass, dirt and white wool. Wool uses the default.

**Edit a material in Photon**

1. In creative single-player, open `/photon_editor`. Start with [sparks.fxproj](../art/vfx/impact/sparks.fxproj) for metal or one of the other [impact projects](../art/vfx/impact).
2. Adjust burst count, cone angle, speed, gravity, size, color, UV animation and texture. Local +Y points away from the surface. Each definition supports one non-looping world-space particle emitter. Use the material's `fx` list for up to four simultaneous emitters, as stone does with dust and chips. World lighting applies to all debris.
3. Save the project and use **File → Export → Export FX (Definition Only)** to update the matching file in [fx/impact](../src/photon/resources/assets/roa/fx/impact). For example, `roa:impact/sparks` resolves to `assets/roa/fx/impact/sparks.fx`.
4. Run `./gradlew.bat processResources` from the repository root, press F3+T and repeat the preview.

**Assign materials and marks**

The item's `weapon_fx` file selects `"impacts": "roa:standard"`. Copy the [standard table](../src/photon/resources/assets/roa/impact_profiles/standard.json) to `assets/<namespace>/impact_profiles/<name>.json` and change that ID for an independent set. Material rules run in file order. The first matching block ID or `#namespace:tag` wins, then the required `default` handles the rest. For example, put this entry before the general wood rule to give birch a separate effect.

```json
"birch": {
  "match": ["minecraft:birch_planks", "#minecraft:birch_logs"],
  "fx": ["roa:impact/splinters", "roa:impact/dust"],
  "decal": "chip"
}
```

Omit `fx` for a mark alone, omit `decal` for particles alone, or omit both to suppress a material. The decal name refers to the same table's `decals` section. Its `texture` is the world-lit surface mark. Its optional `glow` is a separate full-bright mask tinted from `hot` to `ember`. The glow fades completely by `cool_ticks` and then stops drawing. It does not illuminate nearby blocks. Set `cool_ticks` to zero to disable the glow. `size` is in blocks. `lifetime_ticks` includes the final `fade_ticks`. There are 20 ticks per second. The [pixel masks and particle sheets](../src/photon/resources/assets/roa/textures/fx/impact) are ordinary PNGs.

**Multiplayer and limits**

The server sends one optional notification per block contact to supporting players within 48 blocks, including the source item, projectile ID, block state, face and local hit offset. Each client filters duplicate events, checks the loaded block and picks its own effects. No continuous synchronization is needed.

In `roa-client.toml`, `impactParticles` and `impactDecals` are independent. All, Decreased and Minimal particles allow 48, 16 and 0 simultaneous impact emitters respectively. The oldest marks are evicted at 24 per chunk or 192 total. Marks are clipped to the struck collision box and removed on expiry, block state change, chunk unload, world exit, resource reload or `/weaponfx off`.

### Preview commands

Hold a configured item in first person with the HUD visible. Run `/weaponfx` to list bindings and errors. Use `/weaponfx preview <name>` with tab completion to play an individual effect locally. Following previews skip the release delay. On Rattler the names are `flash`, `burst`, `cartridge`, `eject_smoke` and `residual`. Use `/weaponfx off` and `/weaponfx on` to compare with the default presentation. The original `/rattlerfx` commands remain available.

### Edit and preview

1. In creative single-player, run `/photon_editor` and open [muzzle_fire.fxproj](../art/vfx/rattler/muzzle_fire.fxproj) or [cartridge_eject.fxproj](../art/vfx/rattler/cartridge_eject.fxproj).
2. For the flash, select **Flame 1–3** or **Front burst** and edit the sprite, UV animation, size and color curves. Keep the four-frame strips at 4 × 1. The local +X axis points along the socket. Set Duration long enough to cover the entire burst.
3. For **Brass casing**, adjust the emitter transform to offset the model from the socket. Change the [OBJ mesh](../src/photon/resources/assets/roa/models/fx/rattler/cartridge.obj), material, spin, shape, speed, gravity, bounce or size curve. Use a single burst of one particle. Local +Y follows the ejection direction. Block collisions use Photon physics.
4. Save the project. Use **File → Export → Export FX (Definition Only)** to write the matching `.fx` to [fx/rattler](../src/photon/resources/assets/roa/fx/rattler). Run `./gradlew.bat processResources` from the repo root, then press F3+T in Minecraft and preview again. Saving the editor project alone does not update the running game.

The [sprites](../src/photon/resources/assets/roa/textures/fx/rattler) include a four-frame smoke strip, three four-frame flame strips, a front burst and a cartridge texture.

| Effect | Trigger | Behavior |
| --- | --- | --- |
| `muzzle_fire.fx` | `action_start` | Three animated sheets and a perpendicular front burst attached to the current hand pose |
| `cartridge_eject.fx` | `shell_eject` | One tumbling model particle that bounces off terrain and shrinks away |
| `muzzle_burst_smoke.fx` | `action_start` | Four puffs in an X facing the camera at birth |
| `cartridge_eject_smoke.fx` | `shell_eject` | Three translucent puffs that expand along the animated side socket's ejection direction |
| `muzzle_residue_smoke.fx` | Release after `action_start` | Wait 30 ticks and emit for 60 ticks. Resume firing to interrupt. Already emitted particles fade individually. |

[PhotonEffects](../src/photon/java/dev/ctrlneo/roa/photon/PhotonEffects.java) owns the release delay and playback lifetime. The first socket sample establishes a fixed world origin. Each hand pass converts the aligned socket through the hand and level projections. Only the emitter receives the new offset. Photon simulates in world space relative to that fixed origin. Subtracting the origin from the camera in double precision keeps sub-block detail far from spawn.

Use one non-looping world-space emitter per smoke, particle or cartridge file. World particles sample the Minecraft light map at their interpolated positions. Keep Fixed Light and Light Emission disabled in the editor to match gameplay. The adapter disables both overrides for world effects. Keep collision off for smoke. Cartridges support solid blocks only. The adapter recycles the oldest at 30 live cartridges on full quality or 10 on decreased. Level geometry can occlude these particles and the hand draws over them.

Flash layers are non-looping local particle emitters in Vertical render mode with one texture material each. Photon simulates the particles and generates vertices. RoA draws them in the selected pass. Only the first-person flash drives pre-HUD exposure from its alpha, `exposure_color`, `flashStrength` and `exposureStrength`. Custom Photon shaders and post-processing do not transfer to the hand pass. The socket adapter does not support FX timelines, trails or nested emitters. Projectile trails use the separate world binding above.

Run `./gradlew.bat checkMotionPeers --configuration-cache --parallel --max-workers=5` for the isolated two-client check. It checks the supplied layer and particle counts, repeated bottle releases, a cartridge impact, isolated previews, socket motion, expiry and cleanup. If you change the layer or particle counts, update the expected counts in [motion-checks.gradle](../gradle/motion-checks.gradle). Review `first-person-flash.png`, `kettle-vent.png`, `photon-*.png` and `rattler-shell.png` under `build/motion-checks/peers/`.

Add `-PphotonCapture` to the peer check to capture the Rattler sequence at night, one PNG per rendered game tick. The files start at `rattler-frame-108.png` in the same directory. Play the sequence at 20 fps.

## Remaining effects

Kettle, Rattler and Ferro have first-person effects, world effects, projectile trails and material impacts in the regular RoA build. Next, continue with [animator authoring](animator-authoring.md). [CtrlMotion distribution](animation-library.md) is a separate release track.

### 1. Third-person and multiplayer effects — implemented

See [world playback](#third-person-and-multiplayer-effects) for the profile format and runtime limitations. The [peer harness](../src/motionProbe/java/dev/ctrlneo/motionprobe/PeerClient.java) observes one first-person action, two shared F5 actions and one action outside the observer's range. It duplicates owner notifications, checks camera separation and switches slots before finishing. The expected result is three world flashes and three bursts per client, with no world cartridge or delayed plume. Look for `Observer-world-2.png` and `Owner-world-4.png` in the peer capture directory.

### 2. Projectile trails — implemented

See [projectile trails](#projectile-trails) for authoring and limits. The peer harness checks a local preview, projected tail alignment against the hand socket at different camera rotations, including ADS, and held model launches in both views. A teleport splits the test path. Both clients must draw and release each segment. The probe samples intermediate frames to check that the head follows the segment without accumulating render-frame history. Compare `hand-trail-hip-*.png`, `hand-trail-aim-*.png`, `hand-trail-fire-*.png` and consecutive `Observer-segment-*.png` frames in the peer capture directory.

### 3. Impact effects and decals — implemented

See [block impacts and cooling decals](#block-impacts-and-cooling-decals) for authoring. The Photon peer test sends duplicate contacts to a material wall, floor and ceiling. Compare `impact-4.png`, `impact-6.png` and `impact-21.png` in the peer capture directory. Use `./gradlew.bat runMotionClient` to compare the editor projects with the loaded definitions.

**Acceptance check.** Compare two materials and an unmapped block. Check floors, walls and ceilings, duplicate delivery and particle quality settings. Fade and evict decals on expiry, block replacement, chunk unload or budget pressure. Measure per-chunk and total client limits during repeated impacts.

### 4. Photon production integration

RoA requires **Photon and LDLib2** on both physical sides. Install them alongside AzureLib on the server and every client. The pinned NeoForge 1.21.1 builds are Photon 2.2.13 and LDLib2 2.2.51. Photon includes KilaGraph. CtrlMotion remains independent of both new dependencies.

**Implemented.** The normal Gradle build compiles `src/photon/java` and packages `src/photon/resources` as part of RoA. The external mods remain separate downloads. Only CtrlMotion is nested in the RoA jar. Editor projects stay in `art/vfx`. The `/weaponfx off` command selects simpler local visuals while all dependencies stay installed.

Run `./gradlew.bat build checkMotionRelease` for the bundle, packaged client, dedicated server and library compatibility checks. Run `./gradlew.bat checkMotionPeers --parallel --max-workers=5` separately for multiplayer.

#### Client effects settings

Edit `[visualEffects]` in `config/roa-client.toml` on the client. The existing `[accessibility]` switches still apply. For example, set `exposureStrength = 0.0` to keep the muzzle sprite without brightening the screen, or `impactGlowStrength = 0.0` to start with a cold scorch.

| Key | Default | Behavior |
| --- | --- | --- |
| `photonEffects` | true | `/weaponfx off` and `/weaponfx on` save this preference. Off selects the built-in hand effects and simple tracers, with no Photon world effects or impact marks. |
| `particleQuality` | AUTO | Follow Minecraft particles. REDUCED and MINIMAL can lower quality further. Minimal suppresses smoke, particles, cartridges and trails. Flash and decals have separate controls. |
| `exposureStrength` | 1.0 | Multiply the authored first-person screen gain by 0–1. |
| `maxCartridges` | 30 | Per weapon, 0–30. Reduced caps Photon at 10. Built-in caps are 24 and 8. |
| `showTrails` | true | Applies to ribbons and simple tracers. |
| `maxTrails` | 64 | 0–128 concurrent ribbons including the preview. Reduced caps at 24. Zero hides all trails. |
| `maxImpactEmitters` | 48 | 0–128 simultaneous bursts. Reduced caps at 16. |
| `maxDecals` / `maxDecalsPerChunk` | 192 / 24 | 0–512 total and 0–128 per chunk. Lowering these trims the oldest marks. Zero disables marks. |
| `decalLifetimeScale` | 1.0 | Multiply lifetime and final fade by 0.1–4. The authored cooling time stays fixed. |
| `impactGlowStrength` | 1.0 | Scale the opacity of the hot mask by 0–1. |

**Recovery checks.** The instrumented client deliberately loads a missing and a malformed `.fx` and an unknown socket. Warnings for those fixtures are expected. Each failed binding stops until reload while the healthy sibling remains usable. Invalid material tables retain their previous valid definition where available. Missing scorch or glow textures suppress only the affected visual. The packaged client also compares the 20 checked-in Photon projects with their exports. The regular peer run checks live budgets, block replacement, chunk unload and expiry.

#### Two-client benchmark

Run each command separately. Read `FX benchmark` in each client log or copy `build/motion-checks/peers/timings*.signal` before the next run.

```powershell
.\gradlew.bat checkMotionPeers --configuration-cache --parallel --max-workers=5 -PphotonBenchmark=builtin
.\gradlew.bat checkMotionPeers --configuration-cache --parallel --max-workers=5 -PphotonBenchmark=photon
```

The [benchmark](../src/motionProbe/java/dev/ctrlneo/motionprobe/EffectBenchmark.java) starts two fresh 854×480 clients with VSync off, All particles and a loopback GameTest server. After 50 warmup ticks, both players receive three Rattler shot cues, then 80 more at two-tick intervals. Each pair of shots adds a tracked tracer and a floor impact. The cold window covers the first 20 client ticks after the start signal, including first use. Sustained sampling starts on client tick 31 and ends at the server reload signal. Samples measure elapsed time between rendered frames. Both clients then reload resources with active effects and fire Rattler, Kettle and Ferro again.

Two runs per mode on Radeon 890M graphics, Java 21.0.8 and NeoForge 21.1.268. The second pair reversed the launch order and moved the separate decal limit check outside the timed run. Times are milliseconds per frame. Lower is better.

| Pair | Mode and client | Cold frames | Cold median / p95 | Sustained frames | Sustained median / p95 | Peak shells |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| 1 | Built-in owner | 74 | 9.43 / 28.60 | 1549 | 3.41 / 14.63 | 16 |
| 1 | Built-in observer | 75 | 9.85 / 27.26 | 1452 | 3.70 / 15.36 | 16 |
| 1 | Photon owner | 138 | 6.15 / 15.33 | 1698 | 3.94 / 10.99 | 18 |
| 1 | Photon observer | 141 | 5.91 / 15.70 | 1757 | 3.81 / 10.49 | 18 |
| 2 | Photon owner | 169 | 4.89 / 11.91 | 2174 | 3.10 / 8.19 | 18 |
| 2 | Photon observer | 155 | 4.77 / 14.33 | 2259 | 2.98 / 7.76 | 18 |
| 2 | Built-in owner | 314 | 2.37 / 7.76 | 3205 | 1.78 / 8.19 | 16 |
| 2 | Built-in observer | 316 | 2.50 / 7.08 | 3023 | 1.86 / 8.19 | 16 |

Keep Photon enabled with AUTO and the existing full-quality caps. Within each pair, Photon added 0.11–1.32 ms to the sustained median. Its sustained p95 stayed below 11 ms in both runs. Both clients shared one GPU and startup load varied considerably. These samples cannot predict performance with shaders, higher resolutions or crowded servers. The separate decal test inserts 324 contacts across nine chunks to exercise the full 192-mark limit.

See [NeoForge's particle documentation](https://docs.neoforged.net/docs/1.21.1/resources/client/particles/) for client providers and sprites.
