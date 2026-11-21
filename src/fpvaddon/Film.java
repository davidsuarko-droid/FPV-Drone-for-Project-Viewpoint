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
                   .set("uOn", (float) strength);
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
            "",
            "float hash(vec2 p) {",
            "    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);",
            "}",
            "",
            "void main() {",
            "    vec2 px = vUv * uRes;",
            "    float bad = clamp(1.0 - uQuality, 0.0, 1.0) * uOn;",
            "    float n = hash(floor(px) + floor(uTime * 50.0));",
            "",
            "    // The lens. A 2.1 mm lens loses light towards the edge by about the fourth",
            "    // power of the cosine of the angle: a long soft fall that starts near the",
            "    // middle. The first try cut a hard black circle, which reads as a mask laid",
            "    // over the game rather than as glass in front of it.",
            "    vec2 d = (vUv - 0.5) * vec2(1.0, uRes.y / uRes.x) * 2.0;",
            "    float rad = length(d);",
            "    float cosA = 1.0 / sqrt(1.0 + rad * rad * 1.35);",
            "    float dark = (1.0 - pow(cosA, 4.0)) * 0.95 * uOn;",
            "    if (rad > 1.42) { colour = vec4(0.0, 0.0, 0.0, 1.0); return; }",
            "    if (n < dark) { colour = vec4(0.0, 0.0, 0.0, 1.0); return; }",
            "",
            "    // Warmth, laid on as a sparse amber dither. The sensor runs warm and the",
            "    // colour subcarrier carries reds and oranges better than blues, so an analogue",
            "    // feed leans amber. Scattering warm pixels thinly does to the eye what a grade",
            "    // would do - and needs no access to the picture underneath, which this pass",
            "    // does not get.",
            "    float warmth = hash(px * 0.37 + floor(uTime * 24.0) * 2.3);",
            "    if (warmth > 1.0 - (0.055 + 0.05 * bad) * uOn) {",
            "        float k = hash(px + 5.0);",
            "        colour = vec4(0.62 + 0.25 * k, 0.34 + 0.18 * k, 0.12, 1.0);",
            "        return;",
            "    }",
            "",
            "    float grain = (0.020 + 0.30 * bad) * uOn;",
            "    if (n > 1.0 - grain) {",
            "        colour = vec4(vec3(hash(px.yx + uTime)), 1.0);",
            "        return;",
            "    }",
            "",
            "    // A bar of interference crawling up the frame. Analogue video almost always",
            "    // carries one - another transmitter, the motors, the video lead - and it is",
            "    // what stops a still frame looking like a photograph with grain on it.",
            "    float barY = fract(vUv.y + uTime * 0.07);",
            "    float bar = smoothstep(0.03, 0.0, abs(barY - 0.5)) * uOn;",
            "    if (bar > 0.02 && n < bar * (0.35 + 0.4 * bad)) {",
            "        colour = vec4(vec3(0.45 + 0.5 * hash(px + uTime * 3.0)), 1.0);",
            "        return;",
            "    }",
            "",
            "    // Dropouts: a stretch of a line, not a dot. Frequency modulation gets a run of",
            "    // samples wrong at a time, and these dashes are what make a picture read as",
            "    // radio rather than as old film.",
            "    float row = floor(px.y);",
            "    float runs = 4.0 + 60.0 * bad;",
            "    float seg = floor(px.x / (8.0 + 26.0 * hash(vec2(row, 3.0))));",
            "    if (hash(vec2(seg, row) + floor(uTime * 30.0) * 1.7) > 1.0 - runs / 900.0) {",
            "        colour = vec4(vec3(step(0.5, hash(vec2(row, seg) + uTime))), 1.0);",
            "        return;",
            "    }",
            "",
            "    // Colour speckle. Chroma rides its own subcarrier and fails on its own, which",
            "    // is why a failing analogue picture goes green and magenta rather than grey.",
            "    if (hash(px * 0.5 + uTime * 3.0) > 1.0 - 0.12 * bad) {",
            "        float green = step(0.5, hash(px + 11.0));",
            "        colour = vec4(green > 0.5 ? vec3(0.30, 0.75, 0.35)",
            "                                  : vec3(0.70, 0.30, 0.70), 1.0);",
            "        return;",
            "    }",
            "",
            "    // And when it really goes: whole bands of lines arrive torn, streaked sideways",
            "    // the way a line that has lost its sync lands in the wrong place.",
            "    float band = floor(px.y / (10.0 + 30.0 * hash(vec2(floor(uTime * 7.0), 1.0))));",
            "    if (bad > 0.4 && hash(vec2(band, floor(uTime * 7.0))) > 1.0 - (bad - 0.4) * 1.4) {",
            "        colour = vec4(vec3(0.15 + 0.8 * hash(vec2(floor(px.x / 9.0), band) + uTime)), 1.0);",
            "        return;",
            "    }",
            "",
            "    discard;",
            "}");
}
