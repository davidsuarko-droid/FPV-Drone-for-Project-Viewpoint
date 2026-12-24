# FPV Drone — specification

The document we were missing. Here are the agreements that must not be broken, and the list of
pitfalls we have already hit. Any change must conform to this; if a change
requires changing an agreement, we change it here and reread everything that depends on it.

## 1. What the mod consists of

| Piece | Where | What it does |
|---|---|---|
| `fpv.Quad` | `src/fpv/Quad.java` | Physics. Knows nothing about the game or about Viewpoint. Tested separately. |
| `fpv.Radio` | `src/fpv/Radio.java` | Radio gear through GLFW: channels, calibration, binding, buttons. Does not touch the game. |
| `fpv.Drone` | `src/fpv/Drone.java` | The glue: Viewpoint camera, settings, world, telemetry. |
| `fpv.GamePad` | `src/fpv/GamePad.java` | Detaches the transmitter from the character for the duration of a flight. |
| `fpv.Main` | `src/fpv/Main.java` | The bridge into Lua (`VFPVDroneJ`), the whole Lua side calls only this. |
| `fpvaddon.Entry` | `src/fpvaddon/Entry.java` | The entry point of the Viewpoint addon + the settings page. |
| `VFPV_OSD.lua` | `mod/.../lua/client` | OSD, keys, sound, feeding the world into the physics. |
| `VFPV_Setup.lua` | `mod/.../lua/client` | The radio setup screen (F10). |
| `fpv.CalibrateUI` | `src/fpv/CalibrateUI.java` | The same window outside the game (`calibrate.ps1`). |

Two jars: `FPVDrone.jar` is loaded by ZombieBuddy (it is visible to both Lua and the addon), `FPVDroneAddon.jar`
is loaded by Viewpoint — it holds only `Entry`, which calls `fpv.Drone`.

## 2. Coordinates and signs — the single source of truth

We got this wrong three times. Before changing a sign anywhere, reread this.

- **Game**: `x` east, `y` south, `z` in floors. A floor = **2.4494896 m**, a tile ≈ **1 m**.
- **Physics**: metres, a right-handed frame **east, north, up**. So `Y = -y_game`.
- **Drone body**: `x` forward, `y` right, `z` up. Thrust along the body's `+z`.
- **Body angular rates**: `p` puts the **left** side down, `q` lowers the **nose**, `r` turns the
  view **left**. The sticks are named the way the pilot sees them, so `p` and `r` carry a minus.
- **`euler()`** reads back: `roll+` right side down, `pitch+` nose up.
- **Viewpoint camera**: `pose(x, y, z, yaw, pitch, roll)` — game coordinates, angles **in degrees**,
  `yaw 0` points east and grows towards the game's `+y`, `pitch+` nose up, `roll+` right side down.
  **`|pitch| > 89` throws an exception.**
- At the vertical, heading and roll are inseparable. There the heading is taken from the direction of the "top of
  the picture", roll is zeroed, pitch is clamped to ±89. Do not freeze previous values: the view sticks and a
  flip "does not finish".

## 3. Threads

- `Drone.onFrame` is called by Viewpoint from **its own render thread**. The physics, the polling of the
  radio gear and the camera pose live there.
- **We do not touch the game world from there.** Everything game-related is fed by Lua from the game thread: the pilot's
  position, wind, a 3×3 map of solid tiles, sound, noise for zombies.
- The Java part **does not import game classes**: Build 42 is compiled for Java 25, our JDK 21 cannot read them.
  The only exceptions are through reflection by name (`GLFW`, `JoypadManager`, `GameWindow`).

## 4. Who overrides whom in the settings

1. `fpv-radio.cfg` is the source of truth for **channels, ends, centres, directions and switches**.
2. Addon settings: channel number `0` means "as in calibration", and if calibration or F10 have already
   assigned channels, the channel numbers from the page are not applied at all: an old number there overrode
   Mode on the 8th axis at every launch. The `Invert` checkboxes are applied
   **on top of** calibration (XOR), so that recalibration does not wipe them.
3. The keyboard controls arm and mode until the corresponding channel or button
   **actually moves**: a radio has more axes than are in use, and an empty channel must not keep
   the drone disarmed.

## 5. Project Zomboid and Viewpoint pitfalls

All of this was learned the hard way in this project.

1. **Viewpoint addons are scanned once at game start.** A mod enabled in an already running
   game will not appear in the list.
2. **`description` in `addon.properties` must be no longer than 128 characters**, otherwise the addon is rejected.
3. **Permissions are needed**: `permissions=camera` for capturing the camera. The other names: `combat`,
   `draw`, `models`, `shaders`, `lua`, `vram`.
4. **The game does not read Lua files as UTF-8.** Russian text in the code turns into garbage; everything that
   is shown goes through `Translate/<language>/UI.json` and `getText`.
5. **`string.gmatch` with a pattern that can match the empty string does not terminate** in Kahlua. The OSD is
   drawn on the main thread, so such a pattern hangs the whole game. The build has a check.
6. **The game rereads the axis dead zone from the controller on every read** — writing it into
   `JoypadManager$Joypad` is useless, only into the `Controller` itself.
7. **Axis number `-1` in the joystick fields crashes the game** every frame (array out of bounds).
8. **Steam Input replaces the radio with an Xbox gamepad**: a different name, a different number of axes, a different
   order. Calibration stores the device name, and the mod picks that same one.
9. The file with mod presets is `Zomboid/Lua/pz_modlist_settings.cfg`, a line of the form `Name:mod1;mod2;`.
   Without a name before the colon the import is silently skipped.

## 6. What must stay true

These statements are checked by tests (`QuadTest` — 138 checks, `WorldRulesTest` — 28,
`SeamTest` — 6) and must survive any change:

- hovering at a third of the stick with a thrust-to-weight ratio of 9:1 (thrust grows as the square of throttle);
- full stick gives exactly the rate set in the settings, the curve is monotonic and symmetric;
- sticks: right — right side down, push forward — nose down, yaw right — view right;
- angle holds the tilt limit and levels out when released;
- camera tilt raises the view and does not touch heading and roll;
- a flip does not tear the picture: the view step between frames equals the rate, not 180°;
- hitbox: a 15 cm disc, the tile map is read the right way round;
- a sharp rotation costs altitude, the ground holds it up when close, motors do not spin up instantly;
- propwash shakes on a fast descent and does not shake when switched off;
- the battery drains in a reasonable time, voltage sags under current.

## 7. How to check

- Physics, world rules and the seam — `build.ps1` (builds, runs all three sets).
- Radio gear — `calibrate.ps1` (a window outside the game) or `F10` in the game (channel binding).
- In the game — the sandbox preset `FPV Drone Test` (no zombies), see `TESTING.md`.
- For anything odd, start with `console.txt`: everything is tagged `[FPVDrone]`.
