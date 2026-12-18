# RoA weapon animation handoff

Read this before editing a first-person weapon in Raiders of ARCs. The project uses Minecraft 1.21.1, NeoForge, Java 21, AzureLib and the bundled [CtrlMotion](ctrlmotion/) library. The artist models and animates in Blockbench. The goal is a readable, weighty first-person performance with the timing of a modern FPS and the chunky silhouettes of Minecraft.

**Start with the weapon's current `.bbmodel`, exported clips and rig profile open together.** Check `git status --short` first. The artist may have newer work in the project, including untracked assets. Preserve their geometry, textures, pivots, UUIDs, authored poses and unrelated display settings. If asked for animation polish, keep the change in the assets unless the problem actually lives in playback.

| If the request is… | Start here |
| --- | --- |
| “Make it heavier” | [Motion direction](#how-the-motion-should-feel), then [Ferro's key beats](#ferro-is-the-benchmark-for-a-heavy-action) |
| “Make sprint faster” | [Layers and timing](#layers-and-timing). Blend duration controls how fast the weapon enters sprint. Loop length controls stride cadence. |
| “It looks right in Blockbench but wrong in game” | [Preview and export checks](#preview-export-and-verify), then [runtime entry points](#if-the-bug-is-in-playback) |
| “The shot looks wrong when aiming” | [Aim and recoil](#aim-hands-camera-and-recoil). Compare authored only, procedural only and both together. |

## Pick a reference

| Weapon | What to study | Current limits |
| --- | --- | --- |
| [Kettle model](src/main/resources/assets/roa/geo/item/weapons/kettle.bbmodel) · [rig](src/main/resources/assets/roa/ctrlmotion/rigs/kettle.json) | Registered. Authored arms, side magazine, six-second one-shot reload, moving steam bottle. Fire mask covers `trigger`. | No hand fitting. Use the seated magazine in the current idle/rest pose as the reference. Keep the feed end facing the magwell and avoid negative X scale. |
| [Rattler model](src/main/resources/assets/roa/geo/item/weapons/rattler.bbmodel) · [rig](src/main/resources/assets/roa/ctrlmotion/rigs/rattler.json) | Registered. Automatic fire, `blowback_slider` detail, fitted left hand, sprint loop. Good for testing overlapping impulses. | Gameplay loads up to four rounds per sequence. The current asset has idle, sprint, aim and fire only. Draw and reload are optional and absent. |
| [Ferro model](src/main/resources/assets/roa/geo/item/weapons/ferro.bbmodel) · [rig](src/main/resources/assets/roa/ctrlmotion/rigs/ferro.json) | Registered. Single-shot heavy weapon. Both wrists fitted, masked authored kick, independent camera and a break-action reload. | The server allows 2.5 seconds plus the four-tick lead. [Photon](src/photon/resources/assets/roa/weapon_fx/ferro.json) adds smoke on reload. The clip animates the spent case. |

## How the motion should feel

- **Judge the first-person silhouette first.** Keep the sights legible, the wrist in contact and the important mechanical beat visible. Use a side or orbit view to catch clipping, floating hands, reversed parts and bad hinge arcs that the camera hides.
- **Give weight a cause.** Show anticipation, resistance, release, follow-through and a small settle. A stuck part can stay still while the wrists and receiver strain against it. Use a short acceleration into contact, a distinct stop and a slower recovery. Simply stretching the entire clip makes everything feel sluggish.
- **Idle and aim** should breathe through small, slightly out-of-phase changes in position and rotation. Keep ADS steadier than hip fire. Match the first and last loop poses and check the velocity through the seam. Avoid a visible pause or a steady mechanical pendulum.
- **Sprint and draw** should suit the size of the weapon. Build a full stride around the artist's starting pose. Let the mass lag the step, then catch up. Give draw a clear path into the grip and a restrained settle. Test entering aim halfway through either motion.
- **Fire** should read immediately, with distinct gun travel, camera response and recovery. Heavy single shots deserve a decisive kick, a little rebound and time to settle. Automatic fire needs room for the next shot. Keep the authored camera subtle enough that it still works with procedural kick enabled.
- **Reload** starts from the actual held pose. Move the hand to the part before moving the part. Maintain contact through extraction and insertion, then release and regrip. Check the first and last frames against idle, including scale and visibility of loose ammunition.

### Ferro is the benchmark for a heavy action

The [2.4-second reload](src/main/resources/assets/roa/animations/item/weapons/ferro.animation.json) tells a specific story. Times below are seconds in the source clip. If the timing changes, update the corresponding rig markers.

| Beat | What must read in first person |
| --- | --- |
| `pry` · 0.316667 | The left hand tries to force the barrel down. The assembly resists. Show the effort, a brief hold and the hand recoiling for another try. |
| `barrel_strike` · 0.633333 | The second slap breaks it open. Rotate `frontbarrel` around its hinge. |
| `shell_eject` · 0.75 | The spent case flies out of the open tube **during reload**. There is no ejection on firing. The rig already has `spent_case` and `heavy_round` geometry. Avoid a duplicate case if adding VFX. |
| `round_seated` · 1.583333 | The support hand brings up a fresh heavy round, aligns it with the bore, pushes it home and clears the closing arc. |
| `barrel_lock` · 2.066667 | The right hand drives the gun forward and up in an arc. The front assembly lags, swings shut and catches sharply. Let the impact travel into the camera, then recover to idle. |

## What to edit

All paths in this table are relative to [`src/main/resources/assets/roa/`](src/main/resources/assets/roa/). Replace `<id>` with the item ID, for example `ferro`.

| File | Responsibility |
| --- | --- |
| `geo/item/weapons/<id>.bbmodel` | Editable project with geometry, groups, texture data, display settings and animation keys. Keep it editable after scripted changes. |
| `geo/item/weapons/<id>.geo.json` | Exported bones, parentage and pivots. Enable **Export Empty Groups** so sockets and camera survive. |
| `animations/item/weapons/<id>.animation.json` | Runtime clip names, loop modes, lengths and channels. Saving the project alone does not update this file. |
| `textures/item/weapons/<id>.png` | Runtime texture. Preserve UVs and any existing embedded texture when working on motion. |
| `models/item/<id>.json` | Raw AzureLib display export. Gradle restores the Blockbench Y values in the runtime copy. RoA Preview uses the open project's right-hand Display slot. |
| `ctrlmotion/rigs/<id>.json` | Version 1 rig. Asset paths, layer order, masks, transitions, sockets, markers and hands. Export separately from the project. |

For a new playable weapon, follow the item builder in [RoaItems](src/main/java/dev/ctrlneo/roa/foundation/RoaItems.java). `.gunRenderer()` supplies the registration used by [RoaRigProfiles](src/main/java/dev/ctrlneo/roa/foundation/client/RoaRigProfiles.java). A profile by itself can be previewed in Blockbench. It does not create an item.

### Layers and timing

Think of the rig as a stack of poses with independent weights. List each of the six roles once. The shipping order below matters because later layers override the channels they key. Masks include descendants.

| Role | Usual clip | Playback |
| --- | --- | --- |
| `idle` | `weapon.idle` | Required continuous base. |
| `sprint` | `weapon.sprinting` | Reversible client blend into a loop. |
| `aim` | `weapon.aim` | Pose or loop. ADS drives pose, socket alignment, FOV and sensitivity. |
| `draw` | `weapon.unholster` | Local selection plays it once. Yields to sprint and aim. |
| `fire` | `weapon.fire` | Same clip for hip and ADS. Requires a nonempty bone mask. Latest shot restarts the clip. |
| `reload` | `weapon.reload` or `weapon.reload.<count>round` | Server sequence time maps onto clip length. Author each possible count, e.g. `weapon.reload.3round`. |

Use `optional: true` for missing optional clips. Keep the role. Avoid adding `.in`, `.out` or `weapon.aim_fire` clips to solve blending. For example, to slow Rattler's sprint blend, change only `transitions.sprint` in its rig to `{"seconds": 0.28, "curve": "smoothstep"}`. This affects both directions. Supported curves are `linear` and `smoothstep`. Omit seconds to inherit settings. Aim and sprint retain velocity on reversal. The `action` fade covers draw exit and reload entry/exit, from 0 to 0.2 seconds.

The first reload sequence has a four-tick lead. Playback blends into the first pose, holds the last pose for completion, and fades from the visible sample if interrupted. The server owns inventory and sequence timing. Changing the clip length changes how the motion fills that time. Fire uses its authored duration. Keep timing units explicit when comparing Blockbench seconds with game ticks (20 per second).

### Aim, hands, camera and recoil

1. Keep the weapon and arms under `transform`. Bind stable aliases to real groups in `sockets`, e.g. `"muzzle": "roa_muzzle"`. Attach each locator to the part it follows. Different weapons can use different bone names.
2. Place `roa_aim` under the moving body. Positional fit centers the pivot in X/Y. The clip still determines depth and orientation. For tilted sights see [oriented sockets](README.md#oriented-sockets-and-optics). Resolution order is optic, host component, profile `aim_socket`, positional pivot, authored pose.
3. Keep hand targets outside the arm hierarchy. Set `hands.left` or `hands.right` with the arm, target and local wrist point in model pixels. Rigid fitting preserves keyed rotation. Draw and reload release the hands as their weights rise. The shipped weapons use one-piece arms. [Two-bone IK](README.md#hand-targets-and-ik) needs a segmented mesh and pole.
4. Keep `roa_camera` as a separate root. Key rotation in degrees, X pitch, Y yaw, Z roll. Let the camera react to impacts with a small delay where useful. Test the weapon with camera motion disabled as well.
5. For authored recoil under ADS, leave the aim parent out of the fire mask. Ferro keys its hip pose on `parent` for standalone playback, but masks fire to `weapon`, `topfeetholders`, `leftArm`, `rightArm` and `roa_camera`. Its aim pivot is a sibling of `weapon`. This lets the gun kick while the aim pose stays in place.

**Procedural recoil is a second contribution.** Accepted shots stack impulses. Camera kick changes player look. Item kick is applied after socket alignment. Full ADS halves procedural amplitude. The third and fourth `.stats(...)` arguments set vertical and horizontal recoil and affect gameplay. For visual tuning start with [client settings](README.md#tuning-the-motion) in `run/config/roa-client.toml`. Separate `itemKick` and its rise/return from `kickRiseSeconds` and `kickReturnSeconds`. `accessibility.cameraMotion` scales the authored camera.

### Markers and Photon

Use the actual clip name, time in seconds, event name and optional socket alias. A marker referencing a missing clip invalidates the profile even if its layer is optional. Bind the event separately in [`src/photon/resources/assets/roa/weapon_fx/`](src/photon/resources/assets/roa/weapon_fx/). For example, Kettle's `weapon.reload` marker `bottle_release` at 0.8 s targets `bottle_nozzle`. Its [Photon binding](src/photon/resources/assets/roa/weapon_fx/kettle.json) listens on layer `reload` and emits steam from that moving socket.

Keep the flash emissive and the smoke and brass naturally lit. Kettle has a white steam burst. Rattler uses warmer fire. For residue, the emitter follows the muzzle while released particles stay in world space. See [effect projects and export](plans/first-person-effects.md) before changing VFX. A marker alone does not spawn an effect.

## Preview, export and verify

1. Load [RoA First Person View](tools/blockbench/roa_kettle_view.js) via **File → Plugins → Load Plugin from File**. In **Animate**, use **View → Show RoA Preview Panel**. Use **Selected clip** for editing, **Blend layers** for the runtime composition. Compare hip, 50% ADS and full aim.
2. Try **Aim → Actions → Fire**. Pause or scrub at 0.25×. Isolate **Authored fire** and **Procedural**, then enable both. Try **Auto** for stacking. Procedural values are repeatable preview inputs, initially 2° pitch, +0.5° yaw and 400 RPM. They are neither read from Minecraft nor exported. Use the amber guides to see camera motion against the fixed white corners.
3. Compare **Hands & IK** at 0%, 50% and 100% fit. Use **Orbit rig** to inspect contact, then return to first person for framing. Use **Sockets & markers** to jump to mechanical beats. Export profile edits through **Rig profile → Export**.
4. Save the project and export the affected runtime files. Verify clip names, durations, loops, masks, socket bones and marker times. Blockbench and AzureLib use different axis conventions. Use the exporter or verify conversions against an existing paired clip. Preserve numeric key order. Gradle sorts the packaged animation copy.
5. For asset changes run `.\gradlew.bat processResources` and press **F3+T** in the dev client. Restart for Java changes. Verify a registered item in game with `/ctrlmotion layers`, `/ctrlmotion sockets` and `/ctrlmotion dump`. An invalid profile keeps the last valid profile. Check the log if edits seem ignored.
6. Test rapid aim reversals, sprint into aim, firing during partial ADS, reload cancellation, switching between two copies, F5 mid-reload and F3+T. First-person clips stay out of third person. Expect crossbow hold at rest and aim, lowered arms during sprint or reload. Third-person Photon effects can be enabled separately.

**If the whole gun shifts after a plugin reload**, inspect the item display before moving bones. Toggle RoA First Person off and on to refresh the live Display transform. Clear any override under **View → RoA First Person Settings**. Ferro's authored idle already positions it, so its first-person right-hand slot stays at identity. The AzureLib exporter subtracts 8 from explicit Y translations. Gradle restores them during `processResources` and leaves omitted translations alone. Follow the [item display workflow](README.md#item-displays) and avoid adding a second correction in the project, clips or renderer.

For automated checks run `.\gradlew.bat checkAnimationPlayback` and the [Node preview tests](README.md#testing-the-preview). Report which files changed, which beats or settings changed, what was checked and what still needs visual review. Automated matrix checks cannot judge weight or clipping.

## If the bug is in playback

- [GunAnimationStateManager](src/main/java/dev/ctrlneo/roa/foundation/client/GunAnimationStateManager.java) tracks the selected stack. [GunAnimationLayers](src/main/java/dev/ctrlneo/roa/foundation/animations/animators/GunAnimationLayers.java) handles pose weights, one-shots and synchronized reload sampling. Keep local transitions client-driven. The server confirms shots and owns reload state.
- [ItemCameraMotion](src/main/java/dev/ctrlneo/roa/foundation/client/ItemCameraMotion.java) starts the shared frame. [RecoilManager](src/main/java/dev/ctrlneo/roa/foundation/client/RecoilManager.java) samples impulses. [GunModelRenderer](src/main/java/dev/ctrlneo/roa/foundation/client/renderer/GunModelRenderer.java) consumes the pose. Keep camera, FOV, hands and sockets on the same sample.
- Keep reusable sampling, blending and fitting in [CtrlMotion](ctrlmotion/src/main/java/dev/ctrlneo/ctrlmotion/api/). Keep weapon rules, networking and gameplay in RoA. See the [runtime plan](plans/animation-system.md) and [playtest notes](sidenotes/animation-playtests.md). Direction-specific transitions, programmable rules, editable recoil curves and attachment modifiers are [proposals](plans/animator-authoring.md). Check the implementation before relying on them.
