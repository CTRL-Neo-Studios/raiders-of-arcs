# RoA first-person visual effects

The first milestone covers the local first-person flash and smoke puff for Kettle and Rattler. The [authoring and accessibility controls](../README.md#first-person-visual-effects) allow per-rig placement and separate visual preferences.

The `fire` layer's `action_start` cue selects an animated socket from the same frame as the pose. [FirstPersonEffects](../src/main/java/dev/ctrlneo/roa/foundation/client/renderer/FirstPersonEffects.java) reads its position after view alignment and item motion, then submits a short emissive sprite and square rays after AzureLib finishes drawing. A second draw of the same sample cannot submit another flash or puff.

The world pass records the current projection and view before Minecraft changes the projection for the hand. The renderer projects the anchor through the hand projection, then unprojects through the combined world matrices and adds the camera position. The vanilla particle engine takes ownership at that point. New item selections, resource reloads and hidden views discard pending visuals.

The [peer test](../src/motionProbe/java/dev/ctrlneo/motionprobe/PeerClient.java) duplicates the action notification, checks the local effect and saves `first-person-flash.png` under `build/motion-checks/peers/`. The headless projection check covers three aspect ratios and two zoom weights. The current observer only sees the normal third-person pose. Observer effects need a separate world-space attachment and event path.

## Ejected shells

Kettle and Rattler use a second marker, `shell_eject`, bound to an empty animated group. Rattler's group follows its moving slider. The renderer unprojects two points from the aligned and animated socket to get a world position and a direction. The flash can expire before a shell appears. Each effect has independent timing and accessibility controls.

[Shells](../src/main/java/dev/ctrlneo/roa/foundation/client/renderer/Shells.java) advances in half-tick steps and interpolates for rendering. One playback owns up to 24 shells and reuses the oldest at capacity. A shell lasts 32 ticks. Collision checks stop beyond six blocks and shells beyond twelve blocks are discarded. [ShellRenderer](../src/main/java/dev/ctrlneo/roa/foundation/client/renderer/ShellRenderer.java) batches the faceted meshes in the world pass with local lighting. The owner sees them in first person only. Switching items, hiding the rig or reloading resources clears them.

`checkAnimationPlayback` covers duplicate cues, fixed-step motion, settling, expiry and the budget. `checkMotionPeers` captures `first-person-shell.png` and `rattler-shell.png` under `build/motion-checks/peers/` and checks owner-only delivery.

## Rattler Photon prototype

Run `./gradlew.bat -PphotonPrototype runClient` with Java 21. This adds Photon 2.2.13 and LDLib2 2.2.51 to the development run. Normal runs and published jars omit the adapter, effect and dependencies. CtrlMotion has no Photon dependency.

Hold Rattler in first person with the HUD visible, first-person smoke enabled and particle quality above Minimal.

- `/rattlerfx preview` requests one puff from the next rendered muzzle socket. It sends no gameplay action.
- `/rattlerfx off` and `/rattlerfx on` switch between vanilla and Photon for both previews and the existing `action_start` marker. Run `/rattlerfx` to see the selected backend and burst count.
- `/photon_editor` opens the editor in creative single-player. Export a definition to [muzzle_burst_smoke.fx](../src/photon/resources/assets/roa/fx/rattler/muzzle_burst_smoke.fx), run `./gradlew.bat -PphotonPrototype processPhotonResources`, then press F3+T. Keep any new textures in the same resource pack. The default burst uses four particles and Minecraft's generic smoke sprite.

The adapter takes a snapshot after hand alignment and converts it through the hand and level projections. The world-space puff stays behind when the camera moves. Photon simulates near zero and the render pass subtracts the socket origin from the camera in double precision. This keeps sub-block detail even in a GameTest world millions of blocks from spawn.

This experiment supports one non-looping billboard emitter at the origin without a timeline. Stick to local particle behavior. Collision, world queries, attached effects and multi-emitter graphs are outside the prototype. Level geometry can occlude smoke and the hand draws over it. Kettle, flashes and shells keep their existing renderers.

Run `./gradlew.bat -PphotonPrototype checkMotionPeers --configuration-cache --parallel --max-workers=5` for the isolated two-client check. The bundled fixture expects four particles per burst. It checks three Photon previews, one vanilla preview and one animation cue. Inspect `photon-hip.png`, `photon-aim.png`, `photon-sprint.png`, `photon-off.png` and `rattler-shell.png` under `build/motion-checks/peers/`.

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
