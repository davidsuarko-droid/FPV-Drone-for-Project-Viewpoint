# Flight physics: what is computed, why that way, and where the numbers come from

This file is for anyone who wants to understand how the drone flies, argue with one of the numbers
or add an effect of their own. The code is described in words, and every effect has three answers:
**in real life**, **here** and **where the number comes from**. If a number in the code finds no
explanation here, that is a bug in the document or in the code, and it is worth reporting.

The whole model lives in one file, [`src/fpv/Quad.java`](../src/fpv/Quad.java), and knows nothing
about the game: not a single `zombie.*` import. That is why
[`test/fpv/QuadTest.java`](../test/fpv/QuadTest.java) runs it without the game in a fraction of a
second. Everything the model needs from the world (height above the floor, ceiling, wind, weather)
is put into its fields by [`Drone.java`](../src/fpv/Drone.java).

**How to read the references.** A number in square brackets, for example [[1, Table 4]](#s1), leads
to a source at the end of the file, and after the comma comes the exact place in it: page, table,
formula. Almost all the sources are free. Every number is marked with its origin: **measurement**,
**theory** or **tuned** (picked by feel in flight). The summary table is in the section
[“Where each number comes from”](#where-each-number-comes-from).

**Recompute it yourself.** `python tools/physics_numbers.py` derives all the derived numbers in this
file from the formulas again, and with `--svg docs/img` it redraws the charts. The script uses no
libraries, and the build runs it and fails if a number in the text has drifted from its formula.

**Units and axes.** Everything is SI. World: east, north, up (ENU, right-handed). Body: x forward,
y **left**, z up, thrust along +z. The game's y axis points south, so `Drone` flips it at the
boundary. Angles going out follow Viewpoint's convention: yaw 0 is east, pitch+ is nose up,
roll+ is right side down.

## Map

```mermaid
flowchart LR
    S[Sticks] --> R[Rates and throttle curve<br/>Rates.java]
    R --> L[Angular rate loop<br/>track: lag + acceleration ceiling]
    L --> M[4-motor mixer]
    M --> T[Thrust: stick², voltage²,<br/>ESC cutoff, density, heat, water]
    T --> SP[Motor spool-up<br/>motorTau]
    SP --> A[Air: ground, ceiling,<br/>vortex ring, own wake]
    A --> F[Forces: body drag,<br/>rotor drag, wind]
    F --> I[Integration<br/>500 Hz]
    T -. current .-> B[Battery: cell curve,<br/>internal resistance, cold, heat]
    B -. voltage .-> T
```

One game frame is cut into steps no longer than 2 ms (`step` → `sub`), so even at 30 frames per
second the loop runs at 500 Hz, as in a flight controller. A frame longer than 0.25 s is clipped,
so that a freeze does not teleport the drone.

---

## Controls

### Rates and throttle curve — `Rates.java`

**In real life.** The flight controller turns stick deflection into an angular rate along a curve.
Betaflight has four kinds: Betaflight, Actual, KISS, Quick. Throttle goes through its own curve:
Throttle Mid, Throttle Expo and Throttle Limit.

**Here.** The same four curves and the same throttle curve, formula for formula, so that a profile
copied over from a real quad flies the same. The throttle curve is as in Betaflight 4.5
[[13, rc.c]](#s13):
`t = x − mid; out = mid + t·(1 − expo + expo·t²/span²)`, where `span` is the distance from Mid to
the end **on the same side** (to 0 below Mid, to 1 above it), and then `× limit/100`, like the SCALE
mode in [[13, mixer.c]](#s13). With Mid 0.5, Expo 0 and Limit 100 the throttle passes through
unchanged.

Two differences from the firmware. Betaflight computes the curve as a 12-point table with linear
interpolation, we use the formula directly. And Betaflight 2025.12 replaced the curve with two
Bézier curves through a new `thr_hover` point; we stay with the classic 4.5, because every pilot
knows its Mid/Expo.

**Numbers.** By default Actual 180 at the centre, 700 °/s at full stick (600 on yaw),
expo 0.40: that is how the maintainer flies. The limits and step of each number are the same as in Betaflight
Configurator. Profiles are stored in `Zomboid/fpv-rates.cfg`.

**Tests.** `InputTest`: “betaflight 1.00 / 0.70”, “quick 200 / 670”, “throttle: Mid 0.5…”.

### Angular rate loop — `Quad.track`, `sub`

**In real life.** A PID loop holds the commanded angular rate. Quickly, but not instantly, and it is
limited by what the motors can deliver. At idle the motors have almost nothing to work with, so a
quad at zero throttle handles poorly.

**Here.** Instead of a PID there is a first-order lag `tauRate = 0.018 s` with an angular
acceleration ceiling `maxAngAcc = 180 rad/s²`. That is how a tuned quad flies. Both numbers are
multiplied by the motor “authority” `0.25 + 0.75·√throttle`, and dirty air under the drone takes up
to 35 % of it away.

> ponytail: there is deliberately no real PID. In flight it is indistinguishable, and tuning it
> would be a hobby of its own. If someone needs one, `track` is replaced in one place.

**Angle.** The stick angle is turned into a target lean, up to `maxLean = 70°`, and converted into
an angular rate in proportion to `angleP = 7 1/s`. 55° felt weak (08.12.2026).

### Yaw

**In real life.** Roll is a thrust difference on a long arm: immediate and strong. Yaw is a
difference in the **drag torque** of rotors spinning in opposite directions: the force is much
smaller, the axis is the heaviest, and it can only appear after the motors have actually changed
speed. So yaw is slower and weaker, and at idle it almost disappears.

**Here.** `yawPower = 0.45` of roll authority, plus a ceiling `yawReach`: the full yaw rate only
from hover rpm upwards. It is the same thing an inertia tensor would say, where the yaw axis is
about twice as heavy. Tests: “yaw takes longer to come up than roll”, “yaw at idle is far weaker”.

### Four-motor mixer

**In real life.** The controller mixes the axis commands into the throttle: for roll two motors go
up and two down, for yaw the diagonal pairs. When a motor hits 100 % or idle, part of the command
is lost.

**Here.** The same, X layout, props out (front right and rear left are clockwise).
Motor 0 is rear right, then on around the circle. Whatever the mixer could not deliver is subtracted
from thrust, leaving no less than 35 %. So a hard flip at full throttle costs height, and at a third
of the throttle it costs nothing. This is the honest version of the old “rotationCost”. Idle is
5.5 %, as in Betaflight (`dshot_idle_value = 550` out of 10000 [[13, pg/motor.c]](#s13)): an armed
motor never stops. The test `theMotorsSitWhereTheySay` pins down which motor is where.

---

## Thrust

### Stick, voltage, density

**In real life.** Rotor thrust ∝ rpm², and the ESC keeps rpm roughly proportional to stick and
voltage. Cold air is denser and gives more thrust.

**Here.** `thrust = twr · m · g · stick²`, limited by `(V/Vnom)²`, so a sagging cell costs the
square of its sag. Density is `(273 + 20)/(273 + t°)`, about +4 % for every 10° colder than 20°.
`twr = 4`: hover at about half stick. A quad made “from whatever turned up” does not pull 9:1 like
a racing one.

### ESC cutoff

**In real life.** The ESC shuts off at about 3 V per cell: it protects the cell, and it can no
longer commutate below that anyway. Once off, it draws no current, the voltage bounces back, the
ESC switches on again, hence the familiar “sputtering” on an empty pack.

**Here.** Below 3.1 V per cell power is smoothly cut to zero by 2.8 V. It drops in 0.05 s and comes
back in 1.5 s. That asymmetry is what gives “one last weak climb, and then the ground”.

### Spool-up, heat, water

- **Spool-up** `motorTau = 0.030 s`: punching out of a dive is not instant.
- **Winding heat** ∝ current², cooling ∝ flight speed. Hovering in place warms a motor by about
  27°, full throttle standing still heads towards ~85°. Above 90° the motor starts delivering less,
  and the drone sags before anything burns out. Fire nearby heats and does not cool.
- **Water.** Rain soaks the frame in about 90 s of downpour, and its own props dry it. Above 55 %
  wet, a single motor skips for 0.12–0.32 s and the drone drops that corner. Tests:
  “a minute of hard rain soaks it”, “soaked, a motor stops now and then”.

---

## Air

This is the newest part of the model (08.12.2026), and it has the most knobs for tuning.
The starting quantity for everything is the **induced velocity**: how fast the discs push air down.

```
v_h = √( T / (8·ρ·π·R²) )        four discs of radius R, ρ = 1.225 kg/m³
```

This is momentum theory (**theory**: [[1, p. 2]](#s1), [[10, Eq. 7]](#s10)). For a 5" (R = 63.5 mm,
650 g) in a hover it comes out to **≈ 7.2 m/s**. For comparison: for a 572 g drone with 12.95 cm
props the same formula gives 6.66 m/s [[3, Table I]](#s3), and measured peak velocities below a
drone can be up to 25 % higher than calculated [[3, Sec. VI-A]](#s3).

The rotor radius is not set separately; it is estimated from mass: `R = 0.0635·∛(m/0.65)`
(**tuned**: the assumption that the prop grows as the cube root of mass). So a 30 g whoop gets
~23 mm. Methods: `rotorR()`, `inducedV()`.

### Ground

**In real life.** The flow from the rotors is reflected by the floor and props the drone up. The
classic result for a single helicopter rotor is Cheeseman–Bennett, at the same power:
`T/T∞ = 1/(1 − (R/4z)²)` [[8, Eq. 2, Fig. 4]](#s8), that is +33 % at a height of 0.5R, +7 % at R,
+1.6 % at 2R. It fits a multirotor poorly (**measurement**: [[7]](#s7) builds a separate model for
it; for why, see [[6]](#s6)). On a test stand with one rotor right at the ground it came to almost
+25 % thrust [[4, Fig. 7]](#s4), while for a pair of rotors side by side the flow shoots up in a
fountain between them, and near the ground thrust even dips at first (around z/R ≈ 1.5
[[4, Sec. 3.5]](#s4)).

**Here.** Up to `groundEffect = 18 %` extra (**tuned**, below the test-stand 25 %), falling off
linearly to a height of **2.4R**: 15 cm for a 5", 5 cm for a whoop. At 2.4R about one percent is
left by Cheeseman–Bennett too, so that is where we cut it off. The reach used to be a fixed 15 cm,
and the whoop “floated” too high above the floor. Below 4R the flow comes back from the sides and
shakes a little (**tuned**).

### Ceiling

**In real life.** Under a ceiling the air has nowhere to get into the discs from above, and the
drone is sucked upwards. The effect is sharp and unstable: the closer, the harder it pulls. On a
test stand it is +50…100 % thrust right at the ceiling [[4, Sec. 3.3]](#s4). With a gap of 1–2 mm a
rotor gives 1.5–2.5 times more thrust [[9, Fig. 3]](#s9), but a drone in the game never gets that
close. Classic helicopter theory is good enough for the ceiling [[7]](#s7).

**Here.** The Sanchez-Cuevas fit to their test stand (**measurement**):
`T/T∞ = 1/(1 − (R/(z + 0.0378))²/6.924)`, where z is the distance from the discs to the ceiling
[[4, Eq. 3, Fig. 6]](#s4), [[5, Sec. 3.1]](#s5). For a 5" that is +3 % at 10 cm and +8 % at 5 cm.
`Drone` supplies the distance to the ceiling (`overhead`). A separate ceiling-touch rule keeps the
centre from getting closer than 12 cm, so the effect feels mild: you have to ease off the throttle.

![Ground and ceiling thrust boost on a 5": our line against Cheeseman–Bennett and the Sanchez-Cuevas fit](img/ground-ceiling.svg)

Our ground effect right at the floor is stronger than the single-rotor formula but weaker than the
test-stand 25 % [[4]](#s4), and it ends at 2.4R instead of trailing off in a tail.

### Vortex ring state (propwash, VRS)

**In real life.** If you descend along the thrust axis into your own flow, the air starts
circulating round and round through the discs. Thrust drops and wanders, the drone shakes. This is
the propwash every pilot knows [[12]](#s12). As fractions of the induced velocity (**theory from all
the wind tunnel and flight tests**: [[1, Table 4, p. 24]](#s1)):

| Descent speed along the axis | What happens |
|---|---|
| < 0.2·v | nothing |
| 0.2…0.45·v | building up |
| 0.45…1.5·v | full ring |
| 1.5…2·v | going away |
| > 2·v | windmill state, clean flow ([[1, p. 2]](#s1)) |

Sideways speed above 0.95·v blows the ring away [[1, p. 14]](#s1). The thrust fluctuations are
random, with no fixed frequency [[1, pp. 7, 13]](#s1). For a multirotor in a wind tunnel the mean
thrust loss in the ring is **up to 20 %**, with the minimum at a descent of about 1.2·v; tilt swings
up to ±10° against ±2° in a hover (**measurement**: [[2, Fig. 8, p. 10]](#s2); admittedly this is a
variable-pitch multirotor for Mars, not our FPV).

The main consequence. What matters is not “falling fast” but “falling fast **relative to your own
flow**”, and the flow grows with throttle. So a drop at zero throttle is clean (the flow is weak,
windmill state), while throttle on the way out of a dive drives the drone straight into the ring.
Move forward and the shaking goes away.

**Here.** Exactly this table (`smooth` is a smooth step) applied to the air velocity along the
thrust axis, **in body axes**, so everything works correctly upside down. The knobs:

- `vrsLoss = 0.2`: how much thrust the full ring takes away (**measurement** [[2]](#s2));
- `propwash = 0.45`: how strong the shaking is (**tuned**);
- `wash`: how “dirty” the air is, 0…1, with a 0.25 s filter.

![Vortex ring depth for a hovering 5": against descent speed along the axis, at different sideways speeds](img/vortex-ring.svg)

The shaking itself is noise smoothed over 0.03 s: a 5–10 Hz tremor. Real propwash vibration lives
at 20–100 Hz [[11]](#s11), and the screen will not show it, so we keep the part you can see. The
shaking is added to the angles **after** the loop: you see what the loop did not manage to damp.

**Tests:** “punching out of a 6 m/s drop rings it”, “and in the ring it sags”, “propwash shakes it
on a fast drop”.

### Own wake

**In real life.** A drone, like a helicopter, leaves a wake behind: descending air that in forward
flight rolls up into a pair of vortices. In a hover the jets of the four rotors merge at about
1.5–2.5 motor-to-motor distances l, and further down the flow behaves like a round turbulent jet
(**measurement** [[3, Sec. V]](#s3)): centreline velocity `U = 10.11·v_h/(s/l + 5.8)`, half-width
growing by 0.077 for every metre down [[3, Eqs. 5, 6, 9]](#s3). For a 5" (l ≈ 0.27 m) that is ≈ v_h
at a depth of 1 m and about 0.6·v_h at 3 m. In flight the wake rolls up into a vortex pair, as
behind a wing, and sinks at `w ≈ T/(2πρVb²)`: for a 5" that is ~1.3 m/s at 10 m/s and ~0.7 m/s at
20 m/s. This is an **estimate** from the wake theory of a wing with span b ≈ 0.25 m; nobody has
measured it on a quadcopter. By the same estimate it lives for about 1–2 s, less in wind. Flying
into its own wake, the drone gets a flow of several metres per second from above: the prop loses
its “bite”, thrust drops, the drone gets jolted.

**Here** (`wake()`, once per frame). The drone leaves **puffs** behind: a ring buffer of 128, a new
one every 0.05 s or every 1.5R of travel.

- **Birth.** A puff appears below the drone. Its velocity points along −thrust axis, and its
  magnitude is the induced velocity with Glauert's correction for forward flight (**theory**
  [[1, p. 3]](#s1), [[10, Eq. 9]](#s10)): `v_i = √((−V² + √(V⁴ + 4v_h⁴))/2)`. Initial radius 2.7R
  (**tuned**: the discs plus the frame).
- **Life.** The puff slows down with time constant `τ = 68·R/v_h` (**tuned** to the 1–2 s wake lifetime):
  ~0.6 s for a 5", ~0.35 s for a whoop, faster in wind. The wind carries it off, it spreads at
  `0.08·|w| + 0.05` m/s (0.08 as for the jet [[3]](#s3)) and lives up to 3 s.
- **Encounter.** For the first 0.25 s a puff is not counted: it is still the drone's own jet, which
  the ring already covers. After that, if the drone is inside a puff, the puff's flow (with a smooth
  weight from centre to edge) is added:
  - to the air used for drag;
  - to the thrust loss: `1 − w_down/(3.7·v)`, where 3.7 is the ratio of the prop's pitch speed
    (~25 m/s in a hover) to the induced velocity, that is ~3–4 % of thrust per m/s of downflow
    (**estimate**);
  - to the shaking: the mean flow dies out first, the turbulent “tail” lasts 2.5 times longer.

The `wakeLife = 1.0` knob stretches or shrinks the wake's life. At 0 the wake disappears almost at
once.

![How the flow in a wake puff dies out: 5", whoop and a 5" in a 4 m/s wind](img/wake-puff.svg)

**Test:** “dropped into the air it left, it loses lift”. The drone hovers for 1.5 s, is lowered
1.5 m into its own air, and sags noticeably more than a drone in clean air.

> ponytail: 128 puffs and spheres instead of a real vortex pair. At 20 m/s that is about two
> seconds of “line”, which is roughly how long a real wake holds its shape. What is missing: the
> roll towards the near edge of the wake (a drone that clips the wake sideways should be rolled
> over). That is ~8 lines, if it is ever needed.

### Wind

**In real life.** A steady wind is hardly a problem for a 650-gram quad: it leans into it and
drifts. What throws it around are gusts (one and a half times stronger than the mean) and
mechanical turbulence from houses and trees.

**Here.** `windMean` from the game's weather (`windScale` in the settings), plus slow gusts with a
3 s filter (`gustiness = 0.45` of the mean, three times less vertically), plus fast 0.4 s buffeting
(`turbulence = 0.7 m/s`). Wind goes into the air velocity used for drag and carries the wake off.

### Drag

**In real life.** The body produces quadratic drag. But most of a quad's braking comes from the
**rotors**: a disc moving sideways meets the air unevenly. This force is roughly linear in speed,
grows with thrust and acts only in the plane of the discs. A single quadratic term cannot be right
at both low and high speed: the quad either “slides” or “bogs down”.

**Here.**

- Body: `dragX = dragY = 0.016`, `dragZ = 0.022` N/(m/s)². The belly is the largest face, so
  acceleration at full tilt tops out at about 130–160 km/h, and a dead drone falls at ~17 m/s.
- Rotors: `rotorDrag = 0.30` N/(m/s) at hover thrust, scaled by thrust and mass.
- `dragScale` (`drag` in the settings): one knob for all the drag at once, because “how far it
  coasts” is the first thing a pilot feels.

---

## Battery

Described in detail in the comments of `Quad.java`. In short, what is modelled:

| Effect | How |
|---|---|
| LiPo discharge shape | table of cell resting voltage: sharp drop at the start, plateau, cliff at the end |
| Sag under current | internal resistance `resistance` (14 mΩ is a good cell) |
| Fatigue towards the end | resistance × `1 + 14·(1−charge)⁸`: mid-pack flies like a full one, an empty one does not fly |
| “Comes back” after a punch | the slow part of the sag, 1.4 s |
| Current depends on voltage | current and voltage are solved together, in one formula, not in a loop |
| A greedy flight is shorter | above 5C some of the charge is lost |
| Cold | less capacity, more resistance; below −10° a second regime, towards −35° the cell is a brick |
| The cell heats itself | I²R inside, a warm cell is better: “warm it in your pocket” works |

Current: `maxAmps · stick^1.85`. A 5" hovers at ~11 A.

## Hitting the ground

Flat, the drone slides. Tilted, the edge of a prop touches first, catches, and the drone flips over
it. An impact is counted **once**, at touchdown (`strike`). After an impact the rotors have almost
no control for 0.2 s. A drone left lying on the ground settles on its belly or its back, whichever
is closer (`settle`).

---

## What is missing and why

| Effect | Why not yet |
|---|---|
| Rotor unloading by axial flow `1 − v_ax/V_pitch` | real and strong at speed, but it would shift top speed and require retuning `twr` and drag |
| Translational lift | in flight the tilt of the disc eats it; the net is small, and it would throw off the top-speed tuning |
| Wall effect | negligible in thrust [[4, Fig. 7]](#s4), [[5, Sec. 2.2]](#s5); though near a wall a drone does tip towards it and gets drawn in [[7]](#s7). `Quad` has no distance to the wall yet |
| Roll from the edge of the wake | see “Own wake”, ~8 lines |
| Real PID, gyro noise, motor variance | see [`references.md`](references.md) |

---

## How to add your own effect

1. **What happens in real life and where the number comes from.** Find a source: a paper, a
   measurement, a blackbox. A number without a source is acceptable as a tuned one, but then say so
   in the comment: “tuned to the maintainer's feel”, not “from physics”.
2. **Code in `Quad.java`, without the game.** Need a fact from the world? Add a public field (like
   `clearance` or `overhead`), and `Drone.java` will fill it. Make a tuning knob a public field with
   a comment saying what it means in real life.
3. **A test in `QuadTest.java`** that **fails without your effect**. Usually that is two identical
   drones differing only in your condition, and a comparison of their velocities. Check for
   yourself: remove the line with the effect, the test must fail. If it does not, it checks nothing.
4. **Do not break the rest.** `.\build.ps1` runs all the checks. Especially sensitive are the hover
   (“holds height within 1.5 m”), acceleration (“full tilt still reaches”) and the battery.
5. **A line in [`CHECKLIST.md`](../CHECKLIST.md):** what the pilot should feel in the game and which
   tests cover it.
6. **A paragraph here:** what happens in real life, what we do, where the number comes from.
7. **A check in flight.** Every flight is written to `Zomboid/fpv-flight.csv`: height, velocities,
   angles, rpm, motors, current, voltage, height above the floor and more. Compare a flight before
   and after: that is the most honest judge.

Not sure the effect is needed? A good question to ask: **will the pilot feel it in the goggles?**
80 Hz vibration, no. Sagging on the way out of a dive, yes.

## Where each number comes from

| Number | Value | Origin | Source |
|---|---|---|---|
| Induced velocity v_h | 7.2 m/s for a 5" | theory | [[1, p. 2]](#s1), [[10, Eq. 7]](#s10) |
| Rotor radius from mass | `0.0635·∛(m/0.65)` | tuned | — |
| Ring boundaries 0.2 / 0.45 / 1.5 / 2.0 / 0.95 | fractions of v_h | theory from tests | [[1, Table 4]](#s1) |
| `vrsLoss` | 0.2 | measurement | [[2, Fig. 8]](#s2) |
| `propwash`, shaking 0.03 s | 0.45 | tuned | frequencies: [[11]](#s11) |
| `groundEffect` | 18 % | tuned | test stand gives ~25 % [[4]](#s4) |
| Ground effect reach | 2.4R | theory | [[8, Eq. 2]](#s8) |
| Ceiling K₁, K₂ | 6.924, 0.0378 m | measurement | [[4, Eq. 3]](#s4), [[5]](#s5) |
| Jet: 10.11, 5.8, 0.077 | — | measurement | [[3, Eq. 9]](#s3) |
| Glauert's correction | — | theory | [[1, p. 3]](#s1), [[10, Eq. 9]](#s10) |
| Puff life 68R/v_h | 0.6 s for a 5" | tuned | — |
| Wake sink in flight | 1.3 m/s at 10 m/s | estimate | wing wake theory |
| Pitch/induced speed 3.7 | — | estimate | — |
| Throttle curve, idle 5.5 % | — | as in the firmware | [[13]](#s13) |
| `tauRate`, `maxAngAcc`, `yawPower`, `motorTau`, `rotorDrag`, `drag*` | — | tuned | from the maintainer's flights and `fpv-flight.csv` recordings |

Tuned values can and should be changed if it looks implausible in the goggles. Measurement and
theory only with a new source.

## Sources

Where to start if the topic is new: the lectures [[10]](#s10) on momentum theory, then a pilot's
view of propwash [[12]](#s12), then Johnson [[1]](#s1) on the vortex ring and
Bauersfeld [[3]](#s3) on the flow below a quadcopter.

<a id="s1"></a>**[1]** W. Johnson. *Model for Vortex Ring State Influence on Rotorcraft Flight
Dynamics.* NASA/TP-2005-213477, NASA Ames, 2005. Free:
<https://rotorcraft.arc.nasa.gov/Publications/files/Johnson%20TP-2005-213477.pdf>
A vortex ring state model assembled from all the historical wind tunnel and flight tests.
Momentum theory and Glauert: pp. 2–3; ring boundaries: Table 4, p. 24 and p. 14; on the random
frequency of the fluctuations: pp. 7, 13 and the conclusions, p. 18.

<a id="s2"></a>**[2]** M. Veismann, S. Wei, S. Conley, L. Young, J. Delaune, J. Burdick, M. Gharib,
J. Izraelevitz. *Axial Descent of Variable-Pitch Multirotor Configurations: An Experimental and
Computational Study for Mars Deployment Applications.* VFS 77th Annual Forum, 2021. Free:
<https://rotorcraft.arc.nasa.gov/Publications/files/77-2021-0193_Veismann.pdf>
Measurement of thrust loss and oscillation of a multirotor descending in a vertical wind tunnel.
Abstract, Fig. 8 on p. 10, conclusions on pp. 17–18.

<a id="s3"></a>**[3]** L. Bauersfeld, K. Muller, D. Ziegler, F. Coletti, D. Scaramuzza. *Robotics
meets Fluid Dynamics: A Characterization of the Induced Airflow below a Quadrotor as a Turbulent
Jet.* IEEE Robotics and Automation Letters, 2024; arXiv:2403.13321. Free:
<https://arxiv.org/html/2403.13321v3>
The flow more than ~2.5 motor-to-motor distances below a quadcopter behaves like a turbulent
jet; the model needs only the mass, the rotor and the distance between motors. Jet merging: Sec. V;
formulas: Eqs. 5, 6, 9 and Sec. VI-C; the drones and their numbers: Table I.

<a id="s4"></a>**[4]** P. J. Sanchez-Cuevas, G. Heredia, A. Ollero. *Experimental Approach to the
Aerodynamic Effects Produced in Multirotors Flying Close to Obstacles.* ROBOT 2017, Springer,
pp. 742–752, DOI 10.1007/978-3-319-70833-1_60. Free preprint:
<https://zenodo.org/records/2621464/files/2017-ROBOT-AerodynamicEffectsModelling.pdf>
Test-stand measurements near the ground, the ceiling and a wall. Ceiling: Eq. 3, Sec. 3.2, Fig. 6
(K₂ there is in centimetres: 3.782); wall and comparison: Sec. 3.3, Fig. 7; a pair of rotors near
the ground: Sec. 3.5.

<a id="s5"></a>**[5]** P. J. Sanchez-Cuevas, V. Martín, G. Heredia, A. Ollero. *Aerodynamic Effects
in Multirotors Flying Close to Obstacles: Modelling and Mapping.* ROBOT 2019, Springer AISC 1092,
pp. 63–74, 2020, DOI 10.1007/978-3-030-35990-4_6. Free preprint (CC BY 4.0):
<https://zenodo.org/records/3647908>
The same models combined into a map for flight planning. Ceiling in metres: Sec. 3.1, p. 6;
wall: Sec. 2.2.

<a id="s6"></a>**[6]** P. J. Sanchez-Cuevas, G. Heredia, A. Ollero. *Characterization of the
Aerodynamic Ground Effect and Its Influence in Multirotor Control.* International Journal of
Aerospace Engineering, 2017, Article 1823056, DOI 10.1155/2017/1823056. Open access:
<https://doi.org/10.1155/2017/1823056>
Why a multirotor's ground effect cannot be taken from the helicopter formula. We cite no number
from it: the full text did not open when we checked.

<a id="s7"></a>**[7]** S. A. Conyers. *Empirical Evaluation of Ground, Ceiling, and Wall Effect for
Small-Scale Rotorcraft.* PhD thesis, University of Denver, 2019. Free:
<https://digitalcommons.du.edu/etd/1570>
Cheeseman–Bennett does not describe a multirotor's ground effect, and a separate model is built for
it; the ceiling is described by classic theory; near a wall a drone tips towards it and gets drawn
in.

<a id="s8"></a>**[8]** I. C. Cheeseman, W. E. Bennett. *The Effect of the Ground on a Helicopter Rotor
in Forward Flight.* ARC R&M No. 3021, 1955. Free scan:
<https://reports.aerade.cranfield.ac.uk/handle/1826.2/3590>
The classic ground effect formula for a helicopter: Sec. 2.1, Eq. 2, Fig. 4.

<a id="s9"></a>**[9]** Y. H. Hsiao, P. Chirarattananon. *Ceiling Effects for Hybrid Aerial–Surface
Locomotion of Small Rotorcraft.* IEEE/ASME Transactions on Mechatronics 24(5), 2019,
DOI 10.1109/TMECH.2019.2929589. Free: <https://arxiv.org/abs/1905.04632>
What happens when a rotor almost touches the ceiling. Figs. 3–4, Sec. VI; the numbers hold only
for a gap of 1–2 mm.

<a id="s10"></a>**[10]** S. Kumar. *Fundamentals of Helicopter Aerodynamics*, lectures, 2021.
Free: <https://kumar-sumeet.github.io/HeliAeroNotes/Lectures/4_ForwardFlight/ForwardFlight.html>
The most accessible introduction: momentum theory (Eq. 7) and induced velocity in forward flight
(Eq. 9).

<a id="s11"></a>**[11]** O. Liang. *How to Tune FPV Drone Filters & PID with Blackbox*, 2024.
<https://oscarliang.com/pid-filter-tuning-blackbox/> — the section “Gyro Noise Frequency
Explained”: oscillations and propwash live at 20–100 Hz. A pilot's blog, not a peer-reviewed paper.

<a id="s12"></a>**[12]** O. Liang. *What's Propwash in FPV Drone Flying and How to Eliminate It*,
2024. <https://oscarliang.com/propwash/> — what pilots call propwash and when it happens: descents,
drops in height, sharp turns.

<a id="s13"></a>**[13]** Betaflight, source code. <https://github.com/betaflight/betaflight>
- 4.5 throttle curve: [`src/main/fc/rc.c`, `initRcProcessing()`](https://github.com/betaflight/betaflight/blob/4.5.5/src/main/fc/rc.c#L779-L789);
- new 2025.12 curve: [same place](https://github.com/betaflight/betaflight/blob/2025.12.5/src/main/fc/rc.c#L822-L863);
- Throttle Limit: [`src/main/flight/mixer.c`, `applyThrottleLimit()`](https://github.com/betaflight/betaflight/blob/4.5.5/src/main/flight/mixer.c#L430);
- idle 5.5 %: [`src/main/pg/motor.c`](https://github.com/betaflight/betaflight/blob/4.5.5/src/main/pg/motor.c#L77).

Other people's FPV simulators, read from source, and what was taken from them:
[`references.md`](references.md).
