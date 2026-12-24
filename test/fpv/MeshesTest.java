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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The model pack's shapes as something to fly into (08.12.2026: "fly under tables,
 * between the bars of a railing; if you hit it, you hit it").
 *
 * Two halves. The placement is held against Viewpoint's own code on the classpath - ObjReader
 * reads the file, PackBind turns it - because a shape a few centimetres off what the pilot sees
 * is a wall in thin air, and that is the fault this whole thing exists to remove. And the rules
 * are flown against real files from the installed pack: a railing, a table. Without the pack
 * those are skipped, loudly, and the rest still runs.
 *
 * Run with the game's folder; the pack is looked for in the Workshop beside it.
 */
public final class MeshesTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        Meshes.loader = Runnable::run;          // read where it is asked, so a test can wait for it
        placementOfMadeUpModels();
        aFenceFromItsPicture();

        Path pack = null;
        if (args.length > 0) {
            Path game = Path.of(args[0]);
            Path steamapps = game.getParent() == null ? null : game.getParent().getParent();
            if (steamapps != null) pack = steamapps.resolve(
                    "workshop/content/108600/3837839594/mods/PZVoxelStudioViewpoint/common/media/voxel-studio");
        }
        if (pack == null || !Files.isRegularFile(pack.resolve("package.properties"))) {
            System.out.println("!!!!! MeshesTest: the model pack (Workshop 3837839594) is not installed at "
                    + pack + " - the railing and the table are NOT checked !!!!!");
        } else {
            Meshes.index(pack);
            check("the pack is read: " + Meshes.bound("fixtures_railings_01_49"), Meshes.ready());
            placementOfThePacksModels();
            betweenThePostsFlies();
            betweenTheBars();
            underAndOnATable();
            theTilesWhereTheShapesCannotRule();
        }
        System.out.println("MeshesTest: " + checks + " checks passed");
    }

    // ---- where Viewpoint draws it

    /**
     * Our placement against Viewpoint's: ObjReader.parse for the file, PackBind.place for the
     * turn and the scale, and PackBoxes.of's arithmetic for the square - its centre plus the
     * bind's offset, z up - with the square at the origin and nothing lifting the object.
     */
    private static Set<String> viewpoint(List<String> obj, Meshes.Bind b) throws Exception {
        Method parse = Class.forName("viewpoint.packs.ObjReader").getDeclaredMethod("parse", List.class);
        parse.setAccessible(true);
        Object mesh = parse.invoke(null, obj);
        Method vertices = mesh.getClass().getDeclaredMethod("vertices");
        vertices.setAccessible(true);
        float[] v = (float[]) vertices.invoke(mesh);
        Class<?> bindType = Class.forName("viewpoint.packs.PackBind");
        Object bind = bindType.getConstructor(Class.forName("viewpoint.render.PackModel"), float.class,
                float.class, float.class, float.class, float.class)
                .newInstance(null, b.degrees(), b.x(), b.y(), b.z(), b.scale());
        Method place = bindType.getMethod("place", float.class, float.class, float.class, boolean.class, float[].class);
        Set<String> out = new HashSet<>();
        float[] p = new float[3];
        for (int i = 0; i + 2 < v.length; i += 9) {
            place.invoke(bind, v[i], v[i + 1], v[i + 2], true, p);
            out.add(key(0.5f + b.x() - p[0], 0.5f + b.y() - p[2], b.z() + p[1]));
        }
        return out;
    }

    private static Set<String> ours(Meshes.Bind b) throws Exception {
        float[] t = Meshes.placed(b);
        Set<String> out = new HashSet<>();
        for (int i = 0; i + 2 < t.length; i += 3) out.add(key(t[i], t[i + 1], t[i + 2]));
        return out;
    }

    private static String key(float x, float y, float z) {
        return Math.round(x * 1e5) + "," + Math.round(y * 1e5) + "," + Math.round(z * 1e5);
    }

    private static void same(String what, Meshes.Bind b) throws Exception {
        Set<String> theirs = viewpoint(Files.readAllLines(b.obj()), b), mine = ours(b);
        check(what + " - " + mine.size() + " corners where Viewpoint draws them",
                mine.size() > 3 && mine.equals(theirs));
    }

    /** Turned, scaled, laid in the corner, with quads, slashes and counting from the end. */
    private static void placementOfMadeUpModels() throws Exception {
        Path dir = Files.createTempDirectory("fpvmesh");
        Path corner = dir.resolve("corner.obj");
        // A box laid from 0 to 1, as some exporters lay a tile: Viewpoint centres those.
        Files.write(corner, List.of("# laid in the corner",
                "v 0.02 0.01 0", "v 0.98 0.01 0", "v 0.98 0.99 0", "v 0.02 0.99 0",
                "v 0.02 0.01 0.8", "v 0.98 0.01 0.8", "v 0.98 0.99 0.8", "v 0.02 0.99 0.8",
                "vt 0 0", "vt 1 0", "vt 1 1", "vt 0 1", "vn 0 0 1",
                "f 5/1/1 6/2/1 7/3/1 8/4/1", "f -8/1/1 -7/2/1 -6/3/1 -5/4/1", "f 1//1 2//1 6//1", "f 1 6 5"));
        Path middle = dir.resolve("middle.obj");
        Files.write(middle, List.of("v -0.3 -0.1 0", "v 0.4 -0.1 0", "v 0.4 0.2 0.9", "v -0.3 0.2 0.5",
                "f 1 2 3 4"));
        same("a model laid in the corner is centred", new Meshes.Bind(corner, 0, 0, 0, 0, 1));
        same("and turned a quarter with an offset", new Meshes.Bind(corner, 90, 0.1f, -0.2f, 0.05f, 1));
        same("a model scaled by half and turned the other way", new Meshes.Bind(middle, -90, 0.25f, 0, 0, 0.5f));
        same("a model scaled up and turned by an odd angle", new Meshes.Bind(middle, 33, 0, 0.3f, 0.1f, 1.7f));
        float[] t = Meshes.placed(new Meshes.Bind(corner, 0, 0, 0, 0, 1));
        float lo = Float.MAX_VALUE;
        for (int i = 0; i < t.length; i += 3) lo = Math.min(lo, t[i]);
        check("laid in the corner, it is drawn from the square's west side: " + lo, Math.abs(lo - 0.02f) < 1e-5);
    }

    private static void placementOfThePacksModels() throws Exception {
        for (String s : new String[] { "fixtures_railings_01_49", "fixtures_railings_01_83",
                "fixtures_railings_01_51", "fixtures_railings_01_39", "furniture_tables_high_01_14",
                "furniture_shelving_01_50", "furniture_seating_indoor_03_123" }) {
            Meshes.Bind b = Meshes.bind(s);
            check("the pack binds " + s, b != null);
            same(s + " (" + b.degrees() + " degrees, offset " + b.x() + "," + b.y() + ")", b);
        }
    }

    // ---- what the drone hits

    private static final int IX = 100, IY = 200, HERE = Drone.SQUARES / 2;

    /** The facts with one square or one line set, the rest empty. */
    private static void facts(int square, int top, int northEdge) {
        String[] sq = new String[Drone.SQUARES], ed = new String[Drone.EDGES], tops = new String[Drone.SQUARES];
        java.util.Arrays.fill(sq, "00");
        java.util.Arrays.fill(ed, "00");
        java.util.Arrays.fill(tops, "0");
        sq[HERE] = String.format("%02x", square);
        tops[HERE] = String.valueOf(top);
        ed[HERE * 2] = String.format("%02x", northEdge);
        Drone.worldFacts(IX, IY, String.join("", sq), String.join(",", tops), String.join("", ed));
    }

    /** What Lua's meshSquare would send, on the drone's own square. */
    private static void shapes(String here) {
        String[] p = new String[Drone.SQUARES];
        java.util.Arrays.fill(p, "");
        p[HERE] = here;
        Drone.meshFacts(IX, IY, 0, String.join("/", p));
    }

    private static final int FENCE = WorldRules.BLOCKED | WorldRules.HOPPABLE;

    /**
     * The maintainer's own railing (08.12.2026): a rail at a metre on posts a metre apart, along the north
     * line of the square. As a tile it is a wall a metre high from post to post.
     */
    private static void betweenThePostsFlies() throws Exception {
        String rail = "18,0,fixtures_railings_01_49;";
        facts(0, 0, FENCE);
        Drone.ruleOnWhatWasSeen(0.5);
        check("as a tile the railing is a wall from post to post", Drone.touchesSolid(IX + 0.5, IY));

        shapes(rail);
        Drone.ruleOnWhatWasSeen(0.5);
        check("the first sight of a model is still the tile, while it is read",
                Drone.touchesSolid(IX + 0.5, IY));

        facts(0, 0, FENCE);                     // next frame: read now
        shapes(rail);
        Drone.ruleOnWhatWasSeen(0.5);
        double[] push = new double[7];
        check("between the posts flies", !Drone.touchesSolid(IX + 0.5, IY)
                && !Drone.solidPush(IX + 0.5, IY - 0.4, IX + 0.5, IY + 0.4, push));
        check("into the post is a hit, as a wall is", Drone.touchesSolid(IX + 0.97, IY)
                && Drone.solidPush(IX + 0.97, IY - 0.4, IX + 0.97, IY + 0.4, push) && push[1] < -0.9);
        check("and at speed it is caught crossing", Drone.solidPush(IX + 0.02, IY - 0.6, IX + 0.02, IY + 0.6, push));
        Drone.ruleOnWhatWasSeen(1.06);
        check("into the rail on top is a hit", Drone.touchesSolid(IX + 0.5, IY));
        Drone.ruleOnWhatWasSeen(1.4);
        check("and over the rail is air", !Drone.touchesSolid(IX + 0.5, IY));
        double[] at = Drone.meshLevels(IX + 0.5, IY + 0.05, 1.3);
        check("the rail is something to sit on: " + at[0], at[0] > 1.0 && at[0] < 1.2);
    }

    /** Bars fifteen centimetres apart: a Tinywhoop's width, not a 5"'s. */
    private static void betweenTheBars() throws Exception {
        java.lang.reflect.Field radius = Drone.class.getDeclaredField("hitRadius");
        radius.setAccessible(true);
        double was = radius.getDouble(null);
        try {
            radius.setDouble(null, 0.04);
            Meshes.shape("fixtures_railings_01_109");
            facts(0, 0, FENCE);
            shapes("18,0,fixtures_railings_01_109;");
            Drone.ruleOnWhatWasSeen(0.5);
            check("a gap between the railing bars is open at bar height",
                    !Drone.touchesSolid(IX + 0.175, IY) && !Drone.touchesSolid(IX + 0.425, IY));
            check("and the bars beside it are not", Drone.touchesSolid(IX + 0.30, IY)
                    && Drone.touchesSolid(IX + 0.55, IY));
            Drone.ruleOnWhatWasSeen(0.94);
            check("at the height of the rail the gap is shut", Drone.touchesSolid(IX + 0.175, IY));
            radius.setDouble(null, was);
            Drone.ruleOnWhatWasSeen(0.5);
            check("a 5\" is wider than the gap, and hits", Drone.touchesSolid(IX + 0.175, IY));
        } finally {
            radius.setDouble(null, was);
        }
    }

    /** A round table on one leg, its top at 0.62 to 0.67. */
    private static void underAndOnATable() {
        String table = "17,0,furniture_tables_high_01_14;";
        Meshes.shape("furniture_tables_high_01_14");
        facts(WorldRules.TRANS, 67, 0);
        Drone.ruleOnWhatWasSeen(0.3);
        check("as a tile the middle of a table is air underneath", !Drone.touchesSolid(IX + 0.5, IY + 0.5));
        shapes(table);
        Drone.ruleOnWhatWasSeen(0.3);
        check("under the shaped table is open", !Drone.touchesSolid(IX + 0.2, IY + 0.5));
        check("and its leg is in the way", Drone.touchesSolid(IX + 0.5, IY + 0.5));
        check("the drone's own square has gone over to the shapes", Drone.meshedHere());
        Drone.ruleOnWhatWasSeen(0.55);
        check("just under the top, where the tile had a slab, beside the leg is open",
                !Drone.touchesSolid(IX + 0.2, IY + 0.5));
        double[] under = Drone.meshLevels(IX + 0.2, IY + 0.5, 0.3);
        check("under a table top is a ceiling: " + under[1], under[1] > 0.55 && under[1] < 0.63);
        double[] close = Drone.meshLevels(IX + 0.2, IY + 0.5, 0.45);
        check("and a hand under it, still a ceiling: " + close[1], close[1] > 0.55 && close[1] < 0.63);
        double[] over = Drone.meshLevels(IX + 0.5, IY + 0.3, 1.0);
        check("and from above it is a floor: " + over[0], over[0] > 0.65 && over[0] < 0.72
                && over[1] == Double.POSITIVE_INFINITY);
        Drone.ruleOnWhatWasSeen(over[0] + 0.04);
        check("sitting on the shaped table it is not pushed off it", !Drone.touchesSolid(IX + 0.5, IY + 0.5));
        Drone.ruleOnWhatWasSeen(0.64);
        check("the edge of the top is in the way", Drone.touchesSolid(IX + 0.5, IY - 0.08));

        // Set on something, it is that much higher - the object's lift, not the sprite's.
        shapes("17,30,furniture_tables_high_01_14;");
        double[] lifted = Drone.meshLevels(IX + 0.5, IY + 0.3, 1.4);
        check("an object set on something is lifted with it: " + lifted[0],
                Math.abs(lifted[0] - over[0] - 0.30) < 1e-9);
        Drone.meshFacts(IX, IY, 1, "/".repeat(HERE) + table + "/".repeat(Drone.SQUARES - 1 - HERE));
        double[] upstairs = Drone.meshLevels(IX + 0.5, IY + 0.3, Drone.LEVEL_M + 1.0);
        check("and a storey up it is a storey up", Math.abs(upstairs[0] - over[0] - Drone.LEVEL_M) < 1e-9);
    }

    /**
     * A fence no pack draws, from its picture: posts at both ends of the north line up to a rail
     * at a metre, and a post in the middle of the west line. Painted the way the game's iso view
     * paints a 2x tile - a point (x east, y south, up) at 64 + 64(x - y), 192 + 32(x + y) - 192
     * up / storey - and nothing of Meshes in the painting.
     */
    private static void aFenceFromItsPicture() {
        boolean[] pic = new boolean[128 * 256];
        double[][] parts = { // x0, x1, y0, y1, up0, up1
            { 0, 0.06, 0, 0, 0, 1.0 }, { 0.94, 1, 0, 0, 0, 1.0 }, { 0, 1, 0, 0, 0.95, 1.05 },
            { 0, 0, 0.47, 0.53, 0, 1.0 } };
        for (double[] p : parts) {
            for (double x = p[0]; x <= p[1]; x += 0.002) {
                for (double y = p[2]; y <= p[3]; y += 0.002) {
                    for (double up = p[4]; up <= p[5]; up += 0.002) {
                        int sx = (int) (64 + 64 * (x - y)), sy = (int) (192 + 32 * (x + y) - 192 * up / Drone.LEVEL_M);
                        if (sx >= 0 && sx < 128 && sy >= 0 && sy < 256) pic[sy * 128 + sx] = true;
                    }
                }
            }
        }
        Meshes.pictures.put("picture_fence_1", Meshes.fromPicture(pic, 128, 256, true, false));
        Meshes.pictures.put("picture_corner_1", Meshes.fromPicture(pic, 128, 256, true, true));
        facts(0, 0, FENCE);
        shapes("18,0,picture_fence_1;");
        Drone.ruleOnWhatWasSeen(0.5);
        check("a fence off its picture: between its posts flies", !Drone.touchesSolid(IX + 0.5, IY));
        check("into its post is a hit", Drone.touchesSolid(IX + 0.97, IY));
        check("and the west half of a north fence's picture is not on the west line",
                !Drone.touchesSolid(IX, IY + 0.5));
        Drone.ruleOnWhatWasSeen(1.0);
        check("its rail is where the picture has it", Drone.touchesSolid(IX + 0.5, IY));
        facts(0, 0, FENCE);
        shapes("22,0,picture_corner_1;");
        Drone.ruleOnWhatWasSeen(0.5);
        check("a corner piece's left half is the west line", Drone.touchesSolid(IX, IY + 0.5)
                && !Drone.touchesSolid(IX, IY + 0.28));
    }

    /** Where the shapes cannot rule alone, the tiles still do - all of it, not half. */
    private static void theTilesWhereTheShapesCannotRule() {
        String rail = "18,0,fixtures_railings_01_49;";
        facts(0, 0, FENCE);
        shapes(rail + "10,0,walls_exterior_house_01_1;");
        Drone.ruleOnWhatWasSeen(0.5);
        check("a wall on the same line keeps it a wall", Drone.touchesSolid(IX + 0.5, IY));
        facts(0, 0, FENCE);
        shapes(rail + "2,0,fence_not_in_the_pack_01_1;");
        Drone.ruleOnWhatWasSeen(0.5);
        check("so does anything on it the pack does not draw", Drone.touchesSolid(IX + 0.5, IY));
        facts(0, 0, FENCE | WorldRules.WINDOW);
        shapes(rail);
        Drone.ruleOnWhatWasSeen(0.5);
        check("a window on the line is never opened by a shape", Drone.touchesSolid(IX + 0.5, IY));
        facts(0, 0, FENCE);
        Drone.ruleOnWhatWasSeen(0.5);
        check("no shapes sent this frame, the tiles rule again", Drone.touchesSolid(IX + 0.5, IY)
                && Drone.meshLevels(IX + 0.5, IY, 1.3)[0] == Double.NEGATIVE_INFINITY);
        facts(WorldRules.TRANS, 67, 0);
        shapes("17,0,furniture_tables_high_01_14;1,0,crate_not_in_the_pack_01_1;");
        Drone.ruleOnWhatWasSeen(0.64);
        check("a square with something undrawn on it stays the tiles'",
                !Drone.meshedHere() && Drone.touchesSolid(IX + 0.5, IY + 0.5));
        facts(WorldRules.TRANS, 67, 0);
        shapes("25,0,furniture_tables_high_01_14;");
        check("a drawn thing that must keep the tiles' rules does", !Drone.meshedHere());
        facts(WorldRules.TRANS, 67, 0);
        Drone.meshFacts(IX + 1, IY, 0, "/".repeat(HERE) + "17,0,furniture_tables_high_01_14;" + "/".repeat(Drone.SQUARES - 1 - HERE));
        check("shapes for another square than the facts' are not believed", !Drone.meshedHere());
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what);
        System.out.println("  ok: " + what);
    }

    private MeshesTest() { }
}
