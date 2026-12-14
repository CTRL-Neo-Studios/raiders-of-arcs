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
| Reload | Synchronized item state | Blend into the first frame and release the last visible pose. Repeated sequences stay at full weight. |
| Aim socket | First-person renderer | Centers the animated pivot as aim increases, yielding to reload |
| Item kick | First-person renderer | Independent impulse applied to the whole rig after fitting |

Camera kick applies frame-sampled changes to player look. The evaluated `roa_camera` rotation adds a visual layer. Each impulse has its own clock, and switching slots releases the old model while the camera finishes recovering. ADS sends a boolean when intent changes and observers read the synchronized item flag. Local poses never send clip names. Only fire uses an AzureLib action message.

## Multiplayer interruption coverage

Run `gradlew.bat checkMotionPeers --configuration-cache --parallel --max-workers=5` separately from the release checks. This uses two packaged clients and a loopback GameTest server. The [test script and observations](../sidenotes/animation-playtests.md) cover rapid taps, sprint into aim, blocked aim during reload, slot changes between identical items, cancellation, completion, added latency and reconnecting mid-action.

## Reload timing

The server records the main sequence start in `reload_start_time`. The first sequence keeps the original four-tick lead time. Each subsequent sequence gets a fresh start and round count. Completion or cancellation sets the timestamp to the exit start and clears the active flag. An inactive zero timestamp means idle. On completion, the final round count identifies the clip for observers who first see the item during the fade. The saved and network field layout is unchanged. The server item tick owns inventory updates.

Both views use game time plus partial ticks. During the lead time the client blends toward the first frame of the main clip. At completion it fades from the last frame. An interrupted reload fades from the last sampled frame and weight, even partway through the entrance. The client setting `actionBlendSeconds` controls both fades (default 0.10 s, range 0 to 0.20 s). Zero gives an immediate cut. This setting never changes server timing.

CtrlMotion maps the sequence duration onto the authored clip. If the clock moves backward, the current pose holds until time catches up. If a sequence ends before the next stack update, its last frame holds. Late observers skip expired phases. Missing clips release the layer.

## Next changes

1. **Extend socket support to attachments.** Kettle has a positional `roa_aim` under the animated body. Rattler uses the authored fallback. Define forward and up axes plus an eye offset for future attachment rigs. Resolve an attachment override first, then the base socket, then the authored pose. Verify right and left views and compare framing at multiple aspect ratios. The current attachment schema needs an optic slot, persistence and UI.
2. **Prototype hand fitting on a second rig.** Start with a named hand target and a wrist offset. Test AzureLib's IK facilities on a segmented test arm before changing the existing single-piece Minecraft arms. Fade target influence to zero during authored hand motion. Keep the original arm tracks available for comparison.
3. **Expand preview controls.** Add a continuous aim/sprint blend preview and a socket overlay. Compare frames at weights 0, 0.5 and 1 with the in-game render. Keep settings scoped to the open project and avoid writing preview changes into the model.

## Checks to keep

- Build both a freshly exported and a sorted file. Compare numeric values and verify every parsed duration is nonnegative.
- Repeat rapid reversals at different frame rates. Check that FOV and the visible pose arrive together and interrupted loops keep their phase.
- Count messages on a dedicated server. Drawing, sprinting and returning to idle should produce no RoA animation requests. Measure observer traffic separately from owner input.
