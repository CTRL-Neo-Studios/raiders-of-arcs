# First-person animation roadmap

The next weapon should need one idle loop, an optional sprint loop, an aim pose and its action clips. Changing direction during a blend should always start from what the player can see.

The [bundled animation library plan](animation-library.md) defines how to give the reusable runtime its own namespace and publish it independently later. Keep new clip names, item rules and networking in RoA profiles and adapters.

## Current runtime

| Layer, in evaluation order | Source | Behavior |
| --- | --- | --- |
| Idle | Client | Continuous breathing under other poses |
| Sprint | Client | Reversible damped blend, 0.22 seconds by default |
| Aim | Client | Shares damped progress with FOV and sensitivity |
| Draw | Local selection | Plays once and yields to movement and aim |
| Fire | Server acceptance | First-person detail tracks or full third-person clip |
| Reload | Server acceptance | Fades in on entrance and out on exit |
| Aim socket | First-person renderer | Centers the animated pivot as aim increases, yielding to reload |
| Item kick | First-person renderer | Independent impulse applied to the whole rig after fitting |

Camera kick applies frame-sampled changes to player look. The evaluated `roa_camera` rotation adds a visual layer. Each impulse has its own clock, and switching slots releases the old model while the camera finishes recovering. ADS sends a boolean when intent changes and observers read the synchronized item flag. Local poses never send clip names. Fire and reload still use AzureLib action messages.

## Next changes

1. **Test interruptions with two clients.** Check quick taps, sprint into aim, toggle aim during reload, cancel mid-clip, change slots between two copies, reconnect and join during an action. Log action starts and item identity on both clients. Check that the pose returns without a stale camera, held final frame or duplicate start. Repeat with latency before changing the protocol again.
2. **Move reload playback onto the synchronized clock.** Use the existing reload start tick and sequence count. Seek into a late clip using elapsed ticks divided by gameplay duration, scaled to the authored length. Handle a new sequence even when it reuses the same clip. Compare both paths in tests, then remove phase dispatch together with its client consumer. Keep inventory changes server-only.
3. **Extend socket support to attachments.** Kettle has a positional `roa_aim` under the animated body. Rattler uses the authored fallback. Define forward and up axes plus an eye offset for future attachment rigs. Resolve an attachment override first, then the base socket, then the authored pose. Verify right and left views and compare framing at multiple aspect ratios. The current attachment schema needs an optic slot, persistence and UI.
4. **Prototype hand fitting on a second rig.** Start with a named hand target and a wrist offset. Test AzureLib's IK facilities on a segmented test arm before changing the existing single-piece Minecraft arms. Fade target influence to zero during authored hand motion. Keep the original arm tracks available for comparison.
5. **Expand preview controls.** Add a continuous aim/sprint blend preview and a socket overlay. Compare frames at weights 0, 0.5 and 1 with the in-game render. Keep settings scoped to the open project and avoid writing preview changes into the model.

## Checks to keep

- Build both a freshly exported and a sorted file. Compare numeric values and verify every parsed duration is nonnegative.
- Repeat rapid reversals at different frame rates. Check that FOV and the visible pose arrive together and interrupted loops keep their phase.
- Count messages on a dedicated server. Drawing, sprinting and returning to idle should produce no RoA animation requests. Measure observer traffic separately from owner input.
