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

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import viewpoint.api.AddonContext;
import viewpoint.api.Registration;
import viewpoint.api.render.DrawContext;
import viewpoint.api.render.DrawPoint;
import viewpoint.api.render.FrameView;
import viewpoint.api.render.Gpu;
import viewpoint.api.render.GpuBuffer;
import viewpoint.api.render.GpuMesh;
import viewpoint.api.render.GpuProgram;
import viewpoint.api.render.GpuTexture;
import viewpoint.api.render.Picture;
import viewpoint.api.render.Primitive;

/**
 * The drone as a thing in the air: the modeller's mesh at the flight model's pose, every frame.
 *
 * Drawn right after the opaque world, where Viewpoint leaves the depth test on, so walls hide it.
 * In the goggles only the propellers are drawn, from where the camera sits on the modeller's
 * frame, so they come into the corners the way they do on a real quad. The mesh is airframe.mesh, made from the FBX files by tools/mesh.py.
 *
 * Scene space is x west, y up in metres, z north: FrameView.sceneOrigin() is a place in the
 * game (x, y, storeys) and the scene is (origin - x, storeys up from it in metres, origin - y).
 */
final class Airframe {
    /** From outside it is drawn as big as the item on the floor: scale 0.9 against an honest 0.564. */
    private static final float SEEN_FROM_OUTSIDE = 0.9f / 0.564f;
    /** Above this share of throttle a propeller is a blur and not four blades. */
    private static final double BLUR_FROM = 0.12;
    private static final double TURNS_A_SECOND = 60;

    /**
     * Where each propeller stands, x right, y nose, z up: front right, rear right, rear left,
     * front left, which is the order of the mesh file and of the modeller.
     */
    static final double[][] HUB = {
        { 0.083, 0.072, 0.016 }, { 0.083, -0.072, 0.016 },
        { -0.083, -0.072, 0.016 }, { -0.083, 0.072, 0.016 },
    };
    /** Clockwise seen from above is minus: props out, front right and rear left clockwise. */
    private static final int[] SPIN = { -1, 1, -1, 1 };
    /** Which of Quad's motors turns it. Quad counts from the rear right: see where it mixes them. */
    static final int[] MOTOR = { 3, 0, 1, 2 };

    /** How light it is where the drone is, 0..1, from Lua. */
    static volatile float light = 1;

    private static Registration reg;
    private static int failures;
    private static GpuProgram program;
    private static GpuTexture skin, blurSkin;
    private static Picture skinPicture, blurPicture;
    private static final GpuMesh[] mesh = new GpuMesh[9];       // body, blades x4, discs x4
    private static final int[] count = new int[9];
    private static final double[] angle = new double[4];
    private static double lastSeconds;
    private static boolean told;

    private Airframe() {}

    static void attach(AddonContext ctx) {
        try {
            // Here and not in build(): reading a picture is for the main thread only, and drawing
            // is not on it. Left there, nothing was ever drawn.
            if (skinPicture == null) {
                skinPicture = ctx.render().picture(resource("fpv_drone.png"));
                blurPicture = ctx.render().picture(resource("fpv_drone_alpha.png"));
            }
            reg = ctx.render().draw(DrawPoint.AFTER_OPAQUE, Airframe::frame);
        } catch (Throwable t) {
            Main.warn("airframe: this Viewpoint does not let us draw (" + t + ")");
        }
    }

    static void detach() {
        if (reg != null) {
            try { reg.close(); } catch (Throwable ignored) { }
            reg = null;
        }
        forget();
    }

    private static void forget() {
        program = null;
        skin = blurSkin = null;
        java.util.Arrays.fill(mesh, null);
    }

    private static void frame(DrawContext c) {
        if (failures >= 3 || !Drone.flying()) return;
        try {
            if (program == null) build(c.gpu());
            draw(c);
        } catch (Throwable t) {
            forget();
            failures++;
            Main.warn("airframe not drawn (" + t + ")" + (failures >= 3 ? ", given up" : ""));
        }
    }

    private static void build(Gpu gpu) throws IOException {
        program = gpu.program(VERTEX, FRAGMENT);
        skin = gpu.texture(skinPicture);
        blurSkin = gpu.texture(blurPicture);
        float[][] parts = read(resource("airframe.mesh"));
        for (int i = 0; i < mesh.length; i++) {
            GpuBuffer b = gpu.buffer(parts[i].length * 4).upload(parts[i]);
            mesh[i] = gpu.mesh(b, 3, 3, 2);
            count[i] = parts[i].length / 8;
        }
    }

    /** Nine blocks: a count of vertices, then eight floats for each. */
    static float[][] read(byte[] file) {
        ByteBuffer b = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        float[][] out = new float[9][];
        for (int i = 0; i < out.length; i++) {
            out[i] = new float[b.getInt() * 8];
            for (int k = 0; k < out[i].length; k++) out[i][k] = b.getFloat();
        }
        if (b.hasRemaining()) throw new IllegalStateException("airframe.mesh has a tail");
        return out;
    }

    static byte[] resource(String name) throws IOException {
        try (InputStream in = Airframe.class.getResourceAsStream(name)) {
            if (in == null) throw new IOException("no " + name + " in the jar");
            return in.readAllBytes();
        }
    }

    private static void draw(DrawContext c) {
        FrameView v = c.view();
        Quad q = Drone.quad;
        boolean goggles = !Drone.watching();
        double dt = Math.max(0, Math.min(0.1, v.seconds() - lastSeconds));
        lastSeconds = v.seconds();

        double x = v.sceneOrigin().x() - Drone.droneSquareX();
        double z = v.sceneOrigin().y() - Drone.droneSquareY();
        double y = (Drone.homeLevel() - v.sceneOrigin().z()) * Drone.LEVEL_M + Drone.droneUpM();
        if (!told) {
            // Once, so the log can say whether the three lines above are right: in the goggles
            // the eye is a few centimetres from the drone, or it is not.
            told = true;
            Main.info(String.format(java.util.Locale.ROOT,
                    "airframe: drawn, eye minus drone %.2f %.2f %.2f",
                    v.eye().x() - x, v.eye().y() - y, v.eye().z() - z));
        }
        float[] body = goggles ? fromLens(q.camAngle) : matrix(q, x, y, z, SEEN_FROM_OUTSIDE);

        program.setMatrix("uView", goggles ? IDENTITY : v.view()).setMatrix("uProj", v.projection())
               .set("uLight", light).set("uTime", (float) (v.seconds() % 60))
               .set("uNear", goggles ? 1f : 0f);
        if (!goggles) part(c, 0, body, 1, skin, 0);
        for (int i = 0; i < 4; i++) {
            double turns = q.armed ? q.motor[MOTOR[i]] : 0;
            angle[i] = (angle[i] + SPIN[i] * turns * TURNS_A_SECOND * 2 * Math.PI * dt) % (2 * Math.PI);
            boolean blur = turns > BLUR_FROM;
            part(c, (blur ? 5 : 1) + i, hub(body, HUB[i], angle[i]), blur ? 0.55f : 1,
                    blur ? blurSkin : skin, blur ? 1 : 0);
        }
    }

    private static void part(DrawContext c, int i, float[] model, float alpha, GpuTexture t, float cut) {
        program.setMatrix("uModel", model).set("uAlpha", alpha).set("uCut", cut).texture("uSkin", 0, t);
        c.gpu().draw(program, mesh[i], Primitive.TRIANGLES, 0, count[i]);
    }

    /**
     * Drone space (right, nose, up) into the scene, by columns. The flight model speaks east,
     * north, up; the scene speaks west, up, north.
     */
    static float[] matrix(Quad q, double x, double y, double z, float scale) {
        double[] nose = q.bodyAxis(0), left = q.bodyAxis(1), up = q.bodyAxis(2);
        double[][] col = { { -left[0], -left[1], -left[2] }, nose, up };
        float[] m = new float[16];
        for (int k = 0; k < 3; k++) {
            m[k * 4] = (float) -col[k][0] * scale;
            m[k * 4 + 1] = (float) col[k][2] * scale;
            m[k * 4 + 2] = (float) col[k][1] * scale;
        }
        m[12] = (float) x; m[13] = (float) y; m[14] = (float) z; m[15] = 1;
        return m;
    }

    private static final float[] IDENTITY = { 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1 };
    /** Where the modeller put the camera (Bleatley_parts.json), in drone space. */
    private static final double CAMERA_NOSE = 0.053, CAMERA_UP = 0.002;

    /**
     * Drone space seen from its own camera: x right, y up, looking along -z. Bolted to the lens,
     * so nothing in it but the tilt - and no argument about which frame's attitude it is.
     */
    static float[] fromLens(double tiltDeg) {
        float c = (float) Math.cos(Math.toRadians(tiltDeg)), s = (float) Math.sin(Math.toRadians(tiltDeg));
        float nose = (float) -CAMERA_NOSE, up = (float) -CAMERA_UP;
        return new float[] { 1, 0, 0, 0,  0, -s, -c, 0,  0, c, -s, 0,
                0, nose * -s + up * c, nose * -c + up * -s, 1 };
    }

    /** The same, moved to a hub and turned about the drone's own up. */
    static float[] hub(float[] m, double[] at, double turn) {
        double c = Math.cos(turn), s = Math.sin(turn);
        float[] o = m.clone();
        for (int r = 0; r < 3; r++) {
            o[r] = (float) (m[r] * c + m[4 + r] * s);
            o[4 + r] = (float) (-m[r] * s + m[4 + r] * c);
            o[12 + r] = (float) (m[12 + r] + m[r] * at[0] + m[4 + r] * at[1] + m[8 + r] * at[2]);
        }
        return o;
    }

    /** uNear: in the goggles the propellers are nearer than the near plane, and nearest of all. */
    private static final String VERTEX = String.join("\n",
            "#version 330 core",
            "layout(location = 0) in vec3 aPos;",
            "layout(location = 1) in vec3 aNormal;",
            "layout(location = 2) in vec2 aUv;",
            "uniform mat4 uModel, uView, uProj;",
            "uniform float uNear;",
            "out vec3 vNormal;",
            "out vec2 vUv;",
            "void main() {",
            "    vNormal = mat3(uModel) * aNormal;",
            "    vUv = aUv;",
            "    vec4 p = uProj * uView * uModel * vec4(aPos, 1.0);",
            "    if (uNear > 0.5) p.z = (-0.999 + 0.0009 * clamp(p.w * 2.0, 0.0, 1.0)) * p.w;",
            "    gl_Position = p;",
            "}");

    /** Blending is off at this point in the frame, so a blur is a share of its pixels. */
    private static final String FRAGMENT = String.join("\n",
            "#version 330 core",
            "in vec3 vNormal;",
            "in vec2 vUv;",
            "uniform sampler2D uSkin;",
            "uniform float uLight, uAlpha, uCut, uTime;",
            "layout(location = 0) out vec4 oColour;",
            "float hash(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233)) + uTime) * 43758.5453); }",
            "void main() {",
            "    vec4 t = texture(uSkin, vUv);",
            "    if (uCut > 0.5 && hash(gl_FragCoord.xy) > t.a * uAlpha) discard;",
            "    vec3 n = normalize(gl_FrontFacing ? vNormal : -vNormal);",
            "    float shade = 0.45 + 0.35 * n.y + 0.2 * abs(n.x);",
            "    oColour = vec4(pow(t.rgb, vec3(2.2)) * max(shade, 0.1) * uLight, 1.0);",
            "}");
}
