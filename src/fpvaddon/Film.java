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

    /** Registers the pass. Called once, when the addon starts. */
    void attach(AddonContext ctx) {
        ctx.render().draw(DrawPoint.FINAL, this::draw);
    }

    private void draw(DrawContext ctx) {
        if (broken) return;
        double strength = fpv.Drone.filmStrength();
        if (strength <= 0.001) return;          // not flying: not a single instruction spent

        try {
            if (program == null) program = ctx.gpu().program(VERTEX, FRAGMENT);
            program.set("uRes", ctx.width(), ctx.height())
                   .set("uTime", (float) ctx.view().seconds())
                   .set("uQuality", (float) fpv.Drone.linkQuality())
                   .set("uOn", (float) strength)
                   .set("uFrame43", fpv.Drone.framed43() ? 1f : 0f)
                   .set("uSky", (float) fpv.Drone.skyward());
            ctx.gpu().fullscreen(program);
        } catch (Throwable t) {
            // A filter that will not build must never keep the drone on the ground.
            broken = true;
            fpv.Main.warn("film not drawn (" + t + ")");
        }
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
            "    vec2 px = vUv * uRes;",
            "    float bad = clamp(1.0 - uQuality, 0.0, 1.0) * uOn;",
            "    float n = hash(floor(px) + floor(uTime * 50.0));",
            "",
            "    // The shape of the frame. Analogue cameras are 4:3, so in wide goggles there",
            "    // are black bars down the sides - and a viewer recognises that shape as",
            "    // analogue before noticing a single speck of grain. It is the cheapest",
            "    // authenticity there is.",
            "    if (uFrame43 > 0.5) {",
            "        float half43 = (uRes.y * 4.0 / 3.0) / uRes.x * 0.5;",
            "        if (abs(vUv.x - 0.5) > half43) { colour = vec4(0.0, 0.0, 0.0, 1.0); return; }",
            "    }",
            "",
            "    // Interlace. The picture arrives as two fields, odd lines then even, fifty",
            "    // times a second - so there is always a faint line structure, and it swaps",
            "    // which lines are fresh. Like the frame shape, it is read as video long",
            "    // before any noise is.",
            "    float field = mod(floor(uTime * 50.0), 2.0);",
            "    if (mod(floor(px.y), 2.0) == field) {",
            "        if (hash(px + 71.0) < 0.22 * uOn) { colour = vec4(0.0, 0.0, 0.0, 0.30); return; }",
            "    }",
            "",
            "    // The camera hunting its exposure. A cheap sensor meters the middle of the",
            "    // frame, so pointing at the sky darkens everything and it crawls back over",
            "    // half a second. We cannot read the picture, but we know where the camera is",
            "    // looking, and looking up is the case that does it.",
            "    if (uSky > 0.01 && n < uSky * 0.30 * uOn) {",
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
            "    vec2 d = (vUv - 0.5) * vec2(1.0, uRes.y / uRes.x) * 2.0;",
            "    float rad = length(d);",
            "    float fall = 1.0 - 1.0 / (1.0 + rad * rad * 1.1);",
            "    if (rad > 1.5) { colour = vec4(0.0, 0.0, 0.0, 1.0); return; }",
            "    if (n < fall * 0.16 * uOn) { colour = vec4(0.0, 0.0, 0.0, 0.55); return; }",
            "",
            "    // Warmth, a few pixels in a hundred: the sensor runs warm and the colour",
            "    // subcarrier carries reds better than blues, so the feed leans amber.",
            "    if (hash(px * 0.37 + floor(uTime * 24.0) * 2.3) > 1.0 - 0.022 * uOn) {",
            "        colour = vec4(0.75, 0.45, 0.18, 0.35);",
            "        return;",
            "    }",
            "",
            "    // Grain: just enough to live, more as the link goes.",
            "    if (n > 1.0 - (0.008 + 0.16 * bad)) {",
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
