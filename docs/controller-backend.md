# Control backend: audit, contracts, diagnostics

A working document for the transmitter setup screen. There is no interface here and there will be
none: only the data it can be drawn from, and an honest list of what in the input path already
works, what is broken and what does not exist at all.

Verified by reading the code and running the tests on 2026-11-23, version 0.5.115 (commit 7343a6e).
The agent has no radio hardware: everything that requires a live transmitter is marked separately.

## 1. How the path works now

One chain, with no parallel routes. Each stage is one place in the code.

| Stage | Where | Input → output | Units |
|---|---|---|---|
| Device | `Radio.find()`, `Radio.poll()` | GLFW joystick → `raw[0..15]`, `buttons[0..31]` | −1..1, bool |
| Calibration | `Radio.min/mid/max`, `centreNow()`, `startEnds()`, `finishEnds()` | `raw` → channel limits and centre | the same −1..1 |
| Normalisation | `Radio.axis(ch)`, `Radio.throttle()`, `Radio.switchPos(ch)` | `raw` + limits → −1..1 / 0..1 / 0,1,2 | fraction of travel |
| Binding | `Radio.chRoll/chPitch/chThrottle/chYaw/chArm/chMode/chToggle/chTilt`, `armButton/modeButton/toggleButton`, `startBinding()`/`catchBinding()` | function → channel or button | channel number (0-based inside, 1-based in the UI) |
| Isolation | `GamePad.mute()` | while flying, the dead zones of the character's axes are pushed past the stick travel | — |
| Rates and throttle | `Quad.rateFor()`, `Quad.step()` | stick → angular rate command | rad/s inside, °/s outside |
| Modes | `Drone.modeSwitch()`, `Drone.arm()`, `armOnThrottleDown()`, `setArmed()` | switch position → acro/angle/3D, arm | — |
| Physics | `Quad.step()` | command → quaternion, velocity, current | SI |
| Telemetry | `Drone.telemetry()` → `FIELDS` in `VFPV_OSD.lua` | 48 values as a positional string | see CONTRIBUTING |
| Diagnostics | `Diag.snapshot()`, `Diag.checks()` | state of the whole path → text | in the key names |
| Log | `Recorder` (10 Hz CSV + events), `Main.info/warn/error` | → `Zomboid/fpv-flight.csv` | — |

Sensitivity is applied **once**: the deadband only in `Radio.axis()`, the curve only in
`Quad.rateFor()`. There are no filters of our own on the input: the transmitter already gives what
it gives.

## 2. Status by component

| Component | Status | Where | What is actually there |
|---|---|---|---|
| Reading the device (GLFW, raw channels) | IMPLEMENTED | `Radio.poll()` | 16 channels + 32 buttons, via reflection, failure = keyboard |
| Device selection | PARTIAL | `Radio.find()` | by number of axes, gamepads penalised, the calibration device wins; explicit choice is the `joystick` setting |
| Hot plugging | IMPLEMENTED | `Radio.poll()` | search once a second, settings are not lost (they live in fields) |
| Calibration (centre, endpoints, inversion) | IMPLEMENTED | `Radio`, `Calibrate` | wizard outside the game + in game; throttle is handled as a non-centred axis |
| Normalisation | IMPLEMENTED | `Radio.axis/throttle/switchPos` | roll/pitch/yaw −1..1, throttle 0..1, switch 0/1/2 over full travel |
| Deadband | IMPLEMENTED | `Radio.axis()` | 0.005..0.2, default 0.03 |
| Axis binding with movement detection | IMPLEMENTED | `Radio.startBinding/catchBinding` | catches the largest deflection > 0.4 or a pressed button |
| Cancelling a binding | IMPLEMENTED | `Radio.cancelBinding()` | |
| Binding in flight | **fixed** | `Main.bind()` | before, the stick both got bound and spun the drone; now it requires landing |
| Binding conflicts | PARTIAL | `Diag.checks()` | visible in the checks (`SAME_CHANNEL`), but a conflict can still be assigned |
| Press/Release/Hold/Toggle | MISSING | — | a button is read only as a level; `Drone` computes the edge (`armSwitchWas`, `toggleWasOn`) |
| Three-position switch | PARTIAL | `Radio.switchPos()` | as a channel, three real detents; as a button, two positions (see §5) |
| Flight mode from a switch | **fixed** | `Radio.modePos()` | was broken: read only from a channel, but a switch can also arrive as a button (EdgeTX: above CH8 in the mixer; on the maintainer's T8L all switches are axes CH5–CH8) → `chMode = -1` → `switchPos` returned the middle → acro forever. This is the “mode switch does not respond” from ROADMAP |
| ARM/DISARM | IMPLEMENTED | `Drone.arm()`, `armOnThrottleDown()`, `setArmed()` | arm by throttle down for 400 ms, switch on the edge, no arming with raised throttle, 3D counts “down” from the centre |
| Reason for refusal | PARTIAL → **present** | `Drone.blockReason()` | one line, in the order of the frame's checks; silence before |
| Acro/Angle/3D modes | IMPLEMENTED | `Drone.modeSwitch()`, `Quad.angleMode/mode3D` | no Horizon, no separate Crash/Recovery state (there is a `crashed` flag) |
| Default mode | IMPLEMENTED | `Drone.launch()` | acro, 3D is reset on every launch |
| Isolation from the character | IMPLEMENTED | `GamePad.mute()` | dead zones of the movement and aiming axes are pushed past full travel for the duration of the flight |
| Isolation from the game menu | UNVERIFIED | — | Viewpoint draws the settings window while the game keys stay live; can only be checked in game |
| Rates: Actual (Betaflight) | IMPLEMENTED | `Quad.rateFor()` | the formula matches `applyActualRates` from Betaflight; verified with numbers in `InputTest` |
| Rates: Betaflight / Quick / KISS / Raceflight | MISSING | — | not implemented and not pretending: `Diag` reports `rates=actual` |
| Throttle mid/expo/limit | MISSING | — | throttle goes into the model as is (0..1), no curves |
| Settings profiles | PARTIAL | `fpv-radio.cfg` + Viewpoint settings | one set, no names, copies or format versions |
| Saving | IMPLEMENTED | `Radio.save/load`, `VFPV_Setup.onSave` | a text file that belongs to the transmitter (`Zomboid/fpv-radio.cfg`), not to the save |
| Atomic writes | MISSING | `VFPV_Setup.onSave` | `getFileWriter` writes over the file; an interruption halfway = a broken file (but `load` survives garbage line by line) |
| Black box | IMPLEMENTED | `Recorder` | 10 Hz CSV, events, own thread, ring buffer, rotation at 24 MB and on game start |
| Log levels | PARTIAL | `Main.info/warn/error` | three levels to the console, no filter; events in the CSV with the category in the name |
| State snapshot for the UI | **present** | `Diag.snapshot()` | §4 |
| Automatic checks | **present** | `Diag.checks()` | §5 |
| Trace / Replay | MISSING | — | P2; `Recorder` already writes what it would be made from |
| Actual angular rate | PARTIAL | `Quad.rate[]` | this is the model's integral, not a measurement of the render. The snapshot names it accordingly: `actRollDps` next to `cmdRollDps` |

### What was broken and got fixed in this pass

**Arm could not be bound from the screen.** `F_NAMES` knew seven functions — throttle, roll, pitch,
yaw, mode, goggles, camera tilt — and arm was not among them: `chArm` came only from the file and
sat on the fifth channel by default. On a sixteen-channel transmitter that means arming is commanded
by whatever happens to be on CH5, and the pilot cannot move it. And it is exactly the function that
matters most: disarming in the air is the emergency stop. Added `F_ARM = 7`, `bindings()` returns an
eighth triple, `flip(7)` works. Held by `InputTest.armCanBeBoundLikeAnythingElse`.

**Disarm in 3D drove the drone into the ground instead of stopping it.** `Quad.step()` computed the
throttle as `thr = armed ? clamp(throttle) : 0`, and in 3D a zero stick is not “motors stopped” but
**full reverse**: zero thrust there is at the centre of travel. So a disarmed drone got `t = -1`,
that is, full thrust downwards, and on top of that `thr = abs(t) = 1` went into the current
calculation. Measured: climbing at +20.6 m/s, half a second after disarm -29 m/s, after a second
-51.5 m/s, and all that time 60 A on “switched off” motors. In angle and acro the same spot worked
correctly by accident: there a zero stick means no thrust anyway. Now `!armed` is a separate branch:
`asked = 0`, `thr = 0`, a single check cures both thrust and current. Held by
`InputTest.disarmStopsTheMotorsInEveryMode`; verified that without the fix it fails on current in
3D. It was found by measurement; the bug lived in the controller part.

1. **Mode from a button did not work**: `Drone.sticks()` read `switchPos(chMode)`, and with a
   button switch `chMode = -1`. Added `Radio.modePos()`: button → two positions (angle/acro),
   channel → three detents. 3D is left only to a real three-position switch: with it, throttle down is
   full thrust in reverse, and that must not be given to a button.
2. **Calibration with throttle channel `-1` took the drone down.** `mid[chThrottle]` without an
   index check, inside `poll()`, inside the frame's `try`: exception → `land()`. The arithmetic of
   the final step was moved into `Radio.finishEnds()` (and is therefore testable).
3. **The calibration wizard silently put a function on channel 1.** When “nothing moved”,
   `learnAxis` returned `0` while printing “leaving it as it was”. It now returns the current value.
4. **Reverses could cut off reading the settings.** `radio.flip[radio.chRoll]` with channel `-1`
   threw in the middle of `readSettings()`, and everything below that line was silently not
   applied. Now goes through `setFlip()`.
5. **Binding in flight.** A stick movement both got bound and controlled the drone. `Main.bind()`
   asks you to land.
6. **`F9` for arming does not exist.** The wizard printed “keyboard only (F9)”; there is no such key
   in `VFPV_OSD.lua`. The text now tells the truth: arm with throttle down or the button in
   the Viewpoint window.

### What was left wrong on purpose

**Two layers of reverse.** `Radio.reversed(ch) = invert[ch] ^ flip[ch]`: `invert` is what
calibration found (saved to the file), `flip` is the toggle on the settings page (re-read every
time). Turning on both means reversing nothing. It cannot be redone without migrating settings, and
this is exactly the case where the pilot decides for themselves. So both layers are visible in the
snapshot (`roll.inv=11`), and the check `REVERSED_TWICE` says so in words.

**`chArm = 4` remains bound by default.** The question was raised: on a sixteen-channel transmitter
CH5 is most often already taken by something, and then arming looks random — `hasArmSource()` only
requires the channel to have moved at least once. The proposal was to remove the default binding.
The pilot's decision: **do not remove it**. The reason is not setup convenience but flight: the
pilot must be able to disarm in the air, to stop the motors and not smash the props (the prop
breakage mechanic itself does not exist yet, it is planned). The bindings do not force anything
anyway: the screen lets you assign any channel to any function, and the pilot lays them out however
suits them.

## 3. What is missing because of the engine and what because of the physics

- **Steam Input, XInput, DirectInput, HID separately**: the game gives one path, GLFW, with axes and
  buttons. There is nowhere else to learn more from. Double processing of one device by two APIs is
  therefore impossible in principle; one device shown twice by Windows is caught by name
  (`wantDevice`, the `OTHER_DEVICE` check).
- **ELRS rate, radio link rate**: we have no radio. We do not invent fields for them; `pollHz` is
  the render frame rate, because `poll()` is called from the frame.
- **Input-to-photon latency**: there is nothing to measure frame output to the screen with. The
  snapshot has only what is measurable: `pollHz`, `sampleAgeMs`, `stillMs`.
- **PID**: the model keeps a first-order lag with an acceleration limit (`Quad.track`), not a PID.
  So there will be no “PID error” diagnostic, and one must not be made up.
- **Buttons above CH8**: the pilot's mixer has no outputs above CH8, so no buttons arrive at all
  (the `NO_BUTTONS` check says so directly). That is a transmitter setting, not ours.

## 4. Contract for the future screen

Everything goes through `VFPVDroneJ` (class `fpv.Main`), as strings: Lua cannot do it any other way.
High-frequency and rare are separated: the screen reads `diagnostics()` every frame, `checks()` on a
button press.

### Build numbers: only `predict(spec)`, the screen has no model of its own

The screen **does not compute** speed, flight time or hover throttle. It hands over the build as a
string and prints what the physics answered. The reason is not laziness: the model integrates three
different kinds of drag and accounts for pack sag, Peukert, self-heating and cold; a second formula
next to it would drift away from the real flight within a single sortie. Checked on a live example: the naive
formula was wrong not in the numbers but in the sign. Thrust-to-weight is a *ratio*, so “double the
mass at the same `twr`” made the drone **faster**; physically a heavy pack leaves the same motors,
that is, lowers `twr`, and the drone gets slower.

Hence the rule: **parts give `twr`, not mass.** Mass stays on the screen for the feel of inertia and
is not converted into anything.

- `VFPVDroneJ.predict(spec)`: always with an argument; an empty string means “the live drone”.
- `spec` is the same `key=value;` string with setting names: `mass`, `twr`, `drag`, `cells`,
  `capacity` (not `capacityMah`), `maxAmps`, `range`, `packR` (**milli**ohms), `maxLean`.
  Unrecognised keys are ignored, a malformed key is skipped.
- The answer contains: an echo of `twr/massKg/cells/capacity` (what was actually computed for),
  then `hoverThr`, `hoverThrEnd`, `canHover`, `tiltedKph`, `topKph`, `halfMinutes`, `hoverMinutes`,
  `rangeM`, `videoM`, and `clamped=` with a list of names if anything had to be clamped.
- `halfMinutes` is time at half throttle, `hoverMinutes` is time hovering. They are deliberately not
  named “min” and “max”: on a weak build hovering costs more than half throttle, and the order
  flips. The player's first drone will be exactly like that.
- `canHover = 0` means that the drone will not hold height to the end of the pack (`hoverThrEnd` has
  hit one). Then `hoverMinutes` is not “how long it will hover” but “how long passed before it
  stopped holding”, and the screen must say so in words rather than print a smaller number.
- `40` in either of the two times means “forty or more”: the count stops at that number.
  Show it as `40+`, not as a measurement.
- `cells` changes more than the time: thrust is rated at the pack's nominal voltage, so 6S is a
  different drone, not the same one with a long flight.
- The engine clamps limits silently, so the screen checks them itself (`SETTING_CLAMPED`): `twr`
  1.5…12, `mass` 0.1…5, `drag` 0.3…2.5, `cells` 1…8, `capacity` 100…10000, `packR` 4…60,
  `maxAmps` 5…300, `maxLean` 5…80, `range` 20…5000.
- The answer goes stale if any of `twr, capacity, maxAmps, cells, drag, packR, maxLean` changed.
  Rates, channels and camera do not affect these numbers: they can be changed without recomputing.

| Method | What it returns | How often to call |
|---|---|---|
| `VFPVDroneJ.diagnostics()` | snapshot of the whole path, `key=value;` | every frame |
| `VFPVDroneJ.checks()` | problems, one per line | on a button / once a second |
| `VFPVDroneJ.channels()` | `name,channel count,stage,seconds,ch0,…,button bits` | every frame (already used by `VFPV_Setup`) |
| `VFPVDroneJ.bindings()` | `channel,button,reverse;…` for throttle/roll/pitch/yaw/mode/goggles/tilt | on change |
| `VFPVDroneJ.bind(i)` / `bindCancel()` / `binding()` / `bindMessage()` | start/cancel capture, who is waiting, what to say | on press |
| `VFPVDroneJ.flip(i)` | reverse the direction of function `i` | on press |
| `VFPVDroneJ.calibrateCentre()` / `calibrateEnds()` / `calibrate()` / `calibrateCancel()` | calibration steps | on press |
| `VFPVDroneJ.calibrationText()` / `takeCalibration()` / `loadCalibration(text)` | profile text: save, take the fresh one, load | on save |
| `VFPVDroneJ.arm(bool)` / `mode(bool)` / `launch(x,y,z,yaw)` / `land()` | commands | on press |
| `VFPVDroneJ.telemetry()` | 48 flight fields, positional | every frame (OSD) |
| `VFPVDroneJ.camera()` | `tilt,fov,mode position` | every frame |

Where to write the profile: `Zomboid/fpv-radio.cfg`, in the same `key=value` format that
`Radio.load()` reads. The screen takes the text from `calibrationText()` and writes the file itself
(as `VFPV_Setup.onSave` does now): the Java side of this mod does not write into the game's files.
The format is extended only by adding keys: `load()` ignores unknown lines and survives garbage.

**Snapshot, keys.** `v=1;ctx=…;dev=…;` and so on. The separators `;` and `=` are stripped from
values.

- device: `dev`, `jid`, `axes`, `btns`, `glfw`, `wantDev`, `calStage`
- stream: `pollHz` (poll rate in Hz = frames), `sampleAgeMs` (how long ago the device answered),
  `stillMs` (how long everything has been still; a still stick and a stuck stick are different
  things)
- raw: `raw0…rawN`, `btnBits` (a string of `0`/`1`)
- for each axis `thr|roll|pitch|yaw`: `.ch` (1-based or `none`), `.raw`, `.min`, `.mid`,
  `.max`, `.inv` (two digits: calibration and setting), `.out` (what the model received)
- sources: `src.arm`, `src.mode`, `src.toggle`, `src.tilt`: `ch7` / `btn3` / `none`, with the
  suffix `/unseen` while the source has never been moved (until then it commands nothing)
- state: `flying`, `armed`, `mode` (`acro|angle|3d`), `input` (`radio|keyboard`),
  `modePos`, `armOn`, `block` (why the sticks are not getting through, empty = they are), `status`
- command and response: `stickRoll/stickPitch/stickYaw/throttle`, `cmdRollDps/cmdPitchDps/cmdYawDps`
  (what the curve asked for), `actRollDps/actPitchDps/actYawDps` (what the model holds),
  `rates=actual`
- other: `linkQ`, `socPct`, `flightS`

Units are in the names. `Dps` = degrees per second, `Ms` = milliseconds, `Pct` = percent, sticks are
fractions of travel. `nan` means “computed to not-a-number”, not zero.

## 5. Checks: the code, what it means, what to do

`checks()` returns `code|severity|component|evidence|what to do`. Severity: `error` (it will not
fly), `warn` (it will fly wrong), `info` (intended, but useful to know). Empty means all clear.

| Code | When | It means |
|---|---|---|
| `NO_GLFW` | GLFW did not answer | we fly from the keyboard |
| `NO_DEVICE` | no joystick with ≥4 axes | the transmitter is not in USB Joystick mode |
| `STALE_INPUT` | last answer > 500 ms ago | the device went quiet |
| `OTHER_DEVICE` | not the name it was calibrated on | Windows showed the transmitter twice, the axis order differs |
| `FEW_AXES` | fewer than four axes | wrong transmitter mode |
| `NO_BUTTONS` | no buttons arrive | the mixer has no outputs above CH8 |
| `AXIS_UNBOUND` | a function has no channel | bind it |
| `AXIS_OFF_DEVICE` | channel higher than the device has | calibration from another transmitter |
| `SPAN_COLLAPSED` | channel travel < 0.2 | endpoints were not captured |
| `REVERSED_TWICE` | reversed both in calibration and in settings | they cancelled out |
| `SAME_CHANNEL` | two functions on one channel | bind again |
| `STICK_OFF_CENTRE` | on the ground a stick reads > 0.15 | centre not captured at rest, or trim |
| `THROTTLE_NOT_IDLE` | on the ground throttle > 0.1 | throttle is reversed |
| `DEADBAND_BIG` | deadband > 0.15 | half the stick wasted |
| `NO_ARM_SOURCE` | arm switch not found | arm with throttle down and the button in the window |
| `NO_MODE_SOURCE` | mode switch not found | mode is on F7 |
| `COMMAND_BLOCKED` | in flight the sticks are not getting through | the reason in words (`blockReason`) |

The checks do not guess: each one says only what follows from the numbers we have. A presumed cause
passed off as a diagnosis sends the pilot off to resolder a working transmitter.

## 6. Logs

Console: `[FPVDrone]`, `WARN`, `ERROR` (`Main`). Black box: `Zomboid/fpv-flight.csv`:
state rows `S` ten times a second and events `E` when there is something to say. An event's category
is written into its name: `DEVICE/found`, `DEVICE/lost`, `arm`, `disarm`, `launch`, `land`,
`crash`. Nothing is written to the file every frame; the queue is bounded, it has its own thread,
and `tools/trace.py` reads the format.

New categories are added as an event name, not as a column: the columns of the `S` rows are read by
`trace.py` and by outside eyes, and their order is as much a seam as the order of the telemetry
fields.

## 7. What next, most useful first

1. **Press/Release/Hold/Toggle and a three-position switch from three buttons.** In EdgeTX Advanced
   one channel can be split into three buttons, which relieves the pilot's channel shortage. Right
   now `Drone` computes edges for each source separately; this belongs in one place in
   `Radio`.
2. **Profiles.** Name, copy, choosing the active one, format version. Write only by adding keys; the
   old `fpv-radio.cfg` must still read as is.
3. **Throttle curves** (mid/expo/limit): honest ones, with a graph through the computation API.
4. **The other rates models**: only with reference numbers in a test, otherwise their names lie.
5. **Replay**: `Recorder` already writes everything needed; what is needed is a reverse pass over
   the CSV through the same path.

## 8. Tests

`test/fpv/InputTest.java`, 77 checks, run from `build.ps1`. What is verified:
mode from a button and from a channel, axis normalisation around the calibrated centre and the
deadband, double reverse, throttle as a non-centred axis, the Actual curve against numbers from the
Betaflight formula (full stick = maximum, half = 162.04 °/s, slope at the centre = centre
sensitivity, monotonicity), the final calibration step with throttle channel `-1`, parsing a broken
`fpv-radio.cfg` and save-load, the presence and parseability of every snapshot key, and that the
checks find the errors planted for them and stay silent on a healthy setup.

Run of 2026-11-23: `InputTest` 77, `QuadTest` 144, `WorldRulesTest` 43, `SoakTest` 3,
`SeamTest` 10: all green. The agent has no live hardware: device selection, hot reconnection, the
Steam controller, a three-position switch on a live transmitter and isolation from the character in
combat have been verified only by reading the code and need a flight.
