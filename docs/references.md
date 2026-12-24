# Other people's FPV mods: what is worth taking from them

Two open projects, read in full from source (November 2026).

## Whose it is and what may be taken

| Project | What it is | Licence | What we may use |
|---|---|---|---|
| [Sam-DarkBall-Mods/ArmaFPV](https://github.com/Sam-DarkBall-Mods/ArmaFPV) | FPV drones for Arma 3, SQF, 42 functions | **GPL-2.0** | ideas and approaches only |
| [hammerill/libfpv](https://github.com/hammerill/libfpv) | “An FPV drone in any game”, C++: simulation server, client, OSD, renderer | **GPL-3.0-or-later OR MIT** | under MIT, the code too, with attribution |
| [AJ92/SimITL](https://github.com/AJ92/SimITL) | Betaflight SITL simulator, where libfpv's presets came from | GPL-3.0 | ideas only |

Important: libfpv's assets and presets (`assets/presets/`) are **GPL-3.0**, even when the code is
taken under MIT. The numbers for specific quads must not be copied from there; physical facts (motor
kV, prop diameter) may be, they are facts, not somebody else's work.

The mod itself is under GPL-3.0-or-later, while ArmaFPV is under GPL-2.0 without “or later”: they
cannot be mixed. From ArmaFPV we take only the logic, retold in our own words and written anew.

## Physics: what we lack (most useful first)

> This list was compiled in November 2026. Since then rotor drag, yaw from torques, motor heating
> and ground effect scaled by rotor size have been done. For how the model works now, see
> [`physics.md`](physics.md).

### 1. Rotor drag: the main one

`PhysicsParams.rotorDragFactor` in libfpv. We have only **quadratic** body drag, while on a real
quad most of the braking comes from the rotors: a force roughly **linear in speed** that grows with
rpm. This explains both of the pilot's opposite complaints from a single day — “it drifts badly” at
low speed and “the energy dies, I can't build up speed” at high speed: a single quadratic term cannot
be right at both ends at once. A linear term fixes both and removes the need to twiddle `dragScale`
blindly.

To compare numbers: their 5-inch racer has `frameDragArea.x = 0.0092` m² with
`frameDragConstant = 1.2`, that is 0.0068·v² N. We have `dragX = 0.016`, 2.4 times more, because our
only term is trying to do the rotors' job as well.

### 2. Yaw from rotor reaction

`quadMotorDir[4]` (1 = clockwise, -1 = counterclockwise) and `quadMotorPos[4]`. Yaw on a quad is
produced not by thrust but by a difference in the rotors' **drag torques**, so it is weaker and
slower than roll, and depends on throttle: at zero throttle a quad barely yaws. All three of our
axes get the same 700°/s, which never happens in real life.

### 3. Prop inertia instead of `motorTau`

`propInertia`, `propMaxRpm`. Their spool-up delay is not set by hand but falls out of the prop's
moment of inertia and the motor torque. Our `motorTau = 0.030` is a tuned stand-in for the same
effect.

### 4. Motor variance

`motorVariance = [0.96, 0.99, 0.974, 1.0]`. A real quad never hovers perfectly level, it always
drifts off a little. Four numbers and the drone comes alive.

### 5. Motor thermal model

`motorRth`, `motorCth`, `motorMaxT`: the windings heat up with the watts dissipated and burn out when overheated.
For gameplay: you cannot sit at full throttle for long, hovering costs more than flying.

### 6. Per-axis inertia tensor

`quadInvInertia` (770 / 430 / 770 for the racer): the same for pitch and roll, twice as heavy for
yaw. We have a single scalar `maxAngAcc` for all axes.

### 7. Gyro noise and frame harmonics

`gyroBaseNoiseAmp/Freq`, `frameHarmonic1/2Amp/Freq`. Doubly useful to us: as jitter in the picture
and as a source for the sound — our harmonics are currently made up out of thin air.

### 8. Ground effect

`maxGroundEffectDist = 0.042` m on their racer against our 0.45 m. Our value seems to be an order of
magnitude too high.

## Gameplay: ready-made recipes from ArmaFPV

### Link by ray, not by radius

`fn_fpv_getSignal.sqf` counts the **obstacles between the pilot and the drone** by ray tracing and
drops the signal by their number. This is exactly what the pilot asked for (“have the link fade a
bit inside houses”), and more honest than our simple radius. They also have repeaters as items in
the world (+2500 m of range) and jammers that kill the link. Both are a ready basis for items and
for PvP.

### Analog filter as a set of channels

`fn_fpv_ppfx_*.sqf`: signal quality `q` from 0 to 1 drives six independent effects — colour, grain,
blur, chromatic aberration, radial blur, “wet” film. Separately, `qDrop` is computed: a sharp fall
in quality gives a rougher breakup than a slow one. The effect's context: height above ground,
distance, range limit, whether and how strongly it is jammed. This is a ready-made layout for our
filter under Viewpoint's `shaders` permission.

### Other things they have

Assembling and disassembling the drone in the field, carrying it in a backpack, losing the goggles
for a lost drone, a destruction handler, maximum range settings via CBA.

## What of this is worth doing and in what order

1. **Rotor drag**: one linear term, fixes two complaints at once and settles the question of
   `dragScale`.
2. **Yaw from rotor torques**: the pilot has already noticed that “the reverse orbit is harder”.
3. **Motor variance**: four numbers, noticeably livelier.
4. Link by ray tracing: when we get to items and range.
5. Analog filter following their channel layout.
6. Motor heat and inertia tensor: once everything else is in place.
