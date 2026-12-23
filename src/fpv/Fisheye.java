/*
 * FPV Drone for Project Viewpoint
 * Copyright (C) 2026 ViewpointFPVDrone authors
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version. See <https://www.gnu.org/licenses/> for the full text.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * With the linking exception in LICENSE-EXCEPTION.md (GPL section 7).
 */

package fpv;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;

import viewpoint.api.render.DrawContext;
import viewpoint.api.render.GpuProgram;

/**
 * The lens. Viewpoint draws a flat picture, where straight lines stay straight and the edges are
 * pulled out; an FPV camera has a fisheye, where the middle is close and the edges bend round.
 *
 * So the frame is drawn wider than it is shown and bent into shape: the finished picture is
 * copied into a texture of our own and put back through a shader. A point at an angle a off the
 * middle lands f tan(ka)/k away from it, where k is 1 for a flat lens and 0 for one that gives
 * every degree the same room.
 *
 * The price is sharpness in the middle, which is drawn smaller than it ends up. That is what the
 * slider trades.
 *
 * Viewpoint does not hand an addon the finished colour, so the copy is made with the game's own
 * OpenGL, by reflection: the game's jar is not compiled against, and is Java 25 besides.
 *
 * The same copy carries the analogue picture (FRAGMENT): it is the one place the picture itself
 * can be changed and not only painted over, and it runs only while the goggles show the drone.
 */
public final class Fisheye {
    private Fisheye() {}

    private static GpuProgram program;
    private static int failures, texture, texW, texH;
    private static volatile boolean alive;
    private static volatile double aspect = 9 / 16.0;       // height over width
    private static volatile double tanAcross;               // half the drawn frame, sideways

    private static double k() { return Math.max(0.02, 1 - (alive ? Drone.fisheye() : 0)); }

    /** f: how far off the middle one radian lands, in half widths of the screen. */
    static double focal(double fovDeg, double k, double aspect) {
        double f = k / Math.tan(k * Math.toRadians(fovDeg / 2));
        // Not wider than Viewpoint can draw: the corner of the screen within 78 degrees.
        double corner = Math.sqrt(1 + aspect * aspect);
        return Math.max(f, k * corner / Math.tan(k * Math.toRadians(78)));
    }

    /** How tall a flat picture has to be, in degrees, to have this lens's corners in it. */
    static double verticalFov(double fovDeg, double k, double aspect) {
        double corner = Math.sqrt(1 + aspect * aspect);
        double out = Math.atan(k * corner / focal(fovDeg, k, aspect)) / k;
        return Math.max(15, Math.min(150, Math.toDegrees(2 * Math.atan(Math.tan(out) * aspect / corner))));
    }

    static double verticalFov() { return verticalFov(Drone.cameraFov(), k(), aspect); }

    /** Where a place on the flat picture ends up, both -1..1 from the middle. In place. */
    static void bend(double[] ndc) {
        if (!alive || tanAcross <= 0 || !Drone.flying() || !Drone.seeing() || Drone.fisheye() < 0.02) return;
        bend(ndc, Drone.cameraFov(), k(), aspect, tanAcross);
    }

    static void bend(double[] ndc, double fovDeg, double k, double aspect, double tanAcross) {
        double tx = ndc[0] * tanAcross, ty = ndc[1] * aspect * tanAcross;
        double t = Math.sqrt(tx * tx + ty * ty);
        if (t < 1e-9) return;
        double r = focal(fovDeg, k, aspect) * Math.tan(k * Math.atan(t)) / k;
        ndc[0] = tx / t * r;
        ndc[1] = ty / t * r / aspect;
    }

    /**
     * The camera, drawn over the finished frame: the lens, then the analogue picture.
     *
     * Both need the picture itself, so both are one pass over our copy of it (DVD 08.12.2026,
     * after Analog Memories: the look worked out from real analogue feeds, not laid over the top
     * the way the old film was, which could only paint specks because it never had the picture).
     * The copy carries its mipmaps: the small levels are the glow round a light, and the smallest
     * but a few is what the exposure meters.
     */
    public static void draw(DrawContext c) {
        if (failures >= 3 || !Drone.flying() || !Drone.seeing()) { Exposure.reset(); metered = 0; return; }
        double film = Drone.filmStrength();
        boolean bent = Drone.fisheye() >= 0.02;
        try {
            if (program == null) program = c.gpu().program(VERTEX, FRAGMENT);
            boolean ready = alive;
            alive = true;
            float[] m = c.view().projection();
            tanAcross = 1 / Math.abs(m[0]);
            aspect = Math.abs(m[0] / m[5]);
            // The first frame was drawn before anybody knew there was a lens: shown as it is.
            if (!ready || (!bent && film <= 0.001)) return;
            int[] port = new int[4];
            call("GL11", "glGetIntegerv", VIEWPORT, port);
            int drawFbo = num("GL11", "glGetInteger", 0x8CA6), readFbo = num("GL11", "glGetInteger", 0x8CAA);
            int unit = num("GL11", "glGetInteger", 0x84E0);
            call("GL13", "glActiveTexture", TEXTURE0 + UNIT);
            int was = num("GL11", "glGetInteger", 0x8069), sampler = num("GL11", "glGetInteger", 0x8919);
            try {
                if (texture == 0 || texW != port[2] || texH != port[3]) {
                    if (texture != 0) call("GL11", "glDeleteTextures", texture);
                    texture = num("GL11", "glGenTextures");
                    texW = port[2]; texH = port[3];
                    levels = 1 + (int) Math.floor(Math.log(Math.max(1, Math.max(texW, texH))) / Math.log(2));
                    call("GL11", "glBindTexture", TEXTURE_2D, texture);
                    call("GL42", "glTexStorage2D", TEXTURE_2D, levels, 0x8058, texW, texH);  // RGBA8
                    call("GL11", "glTexParameteri", TEXTURE_2D, 0x2801, 0x2703);            // trilinear
                    call("GL11", "glTexParameteri", TEXTURE_2D, 0x2800, 0x2601);
                    call("GL11", "glTexParameteri", TEXTURE_2D, 0x2802, 0x812F);            // to the edge
                    call("GL11", "glTexParameteri", TEXTURE_2D, 0x2803, 0x812F);
                    metered = 0;                                                         // new sizes
                } else {
                    call("GL11", "glBindTexture", TEXTURE_2D, texture);
                }
                call("GL33", "glBindSampler", UNIT, 0);
                call("GL30", "glBindFramebuffer", READ_FRAMEBUFFER, drawFbo);
                call("GL11", "glCopyTexSubImage2D", TEXTURE_2D, 0, 0, 0, port[0], port[1], texW, texH);
                call("GL30", "glBindFramebuffer", READ_FRAMEBUFFER, readFbo);
                call("GL30", "glGenerateMipmap", TEXTURE_2D);
                int wrong = num("GL11", "glGetError");
                if (wrong != 0) throw new IllegalStateException("the copy of the frame: 0x" + Integer.toHexString(wrong));
                double[] expo = meterRead();
                double k = bent ? k() : 1;
                program.setInt("uPic", UNIT)
                       .set("uLens", (float) aspect, (float) focal(Drone.cameraFov(), k, aspect),
                               (float) k, (float) tanAcross)
                       .set("uBend", bent ? 1f : 0f)
                       .set("uRes", texW, texH)
                       .set("uTime", wrapped(c.view().seconds()))
                       .set("uLink", (float) Drone.linkQuality())
                       .set("uMotor", (float) Drone.motorLoad())
                       .set("uOn", (float) film)
                       .set("uFrame43", Drone.framed43() ? 1f : 0f)
                       .set("uExpo", (float) expo[0], (float) expo[1], (float) expo[2], levels - 1);
                c.gpu().fullscreen(program);
            } finally {
                call("GL13", "glActiveTexture", TEXTURE0 + UNIT);
                call("GL11", "glBindTexture", TEXTURE_2D, was);
                call("GL33", "glBindSampler", UNIT, sampler);
                call("GL13", "glActiveTexture", unit);
            }
        } catch (Throwable t) {
            program = null;
            alive = false;                               // a flat lens, and the rest as it was
            failures++;
            Main.warn("camera not drawn (" + t + (t.getCause() == null ? "" : ", " + t.getCause()) + ")"
                    + (failures >= 3 ? ", given up" : ""));
        }
    }

    /**
     * The clock, folded back on itself every ten minutes: the shader's noise comes from
     * fract(sin(x) * 43758), and a float holding hours of seconds is not a number sine can use
     * any more - every pixel gets the same "random" value and the screen goes dark at once.
     */
    static float wrapped(double seconds) {
        double t = seconds % 600.0;
        return (float) (t < 0 ? t + 600.0 : t);
    }

    // ---- the exposure meter: a tiny level of the copy, read two frames late

    private static final int PACK = 0x88EB, PACK_BINDING = 0x88ED;
    private static final int[] pbo = new int[3];
    private static int levels, metered, meterLevel, meterW, meterH, meterFailures;
    private static ByteBuffer meterBytes;

    /**
     * { gain, glare, threshold } for this frame, from the picture of two frames ago.
     *
     * Asking the video card for a picture it is still drawing makes the game wait for it. Three
     * buffers in turn, each read two frames after it was asked for, never wait. Anything wrong
     * here leaves a camera that does not adapt, and the rest of the picture as it is.
     */
    private static double[] meterRead() {
        double[] none = { 1, 0, 0.85 };
        if (meterFailures >= 3) return none;
        int binding = 0;
        try {
            binding = num("GL11", "glGetInteger", PACK_BINDING);
            if (metered == 0) {
                // About fifteen across: enough to tell the middle from the edges, a lamp from the wall.
                meterLevel = Math.max(0, Math.min(levels - 1, (int) Math.floor(Math.log(texH / 8.0) / Math.log(2))));
                meterW = Math.max(1, texW >> meterLevel);
                meterH = Math.max(1, texH >> meterLevel);
                meterBytes = ByteBuffer.allocateDirect(meterW * meterH * 4).order(ByteOrder.nativeOrder());
                for (int i = 0; i < 3; i++) {
                    if (pbo[i] == 0) pbo[i] = num("GL15", "glGenBuffers");
                    call("GL15", "glBindBuffer", PACK, pbo[i]);
                    call("GL15", "glBufferData", PACK, (long) meterW * meterH * 4, 0x88E1);   // stream read
                }
            }
            double[] out = none;
            if (metered >= 2) {
                call("GL15", "glBindBuffer", PACK, pbo[(metered + 1) % 3]);
                meterBytes.clear();
                call("GL15", "glGetBufferSubData", PACK, 0L, meterBytes);
                byte[] rgba = new byte[meterW * meterH * 4];
                meterBytes.get(rgba);
                out = Exposure.step(Exposure.meter(rgba, meterW, meterH));
            }
            call("GL15", "glBindBuffer", PACK, pbo[metered % 3]);
            call("GL11", "glGetTexImage", TEXTURE_2D, meterLevel, 0x1908, 0x1401, 0L);     // RGBA bytes
            metered++;
            return out;
        } catch (Throwable t) {
            meterFailures++;
            Main.warn("exposure not metered (" + t + ")" + (meterFailures >= 3 ? ", given up" : ""));
            metered = 0;
            return none;
        } finally {
            try { call("GL15", "glBindBuffer", PACK, binding); } catch (Throwable ignored) { }
        }
    }

    // ---- OpenGL, by name. Only calls made of whole numbers, yes or no, one array and one buffer.

    private static final int UNIT = 15;
    private static final int TEXTURE0 = 0x84C0, TEXTURE_2D = 0x0DE1, READ_FRAMEBUFFER = 0x8CA8, VIEWPORT = 0x0BA2;
    private static final Map<String, Method> found = new HashMap<>();

    private static int num(String cls, String name, Object... args) throws Exception {
        return (Integer) call(cls, name, args);
    }

    static Object call(String cls, String name, Object... args) throws Exception {
        String key = cls + name + args.length;
        Method m = found.get(key);
        if (m == null) {
            for (Method each : Class.forName("org.lwjgl.opengl." + cls).getMethods()) {
                Class<?>[] want = each.getParameterTypes();
                if (!each.getName().equals(name) || want.length != args.length) continue;
                boolean fits = true;
                for (int i = 0; i < want.length; i++) {
                    fits &= want[i] == (args[i] instanceof int[] ? int[].class
                            : args[i] instanceof Boolean ? boolean.class
                            : args[i] instanceof Long ? long.class
                            : args[i] instanceof ByteBuffer ? ByteBuffer.class : int.class);
                }
                if (fits) m = each;
            }
            if (m == null) throw new NoSuchMethodException(cls + "." + name);
            found.put(key, m);
        }
        return m.invoke(null, args);
    }

    private static final String VERTEX = String.join("\n",
            "#version 330 core",
            "out vec2 vUv;",
            "void main() {",
            "    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));",
            "    vUv = p;",
            "    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);",
            "}");

    /**
     * The camera and the radio, worked out from what an analogue feed is (DVD 08.12.2026: "смотри
     * реальные референсы"). The camera sends composite video - brightness with the colour on a
     * subcarrier, and a sync pulse before every line - and the transmitter sends that as FM. So:
     *   - the picture is soft, softer along a line than down it; colour softer still and a touch
     *     late; the camera's sharpening leaves a faint halo round an edge;
     *   - a small sensor has grain in the dark, rolls its highlights off, glows round a light and
     *     takes a moment to follow the light (uExpo, from Exposure);
     *   - a weak link is FM noise: short white and black streaks along the lines, colour blotches,
     *     lines out of time with each other (the sync), then the colour dropping out (the receiver
     *     loses the colour burst and shows black and white), then snow, a frame that tears and
     *     rolls - and through all of it a picture you can still fly by;
     *   - the antenna finding a null: a tenth of a second of snow, any distance.
     * Everything at the strength of the film slider (uOn); at 0 the picture is as the game drew it.
     * Never a grade of its own: the player's shaders made the colours, and they stay theirs.
     * uLens: height over width, f, k, half the drawn frame sideways. uExpo: gain, glare, the
     * brightness a light starts at, the last mip level.
     */
    private static final String FRAGMENT = String.join("\n",
            "#version 330 core",
            "in vec2 vUv;",
            "out vec4 colour;",
            "uniform sampler2D uPic;",
            "uniform vec4 uLens;",
            "uniform float uBend;",
            "uniform vec2 uRes;",
            "uniform float uTime;",
            "uniform float uLink;",
            "uniform float uMotor;",
            "uniform float uOn;",
            "uniform float uFrame43;",
            "uniform vec4 uExpo;",
            "",
            "const vec3 LUMA = vec3(0.299, 0.587, 0.114);",
            "",
            "// No sine: on the video card sine of a big number comes back coarse, and fract() of",
            "// it is exactly 0 far too often - the first try drew hundreds of streaks on a clean",
            "// link and laid diagonal stripes through the snow. This one is arithmetic only.",
            "float hash(vec2 p) {",
            "    vec3 q = fract(vec3(mod(p, 4096.0).xyx) * 0.1031);",
            "    q += dot(q, q.yzx + 33.33);",
            "    return fract((q.x + q.y) * q.z);",
            "}",
            "// Smooth noise along one line, -1..1.",
            "float wave(float x, float seed) {",
            "    float i = floor(x), f = fract(x);",
            "    f = f * f * (3.0 - 2.0 * f);",
            "    return mix(hash(vec2(i, seed)), hash(vec2(i + 1.0, seed)), f) * 2.0 - 1.0;",
            "}",
            "// Where on the drawn picture a place on the screen comes from: through the lens.",
            "vec2 lens(vec2 uv) {",
            "    if (uBend < 0.5) return uv;",
            "    vec2 p = (uv * 2.0 - 1.0) * vec2(1.0, uLens.x);",
            "    float r = length(p);",
            "    float a = atan(uLens.z * r / uLens.y) / uLens.z;",
            "    vec2 t = r < 1e-5 ? vec2(0.0) : p / r * tan(min(a, 1.5));",
            "    return t / (uLens.w * vec2(1.0, uLens.x)) * 0.5 + 0.5;",
            "}",
            "vec3 pic(vec2 s) { return textureLod(uPic, s, 0.0).rgb; }",
            "float lum(vec2 s) { return dot(pic(s), LUMA); }",
            "",
            "void main() {",
            "    if (uRes.x < 16.0 || uRes.y < 16.0) { colour = vec4(pic(vUv), 1.0); return; }",
            "    float aspect = clamp(uRes.y / uRes.x, 0.45, 1.0);",
            "    // Analogue cameras are 4:3: black bars down the sides of wide goggles.",
            "    if (uFrame43 > 0.5) {",
            "        float half43 = clamp(aspect * 4.0 / 3.0 * 0.5, 0.25, 0.5);",
            "        if (abs(vUv.x - 0.5) > half43) { colour = vec4(0.0, 0.0, 0.0, 1.0); return; }",
            "    }",
            "    float on = clamp(uOn, 0.0, 1.0);",
            "    // A good link is clean: analogue holds its picture to well under the halfway mark,",
            "    // and stays flyable with most of the frame noise.",
            "    float bad = clamp((0.7 - uLink) / 0.7, 0.0, 1.0) * on;",
            "    float px = max(1.0, uRes.y / 1080.0);",               // one 1080p pixel, in pixels
            "    float field = floor(uTime * 50.0);",                    // fifty fields a second
            "    float line = floor((1.0 - vUv.y) * 576.0);",            // the camera's own lines
            "",
            "    // 1. The lines out of time. Every line a hair early or late even on a good link;",
            "    // as it weakens the sync jitters, and near the end whole bands slip sideways.",
            "    float shift = (hash(vec2(line, field)) - 0.5) * (0.25 * on + 7.0 * bad * bad)",
            "                + wave(line * 0.05 + uTime * 3.0, 7.0) * 9.0 * bad * bad;",
            "    float tear = floor(line / (8.0 + 24.0 * hash(vec2(floor(uTime * 7.0), 1.0))));",
            "    // The hum bar (DVD 08.12.2026: \"шум аналоговой камеры, который проходит сверху вниз\"):",
            "    // the camera's and the transmitter's mains of slightly different beat, a soft band",
            "    // rolling down the picture every few seconds; in it the lines waver and the picture",
            "    // breathes a little lighter. Stronger as the link weakens.",
            "    float yTop = 1.0 - vUv.y;",
            "    float bd = fract(yTop - uTime * 0.12 + 0.5) - 0.5;",
            "    float band = exp(-bd * bd / 0.006) * on;",
            "    shift += wave(line * 0.3 + uTime * 40.0, 23.0) * band * (1.6 + 3.0 * bad);",
            "    // The motors: their switching gets onto the camera's power as fine lines drifting",
            "    // down the picture, more of them and faster the harder the motors work.",
            "    float load = clamp(uMotor, 0.0, 1.0) * on;",
            "    float hum = wave(line * 0.45 - uTime * (25.0 + 70.0 * load), 31.0);",
            "    float patch = clamp(wave(line * 0.012 - uTime * 0.6, 41.0) * 1.5 + 0.4, 0.0, 1.0);",
            "    float motorLines = hum * patch * load;",
            "    shift += motorLines * 0.8;",
            "    if (hash(vec2(tear, floor(uTime * 7.0))) > 1.0 - max(bad - 0.45, 0.0) * 1.3)",
            "        shift += (hash(vec2(tear, field + 3.0)) - 0.35) * 70.0;",
            "    vec2 s = lens(vUv + vec2(shift * px / uRes.x, 0.0));",
            "",
            "    // 2. The camera's signal. Brightness is soft (DVD 08.12.2026: \"слегка размытость, как в",
            "    // аналоговой камере\"): some 600 lines across, less than the screen has, and softer",
            "    // along the line than down it - with the faint halo the camera's own sharpening leaves",
            "    // round an edge. Colour softer still, and late.",
            "    vec2 dx = vec2(px / uRes.x, 0.0), dy = vec2(0.0, px / uRes.y);",
            "    vec3 c0 = pic(s);",
            "    float y0 = dot(c0, LUMA);",
            "    // DVD, the same day: more - \"как будто на старую камеру смотрим\". Some 400 lines.",
            "    float h1 = (lum(s - 1.8 * dx) + lum(s + 1.8 * dx)) * 0.5;",
            "    float h2 = (lum(s - 3.8 * dx) + lum(s + 3.8 * dx)) * 0.5;",
            "    float v1 = (lum(s - 1.6 * dy) + lum(s + 1.6 * dy)) * 0.5;",
            "    float v2 = (lum(s - 1.8 * dx - 1.6 * dy) + lum(s + 1.8 * dx + 1.6 * dy)) * 0.5;",
            "    float soft = 0.22 * y0 + 0.3 * h1 + 0.2 * h2 + 0.18 * v1 + 0.1 * v2;",
            "    float wide = (lum(s - 6.5 * dx) + lum(s + 6.5 * dx)) * 0.5;",
            "    float Y = mix(y0, soft + (soft - wide) * 0.18, on);",
            "    vec3 ch = mix(c0, pic(s + 3.0 * dx) * 0.5 + (pic(s - 3.0 * dx) + pic(s + 9.0 * dx)) * 0.25, 0.8 * on);",
            "    float I = dot(ch, vec3(0.596, -0.274, -0.322));",
            "    float Q = dot(ch, vec3(0.211, -0.523, 0.312));",
            "    // FM noise on the colour carrier: blotches drawn out along the lines.",
            "    float xr = gl_FragCoord.x / px;",
            "    float cn = 0.008 * on + 0.12 * bad;",
            "    I += wave(xr / 30.0 + field * 0.7, floor(line / 2.0) + field * 3.0) * cn;",
            "    Q += wave(xr / 36.0 + field * 0.5, floor(line / 2.0) + field * 5.0 + 91.0) * cn;",
            "    // The colour burst lost: the receiver shows black and white, flickering back.",
            "    float mono = smoothstep(0.45, 0.8, bad);",
            "    if (hash(vec2(floor(uTime * 12.0), 5.0)) < mono) { I *= 0.05; Q *= 0.05; }",
            "    vec3 col = vec3(Y + 0.956 * I + 0.621 * Q, Y - 0.272 * I - 0.647 * Q, Y - 1.106 * I + 1.703 * Q);",
            "    if (on <= 0.0) col = c0;",                             // the round trip is not exact
            "",
            "    // 3. Light on a small sensor: the exposure catching up, a glow round what is far",
            "    // brighter than the rest, and the frame going milky while a light is in it.",
            "    float gain = mix(1.0, uExpo.x, on);",
            "    col *= gain;",
            "    vec3 glow = vec3(0.0);",
            "    for (int i = 2; i <= 6; i++) {",
            "        vec3 m = textureLod(uPic, s, float(i)).rgb * gain;",
            "        glow += max(m - uExpo.z, 0.0) * (0.5 + 0.25 * float(i));",
            "    }",
            "    col += glow * 0.45 * on;",
            "    vec3 mean = textureLod(uPic, vec2(0.5), max(uExpo.w - 1.0, 0.0)).rgb * gain;",
            "    col += (mean + 0.15) * uExpo.y * 0.35 * on;",
            "    col -= max(col - 0.88, 0.0) * 0.45 * on;",               // highlights roll off
            "",
            "    // 4. The lens: darker towards the edge, gently.",
            "    vec2 d = (vUv - 0.5) * vec2(1.0, aspect) * 2.0;",
            "    float rad = length(d);",
            "    col *= 1.0 - (1.0 - 1.0 / (1.0 + rad * rad * 0.9)) * 0.35 * on;",
            "",
            "    // 5. Interlace: the fresh lines swap every field, faintly.",
            "    float row = floor(gl_FragCoord.y / floor(px + 0.5));",
            "    if (mod(row + field, 2.0) < 1.0) col *= 1.0 - 0.035 * on;",
            "",
            "    // 6. Grain lives in the dark of a small sensor; the radio's noise is everywhere. Both are",
            "    // drawn out along the line, as the signal is, never in dots.",
            "    float n = wave(xr / 2.5, line * 1.7 + field * 13.0) * 0.5;",
            "    col += (band * (0.055 + 0.05 * bad) + motorLines * 0.05) * (0.6 + 0.4 * dot(col, LUMA));",
            "    float dark = 1.0 - clamp(dot(col, LUMA), 0.0, 1.0);",
            "    col += n * ((0.015 + 0.04 * dark) * on + 0.45 * bad * bad);",
            "",
            "    // 7. FM clicks: short streaks along a line, white or black, with a tail.",
            "    float cellW = 6.0 + 12.0 * hash(vec2(line, field + 2.0));",
            "    float h = hash(vec2(floor(xr / cellW), line + field * 131.0));",
            "    float p = 0.03 * bad * bad;",                           // none on a good link: no dots
            "    if (h < p) {",
            "        float f = fract(xr / cellW);",
            "        float streak = smoothstep(0.0, 0.15, f) * (1.0 - smoothstep(0.4, 1.0, f));",
            "        vec3 tone = hash(vec2(line, field + 19.0)) < 0.75 ? vec3(0.95) : vec3(0.03);",
            "        col = mix(col, tone, streak * 0.9);",
            "    }",
            "",
            "    // 8. Snow taking over near the end, and the antenna's nulls.",
            "    float snow = smoothstep(0.75, 1.0, bad);",
            "    if (hash(vec2(floor(uTime * 8.0), 19.0)) > 1.0 - (0.003 + 0.05 * bad) * on) snow = max(snow, 0.85);",
            "    if (snow > 0.0) {",
            "        float sn = hash(floor(gl_FragCoord.xy / floor(px * 1.5 + 0.5)) + field * 3.1);",
            "        col = mix(col, vec3(sn * 0.85 + 0.05), snow);",
            "    }",
            "",
            "    // 9. The frame sync lost: the black bar between two frames rolls down the picture.",
            "    if (bad > 0.75) {",
            "        float top = fract(uTime * 0.7), y = 1.0 - vUv.y;",
            "        if (y > top && y < top + 0.06) col = mix(col, vec3(0.0), smoothstep(0.75, 0.95, bad));",
            "    }",
            "    colour = vec4(clamp(col, 0.0, 1.0), 1.0);",
            "}");
}
