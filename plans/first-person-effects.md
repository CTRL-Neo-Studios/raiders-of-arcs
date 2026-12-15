# RoA first-person visual effects

The first milestone covers the local first-person flash and smoke puff for Kettle and Rattler. The [authoring and accessibility controls](../README.md#first-person-visual-effects) allow per-rig placement and separate visual preferences.

The `fire` layer's `action_start` cue selects an animated socket from the same frame as the pose. [FirstPersonEffects](../src/main/java/dev/ctrlneo/roa/foundation/client/renderer/FirstPersonEffects.java) reads its position after view alignment and item motion, then submits a short emissive sprite and square rays after AzureLib finishes drawing. A second draw of the same sample cannot submit another flash or puff.

The world pass records the current projection and view before Minecraft changes the projection for the hand. The renderer projects the anchor through the hand projection, then unprojects through the combined world matrices and adds the camera position. The vanilla particle engine takes ownership at that point. New item selections, resource reloads and hidden views discard pending visuals.

The [peer test](../src/motionProbe/java/dev/ctrlneo/motionprobe/PeerClient.java) duplicates the action notification, checks the local effect and saves `first-person-flash.png` under `build/motion-checks/peers/`. The headless projection check covers three aspect ratios and two zoom weights. The current observer only sees the normal third-person pose. Observer effects need a separate world-space attachment and event path.

## Remaining effects

The next first-person milestone is shell visuals. Trails and decals depend on world events. Keep gameplay authority and observer networking separate from local animation cues.

| Effect | Suggested implementation | Lifetime and cost |
| --- | --- | --- |
| Observer flash and smoke | Resolve the animated marker on the observer's world model when an accepted action arrives. | Deduplicate by action identity and respect particle settings. |
| Shells | Spawn small, spinning client-side meshes from a second marker. | Cap active instances and recycle the oldest. Skip collision work at a distance. |
| Trails | Keep recent positions of visible tracer entities and render a fading ribbon with an interpolated endpoint. | Limit samples per trail and clear history on teleport or removal. |
| Decals | Draw a small surface-aligned quad at a confirmed block hit. Offset it slightly to avoid flickering. | Fade and evict by age, block change, chunk unload or per-chunk limit. |

## Future world event flow

1. Use one accepted action to start the local and observer effects. Deduplicate by action identity. Keep rendering side effects out of repeated model passes.
2. Keep separate first-person and world-space marker transforms. Minecraft's hand and world projections can have different fields of view. Test the handoff while changing zoom and turning quickly.
3. Reuse existing projectile positions for trails. `BulletEntity` already contains flame and impact smoke helpers. Check which clients receive the impact before adding decals. If needed, send one compact block-hit event to nearby clients with the face and position.
4. Simulate the rest on each client. Avoid packets for individual particles, shell bounces or decal fades. Clear all transient effects on world change.

See [NeoForge's particle documentation](https://docs.neoforged.net/docs/1.21.1/resources/client/particles/) for client providers and sprites.
