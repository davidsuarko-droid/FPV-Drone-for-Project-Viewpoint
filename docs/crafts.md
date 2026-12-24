# FPV drone crafting and loot: what exists and what to discuss

> **Outdated as to recipes, levels and loot:** since 0.5.294 [crafts-v2.md](crafts-v2.md) applies (decisions of 30.11.2026). The ID reference below is still correct.

Build 0.5.290, 28.11.2026. Below is everything that is currently in the mod, and my thoughts. Nothing
has been checked in the game yet, and all the numbers are my first estimate, feel free to change them.

Where this lives in the code, if needed:
- recipes — `mod/42/media/scripts/VFPVDrone_recipes.txt`;
- loot — `mod/42/media/lua/server/Items/VFPV_Distributions.lua`;
- what happens after crafting (without a battery, give the charge back) — `mod/42/media/lua/client/VFPV_Craft.lua`.

## The mod in short, for those not in the know

A mod for Project Zomboid (B42): FPV drones you fly in first person with goggles and a controller.
There are four drones:

| Drone | What it is | Battery |
|---|---|---|
| **Bleatley 5"** | the main, fast one; a bomb gets taped to it (kamikaze) | 4S 1300 |
| **Delivery 7"** | cargo, carries a charge in its Claw and drops it | 6S 4000 |
| **Tablas** | Tinywhoop, small and quiet, for scouting | 1S 300 |
| **PillBody** | also a Tinywhoop, a different body | 1S 300 |

Besides the drones there are goggles, a controller, batteries and four FPV modules.

## What we started from

These are decisions from ROADMAP, everything else rests on them:

- **A drone is assembled from several parts, not from a single recipe.** Real FPV is nine items, and
  that is too many for a game. So there are four parts: frame, motors (with propellers, as one item),
  camera and antenna. The flight controller, video transmitter and receiver are represented by
  scrap electronics.
- **Skill gives understanding, not permission.** You can assemble a drone from level one of
  Electrical, no level is required to craft. But the recipe itself is locked: you have to learn it
  from a magazine, research someone else's drone or reach Electrical 6.
- **It looks like 1993 but flies like a modern one.** Frames made of pipes, batteries held with tape,
  but the thrust and flight time are those of a real modern drone. So a homemade battery pack made of
  batteries is a convention, not chemistry.
- **The controller and goggles are found or made once.** They are not consumables.
- **Parts move between drones,** surviving ones can be taken off a crashed one.

## Drone assembly

Any assembly needs a screwdriver, it is not used up. The drone comes out **without a battery**, you
put it in by right-clicking the drone.

| Drone | What is used | Time | Electrical XP |
|---|---|---|---|
| Bleatley 5" | Bleatley frame, 4 5" motors, FPV camera, video antenna, 2 scrap electronics, 1 wire | 300 | 15 |
| Delivery 7" | Delivery frame, 4 7" motors, FPV camera, video antenna, 3 scrap electronics, 1 wire | 400 | 20 |
| Tablas | Tablas frame, 4 Tinywhoop motors, Tinywhoop camera, Tinywhoop antenna, 1 scrap electronics | 200 | 10 |
| PillBody | PillBody frame, 4 Tinywhoop motors, Tinywhoop camera, Tinywhoop antenna, 1 scrap electronics | 200 | 10 |

Time is in game units; for comparison, the vanilla remote controller takes 50 to make.

## Dismantling drones

Only a screwdriver is needed, no recipe has to be learned.

| Drone | What you get back |
|---|---|
| Bleatley 5" | frame, 4 motors, camera, antenna, 1 scrap electronics |
| Delivery 7" | frame, 4 motors, camera, antenna, 2 scrap electronics |
| Tablas, PillBody | frame, 4 motors, camera, antenna |

The wire is not returned. The battery, if there was one, goes to the inventory with whatever charge it
had. A taped-on bomb also goes to the inventory. Colours from the "Appearance" menu are lost on
dismantling.

## Parts

### Frames

| Frame | What is used | Tool |
|---|---|---|
| Bleatley 5" | 2 iron pipes, duct tape | screwdriver |
| Delivery 7" | 3 iron pipes, small steel sheet, duct tape | screwdriver |
| Tablas, PillBody | plastic tray or plastic cutting board, adhesive tape or duct tape | knife |

### Motors (4 at once, for one drone)

| Motors | What is used | Tool |
|---|---|---|
| 5" | 2 scrap electronics, 2 wires, 1 scrap metal | screwdriver, pliers |
| 7" | 3 scrap electronics, 2 wires, 2 scrap metal | screwdriver, pliers |
| Tinywhoop | 1 scrap electronics, 1 wire | pliers |

### Cameras and antennas

| Part | What is used | Tool |
|---|---|---|
| FPV camera, Tinywhoop camera | camera or disposable camera, 1 scrap electronics | screwdriver |
| Video antenna (5" and 7") | wire (electrical wire or plain wire), 1 scrap electronics | pliers |
| Tinywhoop antenna (one for Tablas and PillBody) | wire | pliers |

## Batteries, controller, goggles

The Tinywhoop flies on an ordinary game battery (DVD 04.12.2026). The 5" and 7" batteries are built
from ordinary batteries and **come out empty**: the game's car battery charger charges them, like a car
battery (right-click the charger on the floor → connect, turn on, electricity is needed).

| What | What is used | Tool |
|---|---|---|
| 5" battery (4S) | 4 batteries, wire, duct tape | — |
| 7" battery (6S) | 6 batteries, wire, duct tape | — |
| Controller | TV remote (or a homemade vanilla remote controller V1–V3), radio transmitter, 2 scrap electronics | screwdriver |
| Goggles | ski, swimming or safety goggles, radio receiver, 2 scrap electronics, duct tape | screwdriver |

FPV modules (green, yellow, red, blue) cannot be crafted, they can only be found.

## How recipes are unlocked

Dismantling is open to everyone. Everything else is locked and is unlocked in one of three ways:

- **The "Tiny Copters You Can Build" magazine** teaches all the recipes at once.
- **"Research" a found drone** (the vanilla right-click button) unlocks assembly of that particular
  drone, its frame, motors, camera, antenna and battery.
- **Electrical 6** unlocks the recipes by itself.

## Loot

Added to vanilla loot lists, next to what is already there. For scale: the vanilla remote controller
in an electronics store has weight 20, the electronics magazine on a rack 8. The bigger the weight,
the more often it turns up. The loot rarity slider in the world settings affects our things too.

| Where | What and with what weight |
|---|---|
| Electronics store, miscellaneous shelves | 5" batteries 4, 7" 2; 5" and whoop motors 3 each, 7" 1; FPV camera 3, Tinywhoop camera 2; video antenna 3, Tinywhoop antenna 2; frames: Bleatley 1, whoops 0.5 each, Delivery 0.3; controller 2, goggles 2; modules 1 each; finished drones: Tablas 1, PillBody 1, Bleatley 0.5, Delivery 0.2 |
| Electronics shelves in stores and in Gigamart | Tablas 1, PillBody 1, 5" battery 2, controller 1, goggles 1 |
| Electronics crates | 5" and whoop motors 2 each, 7" 1; FPV camera 2; video antenna 2; 5" batteries 2, 7" 1 |
| Tools in garages | Bleatley 0.3, Bleatley frame 0.5, 5" motors 0.5, 5" battery 1, controller 0.3, goggles 0.3, magazine 0.5 |
| Toy crates and toys in Gigamart | Tablas 1, PillBody 1 |
| Magazines in the electronics store | magazine 4 |
| Bookstore hobby section | magazine 2 |
| Mixed magazine racks | magazine 0.5 |

## What I find debatable myself

1. **Any batteries are accepted, even dead ones.** We could require at least partly charged ones, but
   the pack comes out empty anyway, so there is not much point.
2. **The whoop antenna is made of a single wire.** Too cheap, but the part is tiny too.
3. **Motors are almost free.** There is a lot of scrap electronics in the game, and four 5" motors
   cost 2 scrap, 2 wires and a piece of scrap metal. We could add something rare, for example magnets
   from speakers.
4. **The controller requires a radio transmitter.** You get one by dismantling walkie-talkies, and
   early in the game you may not have it. That is good if the controller should be a goal, and bad if
   you want to fly straight away.
5. **The goggles require a radio receiver.** A similar story, but a receiver is easier to find.
6. **The 5" frames made of pipes are heavy.** Two iron pipes weigh 3 kg, while the frame is 0.25 kg.
   We could take aluminum scrap or wire.
7. **There is no Electrical level requirement at all.** That is intended ("skill is understanding, not
   permission"), but then the recipe can be made right after reading the magazine.
8. **The magazine unlocks everything at once.** It could be split in two: "whoops" and "5"/7"".
9. **Finished drones in stores.** If they turn up often, crafting loses its point. Right now they are
   rare.
10. **Broken parts.** Right now a part is always intact. Wear, bent propellers and repair are deferred
    until after release.

## What is not yet done around crafting

- A magazine icon and model of our own (currently vanilla).
- A part description that grows with skill: at low Electrical "a little motor", at high what it gives
  to thrust (an idea from ROADMAP, not in the code).
- Taking surviving parts off a crashed drone: currently a drone stays a whole item after a crash.

## Reference: items and their IDs

To discuss recipes you need to know what there is in the game at all. Below are our items and the
vanilla ones it makes sense to make something from. The ID is what goes into a recipe
(`Base.ElectronicsScrap`), the name is what the item is called in the English game. The lists are
dumped from the files of the installed game (Build 42), so all IDs are real.

### Where to look yourself

- **All vanilla items:** `ProjectZomboid/media/scripts/generated/items/*.txt` in the game folder
  (Steam → right-click the game → Manage → Browse local files). Each item there is a block
  `item ItemName { ... }` with weight, category and tags.
- **Vanilla recipes:** `media/scripts/generated/recipes/*.txt`, for example electrics in
  `recipes_electrical.txt`, remotes and traps in `recipes_traps.txt`. Handy for seeing how the game
  itself balances similar things.
- **English names:** `media/lua/shared/Translate/EN/ItemName.json`.
- **Loot lists:** `media/lua/server/Items/ProceduralDistributions.lua`, each list is
  `ListName = { items = { "Item", weight, ... } }`.
- **In the game:** in debug mode (launch option `-debug`) there is an "Items List" menu with all
  items, search and a "give" button.
- **Wiki:** pzwiki.net, the Items section (but it may lag behind Build 42).

### Our items

| ID | In-game name | Weight, kg |
|---|---|---|
| `Base.VFPVGoggles` | FPV Goggles | 0.4 |
| `Base.VFPVController` | FPV Controller | 0.7 |
| `Base.VFPVTablas` | Tinywhoop Tablas | 0.05 |
| `Base.VFPVPillBody` | Tinywhoop PillBody | 0.05 |
| `Base.VFPVModuleGreen` | FPV Module (Green) | 0.02 |
| `Base.VFPVModuleYellow` | FPV Module (Yellow) | 0.02 |
| `Base.VFPVModuleRed` | FPV Module (Red) | 0.02 |
| `Base.VFPVModuleBlue` | FPV Module (Blue) | 0.02 |
| `Base.VFPVPack5` | 5" Drone Battery (4S 1300) | 0.2 |
| `Base.VFPVPack7` | Delivery 7" Battery (6S 4000) | 0.6 |
| `Base.VFPVBleatley` | Bleatley 5" Drone | 0.65 |
| `Base.VFPVMagazine` | Tiny Copters You Can Build | 0.5 |
| `Base.VFPVDelivery7` | Delivery 7" Drone | 1.4 |
| `Base.VFPVMotor5` | Electric Motor | 0.03 |
| `Base.VFPVMotor7` | 7" Motor (old) | 0.05 |
| `Base.VFPVMotorWhoop` | Tinywhoop Motor | 0.01 |
| `Base.VFPVCamera` | FPV Camera | 0.02 |
| `Base.VFPVCameraWhoop` | Tinywhoop Camera | 0.01 |
| `Base.VFPVAntenna` | Video Antenna | 0.01 |
| `Base.VFPVAntennaWhoop` | Tinywhoop Antenna | 0.01 |
| `Base.VFPVFrameBleatley` | Bleatley Frame | 0.25 |
| `Base.VFPVFrameDelivery7` | Delivery 7" Frame | 0.5 |
| `Base.VFPVFrameTablas` | Tablas Frame | 0.02 |
| `Base.VFPVFramePillBody` | PillBody Frame | 0.02 |


### Vanilla loot lists we put things into

`ElectronicStoreMisc` (electronics store, miscellaneous), `StoreShelfElectronics` (electronics
shelves in stores), `GigamartHouseElectronics` (electronics in Gigamart), `CrateElectronics`
(electronics crates), `GarageTools` (tools in garages), `CrateToys` and `GigamartToys` (toys),
`ElectronicStoreMagazines` (magazines in the electronics store), `BookstoreHobbies` (bookstore hobby
section), `MagazineRackMixed` (magazine racks). There are hundreds of other lists in the game: army
storage (`ArmyStorageElectronics`), computer stores (`ElectronicStoreComputers`), radio store
(`ElectronicStoreHAMRadio`) and so on — their names are in `ProceduralDistributions.lua`.

### Vanilla items to craft from

#### Electronics (category Electronics, without light bulbs and generators)

| ID | In-game name | Weight, kg | Tags |
|---|---|---|---|
| `Base.Battery` | Battery | 0.1 |  |
| `Base.HairDryer` | Hair Dryer | 1.0 | miscelectronic |
| `Base.CordlessPhone` | Cordless Phone | 1.0 | miscelectronic |
| `Base.Earbuds` | Earbuds | 0.1 | miscelectronic |
| `Base.Headphones` | Headphones | 0.3 | miscelectronic |
| `Base.HomeAlarm` | Home Alarm | 1.0 |  |
| `Base.Pager` | Pager | 0.1 | miscelectronic |
| `Base.Remote` | TV Remote | 0.5 | tvremote |
| `Base.Speaker` | Speaker | 1.5 |  |
| `Base.VideoGame` | Handheld Game Console | 0.8 | miscelectronic |
| `Base.Amplifier` | Amplifier | 0.3 |  |
| `Base.BatteryBox` | Box of Batteries | 1.0 |  |
| `Base.ElectricWire` | Electrical Wire | 0.1 |  |
| `Base.ElectronicsScrap` | Scrap Electronics | 0.1 |  |
| `Base.MotionSensor` | Motion Sensor | 0.3 |  |
| `Base.RadioReceiver` | Radio Receiver | 0.1 |  |
| `Base.RadioTransmitter` | Radio Transmitter | 0.1 |  |
| `Base.Receiver` | Receiver | 0.1 |  |
| `Base.RemoteCraftedV1` | Remote Controller (Short-Range) | 0.4 |  |
| `Base.RemoteCraftedV2` | Remote Controller (Medium-Range) | 0.4 |  |
| `Base.RemoteCraftedV3` | Remote Controller (Long-Range) | 0.4 |  |
| `Base.TimerCrafted` | Timer - Crafted | 0.5 |  |
| `Base.TriggerCrafted` | Crafted Trigger | 0.2 |  |
| `Base.ScannerModule` | Scanner Module | 0.1 |  |
| `Base.Microphone` | Microphone | 0.5 | miscelectronic |
| `Base.PowerBar` | Power Bar | 2.0 |  |
| `Base.HairIron` | Hair Iron | 1.0 | miscelectronic |
| `Base.CDplayer` | CD Player | 0.8 | usesbattery |

#### Cameras, goggles, walkie-talkies, radios outside the Electronics category

| ID | In-game name | Weight, kg | Tags |
|---|---|---|---|
| `Base.Glasses_SafetyGoggles` | Safety Goggles | 0.1 |  |
| `Base.Glasses_Shooting` | Shooting Glasses | 0.1 |  |
| `Base.Glasses_SkiGoggles` | Ski Goggles | 0.1 |  |
| `Base.Glasses_SwimmingGoggles` | Swimming Goggles | 0.1 |  |
| `Base.Glasses_OldWeldingGoggles` | Old Welding Goggles | 0.1 | weldingmask |
| `Base.Camera` | Camera | 0.8 | camera |
| `Base.CameraDisposable` | Disposable Camera | 0.5 | camera |
| `Base.CameraExpensive` | High-end Camera | 0.8 | camera |
| `Base.WalkieTalkie1` | Toys-R-Mine Walkie Talkie | 1.0 | usesbattery |
| `Base.WalkieTalkie2` | ValuTech Walkie Talkie | 1.0 | usesbattery |
| `Base.WalkieTalkie3` | Premium Tech. Walkie Talkie | 1.0 | usesbattery |
| `Base.WalkieTalkie4` | Tactical Walkie Talkie | 1.25 | usesbattery |
| `Base.WalkieTalkie5` | US Army Walkie Talkie | 1.5 | usesbattery |
| `Base.WalkieTalkieMakeShift` | Makeshift Walkie Talkie | 5.0 | usesbattery |
| `Base.ManPackRadio` | US ARMY COMM. Manpack Radio | 15.0 | usesbattery;wearable |
| `Base.HamRadio1` | Premium Technologies Ham Radio | 15.0 | usesbattery |
| `Base.HamRadio2` | US ARMY COMM. Ham Radio | 15.0 | usesbattery |
| `Base.HamRadioMakeShift` | Makeshift Ham Radio | 15.0 | usesbattery |
| `Base.RadioBlack` | ValuTech Radio | 1.5 | usesbattery |
| `Base.RadioMakeShift` | Makeshift Radio | 1.5 | usesbattery |
| `Base.RadioRed` | Premium Technologies Radio | 1.5 | usesbattery |

#### Materials and junk: metal, wires, tapes, glue, plastic

| ID | In-game name | Weight, kg | Tags |
|---|---|---|---|
| `Base.Woodglue` | Wood Glue | 1.0 | glue |
| `Base.DuctTape` | Duct Tape | 0.5 | tape;inferiorbinding;simpleweaponbinding |
| `Base.Epoxy` | Epoxy | 0.5 | epoxy |
| `Base.Glue` | Glue | 0.5 | glue |
| `Base.Wire` | Wire | 1.0 | wire |
| `Base.CopperSheet` | Copper Sheet | 2.0 |  |
| `Base.SmallCopperSheet` | Copper Sheet - Small | 0.5 |  |
| `Base.CopperScrap` | Copper Scrap | 0.5 |  |
| `Base.AluminumScrap` | Aluminum Scrap | 0.5 | scrapaluminum |
| `Base.BrassScrap` | Brass Scrap | 0.5 |  |
| `Base.IronScrap` | Iron Scrap | 0.5 | smeltableironsmall |
| `Base.SteelScrap` | Steel Scrap | 0.5 | smeltablesteelsmall |
| `Base.Screws` | Screws | 0.05 |  |
| `Base.ScrewsBox` | Box of Screws | 2.0 |  |
| `Base.ScrewsCarton` | Carton of Screws | 20.0 |  |
| `Base.Pipe` | Plastic Pipe | 1.0 |  |
| `Base.DuctTapeBox` | Box of Duct Tape | 5.0 |  |
| `Base.BarbedWire` | Barbed Wire | 1.0 |  |
| `Base.BarbedWireStack` | Barbed Wire Bundle | 10.0 |  |
| `Base.WireStack` | Wire Bundle | 10.0 |  |
| `Base.PlasticTray` | Plastic Tray | 1.0 | isfirefuel |
| `Base.ScrapMetal` | Scrap Metal | 1.0 | smeltableironsmall |
| `Base.SmallSheetMetal` | Steel Sheet - Small | 0.5 | smeltablesteelsmall;smallsheetmetal |
| `Base.Aluminum` | Aluminum Foil | 0.1 | aluminum |
| `Base.AluminumFragments` | Aluminum Fragments | 0.1 | aluminum |
| `Base.RubberBand` | Rubber Band | 0.1 | fitswallet |
| `Base.Scotchtape` | Adhesive Tape | 0.3 | tape |
| `Base.AdhesiveTapeBox` | Box of Adhesive Tape | 3.0 |  |
| `Base.LeadPipe` | Lead Pipe | 1.5 | nomaintenancexp;killanimal |
| `Base.MetalBar` | Steel Rod | 1.5 | nomaintenancexp;killanimal;smeltablesteelmediumplus |
| `Base.MetalPipe` | Iron Pipe | 1.5 | nomaintenancexp;killanimal;smeltableironmediumplus |
| `Base.MetalPipe_Broken` | Broken Iron Pipe | 1.0 | nomaintenancexp;killanimal;smeltableironmedium |
| `Base.SteelBarHalf` | Steel Bar Half | 1.0 | steelmaterial;barstockhalf;nomaintenancexp;smeltablesteelmedium |
| `Base.SteelRodHalf` | Steel Rod Half | 0.75 | steelmaterial;nomaintenancexp;smeltablesteelsmall |
| `Base.SteelBar` | Steel Bar | 2.0 | steelmaterial;barstock;nomaintenancexp;smeltablesteellarge |

#### Tools: recipe tags

In a recipe a tool is written as a tag, for example `item 1 tags[base:screwdriver] mode:keep` — any item with that tag fits, and it is not used up.

| Tag | How many items | Examples |
|---|---|---|
| `base:screwdriver` | 5 | Handiknife (`Handiknife`), Multitool (`Multitool`), Screwdriver (`Screwdriver`), Screwdriver (`Screwdriver_Old`) |
| `base:pliers` | 3 | Metalworking Pliers (`MetalworkingPliers`), Pliers (`Pliers`), Multitool (`Multitool`) |
| `base:sharpknife` | 29 | Straight Razor (`StraightRazor`), Sharp Flint Flake (`SharpedStone`), Machete (`Machete`), Scrap Metal Chopper (`Machete_Crude`) |
| `base:scissors` | 5 | Medical Shears (`ScissorsBluntMedical`), Safety Scissors (`ScissorsBlunt`), Multitool (`Multitool`), Scissors (`Scissors`) |
| `base:saw` | 3 | Simple Wood Saw (`CrudeSaw`), Wood Saw (`GardenSaw`), Hacksaw (`Saw`) |
| `base:smallsaw` | 1 | Small Hacksaw (`SmallSaw`) |
| `base:hammer` | 6 | Ball-peen Hammer (`BallPeenHammer`), Ball-peen Hammer (`BallPeenHammerForged`), Claw Hammer (`Hammer`), Claw Hammer (`HammerForged`) |
| `base:wrench` | 2 | Ratchet Wrench (`Ratchet`), Wrench (`Wrench`) |
| `base:blowtorch` | 1 | Welding Torch (`BlowTorch`) |
| `base:weldingmask` | 2 | Old Welding Goggles (`Glasses_OldWeldingGoggles`), Welder Mask (`WeldingMask`) |

#### Explosives (what can be taped to a drone)

| ID | In-game name | Weight, kg | Tags |
|---|---|---|---|
| `Base.Aerosolbomb` | Aerosol Bomb | 1.5 |  |
| `Base.AerosolbombRemote` | Remote Aerosol Bomb | 1.5 |  |
| `Base.AerosolbombSensorV1` | Aerosol Bomb with Short-Range Sensor | 1.5 |  |
| `Base.AerosolbombSensorV2` | Aerosol Bomb with Medium-Range Sensor | 1.5 |  |
| `Base.AerosolbombSensorV3` | Aerosol Bomb with Long-Range Sensor | 1.5 |  |
| `Base.AerosolbombTriggered` | Aerosol Bomb with Timer | 1.5 |  |
| `Base.FlameTrap` | Fire Bomb | 1.5 |  |
| `Base.FlameTrapRemote` | Remote Fire Bomb | 1.5 |  |
| `Base.FlameTrapSensorV1` | Fire Bomb with Short-Range Sensor | 1.5 |  |
| `Base.FlameTrapSensorV2` | Fire Bomb with Medium-Range Sensor | 1.5 |  |
| `Base.FlameTrapSensorV3` | Fire Bomb with Long-Range Sensor | 1.5 |  |
| `Base.FlameTrapTriggered` | Fire Bomb with Timer | 1.5 |  |
| `Base.NoiseTrap` | Noise Maker | 1.5 |  |
| `Base.NoiseTrapRemote` | Remote Noise Generator | 1.5 |  |
| `Base.NoiseTrapSensorV1` | Noise Generator with Short-Range Sensor | 1.5 |  |
| `Base.NoiseTrapSensorV2` | Noise Generator with Medium-Range Sensor | 1.5 |  |
| `Base.NoiseTrapSensorV3` | Noise Generator with Long-Range Sensor | 1.5 |  |
| `Base.NoiseTrapTriggered` | Noise Generator with Timer | 1.5 |  |
| `Base.PipeBomb` | Pipe Bomb | 1.5 |  |
| `Base.PipeBombRemote` | Remote Pipe Bomb | 1.5 |  |
| `Base.PipeBombSensorV1` | Pipe Bomb with Short-Range Sensor | 1.5 |  |
| `Base.PipeBombSensorV2` | Pipe Bomb with Medium-Range Sensor | 1.5 |  |
| `Base.PipeBombSensorV3` | Pipe Bomb with Long-Range Sensor | 1.5 |  |
| `Base.PipeBombTriggered` | Pipe Bomb with Timer | 1.5 |  |
| `Base.SmokeBomb` | Smoke Bomb | 1.5 |  |
| `Base.SmokeBombRemote` | Remote Smoke Bomb | 1.5 |  |
| `Base.SmokeBombSensorV1` | Smoke Bomb with Short-Range Sensor | 1.5 |  |
| `Base.SmokeBombSensorV2` | Smoke Bomb with Medium-Range Sensor | 1.5 |  |
| `Base.SmokeBombSensorV3` | Smoke Bomb with Long-Range Sensor | 1.5 |  |
| `Base.SmokeBombTriggered` | Smoke Bomb with Timer | 1.5 |  |
| `Base.Firecracker` | Firecrackers | 0.1 |  |
| `Base.Firecracker_Crafted` | Firecracker - Crafted | 0.1 |  |
| `Base.Molotov` | Molotov Cocktail | 1.5 |  |
