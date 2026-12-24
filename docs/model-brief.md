# 3D brief: what is needed from the model and why

This file is the channel of communication with the session that builds the model in Blender. I add
to it, that session reads it. We no longer write one-off letters: decisions pile up here, and here
you can also see what each of them rests on.

Markers: **decided** — DVD's decision or a conclusion from something verified; **verified** — I read
the game files or our code; **assumption** — my own knowledge, not a measurement; **waiting** — needs
an answer from DVD or a measurement in the game.

Names of things come only from [glossary.md](glossary.md). A new term goes there first, then into
the work.

---

## 1. What we do first

**decided, refined by DVD.** Two classes, in this order:

1. **5"** — first, the model already exists. It carries the Payload in the Claw.
2. **Whoop** — after it: simpler to build, but it will never have a Claw, only a taped-on load.

(This brief used to have it the other way round — that was my misreading, DVD corrected it.)

And an argument stronger than the model: **the physics is tuned specifically for the 5"**. A month
of fixes — 9 to 1 thrust, 190 km/h, hovering at 33% throttle, pack sag, ESC cutoff, propwash, ground
effect, wind, motor overheating — all of it was fitted and checked in flight on the five-inch. The
other classes are the same model with different numbers: they are calculated, but **not one of them
has flown yet**. So for the 5" we have tuning, while for Whoop and Cinewhoop it is still a
prediction. Hence the order: first finish the chain item - craft - Payload - Drop on the class where
we trust the physics, and only then add the ones where it still has to be checked.

**Cinewhoop** — after those, it is aimed at filming. **Long Range is on pause**: it is not our model
that breaks but the game itself — a city block away from the character bugs begin, and Viewpoint
cannot yet carry the picture that far. **Do not delete** the long-range frame, we will come back.

## 2. Formats and files

**verified against the game files:**

- Meshes: `media/models_X/<Name>.X` or `.fbx`; there is also the game's own text format in
  `media/models/`. The game does not read `.obj` at all — the `.obj` entry in ROADMAP was wrong and
  has been fixed.
- Declaration: `model Name { mesh = ..., texture = ..., scale = ..., attachment world { offset =
  x y z, rotate = x y z } }`. That is, **orientation and scale are set by the script**, not by the
  export.
- Textures are `.png`. Vanilla items use 256 and 512.
- The loader is an old assimp wrapper (jassimp). It has **no unit conversion step**, so nobody reads
  `UnitScaleFactor` from the FBX, and the `scale` line is what brings the mesh to game size.

**decided:** export in metres and do not re-export for the sake of scale. If the mesh arrives
smaller, the script will have `scale = 100` — one line, visible at first glance in the game.

**decided, rules for the files already exported:**

- **Do not use** `variants/*_discs`: a single material with alpha over the whole drone sorts
  incorrectly, the battery shows through the body. Spun-up props = `variants/drone_*_noprops.fbx`
  (opaque) plus `fpv_drone_discs.fbx` as a separate model with `fpv_drone_alpha.png`.
- Update textures **as a pair** with the FBX: the UV unwrap changed.
- Axes: nose `+Y`, up `+Z`, FBX with forward `-Z`, up `Y`. Recorded in `parts.json`, and no longer
  up for discussion: in the game this is corrected by the `rotate` line.

## 3. Performance

**decided.** In the world: **one merged opaque mesh per drone plus one mesh of discs**. The parts in
`parts/` remain for the assembly screen, crafting and future breakage — that is a different job, not
a duplicate.

Why: 20 drones at 1500 triangles is 30 thousand, nothing for any graphics card. But 20 drones with 20
parts each is 400 separate draw calls, and that is what is expensive in this engine specifically
(*assumption*: general knowledge about rendering, not a measurement).

**The discs are drawn at any distance** (DVD's decision: a drone is recognised by them). I proposed
not drawing them beyond 10–15 m — not accepted, and that means the transparency pass is mine: I draw
after the opaque pass, without depth writes; if sorting goes wrong — dithering instead of smooth
alpha. **No LOD needed**: at 1500 triangles there is nothing to save.

The disc is not animated — just a circle that replaces the blades at spin-up. A proper spin-up can
later be tied to the revs: each motor's share is already in the telemetry.

## 4. Geometry of the combat frame

**decided:**

| what | value |
|---|---|
| frame center above the ground on legs | **0.085 m** |
| battery | **on top** (freestyle and racing have it on top, only long-rangers and lifters carry it underneath) |
| racing version with the battery underneath | kept as a separate frame |
| suspension point `payload_mount` | `x = 0, y = 0` — exactly under the center |
| heaviest Payload to build for | **0.7 kg** (molotov), not 1.5 |
| Claw | jaws along Y, opening ~40°, build for a **54 mm** load |
| maximum load thickness in the Claw | **72 mm** (ground at −85 mm, plate `z = -0.0125`) |

Why the suspension is strictly in the center: the Payload weighs about 0.7 kg against the drone's
0.65, that is, **about as much as the drone itself**. With an offset in plan view the drone would have
to hang permanently tilted to balance it.

Why 0.085: at 0.070 the aerosol can and the smoke bomb hang 3–6 mm above the ground — in the picture
this reads as "resting on it", and on a slope they would go through. At 0.085 they have 18–21 mm, and
the drone is not on stilts.

The load hangs **rigidly** (a pendulum under a quadcopter resonates with the control loop, and there
is none in the physics), **along the nose**, tail backwards — so that it does not get into the camera
frame.

**None of this geometry counts for the physics**: there is no Claw and no clearance in the model.
This is a matter of looks and of whether the load goes through the ground.

## 5. Two ways to carry a Payload

**decided.** These are two different mechanics:

- **In the Claw, under the frame** — released in flight (Drop). Needs the combat frame with legs and
  suspension. Bombs.
- **Taped on top** — no release: fly there, land, leave it. **Any frame, even a Whoop**. Noise and
  distraction. On top the dimensions are not limited by anything, a vanilla alarm clock goes on as is.

The second way works from the first class, so the decoy will appear in the game long before the
bombs.

From the model for this: a plate on top and a couple of turns of tape or zip ties. Not urgent.

## 6. Sizes of vanilla loads

**verified**, but the calibration is **relative**: I wrote a binary FBX parser, read the vertices of
the game's meshes, multiplied by the `scale` from the scripts, and used the battery as a ruler — its
mesh is without doubt an AA (ratio 3.45 against a real 3.48), and a real AA is 50.5 mm. That gives
17.73 mm per game unit. Cross-check on two known objects: the aerosol can came out 128×54 mm (real ones
are 130–200 by 45–65), the alarm clock 103 mm (a real one is about a hundred).

### Weight in Zomboid is not mass. My mistake, fixed 24.11.2026

I took `Weight = 1.5` from the item script and treated it as kilograms. That is wrong: in this game
weight is an abstract "how much it takes up in your hands". A check on items with known mass:
a hammer 1.5 at 0.6 kg, an axe 3.0 at 2.3, a pistol 1.5 at 0.9, a sledgehammer 6.0 at 4, an empty
can 0.2 at 0.05. The ratio wanders from 0.25 to 0.77 — there is no scale at all.

**DVD's decision:** "our bombs aren't the heaviest, they're not rockets — grenades, a molotov,
a bottle". The **real mass** goes into the physics, the game weight stays with the game.

What this changes for flight on our five-inch (650 g, thrust 4):

| load | mass | TWR with load | hovers at |
|---|---|---|---|
| Firecracker | 0.03 kg | 3.8 | 51% |
| WristWatch | 0.05 | 3.7 | 52% |
| AlarmClock2 | 0.25 | 2.9 | 59% |
| AerosolBomb | 0.45 | 2.4 | 65% |
| PipeBomb, SmokeBomb | 0.55 | 2.2 | 68% |
| FlameTrap | 0.60 | 2.1 | 69% |
| Molotov | 0.70 | 1.9 | 72% |
| two molotovs | 1.40 | 1.5 | 82%, can no longer hover |

That is, the combat frame carries **any** vanilla charge, and it does not need reinforcing. The limit
is two charges at once, and it is a good limit: it exists, but you have to get to it.

| item | dimensions, mm | across | into the 72 mm Claw |
|---|---|---|---|
| PipeBomb | 29 × 29 × 103 | 29 | yes, 43 mm clearance |
| SmokeBomb | 51 × 51 × 170 | 51 | yes, 21 mm clearance |
| FlameTrap | 51 × 51 × 144 | 51 | yes, 21 mm clearance |
| AerosolBomb | 46 × 54 × 128 | 54 | yes, 18 mm clearance |
| NoiseMaker | 90 × 103 × 109 | 103 | no — taped on top |
| Firecracker | 4 × 21 × 31 | 21 | yes, with plenty to spare |
| Battery | 15 × 15 × 50 | 15 | (ruler for cross-checking) |

### DVD's decision (24.11.2026): sizes are fitted to the function

In their words: "If something doesn't fit in the Claw, that's a game thing, we'll just adjust it to
what we need, what matters is the function".

So **the table below is no longer a gate but a reference**. If some load is needed in the Claw for
gameplay, it will be there: we either spread the jaws, or shrink its mesh under the suspension, or
simply do not count the clearance. There is no Claw in the physics at all, so this costs
nothing.

What is **not** adjusted: masses. 1.5 kg for a bomb against 0.1 for a watch is what changes the
flight (thrust-to-weight drops from 9 to 2.7), and those stay vanilla. The rule is simple: what you
see we adjust, what you feel in your hands we do not.

The clearances here are already from **85 mm** legs. This table used to say 28/6/6/3 mm — that was
a 57 mm limit from 70 mm legs, which we have since raised; the model session found the correction.

**Absolute scale is not confirmed** — between loads these numbers are reliable, but only a look in
the game will confirm them in game metres.

### What to make noise with: the full list, verified against the game scripts

DVD's question "which alarm clock do you mean" revealed that there are three different sorts of noisy
items, and the most useful one for a drone is not the one I wrote about.

| item | weight | how it triggers | craft |
|---|---|---|---|
| `WristWatch_*` (18 of them) | **0.1** | alarm at a set time | not needed |
| `Pocketwatch` | **0.2** | alarm at a set time | not needed |
| `AlarmClock2` | 1.0 | alarm at a set time | not needed |
| `NoiseTrap` | 1.5 | timer, noise 17 for 30 s | needed |
| `NoiseTrapRemote` | 1.5 | **by radio**, noise 17 for 30 s | needed |
| `NoiseTrapSensorV1/2/3` | 1.5 | motion sensor, radius 3/4/6 | needed |
| `Firecracker` | **0.1** | goes off at once, noise **80** | not needed (there is a crafted one too) |

Why this matters for a drone: a 1.5 Payload drops the thrust-to-weight of the 5" from 9 to 2.7, while
a watch weighing 0.1 drops almost nothing — a drone flies with it as if empty. So **the cheapest
decoy is also the lightest**: tape on a watch with an alarm, fly off, leave it. And NoiseTrapRemote
is worth its 1.5 kg only because you choose the moment, not a preset time.

There is no separate "siren" item in the game: the whole NoiseTrap family is built on an alarm clock,
and wristwatches and pocket watches are of type `alarmclock`, so they have their own alarm.

**assumption**: whether a wristwatch rings lying on the ground rather than worn — I have not checked.
For an `AlarmClock2` placed on the ground it definitely works.

Noise, **verified against the scripts**: a firecracker makes noise 80 and weighs 0.1 — the lightest
load turned out to be the loudest and barely affects flight. NoiseTrap makes noise 17, but for 30
seconds, and there is a radio-triggered version (`NoiseTrapRemote`). There is no separate "siren"
item in the game, the whole family is built on an alarm clock.

## 7. Propellers

**decided:** direction is **props out** — seen from above, front right and rear left clockwise, front
left and rear right counter-clockwise. Debris then flies away from the camera, not into it, and
propwash is cleaner. The order matches the motors in the flight model (motor 1 is front right, then
around the circle).

The blade pitch must match the direction: writing it into `parts.json` is not enough, the geometry
has to be mirrored (done).

Recolouring (black, orange, green, red) is **one model, different textures**: in the game scripts
`texture` is a separate line. No need to copy the mesh.

## 8. Masses

**decided** (game numbers, not chemistry): the strong variant **650 g**, the weak one **550 g**.

| part | mass |
|---|---|
| frame (steel tubes, a plate cut from a canister) | 200 g |
| motor × 4 | 33 g each |
| propeller × 4 | 5 g each |
| flight controller with ESCs (inside the body) | 30 g |
| VTX with antenna | 15 g |
| camera | 10 g |
| receiver | 3 g |
| battery | 25 g apiece (8 of them = 200, 4 of them = 100) |
| wires, zip ties, screws, tape | 40 g |

650 is exactly the mass the reference 5" flies with, so the code and the model agreed without any
changes.

**The batteries stay AA.** Period-correct chemistry of 1993 (nickel-cadmium from a cordless
screwdriver) was calculated and rejected by DVD: 12 cells, 700 g of battery, two minutes of flight
and a 1.2 kg drone that would not get anywhere. DVD's rule: drones in the game are on the level of
modern ones, and 1993 is the looks, not the specs.

## 9. Drawing on the drone

**decided, but after the bombs.** The technique exists: Viewpoint can create a texture on the fly
(`Gpu.texture(w,h)` and `upload(int[])`), *verified against the API*. Limitation: in the vanilla
renderer a texture is set **per model, not per instance**, so on the floor and in the inventory each
drone will not get its own picture until we draw the drone ourselves.

Hence two steps:

1. **A set of ready-made drawings**, 8–12 of them, each a `model` entry with the same overlay mesh and
   its own texture. Works everywhere and syncs for free: a number goes over the network, not
   a picture.
2. **Free drawing** — store **strokes, not pixels** (colour, thickness, points): 256×128 RGBA is
   128 KB, while strokes are hundreds of bytes, they go into the item data and survive saving.

**One** zone, 2:1, **on the side** (the battery is now on top).

## 10. What I am waiting for from the model

- **waiting**: outer radius of the Whoop's guard ring — I will set Hit Radius from it, it is
  currently 0.08 by guesswork.
- **waiting**: part masses in `parts.json` per the table above.
- **waiting**: confirmation that the frame center on legs landed at 0.085 — I will put the camera
  height into the code (0.085 + 0.055 = 0.140 m).
- Not needed: separate meshes for 0/1/2/3/4 arms. The physics has no breakage of an individual arm or
  motor, there is nowhere to plug them in.
- Not needed: our own Payload model. All vanilla loads have meshes in `media/models_X/WorldItems`.
  From the model only the suspension is needed.

## 11. Open questions

- Whether the game will digest an FBX from Blender and at what scale — settled by a single launch.
- Alpha on the disc in the game — also a single launch.
- Whether the game will show a mesh that moves every frame.
- How exactly item data is synchronised in multiplayer.

## 12. Notes from the model (2026-11-24)

- **verified by calculation**: the 57 mm limit applied to 70 mm legs. With the ground at −85 mm and
  the plate at −12.5 mm the limit is about **72 mm**, clearance to the ground: PipeBomb 43, SmokeBomb
  and FlameTrap 21, AerosolBomb 18 mm. The clearance column in section 6 (28, 6, 3 mm) is also for
  70 mm.
- **decided**: the discs are visible at a distance too (see section 3). **verified**: the 85 mm legs
  and the Claw for 54 mm are NOT built yet: the Blender bridge is not working. On disk is the version
  with 70 mm legs, Claw for 32 mm.
- **refinement to section 9**: the drawing zone of the combat version is currently on the bevelled
  front of the jug, 22×11 mm, 2:1 (`TOP_decal_front`). On the side, tape, rubber bands and wires get
  in the way. For DVD to decide.
- **waiting for DVD**: masses 650/550 g. They are not entered in `parts.json`: I have no confirmation
  from DVD.
- **waiting**: outer radius of the Whoop ring. Tiny Whoop is not started, the references are in the
  models folder, `refs\tiny_whoop`.
- A load taped on top of the combat drone will sit over the battery (its top is at z = +38 mm).
- **done, built and exported (2026-11-24, evening)**, the line above about "NOT built" is obsolete:
  - frame center on legs **0.085 m** (verified against the FBX vertices, bottom −85.0 mm);
  - combat: `variants/drone_combat_{strong_2row,weak_1row}_{props,noprops,noprops_open}.fbx`,
    1496/1380/1380 and 1280/1164/1164 triangles; `_open` = Claw opened to 35°;
  - non-combat with the battery on top: `variants/drone_top_{strong_2row,weak_1row}_{props,noprops}.fbx`,
    1402/1286 and 1186/1070. The old one with the battery underneath is left as is;
  - shared discs: `fpv_drone_discs.fbx`. Parts in `parts/`: `top_*`, `decal_front`, `leg_*`, `clamp_plate`, `jaw_*`.
- **verified by calculation**: the Claw opens without touching up to **35°** (from 40° it hits the
  plate), a 54 mm load passes from 16° already. Please count the opening as 35°, not 40°, in section 4.
- **verified by calculation**: a 29 mm PipeBomb cannot be pressed against the plate by the Claw (the
  jaws are rigid). It lies in the closed Claw (−15°), load center z ≈ **−0.048 m**, about 22 mm to
  the ground. A thin load needs its own height; the numbers are in `parts.json` → `combat.thin_payload`.
- None of this has been checked in the game. Not committed.
- **done, accepted by DVD, exported**: Tiny Whoop. Everything is described in `models_X/fpv/whoop_parts.json`.
  `variants/whoop_props.fbx` (1430 triangles), `variants/whoop_noprops.fbx` (1282) + `whoop_discs.fbx` (132, with alpha).
  Ring: outer radius **22.5 mm**, motor centers (±43.7, ±22.3) mm, propeller 36 mm. Farthest point from the center
  **71.3 mm**, size 132 × 100 × 75 mm, bottom z = −27.5 mm. Mass not set, for the developer to decide.
  For part-by-part assembly: 25 parts `parts/whoop_*`, order in `assembly_order`.
- **done, accepted by DVD, exported**: the second Whoop, the orange pill bottle. Everything is in `models_X/fpv/whoop_orange_parts.json`.
  `variants/whoop_orange_props.fbx` (1490), `variants/whoop_orange_noprops.fbx` (1342) + `whoop_orange_discs.fbx` (132), stages
  `stages/whoop_orange_stage_*`, parts `parts/whoop_orange_*`; propellers and discs are the same, `parts/whoop_prop_*`, `whoop_disc_*`.
  Motor centers (±33.6, ±26) mm, ring 22.5 mm, farthest point **64.8 mm**, size 112 × 111 × 62 mm, bottom z = −19 mm. Mass not set.
  **Updated texture `fpv_drone.png`**: orange plastic where the disc tiles used to be (the discs take `fpv_drone_alpha.png`,
  verified against the UVs of all 111 previous files). The plastic is opaque on purpose. Not checked in the game.
- **done**: propeller and disc colours for Whoop and 5": black, grey, white, blue, green, red, orange. Files `textures/fpv/fpv_prop_<colour>.png`
  and `fpv_disc_<colour>.png` (256). The meshes are the same, only `texture` changes. **DVD's decision: the player picks the colour.** One colour per
  drone: `noprops` + propellers `parts/*_prop_*` or discs (`whoop_discs` / `fpv_drone_discs`) with this texture.
  Checked in Blender on the propellers and discs of the 5" and Whoop, not checked in the game.
  The 5" is the same: colours and assembly order (battery underneath, on top, combat) in `parts.json` → `colors`, `assembly_order`. In the merged
  `drone_*_props` the colour is baked in (front left orange, the rest black), for colour choice take `noprops` + propellers.
- **done**: assembly stages (a merged model for each step) for the 5" with the battery on top, the combat one and the Whoop. File lists in order:
  `parts.json` → `stages`, `whoop_parts.json` → `stages`. Steps 01–06 are common to all 5". The last two steps = `noprops`, then `props`.
  Checked in Blender and by files, not in the game.
- **entered**: masses 650/550 g and the breakdown from section 8 into `parts.json` → `mass_g` (DVD: "the mass thing is for the developer").
  The combat drone's legs and Claw are not in the breakdown, their mass is not set.
- **done, accepted by DVD, exported**: analog goggles, `models_X/fpv/gear/`, texture `textures/fpv/fpv_gear.png` (512, opaque).
  - Worn: `fpv_goggles_{m,f}_{closed,open}.fbx`, 3282/3342 triangles. For ClothingItem: `m_Static=true`, `m_AttachBone=Bip01_Head`, `m_` and `f_` models, as in
    vanilla `Glasses_SafetyGoggles`. **Axes and scale are done exactly as in working Workshop mods** (vertices 0.01, Lcl Scaling 100, Rot −90 X; X up,
    Y forward in bone space). Not checked in the game.
  - Item on the ground: `fpv_goggles_item_{closed,open}.fbx`, in metres, like the drones.
  - **DVD's decision: the player raises and lowers the screen themselves.** Hence two models; a menu entry is needed (suggestion: like vanilla items with `ClothingItemExtra`).
  - The fit is made to vanilla heads + Tomb's Player Body, M and F. Tried with 10 vanilla hats (M): in a beanie the batteries stick out by 8 mm, brimmed hats overlap the box.
    Suggestion: a BodyLocation that vanilla already excludes with FULL_HAT and glasses (`MASK_EYES`). For the developer to decide.
- **done, accepted by DVD, exported**: controller and module boards, `models_X/fpv/gear/`, everything is described in `gear.json`.
  - Item: `fpv_radio.fbx` (4014). In parts: `fpv_radio_base` + sticks `_stick_l/_r` + modules `_slot_*` (points in `gear.json`).
  - Around the neck: `fpv_radio_worn_{m,f}{,_jacket,_vest}.fbx` (~4230), a rigid model for `Bip01_Spine1`, no weights. Fits: without outerwear, over jackets, over vests
    and puffer jackets. Tried on vanilla clothing in T-pose. **Question**: can the game choose a model by the clothing worn; if not, take `_jacket`.
    **Not checked**: whether a static mesh on a spine bone works (vanilla only has weighted things on it), movements, backpacks, load-bearing gear. If a weighted model is needed, say so.
  - **DVD's decision**: the player finds and collects the boards separately. Items `fpv_module_{green,yellow,red,blue}.fbx` (124–238), each with its own texture `fpv_module_<colour>.png` (128).
  - Texture `fpv_gear.png` updated (only the place of the module boards changed).
- **DVD's idea, optional**: the character holds the controller in their hands, and the sticks with the fingers move the same way the player's sticks do. "If it's a lot of optimisation, don't bother".
  What the model provides: left and right stick are separate parts with a pivot in the center of the socket, travel up to ±20°. The skeleton has `Bip01_L/R_Finger0` and `Finger1`.
  **Question for the developer**: can the game move a part of a held item and finger bones from code; if not, a single "holding the controller" pose without finger movement will do.
- **replaced (2026-11-24, night)**: the worn goggles and controller are now lightened: goggles 2217/2265, controller with strap 1849–1881 (were 3282 and 4230). Same file names.
  The back of the strap is fixed: it lies around the neck, under the collar. The items on the ground and in the hands stayed detailed (3282 and 4014).
  For comparison, counted from files: vanilla clothing is usually ~200, the heaviest 1566; clothing from DVD's Workshop mods: half are up to 495, a tenth are from 4342, maximum 49596.
- **added**: a fourth controller fit `fpv_radio_worn_{m,f}_rig.fbx` (1841/1837): over load-bearing vests, ALICE and ponchos. Checked in Blender against 328 clothing models
  from DVD's mods (controller sinks into clothing by no more than 3 mm): `_jacket` suits 244, `_rig` 315. On thin clothing `_rig` holds the controller far from the body, use only with load-bearing gear.
  On puffy jackets and parkas the strap dips into the clothing in places, a thicker fit is needed there. Full helmets and masks are better forbidden together with the goggles.
- **done**: 32 looks for the goggles and controller, `textures/fpv/fpv_gear_<palette>_<wear>.png` (512, opaque). Palettes: bleach, army, desert, black, rescue, medic, retro, scrap.
  Wear: new, worn, rusty, dirty. Same models, only the texture changes; `fpv_gear.png` = `bleach_new`. List in `gear.json` → `palettes`.
  **DVD's decision**: in the game, right-click the item (controller, goggles) and just cycle through the looks in the menu; this costs nothing. This is usually done via `textureChoices` in ClothingItem (worn)
  and a separate `model` per item (on the floor and in hands): check whether that is so in this version. Checked in Blender, not in the game.
- **changed at DVD's request**: the drones' colour does not change (the 5" is made of a bleach jug, the Whoops of pill bottles, another colour looks strange). Only wear remains,
  4 looks: `fpv_drone.png` (new), `fpv_drone_worn.png`, `fpv_drone_rusty.png`, `fpv_drone_dirty.png`. One picture fits all drones, parts and stages.
  Do not use the `fpv_drone_<palette>_<wear>.png` files. Palettes remain only for the goggles and controller.
- **done, accepted by DVD, exported**: propellers in the goggle view ("like in FPV simulators"). `models_X/fpv/view/`, everything is described in `view.json`.
  16 models: `{drone,whoop}_view_{prop,slow,mid,fast}_{cw,ccw}.fbx` (244–332 triangles), center at the hub. cw on FR and RL, ccw on FL and RR. Textures `fpv_view_prop_<colour>.png`
  (1024x512, RGBA), 7 colours, one for all models of a colour. Only the front propellers are needed, on the Whoop together with `parts/whoop[_orange]_guard_fl/fr`.
  **Placement** (DVD's decision: closer and lower than the true lens position): draw the propellers shifted so that `eye_m` from `view.json` lands in the camera; the camera itself does not need moving.
  The propellers stay with the frame when the camera tilts: at 35° they are barely visible, as it should be. Checked in Blender using the formulas from `Fisheye.java` (120°, 0.7), not in the game.
  **Needed from the developer**: real blending (alpha blending). With point discard (`hash`) a semi-transparent disc looks like snow. Do not spin the discs at true speed, it flickers.
- **changed**: the 5" propeller point in frame, `view/view.json` -> `eye_m.drone` = (0, 0.074, 0.030). DVD's decision: the propellers are visible only at the edges of the frame, barely visible at 35° camera tilt.
  The four `*_view_prop_*.fbx` are overwritten (smoothed).
- **done, accepted by DVD, exported**: drones on the game's backpacks. `models_X/fpv/back/` (15 FBX, 1682–2678 triangles) + `back.json`, texture `fpv_back.png` (1024x512) and `_worn`, `_rusty`, `_dirty`.
  **DVD's decision**: do not make our own backpacks, use the game's; all three drones are carried at once.
  - 11 game backpacks: the 5" on its own mount (`drone_on_<backpack>.fbx`), 2 Whoops on little cords with a carabiner (`hang_whoop`, `hang_whoop_orange`). 5 briefcases and bags: the 5" hangs on a rope (`hang_drone`).
    Any other (modded) backpack: `drone_on_universal`, numbers `default`; for 16 modded ones from DVD's mod setup there are ready numbers (`mod_bags`, M only).
  - How to hang: like the vanilla sleeping bag (`AttachmentsProvided` + `ISHotbarAttachDefinition` + `AttachedLocations` + `attachment` on `Bip01_BackPack` of `MaleBody`/`FemaleBody`). M and F numbers differ. The thing is thus attached to the backpack
    in any pose, lying down too (DVD's request, mod ViewpointAdvancedMovement). The axes in `back.json` are verified, the `rotate_guess` angles are not: adjust in the attachment editor.
  - The model of a drone on a backpack differs from the one on the floor and in the hand. **Question**: how to swap the model when putting it on.
  - **DVD's request**: pseudo-physics for looks, the drones sway while walking. Numbers and formulas: `back.json` -> `sway`, working code `fpv_drone_model/back_sway.py`. **Question**: can an attached thing be moved every frame; if not, they hang still.
  - Checked in Blender with real animations (walk, run, sneak, low sneak, crawl, lying), M and F, on a bare body: sinking into the body only when lying, up to 23 mm. Lying on the back, the drones on the bags go under the floor. Not checked in the game.
  - Not done: the combat 5", the 5" with one row of batteries and with other propeller colours on the backpack (the propellers are baked into the model: front left orange, the rest black).
- **done, accepted by DVD, exported**: pilot animations. 40 files `anims_X/Bob/FPV/VFPV_*.x` (skeleton only) and 40 nodes `AnimSets/player/actions/VFPV_*.xml`.
  8 movements: `FPV_GogglesDown`, `FPV_GogglesUp`, `FPV_RadioTake`, `FPV_RadioPut`, `FPV_PilotIdle` and `FPV_PilotActive` (flight loops), `FPV_Start` (goggles + controller), `FPV_Stop`. Seconds and events: `gear.json` -> `pilot_animations`.
  - Launch: `PerformingAction` = movement name (`setActionAnim`). The game picks the pose itself by conditions: standing, `sitonground`, `sittingonfurniture`, `VPAM_Prone` (lying, `VPAM_ProneBack` on the back; does not fire without Advanced Movement).
  - The mask is like the vanilla book's (`Bip01_Spine` 0.5, `Bip01_Spine1`, `Prop1/2`): the legs keep the walking animation. DVD's request: the character can walk during flight.
  - Events `FPV_goggles_closed/_open` (swap the goggles model), `FPV_radio_in_hands` / `FPV_radio_on_strap` (swap the controller). **The controller stays on the strap in flight** (Spine1 bone), the model changes:
    standing `fpv_radio_pilot_{m,f}{,_jacket,_vest,_rig}`, sitting and on the back `fpv_radio_lap_*` (16 new FBX in `gear/`). **Lying on the belly** the controller is in the hand: an item on `Bip01_Prop1` (X right, Y up, Z away from the pilot, scene size 0.75 = 0.58 in bone units), hide the worn one.
  - The movements are for looks, not tied to the sticks (DVD's decision: tying them is not required).
  - Checked in Blender: M and F, walking, running, low sneak, sitting, lying, backpacks. The hands are positioned for the controller on a bare body and in a jacket; over load-bearing gear (`_rig`) the controller is 7 cm farther, the palms do not reach it.
  - **Nothing checked in the game**, including: whether `.x` without a mesh get picked up from `42/media`, whether the action holds for the whole flight and whether you can walk during it (the book can), changing pose right in flight.
  - The still base pose in `*_prone` and `*_back` is taken from the Viewpoint Advanced Movement animations (the legs and pelvis are not visible through the mask anyway). Decide whether the author should be asked before publishing.

## What awaits the modeller (DVD, 2026-11-25; currently busy, pass on when free)

- **Each drone in the hand**: Bleatley, Tablas, PillBody (later Delivery). One hand, the other free: the 5" is not heavy. Position and rotation in the palm
  (`attachment Bip01_Prop2` on `VFPVBleatleyHeld`, currently zeros) and finger pose, M and F. The fingers must not get into the propellers.
- **Take-off from the palm, Whoop only**: "like releasing a butterfly from your hand". Raise the palm, open it, the Whoop takes off, the hand comes down. An event
  in the clip at the moment the drone leaves: on it the mod removes the drone from the hand and launches the real one. Then it goes into `FPV_PilotActive` (controller already on the strap).
- **The 5" takes off from the floor**: crouch, put it down in front, straighten up. An event when the drone is on the floor.
- The reverse: pick the 5" up from the floor; catch the Whoop on the palm — optional.
- **The game did not load a single one of the animations without a mesh**: `No materials remaining`, all 40. It needs a material and a mesh with bones, a single
  triangle is enough. Since 2026-11-25 `anims/export.py` writes it itself: the modeller's full export matched the mod byte for byte (40 files, according to the modeller).
  The old files in `anims/out` still have no mesh: do not carry them over from there, export again (or `tools/anim_mesh.py`; if you forget, SeamTest will catch it).
  After this all 40 were loaded by the game's code outside the game, 45 bones, like `Bob_IdleReadBook`.

## Model names (2026-11-25)

Tablas, PillBody, Bleatley, Delivery, Goggles, Controller: see `docs/glossary.md`. In the models folder the files and Blender objects are already renamed, the mod still has the old names: table `NAMES.md` in the same place, full list `names_map.json`.
