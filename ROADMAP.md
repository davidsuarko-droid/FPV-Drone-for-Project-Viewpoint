# Roadmap

The order is this: first what you cannot fly without, then the roleplay, then the looks. Each item
says how to tell it is done, so that we don't come back to it for a third round.

## In progress now

### 1. The controls must be predictable
This is where we keep getting stuck, and it has to be fixed not one symptom at a time, but by checking the whole chain of signs.

- [x] Calibration outside the game and in the game (binding "as keys")
- [x] Arm with throttle down, without a switch
- [x] The radio does not move the character during flight
- [x] The camera does not stick near the vertical, a flip completes
- [ ] **Audit of the sign chain from channel to camera** — as a separate task, see below
- [ ] The mode switch works (fixed, waits for a check in the game: CHECKLIST F6)

Done when: in acro the drone flies straight with sticks centered, a 180 completes, the view does not jerk,
the switch is visible in the OSD.

### 2. You can see what is happening
- [x] OSD: horizon, altitude, speed, battery, signal, mode, sticks
- [x] Crosshair, camera angle and FOV on screen
- [ ] OSD elements can be turned on and moved in the settings

## Next

### After the 0.6 release (18.12.2026)

- **Keys as a picture:** a drawn keyboard with the mod's keys highlighted and labeled; reassign one in the game settings and the highlight moves. Decided: in 0.7, not for the release.
- **Clearer radio checks:** under each line of the "Checks" page, a sentence on what it means and what to do if it is red.
- **Don't confuse frames with drones:** frames currently blend in with finished drones and are easy to mix up.
- **Car parts from mods** disappear when you look from the drone: the game draws them by distance to the character (docs/compat.md).
- **Roof shape:** through compatibility with Fix Rooftop for Viewpoint (it has its own 3D roof models), read it like a model pack. We don't touch vanilla roofs, the main thing is not to fly through walls.
- **The roof over the hospital hall** (Louisville, around 12945, 2088, level 3): from below the drone flies right through it, from above it holds. In the flight log the ceiling there is 9999, that is, there is none at all. Since 0.6.454, on every floor change a `[FPVDrone] roof ...` line is written to console.txt with what the ceiling was decided from: that is what to ask testers for, together with the location.
- **Style of the F10 window:** the maintainer finds the green terminal text not the most stylish (18.12); think about another design, maybe in the spirit of magazine covers.
- **Noise by place and flying style:** right now the hearing radius depends only on throttle and drone type (VFPV_OSD.lua#motorNoise). Needed: high up — quieter for the ground, inside a building — muffled outside, low at full throttle — louder. Build on how the game itself muffles sound (as with a gunshot). Check whether zombies on the ground hear a sound placed at the drone's level in the sky.


### PvP: measures and countermeasures (the maintainer's idea 25.12.2026, not done yet)

A drone can already blow a player up. The other side has to have an answer, and each answer has to cost
something. Comes after multiplayer has been checked on a real server.

- **Hear it coming:** a switched-on radio or walkie-talkie nearby crackles when a drone is in the air. The game's own
  radios, nothing new to craft; the zombies do not hear it.
- **Watch the pilot's feed:** goggles on the same channel show the same picture. The answer: change the channel.
- **Jam the video:** the pilot keeps control but flies blind.
- **Jam the control:** the drone goes into failsafe. A jammer is built from the game's radio parts, eats battery, and is
  itself heard on the radio, so it can be found.
- **Shoot it down:** a hit on the drone in the air, first of all with a shotgun.
- **Find the pilot:** they stand still in goggles and see nothing around them.
- **Take the drone:** a fallen one can be bound to another radio, slower than your own.

Details of the two links and of capture: "Binding a drone" below. Done when: on a server with two players an
attack can be noticed, avoided and answered, and neither side wins every time.

### 3. Items and crafting (phase 2)
Body, motors, flight controller, camera, VTX, goggles, radio, battery cells — as items that spawn.
Assembly through crafting from Electrical 1, the level affects thrust-to-weight, capacity, range.
The goggles are worn; without them there is no picture. The drone is taken from the inventory, not with F8.
Breaking into parts on a crash, repair.

Done when: you can find the parts in a garage, build a drone, put on the goggles and take off without
pressing F8 even once.

### 4. Analog picture (phase 3)
A full-screen shader over the frame: noise and stripes from the signal level, scan lines, vignette,
chromatic aberration, loss of sync when the link is lost. Through `AddonRender` + `Gpu`,
the `draw` permission. Alongside it — sound: the hiss of the link, the low-battery beeper.

Done when: the picture honestly degrades with distance, and breaks up at the edge of range.

### 5. Roleplay (phase 4)
Scouting: what the drone has seen is revealed on the map. Zombie and loot marks. The drone as a noise decoy.
Night flying with a headlight. In multiplayer — the picture for a partner.

---

## Big plans

Written down from the maintainer's words. The order within the section follows what will be needed first.

### Everything lives in the radio: controls, progression, modules

Written down from the maintainer's words, and this decision changes what is written about modules below — read these two
sections together.

**The rule everything follows from: the drone is a consumable, the radio is progress.**

A person must not be afraid to fly. If progression lives inside the drone, then after every crash it is
built up again, and the player starts flying carefully: doesn't go into windows, doesn't bank hard by a wall,
doesn't try things. That is exactly the opposite of what the mod exists for. So everything that
accumulates lives **in the radio**, and the drone is easy to make and lost without regrets.

The maintainer said it straight: not entirely realistic — but it is fun to play. So that is how we
leave it, and there is nothing to argue about.

**The radio is one window, and everything is in it.** Right-click the RadioMaster in the inventory → "Transmitter setup" →
our square screen opens. Tabs:

1. **Controls** — sticks, role assignment, calibration, live bars and button lamps.
2. **Rates** — rate, expo, centre sensitivity, deadband.
3. **Modules** — slots for items (below).
4. **Achievements** — fun bits you can look at. Can be merged into one tab with the modules,
   or kept separate; to be decided once it is clear how much content there is.

**Modules are slots you put an item from the inventory into.** A slot shows a dark silhouette
of the item. Right-click the silhouette → "insert" → the item leaves the inventory and goes into the radio. No item in
the inventory — the silhouette glows red. Done with vanilla Lua means, nothing of our own is
needed for this.

Insert a module — get a piece of the interface. Insert the GPS module → a map and an
arrow appear in the OSD. That is the progression: not numbers in a profile, but visible pieces of the screen that were not
there before.

**What the OSD gives right away, without modules:** mode (angle/acro), FOV, crosshair, horizon. That is the base, you
can already fly with it. Everything else — what exactly, we decide separately — hangs on modules.

**How this differs from drone parts.** Two different kinds of hardware, and they must not be confused:

| | where it lives | what it does | lost in a crash |
|---|---|---|---|
| **drone parts** | in the drone | flight numbers: thrust, capacity, range, weight | yes, it is a consumable |
| **radio modules** | in the radio | what the OSD shows and what the interface can do | no, never |

### How to help yourself with debugging

Five pieces of outside advice brought in by the maintainer. Sorted by what we already have: two of them are
new and needed, two are already done, one is a regression test, which is exactly what we are
missing right now.

**1. See collisions in the game — DONE (0.5.135).** The DEBUG page in the F10 window and the F3 key in
flight. The boxes are placed with Viewpoint's own matrices (`FrameView` gives the view and projection of the frame),
so they sit on what you see, not next to it: no fitting of the field of view, no eyeballed multiplier.
Red is a wall, blue is glass, yellow is passable (a fence, an open door, an empty frame),
pink is the stair surface at the height the model believes in, green is the drone itself at the
size we collide it with. There is no depth on purpose: the boxes are visible through walls, and for
debugging that is more right — the surface you need is usually the one you just flew into.

In the same place, on the same bench: five builds on buttons (reference, first craft, whoop, race, heavy)
are assembled on the live drone without rewriting the addon settings; four marks on the map to
jump to the place of a failure; January with snow, July, snowfall and storm; a fresh pack; clear a crash.

**1. See collisions in the game.** The boxes of walls, windows and fences are drawn right over the picture, and
you see at once where the game considers there to be an obstacle. We don't have this, and it is the most useful of the five:
we spent a month fixing stairs from a CSV, reading numbers instead of looking. All the needed facts are already
collected (`edgeMap`, panels, square bits) — they only need to be drawn. Do it.

**2. Record the sticks, not only the state.** The black box currently records what happened to
the drone — where it was, at what speed, at what voltage. For reproduction you need
something else: what the pilot did. That is three columns (roll, pitch, yaw — throttle is already recorded) plus
the switches. Cheap.

**3. Replay a recorded flight after every change.** This is the main one, and it becomes
possible right after item 2. The log already holds not only the movements but also the facts of the world around
the drone in every frame: surfaces, ceilings, square bits. So a recorded flight can be
run **without the game**, feeding the model the same sticks and the same facts, and the result compared.
One real flight up a staircase turns into a test that catches the return of an old breakage —
exactly what we have been missing all these iterations.

**4. A control layer** (physics receives only throttle, roll, pitch, yaw and switches, and
which axis is what is decided by a table). Already done that way: `Radio` holds the roles, the model
gets four numbers and knows nothing about the radio's axes.

**5. Axis calibration** (minimum, center, maximum, invert, deadband, into a profile). Already
done, lives in `Zomboid/fpv-radio.cfg` — with the hardware, not with the world.

### Which classes we do first, and why not Long Range

The maintainer's decision. Two go first: **Whoop** (quicker and simpler to build, people start with it) and **5"** (later,
and it carries a Payload). The rest waits.

**Long Range is on pause, and the reason is not on our side.** You can't fly far: a block away from the character
the game itself starts bugging, and Viewpoint cannot yet carry the picture that far. So a class
whose whole point is range runs not into our physics but into the engine. We will bring it back when Viewpoint
allows it; the spec for the bench is kept here:

    mass=1.00;twr=4.5;drag=1.2;cells=6;capacity=6000;maxAmps=60;packR=9;maxLean=45;hitRadius=0.20;

**How a Whoop differs in flight — measured with the model, not made up.** Against the 5": half the
speed (59 against 192 km/h), hovers at 47% throttle instead of 33, flies 4-5 minutes instead of 7-16.

But the wind turned out to be non-obvious, and this is worth knowing before someone says "the wind works
wrong". Drift over ten seconds is almost the same for all classes: any freely hanging object in the
end moves at wind speed, and that is correct. The difference is in the first seconds and in whether
you can get back:

| class | to half the wind | drift in 2 s | left against a 30 km/h wind |
|---|---|---|---|
| 5" | 0.96 s | 7.7 m | 162 of 192 km/h |
| Cinewhoop | 0.36 s | 12.2 m | 41 of 71 |
| **Whoop** | **0.20 s** | **14.1 m** | **29 of 59** |

That is, a Whoop gets carried off five times faster, and in a 30 km/h wind it has 29 km/h left for the way
back — it can barely return. That is the "indoor drone" said in numbers, and nothing in the
model needs changing.

### Two ways to carry a Payload

The maintainer's decision, and it removes several limitations at once that we had been discussing for an hour. Cargo is attached
in two different ways, and these are different mechanics, not two kinds of one:

**In the Claw, under the frame.** Pincers, a latch, release in flight. Needs a combat frame with legs (85 mm) and
a mount. This is about bombs: fly up, aim with CCIP, drop, leave.

**Taped on top.** No pincers, no legs, no release — and any frame will do, even a Whoop.
Fly there, land, leave it. This is about noise and distraction: an alarm clock, a firecracker, a smoke bomb can simply be
taped on and flown off, and there is no need to drop them on the move.

Why this matters more than it seems: the second way works **from the very first class** we make.
The Whoop is built before the 5", it will never have pincers, but it can carry a decoy — so
"lead the zombies away with a drone" shows up in the game long before bombs.

And cargo dimensions stop being a problem: nothing on top runs into the ground, so the vanilla
90x103x109 mm alarm clock is hung as it is. The 57 mm thickness limit stays only for the Claw.

**Noise numbers, checked against the game scripts:** a firecracker makes noise 80 and weighs 0.1 — so the
lightest cargo turned out to be the loudest, and it barely affects flight. NoiseTrap makes noise 17,
but for 30 seconds, and it has a remote-detonation version (NoiseTrapRemote). So a firecracker is a
bang, and a NoiseTrap is a long decoy.

### Filming: the drone as a camera

The drone should be good for shooting video: flights, drives with friends. The game is not what records video (OBS already
does), so what is needed from us is something else: a **clean picture**. A mode where the OSD is removed completely or
reduced to a minimum, the camera is smoothed, the rates are soft — what the hobby calls cinematic. The Cinewhoop
as a class aims right here.

### Launching from a car

Also the maintainer's request: to deploy the drone while sitting in a car. What is known about this: the drone's position
is counted from the launch point, and the Home arrow looks at the pilot, not at the start point — so a
car that has driven off does not break the arrow. Something else needs checking: whether Viewpoint hands over the camera when
the character is in a vehicle, and whether our taking the mouse and muting the gamepad axes gets in the way.

### Who it is for: a mod for beginners

The maintainer's decision, and this is the topmost frame — above the rule about realism, because it explains why
that rule is the way it is.

**The controls are real, the physics is real, and the presentation is for beginners.** A person should not have to dig
through convoluted settings to get flying: they see a clear progression and see what it gives them. And
then they try a real drone and find that they already know how it behaves — what acro is, what
thrust-to-weight is, why the throttle is not linear, why in wind you have to head back early.

Hence the progression in `docs/grenades.md` is built not as growth of numbers but as growth of control: one
and the same thing first works crudely, then with control, then precisely. It is a familiar game curve,
with real knowledge behind it.

### The drone lives in the world, the radio connects to it

The maintainer's decision, and it changes the design, not the looks. Right now a launch creates the drone at the pilot's position.
The idea is different:

- The drone is an **item in the world**: it lies, stands, is left somewhere in a house. It can be carried in a pocket
  (Whoop and 5"), and the maintainer wants an **on-the-back** option — the one without pincers, just so it shows
  that the person goes around with a drone.
- **The radio connects to a specific drone**: after binding, the radio waves are tied to that one, and
  it can be launched from anywhere and to anywhere.
- **The goggles are for the mood.** All the main control goes through the radio, and the mod is built around
  the radio, not around the goggles.

What this gives besides honesty: **a drone left behind stops being lost**. Landed in a house, walked away,
went back to the radio, connected again — and you look through its camera. Two planned mechanics
("abandoned drone" and "switch on the alarm clock and watch the crowd come") don't work at all
without this, and with it they come by themselves.

What we will have to redo: `launch`/`land` become "connect"/"disconnect", the launch point
stops being the spawn point, and the drone gets its own existence in the world between flights.
This is not an evening's work, and it should come after the chain item - craft -
Payload works.

### Realism: where we are honest, and where on purpose we are not

The maintainer's decision, written down after we spent half an hour on 1993 battery chemistry and
got a drone that was no fun to fly. The rule is simple and removes this whole class of arguments.

**The drone must fly like a modern one — and no better.** The maintainer's clarification, and it is important: don't
exaggerate beyond a modern drone, but keep the drones of our 1993 **on a level** with
modern ones. The bar is that a person who has flown modern simulators feels no difference;
but there is no superdrone that doesn't exist in real life here either. Our reference 5" is just that:
thrust 9 to 1, 190 km/h in a straight line, 7 minutes at half throttle — these are the real numbers of a real
five-inch, not inflated.

**Ninety-three is the looks, not the specs.** A homemade frame of tubes,
batteries held on with tape, an analog picture with interference, a radio screen like a DOS program. But not
the batteries of that era, not the radio range of that era and not the motor power of that era: honestly
that would be nickel-cadmium, 700 grams of battery, two minutes of flight and a 1.2 kg drone that gets
nowhere.

**Where we are honest is in quadcopter physics.** Thrust by throttle squared, sag under load,
thrust-to-weight as a ratio, propwash, ground effect, motor overheating, wind. This is not historical
accuracy, this is what makes the drone feel like a drone and not a flying camera. No simplifying here.

**How to settle an argument.** If accuracy makes the flight more boring — the flight wins. If accuracy makes
the flight more like the flight of a drone — accuracy wins. Two different questions, and they should not be confused.

### Drone parts: four items and four numbers

Crafting must be **in the middle**: understandable to a person who knows nothing about building FPV, and not
insulting to one who does.

A real build is a frame, four motors, four propellers, a flight controller with a stack of
speed controllers, a video transmitter with an antenna, a camera, a receiver and a battery. Nine positions is not
crafting, it is work. So we reduce it to four parts plus two consumables, and each part
moves **exactly one number** that is visible on the build screen:

| part | what it changes in the physics | made from |
|---|---|---|
| **frame** | weight and air drag, drone class (5 inch / whoop) | scrap metal, plastic, tape |
| **power unit** (motors with propellers, as one item) | thrust-to-weight and maximum current | small electric motors, wires, screws |
| **flight controller** | without it the drone doesn't fly at all; its quality sets responsiveness | scrap electronics, a board, wires |
| **video module** (camera with transmitter) | link range | camera, electronics, antenna |
| **battery** — consumable | number of cells, capacity, internal resistance | batteries bundled into a pack |
| **propellers** — consumable | break in crashes, no flying without them | plastic |

Why exactly this way: four parts are exactly the four numbers at the bottom of the build screen
(thrust-to-weight, flight time, speed, range). Put in another battery — you saw what
happened to the time. Put in better motors — you saw the speed. That is enough for a beginner to
understand what they are doing; for someone who knows the subject, the same screen shows the real values —
thrust-to-weight, milliohms, amps. One screen serves both, and this is not a compromise but a
consequence of the fact that the numbers are now computed by the physics itself (`VFPVDroneJ.predict(spec)`).

The radio and goggles are found or made **once**. They are not consumables.

### Modules and mass production
Drone parts are **separate items**, not one recipe (the list above). A drone is assembled from them,
parts are moved between drones, after a crash the surviving ones are taken off the wreck.

**The main constraint that must not be broken:** building must be **quick and not tedious**.
The maintainer wants to fly, not grind, and the others on the server even more so. That means:
- the first drone is built in one go, from what is lying around in a garage;
- modules are made in batches (a recipe for several at once), not one at a time;
- Electrical level affects quality (thrust, capacity, range), but **does not put up a wall** —
  at level one it already flies, just worse;
- the consumables are batteries and propellers, not the whole drone.

The magazine (like the skill books in the game) is a separate item: it gives better recipes rather than unlocking
the ability itself.

### Drone model and animations
Our own 3D model: a frame with propellers, propeller spin from the throttle, rocking during maneuvers.
Viewpoint has `AddonModels` for this (`provide`, `model`, `attachment`).

**Correction, checked against the game and the Viewpoint jar 2026-11-24.** It used to say here that the
model is loaded from `.obj`. That is wrong, and there is not a single line about `.obj` either in Viewpoint or in the game.
The game's formats are:
- `media/models_X/<Name>.X` or `.fbx` — meshes of items and characters;
- `media/models/<Name>.txt` — the game's own text format ("Project Zomboid Mesh":
  vertices with normals and UV plus a list of faces), vehicle parts are made in it;
- this is declared by a script: `model Name { mesh = <mesh name>, texture = ..., attachment world
  { offset = x y z, rotate = x y z } }`, plus `scale` in the same place.

**The finished files are already there** in `mod/42/media/models_X/fpv` (47 FBX, 1382 triangles per drone) and
`mod/42/media/textures/fpv/fpv_drone.png` plus `fpv_drone_alpha.png`. When we get to the model
scripts, two rules from whoever made it, and they must not be forgotten:
- **Don't use `variants/*_discs`.** There one material with alpha covers the whole drone, and it
  sorts wrong: the battery shows through the body. Spun-up propellers are assembled from
  `variants/drone_*_noprops.fbx` (opaque) plus `fpv_drone_discs.fbx` as a separate model with
  `fpv_drone_alpha.png`.
- **Update textures together with the FBX**: the UV layout changed, and an old texture will land on the new mesh
  in the wrong places.
- **Propeller discs are drawn at any distance** (the maintainer's decision: the drone is recognized by them). I proposed
  not drawing them beyond 10-15 m to save the transparency pass — not accepted, and that
  means the transparency pass is on us: for twenty drones that is twenty semi-transparent objects
  that have to be drawn after the opaque ones and without writing to the depth buffer. If the sorting still
  goes wrong, the way out is not smoothed alpha but dithering or cutout: then sorting is not
  needed at all. The disc is not animated: it is just a circle that replaces the blades when they
  spin up.
The same is written in `parts.json` next to the files themselves.

And one more thing, more important than the format: `AddonModels` in Viewpoint attaches a model to a world object
(`IsoObject` and its sprite). Our flying drone is not a world object — the camera just sits
where the model says it is. So the model is needed first for the drone **on the ground** as an item
(the vanilla way, Viewpoint not needed), and showing a flying drone from outside is a separate task: either
move a real world object, or draw the mesh ourselves through `AddonGpu`. Also here: the animation of a character who takes out the drone, puts
it on the ground and puts on the goggles, and a "standing with the radio" pose during flight.

### An OSD you assemble yourself

There is no point arguing about the screen layout: what is "finally visible" to one is "overloaded" to another, and
both are right, because they fly differently. So the layout should become a setting, not a
subject of argument.

The plan: in the mod menu, an OSD screen. On the left a list of what can be shown (altitude,
way home, camera angle, FOV, speed, clock, throttle, cell voltage, pack voltage, current,
mAh used, time left, motor shares, watts, wind, air and pack temperatures,
link, GPS). Each item is turned on and off, and **placed with the mouse wherever you like**, within
that same four-by-three frame. It is saved with the hardware, like the other radio
settings, so you don't have to set it up again on every server.

What from this list is available depends on the modules in the radio (see "Everything lives in the radio"): without
modules it shows mode, FOV, crosshair and horizon, the rest is switched on by inserted hardware.
Layout and choice are a setting, availability is progression, and these are two different things.

By default — the layout we agreed on: mode large on the left above the pack, lens
top left, speed and clock in the bottom right corner, motor shares in percent with total watts
in the middle, wind as an arrow, temperatures with a degree sign. Everything we tried and removed (pack
voltage, throttle as a number, speed in the middle) has not gone anywhere — it is just off by default
and is switched on here.

Done when: you can turn off half the screen, drag the rest around and fly off without ever
looking into a settings file.

### The radio as an item, and its own setup screen

Right now the hardware setup is scattered: calibration in its own window on F10, rates and curves in
Viewpoint's addon settings, channel assignment there too. The plan is different: **the whole radio
is set up in one screen of its own**, which looks like the interface of the hardware itself, and not like
a list of checkboxes in someone else's window.

- One window, tabs: **channels** (live bars and button lamps, role assignment),
  **calibration** (center, ends, invert), **rates and curves** (rate, expo, sensitivity at the
  centre, deadband), **keys** (arm, mode, calling the drone, dropping the charge).
- Settings are stored **with the hardware, not with the world**: set up once — works in any
  save and on any server. Calibration already works this way (`Zomboid/fpv-radio.cfg`), the rest
  must go there too.
- The radio as an **item in the inventory** is the condition for entering drone mode. Done together with crafting;
  for now the window opens on a key. Radio skins are cosmetics over the same window.
- The point is not beauty: while the setup lives in someone else's window, it cannot be shown live. And setting up
  hardware without live bars and lamps is guesswork.

**What the game actually sees from the hardware** (checked against the EdgeTX 2.12 manual, USB Joystick section,
for radios with a color screen — the TX16S is one):

- **Classic.** Channels go out in order: Ch1-Ch8 become axes (X, Y, Z, rotX, rotY, rotZ,
  Dial, Slider), and **Ch9-Ch32 become buttons 1-24**. So a switch placed in the mixer on CH9 or
  higher will arrive as a button, and nothing else needs to be turned on.
- **Advanced.** For each channel you choose None / Btn / Axis / Sim. Btn has invert, modes
  (Normal — each position is its own button; Pulse — a short press; SWEmu — the switch works as a
  latching button; Delta — two buttons for up and down) and a number of positions from Push to 8POS:
  a three-position switch unfolds into three buttons.
- Both RF modules are supposed to be turned off in joystick mode; the mixer then runs at 1000 Hz.
- On Windows the device may be detected only as a Joystick, whatever Interface
  mode says. It makes no difference to us: axes and buttons are read, not the device type.

We already read buttons — there are three slots for them in calibration. Right now the pilot sends **eight axes
and not a single button**, meaning the mixer has no outputs above CH8. Hence the ceiling: more roles
than free channels.

### Other people's controllers: the mod will go to Steam
Right now we build for an FPV radio, because it is what everything was started for. But when it goes up on the
Workshop, people will come with their own hardware, so we build three paths into the input model:

1. **FPV radio** — as now: raw channels, our own calibration, any axis assignable.
   The main and only mode that must be "like the real thing".
2. **Ordinary gamepad** — the same four axes, but with sensible defaults without calibration: left stick
   throttle and yaw, right roll and pitch, soft rates, angle mandatory by default.
   No calibration needed, plug in and fly.
3. **Mouse and keyboard** — "fly where you look": the mouse sets the direction, as in
   bodycam mode, the keys — throttle and steering. It is not acro and doesn't claim to be, but it is playable
   for those who have nothing.

**Done (26.11.2026):** keyboard and mouse — easy flight (`Assist.java`): the keys set where and
how fast, the mod picks the tilt and throttle itself, let go and it hovers. While you fly from the keyboard,
the character does not hear the keys (`fpvaddon/Hands.java`, intercepting `getInputMode` through Viewpoint). Next
the gamepad: easy flight and real Angle/Acro, switched with a button.

**Device choice (27.11.2026), to be done together with the gamepad.** A list of what is connected right now
(radios, gamepads, the keyboard is always there), and a choice of what to fly with, without pulling cables: both
a radio and a gamepad are plugged in, and today you want the gamepad. Right now `Radio.choose` picks by score on its own (radio
above gamepad, vJoy below everyone), by hand there is only the joystick number in the settings (`forceJid`). The choice
is remembered by device name, like calibration (`wantDevice`); if the chosen one is gone — say so, rather than
silently switching to another.

The common part of all three is the same: one and the same `Quad`, only the stick sources differ.
So it is important not to tie the physics to the radio — it is already not tied, and should stay that way.

**Different radios (25.11.2026: optimize for all sorts of RadioMaster).** The maintainer's radio is a T8L:
USB `03EB:6200`, name `RADIOMASTER SIM`. Measured 30.11.2026: declares 8 axes (988..2012 µs) and 8 buttons,
the switches arrive as axes CH5–CH8, the buttons do not arrive; sticks at rest are exactly 1500 with no noise, throttle down
995..1000; about 255 reports per second. Its calibration comes out exactly −1/0/1: nothing to fix.
- Done: after a reconnect the mod waits for the same radio, does not take vJoy instead.
- Go not by model name but by what arrived: how many channels are live, which have 2 and 3 positions, which
  buttons are momentary. The wizard asks "flick everything" and proposes a layout itself.
- Few controls (T8L): one can carry two functions depending on context, as Drop already carries Beeper on the ground.
- Ready-made layouts: T8L, Pocket, Boxer, TX12, TX16S (EdgeTX: above CH8 arrives as buttons).
- The mod cannot tell two of the same name apart; a radio changes its name when the USB mode changes.

### Combat use
- **Kamikaze drone.** We don't make our own explosives — the game already has a whole line: `PipeBomb`,
  `Aerosolbomb`, `FlameTrap`, `NoiseTrap` and for them `...Remote` (remote detonator) and `...SensorV1/2/3`
  (motion sensor). All of this is crafted from Electrical and already balanced. The "hang a
  charge" recipe simply hooks a ready bomb with a remote detonator onto the drone, and a button on the radio presses the
  same `RemoteController` as usual. The motion-sensor version gives a tripwire mine: land
  the drone in a corridor and leave.
  Balance: **not overpowered**. It is the same bomb as in your hands, just delivered by air — you can't
  mow down a horde with it, but you can put a charge precisely where you can't walk to. After detonation the drone
  is gone, and that is the main price.
- **Noise drone.** A `NoiseTrap` on board is a flying decoy: lead the crowd away and fly off.
- **Silent scout.** A light build without a combat load: less noise (smaller radius for zombies),
  longer in the air, but fragile.
- Zombies react to propeller noise — this already works (`addSound` every half second by throttle);
  the drone can be used as a decoy, leading the crowd away.

Details are in a separate document: [docs/grenades.md](docs/grenades.md). It has the vanilla API
with all method names verified, a breakdown of three other mods that have already been through this, and a
step-by-step plan. Here there is only why it is needed, above.

### ~~Flying through gaps: through windows and doors~~ — done, but not the way it is written here
Kept in full, because it is a useful example: the plan was built on a wrong model of the world, and
had it been carried out as written, nothing would have worked.

It said here "a tile is either solid or not, we need to cut a hole in the tile". In Project
Zomboid walls stand **not on squares but on their edges**: every square has a north line
and a west line, and a wall is a property of the line, not of the square. So a "hole in the tile" could not help:
the drone flew through walls not because the opening was considered solid, but because the edge itself
was not considered solid.

How it is actually done (`WorldRules.java`, `VFPV_OSD.lua`):

1. Lua asks the game about 32 edges around the drone (`isBlockedTo`, `getWindowTo`,
   `getWindowFrameTo`, `getDoorTo`, `isHoppableTo`) and 9 squares (tree, solidity, furniture,
   stairs), and hands over **facts**, not conclusions.
2. `WorldRules` decides from the facts and the height: below 0.85 m and above 2.05 m a window is brick, in between —
   an opening; intact glass is an obstacle that breaks at speed; an empty frame is a hole.
3. Collision is swept, along the segment covered per frame, otherwise at 50 km/h the drone jumps over a wall
   between frames.
4. A staircase is a ramp: the step height comes from `getApparentZ`, below the step it is solid, above it is air.
5. Ceiling and floor go by storeys, and the role of "ceiling" is played not only by the floor above but also by the fact that
   the square below is **not outside**: the roofing of a one-storey house does not count as a floor.

The lesson for the future: **first ask the game how the world is built, then write the plan.** Half a day went
into finding out that a window lives on an edge; the plan confidently claimed the opposite.

### What to build from: we take the game's things rather than breeding our own
An electrician in the game already lugs around batteries, wires, tape, scrap electronics — and that is what
the drone should be built from. Add as few new items as possible, and only those the game
really doesn't have (frame, flight controller, goggles, radio). Everything else is vanilla:

- bundle batteries into a pack → the drone battery;
- wires, tape, scrap electronics, screws — for building modules;
- the "stuck it on with tape" logic is normal and in the spirit of the game, a homemade drone should look
  homemade.

### GPS and map
A separate module is GPS, and it goes into a slot of the radio ("Everything lives in the radio"), not into the drone:
lose the drone — the map stays. What it gives:
- a minimap from the drone (you see where you are flying);
- the drone itself is visible on the map, including one left somewhere;
- without the module you fly "blind", only by the picture — an honest difference between builds.

### Abandoned drone
The drone can be **landed and left**, and it keeps working:
- **quiet mode** — makes almost no noise, works as a surveillance camera: you can return to the
  picture later, film beautiful views;
- **loud mode** — on the contrary, makes noise on purpose, like an alarm: leads zombies away from the place you need.
  The radius is small, it is a distraction, not a siren for half the town.

A separate build is the **whoop**: small, light, quiet in terms of hearing range (though its tone is
higher — small propellers squeal shriller), doesn't fly long, but gets through gaps.

### Battery
Volts and charge are visible in the OSD (already there). The point is not fiddling with charging but that flight is
**limited in time** — that is the reason to come back. It can be charged from a generator and from a
car battery, like everything electric in the game.

### Weight affects flight
Each module has a mass, and the mass goes straight into the physics: a heavy drone with a mount accelerates worse,
brakes longer, drains the battery faster. The model can already do this — just add up the mass of the
modules and pass it to `Quad.mass`. **But don't overdo it**: a rough difference, not an
engineering simulator, or building will become tedious.

### Link range is based on how much the game actually loads
An important finding. At world start Viewpoint writes to the log:

```
[Viewpoint] chunk grid 19 x 19 (the game's own; the near world reaches 72 squares)
```

That is, the game keeps a circle of about **70–75 tiles** loaded around the character. Beyond that
it is not just "textures lag", the world simply isn't there. So the current 400 m range is wrong,
and the right solution is to **tie link fade-out to this radius**:

- up to ~45 m — a clean picture;
- 45–70 m — interference grows, noise, stripes;
- past 70 m — breakup and failsafe, exactly where the game's loaded world ends.

A side benefit: all the loading problems stop being a bug and become an **honest loss of
link**. This is the case where an engine limitation is played as part of the world.

Inside houses — light interference (walls muffle an analog signal), but not so much as to get in the way
of flying through rooms.

### Goggles and radio as things
- The goggles are worn **on the forehead** (homemade, on an elastic band). On entering drone mode the character
  plays an animation: lowers the goggles over the eyes. On exit — raises them back.
- The radio is a separate item in the hands. The radio is **bound to a specific drone**: took someone else's
  drone — you have to bind it. This gives a reason to have several drones and choose which one to fly.

### Where to get the truth about real drones
We cannot check it "by feel" against a real drone, so we take numbers not out of our
heads but from what is known about real quadcopters: Betaflight rates and curves,
thrust-to-weight of 3–5:1 for 5-inch quads, hover at about half stick, battery sag under current,
3–4 minutes per pack, altitude loss in a sharp rotation, ground effect, propwash. Each such
parameter in the code is annotated with where it came from, so it can be disputed on the merits.

### What counts as "beautiful"
A criterion for the future, so there is something to check against: fly into a house through a window, cross a room,
go out through the door and not snag — not by picking out millimeters, but at normal speed.

## The addon may turn out to be disabled

On 24.11.2026 two sessions (20:00 and 20:35) passed without the line `drone addon attached`, at 20:47 it
appeared already in game. But at 21:02 and 22:00, with other jars, the addon attached already at load time.
So "enable it again after every build" is **not confirmed**: Viewpoint has text about a
changed jar, but when exactly it triggers has not been checked. The sign:
`grep -c "drone addon attached" console.txt` gives 0.

## How we work

1. First the spec (`SPEC.md`), then the code. Any new agreement goes there too.
2. Any non-trivial logic leaves behind a check in `QuadTest`.
3. Grep all call sites before editing a shared function: we fix the cause, not the symptom.
4. Changes that touch signs and coordinates are checked against section 2 of the spec.

## Other people's work as a source

`docs/references.md` — an analysis of two open FPV mods (ArmaFPV for Arma 3 and libfpv) from their
source code: what our physics lacks, which gameplay mechanics they have already solved, and what of
that can be taken with an eye on licenses. The main points from there, in order of usefulness:

1. Propeller drag — a term linear in speed. Quadratic body drag alone is not enough: it cannot
   be right at both low and high speed, and the pilot's complaints were precisely about both
   ends at once.
2. Yaw from propeller reaction torque, rather than the same 700°/s on all three axes.
3. A couple of percent of spread between motors — the drone stops hovering unnaturally level.
4. Link computed by ray tracing through obstacles, not by radius.
5. An analog filter as six independent channels driven by signal quality.

## What the current numbers boil down to

Everything in `Quad` describes **one drone — the one we are fine-tuning**: a neat
five-inch build such as a person with maxed-out Electrical would make. It is not yet
ready, we are still tuning it, but we are aiming precisely for the "best balanced" one, not for the
middle of the lineup.

One link is worth setting up in advance: **capacity drags mass along with it**. A big pack
is a long flight and a sluggish response, a small one the opposite; right now mass is set separately from
capacity, and while we are fine-tuning one drone this does not get in the way. As soon as builds appear, it is
worth linking them at once: then choosing a pack becomes choosing a character, not a free upgrade, and
there will be almost no balancing of the lineup to do.

Crafting will deviate from the reference **downwards**, not scatter around it: a homemade one at low
skill has less capacity, cruder response (higher `tauRate`, lower `maxAngAcc`), weaker yaw,
higher pack internal resistance, more noticeable motor spread. That way there is only one tuning:
we keep the reference pleasant, everything else comes out as a degradation of it, and no "bad" build
needs separate physics fitting.

## What else the pilot asked for

- **Zombies come to sound.** The drone already sends noise into the world, the radius grows with throttle (6 squares at idle, 46
  at full). The chain "holding position costs more throttle → louder → heard farther" came out by itself
  from an honest battery, and this seems to be the main gameplay find: silence becomes
  a resource.
- **GPS mode:** return to the pilot on its own, film yourself from outside.
- **Video recording** of a flight.
- **World loading.** Losing link past the loading radius is intended and good. But long before
  that it is not effects that start but bugs: textures flicker, zombies vanish, walls in houses disappear.
  This needs fixing separately from the link, otherwise a pretty signal fade will cover up a breakage.
- The OSD layout must get along with the game's interface: menu on the left, inventory top right,
  minimap. The transmitter panel in the corner has already been removed.

## What is queued after the interface

- **Analog camera filter** and — separately from it — **coarsening of the picture itself** behind the drone.
  The second half matters more than the first: when the graphics behind the drone are noticeably worse than the character's, the game
  starts to seem more realistic, not poorer. An analysis of the pipeline is in `docs/analog-look.md`.
- **Chunk loading:** flickering textures and walls disappearing past the radius.
- **Hitboxes larger than their objects.** A knee-high table, and an invisible wall above it at head height: we
  ask the square `isSolid`, but the game keeps volume differently. We need to look at the height of the specific
  object, not at whether the square is occupied, otherwise you can never fly under a table.
- **Flying into broken windows** and broken-down doors. Then — punching through a window at speed,
  by mass and momentum: our own mechanic, but very much in the spirit of a drone.
- **Zombies come to sound.** Noise already goes into the world and grows with throttle. They should hardly attack the drone —
  at most have a taste of a fallen one — but they must turn and walk toward the sound.

## Motor overheating

A separate system, and it is worth adding not for the sake of complexity but for what it does to
choice. The winding heats with the square of the current and cools by airflow, that is, the faster you
fly the faster it cools. From this it follows by itself:

- **Hovering is the worst mode.** High current, no airflow. Hanging over a target for a minute costs more
  than flying for the same time.
- **Freestyle barely heats up.** A five-inch with no load on 4S simply doesn't have time to: the punches
  are short, with airflow between them. So on the reference drone overheating should barely be felt
  — and that is right, it should not get in the way of flying.
- **Cargo changes everything.** Hung a grenade — hover current went up, airflow is the same, and a limit
  appears where there was none. This moment is what the system is worth making for: it spoils nothing
  now and becomes a real constraint when a payload appears.
- **Winter works both ways.** Cold air carries heat away better, overheating a motor is harder;
  but the pack gives less and drains sooner. Summer is the opposite. So each season has its own
  troubles, not one shared one.

Show: the temperature next to the pack and a warning of risk, as for the battery. A motor
pushed to the limit should lose thrust, not break silently.

## Building from vanilla items

Parts are taken from what is already in the game and are named honestly. What fits, by name, from the
vanilla scripts:

| Drone unit | Vanilla |
|---|---|
| power | `Battery`, `CarBattery1..3`, `BatteryBox`, `CarBatteryCharger` |
| electronics | `ElectronicsScrap`, `ElectricWire`, `Wire`, `Receiver`, `RadioReceiver`, `RadioTransmitter` |
| link and antennas | `HamRadio1/2`, `ManPackRadio`, `RadioMakeShift`, `HamRadioMakeShift` |
| control | `Remote`, `RemoteCraftedV1..V3`, `MotionSensor`, `*SensorV1..V3` |
| camera and goggles | `Camera`, `CameraExpensive`, `TvWideScreen` |
| frame and fasteners | `AluminumScrap`, `ScrapMetal`, `SheetMetal`, `DuctTape`, `Scotchtape`, `FiberglassTape` |
| knowledge | `BookElectrician1..5`, `ElectronicsMag1..5`, `RadioMag1..3` |

The ready-made `RemoteCraftedV1..V3` and sensors are especially convenient: the game already knows how to craft and
balance them, and they already have their own recipes by level.

## Balance: skill gives understanding, not permission

The pilot's idea, and it is better than the usual level lock.

A drone can be built **from the first level of Electrical**. Knowledge of how drones are built
belongs to the player, not the character: if a person knows what's what, they will build it.

Skill changes not permission but **the descriptions of parts**. At a low level you hold just a "small motor" and
a "board" — you can build, but blind. As skill grows, the description shows what exactly this
part affects: thrust, capacity, response, link range. So what grows is not the right to build but the
understanding of what you are building.

Why this is better than a lock:

- **A beginner is not locked out.** The most frustrating thing in crafting mods is seeing an item and waiting ten levels.
  Here you can build right away, the first drone will just come out random.
- **Building teaches by itself.** Built, flew, crashed — the skill grew faster than from reading.
- **Knowledge looks like knowledge.** The difference between a beginner and a master is not a lock on a recipe but
  that the master sees what they are doing. That is progression that is pleasant to feel.
- **Easier to balance.** No need to invent which level unlocks what: one set
  of parts, different descriptions.

## What the drone will become: size, sound, mount

The pilot's whole plan, so as not to lose it.

**Size decides how audible you are.** Small whoops are quiet: you scout with them, zombies barely
react, but they can't carry anything either. A five-inch is loud. This already half works
by itself — noise into the world comes from throttle, and a heavy drone needs more throttle;
what remains is to link the radius to frame size.

**A speaker as equipment.** Hang an amplifier on the drone and it will carry real sound: a
Coza FM station, or whatever you choose. A flying decoy — you lead the crowd away from the house and dump it
at the other end of the block. Of everything planned, this is perhaps the most ours: a little helicopter that
blares the radio with the whole district following it.

**Mount: it hooks on and unhooks.** You can drop a bomb and come back — the drone is reusable. Or
build a kamikaze: the explosion is stronger, but the drone is gone. The mount's mass itself takes away maneuver and
flight time, no separate balancing needed.

**All switches on the radio.** The pilot's SD and S1 sit idle. Camera tilt can already be
put on a knob (done). Next in line: mount release, return home, turning on the speaker.

**Models** — at the end, and fitted to the vanilla look, not on top of it.

## Drone on the backpack (the maintainer's decision 25.11.2026: after the flight test)

- The game's slots: `AttachmentsProvided` on the backpack, an entry in `ISHotbarAttachDefinition`, a place in
  `AttachedLocations.getGroup("Human")`, an `attachment` point on `MaleBody`/`FemaleBody`. That is how
  Authentic Z - Backpacks+ does it. From Lua, without replacing game files.
- Three places: the back (5"), bottom left and right on carabiners (Whoop).
- From the modeler: points (bone, offset, rotation) for three backpack sizes and two bodies; a carabiner in
  one mesh with the Whoop; up to 1500 triangles.
- Not checked: third person and shadow, other players, whether the points merge with the game's points.
- The maintainer: a drone doesn't fit in a pocket, which is logical. So hang it on the backpack straight from the floor and from the bag, and
  take it off the backpack straight into flight, without taking it in hand.
- First "one drone" must be confirmed: crashed, picked up, took off, no copies.
- Then too: the modeler's propellers for the view from the goggles (`models_X/fpv/view`) instead of discs.

## Charges (25.11.2026)

All nine are the game's own items. Numbers and timers are in `Payload.java`, what it does in the world is in `VFPV_Boom.lua`.

| Cargo | How it triggers | What it does |
|---|---|---|
| Pipe Bomb | impact after Payload, a drop or kamikaze | explosion, breaches walls |
| Aerosol Bomb | impact | weaker explosion, with fire, breaches walls |
| Flame Trap | impact | fire, radius 6 |
| Molotov | lit — 15 s, can't be put out; an impact sets it off earlier | fire, radius 4; if not dropped — burns up with the drone |
| Firecracker | lit — 5 s, impact doesn't matter | noise over 80 squares, drone unharmed |
| Smoke Bomb | impact | smoke |
| Noise Maker | a switch, like the alarm clock; on the drone or dropped | noise 40, for a minute |
| Alarm Clock | switch up — rings after 5 s for a minute, down — goes silent | noise 60, on the drone or dropped: leads the crowd away |
| Siren | digital wristwatch + Speaker, same way; the sound of a police siren | noise 200 |

Next, in order:
- an ignition activator as a drone part (without it Molotov and firecracker can't be lit in the air);
- the player sets the alarm time, by the game clock, currently 30 s from hanging it;
- Siren is assembled by crafting: watch + Speaker + tape;
- your own cargo from the bag instead of the bench; its own weight from `Weight`, currently × 0.3;
- falling cargo knows only the floor under the drone, it does not see walls on the way.

Models (when the modeler is free): a digital watch taped to a Speaker; hung
Molotov, firecracker, Pipe Bomb, smoke bomb; an alarm clock in tape; an ignition activator.

## Drone damage (25.11.2026; a proposal, not done, the maintainer decides the order)

The maintainer's thought: the drone doesn't break in one go but loses condition. Right away — only a hard hit into a wall; a window
does little. Handling barely suffers, wear is visible, for example as a cracked screen. The goal is
many flights on one drone. Batteries are swapped. Condition 0–100 % or in steps — whichever plays better.

**Proposal: 0–100 % inside, steps outside.** A number is needed for honest counting (a window takes away 4,
not "a step"), but the player reads steps: the item's condition in the inventory is the game's own bar, on the
model — the modeler's four textures (new, worn, dirty, rusty), in the goggles — the picture.

| Condition | What is visible | What changes in flight |
|---|---|---|
| 100–70 | nothing | nothing |
| 70–40 | occasional stripes in the picture, worn | nothing |
| 40–15 | a crack on the lens, color drifts, dirty | slight shake at full throttle |
| 15–0 | the picture breaks up, rusty | one motor sometimes stutters, as when wet |
| 0 | won't take off, lies there | gets repaired, does not disappear |

How much it takes away (to be tuned in game): window 3–5; a hit at 15–40 km/h 2–8; 40–70 km/h 10–25; a wall faster than
70 km/h 40–60; landing is free; in fire 4 per second; water and frost — none, they have their own effects.
Your own explosion on board — the drone is gone.

**What to replace separately.** First only the battery: its own item, its own charge and wear. Parts like on
cars (propellers, camera, antenna, motors, each with its own percentage) — as a second step: a repair screen, crafting.
Repair: soldering iron and `ElectronicsScrap`, plastic and tape for the propellers; skill gives more percent per go.

**Depends** on the step "the drone is one and the same item": condition lives in the item's `modData`, otherwise it is lost
on landing. Order: (1) one and the same item; (2) condition and picture; (3) battery separately; (4) parts.

Done for now: fire nearby quickly heats the motors and battery (above 90 °C thrust drops).

## Model for Drop (25.11.2026)

Right now Drop and Kamikaze fly on the same Bleatley model. The modeler has Delivery parts (legs,
plate, claws): a second mesh from `tools/mesh.py`, claws closed with cargo and open after the drop.
A dropped Noise Maker, Alarm Clock and Siren lie on the floor as game items; the siren is for now just a Speaker,
its own "watch taped to a Speaker" model is on the modeler's list.

## Snow and beeper (25.11.2026)

- **Deep Snow** (3841675458): no conflict, there is a tie-in. Depth from `DeepSnowJ.groundDepth` and
  `trailMult`, the landing track through `DeepSnowTrails.pack` (only where its server Lua is present).
  Without it, depth by `getSnowStrength`, up to 0.5 m.
- Next: a hollow shaped like the drone, not per square; snow dust from the propellers; a lying drone gets snowed over.
- **Beeper**: the Drop control without goggles, or a key. Right now it always beeps; by plan the Buzzer is installed
  by crafting from a digital watch, without it there is no beep. Lost Model Beacon (on its own, when lost) — later.

## Binding a drone (the maintainer's thoughts 25.11.2026, the order is a proposal, not done yet)

The maintainer's thought: right-click a lying drone, Controller in the inventory, a timed action bar with connection
sounds, at the end a beep that zombies don't hear. From then on only that
Controller controls this drone. We think ahead about a server, PvP and jammers.

**Link number.** Not the item ID: the game gives a new one on every creation, and the mod creates the item
anew on landing. The number (`getRandomUUID`) lives in the `modData` of both the Controller and the drone. That is how
the game itself links a remote to a trap (`setRemoteControlID`, right-click), only there the number goes up to 100000.
When put on or taken in hand, the Controller's number is not lost: `createItemNew` copies `modData`.

**Done 25.11.2026, step (1):** `VFPV_Thing.lua`. The item is one and the same, the number `fpvId`
(`getRandomUUID`) and the state `fpvState` (charge, water, cargo, how it lies) are in its `modData`. Without a drone there is
no launch (the bench is separate). After rejoining, a lying drone is found by its number; quit the game in flight —
the drone is in the bag. Limitations: connecting from afar, where there are no squares, removes the lying item when the square
loads; not checked on a server.

**Order.** (1) done; (2) binding by right-click; (3) server: the server decides who controls, others see the drone; (4) radio.

**Server.** The pilot's client computes the flight, position and tilt go to the others. The server keeps
"number — who is in the air" and drops other people's commands for that number.

**Capture** (the maintainer's decision 25.11.2026: allowed, but takes longer): can't be intercepted in the air. A fallen and switched-off one can
be re-bound by hand, taking longer than your own. As in real life: the receiver has a Bind button.

**Two links, as in real life.** Control (915 MHz) and VTX video (5.8 GHz, Band and Channel). A video
jammer leaves control without a picture, a control jammer causes Failsafe. Video is not bound to
anyone: someone else's goggles on the same Channel see the same picture. For PvP this is reconnaissance.

**Audible in a car.** You can't tune a receiver to it: a car radio is 88–108 MHz, a walkie-talkie in service bands
10–500, and only WalkieTalkie5, HamRadio2 and ManPackRadio reach 915 MHz. But the interference is heard in
any switched-on receiver nearby, like from a GSM phone: a quiet crackle. Play the sound without
`addSound` — zombies won't hear it. To an enemy pilot it is a sign that a drone is close.

**Where to carry it.** Whoop — pocket, bag, backpack. 5" — hand, outside of a backpack, floor; not into a bag.
The maintainer: a 5" is not heavy, one hand is enough (the `HEAVY_ITEM` tag does not fit). The bag ban is our own,
together with step (1). The backpack slot is separate and already exists: one each for Bleatley, Tablas and PillBody,
right-click the drone in the inventory or in the floor window → "Attach". No backpack — the menu says so.

**Where it takes off from**: Whoop — from the palm, 5" — from the floor. Holding it in hand and taking off — first puts it down.
A refinement for later, not urgent (27.11.2026): a Whoop is taken into the hand, the goggles are lowered, and it
takes off straight from the palm. Needed: a palm point from a Blender pose (the modeler makes holding poses)
and the palm as a temporary support until throttle is given. Right now the drone starts from the floor at your feet, 30 cm.
Decided 27.11: Whoop — from the palm, hovers in front of the face; 5" — the character puts it on the ground; for the first
seconds the drone holds level and altitude on its own until the pilot takes the throttle; no takeoff without goggles and radio.
Animations of releasing from the palm and "put on the floor" go to the modeler, after the current queue.
Balance to discuss with the maintainer: batteries in the radio (drain slowly, without them there is no link); goggles
need no charge.

## The maintainer's ideas 05.12.2026 (not done yet, the maintainer decides the order)

- **A handier battery swap.** Right now it is right-click "Remove Battery" and separately "Insert Battery". It would be nice to be
  faster: for example, a single "Swap Battery" with the fullest suitable battery from the inventory.
- **Design workshop.** A window with a 3D model of the drone that you can rotate and change its looks
  (propeller and motor colors are already in the Appearance menu, next — frame, stickers). The design is saved to
  a file per drone class, and a newly built drone of the same class comes out in that design.
- **Marker drawing** — already described below, in "Drawing on the drone with a marker".
- **Delivery 7" with cargo on the floor and in hand.** In flight the cargo in the claws is visible, but the item on the floor and
  in hand has no model with cargo. A model from the modeler is needed (claws clamped, charge inside), like
  VFPVBleatleyKamikaze for the 5".

## Release: what before, what after (05.12.2026)

**Decided by 05.12.** Drone breaking from hits — a sandbox option (breaks by default).
Boards and the 7" motor — remove from loot, keep in the code. Settings — F10 and a button in the game settings
that opens the same window. The DEBUG section — hidden behind a setting, absent by default.

**Before release — playability and clarity.**
- A first-steps window at the first drone, radio or goggles (X, WASD/Space/Ctrl, right-click to connect, F10).
- A hint that the 5" breaks glass and the Tinywhoop doesn't (into the drone descriptions).
- CHECKLIST bugs: R12 the F10 wizard goes wrong on some radios (RadioMaster first of all, Xbox
  not yet). D9 works, C14 is rare and not for the release, the maintainer left the Payload switch as it is:
  SC in position 1 makes it live, in 3 safe (all 06.12).
- The "Young Technician" magazine cover (currently "FPV PRO 5-INCH"), model and icon of the long-range
  antenna, readability of part icons — to the modeler.
- The decisions above: sandbox option for breaking, boards and 7" motor out of loot, settings button in the game menu,
  DEBUG behind a setting.
- Charging batteries with a car battery charger is not checked (05.12): Viewpoint does not draw the device standing
  on the floor — that is on their side; "right-click fix for Viewpoint" is a separate mod. Check
  that charging works, and say in the description that it may not be visible on the floor.

**The maintainer's ideas 06.12 — think through.**
- Player reports: collect something during flights so a player can copy and send it,
  later straight to Discord. Not only crashes, but for improvement. Tied to flight recording
  (`fpv-flight.csv`) — decide together with `record.default`.
- A "Drone Pilot" profession (radio amateur): Electrical 1–2 (much less than an electrician), knows the drone
  recipes, starts with a Tinywhoop in the pocket and almost the whole basic kit. Don't give the electrician
  the recipes. A vanilla-style icon — to the modeler.

**Before release — delivery.**
- Flight recording stays on, keeps the last five (decided 23.12); remove one-off diagnostic writes to the log.
- A check on a clean machine: vanilla Viewpoint, an untouched `viewpoint-live.properties`, no
  radio hardware. The world behind your back on Viewpoint's default settings.
- README and mod description: remove what is untrue (F9 for arm, "50 % throttle"), personal paths in TESTING.
- First release version, license and notices in the files.
- Workshop description (on-screen cheat sheet, pictures, Discord link) — when the maintainer says so.

**After release.**
- Multiplayer (single player first, 27.11): whether others see the drone, crafting and explosions on a server.
- Physics matched to Uncrashed: 5" thrust, propwash, ground effect.
- Part wear 0–100, crooked builds, boards and the 7" motor put to use.
- Bigger Lifter propellers; the drone drifts in the hand while walking; goggles without animation; wall-sized windows.
- Right-click aim with Advanced Movement — their patch, not ours.

## For the Workshop (27.11.2026)

**Order.** First a working single-player version goes to the Workshop, then multiplayer.

**What to finish before the Workshop.** Checked against the code and commits 02.12.2026: struck through is done.
- ~~Keyboard like in a shooter~~ (0.5.210, fd3f28a: WASD, Space/C, mouse, LMB/F — fire, Arm is automatic);
  the radio stays real. Next — an understandable drone setup.
- ~~Models for Dropper~~ — Delivery 7" in flight, in hand and on the floor (7d3052c, 51bfbbb).
- ~~Tinywhoop: its own physics~~ — 1S 300 mAh, 30 g, flies like a Tinywhoop (78aeca3, 96668ef); glass
  breaks by mass times speed, the Tinywhoop bounces off (ba72206).
  **Open:** the player needs to find out somehow that the 5" breaks glass and the Tinywhoop doesn't.
- ~~Collisions with cars~~ — the drone hits cars and a car knocks it down, on the roof it rides along (a823cf9).
- ~~Wind: lower the coefficient~~ — 0.4 of the weather instead of 0.8, no more than 5 m/s (ba72206).
- ~~Battery: thrust until the end of the pack~~ — sag compensation as in Betaflight, thrust goes away around 3 V
  per cell (ba72206).
- **Open, to decide:** settings — F10 (also opens from the radio) or a section in the game settings.
- Walking the character while holding the radio is a feature of the radio, kept. From the keyboard the character
  stands still (43db0c7).

**From the maintainer's check 27.11 (evening).**
- ~~3D dropped~~ — removed from the settings page, the code stayed (`allow3D=true` in the settings file brings it back).
  The main modes are Angle and Acro (c52298c).
- ~~Softer 5"~~ — rates 640/640/560, centre 150 (ba72206), then rates the way the maintainer flies (ca0af0a).
- ~~Lifter: its own model~~ — Delivery 7" (7d3052c); ~~windows by mass~~ (ba72206); ~~Tinywhoop 1S~~ (78aeca3).
  **Open, not found in commits:** bigger propellers on the Lifter.
- ~~A lying drone as an item~~ — right-click "Fly …", from the floor it flies with its own build and sound (96668ef, 93c184c).
  **Open, not found in commits:** a Tinywhoop can't be picked up from the floor into the inventory — check whether it still happens.
- ~~Drone in hand not visible~~ — poses and hand attachment for all builds (b0a91f3, 51bfbbb, 67096d0).
- **Open:** the Payload switch suddenly became reversed (up — live). Not touched after 27.11;
  a flight log where it repeats is needed.
- Wall-sized windows: you can only fly into the middle, the bottom is wall. Rare, left as is.
- Goggles are raised without animation — no big deal, an accessory.
- ~~Boards of one color, icons~~ — own icons for goggles, radio, boards, builds, Kamikaze (7d3052c,
  de1366d). Only the long-range antenna has none of its own.
- ~~Kamikaze — tape the charge on~~ (0f54f94, right-click the charge or the drone).
- ~~Charges from the player's game, not from the mod~~ — `Vanilla.java`, Molotov too (7d3052c, 5a9fde4).
- ~~Quick takeoff from the backpack~~ — X: throw, goggles, radio, camera (0e0729a, eb01a57).

**From the maintainer's check 04.12.**
- ~~The world did not load (MakeVFPVAntenna item not found)~~ — "/*" in the header of parts.txt (7485aec).
- ~~528 errors in the log~~ — percent signs in translations (f80e996). ~~Link 25 % next to the character~~ — the edge
  of the world by the game's squares (f80e996).
- ~~Own camera and FOV for each drone type~~, ~~"Disconnect Transmitter" on the radio~~ (24710b2).
- ~~Space did not go up~~ — Advanced Movement hides Space from the game (25174f9).
- ~~Tinywhoop on a battery, charging uses the game's car battery charger~~ (abd9b5e). The 5" magazine is "Young Technician:
  The Quadcopter"; **open:** the modeler's cover still says "FPV PRO 5-INCH".
- ~~"Fly …" connected the old drone~~ — Java remembered the connected one, the mod didn't (799d9e0). Instead of
  "Fly" there is now "Connect Transmitter: …" (3 s), X is takeoff: hand → connected → bag; the radio's
  tooltip says what it is connected to; disconnecting is also 3 s. The whoops share one camera and antenna.
  Descend is on Ctrl. 724 errors — the "%" in the charge tooltip, the game reads it through getText a second time.
- ~~Drones in hand above the palm, the arm narrows~~ — the modeler 05.12: the narrowing is wrist twist in IK
  with a 90° offset (the wrist twisted up to 174°), when sneaking the arm was computed on the rest-pose neck instead of
  Bob_IdleSneak. All 58 clips re-exported. **Remaining:** while walking the drone drifts 4–9 cm
  (~10 cm when sneaking on the move) — Prop1 is from the root, the arm from the neck; the vanilla flashlight drifts the same way.
  If it gets in the way — hold the drone from the wrist rather than from Prop1, on the game side.
- **Open:** part icons can't be read from a distance (frame or not) — to the modeler.
- **Open:** right-click does not aim in single player — Advanced Movement has its own patch on the aim button
  (Patch_AimButton); check with and without it, our mod takes right-click only in flight.
- **Open:** where the player learns the recipes from: the 5" motor is "Take the Motor Out of a Hair Dryer" from the
  "Young Technician" magazine, vanilla dismantling of a hair dryer gives only scrap.

**Physics, compared with Uncrashed (27.11, later — not now).** As of 02.12 nothing was touched
except the wind.
- Thrust is weak: the 5" currently has `twr=4`, a real freestyle one has 8–10. Hence the "sluggishness". High
  speed is not needed — raise thrust, and hold back horizontal acceleration with drag.
- Ground effect near the ground: present (`groundEffect = 0.18`), but weak — a whoop should rise a little.
- Propwash is present (`propwash = 0.45`), make it stronger so it is felt.
- Don't make the response slower than in simulators: people fly from the keyboard too.
- ~~Wind from the game~~: direction and strength come from the game's weather, and have from the start.
- Crooked builds — no need. Parts with a 0–100 % condition (bent props and the like) — after release.

**Still missing before release (27.11).**
- ~~No crafts at all~~ — there since 0.5.290 (28.11): assembling and dismantling drones, parts, batteries,
  station, radio and goggles from vanilla things; the "Tiny Copters You Can Build" magazine, "Research" on someone else's drone,
  by themselves at Electrical 6; loot in electronics stores, toy stores, garages (CHECKLIST D14–D18).
  Recipe numbers and loot weights are a first estimate, until the maintainer plays.
  Version 2 (30.11, docs/crafts-v2.md): three magazines and Electrical tiers, motors from a hair dryer, frames from
  pill bottles and bleach, wear and repair with scrap, craft kits on the bench (CHECKLIST D14–D20, T11).
  The magazines got their own floor model, covers and icons from the modeler (30.11, CHECKLIST D21);
  the long-range antenna still uses the model and icon of the ordinary antenna.
- Polishing the keyboard from the maintainer's tests.

## Drawing on the drone with a marker (the maintainer's idea 28.11.2026)

Right-click the drone → "Draw on the drone", if the character has something to draw with: the game's markers (MarkerBlack/Blue/Green/Red —
a thick line), pens (Pen, BluePen, GreenPen, RedPen — thin), a pencil (grey), PenMultiColor and crayons
(Crayons) — all colors. A window opens with a top view of the drone (the decal spot), you draw with the mouse, only the colors
you have something to draw with. Strokes are stored in the drone item (as a short string), "Erase" with a rag.

Where it is visible: in flight from outside — Java draws the strokes into a texture and puts it on the decal spot (the 5" has
parts/Bleatley_decal_top and _front). On the floor, in hand and on the backpack these are game models, you can't put your own picture there —
there will be no drawing there (it can be shown in the tooltip). Tablas, PillBody and Delivery 7" need
the same kind of decal spots from the modeler. In multiplayer the strokes travel with the drone.

Order: after the appearance menu (propeller and motor colors).

## Derelict buildings with holes for drones (the maintainer's decision 28.11.2026, after loot and crafting)

Our own building "stories" in B42 (like the game's: a ruined house, barricades) at world generation: some derelict buildings
get a breach in the roof or a floor, a collapsed staircase, broken upper windows, an open attic hatch.
Without our own map — works on any, modded ones included, and conflicts with nothing.
Further in the same spirit: warehouse bays and ventilation where a Whoop gets through and a 5" does not; a practice track of
gates on the outskirts.

What already exists: the ceiling for the drone is the floor of the storey above; without a floor (stairwell, atrium, a floor smashed with a sledgehammer)
the drone flies up through. To check: a hole in the roof (the game counts a square as under a roof as long as there is something above it).

## One step less to install (analyzed 23.12.2026, after release)

It is better to drop not the addon but the separate jar for ZombieBuddy: all the code moves into the Viewpoint addon.
ZombieBuddy itself is still needed (Viewpoint requires it), but approving our jar after every
update will no longer be necessary. The consent in Viewpoint stays: it must not be bypassed.

- Needed: one jar in `build.ps1`, the `lua` permission in `addon.properties`, protecting the Lua from
  `VFPVDroneJ == nil` while the addon is off (about 200 places), moving out `Calibrate*`, re-saving
  `fpv_drone_alpha.png` without a color profile (Viewpoint's scanner rejects it).
- Check in game: whether `VFPVDroneJ` is visible in Lua, the radio (GLFW) and the lens from the addon loader, `-Hot`,
  a clean profile without old consents.
- Until then: two jars. Signing the jar (`.zbs`) lets the player "trust the author" once, and ZombieBuddy
  no longer asks; the maintainer makes and keeps the key.
