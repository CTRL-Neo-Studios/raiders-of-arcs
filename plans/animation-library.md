# A bundled animation library for RoA

**Status** — CtrlMotion 0.1.0 builds independently and ships inside RoA. The packaged client, dedicated GameTest server and version-selection checks are implemented. Publication remains local.

Players install RoA with AzureLib, Photon and LDLib2. Standalone CtrlMotion needs only AzureLib on NeoForge. The standalone library JAR and the JAR nested inside RoA are byte-identical. Keep existing model files, clip names, controller names and item IDs stable during extraction.

## Running the checks

Use Java 21 from the repository root.

| Command | Result |
| --- | --- |
| `gradlew.bat build` | Builds both mods and runs animation, isolation and bundle checks |
| `gradlew.bat :ctrlmotion:build` | Compiles the library and runs its headless scanner example without RoA on the classpath |
| `gradlew.bat checkAnimationPlayback` | Samples 641 frames per RoA rig and prints a fingerprint of ordered local bone positions, rotations and scales. Compare builds with the same assets. |
| `gradlew.bat runBundledData` | Loads the packaged RoA JAR with NeoForge data generation under `build/bundle-run/`. Inspect `logs/debug.log` there for one mod container per entry point. |
| `gradlew.bat :ctrlmotion:publish` | Stages the library, sources and Maven metadata in `ctrlmotion/build/staging/` locally |
| `gradlew.bat :ctrlmotion:checkStagedMotion` | Runs the scanner directly from the local Maven artifact and checks that RoA classes are absent |
| `gradlew.bat runMotionServer` | Starts a dedicated NeoForge GameTest server, verifies both registered items and exits |
| `gradlew.bat runMotionClient` | Opens a Minecraft client, checks the rendered item registrations, models, bones and clips before and after a resource reload, then exits |
| `gradlew.bat checkMotionVersions` | Runs the staged scanner and three NeoForge version-selection scenarios |
| `gradlew.bat checkMotionRelease` | Runs the normal checks plus all the version, dedicated server and client checks. Requires a graphical desktop. |

The [scanner example](../ctrlmotion/src/test/java/dev/ctrlneo/ctrlmotion/ScannerCheck.java) constructs two isolated playback instances with its own clip names. The [RoA integration check](../src/test/java/dev/ctrlneo/roa/foundation/animations/animators/AnimationPlaybackCheck.java) uses the shipped Kettle and Rattler tracks and a synthetic rig for exact layer assertions.

The migration comparison matched pre-extraction playback for both rigs and all packaged RoA assets. The client check validates assets at the menu. Run the [two-client interruption test](../sidenotes/animation-playtests.md) separately. First-person framing and resource reload during a live action still need visual playtesting.

### Loader checks

The [test mod](../src/motionProbe/) is built only for [verification runs](../gradle/motion-checks.gradle). Each run stages its own mods in `build/motion-checks/<run name>/mods/` with source bindings disabled. AzureLib, Photon and LDLib2 remain external RoA dependencies. Each successful launch must write a fresh `verified.txt` with the mode and selected version. The probe checks for exactly one loaded copy of each mod and samples the public blending API. A missing result fails the task even if the game exits normally.

| Run | Installed alongside the RoA bundle | Required outcome |
| --- | --- | --- |
| `runMotionSeparate` | Standalone 0.1.0 plus the test consumer | One CtrlMotion 0.1.0. NeoForge can warn that it selected the external file. |
| `runMotionCompatible` | Consumer bundling 0.1.1 and requiring `[0.1.1,0.2.0)` | One CtrlMotion 0.1.1 |
| `runMotionConflict` | Consumer bundling 0.2.0 and requiring `[0.2.0,0.3.0)` | A nonzero exit and a fresh JarJar version-resolution error naming CtrlMotion and both consumers |

The last two cases change only the version metadata of test copies. They exercise the loader's selection rules, not binary compatibility with future code. Update the fixture ranges when the supported minor version changes. The conflict run intentionally prints loader errors. See `logs/latest.log` in that run's directory. The library isolation check also rejects global mixin configs, automatic event subscribers and direct camera or hand event hooks.

## Identity and layout

| Identity | Value |
| --- | --- |
| Gradle project | `:ctrlmotion` in `ctrlmotion/`, with RoA remaining the root project |
| NeoForge mod ID and resource namespace | `ctrlmotion` |
| Java base package and automatic module name | `dev.ctrlneo.ctrlmotion` |
| Maven coordinates | `dev.ctrlneo:ctrlmotion-neoforge-1.21.1:<library_version>` |
| Release baseline | Java 21, Minecraft 1.21.1, NeoForge 21.1.268, AzureLib 3.2.11 |

The module owns its [build script](../ctrlmotion/build.gradle), loader metadata, entry point, tests and publication. The root Gradle properties define `ctrlmotion_version` separately from `mod_version`. Library-owned resources belong under `assets/ctrlmotion/`. RoA keeps its registry IDs, asset paths, saves and `roa-client.toml`.

The dependency direction is **RoA → CtrlMotion → AzureLib**. RoA also uses AzureLib directly for item controllers and rendering. Keep AzureLib external and declare it in both mods' loader metadata while both import it. RoA declares a required dependency on `ctrlmotion`. The library has no dependency on RoA. Start with both mods present on both sides and isolate all rendering behind a physical-client entry point. A dedicated server must load the common API without resolving Minecraft client classes. See [NeoForge 1.21.1 mod files and entry points](https://docs.neoforged.net/docs/1.21.1/gettingstarted/modfiles/).

## What moves

| Current code | Library responsibility | RoA responsibility |
| --- | --- | --- |
| `PoseBlend`, `PlaybackInstances`, `GunPlayback`, `GunAnimationStateManager` | Time-based blending, reversal, sampling and per-instance state | Input intent, item stats, config values and selection changes |
| `GunAnimationLayers`, `GunAzItemAnimator` | Ordered layers, masks, fades, clip lookup and AzureLib clock correction | Clip names, channel masks, action priorities, controller IDs and item profiles |
| `GunModelRenderer`, `GunItemRenderer` | Animated socket transforms and weighted alignment | Renderer registration, asset locations, active attachment selection and fallback pose |
| `RecoilManager`, `ItemCameraMotion` | Independent impulse curves, camera track sampling and composition | Event acceptance, strength, accessibility policy and applying changes to player look |
| RoA mixins, packets, items and data components | No dependency on these types | Gameplay, synchronization, FOV, sensitivity and vanilla rendering hooks |

Leave the Blockbench plugin and keyframe sorting task with RoA initially. Extract the sorter as an opt-in build convention if a second consumer needs it. A runtime dependency should never rewrite another mod's resources.

## Small public API

The common API in `dev.ctrlneo.ctrlmotion.api` contains `RigDefinition`, `RigProfile`, `RigProfileJson`, `RigRegistry`, `PoseBlend`, `SocketBinding` and `ImpulseTrack`. The client adapters include `RigResources`, `AnimationLayer`, `MotionItemRenderer`, `HandFitting` and `CameraTrack`. Only RoA installs its input and rendering hooks. The library registers no global animation handlers.

**Rig registration is implemented.** A consumer creates a `RigRegistry` during setup and calls `register(fallback)` once per resource ID. Keep the returned handle for the renderer. Read `handle.get()` when constructing a playback instance. Register one `RigResources` client listener with host validation and error callbacks. See [RoA's registration](../src/main/java/dev/ctrlneo/roa/foundation/client/RoaRigProfiles.java) and the [independent scanner check](../ctrlmotion/src/test/java/dev/ctrlneo/ctrlmotion/api/RigProfileCheck.java).

Profiles are immutable. Unchanged data retains its identity across reloads. A changed profile causes RoA to replace the affected cached animator on the next draw. The pose weights remain attached to the held item.

**Playback lifetimes are implemented.** [PlaybackInstances](../ctrlmotion/src/main/java/dev/ctrlneo/ctrlmotion/api/PlaybackInstances.java) belongs to the consumer and takes a cleanup callback. Call `acquire` with the rig ID, holder UUID, item UUID, hand and display context. Use `Hand.NONE` and a host-owned holder UUID for an independent preview. Each live instance owns its state and a unique selection ID within that registry.

- Submit logical updates through `instance.update(tick, ...)` on the game thread. The first update supplies one elapsed tick. Later updates supply the elapsed difference and skip duplicates or older ticks. Use a monotonic tick counter. Sample state directly during render passes.
- Use `identify` when a temporary stack receives its permanent ID. It preserves state and the last update tick. The host retires any cache entries keyed by the temporary ID.
- Release the instance on removal. Use `releaseHolder` when a holder leaves or `clear` when the world closes. Releasing a stale reference cannot remove a newer instance for the same key.

**Animation events and frame sampling are implemented.** Each playback owns [AnimationEvents](../ctrlmotion/src/main/java/dev/ctrlneo/ctrlmotion/api/AnimationEvents.java) and a [MotionFrame.Sampler](../ctrlmotion/src/main/java/dev/ctrlneo/ctrlmotion/api/MotionFrame.java). Hosts choose channel IDs, payloads and an immutable pose type. No game event handlers or networking are installed by the library.

- Submit a sequence number that increases within the channel and a local timestamp in ticks. Dispatch once at the start of frame evaluation. The queue skips duplicates, holds future events and preserves submission order at equal timestamps. A layer can read the latest delivered event to resume an unfinished clip on a replacement animator.
- Sample a frame with a new frame number, a logical tick and a fractional tick. The first evaluation fixes the pose, camera rotation in degrees, FOV scale and procedural impulse. All passes requesting that frame receive the same result. Clear both objects on release.
- With AzureLib, use [ItemPoseSampler](../ctrlmotion/src/main/java/dev/ctrlneo/ctrlmotion/api/client/ItemPoseSampler.java) to evaluate the cached first-person animator and [FrameAnimationTimer](../ctrlmotion/src/main/java/dev/ctrlneo/ctrlmotion/api/client/FrameAnimationTimer.java) to drive clips from game time. Read the animated socket transforms from the same private model and skip the second animation update during drawing. The host applies the visual and player-look offsets separately.

1. A consumer registers a **rig definition** under its own resource ID, such as `roa:kettle`. It supplies the asset locations, layer order, masks, clip bindings and optional socket names. Reject duplicate IDs and report missing required bindings with the rig ID.
2. A **playback instance** holds mutable state for one holder, item instance, hand and view. Two identical stacks, an inventory preview and a remote player must never share a clock. The consumer supplies identity and lifecycle signals.
3. The consumer updates targets and submits one-shot events. The library advances each instance once per logical update. Rendering samples the same fractional time for pose, camera and FOV without advancing state again. Preserve velocity on reversal.
4. Return the evaluated pose, socket transforms and camera offsets to the host. Only the host decides whether an offset affects the view, player look or neither. The library sends no packets and registers no keybinds.
5. Release playback on removal or disconnect. Invalidate cached model and bone references on resource reload. A missing optional socket leaves the authored pose intact.

The [RoA profiles](../README.md#rig-profiles) supply the asset names, layer order, masks, transitions, sockets and hand bindings shared with Blockbench. RoA owns the six roles, the local reload policy and the `fire_controller` layer ID. Other consumers can define different roles.

### Marker sampling

Each playback owns a [MarkerTimeline](../ctrlmotion/src/main/java/dev/ctrlneo/ctrlmotion/api/MarkerTimeline.java). After evaluating the animator, collect each active layer's `playhead(role)` in profile order, skipping nulls. Call `timeline.sample(profile, playheads)` once. A custom evaluator can supply playheads in fractional clip ticks directly. Use a new run ID for a new one-shot, even when replaying the same clip.

- A new run includes time zero through its first sample. Subsequent calls include markers after the previous sample through the new sample, in time order. Equal times keep declaration order. Repeated samples emit nothing.
- A decrease on a forward loop signals one wrap. Sample the old tail before the new head. For a one-shot, retain the high-water mark on clock corrections. Stopping a layer discards its remaining markers. Muted layers advance silently.
- Call `suspend()` while the view is hidden or when rebaking resources. The first sample after suspension or profile replacement establishes a new baseline. This prevents a burst of missed events.
- Capture [AnimatedSockets](../ctrlmotion/src/main/java/dev/ctrlneo/ctrlmotion/api/client/AnimatedSockets.java) from the same model after modifiers. Store the snapshots and hits on `MotionFrame`. Publish the committed frame once via a host-owned [MarkerBus](../ctrlmotion/src/main/java/dev/ctrlneo/ctrlmotion/api/MarkerBus.java). The callback receives the source key, layer, run, marker, frame and optional socket. The host chooses the lifetime of its subscriptions.

RoA supplies [example profiles and a client callback](../README.md#animated-sockets-and-markers). Its integration test sends a duplicate action notification and checks one callback with the owner's frame and socket, with no delivery to the observer.

### Playback diagnostics

[MotionDiagnostics](../ctrlmotion/src/main/java/dev/ctrlneo/ctrlmotion/api/MotionDiagnostics.java) stores a bounded history for one playback. The consumer chooses capacity and lifetime. Pass an immutable pose to `MotionFrame`, then capture that frame with the profile and each layer's `inspect(item, spec)` result. The layer clock and duration use ticks. The history ignores repeated frames and resets on profile replacement. Clear it on playback release or a resource rebake.

`step(0)` freezes capture. Positive steps move toward older samples and negative steps move forward. `lastMarker()` searches back from the inspected sample. `resume()` continues capture without replaying events. Only the host registers commands and draws the [inspector](../README.md#inspecting-animation-playback). The library has no HUD or key bindings.

## Building and distributing

**Development.** Each main source set is bound once in ModDevGradle runs. RoA uses a compile-only dependency plus an explicit test runtime dependency. This keeps a loose library JAR off the game classpath. The isolated bundle run disables both source bindings and stages the packaged RoA JAR in its own mods folder.

**Bundled release.** Produce the library JAR once, then embed it using ModDevGradle's `jarJar` configuration. Inspect `META-INF/jarjar/metadata.json` in the outer artifact. Verify the nested identifier, version range and module name, and ensure AzureLib and loose library classes are absent from the outer JAR.

The [ModDevGradle Jar-in-Jar guide](https://github.com/neoforged/ModDevGradle#jar-in-jar) explains embedded dependency identity. The build requests the Maven coordinates and compatibility range, then substitutes the local project variant with that exact capability. This keeps the identifier stable without a publication step. `checkMotionBundle` verifies the embedded ID, version range and bytes against the standalone artifact.

**Standalone release.** Publish the same versioned library artifact, sources, license, API documentation and example consumer independently. Other mods can depend on it without RoA. Keep RoA bundled by default. If a modpack needs an external library, offer a build that omits the nested JAR and retains the required dependency. Document one installation route per pack until mixed installations pass the checks below. Keep the library version independent of RoA and document breaking API changes with migration notes.

## Migration and release checks

| Step | Change | Exit check |
| --- | --- | --- |
| 1 | Create the module, move `PoseBlend` and its tests, wire RoA to the public API | Build the module without RoA on its classpath. Fail CI on references to `dev.ctrlneo.roa` or bundled RoA assets. |
| 2 | Extract layer evaluation and the AzureLib adapter. Keep RoA's current profiles and dispatch names. | Run `checkAnimationPlayback` against the real assets. Test reversals, masks, reload fades and two independent instances. |
| 3 | Extract sockets, camera composition and impulse sampling. Leave player rotation and input in RoA. | Move generic parts of `SocketCheck` and `RecoilCheck` into the module. Check Kettle alignment, Rattler fallback, slot switching and resource reload in RoA. |
| 4 | Package the nested mod and run the independent scanner example | Launch a packaged client and dedicated server with RoA, AzureLib, Photon and LDLib2. Launch the example with only its library and AzureLib dependencies. Verify each mod initializes once. |
| 5 | Rehearse publication against a local Maven repository | Test two consumers bundling compatible versions, a separate installed copy, and incompatible ranges. Require one active runtime or a clear loader error. Check for duplicate camera callbacks and mixins. |

Steps 1 through 5 have automated coverage. Before public release, repeat compatibility checks against real published versions as they become available. The [animation roadmap](animation-system.md) tracks synchronized playback, multiplayer checks, sockets, preview controls and the hand fitting prototype.
