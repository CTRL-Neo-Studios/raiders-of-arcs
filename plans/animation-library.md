# A bundled animation library for RoA

**Status** — Proposal. `ctrlmotion` is a working name. Confirm availability and choose the public name before the first distributed build.

Build the reusable animation code as a second NeoForge mod in this repository. Ship its JAR inside RoA with Jar-in-Jar. Players keep installing RoA and AzureLib as they do today. A second developer can use the very same library JAR without installing RoA. Publishing it later should be a distribution change with no model migration.

## Identity and layout

| Identity | Proposed value |
| --- | --- |
| Gradle project | `:ctrlmotion` in `ctrlmotion/`, with RoA remaining the root project |
| NeoForge mod ID and resource namespace | `ctrlmotion` |
| Java base package and automatic module name | `dev.ctrlneo.ctrlmotion` |
| Maven coordinates | `dev.ctrlneo:ctrlmotion-neoforge-1.21.1:<library_version>` |
| Release baseline | Java 21, Minecraft 1.21.1, NeoForge 21.1.268, AzureLib 3.2.11 |

Give the module its own version property, `build.gradle`, `src/main/templates/META-INF/neoforge.mods.toml`, entry point, tests and publication. Share the root Gradle wrapper, toolchain and dependency versions. Expand metadata with the module's own properties so the root `mod_id=roa` cannot leak into the nested JAR. Library-owned resources go under `assets/ctrlmotion/`. Leave the existing `roa:*` registry IDs, asset paths, saves and `roa-client.toml` intact.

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

Expose immutable definitions and per-instance playback through `dev.ctrlneo.ctrlmotion.api`. Keep client-only integration in `api.client` and AzureLib implementation details in `internal.azure`. Avoid exposing AzureLib controller classes through common signatures.

1. A consumer registers a **rig definition** under its own resource ID, such as `roa:kettle`. It supplies the asset locations, layer order, masks, clip bindings and optional socket names. Reject duplicate IDs and report missing required bindings with the rig ID.
2. A **playback instance** holds mutable state for one holder, item instance, hand and view. Two identical stacks, an inventory preview and a remote player must never share a clock. The consumer supplies identity and lifecycle signals.
3. The consumer updates targets and submits one-shot events. The library advances each instance once per logical update. Rendering samples the same fractional time for pose, camera and FOV without advancing state again. Preserve velocity on reversal.
4. Return the evaluated pose, socket transforms and camera offsets to the host. Only the host decides whether an offset affects the view, player look or neither. The library sends no packets and registers no keybinds.
5. Release playback on removal or disconnect. Invalidate cached model and bone references on resource reload. A missing optional socket leaves the authored pose intact.

Map semantic roles such as `aim` and `camera` to the existing `roa_aim` and `roa_camera` groups in the RoA profile. Keep `weapon.*` clip names and `base_controller` / `fire_controller` dispatch IDs there too. A separate mod should be able to animate a handheld scanner with different names. Let the Blockbench preview read the same bindings when it gains profile support, with the current defaults for older projects.

## Building and distributing

**Development.** Include `:ctrlmotion` in `settings.gradle`. Use a project dependency for RoA compilation and bind each mod's main source set once in ModDevGradle runs. Provide a library-only run with AzureLib and a tiny test consumer outside the published artifact. Keep `gradlew.bat build` as the local build entry point.

**Bundled release.** Produce the library JAR once, then embed it using ModDevGradle's `jarJar` configuration. Inspect `META-INF/jarjar/metadata.json` in the outer artifact. Verify the nested identifier, version range and module name, and ensure AzureLib and loose library classes are absent from the outer JAR.

The [ModDevGradle Jar-in-Jar guide](https://github.com/neoforged/ModDevGradle#jar-in-jar) describes different identity rules for subprojects and external dependencies. A project dependency can derive its identifier from the root and subproject names. For distributable builds, publish the module to a build-local Maven repository first and resolve its intended release coordinates for embedding. Use a separate release build invocation so dependency resolution sees the staged artifact. Check the generated identity against the published coordinates in CI. Keep an explicit tested compatibility range in sync with RoA's loader metadata.

**Standalone release.** Publish the same versioned library artifact, sources, license, API documentation and example consumer independently. Other mods can depend on it without RoA. Keep RoA bundled by default. If a modpack needs an external library, offer a build that omits the nested JAR and retains the required dependency. Document one installation route per pack until mixed installations pass the checks below. Keep the library version independent of RoA and document breaking API changes with migration notes.

## Migration and release checks

| Step | Change | Exit check |
| --- | --- | --- |
| 1 | Create the module, move `PoseBlend` and its tests, wire RoA to the public API | Build the module without RoA on its classpath. Fail CI on references to `dev.ctrlneo.roa` or bundled RoA assets. |
| 2 | Extract layer evaluation and the AzureLib adapter. Keep RoA's current profiles and dispatch names. | Run `checkAnimationPlayback` against the real assets. Test reversals, masks, reload fades and two independent instances. |
| 3 | Extract sockets, camera composition and impulse sampling. Leave player rotation and input in RoA. | Move generic parts of `SocketCheck` and `RecoilCheck` into the module. Check Kettle alignment, Rattler fallback, slot switching and resource reload in RoA. |
| 4 | Package the nested mod and run the independent scanner example | Launch a packaged client and dedicated server with RoA and AzureLib. Launch the example with only its library and AzureLib dependencies. Verify each mod initializes once. |
| 5 | Rehearse publication against a local Maven repository | Test two consumers bundling compatible versions, a separate installed copy, and incompatible ranges. Require one active runtime or a clear loader error. Check for duplicate camera callbacks and mixins. |

The first useful milestone is step 1. It establishes a real compile boundary while keeping current animation behavior easy to compare. Attachment support, IK and visual effects can then evolve against that boundary. See the [animation roadmap](animation-system.md) for their gameplay and preview work.
