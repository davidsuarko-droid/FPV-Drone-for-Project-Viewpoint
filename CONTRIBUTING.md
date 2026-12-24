# How everything works here and how to change it

If you are reading this, you either want to fix one thing or to build something of your own on top.
Both are intended. This file is so that you do not have to read all the code before you know where to
make your change.

## What this is

The mod lets you fly a real racing quadcopter inside Project Zomboid. Control comes from
real radio gear (RadioMaster or any EdgeTX radio in USB joystick mode), the picture is drawn
through Project Viewpoint, and everything is loaded by the ZombieBuddy patcher. Without a radio you fly from
the keyboard — it is worse, but it works.

The physics is not decorative: thrust grows as the square of throttle, the props create drag in
the plane of the discs, yaw is taken from the torque of the props and not from a thrust difference, motors heat up,
the pack sags under load and does not recover at once.

## Three rules that hold up everything else

They are worth reading before you write anything.

**1. `src/fpv/Quad.java` does not know about the game.** Not a single `zombie.*` import, not a single call
to the world. It is pure physics, and that is why it can be run in a test in a millisecond. If you need something from
the game, have something outside put it into a field.

**2. Only Lua queries the world, and only on the game thread.** The engine does not forgive calls to
`IsoGridSquare` from just anywhere. All work with the world lives in `mod/42/media/lua/client/`.

**3. Lua decides nothing — it reports facts.** This rule came at a high price. When the
decisions lived in Lua, they could not be checked by a test (a test does not launch the game), and in one evening
five of them silently stopped working: glass stopped breaking, the wall under a window became
passable, the drone fell through a staircase. Now Lua looks at a square and reports what it
saw — whether there is a window, whether the glass is whole, whether you can climb over, how tall the furniture is — and the decision is made by
`src/fpv/WorldRules.java`, which also has no game imports and has its own checks.

If you catch yourself writing an `if` about the game world inside Lua — most likely that
`if` should live in `WorldRules`.

## What lives where

| File | What it is responsible for |
|---|---|
| `src/fpv/Quad.java` | flight: thrust, rates, motors, pack, heating, wind, camera pose |
| `src/fpv/WorldRules.java` | what is passable: windows, window sills, furniture, fences |
| `src/fpv/Drone.java` | the glue: Viewpoint camera, world, telemetry, settings, radio link |
| `src/fpv/Main.java` | the bridge into Lua. Wrappers only, exposed as `VFPVDroneJ` |
| `src/fpv/Radio.java` | radio gear: axes, calibration, channel mapping, switches |
| `src/fpv/GamePad.java` | mutes the joystick so that the sticks do not move the character |
| `src/fpvaddon/Entry.java` | entry point of the Viewpoint addon |
| `src/fpvaddon/Film.java` | the analog filter over the frame, GLSL |
| `mod/.../VFPV_OSD.lua` | the pilot's screen and collecting facts about the world |
| `mod/.../VFPV_Sound.lua` | motor sound, one drone per owner |
| `mod/.../VFPV_Net*.lua` | the multiplayer seam |
| `mod/.../VFPV_Glyphs.lua` | our own bitmap OSD font |
| `tools/` | font and sound generators, OSD preview without the game |

`docs/behaviour.md` is the specification: what the mod **must** do, in units, axes and invariants.
If the code and it diverge, that is a finding, and either of the two may be the wrong one.

## Build and check

```
.\build.ps1            # build and run the checks
.\build.ps1 -Install   # the same and install into Zomboid\mods
```

You need the game with Viewpoint and ZombieBuddy installed, a JDK 21 or newer (`JAVA_HOME`, `PATH` or
Program Files) and, for the last checks, Python 3. The build finds the game and the mods by itself. Installation works on an "all or
nothing" basis: if the game holds even one file open, nothing is written — a half-done
install (new Lua with an old jar) produces thousands of errors a minute.

There are eleven sets of checks in `test/fpv`, and they are free — run them, not the game. The three you will meet
first:

- `QuadTest` — the flight model: where it hovers, how it rotates, how the pack sags, how the motors heat up.
- `WorldRulesTest` — what is passable: window sill, rail, fence, table, tabletop, glass.
- `SeamTest` — the Lua and Java seam: every `VFPVDroneJ` call has a wrapper, and the order of the
  telemetry fields in Java matches the names in Lua. The telemetry string is positional, so a
  moved field silently shifts everything after it.

The build stamps its version into five tracked files. Do not commit them, or every pull request will conflict
with every other; put them back before you commit:

```
git checkout -- mod/42/mod.info mod/42/media/viewpoint/addons/fpv-drone/addon.properties "mod/*.jar"
```

and leave out of `src/fpv/Main.java` the `VERSION` and `BUILD` lines (if you changed nothing else there,
`git checkout -- src/fpv/Main.java`). The maintainer rebuilds the jars after merging.

`tools/MakeOsdPreview.java` draws the pilot's screen into a PNG without the game — a layout edit is visible in
a second rather than after a restart.

## Who decides, and how to report a check

**The maintainer** ([davidsuarko-droid](https://github.com/davidsuarko-droid)) started the mod, decides what goes into it and flies every build. The notes in the
code and the documents that say "the maintainer" or carry only a date are their decisions and reports from the game.

The ✅ in [CHECKLIST.md](CHECKLIST.md) is set only by the maintainer. Your check still helps, most of all on the rows marked
❔ and 🔧: open an [issue](../../issues) with the row number, the mod version (F10 shows it), single player or server,
and what you saw. "D9 works on 0.6.494, single player" is a complete report.

## If you are editing the mod

- What is in the mod and what has been checked in the game is in [CHECKLIST.md](CHECKLIST.md). A new feature means a new
  row in the same commit. The build will say which rows your edit touched: recheck those.
- The rule is simple: **logic without game imports goes into Java and gets a test.** If a new rule
  cannot be checked by a test, it most likely lives in the wrong place.
- If you added a value to telemetry, add the name to `FIELDS` in `VFPV_OSD.lua`. `SeamTest` will fail
  if you forget, and that is the only thing standing between you and a battery readout that shows wind
  speed.
- If you added a `VFPVDroneJ.something` call, write a wrapper in `Main.java`. `SeamTest` catches that too.
- The physics numbers are not pulled out of thin air: where they come from is written in [`docs/physics.md`](docs/physics.md). The
  recipe for adding your own effect is there too.

## If you are making an add-on

The idea is that people build on top of this: their own drone models, their own parts, grenades and mounts, their own
recipes. For that to be possible, a stable set of extension points is needed, and it is **not ready
yet** — for now the code changes where it is convenient, not where it was promised. If you are going
to build on this, tell us what exactly you will build, and that will be an argument for which point to lock down
first.

**An add-on must be open.** The linking exception covers the game itself and what it needs
to load us, and nothing more: an add-on that calls our code stays under
the GPL. This is a decision, not an oversight, and there are no plans to change it. The point is simple — the ecosystem
around the mod should stay as accessible as the mod itself: anyone who comes later can
look at how someone else's add-on was made and build their own. A closed add-on does not continue
this cycle, it breaks it.

## Licence and contribution

The code is under GPL-3.0-or-later (`LICENSE`), with an exception for linking with the game
(`LICENSE-EXCEPTION.md`). In short: take it, change it, but if you distribute a derivative, open it
too.

By sending a change you confirm that you have the right to send it, and you agree that it will
enter the project on the same terms as the rest of the code, **and that the maintainer is entitled to release
the whole project under a different free licence in the future**. The last part is not there to
close anything — it would not allow that anyway — but so that the licence can be changed without tracking down
everyone who ever sent three lines.
