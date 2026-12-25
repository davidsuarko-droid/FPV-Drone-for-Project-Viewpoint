<p align="center">
  <img src="docs/github/img/header.png" alt="FPV Drone for Project Viewpoint" width="100%">
</p>

<p align="center">
  <a href="https://steamcommunity.com/sharedfiles/filedetails/?id=3857972119"><img src="https://img.shields.io/badge/Steam_Workshop-Subscribe-E85614?style=for-the-badge&logo=steam&logoColor=white" alt="Subscribe on the Steam Workshop"></a>
  <a href="https://discord.gg/bGZqRVYPtx"><img src="https://img.shields.io/badge/Discord-Join-1C0E08?style=for-the-badge&logo=discord&logoColor=white" alt="Join the Discord"></a>
</p>
<p align="center">
  <img src="https://img.shields.io/badge/Project_Zomboid-Build_42-1C0E08?style=flat-square" alt="Project Zomboid Build 42">
  <img src="https://img.shields.io/badge/status-beta-E85614?style=flat-square" alt="Beta">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-1C0E08?style=flat-square" alt="GPL-3.0"></a>
</p>

<p align="center"><i>Goggles on, radio in hand: the view leaves your character and a quadcopter takes off through Knox County, in Project Viewpoint's 3D.</i></p>

**Beta:** it flies, but expect rough edges.

<img src="docs/github/img/b1_requires.png" alt="Requires" width="100%">

- [Project Viewpoint](https://steamcommunity.com/sharedfiles/filedetails/?id=3809306528) 0.1.7+
- [ZombieBuddy](https://steamcommunity.com/sharedfiles/filedetails/?id=3619862853) 2.3.4+ — a Java mod loader

### Install

1. Subscribe to all three mods on the Workshop. Run ZombieBuddy's installer once (Step 2 on its page).
2. Enable the mods in the game and approve FPV Drone when ZombieBuddy asks. Restart the game.
3. In the game press `Delete` → **Add-ons** → **FPV Drone**, turn it on and accept. Without this step the keys do nothing. If you did it in a running game, go out to the main menu and load the game again: Viewpoint finishes connecting an add-on there.

You do this once: ordinary updates do not ask again.

<img src="docs/github/img/b2_flying.png" alt="Flying" width="100%">

- **A real radio:** RadioMaster or any EdgeTX radio in USB Joystick mode, read channel by channel — calibration, channel mapping, arm and mode switches, Betaflight rates.
- **Or the keyboard:** see the table below.
- **500 Hz flight model:** motors mixed like a flight controller, a pack that sags and runs out, cold, rain, gusting wind, ground effect, propwash. How and why: [docs/physics.md](docs/physics.md).
- **The world is solid:** walls, windows and doors are where the game keeps them. Fly through a doorway, or fast enough into glass and take the pane with you.
- **Crashes cost something:** hard hits wear the drone, water makes it worse. Mend it with a screwdriver and scrap electronics; Electrical decides how well it goes.

| Key | Action |
|---|---|
| `X` | take off / land |
| `W` `S` | forward / back |
| `A` `D` | sideways |
| `Space` / `Ctrl` | up / down |
| mouse or arrows | turn |
| left mouse button | payload |
| `F10` | the drone's screen: short guide, every key, radio setup |

<img src="docs/github/img/b3_get.png" alt="Getting a drone" width="100%">

- **Build it:** tiny whoops, a 5" and a 7" from parts, with Electrical and three magazines ("Tiny Copters You Can Build" and two harder ones).
- **Find it:** whoops in shops and among toys, rarely a 5" in a garage.
- **Start with it:** the **Drone Pilot** occupation has a 5", the goggles and the radio from day one.

<img src="docs/github/img/b4_payloads.png" alt="Payloads" width="100%">

Nothing to craft: pipe bombs, Molotovs, smoke bombs, noise makers and more, straight from the game. Tape one under a 5" or let the 7" hold it in its claw, arm it in the air, then drop it or hit something. Zombies hear the motors — a whoop makes a fine lure.

<img src="docs/github/img/b5_server.png" alt="Sandbox settings" width="100%">

Realism is on by default; turn it down towards arcade in the sandbox options, page "FPV Drone":

- **Wind:** realistic, light or off.
- **Battery drain:** realistic, slow or fast. Cold always counts — a frozen pack sags sooner.
- **Rain in the motors:** realistic, mild or off.

<img src="docs/github/img/b6_works.png" alt="Works with" width="100%">

- **Tested with** [6336 3D models for Viewpoint](https://steamcommunity.com/sharedfiles/filedetails/?id=3837839594): fly under a table, over it, under a chair, land on a sofa. Without it furniture is still solid, by the heights the game itself keeps.
- Made to work together: [OldPoint](https://steamcommunity.com/sharedfiles/filedetails/?id=3815999052), [Viewpoint Immersive Camera Motion](https://steamcommunity.com/sharedfiles/filedetails/?id=3818432217), [Deep Snow](https://steamcommunity.com/sharedfiles/filedetails/?id=3841675458), [Viewpoint Advanced Movement](https://steamcommunity.com/sharedfiles/filedetails/?id=3812702301), Project Crossed.
- **Multiplayer is experimental:** written, never tried on a real server with several pilots. Single player is the safe bet for now.

<img src="docs/github/img/b7_issues.png" alt="Known issues" width="100%">

- Fast enough, the drone can slip through a thin ring or post.
- Roofs aren't objects in the game, so the drone flies through them; indoors it is sometimes pushed up through the ceiling.
- Poles and scaffolding are flown through for now.

**Found a bug?** Post it on [Discord](https://discord.gg/bGZqRVYPtx) or [open an issue](../../issues) with what you were doing when it broke and attach `console.txt` (`C:\Users\<you>\Zomboid\console.txt` on Windows).

## Building from source

Needs JDK 21+ and the game with ZombieBuddy and Project Viewpoint installed. The build finds the game in your Steam
libraries; if it does not, set `PZ_DIR` to the game's folder.

```powershell
.\build.ps1            # build both jars and run all the tests
.\build.ps1 -Install   # also copy the mod to %USERPROFILE%\Zomboid\mods\ViewpointFPVDrone
```

How the pieces fit together: [CONTRIBUTING.md](CONTRIBUTING.md) and [docs/how-it-works.md](docs/how-it-works.md).
What works and what has been checked in the game: [CHECKLIST.md](CHECKLIST.md).

## License

GPL-3.0-or-later ([LICENSE](LICENSE)) with a linking exception ([LICENSE-EXCEPTION.md](LICENSE-EXCEPTION.md)): the mod runs inside the closed-source game and loads alongside it. No game files are included in this repository.

The models, textures, sounds and animations of the mod were made for it and are under the same license; the animation
files follow the game's skeleton (its bone names and rest pose), or the game would not play them. The pictures in
`docs/github/img` and `workshop/` are not: they show Project Zomboid, whose look belongs to The Indie Stone, its items, and some
3D models from other Workshop mods. They are here to show the mod, not for reuse.

Not affiliated with The Indie Stone, Project Viewpoint or ZombieBuddy.
