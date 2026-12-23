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

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The game's own charges, read out of the player's install when the mod starts.
 *
 * They are The Indie Stone's models and pictures, and this mod is GPL: they cannot ship in it
 * (DVD 27.11.2026). So nothing of theirs is in the jar - only where each one is taped on, which
 * the modeller measured. Every player has the files already, because they have the game.
 *
 * Triangles come out as fpv.Airframe draws them: eight floats a vertex, position, normal, uv,
 * in the file's own raw space - the node's rotation and scale are NOT applied, the modeller's
 * matrix (airframe.mesh, kamikaze.* and delivery7.*) is made for the raw vertices.
 */
final class Vanilla {
    /** By Payload.KINDS index: the name the modeller used, the model, the picture. */
    static final String[][] CHARGES = {
        null,
        { "PipeBomb", "media/models_X/WorldItems/PipeBomb.FBX", "media/textures/WorldItems/PipeBomb.png" },
        { "AerosolBomb", "media/models_X/WorldItems/AerosolBomb.FBX", "media/textures/WorldItems/AerosolBomb.png" },
        { "FlameTrap", "media/models_X/WorldItems/FlameTrap.FBX", "media/textures/WorldItems/FlameTrap.png" },
        { "Molotov", "media/models_X/Molotov.X", "media/textures/Molotov.png" },
        null,                                                       // Firecracker: none modelled
        { "SmokeBomb", "media/models_X/WorldItems/SmokeBomb.FBX", "media/textures/WorldItems/SmokeBomb.png" },
        { "NoiseMaker", "media/models_X/WorldItems/NoiseMaker.FBX", "media/textures/WorldItems/NoiseMaker.png" },
    };

    /** The Delivery's body is a lunchbox, and in flight it wears the game's own picture of one
     * (DVD 05.12.2026): the green first aid one, so it is the colour the floor item is. */
    static final String LID = "media/textures/Clothes/Bag/PlasticLunchBox_Medic.png";
    /** And the two others, blue and pink, for a Delivery the Looks menu put in them (DVD 06.12.2026). */
    static final java.util.Map<String, String> LIDS = java.util.Map.of("green", LID,
            "blue", "media/textures/Clothes/Bag/PlasticLunchBox_01.png",
            "pink", "media/textures/Clothes/Bag/PlasticLunchBox_02.png");

    private Vanilla() {}

    /** The modeller's name for what hangs under the drone, or null when there is no model of it. */
    static String name(int kind) {
        return kind > 0 && kind < CHARGES.length && CHARGES[kind] != null ? CHARGES[kind][0] : null;
    }

    /**
     * A file of the game's, by its path under the install. The game's own file system first,
     * because it knows where it is installed; the working directory, which is the install when
     * Steam starts it, after that; then the folder the game's jar is in.
     */
    static File find(String path) {
        try {
            Object fs = Class.forName("zombie.ZomboidFileSystem").getField("instance").get(null);
            Object got = fs.getClass().getMethod("getString", String.class).invoke(fs, path);
            if (got != null && new File(got.toString()).isFile()) return new File(got.toString());
        } catch (Throwable ignored) { }
        File here = new File(System.getProperty("user.dir"), path);
        if (here.isFile()) return here;
        try {
            File jar = new File(Class.forName("zombie.GameWindow").getProtectionDomain().getCodeSource()
                    .getLocation().toURI());
            File there = new File(jar.isFile() ? jar.getParentFile() : jar, path);
            if (there.isFile()) return there;
        } catch (Throwable ignored) { }
        return null;
    }

    /** Raw triangles of a charge's model file, by its name: FBX or DirectX text. */
    static float[] model(File f) throws Exception {
        byte[] b = Files.readAllBytes(f.toPath());
        return f.getName().toLowerCase().endsWith(".x") ? x(new String(b, StandardCharsets.ISO_8859_1)) : fbx(b);
    }

    /** The modeller's 3 x 4 matrix, by rows, on raw triangles: into drone space. */
    static float[] place(float[] raw, float[] m) {
        float[] out = raw.clone();
        for (int i = 0; i < out.length; i += 8) {
            float x = raw[i], y = raw[i + 1], z = raw[i + 2];
            float nx = raw[i + 3], ny = raw[i + 4], nz = raw[i + 5];
            for (int r = 0; r < 3; r++) {
                out[i + r] = m[r * 4] * x + m[r * 4 + 1] * y + m[r * 4 + 2] * z + m[r * 4 + 3];
                out[i + 3 + r] = m[r * 4] * nx + m[r * 4 + 1] * ny + m[r * 4 + 2] * nz;
            }
            float n = (float) Math.sqrt(out[i + 3] * out[i + 3] + out[i + 4] * out[i + 4] + out[i + 5] * out[i + 5]);
            if (n > 1e-9f) { out[i + 3] /= n; out[i + 4] /= n; out[i + 5] /= n; }
        }
        return out;
    }

    // ---- binary FBX, as tools/mesh.py reads it

    private record Node(String name, List<Object> props, List<Node> kids) {
        Node kid(String n) {
            for (Node k : kids) if (k.name.equals(n)) return k;
            return null;
        }
        double[] array() { return (double[]) props.get(0); }
        String text() { return new String((byte[]) props.get(0), StandardCharsets.ISO_8859_1); }
    }

    static float[] fbx(byte[] file) throws Exception {
        ByteBuffer b = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        int ver = b.getInt(23);
        int[] at = { 27 };
        Node objects = null;
        while (at[0] < file.length - 160) {
            Node n = node(b, at, ver);
            if (n == null) break;
            if (n.name.equals("Objects")) objects = n;
        }
        if (objects == null) throw new IllegalStateException("no Objects in the FBX");
        Node g = objects.kid("Geometry");
        if (g == null) throw new IllegalStateException("no Geometry in the FBX");
        double[] v = g.kid("Vertices").array(), idx = g.kid("PolygonVertexIndex").array();
        Node ln = g.kid("LayerElementNormal"), lu = g.kid("LayerElementUV");
        double[] normals = ln.kid("Normals").array();
        Node nIdx = ln.kid("NormalsIndex");
        boolean nCorner = ln.kid("MappingInformationType").text().equals("ByPolygonVertex");
        double[] uv = lu.kid("UV").array();
        Node uIdx = lu.kid("UVIndex");
        boolean uCorner = lu.kid("MappingInformationType").text().equals("ByPolygonVertex");

        List<float[]> poly = new ArrayList<>();
        FloatList out = new FloatList();
        for (int corner = 0; corner < idx.length; corner++) {
            int i = (int) idx[corner];
            boolean last = i < 0;
            int vi = last ? -i - 1 : i;
            int ni = nCorner ? (nIdx != null ? (int) nIdx.array()[corner] : corner) : vi;
            int ui = uCorner ? (uIdx != null ? (int) uIdx.array()[corner] : corner) : vi;
            poly.add(new float[] { (float) v[vi * 3], (float) v[vi * 3 + 1], (float) v[vi * 3 + 2],
                    (float) normals[ni * 3], (float) normals[ni * 3 + 1], (float) normals[ni * 3 + 2],
                    (float) uv[ui * 2], 1 - (float) uv[ui * 2 + 1] });
            if (last) { fan(poly, out); poly.clear(); }
        }
        return out.toArray();
    }

    private static Node node(ByteBuffer b, int[] at, int ver) throws Exception {
        int pos = at[0];
        long end, count;
        if (ver >= 7500) { end = b.getLong(pos); count = b.getLong(pos + 8); pos += 24; }
        else { end = b.getInt(pos) & 0xffffffffL; count = b.getInt(pos + 4) & 0xffffffffL; pos += 12; }
        int nameLen = b.get(pos) & 0xff;
        pos++;
        if (end == 0) { at[0] = pos; return null; }
        byte[] nb = new byte[nameLen];
        b.get(pos, nb);
        pos += nameLen;
        List<Object> props = new ArrayList<>();
        for (long p = 0; p < count; p++) {
            char k = (char) b.get(pos++);
            switch (k) {
                case 'C', 'B' -> { props.add(b.get(pos) != 0); pos += 1; }
                case 'Y' -> { props.add((double) b.getShort(pos)); pos += 2; }
                case 'I' -> { props.add((double) b.getInt(pos)); pos += 4; }
                case 'F' -> { props.add((double) b.getFloat(pos)); pos += 4; }
                case 'D' -> { props.add(b.getDouble(pos)); pos += 8; }
                case 'L' -> { props.add((double) b.getLong(pos)); pos += 8; }
                case 'S', 'R' -> {
                    int len = b.getInt(pos); pos += 4;
                    byte[] s = new byte[len];
                    b.get(pos, s);
                    props.add(s);
                    pos += len;
                }
                default -> {
                    int n = b.getInt(pos), enc = b.getInt(pos + 4), len = b.getInt(pos + 8);
                    pos += 12;
                    byte[] raw = new byte[len];
                    b.get(pos, raw);
                    pos += len;
                    int each = switch (k) { case 'f', 'i' -> 4; case 'd', 'l' -> 8; default -> 1; };
                    if (enc == 1) {
                        java.util.zip.Inflater inf = new java.util.zip.Inflater();
                        inf.setInput(raw);
                        byte[] got = new byte[n * each];
                        int off = 0;
                        while (off < got.length && !inf.finished()) off += inf.inflate(got, off, got.length - off);
                        inf.end();
                        raw = got;
                    }
                    ByteBuffer a = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
                    double[] d = new double[n];
                    for (int i = 0; i < n; i++) {
                        d[i] = switch (k) {
                            case 'f' -> a.getFloat(i * 4);
                            case 'i' -> a.getInt(i * 4);
                            case 'd' -> a.getDouble(i * 8);
                            case 'l' -> a.getLong(i * 8);
                            default -> a.get(i);
                        };
                    }
                    props.add(d);
                }
            }
        }
        List<Node> kids = new ArrayList<>();
        int[] in = { pos };
        while (in[0] < end) {
            Node kid = node(b, in, ver);
            if (kid == null) break;
            kids.add(kid);
        }
        at[0] = (int) end;
        return new Node(new String(nb, StandardCharsets.ISO_8859_1), props, kids);
    }

    // ---- DirectX text (Molotov)

    private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?(?:[eE][-+]?\\d+)?");

    /** The numbers inside the block that starts at the first '{' after `from`, up to `to`. */
    private static double[] numbers(String s, int from, int to) {
        Matcher m = NUMBER.matcher(s.substring(s.indexOf('{', from) + 1, to));
        List<Double> d = new ArrayList<>();
        while (m.find()) d.add(Double.parseDouble(m.group()));
        double[] out = new double[d.size()];
        for (int i = 0; i < out.length; i++) out[i] = d.get(i);
        return out;
    }

    static float[] x(String s) {
        Matcher mesh = Pattern.compile("(?m)^\\s*Mesh\\b[^{\\n]*\\{").matcher(s);
        if (!mesh.find()) throw new IllegalStateException("no Mesh in the .X file");
        int start = mesh.start();
        int nrm = s.indexOf("MeshNormals", start), uvs = s.indexOf("MeshTextureCoords", start);
        int mat = s.indexOf("MeshMaterialList", start);
        if (nrm < 0 || uvs < 0) throw new IllegalStateException("the .X mesh has no normals or uvs");
        double[] m = numbers(s, start, nrm);
        double[] n = numbers(s, nrm, mat > nrm && mat < uvs ? mat : uvs);
        double[] u = numbers(s, uvs, s.length());
        int nv = (int) m[0];
        int faces = (int) m[1 + nv * 3];
        int nn = (int) n[0];
        FloatList out = new FloatList();
        List<float[]> poly = new ArrayList<>();
        int fp = 2 + nv * 3, np = 2 + nn * 3;
        for (int f = 0; f < faces; f++) {
            int k = (int) m[fp++];
            int kn = (int) n[np++];
            for (int c = 0; c < k; c++) {
                int vi = (int) m[fp++];
                int ni = c < kn ? (int) n[np + c] : vi;
                poly.add(new float[] { (float) m[1 + vi * 3], (float) m[2 + vi * 3], (float) m[3 + vi * 3],
                        (float) n[1 + ni * 3], (float) n[2 + ni * 3], (float) n[3 + ni * 3],
                        (float) u[1 + vi * 2], (float) u[2 + vi * 2] });
            }
            np += kn;
            fan(poly, out);
            poly.clear();
        }
        return out.toArray();
    }

    private static void fan(List<float[]> poly, FloatList out) {
        for (int k = 1; k + 1 < poly.size(); k++) {
            out.add(poly.get(0));
            out.add(poly.get(k));
            out.add(poly.get(k + 1));
        }
    }

    private static final class FloatList {
        private float[] a = new float[1024];
        private int n;
        void add(float[] v) {
            if (n + v.length > a.length) a = java.util.Arrays.copyOf(a, Math.max(a.length * 2, n + v.length));
            System.arraycopy(v, 0, a, n, v.length);
            n += v.length;
        }
        float[] toArray() { return java.util.Arrays.copyOf(a, n); }
    }
}
