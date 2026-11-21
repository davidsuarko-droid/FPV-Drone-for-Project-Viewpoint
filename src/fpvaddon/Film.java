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
            "uniform float uQuality;",   // 1 a clean link, 0 nothing but noise
            "uniform float uOn;",        // 0 off, 1 full
            "",
            "float hash(vec2 p) {",
            "    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);",
            "}",
            "",
            "void main() {",
            "    vec2 px = vUv * uRes;",
            "    float bad = clamp(1.0 - uQuality, 0.0, 1.0) * uOn;",
            "",
            "    // The corners of the lens. A 2.1 mm lens throws a circle, not a rectangle: the",
            "    // frame is dark at the edges and gone in the corners, and that shape alone",
            "    // reads as 'through an eyepiece' before any noise is added.",
            "    vec2 d = (vUv - 0.5) * vec2(1.0, uRes.y / uRes.x) * 2.0;",
            "    float rad = length(d) / 1.08;",
            "    if (rad > 1.0) { colour = vec4(0.0, 0.0, 0.0, 1.0); return; }",
            "",
            "    // Towards the edge the picture dims. Dithered rather than blended, so it holds",
            "    // up whether or not this pass is blended - and dither is what a cheap sensor",
            "    // does in the dark anyway.",
            "    float dark = smoothstep(0.55, 1.0, rad) * (0.85 * uOn);",
            "    float n = hash(floor(px) + floor(uTime * 50.0));",
            "    if (n < dark) { colour = vec4(0.0, 0.0, 0.0, 1.0); return; }",
            "",
            "    // Grain: fine, always there on an analogue camera, heavier as the link goes.",
            "    float grain = (0.012 + 0.30 * bad);",
            "    if (n > 1.0 - grain) {",
            "        float v = hash(px.yx + uTime);",
            "        colour = vec4(vec3(v), 1.0);",
            "        return;",
            "    }",
            "",
            "    // Dropouts: a stretch of a line, not a dot. This is the signature of frequency",
            "    // modulation and the one thing that makes a picture read as analogue radio",
            "    // rather than as old film.",
            "    float row = floor(px.y);",
            "    float runs = 6.0 + 50.0 * bad;",
            "    float seg = floor(px.x / (8.0 + 26.0 * hash(vec2(row, 3.0))));",
            "    float hit = hash(vec2(seg, row) + floor(uTime * 30.0) * 1.7);",
            "    if (hit > 1.0 - runs / 900.0) {",
            "        float bright = step(0.5, hash(vec2(row, seg) + uTime));",
            "        colour = vec4(vec3(bright), 1.0);",
            "        return;",
            "    }",
            "",
            "    // Colour speckle. Chroma travels on its own subcarrier and fails on its own,",
            "    // which is why the mess is green and magenta instead of grey.",
            "    float chroma = hash(px * 0.5 + uTime * 3.0);",
            "    if (chroma > 1.0 - 0.10 * bad) {",
            "        float green = step(0.5, hash(px + 11.0));",
            "        colour = vec4(green > 0.5 ? vec3(0.30, 0.75, 0.35) : vec3(0.70, 0.30, 0.70), 1.0);",
            "        return;",
            "    }",
            "",
            "    // And when it really goes: whole bands of lines arrive wrong, a band at a time.",
            "    float band = floor(px.y / (14.0 + 40.0 * hash(vec2(floor(uTime * 6.0), 1.0))));",
            "    float tear = hash(vec2(band, floor(uTime * 6.0)));",
            "    if (bad > 0.55 && tear > 1.0 - (bad - 0.55) * 0.8) {",
            "        float v = hash(px + band) * 0.8 + 0.1;",
            "        colour = vec4(vec3(v), 1.0);",
            "        return;",
            "    }",
            "",
            "    discard;",   // everything the link got right is left exactly as it was
            "}");
}
