# A bundled animation library for RoA

**Status** — The first extraction is implemented. CtrlMotion 0.1.0 builds independently and ships inside RoA. The standalone release is still in development.

Players install RoA and AzureLib as before. The standalone library JAR and the JAR nested inside RoA are byte-identical. Keep existing model files, clip names, controller names and item IDs stable during extraction.

## Running the checks

Use Java 21 from the repository root.

| Command | Result |
| --- | --- |
| `gradlew.bat build` | Builds both mods and runs animation, isolation and bundle checks |
| `gradlew.bat :ctrlmotion:build` | Compiles the library and runs its headless scanner example without RoA on the classpath |
| `gradlew.bat checkAnimationPlayback` | Samples 641 frames per RoA rig and prints a fingerprint of ordered local bone positions, rotations and scales. Compare builds with the same assets. |
| `gradlew.bat runBundledData` | Loads the packaged RoA JAR with NeoForge data generation under `build/bundle-run/`. Inspect `logs/debug.log` there for one mod container per entry point. |
| `gradlew.bat :ctrlmotion:publish` | Stages the library, sources and Maven metadata in `ctrlmotion/build/staging/` locally |

The [scanner example](../ctrlmotion/src/test/java/dev/ctrlneo/ctrlmotion/ScannerCheck.java) constructs two isolated playback instances with its own clip names. The [RoA integration check](../src/test/java/dev/ctrlneo/roa/foundation/animations/animators/AnimationPlaybackCheck.java) uses the shipped Kettle and Rattler tracks and a synthetic rig for exact layer assertions.

The migration comparison matched pre-extraction playback for both rigs and all packaged RoA assets. Both source-set and bundled data generation loaded the two mods. Visual framing, multiplayer, resource reload during playback and a dedicated-server launch still need live validation.

## Identity and layout

| Identity | Value |
| --- | --- |
| Gradle project | `:ctrlmotion` in `ctrlmotion/`, with RoA remaining the root project |
| NeoForge mod ID and resource namespace | `ctrlmotion` |
| Java base package and automatic module name | `dev.ctrlneo.ctrlmotion` |
| Maven coordinates | `dev.ctrlneo:ctrlmotion-neoforge-1.21.1:<library_version>` |
| Release baseline | Java 21, Minecraft 1.21.1, NeoForge 21.1.268, AzureLib 3.2.11 |

The module owns its [build script](../ctrlmotion/build.gradle), loader metadata, entry point, tests and publication. The root Gradle properties define `ctrlmotion_version` separately from `mod_version`. Library-owned resources belong under `assets/ctrlmotion/`. RoA keeps its registry IDs, asset paths, saves and `roa-client.toml`.

The dependency direction is **RoA → CtrlMotion → AzureLib**. RoA also uses AzureLib directly for existing controllers and dispatch. Keep AzureLib external and declare it in both mods' loader metadata while both import it. RoA declares a required dependency on `ctrlmotion`. The library has no dependency on RoA. Start with both mods present on both sides and isolate all rendering behind a physical-client entry point. A dedicated server must load the common API without resolving Minecraft client classes. See [NeoForge 1.21.1 mod files and entry points](https://docs.neoforged.net/docs/1.21.1/gettingstarted/modfiles/).

## What moves

| Current code | Library responsibility | RoA responsibility |
| --- | --- | --- |
| `PoseBlend`, `AdsStateManager`, `GunAnimationStateManager` | Time-based blending, reversal, sampling and per-instance state | Input intent, item stats, config values and selection changes |
| `GunAnimationLayers`, `GunAzItemAnimator` | Ordered layers, masks, fades, clip lookup and AzureLib clock correction | Clip names, channel masks, action priorities, controller IDs and item profiles |
| `GunModelRenderer`, `GunItemRenderer` | Animated socket transforms and weighted alignment | Renderer registration, asset locations, active attachment selection and fallback pose |
| `RecoilManager`, `ItemCameraMotion` | Independent impulse curves, camera track sampling and composition | Event acceptance, strength, accessibility policy and applying changes to player look |
| RoA mixins, packets, items and data components | No dependency on these types | Gameplay, synchronization, FOV, sensitivity and vanilla rendering hooks |

Leave the Blockbench plugin and keyframe sorting task with RoA initially. Extract the sorter as an opt-in build convention if a second consumer needs it. A runtime dependency should never rewrite another mod's resources.

## Small public API

The common API in `dev.ctrlneo.ctrlmotion.api` contains `RigDefinition`, `PoseBlend` and `ImpulseTrack`. The client adapters in `api.client` are `AnimationLayer`, `MotionItemRenderer` and `CameraTrack`. Only RoA installs its input and rendering hooks. The library registers no global animation handlers.

RoA creates an immutable definition in `GunAzItemAnimator.defaultRig` and passes it to both the renderer and animator. It still declares its ordered layers and clip policy in `GunAnimationLayers`. The following contract describes the longer-term API, including a shared registration mechanism and lifecycle management that remain open.

1. A consumer registers a **rig definition** under its own resource ID, such as `roa:kettle`. It supplies the asset locations, layer order, masks, clip bindings and optional socket names. Reject duplicate IDs and report missing required bindings with the rig ID.
2. A **playback instance** holds mutable state for one holder, item instance, hand and view. Two identical stacks, an inventory preview and a remote player must never share a clock. The consumer supplies identity and lifecycle signals.
3. The consumer updates targets and submits one-shot events. The library advances each instance once per logical update. Rendering samples the same fractional time for pose, camera and FOV without advancing state again. Preserve velocity on reversal.
4. Return the evaluated pose, socket transforms and camera offsets to the host. Only the host decides whether an offset affects the view, player look or neither. The library sends no packets and registers no keybinds.
5. Release playback on removal or disconnect. Invalidate cached model and bone references on resource reload. A missing optional socket leaves the authored pose intact.

Map semantic roles such as `aim` and `camera` to the existing `roa_aim` and `roa_camera` groups in the RoA profile. Keep `weapon.*` clip names and `base_controller` / `fire_controller` dispatch IDs there too. A separate mod should be able to animate a handheld scanner with different names. Let the Blockbench preview read the same bindings when it gains profile support, with the current defaults for older projects.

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
| 4 | Package the nested mod and run the independent scanner example | Launch a packaged client and dedicated server with RoA and AzureLib. Launch the example with only its library and AzureLib dependencies. Verify each mod initializes once. |
| 5 | Rehearse publication against a local Maven repository | Test two consumers bundling compatible versions, a separate installed copy, and incompatible ranges. Require one active runtime or a clear loader error. Check for duplicate camera callbacks and mixins. |

Steps 1–3 have automated coverage. Step 4 has a headless consumer and a packaged loader check. Next, validate the client and dedicated server, then exercise the version combinations in step 5 before public release. See the [animation roadmap](animation-system.md) for gameplay and preview work.
