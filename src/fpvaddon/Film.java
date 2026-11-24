/*
 * FPV Drone for Project Viewpoint
 * Copyright (C) 2026 ViewpointFPVDrone authors
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version. It is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
 * PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package fpvaddon;

import viewpoint.api.AddonContext;
import viewpoint.api.render.DrawContext;
import viewpoint.api.render.DrawPoint;
import viewpoint.api.render.GpuProgram;

/**
 * The analogue video link, drawn over the finished frame.
 *
 * What a 5.8 GHz analogue feed does to a picture is not a uniform snow. The modulation is
 * frequency, so the demodulator does not get a pixel wrong - it gets a stretch of a scan line
 * wrong, and you see horizontal dashes. Colour rides a separate subcarrier with its own noise,
 * which is why the speckle is green and magenta rather than grey. The lens is 2.1 mm and loses
 * light towards the corners by roughly the fourth power of the cosine, so the frame is dark at
 * the edges and black in the corners. And when the link really goes, whole bands of lines land
 * in the wrong place.
 *
 * None of that needs the picture underneath, which is the point: Viewpoint hands an addon the
 * depth, the normals and the albedo but not the finished colour, so a true post-process - the
 * lens barrel, the blown highlights - is not available here. Everything this draws is laid over
 * the top, and everything it does not draw is discarded rather than blended, so it looks the
 * same whether or not the pass happens to have blending enabled.
 *
 * The one thing it must never do is stall. The program is built once and kept; switching the
 * filter on is a boolean, because a pilot putting the goggles on cannot wait for a shader.
 */
final class Film {
    private GpuProgram program;
    private boolean broken;
    private int failures;

    /** Registers the pass. Called once, when the addon starts. */
    void attach(AddonContext ctx) {
        ctx.render().draw(DrawPoint.FINAL, this::draw);
    }

    private void draw(DrawContext ctx) {
        fpv.Fisheye.draw(ctx);
        if (broken) return;
        double strength = fpv.Drone.filmStrength();
        if (strength <= 0.001) return;          // not flying: not a single instruction spent

        try {
            if (program == null) program = ctx.gpu().program(VERTEX, FRAGMENT);
            program.set("uRes", ctx.width(), ctx.height())
                   .set("uTime", wrapped(ctx.view().seconds()))
                   .set("uQuality", (float) fpv.Drone.linkQuality())
                   .set("uOn", (float) strength)
                   .set("uFrame43", fpv.Drone.framed43() ? 1f : 0f)
                   .set("uSky", (float) fpv.Drone.skyward());
            ctx.gpu().fullscreen(program);
        } catch (Throwable t) {
            // Throw the program away and try again later, a few times.
            //
            // Viewpoint rebuilds its own pipeline from time to time - a shader pack relinking
            // mid-session is a normal thing for it to do - and a program made before that is
            // no good afterwards. Giving up for ever on the first failure would leave the
            // filter dead until the game was restarted, with nothing to say why; giving up
            // never would hammer a genuine error sixty times a second. So: drop it, wait, and
            // let three real failures be the end of it.
            program = null;
            if (++failures >= 3) {
                broken = true;
                fpv.Main.warn("film given up after three failures (" + t + ")");
            } else {
                fpv.Main.warn("film pass failed, will rebuild (" + t + ")");
            }
        }
    }

    /**
     * The clock, folded back on itself every ten minutes.
     *
     * This is why the picture went black. The time goes into the shader as a 32 bit float and
     * every grain of noise in the pass comes from fract(sin(x) * 43758), which needs x to be a
     * number that still has digits left in it. After an hour of play the seconds are in the tens
     * of thousands, multiplied by fifty for the field counter they are in the millions, and sine
     * of a million in single precision is not a number any more: every pixel on the screen gets
     * handed the same "random" value. The whole frame then takes the same branch at once - and
     * since those branches paint grain and dimming, the whole frame goes dark together, creeping
     * in from the corners where the vignette asks for most of it. Leave the game paused long
     * enough and it is black from edge to edge.
     *
     * Ten minutes of seconds keeps every argument small, and noise does not care that its clock
     * wrapped: it is noise. The wrap also keeps the animation smooth, which a float holding
     * eighty thousand seconds cannot - at that size it cannot count a sixtieth of a second.
     */
    private static float wrapped(double seconds) {
        double t = seconds % 600.0;
        return (float) (t < 0 ? t + 600.0 : t);
    }

    /**
     * A triangle that covers the screen, built from the vertex index so it needs no buffer of
     * its own and no agreement about attribute names.
     */
    private static final String VERTEX = String.join("\n",
            "#version 330 core",
            "out vec2 vUv;",
            "void main() {",
            "    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));",
            "    vUv = p;",
            "    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);",
            "}");

    private static final String FRAGMENT = String.join("\n",
            "#version 330 core",
            "in vec2 vUv;",
            "out vec4 colour;",
            "uniform vec2 uRes;",
            "uniform float uTime;",
            "uniform float uQuality;",
            "uniform float uOn;",
            "uniform float uFrame43;",   // black bars down the sides, as a 4:3 camera gives
            "uniform float uSky;",       // how far the camera is pointed up, 0 to 1
            "",
            "float hash(vec2 p) {",
            "    // Folded first, for the same reason the clock is: this is asked for pixel",
            "    // numbers added to field counters, and sine only behaves while its argument",
            "    // is small. Past a few million it returns the same thing for everything, and",
            "    // noise that is the same everywhere is not noise, it is a sheet of paint.",
            "    p = mod(p, 2048.0);",
            "    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);",
            "}",
            "",
            "// Everything here is drawn softly and sparsely, and the reason is worth writing",
            "// down. A vignette dims the picture; this pass cannot multiply what is under it,",
            "// only put something over it. The first attempt turned dimming into dither - at",
            "// the edge the light falls by nearly half, so nearly half the pixels went solid",
            "// black - and a half-black grid is not a dark corner, it is a screen door. It was",
            "// painful to look at and it was right to be: dither stands in for dimming only",
            "// when it is thin. So the densities here are small, and what is drawn carries an",
            "// alpha, which costs nothing if the pass is not blended and is exactly right if",
            "// it is.",
            "void main() {",
            "    // Nothing geometric is drawn without a believable frame size. The two branches",
            "    // below that paint solid black - the side bars and the edge of the lens - are",
            "    // both worked out from the shape of the frame, so a size that arrives wrong",
            "    // paints the screen black rather than drawing a vignette on it. Better to lose",
            "    // the vignette for a frame than the picture.",
            "    if (uRes.x < 16.0 || uRes.y < 16.0) { discard; }",
            "    float aspect = clamp(uRes.y / uRes.x, 0.45, 1.0);",
            "    vec2 px = vUv * uRes;",
            "    float bad = clamp(1.0 - uQuality, 0.0, 1.0) * uOn;",
            "    float n = hash(floor(px) + floor(uTime * 50.0));",
            "",
            "    // The shape of the frame. Analogue cameras are 4:3, so in wide goggles there",
            "    // are black bars down the sides - and a viewer recognises that shape as",
            "    // analogue before noticing a single speck of grain. It is the cheapest",
            "    // authenticity there is.",
            "    if (uFrame43 > 0.5) {",
            "        float half43 = clamp(aspect * 4.0 / 3.0 * 0.5, 0.25, 0.5);",
            "        if (abs(vUv.x - 0.5) > half43) { colour = vec4(0.0, 0.0, 0.0, 1.0); return; }",
            "    }",
            "",
            "    // Interlace. The picture arrives as two fields, odd lines then even, fifty",
            "    // times a second - so there is always a faint line structure, and it swaps",
            "    // which lines are fresh. Like the frame shape, it is read as video long",
            "    // before any noise is.",
            "    float field = mod(floor(uTime * 50.0), 2.0);",
            "    if (mod(floor(px.y), 2.0) == field) {",
            "        if (hash(px + 71.0) < 0.10 * uOn) { colour = vec4(0.0, 0.0, 0.0, 0.28); return; }",
            "    }",
            "",
            "    // The camera hunting its exposure. A cheap sensor meters the middle of the",
            "    // frame, so pointing at the sky darkens everything and it crawls back over",
            "    // half a second. We cannot read the picture, but we know where the camera is",
            "    // looking, and looking up is the case that does it.",
            "    if (uSky > 0.01 && n < uSky * 0.18 * uOn) {",
            "        colour = vec4(0.0, 0.0, 0.0, 0.45);",
            "        return;",
            "    }",
            "",
            "    // And the antenna finding a null: a tenth of a second where there is nothing",
            "    // but snow, whatever the distance. Analogue links do this and it is half of",
            "    // why pilots fly with their antennas just so.",
            "    float blackout = hash(vec2(floor(uTime * 8.0), 19.0));",
            "    if (blackout > 1.0 - (0.004 + 0.05 * bad)) {",
            "        colour = vec4(vec3(hash(px + uTime * 11.0)), 0.85);",
            "        return;",
            "    }",
            "",
            "    // The lens: a soft fall towards the edge, thin enough to read as shading.",
            "    vec2 d = (vUv - 0.5) * vec2(1.0, aspect) * 2.0;",
            "    float rad = length(d);",
            "    float fall = 1.0 - 1.0 / (1.0 + rad * rad * 1.1);",
            "    if (rad > 1.5) { colour = vec4(0.0, 0.0, 0.0, 1.0); return; }",
            "    if (n < fall * 0.09 * uOn) { colour = vec4(0.0, 0.0, 0.0, 0.5); return; }",
            "",
            "    // Warmth, a few pixels in a hundred: the sensor runs warm and the colour",
            "    // subcarrier carries reds better than blues, so the feed leans amber.",
            "    if (hash(px * 0.37 + floor(uTime * 24.0) * 2.3) > 1.0 - 0.010 * uOn) {",
            "        colour = vec4(0.75, 0.45, 0.18, 0.35);",
            "        return;",
            "    }",
            "",
            "    // Grain: just enough to live, more as the link goes.",
            "    if (n > 1.0 - (0.003 + 0.14 * bad)) {",
            "        colour = vec4(vec3(hash(px.yx + uTime)), 0.45 + 0.4 * bad);",
            "        return;",
            "    }",
            "",
            "    // Dropouts: a stretch of a line, not a dot - frequency modulation gets a run",
            "    // of samples wrong at a time. These are meant to be hard; they are the thing",
            "    // that makes a picture read as radio rather than as old film.",
            "    float row = floor(px.y);",
            "    float runs = 2.0 + 55.0 * bad;",
            "    float seg = floor(px.x / (8.0 + 26.0 * hash(vec2(row, 3.0))));",
            "    if (hash(vec2(seg, row) + floor(uTime * 30.0) * 1.7) > 1.0 - runs / 1400.0) {",
            "        colour = vec4(vec3(step(0.5, hash(vec2(row, seg) + uTime))), 0.9);",
            "        return;",
            "    }",
            "",
            "    // Chroma speckle, only once the link is actually suffering.",
            "    if (bad > 0.15 && hash(px * 0.5 + uTime * 3.0) > 1.0 - 0.09 * bad) {",
            "        float green = step(0.5, hash(px + 11.0));",
            "        colour = vec4(green > 0.5 ? vec3(0.30, 0.75, 0.35)",
            "                                  : vec3(0.70, 0.30, 0.70), 0.75);",
            "        return;",
            "    }",
            "",
            "    // And when it really goes: bands of lines arrive torn and streaked sideways.",
            "    float band = floor(px.y / (10.0 + 30.0 * hash(vec2(floor(uTime * 7.0), 1.0))));",
            "    if (bad > 0.45 && hash(vec2(band, floor(uTime * 7.0))) > 1.0 - (bad - 0.45) * 1.5) {",
            "        colour = vec4(vec3(0.15 + 0.8 * hash(vec2(floor(px.x / 9.0), band) + uTime)), 0.85);",
            "        return;",
            "    }",
            "",
            "    discard;",
            "}");
}
