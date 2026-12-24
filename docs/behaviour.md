# What the mod must do

A behaviour specification, without explanations and without history. It is written so that the code
can be checked against it rather than against its own comments. If the code and this file disagree,
the disagreement is the finding, and you need to say which of the two is wrong.

Units: a game tile = 1 metre horizontally, a floor = 2.4494895935058594 metres. Game axes: x east,
y south. Flight model axes: east, north, up. Viewpoint angles: yaw 0 = east and grows towards the
game's +y, pitch+ = nose up, roll+ = right side down.

## What it consists of

| Part | File | What it owns |
|---|---|---|
| Flight model | `src/fpv/Quad.java` | pure physics, without a single game import |
| Game glue | `src/fpv/Drone.java` | camera, world, telemetry, settings |
| Lua bridge | `src/fpv/Main.java` | wrappers only, exposed to Lua as `VFPVDroneJ` |
| Transmitter | `src/fpv/Radio.java` | joystick, calibration, channel layout |
| Viewpoint addon | `src/fpvaddon/` | entry point and analog filter |
| Screen and world | `mod/42/media/lua/client/VFPV_OSD.lua` | draws the OSD, queries the world |
| Sound | `mod/42/media/lua/client/VFPV_Sound.lua` | one per drone owner |

| World rules | `src/fpv/WorldRules.java` | what is passable, also without game imports |

Three rules that must not be broken. `Quad` knows nothing about the game. **Only** Lua queries the
game world, on the game thread. And Lua **decides** nothing: it reports facts (is there a window, is
the glass intact, can it be climbed over, how tall is the furniture), and `WorldRules` decides from
them — with pure functions, which are therefore covered by tests. Decisions that lived in Lua could
not be tested, and in one evening five of them silently stopped working.

## Delivery requirements

These are not wishes, these are conditions every release must satisfy.

- **A person subscribes on the Workshop and starts the game.** Nothing more. No edits to other
  people's settings, no launch options, no files that have to be created by hand.
- **Vanilla Viewpoint.** If the mod works only with changed Viewpoint settings, that is not a
  solution but a request to its author.
- **Everything needed ships inside the mod**: font, sounds, shader. Nothing is downloaded.
- **Without radio hardware the mod must still start** — on the keyboard, even if worse.
- **The source code will be open**, so there must be nothing in it under a licence that forbids
  that: do not take code from incompatibly licensed shaders and mods, not even as a base.

## Flight

- A five-inch freestyle quad: mass 0.65 kg, thrust to weight 4:1, thrust proportional to the square
  of the throttle.
- Rates as in Betaflight (actual rates): full stick gives the set rotation rate, centre sensitivity
  and expo bend the travel between the centre and the end.
- Three modes: acro (rotation rate follows the stick), angle (lean follows the stick, self-levels),
  3D.
- Hover at about half throttle. The top of the range is the reserve used to stop after
  accelerating.
- Rotor drag: a drag force in the plane of the discs, linear in speed. This is what kills the drift
  in a turn.
- Yaw is the weak axis: the torque comes from rotor drag, not from a thrust difference.
- The four motors are computed separately and mixed in an X layout. If the command does not fit the
  available range, the total request is cut proportionally.
- Motors heat up from their own work and are cooled by the airflow; above 90 °C they lose thrust.
- Water in the motors reduces thrust and dries more slowly than it builds up.

## Camera

- The pose is set by `CameraClaim.pose(x, y, level, yaw, pitch, roll)` in absolute coordinates.
- Viewpoint builds the “up” vector in such a way that at non-zero pitch the roll gets distorted. So
  the roll is passed in **pre-distorted**: `atan2(sin(roll)·cos(pitch), cos(roll))`. Checked by a
  test.
- Viewpoint does not accept |pitch| > 89. A flip and a loop must pass without the picture jerking:
  the rotation between neighbouring frames must not jump.
- The shown heading may lag behind the real one if that saves a jerk, and it catches up at a set
  rate. The remainder of the rotation goes into roll.
- While the goggles are on, the mouse controls nothing: the view is held, the cursor is captured. It is
  released on landing.
- The camera tilt angle is set with a knob on the transmitter, from zero to 60 degrees up.

## Collisions

Lua queries the world and gives the model two descriptions:

1. **Tiles**: 3×3 around the drone, one bit each: is the tile occupied by something standing
   *inside* it (a tree, a solid tile, furniture). Furniture is judged by height: for low furniture
   (up to 85 cm) only the tabletop is in the way, with air below and above it; tall furniture is
   solid from the floor.
2. **Edges**: 4×4 tiles starting one before the drone, two bits each: the north and west line of
   every tile. Plus as many bits for “this is glass”.

Requirements:

- A wall stands on the line between tiles and does not fill a tile.
- A closed window and a locked door are obstacles; an open door and a broken, open or removed window
  are not. The window opening spans 0.85 to 2.05 m above the floor; below and above it is wall,
  whatever the state of the glass.
- The drone clears anything climbable (a fence, a low wall) when it is above 1.1 m.
- Collision is computed both at the frame's end point and along the path covered during the frame:
  at 100 km/h the drone crosses a tile between queries, and no obstacle may be missed.
- Hitting an edge or a tile pushes the drone out and takes away only the velocity directed inwards:
  along the obstacle it slides.
- Glass: if the speed **into the glass** (not the ground speed) is at least 28 km/h, the drone goes
  through, loses some speed, and the game is told that the glass must be broken. Below that it is an
  ordinary impact.
- Floor: the floor height of the storey the drone is on, not the ground height. Over a stairwell
  there is no floor.
- Ceiling: the floor of the storey above. Over a stairwell there is no ceiling. A hard hit upwards
  is a crash.
- Outside the loaded world there are no obstacles and nothing to fall onto.

## Battery

- A cell's resting voltage is taken from a table by remaining charge, with interpolation.
- Sag is made up of an instant part (resistance) and a slow one that builds up and fades over a
  second or two.
- The higher the current, the more charge goes on top of what the current accounts for.
- The pack warms from its own current and cools towards air temperature; resistance falls as it
  warms. Capacity is computed from the air temperature, not the pack's.
- Cold reduces available capacity and increases resistance.
- A depleted pack resists more: towards the end of the charge resistance rises steeply.
- An empty pack must not allow flight.

## Link

- It drops with distance, with every wall on the line between the pilot and the drone, and as you
  approach the edge of the loaded world.
- The edge of the world is found by querying the ground height ahead along the outbound line,
  not from a fixed number.
- No link: the motors shut off.

## Screen

- Everything is drawn inside a 4:3 frame, in the corners. White; red only for what is wrong.
- The battery is vertical, filled by remaining charge, with a separate mark showing sag.
- The four motors are circles with a gauge around them and the load in percent inside, arranged as
  on the frame.
- The home arrow is projected onto the camera screen: dead ahead points up, behind and below the
  drone points down.
- Warnings in the middle: no signal, water in the motors, live sag, low charge, “land now”.

## Sound

- One source per drone owner, so that other players' drones in multiplayer are added as rows, not by
  rewriting.
- The source is placed on the line from the listener to the drone at a constant small distance: the
  direction is real, all the loudness is computed by us.
- Pitch follows the smoothed rpm, not the stick.
- Volume is updated every frame. Pitch only on a noticeable change.

## The Lua–Java seam

- Lua calls only what is exposed in `Main`. Every `VFPVDroneJ.x` call must have a wrapper.
- Telemetry is a comma-separated string; the order of values in Java must match the list of names in
  Lua. The last field is the status text, which may contain spaces but not commas.
- Everything that queries the world must be in pcall or tryNum: the game throws from getters.

## Build

- `build.ps1` compiles, runs `QuadTest` and `SeamTest`, and with `-Install` installs the mod.
- Installation is all or nothing: if the game has even one file locked, nothing is written.
- The version number in `Main.java`, `mod.info` and `addon.properties` must match.
