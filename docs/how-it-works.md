# How the mod works inside

What lives where and which rules to keep is in [CONTRIBUTING.md](../CONTRIBUTING.md); the physics is in
[physics.md](physics.md). This file covers what is not obvious from the code at first glance.

## How it is put together

Two parts, both built from one `src/` tree:

- `mod/42/media/java/client/FPVDrone.jar` — loaded by ZombieBuddy. Physics (`Quad`), radio gear
  (`Radio`), the camera link (`Drone`), the bridge into Lua (`Main`, table `VFPVDroneJ`).
- `mod/42/media/viewpoint/addons/fpv-drone/FPVDroneAddon.jar` — the Viewpoint addon, one entry
  point `fpvaddon.Entry`: hands the context to `fpv.Drone` and builds the settings page.
- `mod/42/media/lua/client/VFPV_OSD.lua` — OSD, keys, propeller sound, feeding the physics the
  player's position / wind / "there is a wall here", saving the calibration.

**Why the Java part knows nothing about the game at all.** Build 42 classes are compiled for Java 25, and the JDK on
the machine is 21 — the compiler simply cannot read them. So everything game-related went into Lua (which runs
in the game thread anyway), and GLFW is looked up by name through reflection. A pleasant side effect: from
Viewpoint's render thread we do not touch the world at all, so there is nothing to crash on a chunk swap.

**Units.** The game counts x to the east, y to the south, z in floors; Viewpoint renders a floor as
2.4494896 m, a tile ≈ 1 m. The physics inside is metres in a right-handed frame (east, north, up),
conversion only at the boundary.

**Loops and the camera limit.** Viewpoint does not accept |pitch| > 89°, so "nose straight at the zenith"
cannot be expressed. Everything else can, including flying upside down (that is just a roll of 180°, and
roll is not limited). Going over the top, atan2 itself flips heading and roll by 180°, which at
a pitch of 89° differs from the neighbouring frame by only 2°, so a loop is visually continuous.
In the last degree near the zenith heading and roll stop being separable — there the last
good pair is held (the nose spends 2.5 ms in this zone at 800 °/s). Checked by a test: the maximum
view step between frames is 12°, that is exactly the rate, without jerks.

## About a specific radio

`tools/probe-radio.ps1` reads the radio bypassing the game (read only, 30 s of samples, a per-axis
summary) — handy for understanding what exactly it outputs:

```powershell
powershell -NoProfile -File tools\probe-radio.ps1 30
```

The transmitter the mod is tested on is a RadioMaster T8 Lite (VID 0x03EB / PID 0x6200, name
`RADIOMASTER SIM`, measured 30.11.2026). It declares **8 axes** (16 bit, 988..2012 µs) and **8 buttons**,
and all the switches arrive as **axes** CH5–CH8; no buttons arrive at all. The old `probe-radio.ps1`
saw only 4–6 axes: winmm gives no more than six; in the game GLFW sees all eight. On other
transmitters a switch may also arrive as a **button** (EdgeTX: everything above CH8 in the mixer), which is why arm
and mode can be bound to a button too (`armButton` / `modeButton` in the settings, 0 = take from the channel).
The calibration screen shows both channels and buttons as live bars — you flick a switch and see what
moved.

Which channel does what (AETR or TAER) depends on the model in the radio, so the default is
AETR, and the order is changed in the settings without rebuilding.
