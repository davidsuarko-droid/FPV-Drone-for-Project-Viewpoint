# How to check the mod in 5 minutes

1. `.\build.ps1 -Install` puts the mod into `%USERPROFILE%\Zomboid\mods\ViewpointFPVDrone`. Close the game first.
2. Copy `tools\FPV Drone Test.cfg` into `%USERPROFILE%\Zomboid\Sandbox Presets`: no zombies, start at noon,
   the bench in F10 is on.
3. Start the game, enable **FPV Drone for Project Viewpoint** together with ZombieBuddy and Viewpoint, approve it when
   ZombieBuddy asks, and restart the game.
4. New game → Sandbox → preset **FPV Drone Test**, a spawn point out in the open.
5. `Delete` → **Add-ons** → **FPV Drone** → turn it on and accept. Needed only once.

## First flight

| Step | What to do |
|---|---|
| 1 | Take a drone, goggles, a transmitter and a charged pack: the "Drone Pilot" occupation or the bench (`F10`). |
| 2 | With a transmitter: `F10` → CONTROLS, bind the channels and go through calibration. Without a transmitter nothing needs setting up. |
| 3 | `X` — takeoff. Keyboard: `W A S D` — movement, `Space` / `Ctrl` — up and down, mouse or arrows — turning. |
| 4 | With a transmitter: arm with a switch or by holding the throttle down for half a second; hover is at about a third of the throttle. `F7` — flight mode. |
| 5 | `X` again — landing and return to the character. |

What to check and what has already been checked is in [CHECKLIST.md](CHECKLIST.md).

## If something is wrong

```powershell
Select-String -Path "$env:USERPROFILE\Zomboid\console.txt" -Pattern "FPVDrone|fpv-drone" | Select-Object -Last 40
```

| Symptom | Where to look |
|---|---|
| The keys do nothing, `X` shows a hint | the addon is not switched on: step 5 |
| No `[FPVDrone]` in the log | the mod is not enabled or was not approved in ZombieBuddy |
| Strange flight | attach `Zomboid\fpv-flight.csv`: the last flight is there, `-1`…`-4` hold the four before it |
