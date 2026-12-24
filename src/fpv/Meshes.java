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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * The shapes a model pack draws in place of the game's tiles, as something to fly into.
 *
 * DVD 08.12.2026: "fly under tables, between the bars of a railing; if you hit it, you hit it". A tile
 * says a table fills its square to the height of its top, and a railing is a wall a metre
 * high from post to post. With "6282 3D models for Viewpoint" installed the pilot sees the real
 * legs and the real bars, and flying into air that looks empty is the one thing a flight model
 * may not do. So where that pack has drawn something, the shape it drew is what the drone hits.
 *
 * Read the way Viewpoint reads it, and placed the way Viewpoint places it: MeshesTest holds the
 * placement against Viewpoint's own ObjReader and PackBind, so a change on either side shows.
 * Viewpoint's classes are not used here, only matched - its addon list keeps ObjReader from
 * addons, and this jar should not lean on what Viewpoint is free to change.
 *
 * Every model is turned into cells five centimetres across, filled where its surface is, in a
 * block from half a square before its own to half a square past it and from the floor to the
 * floor above. A column of cells is one long, its bits the cells going up.
 */
final class Meshes {

    static final double CELL = 0.05;                    // across, metres
    static final double FROM = -0.5;                    // where the block starts, in the square
    static final int ACROSS = 40;                       // cells across: -0.5 to 1.5 of a square
    static final int UP = 49;                           // cells up: one storey, under 64 for a long
    static final double CELL_UP = Drone.LEVEL_M / UP;

    /** Shapes kept. A 5x5 of squares holds a few dozen; ponytail: a fixed count, not bytes. */
    private static final int KEPT = 300;

    /** One sprite's binding, as a manifest line gives it: bind.sprite=model,degrees,x,y,z,scale. */
    record Bind(Path obj, float degrees, float x, float y, float z, float scale) { }

    private static volatile Map<String, Bind> binds = Map.of();
    private static volatile boolean ready;
    private static volatile Path from;

    /** Where models are read and cut into cells: off the threads that fly and that draw. */
    static Executor loader = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "FPVDrone meshes");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private static final Object LOADING = new Object(), FAILED = new Object();
    private static final LinkedHashMap<String, Object> shapes = new LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Object> e) { return size() > KEPT; }
    };

    /**
     * The pack's folder from the folder the game says the mod is in, wherever in it the version
     * folders put it. False when there is no pack there, and nothing changes.
     */
    static boolean open(String modDir) {
        if (modDir == null || modDir.isBlank()) return false;
        Path dir = Path.of(modDir);
        for (Path at : new Path[] { dir, dir.getParent(), dir.getParent() == null ? null : dir.getParent().getParent() }) {
            if (at == null) continue;
            for (String sub : new String[] { "common/media/voxel-studio", "media/voxel-studio" }) {
                Path pack = at.resolve(sub);
                if (!Files.isRegularFile(pack.resolve("package.properties"))) continue;
                if (pack.equals(from)) return true;
                from = pack;
                loader.execute(() -> index(pack));
                return true;
            }
        }
        Main.info("meshes: no voxel-studio manifests near " + modDir);
        return false;
    }

    /** Every manifest in the pack, read in the order its own Lua registers them, later ones winning. */
    static void index(Path pack) {
        try {
            List<Path> manifests = new ArrayList<>();
            try (var all = Files.list(pack)) {
                all.filter(p -> p.getFileName().toString().endsWith(".properties")).forEach(manifests::add);
            }
            manifests.sort(java.util.Comparator.comparingInt(Meshes::order).thenComparing(Path::toString));
            Map<String, Bind> got = new HashMap<>();
            for (Path m : manifests) manifest(m, got);
            binds = got;
            ready = true;
            Main.info("meshes: " + got.size() + " sprites in " + manifests.size() + " manifests at " + pack);
        } catch (Throwable t) {
            Main.error("meshes: the pack could not be read, tiles it is", t);
        }
    }

    /** package, package-2 ... package-15, then the rest: PZVoxelStudioViewpoint.lua's own order. */
    private static int order(Path p) {
        String n = p.getFileName().toString();
        if (n.equals("package.properties")) return 1;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("package-(\\d+)\\.properties").matcher(n);
        return m.matches() ? Integer.parseInt(m.group(1)) : Integer.MAX_VALUE;
    }

    /**
     * One manifest, as Viewpoint's PackManifest reads it: a bind needs exactly six fields and a
     * scale over nought, and names a model of its own manifest or it is dropped.
     */
    private static void manifest(Path m, Map<String, Bind> into) throws java.io.IOException {
        Map<String, String> models = new HashMap<>();
        Map<String, String[]> said = new LinkedHashMap<>();
        for (String line : Files.readAllLines(m, StandardCharsets.UTF_8)) {
            line = line.strip();
            int eq = line.indexOf('=');
            if (line.isEmpty() || line.startsWith("#") || eq < 0) continue;
            String key = line.substring(0, eq).strip(), value = line.substring(eq + 1).strip();
            if (key.startsWith("model.")) models.put(key.substring(6), value);
            else if (key.startsWith("bind.")) said.put(key.substring(5), value.split(","));
        }
        for (Map.Entry<String, String[]> e : said.entrySet()) {
            String[] f = e.getValue();
            if (f.length != 6 || f[0].isBlank() || !models.containsKey(f[0].strip())) continue;
            try {
                float scale = Float.parseFloat(f[5].strip());
                if (scale <= 0) continue;
                into.put(e.getKey(), new Bind(m.resolveSibling(models.get(f[0].strip())),
                        Float.parseFloat(f[1].strip()), Float.parseFloat(f[2].strip()),
                        Float.parseFloat(f[3].strip()), Float.parseFloat(f[4].strip()), scale));
            } catch (NumberFormatException ignored) { }
        }
    }

    static boolean ready() { return ready; }

    static boolean bound(String sprite) { return sprite != null && binds.containsKey(sprite); }

    static Bind bind(String sprite) { return binds.get(sprite); }

    /**
     * The sprite's shape, or null while it is still being read, when it could not be, or when the
     * pack has nothing for it. Null is the tile, so the first sight of a model costs nothing here.
     */
    static Shape shape(String sprite) {
        Shape drawn = sprite == null ? null : pictures.get(sprite);
        if (drawn != null) return drawn;
        Bind b = sprite == null ? null : binds.get(sprite);
        if (b == null) return null;
        synchronized (shapes) {
            Object got = shapes.get(sprite);
            if (got instanceof Shape s) return s;
            if (got != null) return null;
            shapes.put(sprite, LOADING);
        }
        loader.execute(() -> {
            Object made;
            try {
                made = cells(placed(b));
            } catch (Throwable t) {
                Main.warn("meshes: " + sprite + " stays a tile: " + t);
                made = FAILED;
            }
            synchronized (shapes) { shapes.put(sprite, made); }
        });
        return null;
    }

    /** The model's triangles where Viewpoint draws them, nine floats each, in square-local metres. */
    static float[] placed(String sprite) throws java.io.IOException {
        Bind b = binds.get(sprite);
        return b == null ? null : placed(b);
    }

    /**
     * Read and placed: x east and y south from the square's north-west corner, z up from its floor.
     *
     * Exactly Viewpoint's arithmetic, in floats as it does it. ObjReader.corner swaps the OBJ's
     * axes into its own (-x, z, -y); centreCornerLaid moves a model laid from 0 to 1 back to the
     * middle of its square; PackBind.place turns and scales it; PackBoxes.of sets it at the
     * square's centre plus the bind's offset. The baked "-vp" models need nothing: their name is
     * only a name, and their file is already turned.
     *
     * The object's own lift (a thing set on a table) is the caller's, being the object's and not
     * the sprite's.
     */
    static float[] placed(Bind b) throws java.io.IOException {
        List<float[]> v = new ArrayList<>();
        int[] tri = new int[64];
        int n = 0;
        for (String line : Files.readAllLines(b.obj(), StandardCharsets.UTF_8)) {
            line = line.strip();
            if (line.startsWith("v ")) {
                String[] q = line.substring(2).strip().split("\\s+");
                v.add(new float[] { Float.parseFloat(q[0]), Float.parseFloat(q[1]), Float.parseFloat(q[2]) });
            } else if (line.startsWith("f ")) {
                // ponytail: every face is drawn - the pack tags no part as hidden (ObjReader.drawn).
                String[] q = line.substring(2).strip().split("\\s+");
                if (q.length < 3) throw new IllegalArgumentException("a face of " + q.length + " corners");
                int[] at = new int[q.length];
                for (int i = 0; i < q.length; i++) {
                    int slash = q[i].indexOf('/');
                    int k = Integer.parseInt(slash < 0 ? q[i] : q[i].substring(0, slash));
                    at[i] = k < 0 ? v.size() + k : k - 1;
                    if (at[i] < 0 || at[i] >= v.size()) throw new IllegalArgumentException("no vertex " + k);
                }
                for (int i = 1; i + 1 < q.length; i++) {
                    if (n + 3 > tri.length) tri = java.util.Arrays.copyOf(tri, tri.length * 2);
                    tri[n++] = at[0]; tri[n++] = at[i]; tri[n++] = at[i + 1];
                }
            }
        }
        // Viewpoint's own axes, and its test for a model laid in the corner, over the corners the
        // faces use - its mesh holds no others.
        float minA = Float.MAX_VALUE, maxA = -Float.MAX_VALUE, minC = Float.MAX_VALUE, maxC = -Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            float[] p = v.get(tri[i]);
            minA = Math.min(minA, -p[0]); maxA = Math.max(maxA, -p[0]);
            minC = Math.min(minC, -p[1]); maxC = Math.max(maxC, -p[1]);
        }
        float shift = maxA <= 0.02f && maxC <= 0.02f && minA >= -1.02f && minC >= -1.02f
                && maxA - minA > 0.7f && maxC - minC > 0.7f ? 0.5f : 0f;
        double r = Math.toRadians(b.degrees());
        float cos = (float) Math.cos(r), sin = (float) Math.sin(r), s = b.scale();
        float[] out = new float[n * 3];
        for (int i = 0; i < n; i++) {
            float[] p = v.get(tri[i]);
            float a = -p[0] + shift, up = p[2], c = -p[1] + shift;
            float sa = a * s, sc = c * s;
            out[i * 3] = 0.5f + b.x() - (sa * cos - sc * sin);
            out[i * 3 + 1] = 0.5f + b.y() - (sa * sin + sc * cos);
            out[i * 3 + 2] = b.z() + up * s;
        }
        return out;
    }

    /**
     * The surface of the triangles, as cells. Each triangle is walked in steps of half a cell,
     * which leaves no hole a cell wide in it.
     *
     * ponytail: the surface only - a closed box is a hollow shell here. A drone can only reach
     * the inside of one by going through a wall of it, which is already a hit.
     */
    static Shape cells(float[] t) {
        Shape s = new Shape();
        for (int i = 0; i + 8 < t.length; i += 9) {
            double ux = t[i + 3] - t[i], uy = t[i + 4] - t[i + 1], uz = t[i + 5] - t[i + 2];
            double vx = t[i + 6] - t[i], vy = t[i + 7] - t[i + 1], vz = t[i + 8] - t[i + 2];
            double wx = vx - ux, wy = vy - uy, wz = vz - uz;
            double longest = Math.sqrt(Math.max(ux * ux + uy * uy + uz * uz,
                    Math.max(vx * vx + vy * vy + vz * vz, wx * wx + wy * wy + wz * wz)));
            int steps = Math.max(1, (int) Math.ceil(longest / (CELL * 0.5)));
            for (int a = 0; a <= steps; a++) {
                for (int c = 0; a + c <= steps; c++) {
                    double p = (double) a / steps, q = (double) c / steps;
                    s.mark(t[i] + ux * p + vx * q, t[i + 1] + uy * p + vy * q, t[i + 2] + uz * p + vz * q);
                }
            }
        }
        return s;
    }

    // ---- a shape off the sprite's own picture, for what the pack has no model of (DVD
    // 11.12.2026: "can this be made universal? every model has a part that is empty and
    // a part where there is something" - the scaffolding's upper railings, from no pack at all).

    /**
     * Traced pictures by sprite, null where there was nothing to trace. Asked and filled on the
     * game thread only, so a plain map; ponytail: never emptied, one entry a kind of fence.
     */
    static final Map<String, Shape> pictures = new HashMap<>();

    /**
     * A thing standing on the north or west line of its square, as its picture draws it. A
     * line is a plane, and the tile's view of a plane is one to one - across the picture is along
     * the line, up the picture is up it - so every pixel the picture fills goes back where it
     * stands, and a railing comes out bars and gaps whoever made it and whatever it is called.
     * Right of the middle is the north line, left of it the west. A sheet ten centimetres thick.
     *
     * The canvas, measured on walls_exterior_house_01_1 in Tiles2x: 128 by 256, the square's
     * north-west corner at (64, 192), its north-east at (128, 224), a storey 192 high. A 1x
     * picture is the same at half.
     */
    static Shape fromPicture(boolean[] solid, int w, int h, boolean north, boolean west) {
        double mid = w / 2.0, storey = w * 1.5;
        Shape s = new Shape();
        boolean any = false;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!solid[y * w + x]) continue;
                double px = x + 0.5;
                boolean n = px >= mid;
                if (n ? !north : !west) continue;
                double t = Math.abs(px - mid) / mid;            // along the line from its north-west end
                double up = (storey + t * mid / 2 - (y + 0.5)) / storey * Drone.LEVEL_M;
                if (up < 0) continue;
                for (double across = -0.02; across < 0.03; across += 0.04) {
                    if (n) s.mark(t, across, up); else s.mark(across, t, up);
                }
                any = true;
            }
        }
        return any ? s : null;
    }

    /** The same, off the game's sprite: its texture's mask, which the game keeps for clicks. */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    static Shape trace(String name, Object sprite, boolean north, boolean west) {
        if (pictures.containsKey(name)) return pictures.get(name);
        Shape s = null;
        try {
            Class dirs = Class.forName("zombie.iso.IsoDirections", false, sprite.getClass().getClassLoader());
            Object tex = sprite.getClass().getMethod("getTextureForCurrentFrame", dirs)
                    .invoke(sprite, Enum.valueOf(dirs, "N"));
            Object mask = tex == null ? null : tex.getClass().getMethod("getMask").invoke(tex);
            if (mask != null) {
                int w = (Integer) tex.getClass().getMethod("getWidthOrig").invoke(tex);
                int h = (Integer) tex.getClass().getMethod("getHeightOrig").invoke(tex);
                int ox = (int) (float) (Float) tex.getClass().getMethod("getOffsetX").invoke(tex);
                int oy = (int) (float) (Float) tex.getClass().getMethod("getOffsetY").invoke(tex);
                int mw = (Integer) mask.getClass().getMethod("getWidth").invoke(mask);
                int mh = (Integer) mask.getClass().getMethod("getHeight").invoke(mask);
                java.lang.reflect.Method get = mask.getClass().getMethod("get", int.class, int.class);
                boolean[] solid = new boolean[w * h];
                for (int y = 0; y < mh; y++) {
                    for (int x = 0; x < mw; x++) {
                        int cx = x + ox, cy = y + oy;
                        if (cx >= 0 && cy >= 0 && cx < w && cy < h && (Boolean) get.invoke(mask, x, y)) solid[cy * w + cx] = true;
                    }
                }
                s = fromPicture(solid, w, h, north, west);
            }
        } catch (Throwable t) {
            Main.warn("meshes: " + name + " could not be traced: " + t);
        }
        pictures.put(name, s);
        Main.info("meshes: " + name + (s != null ? " traced from its picture" : " has no picture to trace"));
        return s;
    }

    /** One placed model as cells. Heights here are over the floor of its storey plus its lift. */
    static final class Shape {
        final long[] columns = new long[ACROSS * ACROSS];
        private final HashMap<Long, double[][]> slices = new HashMap<>();

        void mark(double x, double y, double z) {
            int i = (int) Math.floor((x - FROM) / CELL), j = (int) Math.floor((y - FROM) / CELL);
            int k = (int) Math.floor(z / CELL_UP);
            if (i < 0 || j < 0 || i >= ACROSS || j >= ACROSS || k < 0 || k >= UP) return;
            columns[j * ACROSS + i] |= 1L << k;
        }

        /**
         * What of it is between two heights, as boxes in the square: x from, y from, x to, y to,
         * which is what WorldRules.chair gives and pushAt already walks. Rows of cells merged
         * into strips and strips of the same span into boxes, so a table leg is one box.
         */
        double[][] slice(double lo, double hi) {
            int k0 = (int) Math.floor(lo / CELL_UP), k1 = (int) Math.floor(hi / CELL_UP);
            if (k1 < 0 || k0 >= UP || k1 < k0) return new double[0][];
            k0 = Math.max(0, k0); k1 = Math.min(UP - 1, k1);
            long band = (k1 == 63 ? -1L : (1L << (k1 + 1)) - 1) & ~((1L << k0) - 1);
            synchronized (slices) {
                double[][] got = slices.get(band);
                if (got != null) return got;
            }
            List<double[]> done = new ArrayList<>();
            Map<Integer, double[]> open = new HashMap<>();
            for (int j = 0; j < ACROSS; j++) {
                Map<Integer, double[]> next = new HashMap<>();
                for (int i = 0; i < ACROSS; i++) {
                    if ((columns[j * ACROSS + i] & band) == 0) continue;
                    int end = i;
                    while (end + 1 < ACROSS && (columns[j * ACROSS + end + 1] & band) != 0) end++;
                    int key = i * ACROSS + end;
                    double[] box = open.remove(key);
                    if (box == null) box = new double[] { FROM + i * CELL, FROM + j * CELL, FROM + (end + 1) * CELL, 0 };
                    box[3] = FROM + (j + 1) * CELL;
                    next.put(key, box);
                    i = end;
                }
                done.addAll(open.values());
                open = next;
            }
            done.addAll(open.values());
            double[][] got = done.toArray(new double[0][]);
            synchronized (slices) {
                if (slices.size() > 64) slices.clear();
                slices.put(band, got);
            }
            return got;
        }

        /**
         * Under and over a disc of radius r at (x, y) in the square: the highest top that is at or
         * under `split`, into out[0], and the lowest underside at or over it, into out[1], both
         * shifted by `off` - the caller's heights are over the world, these are over the storey.
         */
        void levels(double x, double y, double r, double split, double off, double[] out) {
            int i0 = Math.max(0, (int) Math.floor((x - r - FROM) / CELL));
            int i1 = Math.min(ACROSS - 1, (int) Math.floor((x + r - FROM) / CELL));
            int j0 = Math.max(0, (int) Math.floor((y - r - FROM) / CELL));
            int j1 = Math.min(ACROSS - 1, (int) Math.floor((y + r - FROM) / CELL));
            for (int j = j0; j <= j1; j++) {
                for (int i = i0; i <= i1; i++) {
                    long bits = columns[j * ACROSS + i];
                    if (bits == 0) continue;
                    double cx = Math.max(FROM + i * CELL, Math.min(FROM + (i + 1) * CELL, x)) - x;
                    double cy = Math.max(FROM + j * CELL, Math.min(FROM + (j + 1) * CELL, y)) - y;
                    if (cx * cx + cy * cy >= r * r) continue;
                    while (bits != 0) {
                        int from = Long.numberOfTrailingZeros(bits);
                        int to = from + Long.numberOfTrailingZeros(~(bits >>> from));
                        double bottom = from * CELL_UP, top = to * CELL_UP;
                        if (top <= split) out[0] = Math.max(out[0], off + top);
                        else if (bottom >= split) out[1] = Math.min(out[1], off + bottom);
                        bits &= to >= 64 ? 0 : -(1L << to);
                    }
                }
            }
        }
    }

    private Meshes() { }
}
