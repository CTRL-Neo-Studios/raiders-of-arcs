# First-person animation roadmap

The next weapon should need one idle loop, an optional sprint loop, an aim pose and its action clips. Changing direction during a blend should always start from what the player can see.

## Current runtime

| Layer, in evaluation order | Source | Behavior |
| --- | --- | --- |
| Idle | Client | Continuous breathing under other poses |
| Sprint | Client | Four ticks from rest to full weight, reversible every tick |
| Aim | Client | Shares eased progress with FOV and uses the item's ADS duration |
| Draw | Local selection | Plays once and yields to movement and aim |
| Action | Server acceptance | Overrides keyed channels while active, then exposes the current pose |

The camera follows the evaluated root group. The server handles gameplay. ADS sends a boolean when intent changes and observers read the synchronized item flag. Local poses never send clip names. Fire and reload still use AzureLib action messages. Existing reload entrance and exit clips remain active.

## Next changes

1. **Test interruptions with two clients.** Check quick taps, sprint into aim, toggle aim during reload, cancel mid-clip, change slots between two copies, reconnect and join during an action. Log action starts and item identity on both clients. Check that the pose returns without a stale camera, held final frame or duplicate start. Repeat with latency before changing the protocol again.
2. **Move reload playback onto the synchronized clock.** Use the existing reload start tick and sequence count. Seek into a late clip using elapsed ticks divided by gameplay duration, scaled to the authored length. Handle a new sequence even when it reuses the same clip. Compare both paths in tests, then remove phase dispatch together with its client consumer. Keep inventory changes server-only.
3. **Add an aim socket contract.** Prototype an empty child group named `roa_aim` under the animated body. Define its local forward/up axes and eye offset in Blockbench. Resolve an attachment override first, then the base socket, then the authored aim pose. Fit the item root after sampling animation and weight the correction by the same aim curve as FOV. Keep camera motion independent. Verify right and left views and compare the projected anchor at multiple aspect ratios. The current attachment schema has no optic slot, so persistence and UI need a separate change.
4. **Prototype hand fitting on a second rig.** Start with a named hand target and a wrist offset. Test AzureLib's IK facilities on a segmented test arm before changing the existing single-piece Minecraft arms. Fade target influence to zero during authored hand motion. Keep the original arm tracks available for comparison.
5. **Expand preview controls.** Add a continuous aim/sprint blend preview and a socket overlay. Compare frames at weights 0, 0.5 and 1 with the in-game render. Keep settings scoped to the open project and avoid writing preview changes into the model.

## Checks to keep

- Build both a freshly exported and a sorted file. Compare numeric values and verify every parsed duration is nonnegative.
- Repeat rapid reversals at different frame rates. Check that FOV and the visible pose arrive together and interrupted loops keep their phase.
- Count messages on a dedicated server. Drawing, sprinting and returning to idle should produce no RoA animation requests. Measure observer traffic separately from owner input.
