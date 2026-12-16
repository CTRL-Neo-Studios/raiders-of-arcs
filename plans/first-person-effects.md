# RoA first-person visual effects

The first milestone covers the local first-person flash and smoke puff for Kettle and Rattler. The [authoring and accessibility controls](../README.md#first-person-visual-effects) allow per-rig placement and separate visual preferences.

The `fire` layer's `action_start` cue selects an animated socket from the same frame as the pose. [FirstPersonEffects](../src/main/java/dev/ctrlneo/roa/foundation/client/renderer/FirstPersonEffects.java) reads its position after view alignment and item motion, then submits a short emissive sprite and square rays after AzureLib finishes drawing. A second draw of the same sample cannot submit another flash or puff.

The world pass records the current projection and view before Minecraft changes the projection for the hand. The renderer projects the anchor through the hand projection, then unprojects through the combined world matrices and adds the camera position. The vanilla particle engine takes ownership at that point. New item selections, resource reloads and hidden views discard pending visuals.

The [peer test](../src/motionProbe/java/dev/ctrlneo/motionprobe/PeerClient.java) duplicates the action notification, checks the local effect and saves `first-person-flash.png` under `build/motion-checks/peers/`. The headless projection check covers three aspect ratios and two zoom weights. The current observer only sees the normal third-person pose. Observer effects need a separate world-space attachment and event path.

## Ejected shells

Kettle and Rattler use a second marker, `shell_eject`, bound to an empty animated group. Rattler's group follows its moving slider. The renderer unprojects two points from the aligned and animated socket to get a world position and a direction. The flash can expire before a shell appears. Each effect has independent timing and accessibility controls.

[Shells](../src/main/java/dev/ctrlneo/roa/foundation/client/renderer/Shells.java) advances in half-tick steps and interpolates for rendering. One playback owns up to 24 shells and reuses the oldest at capacity. A shell lasts 32 ticks. Collision checks stop beyond six blocks and shells beyond twelve blocks are discarded. [ShellRenderer](../src/main/java/dev/ctrlneo/roa/foundation/client/renderer/ShellRenderer.java) batches the faceted meshes in the world pass with local lighting. The owner sees them in first person only. Switching items, hiding the rig or reloading resources clears them.

`checkAnimationPlayback` covers duplicate cues, fixed-step motion, settling, expiry and the budget. `checkMotionPeers` captures `first-person-shell.png` and `rattler-shell.png` under `build/motion-checks/peers/` and checks owner-only delivery.

## Photon effect profiles

Run `./gradlew.bat -PphotonPrototype runClient` with Java 21. This adds Photon 2.2.13 and LDLib2 2.2.51 to the development run. Normal runs and published jars omit the adapter, effects and dependencies. CtrlMotion has no Photon dependency.

### Assign effects to an item

Add `src/photon/resources/assets/<namespace>/weapon_fx/<item-path>.json` using the registered item ID. For example, `roa:rattler` uses [weapon_fx/rattler.json](../src/photon/resources/assets/roa/weapon_fx/rattler.json). Each entry connects a CtrlMotion marker to a logical socket from the [rig](../src/main/resources/assets/roa/ctrlmotion/rigs/rattler.json) and a Photon definition. The same definition can be shared by many items.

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

Flash layers are non-looping local particle emitters in Vertical render mode with one texture material each. Photon simulates the particles and generates vertices. RoA submits them as emissive hand geometry and drives the warm pre-HUD exposure from their alpha and `flashStrength`. Custom Photon shaders and post-processing do not transfer to the hand pass. The prototype does not support FX timelines, trails or nested emitters. Kettle and default builds keep the original presentation.

Run `./gradlew.bat -PphotonPrototype checkMotionPeers --configuration-cache --parallel --max-workers=5` for the isolated two-client check. It checks the supplied layer and particle counts, a cartridge impact, both isolated previews, socket motion, expiry and cleanup. If you change the layer or particle counts, update the expected counts in [motion-checks.gradle](../gradle/motion-checks.gradle). Review `photon-*.png` and `rattler-shell.png` under `build/motion-checks/peers/`.

Add `-PphotonCapture` to the peer check to capture the Rattler sequence at night, one PNG per rendered game tick. The files start at `rattler-frame-108.png` in the same directory. Play the sequence at 20 fps.

## Remaining effects

Trails and decals depend on world events. Keep gameplay authority and observer networking separate from local animation cues.

| Effect | Suggested implementation | Lifetime and cost |
| --- | --- | --- |
| Observer flash and smoke | Resolve the animated marker on the observer's world model when an accepted action arrives. | Deduplicate by action identity and respect particle settings. |
| Trails | Keep recent positions of visible tracer entities and render a fading ribbon with an interpolated endpoint. | Limit samples per trail and clear history on teleport or removal. |
| Decals | Draw a small surface-aligned quad at a confirmed block hit. Offset it slightly to avoid flickering. | Fade and evict by age, block change, chunk unload or per-chunk limit. |

## Future world event flow

1. Use one accepted action to start the local and observer effects. Deduplicate by action identity. Keep rendering side effects out of repeated model passes.
2. Keep separate first-person and world-space marker transforms. Minecraft's hand and world projections can have different fields of view. Test the handoff while changing zoom and turning quickly.
3. Reuse existing projectile positions for trails. `BulletEntity` already contains flame and impact smoke helpers. Check which clients receive the impact before adding decals. If needed, send one compact block-hit event to nearby clients with the face and position.
4. Simulate the rest on each client. Avoid packets for individual particles, shell bounces or decal fades. Clear all transient effects on world change.

See [NeoForge's particle documentation](https://docs.neoforged.net/docs/1.21.1/resources/client/particles/) for client providers and sprites.
