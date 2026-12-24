# What the mod is compatible with

For the Workshop page. Three grades, and only the top two may be written on the page.

- **Integration**: the mod knows about the other mod and does something with it.
- **Played by the maintainer**: it is in their mod list and the two work together.
- **By code**: read through, no reason for a conflict found, not checked in the game.

| Mod | Workshop ID | Grade | What exactly |
|---|---|---|---|
| Project Viewpoint | 3809306528 | required | the camera; draws the model, the explosion and the lens |
| ZombieBuddy | 3619862853 | required | Java to Lua |
| Deep Snow | 3841675458 | integration, not checked in game | snow depth, trails, landing mark |
| Viewpoint Advanced Movement | 3812702301 | integration, not checked in game | the pilot's prone poses: `VPAM_Prone`, `VPAM_ProneBack` |
| Authentic Z, Tomb's Wardrobe, ALICE, Haven | various | by code | the modeller has numbers for 16 backpacks, for now one shared position is used |
| Rax's Cheat Menu | 3815818643 | conflict removed | uses F6; our Payload no longer has a key |
| Rax's SimBuilding | 3834974729 | played by the maintainer until 17.12 | currently disabled |
| Viewpoint - Right Click Fix | 3819018807 | played by the maintainer | |
| OldPoint | 3815999052 | integration, not checked in game | top-down view: with the goggles on it goes away, after the flight it returns with the same rotation; without goggles the top-down view hangs above the drone |
| Viewpoint Immersive Camera Motion (Bodycam) | 3818432217 | integration, not checked in game | while the goggles show the drone, it is paused: its mouse roll, footsteps and lens were being added on top of the drone camera (08.12) |
| Viewpoint - Classic Third-Person Camera | 3812702301 | played by the maintainer until 17.12 | currently disabled; shares a Workshop item with Advanced Movement |
| Viewpoint Placement Fix | 3816521966 | played by the maintainer | |
| Viewpoint TV Screens | 3836586936 | played by the maintainer | |
| 6336 3D models for Viewpoint [42.23] (formerly 6282) | 3837839594 | optional, integration, not checked in game | with it the drone collides with the real 3D shape of railings, tables, fences: you can fly between posts and under a table. Without it everything still flies; such objects are just a solid block, the way the game itself sees them. Optional because the drone does not need it and not everyone has it (08.12) |
| ViewpointDLSS | 3839225283 | played by the maintainer | fisheye copies the finished frame; with an upscaler the middle is softer |
| True Weathers & Lighting | 3813908957 | by code | the weather is taken from the game |
| Louisville Jump | — | played by the maintainer until 17.12 | currently disabled, the folder in Zomboid\mods is empty — looks like a broken link |
| Project Viewpoint ADS | 3812612054 | played by the maintainer | enabled together with the drone on 17.12 |
| True Ballistics | 3812864848 | played by the maintainer | enabled together with the drone on 17.12 |
| Radial Cursor | 3821900767 | played by the maintainer | enabled together with the drone on 17.12 |
| Drive-By Shooting | 3826176290 | played by the maintainer | enabled together with the drone on 17.12 |
| Voxel Lamp Fix | 3841378359 | played by the maintainer | enabled together with the drone on 17.12 |
| Horse Solid | 3820421584 | played by the maintainer | enabled together with the drone on 17.12 |
| Viewpoint Foraging | 3814994364 | played by the maintainer | enabled together with the drone on 17.12 |
| Fletcher Viewpoint | 3813857786 | played by the maintainer | enabled together with the drone on 17.12 |
| Knox Lens | — | played by the maintainer | enabled together with the drone on 17.12 |

"Played by the maintainer" means: the mod is enabled in their list (checked 17.12.2026) and they have not complained of a conflict. They were not tested one by one.

Our keys: X, comma, period, F7, F8, F9, F10. Shared with the game are X (racking a gun: with a gun in hand the drone does not take off) and F10 (screenshot). They can be changed
in the game options, `[FPV Drone]` section.

## Noticed, not investigated

- **Modded cars lose parts** (the hood and so on) when you fly up to them on the drone (18.12.2026).
  Without the drone, according to the maintainer, this does not happen. Most likely the game decides which parts of a car
  to draw by the distance to the character, not to the camera: the drone shows what the character is not supposed to see.
  Not checked; left for after the release.
