# Animator authoring roadmap

Proposed follow-up to the [visual effects milestones](first-person-effects.md#remaining-effects). The goal is for an author to find, change and preview one item's animation behavior without tracing the Java runtime. Use Rattler as the first example and Kettle to check backward compatibility.

## What works today

The [rig profile format](../README.md#rig-profiles) already supports optional seconds and linear or smoothstep curves for aim, sprint and action. In [Rattler's rig](../src/main/resources/assets/roa/ctrlmotion/rigs/rattler.json), changing `transitions.sprint` changes the shared sprint blend. Separate timings for entering and leaving sprint are proposed below.

Keep reusable curve sampling, blending and diagnostics in CtrlMotion. RoA supplies item state, attachment rules, gameplay timing and the mapping from inputs to layers. Preserve the [current playback behavior](animation-system.md#current-runtime) for existing profiles.

## 1. Directional transitions

Let authors set distinct entry and exit durations and easing. Resolve a specific transition first, then the existing role setting, then today's item and client defaults. Show the effective value and its source in the playback inspector.

**First test.** Change Rattler's sprint entry time alone. Verify that leaving sprint, Kettle's timing and server behavior stay unchanged. Reverse midway through the blend and check for a visible jump.

## 2. Programmable state transitions

Allow rules to match a source state or any state, a destination and named conditions supplied by the host. Define priority, interruption and fallback behavior. Preserve independent overlapping layers. Reject ambiguous rules with a profile path and an actionable error.

**First test.** Compare idle-to-aim and sprint-to-aim with an any-state aim fallback. Interrupt with reload and a slot change. Verify that the visible pose, FOV and input sensitivity stay synchronized.

## 3. Editable procedural animation curves

Expose separate item and camera motion curves with named channels, key times, values and interpolation. Define time units and how successive events combine. Preserve the current procedural motion when no curve is supplied.

**First test.** Edit a single visual channel, then compare sampled values at several frame rates. Verify continuity during overlapping events and recovery after deselection.

## 4. Attachment modifiers

Let RoA provide per-stack modifiers for animation timing and procedural motion. Document their order, limits and interaction with client accessibility preferences. Keep the base profile immutable. Leave attachment inventory and gameplay balance to the gameplay roadmap.

**First test.** Equip two otherwise identical stacks with different modifiers. Switch between them mid-blend and check for leaked settings. Removing the modifier should restore the base values.

## 5. Authoring and preview tools

Start with a documented example and diagnostics that show the active rule, blend progress, curve values and contributing modifiers. Extend the Blockbench preview with transition scrubbing and interruption controls where the editor can reproduce runtime behavior. Clearly mark inputs that require in-game review.

**Acceptance check.** An author can locate Rattler's sprint entry setting, change it, preview a reversal, reload resources and verify the result in the inspector. Keep the previous valid profile when an edit fails validation. Finish with the existing animation and two-client checks.
