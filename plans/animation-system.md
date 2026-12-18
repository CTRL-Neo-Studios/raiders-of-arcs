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
| Fire | Owner event after server acceptance | One `weapon.fire` clip for hip and aim, restricted to detail tracks |
| Reload | Synchronized item state | Blend into the first frame and release the last visible pose. Repeated sequences stay at full weight. |
| Hand targets | Client pose modifiers | Fit each wrist after clip sampling. Draw and reload reduce the weight of both hands. |
| Aim socket | First-person renderer | Tries an optic, an oriented host socket and then the positional pivot. Yields to reload. |
| Item kick | First-person renderer | Independent impulse applied to the whole rig after fitting |

Camera kick applies frame-sampled changes to player look. The evaluated `roa_camera` rotation adds a visual layer. Each impulse has its own clock, and switching slots releases the old model while the camera finishes recovering. ADS sends a boolean when intent changes and observers read the synchronized item flag. Local poses never send clip names. The owner receives one `roa:shot_motion` notification per accepted shot. It carries the stack ID, server sequence and impulse values. The client checks the active identity and uses local receipt time for visual playback. The detail layer uses the latest shot, while each accepted event contributes its own impulse. Draw uses the selection ID on a separate channel. Reload remains a continuous sample of synchronized state so a late first-person view can join it in progress.

## Frame evaluation

[ItemCameraMotion](../src/main/java/dev/ctrlneo/roa/foundation/client/ItemCameraMotion.java) starts a frame before Minecraft renders the world. The selected playback dispatches due events, evaluates impulses, blends the pose and reads the animated camera bone after hand fitting. The world and hand FOV use the same zoom multiplier. The hand renderer reuses the evaluated model, including socket transforms. It skips the second controller update when the animator already sampled that frame. RoA keeps camera motion strength, player rotation and gameplay decisions on the host side.

## View separation

[GunAnimationStateManager](../src/main/java/dev/ctrlneo/roa/foundation/client/GunAnimationStateManager.java) binds each local hand to a [CtrlMotion playback instance](animation-library.md#small-public-api) on the player tick. Stack copies with the same AzureLib ID preserve the pose. A new ID in the same hotbar slot starts a new selection. A temporary ID can become persistent during the initial inventory sync. A copied stack with a duplicate ID in the other hand gets a separate render-only identity.

Aim, sprint, draw and authored camera samples follow the main-hand instance. The camera consumes a sample only when its source is still selected. Switching away releases the outgoing item and its animator. Changing camera perspective alone keeps the selection alive. Player replacement, level unload and disconnect clear local playback.

Only first-person hand passes evaluate item animations. In third person, the static item follows the player model. The player uses the crossbow hold at rest and while aiming. Sprint or reload selects the ordinary lowered arm pose. The same rules apply to the local player and remote players. World, inventory and preview passes never sample the first-person layers.

Minecraft splits the camera rotation between the render system and the inverse rotation on the hand stack. Apply the view matrix before solving socket alignment and remove it afterward. This keeps alignment in screen space at any yaw or pitch. The vanilla look-lag rotations fade out with ADS.

## Multiplayer interruption coverage

Run `gradlew.bat checkMotionPeers --configuration-cache --parallel --max-workers=5` separately from the release checks. This uses two packaged clients and a loopback GameTest server. The [test script and observations](../sidenotes/animation-playtests.md) cover rapid taps, sprint into aim, blocked aim during reload, slot changes between identical items, cancellation, completion, added latency and reconnecting mid-action.

## Reload timing

The server records the main sequence start in `reload_start_time`. The first sequence keeps the original four-tick lead time. Each subsequent sequence gets a fresh start and round count. Completion or cancellation sets the timestamp to the exit start and clears the active flag. An inactive zero timestamp means idle. On completion, the final round count identifies the clip when entering first person during the fade. The saved and network field layout is unchanged. The server item tick owns inventory updates.

First-person playback uses game time plus partial ticks. During the lead time the client blends toward the first frame of the main clip. At completion it fades from the last frame. An interrupted reload fades from the last sampled frame and weight, even partway through the entrance. The client setting `actionBlendSeconds` controls both fades (default 0.10 s, range 0 to 0.20 s). Zero gives an immediate cut. This setting never changes server timing.

CtrlMotion maps the sequence duration onto the authored clip. If the clock moves backward, the current pose holds until time catches up. If a sequence ends before the next stack update, its last frame holds. Returning to first person skips expired phases. Missing clips release the layer.

## Extended aim sockets

The [authoring guide](../README.md#oriented-sockets-and-optics) describes the optional `roa:aim_socket` binding and the persisted optic slot. CtrlMotion handles pose and normal transforms. RoA chooses the binding from the current stack. Kettle and Rattler both have a positional pivot. A rig without a pivot or binding keeps its authored pose. The equipment menu and actual optic items belong to the gameplay roadmap.

## Blockbench preview

The [RoA Preview panel](../README.md#roa-preview-panel) supports clip playback, continuous sprint and aim weights, socket axes, host and optic overrides and camera controls. [Actions](../README.md#previewing-actions) adds masked fire, repeatable procedural gun and camera recoil, reload and unholster playback. All preview transforms are scoped to one draw. Kettle's frame-zero socket matrices were compared with AzureLib and CtrlMotion for all combinations of 0, 0.5 and 1 on both sliders, with positional and oriented bindings. The Node test keeps representative reference positions and checks Ferro recoil at partial and full ADS. Live input timing and weapon-specific recoil still need in-game review.

## Hand fitting prototype

Rattler has one optional left-hand target. Its original idle and aim tracks remain the baseline. The [authoring guide](../README.md#hand-targets-and-ik) describes offsets, strength and the optional segmented rig. CtrlMotion delegates elbow bending to AzureLib's two-bone solver on a separate test arm. The tests cover partial weights, moving targets, missing targets, model replacement and unreachable positions.

The [Blockbench hand preview](../README.md#previewing-hand-targets) implements one-piece fitting and a JavaScript version of the two-bone solve. The regression test compares wrist positions against an AzureLib fixture at 0%, 50% and 100% influence with a 0.01 model pixel tolerance. Orbit view keeps hand fitting active outside first-person framing. The [rig profile](../README.md#rig-profiles) carries named targets, offsets, strengths and poles between Blockbench and Minecraft. Preview points and global sliders remain local.

Before switching a playable model to segmented arms, check elbow direction and skin seams through the full range of poses. Compare action interruptions in Minecraft because the preview only approximates action weights.

## Diagnostics and effects

The local [playback inspector](../README.md#inspecting-animation-playback) records animation frames on demand. Reproduce a transition, freeze the history and inspect adjacent frames. The layers page shows running, muted and stopped clips. The sockets page reports the same model-space pivots that supply marker callbacks. A log dump includes full clip names, layer masks, matrices and hand bindings.

RoA uses Photon for [third-person and multiplayer effects](first-person-effects.md#third-person-and-multiplayer-effects), [projectile trails](first-person-effects.md#projectile-trails) and [block impacts and cooling decals](first-person-effects.md#block-impacts-and-cooling-decals). See [Photon production integration](first-person-effects.md#4-photon-production-integration). The proposed [animator authoring roadmap](animator-authoring.md) follows that work. Public distribution of CtrlMotion remains a separate track.

## Checks to keep

- Build both a freshly exported and a sorted file. Compare numeric values and verify every parsed duration is nonnegative.
- Repeat rapid reversals at different frame rates. Check that FOV and the visible pose arrive together and interrupted loops keep their phase.
- Count messages on a dedicated server. Drawing, sprinting and returning to idle should produce no RoA animation requests. Measure observer traffic separately from owner input.
