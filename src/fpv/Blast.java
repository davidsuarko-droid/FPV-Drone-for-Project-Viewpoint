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

import java.util.Iterator;
import java.util.concurrent.ConcurrentLinkedQueue;

import viewpoint.api.AddonContext;
import viewpoint.api.Registration;
import viewpoint.api.render.DrawContext;
import viewpoint.api.render.DrawPoint;
import viewpoint.api.render.FrameView;
import viewpoint.api.render.Gpu;
import viewpoint.api.render.GpuMesh;
import viewpoint.api.render.GpuProgram;
import viewpoint.api.render.Primitive;

/**
 * An explosion to look at. What it does to the world is the game's own business, in FPV_Boom.lua;
 * the game shows it as a flat sprite, which from the first person is next to nothing.
 *
 * Everything is worked out from the age of the blast and the number of the piece, so there is
 * nothing to step and nothing to keep. Fire is brighter than white, which Viewpoint's bloom turns
 * into glare; smoke is drawn after it, over it.
 */
final class Blast {
    private Blast() {}

    private record Boom(double x, double y, double level, double size, int what, long born) { }

    /** Which pieces of it: a Molotov has no dust and no flash, smoke is only smoke. */
    static final int DUSTY = 1, SMOKY = 2, FIERY = 4, SPARKY = 8, BRIGHT = 16, ALL = 31;

    private static final ConcurrentLinkedQueue<Boom> booms = new ConcurrentLinkedQueue<>();
    private static final double LIFE = 6;

    private static final int FLASH = 1, DUST = 16, SMOKE = 18, FIRE = 16, SPARK = 36;

    private static Registration reg;
    private static GpuProgram program;
    private static GpuMesh quad;
    private static int failures;

    static void attach(AddonContext ctx) {
        try {
            reg = ctx.render().draw(DrawPoint.AFTER_TRANSLUCENT, Blast::frame);
        } catch (Throwable t) {
            Main.warn("blast: this Viewpoint does not let us draw (" + t + ")");
        }
    }

    static void detach() {
        if (reg != null) {
            try { reg.close(); } catch (Throwable ignored) { }
            reg = null;
        }
        program = null;
        quad = null;
        booms.clear();
    }

    /** At a place in the game: squares, squares, storeys. */
    static void at(double x, double y, double level, double size, int what) {
        if (booms.size() < 8) booms.add(new Boom(x, y, level, size, what, System.nanoTime()));
    }

    /** Which of the five a piece belongs to. */
    static int part(int i) {
        if (i < DUST) return DUSTY;
        if (i < DUST + SMOKE) return SMOKY;
        if (i < DUST + SMOKE + FIRE) return FIERY;
        return i < DUST + SMOKE + FIRE + SPARK ? SPARKY : BRIGHT;
    }

    static int count() { return booms.size(); }

    private static void frame(DrawContext c) {
        if (booms.isEmpty() || failures >= 3) return;
        try {
            if (program == null) build(c.gpu());
            Fisheye.call("GL11", "glEnable", 0x0BE2);                    // blend
            Fisheye.call("GL11", "glBlendFunc", 1, 0x0303);              // one, one minus alpha
            Fisheye.call("GL11", "glDepthMask", false);
            FrameView v = c.view();
            program.setMatrix("uView", v.view()).setMatrix("uProj", v.projection());
            for (Iterator<Boom> i = booms.iterator(); i.hasNext(); ) {
                Boom b = i.next();
                double age = (System.nanoTime() - b.born) / 1e9;
                if (age > LIFE) i.remove();
                else draw(c.gpu(), b, v, age);
            }
        } catch (Throwable t) {
            program = null;
            quad = null;
            failures++;
            Main.warn("blast not drawn (" + t + (t.getCause() == null ? "" : ", " + t.getCause()) + ")");
        } finally {
            try {
                Fisheye.call("GL11", "glDepthMask", true);
                Fisheye.call("GL11", "glDisable", 0x0BE2);
            } catch (Throwable ignored) { }
        }
    }

    private static void build(Gpu gpu) {
        program = gpu.program(VERTEX, FRAGMENT);
        float[] corners = { -1, -1, 1, -1, 1, 1, -1, -1, 1, 1, -1, 1 };
        quad = gpu.mesh(gpu.buffer(corners.length * 4).upload(corners), 2);
    }

    /** 0..1, the same every time for the same piece of the same blast. */
    static double hash(int piece, int what) {
        double s = Math.sin(piece * 127.1 + what * 311.7) * 43758.5453;
        return s - Math.floor(s);
    }

    /**
     * One piece of a blast at an age: east, up, north from the middle in metres, how big, how
     * bright, how solid, and what it is: 0 fire, 1 smoke, 2 dust. Null when it is not there.
     */
    static double[] piece(int i, double t) {
        double a = hash(i, 1) * Math.PI * 2, u = hash(i, 2), w = hash(i, 3);
        if (i < DUST) {
            // Along the ground and outwards, thrown up by the blow.
            double life = 1.0 + w, k = t / life;
            if (k >= 1) return null;
            double r = 4.5 * (1 - Math.exp(-3.2 * t)) * (0.7 + 0.3 * u);
            return new double[] { Math.cos(a) * r, 0.15 + 0.5 * k, Math.sin(a) * r,
                    0.4 + 1.3 * k, 0.16, 0.5 * (1 - k) * (1 - k), 2 };
        }
        i -= DUST;
        if (i < SMOKE) {
            double s = t - 0.08, life = 3.2 + 2.2 * w;
            if (s <= 0 || s >= life) return null;
            double k = s / life, r = 1.5 * (1 - Math.exp(-4 * s)) * Math.sqrt(u);
            return new double[] { Math.cos(a) * r + 0.35 * s, 0.4 + w * 0.8 + 2.6 * (1 - Math.exp(-0.5 * s)), Math.sin(a) * r,
                    0.7 + 1.9 * Math.sqrt(k), 0.05 + 0.10 * k, 0.75 * Math.min(1, s * 6) * (1 - k), 1 };
        }
        i -= SMOKE;
        if (i < FIRE) {
            double life = 0.45 + 0.45 * w, k = t / life;
            if (k >= 1) return null;
            double r = 2.0 * (1 - Math.exp(-7 * t)) * (0.35 + 0.65 * u);
            return new double[] { Math.cos(a) * r, 0.3 + r * hash(i, 4) + 1.1 * t, Math.sin(a) * r,
                    0.5 + 1.1 * Math.sqrt(k), 9 * (1 - k) * (1 - k), 0.35 * (1 - k), 0 };
        }
        i -= FIRE;
        if (i < SPARK) {
            double life = 0.5 + 0.9 * w, k = t / life;
            if (k >= 1) return null;
            double out = 4 + 9 * u, up = 3 + 8 * hash(i, 4);
            double y = 0.3 + up * t - 4.9 * t * t;
            if (y < 0.02) return null;
            double r = out * t * (1 - 0.3 * k);
            return new double[] { Math.cos(a) * r, y, Math.sin(a) * r, 0.045, 14 * (1 - k), 0, 0 };
        }
        i -= SPARK;
        if (i < FLASH && t < 0.14) {
            double k = t / 0.14;
            return new double[] { 0, 0.5, 0, 2.2 + 3 * k, 22 * (1 - k) * (1 - k), 0, 0 };
        }
        return null;
    }

    static final int PIECES = DUST + SMOKE + FIRE + SPARK + FLASH;

    private static void draw(Gpu gpu, Boom b, FrameView v, double t) {
        double ox = v.sceneOrigin().x() - b.x;
        double oy = (b.level - v.sceneOrigin().z()) * Drone.LEVEL_M;
        double oz = v.sceneOrigin().y() - b.y;
        for (int i = 0; i < PIECES; i++) {
            if ((b.what & part(i)) == 0) continue;
            double[] p = piece(i, t);
            if (p == null) continue;
            for (int k = 0; k < 4; k++) p[k] *= b.size;
            // East is the scene's minus x, north its plus z.
            program.set("uAt", (float) (ox - p[0]), (float) (oy + p[1]), (float) (oz + p[2]))
                   .set("uLook", (float) p[3], (float) p[4], (float) p[5], (float) p[6])
                   .set("uSeed", (float) (hash(i, 7) * 50), (float) (t * (p[6] == 0 ? 1.5 : 0.35)));
            gpu.draw(program, quad, Primitive.TRIANGLES, 0, 6);
        }
    }

    private static final String VERTEX = String.join("\n",
            "#version 330 core",
            "layout(location = 0) in vec2 aCorner;",
            "uniform mat4 uView, uProj;",
            "uniform vec3 uAt;",
            "uniform vec4 uLook;",
            "out vec2 vP;",
            "void main() {",
            "    vP = aCorner;",
            "    vec4 c = uView * vec4(uAt, 1.0);",
            "    c.xy += aCorner * uLook.x;",
            "    gl_Position = uProj * c;",
            "}");

    /** uLook: size, brightness, solidity, kind. Premultiplied: fire adds, smoke covers. */
    private static final String FRAGMENT = String.join("\n",
            "#version 330 core",
            "in vec2 vP;",
            "uniform vec4 uLook;",
            "uniform vec2 uSeed;",
            "layout(location = 0) out vec4 oColour;",
            "float h(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }",
            "float n(vec2 p) {",
            "    vec2 i = floor(p), f = fract(p);",
            "    f = f * f * (3.0 - 2.0 * f);",
            "    return mix(mix(h(i), h(i + vec2(1, 0)), f.x), mix(h(i + vec2(0, 1)), h(i + vec2(1, 1)), f.x), f.y);",
            "}",
            "void main() {",
            "    float d = length(vP);",
            "    if (d > 1.0) discard;",
            "    vec2 q = vP * 1.8 + vec2(uSeed.x, uSeed.x * 1.7 - uSeed.y);",
            "    float f = n(q) * 0.55 + n(q * 2.3) * 0.3 + n(q * 5.1) * 0.15;",
            "    float s = smoothstep(1.0, 0.15, d + (f - 0.5) * 0.9) * smoothstep(1.0, 0.8, d);",
            "    if (uLook.w < 0.5) {",
            "        vec3 hot = mix(vec3(1.0, 0.28, 0.04), vec3(1.0, 0.82, 0.45), smoothstep(0.35, 0.9, s * (0.5 + f)));",
            "        oColour = vec4(hot * s * uLook.y, s * uLook.z);",
            "    } else {",
            "        vec3 grey = (uLook.w < 1.5 ? vec3(1.0, 0.95, 0.9) : vec3(1.0, 0.82, 0.62)) * uLook.y * (0.6 + 0.8 * f);",
            "        float a = s * uLook.z;",
            "        oColour = vec4(grey * a, a);",
            "    }",
            "}");
}
