# Multiplayer: what is there, what breaks, stage by stage

DVD 07.12.2026: "I want our mod to work as a whole: if it works in single player, it should work on a server too".
It has never been run on a server. Everything below is checked by tests and by reading the game's code (B42,
`projectzomboid.jar` via `javap`), not in the game.

## How networking works in B42 — what we found out

**The main rule of the game:** the server changes the world. A client changes only its own side unless the game
itself sends the change to the server. What it sends by itself and what it does not was checked in the bytecode:

| What we do | Does the game send it from the client by itself | What it means for us |
|---|---|---|
| Noise for zombies (`addSound`, `WorldSoundManager.addSound`) | **yes** (`GameClient.sendWorldSound`) | the noise of props and glass already works for everyone |
| Smash a window (`window:smashWindow()`) | **yes** (`GameClient.smashWindow`) | glass broken by a drone is broken for everyone |
| Remove an item from the floor (`transmitRemoveItemFromSquare`, `removeWorldObject`) | **no**: on a client only locally (`GameServer.RemoveItemFromMap` broadcasts it, by the object's number on the square) | the server takes it off the floor; the client does not touch it itself — otherwise the server's message would remove the wrong thing |
| Change an item in your own bag (`item:syncItemFields()`) | **yes**: wear, name, modData — the server applies them to its copy (`SyncItemFieldsPacket.processServer`) | the pack, charge, repair, painting in the bag — in one line |
| Bomb (`IsoTrap:place()`) | **no**: on a client it returns at once | the explosion has to be made on the server |
| Explosion (`IsoTrap:triggerExplosion()`) on a client | no, damage and fire are not on the server | same |
| Item onto the floor (`AddWorldInventoryItem`) | **no**: only the server broadcasts it | a dropped item and a landed drone — on the server |
| Items in the inventory (`AddItem`, `DoRemoveItem`, `setCondition`, modData) | no | actions — the way the game does them, see stage 2 |
| Starting items (`OnNewGame`) | the game gives them only on the server (`SpawnItems.lua`: `if isClient() then return end`) | the drone pilot's kit is done the same way |

Vanilla B42 actions live in `shared/TimedActions` and split into two parts: `perform()` — on the
client (animation, sound), `complete()` — on the server (items, state, `sendAddItemToContainer`,
`syncItemFields`). In single player both run. Our actions are client-only for now.

## Stages

### 0. Seeing and hearing another player's drone — done (0.5.360–0.5.362)

Model, tilt, props, painting, charge; smoothly. The server sends only to those nearby (60 squares —
10 times a second, 150 — 2 times, beyond that nothing), checks the numbers and the rate, sets the owner
itself. The network echo in F10 is a way to check it alone. Checklist N1–N5.

### 1. Explosions and the starting kit — done (this commit)

- `VFPV_Boom.lua` is now in `shared`, the server reads it too. An explosion splits into two parts:
  `VFPVBoom.show` — picture, flash, ringing, on every client nearby; `VFPVBoom.world` — the game's
  bomb, breaches, the dropped item, only on the server (in single player both run here).
- The client shows its own explosion at once and sends `boom` to the server. The server checks: the kind
  exists, no more often than every 200 ms, no farther than 40 squares from the pilot or from the place where
  their drone was in the last 15 s. Then it makes the explosion in the world and broadcasts `boom` to those
  nearby (up to 150 squares).
- The siren, alarm clock and noise maker ring for everyone nearby. Only the pilot makes the noise for zombies,
  the game passes it to the server itself. The Beeper — the same way, with the `beep` command.
- The server hands out the drone pilot's kit, the client does not.
- Checklist N6, D24.

### 2. The drone as an item on the server — in progress

**2a. Landing and picking up — done.** `server/VFPV_Thing_Server.lua`: the client says, the server does.
`up` (from the bag into the air), `lift` (from the floor into the air), `land` (onto the floor), `back` (quit
in flight — into the bag), `lost` (the drone is gone). What is in the air is recorded on the server (ModData): it
accepts a landing only for that drone of that pilot, of the same kind and no less worn; only simple values go
into modData. If it lands where the server has no squares (far from all players), the landing waits and the drone is
put down when the square appears (once a second). The client keeps a copy of the landed drone, so as to take
off before the server has put it down, and "dresses" the server's copy itself: the model does not go over the
network. The rotation of an item lying on the floor is `syncExtendedPlacement`, as in the game. In single player everything
is as before. Checklist N7.

**2b. Pack, charge, repair — done.** `VFPV_Pack`, `VFPV_Tape`, `VFPV_Craft` moved to `shared`:
on a server the assembly and disassembly recipe is run by the server (`ISHandcraftAction:complete`), which calls
them there. In a network game an action on the client does not change the item itself but asks the server
(`VFPVDrone.ask`: `pack`, `tape`, `repair`); the server checks (the drone is theirs or lies within 3 squares,
the pack is of that kind, there is no charge yet, there is scrap and a screwdriver) and does the same as in
single player with its own copies, gives and takes items (`sendAddItemToContainer`,
`sendRemoveItemFromContainer`) and says what the drone has become (`drone` → `VFPVDrone.told`): to the owner of
the bag, or to everyone nearby if it is on the floor. The client names and dresses the drone itself and sends its copy's name
to the server (`syncItemFields`). Repair over the network — one piece per click. Checklist N8.

**2c. Painting, goggles and transmitter — done.** `VFPV_Looks` in `shared`: the server paints (`paint`), only
with paints that exist, the body — only on Delivery. Goggles up and down, and the transmitter into the hands and
back, are a swap of one worn item for another: the server does it (`swap`), the way the game does a hood
(`ISClothingExtraAction:complete`: items, `sendClothing`, `syncVisuals`), and only these four pairs.
Checklist N9.

**2d. Your own drone — done.** The server writes on the drone who owns it (`fpvPilot`, the player's name) — at
takeoff and landing. Someone else's drone does not fly: the search for the nearest one skips it, it does not
take off from the bag, the server lifts it neither from the floor (`lift`) nor from the bag (`up`). You can
pick it up by hand, like any item, but fly it only after re-flashing (DVD 08.12.2026): "Re-flash to your
transmitter" in the drone's menu, 30 seconds against 3 for connecting (`ISVFPVFlash`); the server itself times
it from the start (`flash`, at least 25 s) and only then writes the new pilot. In single player — as before.
Checklist N10.

**2e. What had been forgotten — done.**
- If the pilot dies in flight, the drone falls and stays down, as when exiting with the key (`OnPlayerDeath` →
  `VFPVDroneJ.land()`). Before, on a server it vanished. Checklist N11.
- Explosion: the game itself decides whom to hurt — its bomb looks at `IsoPlayer.getSafety`, non-PvP zones and
  server settings (checked in the bytecode of `IsoTrap.drawCircleExplosion`), and the bomb's owner is the
  pilot. Our wall breaches are not made in someone else's safehouse (`SafeHouse.getSafeHouse`,
  `playerAllowed` — as with the game's sledgehammer). Fire and the bomb itself in a safehouse behave as in the
  game. Checklist N12.
- Other players' drones are dressed at once: once a second the client dresses drones on the floor within 12
  squares and in the hands and on the backs of other players (`VFPVDrone.dressNear`). Checklist N13.
- The server does not accept a drone position farther than 300 squares from the pilot (the world around a player
  is 72 squares), and an explosion is allowed only near it: before, a hacked client could name any point.
  Checklist N14.
- The drone's slots on the backpack exist only on the client — the same as in the game itself
  (`ISAttachItemHotbar:perform` attaches on the client, `complete` is empty): not a hole.

Not checked without a server: whether others see the pilot's animations (our actions are client-only) and
the transmitter on the belt while the pilot is crouched (it is removed only locally).

Stage 2 is finished in code and tests. Nothing has been checked on a real server.

### 3. Testing on a server

- DVD's test server (Germany, SSH): the mod in `Zomboid/mods`, Viewpoint and ZombieBuddy there too,
  the mod list in the server config. First one client with the echo (N5), then a second player.
- Two games on one computer — only without Steam (`-nosteam`) and with the server without Steam too;
  heavy (about 19 GB of memory), a fallback option.

### 4. Optional, later

- Drones colliding with each other.
- A marker for someone else's drone on the goggles screen.
- Capturing someone else's downed drone (Bind), jammers — already in the ROADMAP.
- Split screen (up to 4 players on one computer): `Drone`, `Quad`, `Radio` are
  singletons, only the first will be able to fly. A separate large job.

## What does not need fixing

- The prop noise for zombies and glass broken by flying through — the game passes them on itself (table above).
  The old audit entry about this has been removed.
