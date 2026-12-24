# The analog picture: why it looks like that and how to build it

The task is not to “sprinkle some noise” but to reproduce a specific signal chain: a cheap camera
with a wide lens, a frequency-modulated 5.8 GHz transmitter, goggles. Every noticeable trait of the
picture comes from a specific place in this chain, and if you understand where from, the filter is
assembled from a few honest layers instead of a pile of effects tuned by eye.

## Lens: fisheye and vignette

Analog FPV cameras have a 2.1–2.5 mm lens, which is 150–170° diagonally. Two things follow at once.

**Barrel distortion.** Straight lines bend outwards from the centre, more towards the edges. The
standard model is a series in radius: `r' = r * (1 + k1*r² + k2*r⁴)`, where `r` is the distance from
the frame centre as a fraction of the half-width. For such a lens `k1` is about 0.10–0.25, `k2` is small
and often unnecessary. Our FOV is already 135, so we partly have the geometry as it is; what we need
is the curvature itself.

**Vignette.** A small lens loses light towards the edges roughly by a `cos⁴` law of the angle. That
is also where the rounded dark corners on both samples come from: it is not a frame, it is the lens.

## Camera: where the colour comes from

What the pilot describes as “saturated reds and oranges” is not a stylisation but the sensor's
habits:

- **Unrestrained automatic gain.** The camera sets exposure by the centre of the frame, so the sky
  blows out to pure white and shadows sink into black. This is plain to see on the first sample: the
  sky is white, with no detail in it at all.
- **Warm shift.** The white balance on cheap sensors drifts warm, and the red channel is usually
  amplified more than the others.
- **Saturation in red and orange.** The composite signal carries colour on a separate narrow-band
  subcarrier, and the red-orange part survives it better than the blue-green: blues fade noticeably
  while warm colours remain.

Recipe: raise the exposure and let the highlights blow out, shift the balance warm, raise the
saturation of the warm part and lower the cold one, crush the shadows a bit.

## Transmitter: why the noise is not “snow”

The most common mistake is to scatter uniform per-pixel snow. In analog FPV the noise is different,
because the modulation is frequency modulation and what goes wrong is not a dot but a **stretch of a
line**:

- **Horizontal dashes and streaks** — exactly what is visible on the second sample: the demodulator
  misses on a segment of a line, and you get a black or white dash a few pixels long. This is the
  main sign of analog FPV, not grain.
- **Colour ripple separate from luminance.** Colour rides on a subcarrier, and noise in it gives
  green-magenta blotches unrelated to the luminance picture.
- **Loss of sync.** When the signal dips, lines shift horizontally: the frame “tears” into bands,
  and in a deep dip it slides off altogether.
- **Interference bars** slowly crawling across the frame, from other transmitters and motors.
- **Total loss** is not a black screen but a wall of noise: the receiver is listening to empty air.

Important: all this depends on more than distance. The main enemy is **obstacles between the
antennas** and the orientation of the antenna itself: a drone turned side-on to the pilot loses more
signal than one that has flown twice as far. How to count obstacles with a ray is in
`docs/references.md`.

## Colour: what the analog chain actually does to it

This is the most interesting part, and it is almost all about lack of bandwidth.

**Colour has seven times less bandwidth than luminance.** In a composite signal luminance takes about
4 MHz, while colour rides on a subcarrier with a bandwidth of about 0.6. Three consequences follow,
and they are what make the picture recognisable:

- colour **smears sideways** far more than luminance detail: a red sign drags a pink trail a dozen
  pixels to the right;
- fine coloured detail **turns grey**: there is simply not enough bandwidth for it;
- a sharp luminance edge gives rise to **false colour**: a striped fence or a grille shimmers with a
  rainbow ripple. This is called cross-colour, and it is what gives analog away instantly.

**Colour dies before luminance.** On a weak signal the first thing to fall apart is not the image but
the saturation: the picture first fades almost to black and white and only then drowns in noise. For
us that is a gift: the link becomes visible through colour, not just ripple.

**Hue drifts on phase error.** This is what earned NTSC the name Never The Same Colour: colours
drift towards green or magenta in whole areas of the frame.

**Noise in colour comes in blotches, not dots.** The narrow band smooths the noise horizontally, so
the colour garbage is large and sluggish, unlike the fine luminance grain.

Recipe, if we manage to reach the colour: saturation falls with link quality before anything else, a
constant warm shift, blown highlights, colour smeared sideways by a few pixels, a slight rainbow
along luminance edges, colour noise in large blotches.

## What else gives analog away besides noise

A breakdown by telltale signs, marking whether we can reach each one or not. An overlay pass does not
see the picture, so everything geometric and everything that depends on pixel brightness is out of
its reach — but half of the signs are not of that kind.

| Sign | Where it comes from | Can we? |
|---|---|---|
| **4:3 frame** | analog cameras shoot 4:3, in wide goggles there are black margins at the sides | **yes, for free** |
| **Interlacing** | the frame comes as two fields, even and odd lines in turn, 50-60 fields per second | **yes**, as a line structure |
| **Softness** | signal bandwidth cuts off fine detail | no, needs the picture |
| **Line dropouts, ripple, tearing** | frequency modulation | **yes**, already done |
| **Total dropouts for fractions of a second** | the antenna hit a polarisation null | **yes** |
| **Vignette** | the 2.1 mm lens | **yes**, already done |
| **Jello** | rolling shutter: lines are read top to bottom, vibration shifts them differently | no, geometry |
| **Barrel distortion** | 150-170 degrees | no, geometry |
| **Auto-gain swing** | the camera sets exposure by the frame centre: point at the sky and the frame darkens and comes back within half a second | **yes, indirectly**: we know where the camera is looking and can darken when it is raised to the sky |
| **Blown highlights, warm shift, fading on a weak signal** | the sensor and the narrow colour band | only through a snippet (below) |

The main thing from this list: **4:3 and interlacing give more recognition than any noise**, and both
are free. A viewer identifies analog by the frame shape and line structure before having time to
notice the grain.

## How we can reach the colour

The overlay pass does not see the frame's colour: Viewpoint gives it only depth, normals and albedo.
But addons have a second way: **snippets**. `AddonSnippets.add(SnippetPoint.COLOUR_END, ...)`
inserts a piece of GLSL at the end of Viewpoint's own shader, where the colour is still at hand, and
`AddonShaders.values().declare(...)` gives a uniform that can be changed every frame. That is, the
snippet is compiled once at load, and is turned on and off by an **existing uniform** — with no
recompilation and no hitch, so the requirement for instant switching is met.

What is missing to write this: the name of the variable holding the colour at the insertion point.
The snippet checker only lets through names of the form `uX`, `vX`, `aX`, `vp_*` and `addon_*`, but
in the shader itself the colour lives in `color`, which does not fit — so the host must be passing it
in under another name. One question to the Viewpoint author, and the way is open.

## How to drive it

A single number `q`, link quality from 0 to 1, drives all the layers at once, and separately from it
`qDrop`, the sharpness of the fall: a breakup must be rougher than a slow fade. The channel layout
comes from the ArmaFPV analysis (again in `references.md`): colour, grain, blur, chromatic
aberration, radial blur, “wet film”.

## What others have already written

No ready-made open filter specifically for analog FPV turned up — there are general retro effects,
from which the suitable parts have to be assembled:

- [Lost Signal VHS](https://modrinth.com/shader/lost-signal-vhs) — **MIT**, and in essence the
  closest of all: tracking tears, head noise, RF dropouts, NTSC and PAL modes. Written for
  Minecraft, but the interesting part is precisely the signal one.
- [Analog CRT Shader](https://godotshaders.com/shader/crt-video-like-shader/) — distortion with
  selectable barrel, grain at frame rate, vignette. Check the licence on the page.
- [CRT + VHS Effects](https://godotshaders.com/shader/crt-vhs-effects-compatibility-mode-safe/) —
  noise, vignette, scanlines, barrel/pincushion.
- [VHS Shader](https://godotshaders.com/shader/vhs-shader/) — vertical jitter and colour smearing.
- [VCR Analog Distortions](https://godotshaders.com/shader/vcr-analog-distortions/) —
  **CC BY-NC-SA**, that is, non-commercial: the code must not be taken if the mod goes to Steam. Good
  only as a reference.

## Our limitation, to be resolved before writing code

The game draws our OSD on top of the scene, while the Viewpoint shader works on the scene. So the
filter will land **under** the digits, and they will stay perfectly clean on a rippling background —
whereas on the sample the ripple lies on them too, because in the analog chain the camera burns the
OSD into the video signal. Either draw the OSD inside the same pass, or spoil it separately by the
same means: with its own grain, its own line dropouts and jitter driven by the same `q`.
