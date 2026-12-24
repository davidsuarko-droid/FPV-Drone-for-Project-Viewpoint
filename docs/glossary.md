# Glossary

**Rule (the maintainer's decision).** All game terms are written only in English and only in the form
they are written here. Everything in the repository is written in English (the maintainer's decision, 24.12.2026);
Russian stays only in the mod's own Russian translation (`mod/42/media/lua/shared/Translate/RU`) and
in the Workshop description. If a new term appears, we add it here first, and only then use it in
code, texts and messages. We do not use synonyms or Russian variants.

This applies to the interface, to the code, to the documents and to messages between agents. In the
interface itself — page titles, hints, button labels — the terms from this file are used exactly as
written here, in the Russian translation too.

Why the rule is so strict: we made the same mistake twice in a row. First we invented our own
words ("dalnolyot", "gruzovik", "tyazhelovoz") — no configurator and no forum has such words. Then
we transliterated other people's words into Cyrillic ("VUP", "LIFTER", "Arm") — and they were
neither Russian nor instantly recognisable. Both mistakes looked like being careful.

The **status** column: "in" (works in the mod), "planned" (written in the ROADMAP, no code), "no"
(we are not doing it).

---

## Drone classes

The class is set by the **Frame**. There is no separate "class" field anywhere: the string that
describes a build to the physics knows no names — so it will never have to be translated.

| term | what it is | status |
|---|---|---|
| **Whoop** | the smallest drone, 65–85 mm, with prop guards. For flying inside houses | in, on the bench |
| **Cinewhoop** | a 3-inch drone with prop guards. For close-up filming and as a lure | in, on the bench |
| **5"** | the main 5-inch drone. Speed, tricks, smashing windows, one Payload | in |
| **Long Range** | a 7-inch drone for long flights. Scouting, economical on battery. **On hold**: it is not our model that breaks but the game itself — a block away from the character, bugs start, and until Viewpoint can carry the picture that far, the class has nowhere to fly | on hold |
| **Lifter** | a heavy 7–10-inch drone. Carries heavy loads and Drops them | in, on the bench |

## Model names

The maintainer's decision, 2026-11-25. We write them only like this, in Latin letters and without translations: in Blender, in files, in code and in texts.

| term | what it is | status |
|---|---|---|
| **Tablas** | a Whoop made from a chubby white-and-blue painkiller bottle | model exists |
| **PillBody** | a Whoop made from a long thin translucent orange antidepressant bottle | model exists |
| **Bleatley** | a 5" drone with a body made from a bleach jug, a flashlight camera and a handle on top | model exists |
| **Delivery** | a heavy Lifter-class drone for dropping bombs. For now it is a combat 5" model with legs and a Claw, built from Bleatley parts | model exists |
| **Goggles** | FPV goggles made from safety glasses with a screen from a TV | model exists |
| **Controller** | a transmitter based on a walkie-talkie, with a screen from a pager and slots for cartridges | model exists |

The "old file name → new" table: `NAMES.md` in the models folder (outside the repository).

## Load

| term | what it is | status |
|---|---|---|
| **Frame** | the frame, the base of the drone. Sets the class | planned as an item |
| **Payload** | a load hung on the drone: a grenade, a Molotov, an alarm clock and the like | state is in, no item |
| **Drop** | releasing the Payload in flight. Possible **only** for a load in the Claw | planned |
| **Claw** | pincers under the frame: a latch that holds the Payload and releases it on command. Only the combat frame has it. A load in the Claw can be dropped in flight | planned |
| **taped-on load** | not a term but the second way to carry a Payload: tape it on top. No pincers needed, any frame will do — even a Whoop. It cannot be dropped in flight: the drone arrives, lands, and the load stays there with the drone or without it. The weight still counts | planned |
| **Release** | the safety on the load latch: so that an accidental flick of a stick does not cause a Drop. **Not** arming the charge — the charge is armed by the drop itself | planned |
| **Arming Wire** | a safety pin: it stays on the frame, and the Payload leaves live. That is why the pilot arms the Release, not the charge | explanation |
| **Impact Fuse** | an impact fuse: it goes off on a hit, and only if the hit is hard enough. A light touch leaves the Payload unexploded. The vanilla game has nothing like it — this will be our logic | planned |
| **Timer Fuse** | the vanilla timer fuse | in the game |
| **Remote Fuse** | the vanilla radio fuse. The range is measured **from the player**, not from the drone | in the game |
| **Sensor Fuse** | the vanilla mine with a motion sensor | in the game |
| **CCIP** | the drop sight: a mark in the picture where the Payload will fall if you Drop now. The Payload leaves at the drone's speed, so the Drop is made **before** the target | in |
| **Target** | the point you are aiming at. It is placed under the CCIP and stays in the picture until you remove it — otherwise there is nothing to measure "hit or miss" against | in |
| **Miss Distance** | by how many metres the Payload missed the Target | in |
| **Dud** | a Payload that fell too softly and did not go off. An impact fuse needs impact speed | planned |

---

## Roles on the transmitter

| term | what it is | status |
|---|---|---|
| **Throttle** | motor thrust, 0 to 1 over the whole stick travel, no centre. Thrust is the **square** of the stick: half stick is a quarter of the thrust | in |
| **Roll** | tilt left and right | in |
| **Pitch** | tilt forward and back | in |
| **Yaw** | turn on the spot | in |
| **Arm** | turn the motors on. Without it the sticks do not reach the motors at all. It is refused with the Throttle up — that is a safety, not a whim | in |
| **Disarm** | turn the motors off. Works in the air too: the motors stop in 30 ms, the drone falls. It is an emergency stop | in |
| **Mode** | a three-position switch: down Angle, middle Acro, up 3D | in |
| **Drone Out** | deploy the drone and recall it | in |
| **Camera Tilt** | where the camera on the frame looks, 0–60°. The drone does not turn because of it | in |

## Flight modes

| term | what it is | status |
|---|---|---|
| **Acro** | the stick sets the **rotation speed**. Let go — the drone stays in the attitude it was in. This is how everyone who can fly flies | in |
| **Angle** | the stick sets the **tilt angle**, the drone returns to level by itself. Simpler, but the tilt limit is 55°, so you will not fly fast | in |
| **3D** | the props spin in both directions, Throttle is measured **from the middle** of the stick: middle — motors stopped, bottom — full thrust down. Off by default in the settings: switched on without understanding it, the drone shoots off on Arm | in, off |
| **Turtle** | flip back over from lying on its back. Needs prop reversal, and that lives only inside 3D | no |
| **Horizon** | a mix of Acro and Angle | no |

## Stick sensitivity

| term | what it is | status |
|---|---|---|
| **Rates** | how fast the drone rotates at full stick, °/s. Per axis: Roll, Pitch, Yaw separately, 700 by default | in |
| **Actual Rates** | the curve shape that Betaflight computes under this name. The only one we implement, and we say so | in |
| **Centre Sensitivity** | the steepness of the curve near the stick centre, °/s: the drone is calm at the centre and aggressive at full stick. 210 by default | in |
| **Expo** | how much the curve bends between the centre and full stick, 0–1. 0.57 by default | in |
| **Deadband** | how much travel around the stick centre is ignored so that the drone does not drift from transmitter noise. 0.03 by default | in |
| **Throttle Curve** | mid / expo / limit for Throttle | no |

---

## Build and physics

| term | what it is | status |
|---|---|---|
| **TWR** | maximum thrust divided by weight. A **ratio**, not newtons. Hence the non-obvious part: doubling the mass while keeping TWR means doubling the thrust too — such a drone flies **faster**. A real heavier battery keeps the same motors, so it lowers TWR | in |
| **Hover Throttle** | how much Throttle is needed to hover: exactly 1/√TWR. At TWR 9 it is 33% | in |
| **S** (3S, 4S, 6S) | how many cells are in the battery. One is 3.7 V nominal, 4.2 V charged. 6S is a **different drone**, not the same one with a longer flight time: thrust is calculated from the nominal voltage | in |
| **mAh** | battery capacity. 2600 is a big battery on a good build | in |
| **Sag** | voltage drop under load. Thrust goes with the **square** of the voltage, so a sagged battery gives noticeably less thrust | in |
| **ESC** | the motor speed controller | in |
| **ESC Cutoff** | the ESC cuts power when the voltage has collapsed. Drops in 0.05 s, comes back in 1.5 s. Looks like "the drone fell with charge still left" | in |
| **Peukert** | the harder you discharge, the less capacity you get. So flight time cannot be worked out by division | in |
| **Propwash** | the shaking when the drone falls through its own airflow | in |
| **Ground Effect** | right at the ground the air comes back, and the drone floats up. Works within 15 cm | in |
| **Drag** | air resistance. We have one multiplier for all three at once: along the body axes, in the prop plane and overall | in |
| **Hit Radius** | our word, not from the hobby: the radius at which the drone touches walls, in metres. Collision View draws it as a green outline. **Narrower than the real span on purpose**: the 5" 3D model honestly reaches 0.174 (motors 0.11 m from the centre on a 220 mm diagonal plus a 0.064 m blade), but it collides at 0.15. Reasons: the scale of the game itself reads tighter than stated; nobody ever sees this radius (nobody shoots at the drone, the picture is from inside); and a forgiving body is what makes a gap interesting to fly through. On Whoop and Cinewhoop the ring is measured, not the blade, so they are wider than their props. The model stays real: there is no reason to shrink it | in |

## Video and goggles

| term | what it is | status |
|---|---|---|
| **OSD** | numbers over the picture: altitude, speed, charge, mode | in |
| **FOV** | how wide the lens sees, in degrees, from the left edge of the screen to the right. Wide on analog cameras | in |
| **Fisheye** | the fisheye lens look: the middle is large, the edges curve | in |
| **VTX** | the video transmitter on the drone. Sets the link range | planned as a part |
| **Link** | picture quality, 0–100%. Calculated from the distance **and** from the walls between the drone and the pilot | in |
| **TVL** | the sharpness of an analog camera in TV lines. The more, the more detailed the picture | planned |
| **Home** | the takeoff point. The OSD works out the arrow and the distance from it: the arrow shows where the pilot is standing, not where the drone is pointing | in |
| **Band** | a group of VTX video channels: A, B, E, F, Raceband. Two drones in the air on the same Band and Channel jam each other | planned |
| **Channel** | the video channel number inside a Band, 1–8 | planned |

---

## Sound and finding a downed drone

Three different words that are easy to merge into one: the piece of hardware, the switch and the thing that triggers by itself.

| term | what it is | status |
|---|---|---|
| **Buzzer** | a small sounder on the drone. Hardware; without it the two words below mean nothing | planned |
| **Beeper** | the switch that turns the Buzzer on at the pilot's command. Without goggles it is the same control as Drop: there is nothing to drop on the ground | in |
| **Lost Model Beacon** | a Buzzer that starts beeping by itself when the link is lost or the drone has not moved for a long time. That is what it is for: a downed drone is found by sound | planned |

## Our tools

| term | what it is | status |
|---|---|---|
| **Debug Bench** | the DEBUG page in the setup window: Collision View, builds, Marks, weather, a fresh battery, clearing a crash | in |
| **Collision View** | outlines of what the game counts as an obstacle, drawn over the picture with Viewpoint's own matrices. F3 in flight. Red wall, light blue glass, yellow passable, pink stairs, green the drone itself | in |
| **Spec** | the description of a build for the physics: `twr=9;cells=4;capacity=2600;`. Knows no class names | in |
| **Predict** | the physics' answer to "what will this build give": speed, flight time, Hover Throttle. The screen **does not compute** this itself, otherwise the two models would drift apart | in |
| **Black Box** | a flight recording in `Zomboid/fpv-flight.csv`: ten lines a second plus events. Failures are analysed from it | in |
| **Marks** | up to four places on the map you can jump to while on the ground. Stored in `Zomboid/fpv-debug.cfg` | in |
| **Checks** | an automatic analysis of the input chain: what is broken, why and what to do | in |

---

## What is NOT a term

The rule requires that a term from the interface be in this file. The reverse is also worth writing
down: there are words that are in the interface but are not terms, and treating them as such means
pretending they are recognisable from somewhere.

- **Names of Rates presets** — BEGINNER, STOCK, TRICKS, SHARP, FILMING. No configurator ships named
  presets: there is nothing to match and nothing to recognise. It is part of the interface, so it is
  translated. The values inside them — Rates, Centre Sensitivity, Expo — are terms and stay as they
  are.
- **Names of pages and sections** of the setup window — CONTROLS, CHECKS, STATUS, DEBUG, and the
  groups TRANSMITTER · STAYS and DRONE · CONSUMABLE. Interface, not terms. There is one exception:
  the **Rates** page is named with a term, because it is named after exactly the value it sets.
- **Action labels** — bind, invert, save, close, remember, jump.

## Units

- **metres** — altitude, distance, span. A game square is horizontally about a metre, a floor is 2.45 m.
- **km/h** — speed. The model counts in m/s, the screen shows km/h.
- **°/s** — rotation speed (Rates).
- **milliohms** — internal resistance of the battery (`packR` in the settings).
- **mAh** — capacity.
- **percent** — charge, Link, wetness, motor shares.
- `nan` in diagnostics means "computed into not-a-number", not zero.
