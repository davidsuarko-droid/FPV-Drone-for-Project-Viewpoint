# Dropping charges from a drone

A working document: everything you need to know before writing the first line. The game's vanilla API
is verified against the game code, the method names are real. Other people's experience is read from
primary sources (the Workshop change log, sources on GitHub, descriptions and comments). We do not
need other people's code — we need their solutions and the mistakes they already made.

Why this exists at all and how it is balanced is in [ROADMAP.md](../ROADMAP.md), section "Combat use". In short: we
make no explosives of our own, the game already has a whole line of them,
and the drone only delivers it where you cannot walk. After the detonation the drone is finished —
that is the price.

## What the game can already do: the vanilla path

Verified against the game code, not from memory. The vanilla path exists in full, not a single line of
our own explosion code is needed.

The payload is an ordinary inventory item, all weigh **1.5 kg**:

| Item | What it does |
|---|---|
| `PipeBomb` | explosion 90, radius 7 |
| `Aerosolbomb` | explosion 70, radius 6 |
| `FlameTrap` | fire, radius 6, no explosion |
| `SmokeBomb` | smoke 5, noise 10 |
| `NoiseTrap` | noise 17 for 30 seconds — a decoy |

Each has three fuse variants, and they differ only in that: `...Triggered` — a timer (10 s by
default), `...Remote` — a radio fuse (`CanBeRemote`), `...SensorV1/2/3` — a motion sensor for 3/4/6
tiles.

What places it and what detonates it:

- `item:setExplosionTimer(sec)` / `getExplosionTimer()` — the fuse. Above zero — the item can be
  placed as a charge.
- `item:getSensorRange()` — above zero means it is a mine with a sensor, not with a timer.
- `item:canBeRemote()`, `getRemoteControlID()`, `setRemoteControlID(id)` — linking to a remote,
  exactly as in the vanilla menu.
- `IsoTrap.new(character, item, cell, square)` and `trap:place()` — that is "put the charge on
  a tile". Nothing more is required: the countdown runs from placement (`ISPlaceTrap.lua`).
- `IsoTrap.triggerRemote(player, id, radius)` — detonation by radio.

**One problem found, and it is for the maintainer to decide.** `triggerRemote` measures the radius **from the
player**, not from the drone. So a charge carried a hundred metres away will not be detonated by the
vanilla remote: there is no legitimate way to set it off at the moment of the drop. Therefore:

1. **The first version is timer only.** The fuse is set before take-off (or by a button on the
   controller), the drone drops it, leaves, boom. This works entirely on vanilla rules and breaks
   nothing.
2. The radio fuse — **later and as a module**: a "repeater" in the drone build, which also explains
   why the remote suddenly reaches a hundred metres. It is exactly the same logic as the link
   boosters, and it fits into the line of modules without cheating.
3. The motion sensor works as it is: land the drone with the mine in a corridor and leave — the radius
   is from the charge, the player has nothing to do with it.

How it flies:

- The load is taken from the inventory **at take-off** (there is nowhere to take it from in the air)
  and leaves the inventory the same way as in `ISPlaceTrap`: `inventory:Remove(item)`.
- 1.5 kg on 650 grams of drone is more than a real five-inch quadcopter lifts. So be it:
  thrust-to-weight drops from nine-to-one to two and a half to one, and the loaded drone becomes a pig to
  handle. That is the price, there is no need to invent it separately — `Quad.mass` already computes
  all of it.
- The drop is a button or a channel on the controller (`chDrop` / `dropButton`, next to `chArm`).
  Protection against an accidental press is needed: a separate "combat" switch, as on a real aircraft.
- The charge **falls**, it does not teleport. The point of impact is ballistic, from speed and height;
  the fall time is `sqrt(2h/g)`, and in that time the drone manages to leave. The tile is the one under
  the impact point, a floor below the drone (we can already count floors).
- In the OSD, a drop-point marker while the load is aboard: it is both interesting and honest, and
  real bombers look just like that.
- After the drop the drone jumps up: the mass left instantly. A small thing that shows.

Done when: found a `PipeBombTriggered` in the game, took off with it, saw the marker and the weight
on screen, put the charge in the right window, flew away and heard the explosion.

## Other people's experience: three mods that have already been through this

Read from primary sources (the Workshop change log, sources on GitHub, descriptions and comments), not
from memory. We do not need other people's code — we need their solutions and the mistakes they already made.

**Mavic 3 drop mod (Arma 3)** — the closest analogue: an ordinary drone with a ready-made munition
hung under it, and a drop button.

- Loading is from the inventory, through the action menu **next to the drone**, that is, before
  take-off. It can also be taken back off. Up to two pieces.
- The drop is on **its own key**, which the player binds themselves (their default is Ctrl+H). That
  is, no "drop on the same button as something else".
- **Only munitions with an impact fuse** are supported. That is their choice: hung it, dropped it, it
  went off on impact. No timers.
- **Payload capacity 750 grams** on a drone weighing about a kilogram — that is, the limit is slightly
  less than the mass of the craft itself.
- The weight of the charge counts both in the drone's flight and in the flight of the charge after the
  drop.
- The effect of wind on the falling charge is a **separate coefficient in the settings**, and it is
  described honestly: the higher it is, the "lighter" the charge and the greater the spread.
- In the latest update: **the dropped charge takes the drone's vertical speed with it**. Without this
  a descending drone overtakes its own bomb.

Their list of fixed bugs is a ready-made checklist of what will break for us:

1. **Explosion in mid-air, inside the drone.** Fixed twice, the second time the wording is direct:
   "explosion inside a moving drone". The charge appears where the drone is and immediately hits it.
2. **The charge was lost when removed with a full inventory.** Took it off the drone — nowhere to put
   it, and the thing disappeared.
3. **Munitions disappeared from the inventory** when attached.
4. Separately: grenade kills **were not credited to the pilot**, this was added specially.
5. And they **rolled back their edits to vanilla grenades** — touching the base items turned out to be
   a bad idea. For us this is already a rule: a Workshop mod does not change vanilla.

**FPV-Drone-Crocus-Enhanced (open source)** — a kamikaze drone, and what is interesting about it is
the very order of actions at detonation:

1. The warhead is a **property of the drone variant** (anti-tank or anti-personnel), not a separately
   attached item: the drone type determines what exactly to blow up.
2. The munition is created at the drone's position and **rotated to its axes** — for a shaped charge
   the direction of the strike matters.
3. The explosion is **assigned an owner** (the pilot and operator), otherwise the kills are nobody's.
4. **The drone is removed, and only then is the munition detonated.** This is the real cure for
   "explosion inside the drone": not switching collision off for a fraction of a second, but removing
   the thing that can be hit. Our kamikaze drone is finished anyway — so it has to be removed *before*
   the explosion, not after.
5. And the detonation waits until the owner assignment spreads over the network. For us this is about
   multiplayer: first the owner, then the explosion.

**Ukraine FPV Drone** — seven drone variants, and two things matter to us:

- The drone lies as an **item in the inventory**, not worn like a backpack, and the **warhead is
  changed right there, in the inventory** — that is, the load is a configuration of the drone, not a
  separate object in the world. This is closer to our crafting with modules than the loading from the
  first mod.
- There are **fibre-optic** variants — a link that cannot be jammed, but the length of the spool is
  limited. A ready-made idea for our line of boosters: not "a more powerful transmitter" but "an
  altogether different channel", with a different price — the spool runs out.
- From the comments: they have an open complaint that **the impact fuse does not fire on a light
  touch**. That is, the speed threshold for an impact fuse is a real problem that has to be tuned. We
  already have such a threshold and it is already calibrated — on glass.

## What we take from this, in our terms

- **The load is part of the drone's mass.** This already works: `Quad.mass` computes everything.
  A 1.5 kg vanilla bomb on 650 grams of drone takes thrust-to-weight from nine-to-one to two and
  a half to one, and that is the price. An artificial payload limit is **not needed**: the pack and the mass
  punish on their own. We keep their 750 grams in mind as a reference point, not as a rule.
- **After the drop the drone jumps up** — the mass left instantly. Nothing needs to be done specially,
  it will come out by itself, and it will show.
- **There is no impact fuse in Project Zomboid.** Vanilla gives a timer, radio and a motion sensor. So
  a drop is a timer (first version), a tripwire mine is a sensor, and a kamikaze is detonation at the
  moment of the crash, which `crash()` already handles for us, knowing the impact speed. Model the
  speed threshold on the one for glass.
- **The owner of the explosion.** `IsoTrap.new(character, item, cell, square)` accepts a character —
  that is their "assign an owner". Kills will go to the pilot if we pass the player and not nil.
- **Do not place the charge under the drone and do not blow it at once.** Their bug, fixed twice. For
  us ballistics solves this: the point of impact is computed from speed and height, the fall time from
  height, and in that time the drone leaves. For a kamikaze — remove the drone first, then explode.
- **Full inventory.** Nowhere to put a load taken off the drone — put it at your feet, do not lose it.
  And take a load along at launch only if it really left the inventory.
- **Its own drop key**, separate from everything else, plus a "combat" switch against an accidental
  press.
- **Wind carries the falling charge.** We have wind, and the arrow in the OSD too. The spread
  coefficient goes in a separate setting, as theirs does, and honestly named: higher coefficient —
  more spread.

---

## Progression: how it unlocks with skill

Written down from the maintainer's words. The point: one and the same thing goes through three stages, and at
each it becomes not more powerful but **more controllable**. That is exactly what makes progression
without numbers in a profile.

### Noise

1. **Tape and an alarm clock.** You tape it on, wind it, fly where needed, leave it. Zombies go to the
   sound. **You lose the drone** — it stayed there with the alarm clock.
2. **The alarm clock is wired to the controller.** Turn it on and off with a button on the
   RadioMaster. The drone becomes **reusable**: brought the zombies, switched it off, flew home.
3. **Claw.** You can drop the alarm clock into the crowd and leave without landing.

### Bombs

1. **Kamikaze without control.** The charge is taped on, explodes on collision, and it cannot be
   switched off. Arrived — boom. It is cheap and it is the first thing the player will be able to
   build.
2. **Kamikaze with control.** An "activate" and "deactivate" button: in the OSD the `BOMB` label glows red when
   the charge is live. Until activated, an impact does not set it off.
3. **Claw.** A drop with a sight (CCIP), the drone leaves intact.

### The button on the controller is multi-purpose

The maintainer's decision: one channel, and what it does depends on what is attached. An alarm clock — turns the
ringing on and off. A charge — activates and deactivates. Claw — a separate drop button, it must not be mixed
with activation: otherwise one day you drop an inactive one or blow one up under yourself.

### On a drop, whatever the item can do starts

The dropped load begins **its own vanilla behaviour**: a firecracker's fuse lights, an alarm clock
starts counting down to the ring, a charge with a timer starts its timer. That is, activation before the
drop is not our invention but something already in the game (`setExplosionTimer`, `CanBeRemote`,
`SensorRange`).

---

## Three safeguards the maintainer asked for, and how to build them

In their words: "on collision the explosion isn't really controlled, you have to be careful here,
maybe because of ping and such, because of our bug, a person just blows themselves up".
This is a real risk, and it is solved not by care but by mechanics.

1. **Two safeguards, and they cover different troubles. DONE, 0.5.144.**

   **By time, 10 seconds from the moment of taking control.** This is the maintainer's request in their words: at
   the moment the drone appears the game may hitch, the link may drop, our code may glitch, and if the
   charge is live in that second, the person blows themselves up for someone else's mistake. Distance
   does not help here, because the game froze; time does.

   **By distance — and it is DELIBERATELY small.** Needed because the drone lives in the world: you
   can walk up to a parked drone, connect — and stand next to a live charge. Time does not cover this
   case.

   But the radius is indeed small, and this is the maintainer's decision with a good justification: a person
   **must** be able to blow themselves up. The safeguard removes the troubles that are ours — a hitch,
   a disconnect, our bug — and keeps those that are theirs: flew back at themselves, forgot what hangs
   underneath, misjudged a wall. They can blow themselves up. They must have no grounds to blame it on
   us.

   And the radius **grows with the stage**, because that is what better hardware buys: a taped-on
   charge has nothing but the tape, while a real lock has its own safeties.

   | stage | radius | why |
   |---|---|---|
   | tape, no control | **1 m** (one tile, 18.12) | nothing but the tape; the risk is on the pilot |
   | with a switch | 5 m | the live state can be turned off, so fewer accidents |
   | Claw | 10 m | a full lock with a safety |

   Set from the build description with the key `armNear`, 1 m by default; there is no delay after
   take-off (18.12). That is, progression moves a real number in the physics, not a checkbox in a
   profile.

   In the goggles, under the `BOMB` label, is the reason for refusal: `SAFE 7S` or `SAFE 8M`. A switch
   that silently does not work reads as broken, so it says what it is waiting for.

   Where this lives in the code: `Drone.payloadFromPilot` is the path the pilot's command arrives by.
   `Drone.payload` itself stayed simple: `land()` and `crash()` set the state directly, and rightly
   so. The first version sat inside the setter and made the state untestable — a unit test has no
   frame, so both the flight clock and the distance are zero, and it can never become live. This was
   not a failed check but a safeguard in the wrong place.
2. **An impact speed threshold.** We already have `crash()`, which knows the impact speed, and
   `SMASH_KPH` = 28 km/h for glass. The explosion works on the same principle: touched softly — did not
   fire (and that is an honest `Dud`, the one players of the Ukrainian mod complain about), slammed in
   for real — boom. Then stage 1 is felt as physics, not as a lottery.
3. **Deactivation when packed away.** Already done: a put-away drone loses the live state, the load
   stays. The same rule covers "forgot it was live and took it out indoors".

## What I add to this myself

- **The camera lives on after the drone is left.** This is already in the plans ("the abandoned
  drone"), and combined with the alarm clock it gives a mechanic that costs us almost nothing: landed
  the drone with the alarm clock, walked away, switched the ringing on from the controller — and you
  **watch through its camera** as the crowd heads for the sound. Scouting and decoy in one item.
- **The lightest decoy needs no crafting at all.** A wristwatch with an alarm weighs 0.1 against 1.5
  for a crafted charge, that is, it does not affect flight at all (a 1.5 load drops the
  thrust-to-weight of the 5" from 9 to 2.7). This is a natural stage zero before tape with an alarm
  clock.
- **A firecracker is the loudest of all and weighs almost nothing.** Noise 80 against 17 for
  NoiseTrap, weight 0.1. But it is instant: a bang of "everyone over here" versus a long 30-second
  decoy.
- **Faults in a homemade fuse.** At low skill — a higher share of failures to fire. The impact speed
  threshold for this already exists, no new systems need adding: low skill simply raises the threshold.
- **A warning in the OSD on returning live.** If the drone flies towards the pilot with an activated
  charge — the label blinks. We forbid nothing, we just say it out loud.
