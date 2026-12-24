# FPV drone crafting, version 2: what we change

A supplement to `crafts.md` (build 0.5.290). The outcome of the discussion of 30.11.2026. Everything
not here stays as in `crafts.md`.

Tags in square brackets:
- [yes] — the maintainer's decision;
- [proposed] — proposed in the discussion, the maintainer did not object; can be done, but the numbers get corrected after testing;
- [check] — not verified in the game code, the developer verifies it themselves before implementing.

The vanilla item IDs and loot weights below are taken from the files of the installed game (B42,
`media/scripts/generated/items`, `media/lua/server/Items/ProceduralDistributions.lua`).

## 1. General decisions

- [yes] Controls and physics are close to real FPV, so that the player builds a real piloting skill.
  This replaces the old note "junk drones are deliberately weaker".
- [yes] Crafting is tied to Electrical levels: whoops first, then the 5", then the Delivery. The goal:
  give Electrical a point after level 5, where vanilla gives almost nothing new.
- [yes] Flight first, then bombs. A kamikaze is not a separate drone but a bomb on a 5". Kamikaze
  balance rests on price: the drone burns up with the bomb, and a 5" costs a noticeable amount (an
  evening's outing, not a week's grind). The Delivery is reusable, so it comes last.
- [yes] Recipes repeat the canonical look of the drones: Bleatley from a bleach bottle and pipes,
  whoops from pill bottles and wire, the camera from a flashlight, the battery pack from batteries
  held by duct tape with a rubber band.
- [yes] Colours and propellers are not crafting, only the "Appearance" menu, as now.
- [proposed] The controller and goggles are not lost when the drone explodes, only the drone itself
  with its battery blows up.

## 2. Unlocking recipes (modelled on the vanilla detonator)

The vanilla sample, `recipes_traps.txt`, `MakeRemoteControllerV1`:
`NeedToBeLearn = true`, `SkillRequired = Electricity:2`, `AutoLearnAny = Electricity:8`,
`xpAward = Electricity:6`. We do the same. [yes: the scheme "magazine + minimum level + unlocks by
itself at a high level"]

[yes] Instead of one magazine, three: basic, advanced and secret.

| What | Minimum Electrical | Unlocked by | Unlocks by itself at |
|---|---|---|---|
| Tablas, PillBody and their parts | 1 | basic magazine (common) | 3 |
| Bleatley 5" and its parts, the motor from a hair dryer | 3 | advanced magazine (medium) | 6 |
| Delivery 7" and its parts | 5 | secret magazine (rare) | 8 |

A magazine only teaches the recipe, the level is still needed: found the secret magazine early —
wait for Electrical 5. The developer invents the magazine titles in the spirit of 1993. "Research" on
a found drone unlocks its recipes, as now, but the minimum level is still needed. Dismantling drones
is open to everyone, as now.

## 3. Motors

- [yes] A motor is a separate item. The main source is a hair dryer.
- [yes] A new recipe "Take the Motor Out of a Hair Dryer": screwdriver (keep), 1 `Base.HairDryer` → 2
  motors, 1 scrap electronics, a little Electrical XP. Model it on the vanilla
  `DismantleMiscElectronics` (`recipes_electrical.txt`, `xpAward = Electricity:2`). Minimum level as
  for the Bleatley.
- [proposed] One common motor for 5" and 7" (currently this is `VFPVMotor5`; it can be renamed to
  "Electric Motor"). `VFPVMotor7` is then not needed; the developer decides whether to remove it or
  keep it for save compatibility.
- [proposed] Whoop motors (`VFPVMotorWhoop`, 4 pcs) — dismantling 1 pager or 1 CD player
  (`Base.Pager`, `Base.CDplayer`). The pager is rare (total loot weight 43), so a substitute is needed.
- The hair dryer turns up at a medium rate (total weight 235, 17 lists), in vanilla it is good for
  nothing.

## 4. Recipes

Time and XP are as in `crafts.md`, unless said otherwise.

### Tablas and PillBody

| Part | What is used | Tool |
|---|---|---|
| Tablas frame | 1 `Base.Pills` (painkillers), `Base.Wire` (wire for the prop guard, part of it), duct tape | pliers |
| PillBody frame | 1 `Base.PillsAntiDep`, `Base.Wire` (part), duct tape | pliers |
| 4 whoop motors | 1 `Base.Pager` or 1 `Base.CDplayer`, 1 `Base.ElectricWire` | screwdriver |
| Whoop camera | 1 `Base.PenLight` or 1 `Base.CameraDisposable`, 1 scrap electronics | screwdriver |
| Whoop antenna | 1 wire | pliers |
| 1S battery | 1 `Base.Battery`, duct tape | — |
| Assembly | as in `crafts.md` | screwdriver |

[yes] We make the Tablas from painkillers (`Pills`). There are a great many of them in the game, so
they are exactly "common and cheap", as a whoop part should be. `Pills` and `PillsAntiDep` are
consumables (`drainable`), no empty bottle is left, the recipe eats the pack with whatever remains.
The fact that in the game painkillers look like a pack while the drone is made from a bottle we cover
with a line in the recipe or frame description, for example "Poured the pills out, used the bottle for
the frame".

### Bleatley 5"

| Part | What is used | Tool |
|---|---|---|
| Frame | 1 empty `Base.Bleach`, 2 `Base.MetalPipe`, duct tape | screwdriver |
| 4 motors | 2 hair dryers via the dismantling recipe (section 3) | — |
| Camera | 1 `Base.HandTorch` (housing), 1 camera of any kind (`Camera`, `CameraDisposable`, `CameraExpensive`), 1 scrap electronics | screwdriver |
| Antenna | 1 wire, 1 scrap electronics | pliers |
| 4S battery | 4 `Base.Battery`, 1 `Base.RubberBand`, duct tape | — |
| Assembly | frame, 4 motors, camera, antenna, 2 scrap electronics, 1 wire | screwdriver |

Total for one 5": 2 hair dryers, a bottle, 2 pipes, a flashlight, a camera, about 4 scrap, about 3
wires, 4 batteries, a rubber band, duct tape. Nothing rare, but you have to gather from several
houses. [proposed]

[check] `Bleach` in B42 is a container with liquid (`component FluidContainer`). Vanilla recipes have
the flag `flags[IsEmpty]` (for example, `recipes_baking.txt`), but there it is on baking trays. Check
whether it works on a bottle with liquid. If not — accept any bottle and pour out the contents, or
drop the emptiness requirement.

### Delivery 7"

| Part | What is used | Tool |
|---|---|---|
| Frame | 3 `Base.MetalPipe`, 1 `Base.SmallSheetMetal`, duct tape | screwdriver |
| 4 motors | the same motors from a hair dryer (2 hair dryers) + 1 `Base.Speaker` (magnets) in assembly | — |
| Camera | as for the 5" | screwdriver |
| Antenna | 1 `Base.RadioTransmitter`, 1 wire | pliers |
| 6S battery | 6 `Base.Battery`, 1 `Base.RubberBand`, duct tape | — |
| Assembly | as in `crafts.md`, plus 1 speaker | screwdriver |

The radio transmitter is rare (total weight 74) — one more natural brake on the Delivery. [proposed]

### Controller, goggles, station

No changes, as in `crafts.md`.

## 5. Loot

- [proposed] Remove finished Bleatley and Delivery from electronics stores (`ElectronicStoreMisc`):
  these are homemade, they were not sold in 1993. Leave them occasionally in `GarageTools`.
- [proposed] Keep whoops among toys (`CrateToys`, `GigamartToys`): toy helicopters in 1993 are
  plausible.
- [proposed] Reduce ready-made motors in stores, since the main source is now the hair dryer.
- [yes] Magazines: basic — where the magazine is now, with the same weight; advanced — 2–3 times
  rarer; secret — noticeably rarer than the advanced one. [proposed: the developer picks the exact
  weights]

## 6. Electrical XP

[yes] We give XP for what is done by hand. Flight itself gives no Electrical XP: flight trains the
player's skill, not the character's. We take the scale from vanilla: repairing a generator gives 5 XP
for each piece of scrap electronics. The developer picks the exact numbers.

| Action | How much XP |
|---|---|
| Dismantling a hair dryer, pager, CD player | a little, like vanilla electronics dismantling (`xpAward = Electricity:2`) |
| Assembling parts (frame, camera, antenna) | a little |
| Assembling a battery | a tiny bit, it is a frequent action |
| Assembling a drone | whoop little, 5" medium, Delivery the most |
| Repairing a drone | the main constant source, 5 for each piece of scrap (section 7) |

## 7. Simple repair before release

[yes] A drone's condition drops after flights and crashes (we keep wear gentle).
[yes] Repair: right-click the drone in the inventory → "Repair". Needs a screwdriver (keep) and
scrap electronics (`Base.ElectronicsScrap`). Each piece of scrap restores part of the condition, about
10%, and gives about 5 Electrical XP. Modelled on the vanilla generator repair.
[yes] Tie to the skill: the higher Electrical, the more one piece of scrap repairs (for example, 10%
at a low level and up to 20% at a high one; the developer picks the numbers).
[yes] The Maintenance skill is not needed for repair. It does the same as with weapons in vanilla:
the higher it is, the slower the drone wears out from flights.

## 8. What we do not do before release

[yes] A detailed part system: a drone inspection window like the car's, the condition of each part
(for example, left front motor 100%), removing and replacing parts without recrafting the whole drone,
repair of each part with Electrical XP. This is the first update after release.

Also after release: part quality (bad, standard, good propellers and batteries), cartridges by level,
removing parts from a crashed drone, GPS hover for the whoop.

## 9. How the maintainer can check this

The game has to be launched with the `-debug` option. Debug mode has the "Items List" menu (give an
item) and a skills window (set the Electrical level). The developer adds to the mod, if not there yet,
a debug button "Give crafting kit" for each drone, so as not to search for items by hand.

Note in the test log: what you checked, yes/no, what you saw.

1. New character, Electrical 0. Take the basic magazine. The whoop recipe is visible but cannot be
   made while Electrical is below 1. Expected: the recipe is greyed out with a note about the skill.
2. Electrical 1. Give the Tablas kit. Assemble step by step: frame, motors from a pager, camera,
   antenna, battery, assembly. Expected: every part gets made, Electrical grows, the drone is without
   a battery, the battery is empty.
3. The same with a CD player instead of a pager and with the PillBody.
4. Electrical 2 without the advanced magazine. The 5" recipe is unavailable. Set Electrical 6 without
   a magazine. Expected: the 5" recipe unlocked by itself.
5. Take apart a hair dryer. Expected: 2 motors, 1 scrap, a little Electrical XP.
6. Assemble a whole Bleatley. Separately check the bleach bottle: whether a full bottle is accepted or
   not (see section 4).
7. Electrical 3 with the secret magazine: the Delivery is unavailable. Electrical 5 with the secret
   magazine: available. Electrical 8 without a magazine: unlocked by itself. The advanced magazine
   does not unlock the Delivery.
8. Assemble a Delivery, check the radio transmitter and the speaker.
9. Kamikaze: tape a bomb to a 5", blow it up. Expected: the drone with its battery is gone, the
   controller and goggles remain.
10. Dismantle every drone. Expected: parts as in `crafts.md`, the motors come back.
11. Loot: in debug mode open several electronics stores and garages. Expected: no finished 5" and 7"
    in stores, magazines turn up.
12. Wear: fly the 5" for several batteries and crash a couple of times. Expected: the drone's
    condition drops, and gently, without falling apart at once. With high Maintenance it drops slower.
13. Repair at Electrical 1: right-click the drone → "Repair" with a screwdriver and scrap. Expected:
    one piece of scrap gives about 10% condition and Electrical XP. At high Electrical one piece
    repairs more. Without a screwdriver or without scrap the entry is unavailable.
14. XP: assemble one drone of each kind and compare the Electrical gain. Expected: the Delivery gives
    the most, the whoop the least, flight gives no Electrical XP.
15. Multiplayer: the same on a server with a friend. Recipes are visible, crafting and repair go
    through, items and drone condition are the same for both.

## 10. Open questions

None. [yes] Two hair dryers per 5" (one dryer gives 2 motors) and three magazines are decided. If
during testing something turns out too expensive or too cheap, only the numbers change.
