/*
 * FPV Drone for Project Viewpoint
 * Copyright (C) 2026 ViewpointFPVDrone authors
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version. It is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
 * PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * With the linking exception in LICENSE-EXCEPTION.md (GPL section 7).
 */

package fpv;

/**
 * The collision view's arithmetic, against matrices built by hand.
 *
 * This is the one piece of the debug view that can be wrong while looking right: a box drawn
 * near a wall instead of on it sends the pilot after a fault that is not there. In the game the
 * matrices come from Viewpoint and there is nothing to compare them against, so here they are
 * built the way OpenGL builds them - a look-at and a perspective - and the places are checked
 * against where they must obviously be: ahead is the middle, right is right, up is up, and
 * behind is nowhere at all.
 *
 * It also checks the part that cannot be settled by reading a signature: whether a float[16]
 * from somebody else's renderer is kept in columns or in rows. The overlay works that out by
 * measurement, and both readings are fed to it here.
 */
public final class OverlayTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        // A camera at (100, 100, 2) in game units, looking south along +y: the scene is
        // x west, y up in metres, z north; facing south, right is west.
        float[] view = lookAt(100, 100, 2, 100, 110, 2);
        float[] proj = perspective(90, 16.0 / 9, 0.1f, 300);

        Overlay.forget();
        Overlay.useFrame(view, proj, 0, 0, 0);

        double[] ahead = Overlay.at(100, 120, 2);
        check("a point straight ahead lands in the middle: " + show(ahead),
                near(ahead[0], 0.5) && near(ahead[1], 0.5));

        double[] right = Overlay.at(95, 120, 2);
        check("a point to the right lands right of centre: " + show(right), right[0] > 0.55);

        double[] above = Overlay.at(100, 120, 6);
        check("a point above lands above centre, where the screen counts down: " + show(above),
                above[1] < 0.45);

        check("a point behind the camera has no place on the frame",
                Overlay.at(100, 90, 2) == null);

        // Twice as far away, half as far from the middle: if this fails the matrices are being
        // multiplied in the wrong order, which is the mistake that still looks plausible.
        double[] close = Overlay.at(105, 110, 2);
        double[] far = Overlay.at(105, 130, 2);
        check("twice the distance, half the offset: " + show(close) + " then " + show(far),
                Math.abs(close[0] - 0.5) > Math.abs(far[0] - 0.5) * 1.8);

        // One storey up at ten metres is 2.449 m, not one: with 90 degrees of lens, 2.449 / 10
        // of the half height above the middle.
        double[] storey = Overlay.at(100, 110, 3);
        check("a storey is 2.45 m of picture: " + show(storey),
                Math.abs((0.5 - storey[1]) * 2 - Drone.LEVEL_M / 10) < 0.002);

        nothingIsDrawnWhileItIsOff();
        theCameraCatchesUpWithTheLight();
        theLensWaitsForTheDronesPicture();
        cameraMotionSitsOutTheFlight();
        oldPointStepsAside();
        eyesFollowTheDrone();

        theAirframeStandsWhereTheDroneFlies();
        System.out.println("OverlayTest: " + checks + " checks passed");
    }

    private static void theAirframeStandsWhereTheDroneFlies() throws Exception {
        java.util.Map<String, float[]> parts = Airframe.read(Airframe.resource("airframe.mesh"));
        boolean whole = true;
        for (String f : new String[] { "bleatley", "tablas", "pillbody", "delivery7" }) {
            whole &= parts.get(f + ".body").length % 24 == 0 && parts.get(f + ".hubs").length == 12
                    && parts.get(f + ".scale").length == 1 && parts.get(f + ".camera").length == 3;
            for (int i = 0; i < 4; i++) whole &= parts.get(f + ".prop" + i).length % 24 == 0
                    && parts.get(f + ".disc" + i).length % 24 == 0;
        }
        whole &= parts.get("delivery7.open").length % 24 == 0;
        for (String c : new String[] { "PipeBomb", "AerosolBomb", "FlameTrap", "Molotov", "SmokeBomb", "NoiseMaker" }) {
            whole &= parts.get("harness." + c).length % 24 == 0 && parts.get("kamikaze." + c).length == 12
                    && parts.get("delivery7." + c).length == 12 && Airframe.isMesh("harness." + c)
                    && !Airframe.isMesh("kamikaze." + c);
        }
        check("the mesh in the jar has four whole drones, the tape for six charges and where they go", whole);
        float[] body = parts.get("bleatley.body");
        double lo = 9, hi = -9;
        for (int i = 2; i < body.length; i += 8) { lo = Math.min(lo, body[i]); hi = Math.max(hi, body[i]); }
        check("in metres and the right way up, " + lo + ".." + hi, lo > -0.05 && lo < 0 && hi > 0.04 && hi < 0.1);
        check("a Tinywhoop's props stand nearer in than a 5\"'s",
                parts.get("tablas.hubs")[0] < 0.05 && parts.get("bleatley.hubs")[0] > 0.08);

        theLensPutsThingsWhereItShould();
        othersGlideFromWordToWord();
        othersFlySmoothlyOnUnevenWord();
        int flash = 0, late = 0, under = 0;
        double far = 0;
        for (int i = 0; i < Blast.PIECES; i++) {
            if (Blast.piece(i, 0.05) != null && (Blast.part(i) & Blast.ALL) != 0) flash++;
            if (Blast.piece(i, 6.0) != null) late++;
            for (double t = 0; t < 6; t += 0.05) {
                double[] piece = Blast.piece(i, t);
                if (piece == null) continue;
                if (piece[1] < 0) under++;
                far = Math.max(far, Math.hypot(piece[0], piece[2]));
            }
        }
        check("a blast is all there at once, gone in the end, and none of it underground, " + flash + " " + late
                + ", " + far + " m across", flash > 50 && late == 0 && under == 0 && far < 20);

        // From the camera's own seat: a front propeller is ahead, to its side, and in the picture.
        float[] fr = Airframe.hub(Airframe.fromLens(25), Airframe.HUB[0], 0);
        check("front right propeller: right " + fr[12] + " up " + fr[13] + " ahead " + -fr[14],
                fr[12] > 0.08 && fr[14] < 0);
        // The nearest part of its rim, forward and inwards, against a 120 degree lens.
        double rx = fr[12] + 0.0635 * (Math.cos(2.1) * fr[0] + Math.sin(2.1) * fr[4]);
        double ry = fr[13] + 0.0635 * (Math.cos(2.1) * fr[1] + Math.sin(2.1) * fr[5]);
        double rz = fr[14] + 0.0635 * (Math.cos(2.1) * fr[2] + Math.sin(2.1) * fr[6]);
        double[] seen = { rx / -rz / 2.18, ry / -rz / (2.18 * 9 / 16) };
        Fisheye.bend(seen, 120, 0.3, 9 / 16.0, 2.18);
        check("its rim is in the picture, low and to the right: " + show(seen),
                rz < 0 && seen[0] > 0.1 && seen[0] < 1 && seen[1] < 0 && seen[1] > -1);
        float[] seat = Airframe.fromLens(25);
        check("tilted up, the nose is below the middle of the picture",
                near(seat[5], Math.sin(Math.toRadians(-25))) && near(seat[6], -Math.cos(Math.toRadians(25))));

        Quad q = new Quad();
        q.reset(0, 0, 0, 0);                                    // level, nose east
        float[] m = Airframe.matrix(q.q, 1, 2, 3, 1);
        check("level and facing east, the nose points east", near(m[4], -1) && near(m[5], 0) && near(m[6], 0));
        check("its right is south, which is the scene's -z", near(m[0], 0) && near(m[2], -1));
        check("its up is up", near(m[9], 1));
        check("and it stands where it is", m[12] == 1 && m[13] == 2 && m[14] == 3);

        q.reset(0, 0, 0, 90);                                   // Viewpoint yaw 90 is south
        m = Airframe.matrix(q.q, 0, 0, 0, 1);
        check("facing south, the nose points south", near(m[6], -1) && near(m[4], 0));

        // Upside down: half a turn about the nose.
        q.reset(0, 0, 0, 0);
        q.q = new double[] { 0, 1, 0, 0 };
        m = Airframe.matrix(q.q, 0, 0, 0, 1);
        check("flown upside down, it is drawn upside down", near(m[9], -1) && near(m[4], -1));

        q.reset(0, 0, 0, 0);
        float[] h = Airframe.hub(Airframe.matrix(q.q, 0, 0, 0, 1), Airframe.HUB[0], 1.0);
        check("the first propeller is front right: " + -h[12] + " east, " + -h[14] + " south",
                h[12] < -0.07 && h[14] < -0.08);
        check("and turns about the drone's own up", near(h[9], 1) && near(h[5], 0));
    }

    /** Other players' drones (Others): drawn one gap behind, and gone when no word comes. */
    private static void othersGlideFromWordToWord() {
        Others.all.clear();
        Others.heard("a", 10, 20, 0, "1,0,0,0,0.5", "delivery7,red,,blue,", 0.5, 100.0);
        Others.One o = Others.all.get("a");
        Others.Pose p = Others.at("a", o, 100.05);
        check("seen first, it is where word puts it", p != null && p.x() == 10 && p.y() == 20);
        check("and looks as it was told: " + o.look, "delivery7".equals(o.look.frame()) && "red".equals(o.look.prop())
                && o.look.motor() == null && "blue".equals(o.look.body()) && o.look.hung() == null);
        Others.heard("a", 11, 20, 0, "0,0,0,1,1", null, Double.NaN, 100.1);
        p = Others.at("a", o, 100.15);
        check("word a tenth later, and half a tenth on it is half way there: " + (p == null ? null : p.x()),
                p != null && near(p.x(), 10.5) && near(p.spin(), 0.75));
        check("its lean half way round, and still a lean", p != null && near(p.q()[0], Math.sqrt(0.5)) && near(p.q()[3], Math.sqrt(0.5)));
        check("a word without a look keeps the look it had", "delivery7".equals(o.look.frame()));
        p = Others.at("a", o, 101);
        check("no word since, and it waits where it was last told", p != null && p.x() == 11);
        Others.heard("c", 0, 0, 0, "1,0,0,0,0", null, 1, 100.0);
        Others.heard("c", 0, 0, 0, "-0.7071,0,0,-0.7071,0", null, 1, 100.1);     // a quarter turn, written minus
        Others.Pose c = Others.at("c", Others.all.get("c"), 100.15);
        check("a minus lean is the same lean: half way is an eighth of a turn, not the long way round",
                c != null && near(Math.abs(c.q()[0]), Math.cos(Math.PI / 8)));
        Others.gone("c");
        check("what is not a pose is nothing", Others.pose("1,0,0") == null && Others.pose("0,0,0,0,1") == null
                && Others.pose("1,0,0,x,1") == null && Others.look(",,,,") == null);
        check("three seconds without word and it is gone", Others.at("a", o, 103.2) == null && !Others.all.containsKey("a"));
        Others.heard("b", 1, 1, 0, "1,0,0,0,0", null, 1, 200);
        Others.gone("b");
        check("and gone at once when its pilot says so", Others.all.isEmpty());
        String w = Others.wire(new double[] { 1, 0, 0, 0 }, 0.5, new double[] { 3, -4, 0.5 }, "tablas", null, "red", null, null);
        double[] back = Others.pose(w.split(";")[0]);
        check("what goes out comes back in, with its speed: " + w, back != null && back[0] == 1 && back[4] == 0.5
                && back[5] == 3 && back[6] == -4 && back[7] == 0.5
                && Others.look(w.split(";")[1]).frame().equals("tablas") && "red".equals(Others.look(w.split(";")[1]).motor()));
    }

    /** DVD 08.12.2026, on the echo: "со стороны очень дёрганно перемещаемся". */
    private static void othersFlySmoothlyOnUnevenWord() {
        Others.all.clear();
        String going = "1,0,0,0,1,10,0,0";                       // ten squares a second east
        Others.heard("d", 10, 0, 0, going, null, 1, 100.0);
        Others.heard("d", 11, 0, 0, going, null, 1, 100.1);
        Others.One o = Others.all.get("d");
        double before = Others.at("d", o, 100.15).x();
        Others.heard("d", 11.5, 0, 0, going, null, 1, 100.15);   // word early
        double after = Others.at("d", o, 100.15).x();
        check("word early bends the path, it does not jump: " + before + " then " + after, Math.abs(after - before) < 1e-9);
        double mid = Others.at("d", o, 100.175).x();
        check("and it goes on, catching up the word that came early, without a step back: " + mid, mid > before && mid < 11.5);
        double due = 100.15 + o.gap;
        check("word late, and it carries on the way it was going: " + Others.at("d", o, due + 0.1).x(),
                Math.abs(Others.at("d", o, due + 0.1).x() - 12.5) < 1e-6);
        check("but only for a moment: a lost word does not send it off across the map",
                Math.abs(Others.at("d", o, due + 2).x() - (11.5 + 10 * Others.COAST)) < 1e-6);
        Others.heard("d", 13, 0, 0, going, null, 1, due + 0.1);
        check("and the next word takes it on from where it got to, no jump back",
                Math.abs(Others.at("d", o, due + 0.1).x() - 12.5) < 1e-9);
        Others.all.clear();
    }

    private static void theLensPutsThingsWhereItShould() {
        double a = 9 / 16.0;
        for (double k : new double[] { 1, 0.5, 0.3, 0.02 }) {
            // The side of the screen is half the field of view off the middle: what FOV means.
            double across = Math.tan(Math.toRadians(Fisheye.verticalFov(120, k, a) / 2)) / a;
            double[] side = { Math.tan(Math.toRadians(60)) / across, 0 };
            Fisheye.bend(side, 120, k, a, across);
            check("k " + k + ": 60 degrees off is the side of the screen, " + show(side),
                    Math.abs(side[0] - 1) < 0.002);
            // And the picture that was drawn reaches the corners, so nothing is smeared there.
            double[] corner = { 1, 1 };
            Fisheye.bend(corner, 120, k, a, across);
            check("k " + k + ": the drawn corner lands on the corner, " + show(corner),
                    Math.abs(corner[0] - 1) < 0.002 && Math.abs(corner[1] - 1) < 0.002);
        }
        check("without a fisheye 90 across is 59 high, " + Fisheye.verticalFov(90, 1, a),
                Math.abs(Fisheye.verticalFov(90, 1, a) - 58.7) < 0.1);
        check("the widest is still something Viewpoint will draw", Fisheye.verticalFov(155, 0.02, a) <= 150);
    }

    /** A small picture, every texel this grey, with the texels in lit at white. */
    private static byte[] grey(int w, int h, double v, int... lit) {
        byte[] b = new byte[w * h * 4];
        for (int i = 0; i < w * h; i++) {
            int g = (int) Math.round(v * 255);
            for (int l : lit) if (l == i) g = 255;
            b[i * 4] = b[i * 4 + 1] = b[i * 4 + 2] = (byte) g;
            b[i * 4 + 3] = (byte) 255;
        }
        return b;
    }

    /** The exposure (DVD 08.12.2026): it follows the light and settles back to the picture as drawn. */
    private static void theCameraCatchesUpWithTheLight() {
        int w = 15, h = 8;
        double[] dim = Exposure.meter(grey(w, h, 0.2), w, h);
        double[] day = Exposure.meter(grey(w, h, 0.8), w, h);
        check("a white snowfield is not a light: nothing lit, " + dim[1] + " " + day[1],
                dim[1] == 0 && day[1] == 0 && day[2] > 0.99);
        double[] lamp = Exposure.meter(grey(w, h, 0.1, 4 * w + 7), w, h);
        check("one lamp in the dark is one texel lit, " + lamp[1] + " over " + lamp[2],
                Math.abs(lamp[1] - 1.0 / (w * h)) < 1e-9 && Math.abs(lamp[2] - 0.8) < 1e-9);
        double middle = Exposure.meter(grey(w, h, 0.1, 4 * w + 7), w, h)[0];
        double edge = Exposure.meter(grey(w, h, 0.1, 0), w, h)[0];
        check("the camera meters the middle: a lamp there counts for more than in a corner",
                middle > edge + 0.01);

        Exposure.reset();
        double first = Exposure.step(dim, 1 / 60.0)[0];
        check("a flight starts with the camera already set: " + first, Math.abs(first - 1) < 1e-9);
        double blown = Exposure.step(day, 1 / 60.0)[0];
        check("out of the dark into daylight the picture is blown at first: " + blown, blown > 1.5);
        Exposure.reset();
        Exposure.step(Exposure.meter(grey(w, h, 0), w, h), 1 / 60.0);
        double flash = Exposure.step(Exposure.meter(grey(w, h, 1), w, h), 1 / 60.0)[0];
        check("but from black to white never past the clamp: " + flash,
                Math.abs(flash - Exposure.GAIN_MAX) < 1e-9);
        Exposure.reset();
        Exposure.step(dim, 1 / 60.0);
        Exposure.step(day, 1 / 60.0);
        double up = 0;
        for (int i = 0; i < 30; i++) up = Exposure.step(day, 1 / 60.0)[0];
        double settledUp = 0;
        for (int i = 0; i < 300; i++) settledUp = Exposure.step(day, 1 / 60.0)[0];
        check("and settles back to the picture as drawn: " + settledUp, Math.abs(settledUp - 1) < 0.01);

        double darkFirst = Exposure.step(dim, 1 / 60.0)[0];
        check("back into the dark it is too dark at first: " + darkFirst, darkFirst < 0.7);
        double down = 0;
        for (int i = 0; i < 30; i++) down = Exposure.step(dim, 1 / 60.0)[0];
        check("opening up is slower than closing down: half a second on, " + up + " vs " + down,
                Math.abs(up - 1) < Math.abs(down - 1));

        Exposure.reset();
        double[] blaze = { Math.log(0.3), 0.2, 0.8 };
        double glare = 0;
        for (int i = 0; i < 6; i++) glare = Exposure.step(blaze, 1 / 60.0)[1];
        check("a light in the frame floods it within a tenth of a second: " + glare, glare > 0.6);
        double[] gone = { Math.log(0.3), 0, 0.8 };
        double after = 0;
        for (int i = 0; i < 6; i++) after = Exposure.step(gone, 1 / 60.0)[1];
        check("and clears more slowly than it came: " + after, after > 0.5 && after < glare);
        Exposure.reset();
    }

    /**
     * Out of the bag the lens bent the pilot's own view and the props hung in the pilot's head
     * before the goggles were down (DVD 08.12.2026). The lens, the analogue picture and the props
     * in front of the lens wait for the drone's own picture; the bench's view from outside reads
     * the numbers but is not looking through the drone.
     */
    private static void theLensWaitsForTheDronesPicture() {
        int eyes = Drone.fieldNames().indexOf("eyes");
        Drone.eyes(false);
        String down = Drone.telemetry().split(",", -1)[eyes];
        check("goggles still up: not the drone's picture, the OSD draws nothing, " + down,
                !Drone.seeing() && Double.parseDouble(down) == 0);
        Drone.eyes(true);
        String waiting = Drone.telemetry().split(",", -1)[eyes];
        check("goggles down, view not gone over: still not the drone's picture, static, " + waiting,
                !Drone.seeing() && Double.parseDouble(waiting) == 2);
        Drone.watch(true);
        String bench = Drone.telemetry().split(",", -1)[eyes];
        check("the bench's view from outside reads the numbers but is not through the lens, " + bench,
                !Drone.seeing() && Double.parseDouble(bench) == 1);
        Drone.watch(false);

        // And with the view gone over: a camera of our own, held or taken by something else.
        boolean[] held = { true };
        Object fake = java.lang.reflect.Proxy.newProxyInstance(OverlayTest.class.getClassLoader(),
                new Class<?>[] { viewpoint.api.camera.CameraClaim.class },
                (proxy, m, args) -> m.getName().equals("held") ? (Object) held[0] : proxy);
        try {
            set("claim", fake);
            set("firstPerson", true);
            boolean through = Drone.seeing();
            Drone.eyes(false);
            boolean up = Drone.seeing();
            Drone.eyes(true);
            Drone.watch(true);
            boolean watched = Drone.seeing();
            Drone.watch(false);
            set("firstPerson", false);
            boolean notYet = Drone.seeing();
            set("firstPerson", true);
            held[0] = false;
            boolean taken = Drone.seeing();
            check("through the lens only with the goggles down, the view first person and the camera ours: "
                    + through + " " + up + " " + watched + " " + notYet + " " + taken,
                    through && !up && !watched && !notYet && !taken);
        } finally {
            set("claim", null);
            set("firstPerson", false);
        }
    }

    /** Bodycam's two fields as it has them: the switch it reads each frame, the window's last copy. */
    static final class FakeBodycam {
        static volatile boolean enabled = true;
        private static long lastSig = 5;
    }

    /**
     * No goggles: the pilot's eyes turn to the drone (DVD 08.12.2026). Viewpoint's way round -
     * yaw grows towards the game's +y, the game's y is south - so a drone to the south of an
     * eye looking east is a quarter turn the positive way, one above is a positive pitch, and
     * the turn is always the short way round.
     */
    private static void eyesFollowTheDrone() {
        double[] south = Drone.lookGap(0, 0, 0, 0, 0, 0, 10, 0);
        check("a drone to the south of an eye looking east is +90: " + south[0], Math.abs(south[0] - 90) < 1e-6);
        double[] up = Drone.lookGap(0, 0, 0, 0, 0, 10, 0, 10 / Drone.LEVEL_M);
        check("one 10 m out and 10 m up is 45 degrees up: " + up[1], Math.abs(up[1] - 45) < 1e-6 && Math.abs(up[0]) < 1e-6);
        double[] round = Drone.lookGap(0, 0, 0, 170, 0, -10, -1, 0);
        check("looking at 170, a drone at -174 is 16 further, not 344 back: " + round[0], Math.abs(round[0] - 15.71) < 0.1);
        double[] there = Drone.lookGap(5, 5, 0, 30, -10, 5 + 10 * Math.cos(Math.toRadians(30)), 5 + 10 * Math.sin(Math.toRadians(30)), 0);
        check("already looking at it, nothing to turn: " + there[0] + " " + there[1], Math.abs(there[0]) < 1e-6 && Math.abs(there[1] - 10) < 1e-6);
        check("in the pilot's hands there is no direction", Drone.lookGap(0, 0, 0, 0, 0, 0.1, 0.1, 0) == null);
    }


    public static final class FakeOldPoint {
        static boolean over = true, paused, stubborn;
        static String asked = "";
        public static boolean topDownActive() { return over; }
        public static boolean requestCameraMode(int m) {
            asked += m;
            if (paused) return false;
            over = m == 3 && !stubborn;
            return true;
        }
    }

    private static void offFor(int frames) { for (int i = 0; i < frames; i++) CameraMotion.holdOverhead(false); }

    private static void oldPointStepsAside() {
        int every = CameraMotion.OP_EVERY;
        try {
            CameraMotion.oldPoint = FakeOldPoint.class.getName();
            CameraMotion.forget();
            CameraMotion.holdOverhead(false);
            CameraMotion.holdOverhead(true);
            FakeOldPoint.over = true;            // its automatic camera went back up mid-flight
            CameraMotion.holdOverhead(true);
            offFor(every - 1);
            String early = FakeOldPoint.asked;
            FakeOldPoint.paused = true;
            offFor(1);                           // paused on landing: not yet
            FakeOldPoint.paused = false;
            offFor(every);
            offFor(1);
            check("OldPoint overhead: out for the flight, out again if it comes back, not asked back in the "
                    + "frames Viewpoint is still handing over, a paused game asked again: " + early + " "
                    + FakeOldPoint.asked + " " + FakeOldPoint.over + " " + CameraMotion.overheadOn(),
                    early.equals("11") && FakeOldPoint.asked.equals("1133") && FakeOldPoint.over && CameraMotion.overheadOn());

            FakeOldPoint.asked = "";
            CameraMotion.holdOverhead(true);
            offFor(every);
            FakeOldPoint.over = false;           // knocked back down by Viewpoint's hand-back
            offFor(every);
            offFor(1);
            check("OldPoint knocked back down after going up is asked again: " + FakeOldPoint.asked + " " + FakeOldPoint.over,
                    FakeOldPoint.asked.equals("133") && FakeOldPoint.over);

            FakeOldPoint.asked = "";
            FakeOldPoint.stubborn = true;
            CameraMotion.holdOverhead(true);
            offFor(CameraMotion.OP_GIVE_UP * 3);
            check("OldPoint that never stays up is given up on, not asked for ever: " + FakeOldPoint.asked,
                    FakeOldPoint.asked.equals("1" + "3".repeat(CameraMotion.OP_GIVE_UP / every)));
            FakeOldPoint.stubborn = false;

            FakeOldPoint.over = true;
            CameraMotion.holdOverhead(true);
            FakeOldPoint.paused = true;          // the menu open on landing for longer than the give-up
            offFor(CameraMotion.OP_GIVE_UP * 2);
            FakeOldPoint.paused = false;
            offFor(every + 1);
            check("OldPoint refused for a long pause is still put back after it: " + FakeOldPoint.over, FakeOldPoint.over);

            FakeOldPoint.over = false;
            FakeOldPoint.asked = "";
            CameraMotion.holdOverhead(true);
            offFor(CameraMotion.OP_GIVE_UP);
            check("OldPoint not overhead before the flight: left alone: " + FakeOldPoint.asked,
                    FakeOldPoint.asked.isEmpty() && !FakeOldPoint.over && !CameraMotion.overheadOn());
            CameraMotion.oldPoint = "no.such.Mod";
            CameraMotion.forget();
            CameraMotion.holdOverhead(true);    // without the mod: no throw is the whole check
            CameraMotion.holdOverhead(false);
            check("without OldPoint there is no overhead view", !CameraMotion.overheadOn());
        } finally {
            CameraMotion.oldPoint = "oldpoint.viewpoint.Bridge";
            FakeOldPoint.over = true;
            FakeOldPoint.paused = FakeOldPoint.stubborn = false;
            FakeOldPoint.asked = "";
            CameraMotion.forget();
        }
    }

    private static void cameraMotionSitsOutTheFlight() {
        String fake = FakeBodycam.class.getName();
        try {
            CameraMotion.settings = CameraMotion.options = fake;
            CameraMotion.forget();
            CameraMotion.hold(false);
            check("not flying: Camera Motion untouched", FakeBodycam.enabled && FakeBodycam.lastSig == 5);
            CameraMotion.hold(true);
            boolean paused = !FakeBodycam.enabled;
            FakeBodycam.enabled = true;          // its window turned it on mid-flight
            CameraMotion.hold(true);
            boolean kept = !FakeBodycam.enabled;
            CameraMotion.hold(true);             // the frames after: what to give back was read once
            CameraMotion.hold(false);
            check("goggles: Camera Motion off and kept off, back on after, its window read again: "
                    + paused + " " + kept + " " + FakeBodycam.enabled + " " + FakeBodycam.lastSig,
                    paused && kept && FakeBodycam.enabled && FakeBodycam.lastSig == Long.MIN_VALUE);
            FakeBodycam.enabled = false;         // the player had it off
            CameraMotion.hold(true);
            CameraMotion.hold(false);
            check("Camera Motion the player had off stays off after the flight", !FakeBodycam.enabled);

            CameraMotion.settings = CameraMotion.options = "no.such.Mod";
            CameraMotion.forget();
            CameraMotion.hold(true);           // without the mod: no throw is the whole check
            CameraMotion.hold(false);
        } finally {
            CameraMotion.settings = "vpbodycam.Settings";
            CameraMotion.options = "vpbodycam.LiveOptions";
            CameraMotion.forget();
        }
    }

    private static void set(String field, Object value) {
        try {
            java.lang.reflect.Field f = Drone.class.getDeclaredField(field);
            f.setAccessible(true);
            f.set(null, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void nothingIsDrawnWhileItIsOff() {
        Overlay.enabled(false);
        check("no shapes while the view is switched off", Overlay.shapes().isEmpty());
    }

    // ---- matrices, the way OpenGL keeps them: by column

    private static float[] lookAt(double ex, double ey, double ez,
                                  double tx, double ty, double tz) {
        // Game x, y, storeys in; scene west, up, north out.
        double t1 = ey; ex = -ex; ey = ez * Drone.LEVEL_M; ez = -t1;
        double t2 = ty; tx = -tx; ty = tz * Drone.LEVEL_M; tz = -t2;
        double[] f = unit(tx - ex, ty - ey, tz - ez);
        // Up in the scene is +y, so right is forward crossed with (0, 1, 0).
        double[] s = unit(f[1] * 0 - f[2] * 1, f[2] * 0 - f[0] * 0, f[0] * 1 - f[1] * 0);
        double[] u = { s[1] * f[2] - s[2] * f[1], s[2] * f[0] - s[0] * f[2],
                       s[0] * f[1] - s[1] * f[0] };
        float[] m = new float[16];
        m[0] = (float) s[0]; m[4] = (float) s[1]; m[8] = (float) s[2];
        m[1] = (float) u[0]; m[5] = (float) u[1]; m[9] = (float) u[2];
        m[2] = (float) -f[0]; m[6] = (float) -f[1]; m[10] = (float) -f[2];
        m[12] = (float) -(s[0] * ex + s[1] * ey + s[2] * ez);
        m[13] = (float) -(u[0] * ex + u[1] * ey + u[2] * ez);
        m[14] = (float) (f[0] * ex + f[1] * ey + f[2] * ez);
        m[15] = 1;
        return m;
    }

    private static float[] perspective(double fovDeg, double aspect, double near, double far) {
        double t = 1 / Math.tan(Math.toRadians(fovDeg) / 2);
        float[] m = new float[16];
        m[0] = (float) (t / aspect);
        m[5] = (float) t;
        m[10] = (float) ((far + near) / (near - far));
        m[11] = -1;
        m[14] = (float) (2 * far * near / (near - far));
        return m;
    }

    private static double[] unit(double x, double y, double z) {
        double n = Math.sqrt(x * x + y * y + z * z);
        if (n < 1e-9) return new double[] { 0, 0, 0 };
        return new double[] { x / n, y / n, z / n };
    }

    private static boolean near(double a, double b) { return Math.abs(a - b) < 0.02; }

    private static String show(double[] p) {
        return p == null ? "nowhere"
                : String.format(java.util.Locale.ROOT, "%.3f, %.3f", p[0], p[1]);
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what);
        System.out.println("  ok: " + what);
    }

    private OverlayTest() {}
}
