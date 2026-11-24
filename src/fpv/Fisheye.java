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
 */

package fpv;

import java.lang.reflect.Method;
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
        if (!alive || tanAcross <= 0 || !Drone.flying() || Drone.watching() || Drone.fisheye() < 0.02) return;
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

    /** Called by the film, first thing: the grain belongs on the bent picture and not under it. */
    public static void draw(DrawContext c) {
        if (failures >= 3 || !Drone.flying() || Drone.watching()) return;
        try {
            if (program == null) program = c.gpu().program(VERTEX, FRAGMENT);
            boolean ready = alive;
            alive = true;
            float[] m = c.view().projection();
            tanAcross = 1 / Math.abs(m[0]);
            aspect = Math.abs(m[0] / m[5]);
            // The first frame was drawn before anybody knew there was a lens: shown as it is.
            if (!ready || Drone.fisheye() < 0.02) return;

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
                    call("GL11", "glBindTexture", TEXTURE_2D, texture);
                    call("GL42", "glTexStorage2D", TEXTURE_2D, 1, 0x8058, texW, texH);      // RGBA8
                    call("GL11", "glTexParameteri", TEXTURE_2D, 0x2801, 0x2601);            // linear
                    call("GL11", "glTexParameteri", TEXTURE_2D, 0x2800, 0x2601);
                    call("GL11", "glTexParameteri", TEXTURE_2D, 0x2802, 0x812F);            // to the edge
                    call("GL11", "glTexParameteri", TEXTURE_2D, 0x2803, 0x812F);
                } else {
                    call("GL11", "glBindTexture", TEXTURE_2D, texture);
                }
                call("GL33", "glBindSampler", UNIT, 0);
                call("GL30", "glBindFramebuffer", READ_FRAMEBUFFER, drawFbo);
                call("GL11", "glCopyTexSubImage2D", TEXTURE_2D, 0, 0, 0, port[0], port[1], texW, texH);
                call("GL30", "glBindFramebuffer", READ_FRAMEBUFFER, readFbo);
                int wrong = num("GL11", "glGetError");
                if (wrong != 0) throw new IllegalStateException("the copy of the frame: 0x" + Integer.toHexString(wrong));

                double k = k();
                program.setInt("uPic", UNIT)
                       .set("uLens", (float) aspect, (float) focal(Drone.cameraFov(), k, aspect),
                               (float) k, (float) tanAcross);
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
            Main.warn("lens not drawn (" + t + (t.getCause() == null ? "" : ", " + t.getCause()) + ")"
                    + (failures >= 3 ? ", given up" : ""));
        }
    }

    // ---- OpenGL, by name. Only calls made of whole numbers, yes or no, and one array.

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
                            : args[i] instanceof Boolean ? boolean.class : int.class);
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

    /** uLens: height over width, f, k, half the drawn frame sideways. */
    private static final String FRAGMENT = String.join("\n",
            "#version 330 core",
            "in vec2 vUv;",
            "out vec4 colour;",
            "uniform sampler2D uPic;",
            "uniform vec4 uLens;",
            "void main() {",
            "    vec2 p = (vUv * 2.0 - 1.0) * vec2(1.0, uLens.x);",
            "    float r = length(p);",
            "    float a = atan(uLens.z * r / uLens.y) / uLens.z;",
            "    vec2 t = r < 1e-5 ? vec2(0.0) : p / r * tan(min(a, 1.5));",
            "    vec2 s = t / (uLens.w * vec2(1.0, uLens.x)) * 0.5 + 0.5;",
            "    colour = vec4(texture(uPic, s).rgb, 1.0);",
            "}");
}
