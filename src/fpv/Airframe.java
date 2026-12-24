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

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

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
 * Which drone it is comes from Lua (Main.airframe): a Tinywhoop is drawn as the Tablas or the
 * PillBody it is, the Delivery 7" with its jaws, which stand open once its load is gone. What
 * hangs under a 5" or in the jaws is the game's own charge, read from the player's install by
 * Vanilla - it is not ours to ship - and put where the modeller measured, tape and all.
 *
 * Scene space is x west, y up in metres, z north: FrameView.sceneOrigin() is a place in the
 * game (x, y, storeys) and the scene is (origin - x, storeys up from it in metres, origin - y).
 */
final class Airframe {
    /** From outside it is drawn as big as the item on the floor: the floor's scale against an honest 0.564. */
    private static final float HONEST = 0.564f;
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
    /** Which drone is in the air: a frame in airframe.mesh, from Lua. */
    static volatile String frame = "bleatley";

    private static Registration reg;
    private static int failures;
    private static GpuProgram program;
    private static GpuTexture skin, blurSkin;
    private static Picture skinPicture, blurPicture;
    /** The Looks menu's colours (DVD 28.11.2026): the propellers, still and spinning. */
    static final String[] COLOURS = { "black", "grey", "white", "blue", "green", "red", "orange" };
    /** The colour the pilot gave the propellers, or null for the factory look. From Lua. */
    static volatile String propColour;
    /** And the motors', or null: the body is then drawn with the modeller's atlas for that colour. */
    static volatile String motorColour;
    private static final Map<String, Picture> colourPicture = new HashMap<>();
    private static final Map<String, GpuTexture> colourSkin = new HashMap<>();
    private static Map<String, float[]> blocks;
    private static final Map<String, GpuMesh> mesh = new HashMap<>();
    private static final Map<String, Integer> count = new HashMap<>();
    /** The game's charges as they are in its files, and their pictures, by the modeller's name. */
    private static final Map<String, float[]> chargeRaw = new HashMap<>();
    private static final Map<String, Picture> chargePicture = new HashMap<>();
    private static final Map<String, GpuTexture> chargeSkin = new HashMap<>();
    /** The game's lunchbox pictures for the Delivery's sticker (Vanilla.LIDS), and on the GPU, by colour. */
    private static final Map<String, Picture> lidPicture = new HashMap<>();
    private static final Map<String, GpuTexture> lidSkin = new HashMap<>();
    /** The lunchbox the Delivery is in, blue or pink, or null for the green it is made as. From Lua. */
    static volatile String bodyColour;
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
                for (String c : COLOURS) {
                    try { colourPicture.put("body" + c, ctx.render().picture(resource("fpv_drone_pblack_m" + c + ".png"))); }
                    catch (Throwable t) { Main.warn("airframe: no fpv_drone_pblack_m" + c + ".png (" + t + ")"); }
                    for (String kind : new String[] { "prop", "disc" }) {
                        try { colourPicture.put(kind + c, ctx.render().picture(resource("fpv_" + kind + "_" + c + ".png"))); }
                        catch (Throwable t) { Main.warn("airframe: no fpv_" + kind + "_" + c + ".png (" + t + ")"); }
                    }
                }
                readCharges(ctx);
                readLid(ctx);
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
        colourSkin.clear();
        mesh.clear();
        chargeSkin.clear();
        lidSkin.clear();
    }

    /** The lunchbox the Delivery is made of, its picture out of the player's game (DVD 05.12.2026). */
    private static void readLid(AddonContext ctx) {
        for (Map.Entry<String, String> e : Vanilla.LIDS.entrySet()) {
            try {
                java.io.File f = Vanilla.find(e.getValue());
                if (f == null) { Main.warn("airframe: the game's " + e.getValue() + " is not there, the Delivery flies without its sticker"); continue; }
                lidPicture.put(e.getKey(), ctx.render().picture(java.nio.file.Files.readAllBytes(f.toPath())));
            } catch (Throwable t) {
                Main.warn("airframe: the game's lunchbox picture " + e.getValue() + " could not be read (" + t + ")");
            }
        }
    }

    /** Out of the player's game, here because a picture is read on the main thread only. */
    private static void readCharges(AddonContext ctx) {
        int got = 0;
        for (String[] c : Vanilla.CHARGES) {
            if (c == null) continue;
            try {
                java.io.File model = Vanilla.find(c[1]), picture = Vanilla.find(c[2]);
                if (model == null || picture == null) {
                    Main.warn("airframe: the game's " + c[1] + " or " + c[2] + " is not where it should be,"
                            + " a " + c[0] + " is not drawn on the drone");
                    continue;
                }
                chargeRaw.put(c[0], Vanilla.model(model));
                chargePicture.put(c[0], ctx.render().picture(java.nio.file.Files.readAllBytes(picture.toPath())));
                got++;
            } catch (Throwable t) {
                Main.warn("airframe: the game's " + c[0] + " could not be read (" + t + ")");
            }
        }
        Main.info("airframe: " + got + " of the game's charges read to hang on the drone");
    }

    private static void frame(DrawContext c) {
        boolean mine = Drone.flying();
        if (failures >= 3 || (!mine && Others.all.isEmpty())) return;
        try {
            if (program == null) build(c.gpu());
            double dt = Math.max(0, Math.min(0.1, c.view().seconds() - lastSeconds));
            lastSeconds = c.view().seconds();
            if (mine) draw(c, dt);
            others(c, dt);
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
        for (Map.Entry<String, Picture> e : lidPicture.entrySet()) lidSkin.put(e.getKey(), gpu.texture(e.getValue()));
        for (Map.Entry<String, Picture> e : colourPicture.entrySet()) colourSkin.put(e.getKey(), gpu.texture(e.getValue()));
        if (blocks == null) blocks = read(resource("airframe.mesh"));
        for (Map.Entry<String, float[]> e : blocks.entrySet()) {
            if (isMesh(e.getKey())) upload(gpu, e.getKey(), e.getValue());
        }
        for (Map.Entry<String, float[]> e : chargeRaw.entrySet()) {
            for (String where : new String[] { "kamikaze.", "delivery7." }) {
                float[] m = blocks.get(where + e.getKey());
                if (m != null) upload(gpu, "charge." + where + e.getKey(), Vanilla.place(e.getValue(), m));
            }
            chargeSkin.put(e.getKey(), gpu.texture(chargePicture.get(e.getKey())));
        }
    }

    private static void upload(Gpu gpu, String name, float[] v) {
        mesh.put(name, gpu.mesh(gpu.buffer(v.length * 4).upload(v), 3, 3, 2));
        count.put(name, v.length / 8);
    }

    /** The blocks that are triangles; the rest are numbers about them (tools/mesh.py says which). */
    static boolean isMesh(String name) {
        return name.startsWith("harness.") || name.matches("[a-z0-9]+\\.((body|open)(_[a-z]+)?|lid(_box)?|prop\\d|disc\\d)");
    }

    /**
     * A frame's mesh as a box in drone space, propellers included - across, along, up, each low
     * then high - and the scale its floor item is drawn at. Null when the mesh cannot be read.
     * The floor item has to stand on what reaches lowest, and that differs: a Delivery's legs
     * hang 8.5 cm under it where a 5" has a centimetre (DVD 05.12.2026: "the legs get stuck in the ground").
     */
    static double[] box(String f) {
        try {
            Map<String, float[]> all = blocks;
            if (all == null) blocks = all = read(resource("airframe.mesh"));
            if (!all.containsKey(f + ".body")) f = "bleatley";
            double[] out = { 0, 0, 0, 0, 0, 0, all.get(f + ".scale")[0] };
            for (String part : new String[] { ".body", ".prop0", ".prop1", ".prop2", ".prop3" }) {
                float[] v = all.get(f + part);
                if (v == null) continue;
                for (int i = 0; i < v.length; i += 8) {
                    for (int k = 0; k < 3; k++) {
                        out[2 * k] = Math.min(out[2 * k], v[i + k]);
                        out[2 * k + 1] = Math.max(out[2 * k + 1], v[i + k]);
                    }
                }
            }
            return out;
        } catch (Throwable t) { return null; }
    }

    /** "FPV2", then named blocks of floats: see tools/mesh.py. */
    static Map<String, float[]> read(byte[] file) {
        ByteBuffer b = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        byte[] magic = new byte[4];
        b.get(magic);
        if (!new String(magic, StandardCharsets.US_ASCII).equals("FPV2")) {
            throw new IllegalStateException("airframe.mesh is not FPV2: run tools/mesh.py");
        }
        Map<String, float[]> out = new LinkedHashMap<>();
        for (int n = b.getInt(); n > 0; n--) {
            byte[] name = new byte[b.getInt()];
            b.get(name);
            float[] f = new float[b.getInt()];
            for (int k = 0; k < f.length; k++) f[k] = b.getFloat();
            out.put(new String(name, StandardCharsets.UTF_8), f);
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

    private static void draw(DrawContext c, double dt) {
        FrameView v = c.view();
        Quad q = Drone.quad;
        boolean goggles = Drone.seeing();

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
        String f = mesh.containsKey(frame + ".body") ? frame : "bleatley";
        float[] cam = blocks.get(f + ".camera");
        float scale = blocks.get(f + ".scale")[0] / HONEST;
        float[] body = goggles ? fromLens(q.camAngle, cam[1], cam[2]) : stand(f, matrix(q.q, x, y, z, scale), scale);

        program.setMatrix("uView", goggles ? IDENTITY : v.view()).setMatrix("uProj", v.projection())
               .set("uLight", light).set("uTime", (float) (v.seconds() % 60))
               .set("uNear", goggles ? 1f : 0f);
        String hung = Drone.payload() > 0 ? Vanilla.name(Drone.charge.kind) : null;
        if (!goggles) outside(c, f, body, hung, motorColour, bodyColour);
        double[] turns = new double[4];
        for (int i = 0; i < 4; i++) turns[i] = q.armed ? q.motor[MOTOR[i]] : 0;
        props(c, f, body, turns, angle, propColour, dt);
    }

    /**
     * Other players' drones (Others), from where word of them puts them. Only from outside: their
     * goggles are their own. Not one of them in sight costs a look at an empty map.
     */
    private static void others(DrawContext c, double dt) {
        if (Others.all.isEmpty()) return;
        FrameView v = c.view();
        double now = Others.now();
        program.setMatrix("uView", v.view()).setMatrix("uProj", v.projection())
               .set("uTime", (float) (v.seconds() % 60)).set("uNear", 0f);
        double[] turns = new double[4];
        for (Map.Entry<String, Others.One> e : Others.all.entrySet()) {
            Others.One o = e.getValue();
            Others.Pose p = Others.at(e.getKey(), o, now);
            if (p == null) continue;
            Others.Look l = o.look;
            String f = mesh.containsKey(l.frame() + ".body") ? l.frame() : "bleatley";
            float scale = blocks.get(f + ".scale")[0] / HONEST;
            double x = v.sceneOrigin().x() - p.x(), z = v.sceneOrigin().y() - p.y();
            double y = (p.level() - v.sceneOrigin().z()) * Drone.LEVEL_M;
            float[] body = stand(f, matrix(p.q(), x, y, z, scale), scale);
            program.set("uLight", o.light);
            outside(c, f, body, l.hung(), l.motor(), l.body());
            java.util.Arrays.fill(turns, p.spin());
            props(c, f, body, turns, o.angle, l.prop(), dt);
        }
    }

    /**
     * Drawn bigger than it flies, so what hangs low - the Delivery's legs, a whoop's ducts - went
     * into the floor the drone stands on at 4 cm (DVD 27.11.2026: "legs in the ground"). Lifted along
     * its own up by what reaches below that, so it stands on them.
     */
    private static float[] stand(String f, float[] body, float scale) {
        float[] b = blocks.get(f + ".body");
        float low = 0;
        for (int i = 2; i < b.length; i += 8) low = Math.min(low, b[i]);
        float lift = Math.max(0, -low * scale - 0.04f) / scale;
        for (int r = 0; r < 3; r++) body[12 + r] += body[8 + r] * lift;
        return body;
    }

    /** The frame, its sticker and what hangs under it, as seen from outside. */
    private static void outside(DrawContext c, String f, float[] body, String hung, String motors, String boxColour) {
        boolean open = f.equals("delivery7") && hung == null;
        GpuTexture bodySkin = motors == null ? null : colourSkin.get("body" + motors);
        // A blue or pink lunchbox: its own body (the lid on that colour's square of the atlas)
        // and the game's sticker for it; a frame without one is drawn as it is.
        String box = boxColour, shape = f + (open ? ".open" : ".body");
        if (box != null && mesh.containsKey(shape + "_" + box)) shape += "_" + box;
        else box = null;
        part(c, shape, body, 1, bodySkin != null ? bodySkin : skin, 0);
        GpuTexture sticker = lidSkin.get(box == null ? "green" : box);
        if (sticker != null) part(c, f + (box == null ? ".lid" : ".lid_box"), body, 1, sticker, 0);
        String where = f.equals("delivery7") ? "delivery7." : f.equals("bleatley") ? "kamikaze." : null;
        if (hung != null && where != null && chargeSkin.containsKey(hung)) {
            if (where.equals("kamikaze.")) part(c, "harness." + hung, body, 1, skin, 0);
            part(c, "charge." + where + hung, body, 1, chargeSkin.get(hung), 0);
        }
    }

    /** The four propellers, each turned by how fast its motor goes (0..1), blurred into a disc when fast. */
    private static void props(DrawContext c, String f, float[] body, double[] turns, double[] angle, String colour, double dt) {
        float[] hubs = blocks.get(f + ".hubs");
        for (int i = 0; i < 4; i++) {
            angle[i] = (angle[i] + SPIN[i] * turns[i] * TURNS_A_SECOND * 2 * Math.PI * dt) % (2 * Math.PI);
            boolean blur = turns[i] > BLUR_FROM;
            double[] at = { hubs[i * 3], hubs[i * 3 + 1], hubs[i * 3 + 2] };
            GpuTexture own = colour == null ? null : colourSkin.get((blur ? "disc" : "prop") + colour);
            part(c, f + (blur ? ".disc" : ".prop") + i, hub(body, at, angle[i]), blur ? 0.55f : 1,
                    own != null ? own : blur ? blurSkin : skin, blur ? 1 : 0);
        }
    }

    private static void part(DrawContext c, String name, float[] model, float alpha, GpuTexture t, float cut) {
        GpuMesh m = mesh.get(name);
        if (m == null) return;
        program.setMatrix("uModel", model).set("uAlpha", alpha).set("uCut", cut).texture("uSkin", 0, t);
        c.gpu().draw(program, m, Primitive.TRIANGLES, 0, count.get(name));
    }

    /**
     * Drone space (right, nose, up) into the scene, by columns. The flight model speaks east,
     * north, up; the scene speaks west, up, north.
     */
    static float[] matrix(double[] q, double x, double y, double z, float scale) {
        double[] nose = Quad.axisOf(q, 0), left = Quad.axisOf(q, 1), up = Quad.axisOf(q, 2);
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
    /** Where the modeller put the 5"'s camera (Bleatley_parts.json), in drone space. */
    private static final double CAMERA_NOSE = 0.053, CAMERA_UP = 0.002;

    /**
     * Drone space seen from its own camera: x right, y up, looking along -z. Bolted to the lens,
     * so nothing in it but the tilt - and no argument about which frame's attitude it is.
     */
    static float[] fromLens(double tiltDeg) { return fromLens(tiltDeg, CAMERA_NOSE, CAMERA_UP); }

    /** The same, from a camera that sits elsewhere on its frame: a Tinywhoop's is nearer the middle. */
    static float[] fromLens(double tiltDeg, double cameraNose, double cameraUp) {
        float c = (float) Math.cos(Math.toRadians(tiltDeg)), s = (float) Math.sin(Math.toRadians(tiltDeg));
        float nose = (float) -cameraNose, up = (float) -cameraUp;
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
