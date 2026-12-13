# Raiders of ARCs (RoA)

A Minecraft 1.21.1 NeoForge gun mod inspired by ARC Raiders, featuring realistic weapon mechanics, attachment systems, and smooth animations powered by AzureLib.

## Project Overview

**Mod ID:** `roa`  
**Version:** 0.1.0-alpha  
**Minecraft Version:** 1.21.1  
**Mod Loader:** NeoForge 21.1.268
**Animation Library:** AzureLib 3.2.11

## Tech Stack & Dependencies

- **NeoForge 21.1.268** - Mod loader
- **AzureLib 3.2.11** - 3D model animation library
- **MixinExtras** - Enhanced mixin capabilities
- **Java 21** - Language version

## Core Design Philosophy

### Data-Driven Architecture
- All gun properties stored in **Data Components** (Minecraft 1.21's new system)
- Datapack-friendly for easy customization
- Network-synchronized for multiplayer compatibility
- Component-based approach for modularity

### Realistic FPS Mechanics
- **Client-side rendering** - Smooth FOV transitions, recoil, ADS
- **Server-authoritative gameplay** - All damage/firing handled server-side
- **No invulnerability frames** - Guns can rapid-fire without damage cooldowns
- **Physics-based projectiles** - Range-based gravity simulation

## First-person animation

The client blends `weapon.idle`, `weapon.sprinting` and `weapon.aim`. The sprint and aim `.in` and `.out` clips are optional authoring references. The runtime follows the current inputs even when you reverse direction halfway through a transition. Draw plays locally. The server still starts the action clips, including all three phases of reload.

After exporting from Blockbench, run `gradlew.bat processResources` and use **F3+T** in the development client. Gradle sorts numeric keyframes in the packaged copy so whole-second keys cannot jump ahead of fractional ones. Run `gradlew.bat checkAnimationPlayback` for a headless AzureLib check. Restart the client after Java changes.

See the [animation plan](plans/animation-system.md) and [playtest notes](sidenotes/animation-playtests.md).

## Previewing an item in Blockbench

1. In Blockbench, choose **File → Plugins → Load Plugin from File** and select [roa_kettle_view.js](tools/blockbench/roa_kettle_view.js).
2. Open an AzureLib project such as [kettle.bbmodel](src/main/resources/assets/roa/geo/item/weapons/kettle.bbmodel) and switch to **Animate**.
3. Click the viewport you want to use, then choose **View → Toggle RoA First Person**. Run it again to restore the previous view. In split screen you can keep one view locked while posing in the other.

Play or scrub the timeline. White corners mark the fixed frame. The amber plus signs move with the view so you can see the camera motion even against an empty background. Use **View → Toggle RoA Camera Motion** to compare with the level view and **View → Toggle RoA Frame Guides** to hide the guides.

### Editing camera motion

Select the **roa_camera** root group in the Outliner and keyframe its **Rotation** in degrees. X controls pitch, Y controls yaw, and Z controls roll. Keep it separate from the item hierarchy. Match the first and last poses of looping clips. When exporting geometry, keep **Export Empty Groups** enabled so the camera bone survives export.

On desktop, opening the preview for `geo/item/weapons/<name>.bbmodel` reads `models/item/<name>.json` under the same namespace. Toggle the preview off and on after changing the item JSON. The fallback is the project's right-hand Display transform, then identity. **View → RoA First Person Settings** lets you pick another item JSON and adjust aim zoom and camera strength for this project until you close it.

The preview uses a 16:9 frame, the AzureLib renderer offset and a 70° vertical field of view. It previews the selected clip and approximates aim zoom with a default multiplier of 0.8. Use Minecraft to judge live input blending.

In game, the first-person camera uses the most recently rendered AzureLib pose, one frame behind the item. Minecraft adds its own movement and equip motion. Set **accessibility.cameraMotion** in the client config to a value from 0 (off) to 1 (full motion). The frame guides only appear in Blockbench.

## Credits
Inspiration:
- ARC Raiders (game by Embark Studios)
- Simple Animated Guns (Fabric mod by elidhan) - Mixin patterns

Libraries:
- NeoForge Team
- AzureLib Team
- LlamaLad7 (MixinExtras)
