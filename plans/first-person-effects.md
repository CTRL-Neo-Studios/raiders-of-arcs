# Visual effects proposal

Start with a short flash and a smoke puff. Together they test the most important distinction for the renderer. The flash follows a moving model each frame. The puff starts at a sampled position and then drifts independently in the world.

| Effect | Suggested implementation | Lifetime and cost |
| --- | --- | --- |
| Flash | Draw a full-bright textured quad at an animated marker in the item pass. Use the same event for the observer's world model. | Expire by elapsed time. Draw once per view even if a render layer repeats. |
| Smoke | Capture the marker once, convert to world space and emit a few translucent particles. | Respect particle settings and distance. |
| Shells | Spawn small, spinning client-side meshes from a second marker. | Cap active instances and recycle the oldest. Skip collision work at a distance. |
| Trails | Keep recent positions of visible tracer entities and render a fading ribbon with an interpolated endpoint. | Limit samples per trail and clear history on teleport or removal. |
| Decals | Draw a small surface-aligned quad at a confirmed block hit. Offset it slightly to avoid flickering. | Fade and evict by age, block change, chunk unload or per-chunk limit. |

## Event flow

1. Use one accepted action to start the local and observer effects. Deduplicate by action identity. Keep rendering side effects out of repeated model passes.
2. Keep separate first-person and world-space marker transforms. Minecraft's hand and world projections can have different fields of view. Test the handoff while changing zoom and turning quickly.
3. Reuse existing projectile positions for trails. `BulletEntity` already contains flame and impact smoke helpers. Check which clients receive the impact before adding decals. If needed, send one compact block-hit event to nearby clients with the face and position.
4. Simulate the rest on each client. Avoid packets for individual particles, shell bounces or decal fades. Clear all transient effects on world change.

See [NeoForge's particle documentation](https://docs.neoforged.net/docs/1.21.1/resources/client/particles/) for client providers and sprites.
