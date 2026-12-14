# Animation playtest notes

## Kettle reload

Blockbench played the six-second clip correctly. In Minecraft the view moved while parts of the model barely changed. Reproduced in the singleplayer development client. Nine reload tracks and two idle tracks had whole-second timestamps ahead of earlier fractional keys. AzureLib read the first body intervals as 40, 60 and 20 ticks, followed by a negative interval. The camera timestamps were already chronological.

With the sorted resource loaded through F3+T, the intermediate poses were visible again and playback returned to idle. The authored key values and clip lengths stayed intact. The development save needs a matching inventory item for R to start the animation, even in Creative mode.

## Transition jitter

AzureLib 3.2.11 supplies frame duration to the item animator where the pose blend needs the current fraction of a game tick. At steady frame rates this made the item hold nearly the same blend weight between ticks, even as FOV changed. The model renderer now samples the same clock as FOV.

The headless checks cover fractional samples, input reversals, layer masks, reload fade, kick curves and socket centering. In the next live session, compare 30 and 120 FPS. Reverse sprint into aim, reload during an aim blend and switch slots during camera recovery. Watch for a jump at each handoff. Check mouse movement during recovery and compare a second player's view.

## Feedback to retain

- Friends can interrupt the old hand-authored transitions fast enough to expose rigid or stuck poses. Collect the input order and whether the player uses hold or toggle when it happens again.
- The animation workflow should stay usable for one person making several models. Repeating every transition by hand makes small pose revisions expensive.
- A shared first-person preview, sockets for future attachments and controllable layer weights matter more than matching any one reference game.
- Keep frequent visual decisions off the server. Check how the same action looks to a second player before calling multiplayer behavior finished.

## Future notes

For each report, capture the model, clip, input order, view, expected motion and actual motion. Add a screenshot or approximate timestamp when possible. Keep possible fixes in the [plan](../plans/animation-system.md).
