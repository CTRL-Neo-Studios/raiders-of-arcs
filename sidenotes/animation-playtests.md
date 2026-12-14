# Animation playtest notes

## Kettle reload

Blockbench played the six-second clip correctly. In Minecraft the view moved while parts of the model barely changed. Reproduced in the singleplayer development client. Nine reload tracks and two idle tracks had whole-second timestamps ahead of earlier fractional keys. AzureLib read the first body intervals as 40, 60 and 20 ticks, followed by a negative interval. The camera timestamps were already chronological.

With the sorted resource loaded through F3+T, the intermediate poses were visible again and playback returned to idle. The authored key values and clip lengths stayed intact. The development save needs a matching inventory item for R to start the animation, even in Creative mode.

## Transition jitter

After F3+T, AzureLib 3.2.11 can keep named animation queues bound to the previous model's bones. The headless model swap test reproduced a 59.71° pose where the expected blend was 55°. CtrlMotion now drops those queues on model replacement and samples the refreshed clips. The packaged client checks the same controllers at idle, full sprint and half sprint before and after reloading resources for both rigs.

AzureLib 3.2.11 supplies frame duration to the item animator where the pose blend needs the current fraction of a game tick. At steady frame rates this made the item hold nearly the same blend weight between ticks, even as FOV changed. The model renderer now samples the same clock as FOV.

The headless checks cover fractional samples, input reversals, layer masks, reload fade, kick curves and socket centering. In the next live session, compare 30 and 120 FPS. Reverse sprint into aim, reload during an aim blend and switch slots during camera recovery. Watch for a jump at each handoff. Check mouse movement during recovery and compare a second player's view.

## Two-client interruption test

Run `gradlew.bat checkMotionPeers --configuration-cache --parallel --max-workers=5` with Java 21. The three run tasks must execute together. The server uses disposable players, a test platform and an ephemeral IPv4 loopback port. GameTest normally advances as fast as possible, so this test paces its ticks to match clients. Each client closes itself at the end. Leave the windows alone during the scripted inputs.

1. Owner and Observer join, then record the AzureLib identities of two Kettle stacks. Owner rapidly toggles aim, blends from sprint into aim, starts a reload, attempts to aim during it, cancels by changing slots, returns to the first stack and completes another reload.
2. Repeat with the other stack. Delay Observer's incoming play updates by 150 ms until disconnect. Observer disconnects before the last action and reconnects after the server has advanced 15 ticks into its main clip. The new connection runs at normal loopback latency.
3. Compare the item IDs and action start ticks on both clients. Owner checks first-person playback and fade weights. Observer checks the rendered player arm pose, its recovery after interruption and the absence of active item layers. Both must see an end to each completed reload, and Owner checks camera recovery after moving to an empty slot.

In `build/motion-checks/`, compare `motionHost/logs/latest.log` with the corresponding `motionOwner` and `motionObserver` logs. A stopped observer controller during a reload is expected. The server synchronizes the item state for the player pose. Only Owner samples animation clips. The `peers/` directory contains the run signals and test-world screenshots for comparing ADS turns and the observer's arm poses.

`checkAnimationPlayback` samples 641 frames per rig. All 480 quarter-tick samples of the main Kettle reload match a direct AzureLib dispatch. The custom entrance and exit curves were removed from both Kettle assets. Tests check the new endpoint poses and weights separately, including partial cancellation, zero-duration fades, repeated sequences, changed round counts, missing clips, late entry and backward time corrections.

## Extended socket checks

The standalone CtrlMotion test uses a moving parent, a rotated socket, a nonzero offset and both mirrored and ordinary hand transforms. It checks weights 0, 0.5 and 1, then projects the fitted anchor at 4:3, 16:9 and 21:9. These are numerical framing checks. Review the rest of the model visually when an actual optic is available.

The packaged client runs Kettle and Rattler through the left and right item display transforms before and after F3+T. It compares pose and normal matrices at 20 camera orientations with zero, partial and full aim, both with and without an optic. It also checks which item display contexts enable animation. The server round-trips the optic component and reads legacy four-slot data. The two-client script gives the second Kettle a vanilla spyglass with a test binding. Both clients must see the bare and equipped stacks. The spyglass is a data fixture only.

## Feedback to retain

[Kettle and Rattler material comparison](texture-comparison.png) shows the original textures on the left and the weathered versions on the right. This offline model preview uses a fixed light. Compare the wear in bright and dim Minecraft lighting as well.

- Friends can interrupt the old hand-authored transitions fast enough to expose rigid or stuck poses. Collect the input order and whether the player uses hold or toggle when it happens again.
- The animation workflow should stay usable for one person making several models. Repeating every transition by hand makes small pose revisions expensive.
- A shared first-person preview, sockets for future attachments and controllable layer weights matter more than matching any one reference game.
- Keep frequent visual decisions off the server. Check how the same action looks to a second player before calling multiplayer behavior finished.

## Future notes

For each report, capture the model, clip, input order, view, expected motion and actual motion. Add a screenshot or approximate timestamp when possible. Keep possible fixes in the [plan](../plans/animation-system.md).
