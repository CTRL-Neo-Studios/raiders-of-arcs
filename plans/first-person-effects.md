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

Run `./gradlew.bat -PphotonPrototype runClient` with Java 21. This adds Photon 2.2.13 and LDLib2 2.2.51 to the development run. Normal runs and published jars omit the adapter, effects and dependencies. CtrlMotion has no Photon dependency.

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

### Kettle steam

[Kettle's profile](../src/photon/resources/assets/roa/weapon_fx/kettle.json) uses four white flash layers and a pale tracer. On flash bindings, `exposure_color` controls how much each screen color channel brightens in first person. Kettle uses equal channels (`#1c1c1c`). Rattler uses the warm default (`#281608`). Edit the flash sprites and gradients in Photon to change the flash itself. Kettle shares Rattler's cartridge model and has its own ejection smoke.

The opening steam burst lasts 8–13 ticks at 53% initial opacity. The residual emitter starts 30 ticks after release and follows the muzzle for 70 ticks. Each wisp starts at 35% opacity and drifts independently for 18–26 ticks. Smoke receives world lighting.

The [Kettle rig](../src/main/resources/assets/roa/ctrlmotion/rigs/kettle.json) fires `bottle_release` at 0.8 seconds in `weapon.reload`. The `bottle_nozzle` socket follows `compressed_air_bottle`. Move its child `roa_bottle_nozzle` in Blockbench to change the origin. The six-particle burst plays once in first person, where the bottle removal is animated.

1. Hold Kettle and run `/weaponfx preview bottle_steam` for the isolated puff. Reload to judge timing. Try `/weaponfx preview burst`, `/weaponfx preview residual` and `/weaponfx trail` for the other previews.
2. In creative single-player, open a [Kettle project](../art/vfx/kettle) with `/photon_editor`. Save the project and use **File → Export → Export FX (Definition Only)** to replace the matching [Kettle definition](../src/photon/resources/assets/roa/fx/kettle).
3. Run `./gradlew.bat -PphotonPrototype processPhotonResources` and press F3+T. Include `processResources` if you changed the rig or geometry too.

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
3. Save the project, then use **File → Export → Export FX (Definition Only)** to replace [tracer.fx](../src/photon/resources/assets/roa/fx/rattler/tracer.fx). Run `./gradlew.bat -PphotonPrototype processPhotonResources`, press F3+T and run `/weaponfx trail` again.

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

[ProjectileTrails](../src/photon/java/dev/ctrlneo/roa/photon/ProjectileTrails.java) allows up to 64 ribbons on All or 24 on Decreased, including the preview. Minimal, `/weaponfx off`, missing or unsupported definitions, no binding and excess trails use the original particle path. A position jump over 16 blocks starts fresh. Entity removal, world unload and resource reload clear the relevant history.

### Preview commands

Hold a configured item in first person with the HUD visible. Run `/weaponfx` to list bindings and errors. Use `/weaponfx preview <name>` with tab completion to play an individual effect locally. Following previews skip the release delay. On Rattler the names are `flash`, `burst`, `cartridge`, `eject_smoke` and `residual`. Use `/weaponfx off` and `/weaponfx on` to compare with the default presentation. The original `/rattlerfx` commands remain available.

### Edit and preview

1. In creative single-player, run `/photon_editor` and open [muzzle_fire.fxproj](../art/vfx/rattler/muzzle_fire.fxproj) or [cartridge_eject.fxproj](../art/vfx/rattler/cartridge_eject.fxproj).
2. For the flash, select **Flame 1–3** or **Front burst** and edit the sprite, UV animation, size and color curves. Keep the four-frame strips at 4 × 1. The local +X axis points along the socket. Set Duration long enough to cover the entire burst.
3. For **Brass casing**, adjust the emitter transform to offset the model from the socket. Change the [OBJ mesh](../src/photon/resources/assets/roa/models/fx/rattler/cartridge.obj), material, spin, shape, speed, gravity, bounce or size curve. Use a single burst of one particle. Local +Y follows the ejection direction. Block collisions use Photon physics.
4. Save the project. Use **File → Export → Export FX (Definition Only)** to write the matching `.fx` to [fx/rattler](../src/photon/resources/assets/roa/fx/rattler). Run `./gradlew.bat -PphotonPrototype processPhotonResources` from the repo root, then press F3+T in Minecraft and preview again. Saving the editor project alone does not update the running game.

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

Flash layers are non-looping local particle emitters in Vertical render mode with one texture material each. Photon simulates the particles and generates vertices. RoA draws them in the selected pass. Only the first-person flash drives pre-HUD exposure from its alpha, `exposure_color` and `flashStrength`. Custom Photon shaders and post-processing do not transfer to the hand pass. The socket adapter does not support FX timelines, trails or nested emitters. Projectile trails use the separate world binding above. Default builds keep the original presentation.

Run `./gradlew.bat -PphotonPrototype checkMotionPeers --configuration-cache --parallel --max-workers=5` for the isolated two-client check. It checks the supplied layer and particle counts, repeated bottle releases, a cartridge impact, isolated previews, socket motion, expiry and cleanup. If you change the layer or particle counts, update the expected counts in [motion-checks.gradle](../gradle/motion-checks.gradle). Review `first-person-flash.png`, `kettle-vent.png`, `photon-*.png` and `rattler-shell.png` under `build/motion-checks/peers/`.

Add `-PphotonCapture` to the peer check to capture the Rattler sequence at night, one PNG per rendered game tick. The files start at `rattler-frame-108.png` in the same directory. Play the sequence at 20 fps.

## Remaining effects

Kettle and Rattler have first-person effects, world effects and projectile trails in the Photon prototype. Impact effects and decals are next, followed by the production decision. After the production decision, continue with [animator authoring](animator-authoring.md). [CtrlMotion distribution](animation-library.md) is a separate release track.

### 1. Third-person and multiplayer effects — implemented in the prototype

See [world playback](#third-person-and-multiplayer-effects) for the profile format and runtime limitations. The [peer harness](../src/motionProbe/java/dev/ctrlneo/motionprobe/PeerClient.java) observes one first-person action, two shared F5 actions and one action outside the observer's range. It duplicates owner notifications, checks camera separation and switches slots before finishing. The expected result is three world flashes and three bursts per client, with no world cartridge or delayed plume. Look for `Observer-world-2.png` and `Owner-world-4.png` in the peer capture directory.

### 2. Projectile trails — implemented in the prototype

See [projectile trails](#projectile-trails) for authoring and limits. The peer harness checks a local preview, projected tail alignment against the hand socket at different camera rotations, including ADS, and held model launches in both views. A teleport splits the test path. Both clients must draw and release each segment. The probe samples intermediate frames to check that the head follows the segment without accumulating render-frame history. Compare `hand-trail-hip-*.png`, `hand-trail-aim-*.png`, `hand-trail-fire-*.png` and consecutive `Observer-segment-*.png` frames in the peer capture directory.

### 3. Impact effects and decals

Map confirmed block impacts to material-specific particle effects with a default fallback. First check which clients receive position and face information. If needed, send one compact impact notification to nearby clients. Render a small quad aligned to the face with a slight offset to avoid flicker. Keep particles and decals independently configurable.

**Acceptance check.** Compare two materials and an unmapped block. Check floors, walls and ceilings, duplicate delivery and particle quality settings. Fade and evict decals on expiry, block replacement, chunk unload or budget pressure. Measure per-chunk and total client limits during repeated impacts.

### 4. Photon production integration

Decide whether Photon should be required, optional or remain a development prototype. Compare installation cost, supported editor features, frame time and compatibility with a dedicated server. Keep Photon dependencies outside CtrlMotion. Record the decision before changing packaging.

If adopted, check visual parity for Kettle and Rattler before removing redundant prototype code. Retain the built-in path wherever the chosen dependency policy needs it.

**Acceptance check.** Test packaged clients and a dedicated server, including every supported dependency combination. Verify both weapons, F3+T, missing resources and the documented fallback. Repeat the owner and observer checks under load.

See [NeoForge's particle documentation](https://docs.neoforged.net/docs/1.21.1/resources/client/particles/) for client providers and sprites.
