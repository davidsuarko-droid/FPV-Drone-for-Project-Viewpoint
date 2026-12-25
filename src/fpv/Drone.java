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

import java.util.OptionalDouble;

import viewpoint.api.AddonContext;
import viewpoint.api.Registration;
import viewpoint.api.camera.CameraClaim;
import viewpoint.api.camera.ViewControl;
import viewpoint.api.view.ViewMode;
import viewpoint.api.view.ViewState;

/**
 * The drone in the world: it owns the physics, the transmitter and the camera claim.
 *
 * Coordinates. The game counts x east, y south and z in floors; Viewpoint takes a camera pose in
 * exactly those units (angles in degrees) and renders a floor as 2.4494896 m. The flight model
 * works in metres on a right handed frame (east, north, up), so Y is the game's -y and the
 * altitude is divided by the floor height on the way out.
 *
 * Threads, and why nothing here imports the game. Viewpoint calls onFrame on its render thread,
 * which is where the physics, the transmitter and the camera pose live. Everything that belongs to
 * the game thread - where the pilot is standing, the weather, whether the square ahead is solid,
 * saving a file - is pushed in from Lua, which runs there. That also keeps this jar compiling
 * against nothing but Viewpoint and ZombieBuddy.
 */
public final class Drone {
    /** Metres per floor in Viewpoint's renderer (viewpoint.input.Camera: place.z * 2.4494896). */
    public static final double LEVEL_M = 2.4494895935058594;

    public static final Quad quad = new Quad();
    public static final Radio radio = new Radio();

    private static AddonContext ctx;
    private static Registration frames;
    private static CameraClaim claim;
    private static ViewControl viewLock;

    private static volatile boolean flying;
    private static volatile boolean crashed;
    private static long lastNs;

    /** This frame's step, for the few places that need a rate rather than a jump. */
    private static double frameDt = 1 / 60.0;

    /** Where the floor was last frame, to tell a surface arriving from a drone descending. */
    private static double lastFloorM = -9999;
    private static double altBeforeM = 9999;    // where the drone was last frame, over the world
    private static double flightSeconds;
    /**
     * What the drone has worn since it was last asked, in points of the item's condition (of 100):
     * a little a minute with the motors running, more for each crash (30.11.2026: gently).
     * Lua takes it off the item when it lands, less for a pilot good at Maintenance.
     */
    private static double wear;
    static final double WEAR_A_MINUTE = 0.3;

    /** What a blow at this many m/s takes off: 4 at a jog, 23 at 72 km/h, 48 at 108 (23.12.2026). */
    static double blow(double mps) { return 3 + 0.05 * mps * mps; }

    private static double signal = 1;
    private static double distance;
    /**
     * Where the pilot is in the picture: degrees clockwise from straight up, 0 = dead ahead.
     *
     * A heading arrow is what a real OSD draws, and a heading arrow was wrong here. It answers
     * "which way would I turn", and it was being read as "which way do I look" - so banked into
     * a turn it pointed to one side of the player, and fifty metres up, with the player almost
     * underneath, it still pointed straight ahead. Both are one mistake: a bearing worked out
     * flat, in two dimensions, drawn over a picture that is aimed somewhere in three.
     *
     * So the line to the pilot is projected onto the screen itself, with the camera's own right
     * and up. Dead ahead is up, behind is down, underneath is down - which is both the truth and
     * what the arrow was already being read as.
     */
    private static double homeDeg;

    /** Where the wind blows, as degrees clockwise from straight up on the pilot's screen. */
    private static double windDeg;
    /** Side to side across the screen, as the eye meets it: the way cameras are sold. */
    private static double fov = 120;
    private static double fisheye = 0.1;
    private static double rangeM = 400;

    /**
     * What one wall between the antennas leaves of the signal.
     *
     * A quarter gone a wall was too harsh, and it got harsher when the walls started being
     * counted properly: the line is now walked square by square instead of sampled every two
     * metres, so a house that used to come out as one wall comes out as three. Flying inside a
     * building is the thing a small quad is for - scouting a floor, finding what is in a room -
     * and it stopped being possible at all.
     *
     * It is a setting because it is the obvious thing for a better aerial to improve, and the
     * drones are going to be built from parts.
     */
    private static double wallLoss = 0.86;

    /**
     * And however many walls there are, this much of the picture survives them.
     *
     * Walls alone never take the link to nothing. A floor of a third means a building can make
     * the picture noisy, torn and unpleasant - which is what it should be - without making it
     * absent, and it keeps distance as the thing that actually ends a flight. Six walls deep
     * inside a warehouse you are flying on a bad picture, not on none.
     */
    private static final double WALLS_FLOOR = 0.34;
    private static boolean physicalCamera = true;
    /** How much of the analogue look to draw, from the settings page. */
    private static double film = 1.0;
    private static double wallsSeen = 0;
    private static double homeYaw = 0;
    // The square the airframe is pressing into, and how fast it arrived: Lua reads these and
    // decides whether a window there should give way. Java cannot ask the world itself.
    private static int hitX = Integer.MIN_VALUE, hitY = Integer.MIN_VALUE;
    private static double hitKph = 0;
    private static boolean frame43 = false;
    // A flight's own record of what happened to it, printed when it ends. Written because a
    // pilot reporting "it only does twenty" and a model that reaches a hundred and sixty cannot
    // both be right, and the difference between them is something the game is doing - a scrub
    // against geometry, a floor read in the wrong place - that no offline test can see.
    private static double topKph;
    private static int scrubs, groundings;

    /** On the ground this frame, so that a touch is counted when it begins and not per frame. */
    private static boolean onGround;
    private static boolean modeSwitchPicksCamera = false;
    private static boolean noCrash;
    // Half what it was: raised when the wind was held steady by a cheat, and with the weather
    // changing it blew even the big drone about at 5 m/s (27.11.2026).
    // A fifth: at the 0.4 it was, a 3 m/s breeze shoved the drone about (09.12.2026: "it
    // really speeds up somehow"). The slider in the settings still goes to all of it.
    private static double windScale = 0.2;
    private static boolean allow3D = false;
    // The view to come back to. Left null on purpose: naming an enum constant here would make
    // this class need Viewpoint's classes the moment it is touched, and the flight model's own
    // test runs without them.
    private static ViewMode modeBefore;
    private static int restoreFrames;
    private static double homeX, homeY, homeZ;        // launch point, game units
    private static volatile String status = "idle";

    // Pushed in from Lua on the game thread.
    private static volatile double pilotX, pilotY, pilotLevel, pilotYaw;
    private static volatile boolean pilotKnown;
    private static volatile boolean sheltered;
    private static double shelter = 1;
    private static double windSpeed, windTowards;
    private static boolean toggleWasOn;
    private static double flickAt = -1e9;
    private static boolean armBlocked;

    /**
     * Where the arm switch was last seen, or null when it has not been looked at this flight.
     *
     * The switch acts when it is flicked. It used to assert its position sixty times a second,
     * and with arming on the throttle in the mod as well the two fought each other: the quad
     * armed on the throttle, one frame later the switch - sitting in the off position, where it
     * had been the whole time - insisted on disarmed, and did it through the deliberate path,
     * which also blocks arming again until the stick moves. The black box caught it exactly:
     * "arm" at 0.97 seconds, "disarm switch or key, deliberate" at 1.00, over and over, eight
     * times in twenty seconds. The toggle switch next door has been edge triggered from the
     * start, which is why it never did this.
     */
    private static Boolean armSwitchWas;
    private static long lowSince;
    /**
     * Everything the game thread has told us about what is in the way, in one piece.
     *
     * It used to be seven separate volatile fields - the squares' origin and bits, the edges'
     * origin and bits and panes - written one after another by Lua on the game thread and read
     * by the flight model on Viewpoint's. Each field arrived safely; the set did not. A reader
     * landing between two of those writes gets this frame's bits against last frame's origin,
     * which is the same wall moved one square sideways: either a wall standing in open air or
     * a real one missed, for one frame, at random. One object published by one write cannot
     * come apart like that - a reader sees the whole of the old one or the whole of the new.
     *
     * squares: the 3x3 around the drone, bit (dy+1)*3+(dx+1) set when that one is filled.
     * edges:   the 4x4 from one square before, two bits each - north line then west line.
     * panes:   the same bits again, set where that edge is glass.
     */
    /**
     * Five squares across. A square carries its north and its west line, so the lines known
     * run from two squares west (north) of the drone's own to its far side plus one east
     * (south). Four across, starting one behind, was one line past the drone's square on every
     * side; this adds one line west and north and a ring of solid squares, and nothing east or
     * south. Not shown in flight to fix anything: floors and ceilings do not use it at all.
     *
     * Fifty edges no longer fit in an int, hence the long.
     */
    static final int BLOCK = 5;                 // squares across, odd so it centres
    static final int REACH = BLOCK / 2;         // squares of margin on every side
    static final int SQUARES = BLOCK * BLOCK;   // 25
    static final int EDGES = SQUARES * 2;       // 50: a north line and a west line each

    private record Obstacles(int squareX, int squareY, int squares,
                             int edgeX, int edgeY, long edges, long panes, double[][] boxes) { }

    private static final Obstacles NOTHING = new Obstacles(0, 0, 0, 0, 0, 0L, 0L, new double[0][]);
    private static volatile Obstacles around = NOTHING;

    /**
     * What Lua saw, before anything was decided about it.
     *
     * Lua reports and Java rules. The rules are in WorldRules, which knows nothing about the
     * game and can therefore be tested; Lua's job is to stand on the game thread and say what
     * is there. Keeping the facts rather than the verdict also means the verdict is remade
     * every frame against the height the drone is actually at, instead of against whatever
     * height it was at when the square was last looked at.
     *
     * squares: nine squares round the drone - what stands in each, and how tall it is.
     * edges:   thirty-two lines between squares - window, glass, frame, blocked, door, fence.
     */
    record Facts(int ix, int iy, int[] squares, double[] tops, int[] edges) { }

    // ---- what the debug overlay needs to draw what the model believes
    //
    // Read-only, and named for what they are rather than for the fields behind them: the overlay
    // works in the game's own units, which is what the facts are already in.

    static Facts seenFacts() { return seen; }

    /** The square the drone is over, in the game's coordinates. */
    static double droneSquareX() { return homeX + quad.pos[0]; }
    static double droneSquareY() { return homeY - quad.pos[1]; }

    /** The square the facts were gathered around - the same block the model flies by. */
    static double homeSquareX() { return Math.floor(droneSquareX()); }
    static double homeSquareY() { return Math.floor(droneSquareY()); }

    static double homeLevel() { return homeZ; }

    /** How far the drone is above its launch point, metres. */
    static double droneUpM() { return quad.pos[2]; }

    static double hitRadiusM() { return hitRadius; }

    // ---- the debug bench: swapping builds, a fresh pack, and undoing a crash
    //
    // All three are for testing and say so. A pilot comparing two airframes used to have to
    // edit the settings page, which rewrites the drone he flies and takes a flight to undo; and
    // half the things worth testing - what a weak build does on a stairwell, what a flat pack
    // does on the way home - take ten minutes of flying to reach by hand.

    /**
     * Build this airframe now, in the words of the settings page.
     *
     * The names, the units and the limits are Predict's, deliberately: a bench that builds
     * something the shop window cannot describe is a bench that tests a different drone. What
     * comes back is the list of knobs that had to be clamped, empty when none were.
     */
    public static String applySpec(String spec) {
        StringBuilder clamped = new StringBuilder();
        // How wide the airframe is belongs to the build as much as its thrust does, and it is
        // the one knob that was the same for every class on the bench - which quietly took away
        // the whole point of a Whoop. The 3D model settled the real number for a 5": the props
        // reach 0.174 m from the centre, because the motors sit 0.11 m out on a 220 mm diagonal
        // and a five inch blade is another 0.064 m. It lives in Drone rather than in Quad, so
        // Predict cannot set it and it is read here instead.
        Double safety = Predict.parse(spec).get("armNear");
        if (safety != null) {
            armNear = Math.max(0, Math.min(50, safety));
            Main.info("debug: charge goes live past " + armNear + " m from the pilot");
        }

        Double asked = Predict.parse(spec).get("hitRadius");
        if (asked != null) {
            double was = hitRadius;
            hitRadius = Math.max(0.02, Math.min(1.0, asked));
            if (hitRadius != asked) {
                if (clamped.length() > 0) clamped.append(' ');
                clamped.append("hitRadius");
            }
            if (hitRadius != was) Main.info("debug: airframe radius " + hitRadius + " m");
        }
        int wasCells = quad.cells;
        double wasCapacity = quad.capacityMah;
        Predict.applySpec(quad, Predict.parse(spec), clamped);
        quad.hoverVolts = quad.cells * 3.7;
        // A different number of cells, or a different capacity, is a different pack - you
        // unplugged one and plugged another in. The charge cannot carry over, and leaving it
        // made the bench lie in the worst direction: six cells with three cells' worth of volts
        // sags to (12.6/22.2)^2, a third of the thrust, so the strongest build on the bench flew
        // like the weakest and the numbers said six cells were worse than three. predict() gets
        // this right by resetting the pack after the spec; the bench builds on the live drone,
        // so it has to do the same here.
        if (quad.cells != wasCells || quad.capacityMah != wasCapacity) freshPack();
        Recorder.event(flightSeconds, "debug/build", spec);
        Main.info("debug: built " + spec);
        return clamped.toString();
    }

    /** The bench: a pack that never runs down. It still sags and it still warms up. */
    private static boolean endlessPack;
    static void endlessPack(boolean on) {
        if (on == endlessPack) return;
        endlessPack = on;
        Recorder.event(flightSeconds, "debug/pack", on ? "endless" : "ordinary again");
    }

    /** A new pack, as if just plugged in. The airframe, the weather and the wear stay. */
    public static void freshPack() {
        quad.mah = 0;
        quad.volts = quad.fullVolts();
        quad.packC = Double.NaN;
        Recorder.event(flightSeconds, "debug/pack", "fresh");
    }

    /**
     * A pack with this much left plugged in (28.11.2026: packs come off the drone, are charged
     * on their own and go back on). Resting, so at the voltage a pack that full rests at.
     */
    public static void packTo(double soc) {
        double s = Math.max(0, Math.min(1, soc));
        quad.mah = quad.capacityMah * (1 - s);
        quad.volts = quad.cells * Quad.restingCell(s);
        quad.packC = Double.NaN;
        Recorder.event(flightSeconds, "pack", String.format(java.util.Locale.ROOT, "plugged in at %.0f%%", s * 100));
    }

    /** What is left in the pack, 0..1, as the goggles would say it. */
    public static double packSoc() { return quad.soc(); }

    /** Undo a crash where it stands, so a test does not need a walk back. */
    public static void uncrash() {
        crashed = false;
        status = "uncrashed by hand";
        Recorder.event(flightSeconds, "debug/uncrash", "");
    }

    private static final Facts NOTHING_SEEN =
            new Facts(0, 0, new int[SQUARES], new double[SQUARES], new int[EDGES]);
    private static volatile Facts seen = NOTHING_SEEN;

    /**
     * Walls, as the game really keeps them: on the lines between squares, not filling them.
     *
     * This is the whole reason a drone could fly through a house. The game's "is this square
     * solid" is true for a square filled by something - a tree, a rock, a counter - and a wall
     * fills nothing: it stands on the edge between two squares, and both of them answer no. So
     * every wall in town was thin air to us, and the one obstacle that did get noticed - a
     * window - was noticed as its whole square, which is why a pane you were too slow for
     * stopped you a metre short of the glass.
     *
     * So: two bits per square, for the line along its north side and the line along its west
     * side, which between them name every edge in the grid exactly once. A 4x4 block of squares
     * starting one before the drone, which is 32 bits, which is an int.
     */
    private static volatile double prevGx, prevGy;
    private static volatile double ceilingM = 9999;   // the ceiling's own height, metres
    private static volatile double floorAtM = -9999;  // the storey's own floor, where there is one
    /**
     * What is left of the last jolt, one down to nothing: the picture shaken, nothing else.
     *
     * Breaking a window was the most violent thing the drone could do and the quietest to
     * watch - the pane vanished, the speed dropped, and the pilot could not tell that anything
     * had happened. This is a camera shake and only that: it is added to the pose handed to
     * Viewpoint, so the video jolts while the instruments drawn over it stay where they are,
     * which is exactly how it looks on a real feed. The flight model never sees it.
     */
    private static volatile double shake;

    private static boolean smashed;                   // went through a pane this frame

    /**
     * A pane flown through: the square it stands on, which side of it, and until when it is a
     * hole here although the world still has glass in it. Lua breaks it on its next tick; if it
     * never does, the pane is whole again.
     */
    private record Hole(int x, int y, int side, double until) { }
    private static final java.util.ArrayList<Hole> holes = new java.util.ArrayList<>();
    private static final java.util.ArrayDeque<String> smashedPanes = new java.util.ArrayDeque<>();
    private static double clock;                      // seconds, only ever forwards, for the holes

    private static boolean isHole(int x, int y, int side) {
        for (Hole h : holes) if (h.x == x && h.y == y && h.side == side) return true;
        return false;
    }

    /** Through the pane named in push: a hole from now on, and a job for Lua. */
    static void smash(double[] push, double level) {
        int x = (int) push[4], y = (int) push[5], side = (int) push[6];
        holes.add(new Hole(x, y, side, clock + 1.0));
        synchronized (smashedPanes) {
            smashedPanes.add(x + "," + y + "," + side + "," + (int) Math.floor(level));
            while (smashedPanes.size() > 16) smashedPanes.poll();
        }
    }

    /** "x,y,side,storey;" for every pane flown through since Lua last asked. */
    static String takeSmashed() {
        synchronized (smashedPanes) {
            if (smashedPanes.isEmpty()) return "";
            String all = String.join(";", smashedPanes) + ";";
            smashedPanes.clear();
            return all;
        }
    }

    /** Glass that has waited long enough for Lua is glass again. */
    static void forgetHoles(double dt) {
        clock += dt;
        holes.removeIf(h -> h.until < clock);
    }

    /**
     * How fast a drone has to arrive at a pane to take it with it, in km/h, measured into the
     * glass rather than over the ground: coming at a window along the wall is not the same as
     * coming at it square, and it is the square hit that breaks it.
     *
     * This is for the 650 g five inch. What a pane feels is the blow, mass times speed, so a
     * heavier drone takes it slower and a light one has to be faster: the 1.4 kg Lifter at about
     * 13 km/h, a 100 g Tinywhoop not under 180 - which is never, so a whoop bounces off glass
     * (27.11.2026).
     */
    public static final double SMASH_KPH = 28;
    private static final double SMASH_BLOW = 0.65 * SMASH_KPH / 3.6;   // kg m/s

    /** Whether a drone this heavy, arriving this fast into the pane (m/s), goes through it. */
    static boolean breaksGlass(double massKg, double intoMs) { return massKg * intoMs >= SMASH_BLOW; }
    /**
     * How wide the drone collides, from its centre, in metres. A tile is about one metre, so
     * this is in tiles as well.
     *
     * Narrower than the airframe on purpose, and the number stayed where it was when the 3D
     * model came in and measured the real thing at 0.174. The reasons are written out where the
     * classes are listed, in FPV_Debug.lua; the short of it is that this game's own scale reads
     * tighter than it claims, nobody ever sees this hull, and a forgiving one is what makes a
     * gap worth flying through.
     */
    private static double hitRadius = 0.15;

    // Keyboard flying, so it can be tested with no transmitter plugged in.
    /** From the keyboard: up, aside and ahead for the easy flight, and the yaw stick. */
    public static volatile double kbThrottle, kbRoll, kbPitch, kbYaw;

    /**
     * The mouse, sideways, as the yaw stick on the keys (28.11.2026: the mouse turned nothing).
     * Viewpoint takes the cursor in first person - hides it and reads it itself - so the old way,
     * "how far from the middle, then put it back", saw nothing. The cursor's own position is read
     * here instead, as Viewpoint reads it, and only the change since the last frame counts.
     */
    private static java.lang.reflect.Method cursorPos;
    private static long window;
    private static double mouseX = Double.NaN;
    /** Degrees of turn for a pixel of mouse, about what a shooter on a desk mouse feels like. */
    static final double MOUSE_DEG_PER_PX = 0.15;

    static double mouseDX() {
        try {
            if (cursorPos == null) {
                cursorPos = Class.forName("org.lwjgl.glfw.GLFW").getMethod("glfwGetCursorPos", long.class,
                        double[].class, double[].class);
                window = (long) Class.forName("org.lwjglx.opengl.Display").getMethod("getWindow").invoke(null);
            }
            double[] x = new double[1], y = new double[1];
            cursorPos.invoke(null, window, x, y);
            double d = Double.isNaN(mouseX) ? 0 : x[0] - mouseX;
            mouseX = x[0];
            return Math.abs(d) > 2000 ? 0 : d;   // the cursor put back somewhere is not a turn
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * Pixels this frame as a turn in degrees a second, straight to the quad and smoothed over a
     * twentieth of a second. It went in as a yaw stick, through the rates' expo and clipped at
     * a full stick, and small moves did nearly nothing while a little more jumped: the turn
     * came in steps (09.12.2026: "as if by exactly 15 degrees", it wants to be free).
     */
    private static double mouseDps;
    static double mouseTurn(double px, double dt) {
        if (dt <= 0) return mouseDps;
        double want = Math.max(-1500, Math.min(1500, px * MOUSE_DEG_PER_PX / dt));
        mouseDps += (want - mouseDps) * Math.min(1, dt / 0.05);
        return mouseDps;
    }
    private static final Assist easy = new Assist();

    /** Flying from the keyboard, so the keys are not the character's. See fpvaddon.Hands. */
    public static boolean handsBusy() { return flying && keyboard; }
    public static volatile boolean keyboard;

    /** Every key in settings.properties; each one gets a change notice. */
    private static final String[] SETTING_KEYS = {
        "mass", "twr", "drag", "lensFov", "fisheye", "camAngle", "physicalCamera", "film", "frame43", "record",
        "rateRoll", "ratePitch", "rateYaw", "centreSens", "expo", "maxLean", "mirrorRoll",
        "cells", "packMah", "packR", "maxAmps", "range", "wallLoss", "hitRadius",
        "joystick", "chRoll", "chPitch", "chThrottle", "chYaw", "chArm", "chMode",
        "modeSwitchCamera", "unbreakable", "allow3D", "windScale", "deadband", "armButton", "modeButton", "chToggle", "toggleButton", "chDrop", "dropButton", "chPayload", "payloadButton", "invRoll", "invPitch", "invThrottle", "invYaw",
    };

    private Drone() {}

    // ---- addon lifecycle

    public static void attach(Object contextObject) {
        ctx = (AddonContext) contextObject;
        readSettings();
        loadPick();
        // Every key needs its own notice: subscribing to one of them means the rest only take
        // effect after a restart, which is how the reverse switches looked broken.
        for (String key : SETTING_KEYS) {
            try {
                ctx.settings().onChange(key, Drone::readSettings);
            } catch (Throwable t) {
                Main.warn("settings: no change notice for " + key + " (" + t + ")");
            }
        }
        frames = ctx.view().listen(Drone::onFrame);
        // The debug view draws nothing until the pilot asks for it, but the frame it needs - the
        // renderer's own matrices - only comes through a draw listener, so the listener goes on
        // now and costs nothing while the view is off.
        Overlay.attach(ctx);
        Airframe.attach(ctx);
        Blast.attach(ctx);
        Main.info("drone addon attached");
    }

    public static void detach() {
        land();
        GamePad.forget();
        if (frames != null) { frames.close(); frames = null; }
        Overlay.detach();
        Airframe.detach();
        Blast.detach();
        if (viewLock != null) { viewLock.close(); viewLock = null; }
        restoreFrames = 0;
        ctx = null;
    }

    private static void readSettings() {
        if (ctx == null) return;
        try {
            viewpoint.api.AddonSettings s = ctx.settings();
            quad.twr = clamp(s.number("twr"), 1.5, 12, quad.twr);
            quad.mass = clamp(s.number("mass"), 0.02, 5, quad.mass);
            quad.dragScale = clamp(s.number("drag"), 0.3, 2.5, quad.dragScale);
            // Rates live in their own profiles now (Rates, F10). What the settings page used to
            // hold seeds the first profile, once, so nobody's tuned rates are lost on the way.
            Rates.seed(s.number("centreSens"), s.number("rateRoll"), s.number("ratePitch"),
                    s.number("rateYaw"), s.number("expo"));
            quad.rates = Rates.active();
            quad.maxLean = clamp(s.number("maxLean"), 5, 80, quad.maxLean);
            quad.capacityMah = clamp(s.number("packMah"), 200, 10000, quad.capacityMah);
            quad.cells = (int) clamp(s.number("cells"), 1, 8, quad.cells);
            quad.maxAmps = clamp(s.number("maxAmps"), 10, 250, quad.maxAmps);
            // Milliohms on the page, ohms in the model: nobody writes 0.014 on a battery.
            quad.resistance = clamp(s.number("packR"), 4, 150, quad.resistance * 1000) / 1000.0;
            quad.hoverVolts = quad.cells * 3.7;
            quad.mirrorRoll = s.toggle("mirrorRoll");
            fov = clamp(s.number("lensFov"), 60, 155, fov);
            fisheye = clamp(s.number("fisheye"), 0, 1, fisheye);
            double tilt = s.number("camAngle");
            if (Double.isFinite(tilt) && tilt >= 0 && tilt <= 60) quad.camAngle = tilt;
            rangeM = clamp(s.number("range"), 50, 2000, rangeM);
            wallLoss = clamp(s.number("wallLoss"), 0.4, 0.99, wallLoss);
            hitRadius = clamp(s.number("hitRadius"), 0.02, 1.0, hitRadius);
            physicalCamera = s.toggle("physicalCamera");
            film = clamp(s.number("film"), 0, 1, film);
            Recorder.enabled(s.toggle("record"));
            frame43 = s.toggle("frame43");
            modeSwitchPicksCamera = s.toggle("modeSwitchCamera");
            noCrash = s.toggle("unbreakable");
            allow3D = s.toggle("allow3D");
            // Through the same clamp as every other number: a key that is missing reads as 0,
            // and a dead band of zero turns a stick resting a percent off centre into a standing
            // roll command - which is exactly the "it leans away by itself" we chased.
            windScale = clamp(s.number("windScale"), 0.01, 1, windScale);
            radio.deadband = clamp(s.number("deadband"), 0.005, 0.2, radio.deadband);
            // Channels and switches come from the calibration file; a setting left at 0 means
            // "as calibrated", so changing something else here cannot wipe the wizard's work.
            radio.chRoll = pageChannel(s.number("chRoll"), radio.chRoll);
            radio.chPitch = pageChannel(s.number("chPitch"), radio.chPitch);
            radio.chThrottle = pageChannel(s.number("chThrottle"), radio.chThrottle);
            radio.chYaw = pageChannel(s.number("chYaw"), radio.chYaw);
            radio.chArm = pageChannel(s.number("chArm"), radio.chArm);
            radio.chDrop = pageChannel(s.number("chDrop"), radio.chDrop);
            radio.chPayload = pageChannel(s.number("chPayload"), radio.chPayload);
            radio.chMode = pageChannel(s.number("chMode"), radio.chMode);
            radio.chToggle = pageChannel(s.number("chToggle"), radio.chToggle);
            int toggleBtn = button(s.number("toggleButton"));
            radio.toggleButton = toggleBtn > 0 ? toggleBtn : radio.fileToggleButton;
            int forced = (int) Math.round(s.number("joystick"));
            radio.forceJid = (forced >= 1 && forced <= 16) ? forced - 1 : -1;
            // 0 on the page means "as calibrated", so fall back to the file's own value rather
            // than keeping whatever was there - otherwise a button number can never be cleared.
            int armBtn = button(s.number("armButton"));
            radio.armButton = armBtn > 0 ? armBtn : radio.fileArmButton;
            int dropBtn = button(s.number("dropButton"));
            radio.dropButton = dropBtn > 0 ? dropBtn : radio.fileDropButton;
            int loadBtn = button(s.number("payloadButton"));
            radio.payloadButton = loadBtn > 0 ? loadBtn : radio.filePayloadButton;
            int modeBtn = button(s.number("modeButton"));
            radio.modeButton = modeBtn > 0 ? modeBtn : radio.fileModeButton;
            // The reverse switches sit on top of whatever the calibration found, so a stick can
            // be turned round without redoing it, and a fresh calibration does not undo them.
            java.util.Arrays.fill(radio.flip, false);
            setFlip(radio.chRoll, s.toggle("invRoll"));
            setFlip(radio.chPitch, s.toggle("invPitch"));
            setFlip(radio.chThrottle, s.toggle("invThrottle"));
            setFlip(radio.chYaw, s.toggle("invYaw"));
        } catch (Throwable t) {
            Main.warn("settings: using defaults (" + t + ")");
        }
    }

    /**
     * A reverse switch, by channel number. The channel can be -1 - a hand edited calibration
     * file, a function left unbound - and an index of -1 threw halfway down readSettings, so
     * everything below that line quietly stopped being applied and the log said "using
     * defaults" with no hint of which line.
     */
    private static void setFlip(int channel, boolean on) {
        if (channel >= 0 && channel < Radio.CHANNELS) radio.flip[channel] = on;
    }

    /** 0 (or anything out of range) means "not a button, use the channel". */
    private static int button(double oneBased) {
        int b = (int) Math.round(oneBased);
        return (b < 1 || b > Radio.BUTTONS) ? 0 : b;
    }

    /** 1..16 picks that channel; anything else (0 = the default) keeps what calibration found. */
    /** The page's channel, unless F10 or its file has set them: then they stay as set there. */
    static int pageChannel(double oneBased, int current) {
        return radio.fromFile ? current : channel(oneBased, current);
    }

    private static int channel(double oneBased, int current) {
        int ch = (int) Math.round(oneBased);
        return (ch >= 1 && ch <= Radio.CHANNELS) ? ch - 1 : current;
    }

    private static double clamp(double v, double lo, double hi, double fallback) {
        if (!Double.isFinite(v)) return fallback;
        // A key that is not there reads as zero, and for most of these zero is not a number
        // anyone could mean: a quad with no mass, a radio with no range. But for a few it is
        // exactly what the pilot wants - film 0 turns the filter off, wind 0 turns the wind off
        // - and those are precisely the ones whose own range starts at zero. So let the range
        // say which is which, instead of refusing zero everywhere and quietly ignoring the
        // pilot when they ask for none of something.
        if (v == 0 && lo > 0) return fallback;
        return Math.max(lo, Math.min(hi, v));
    }

    // ---- what Lua pushes in from the game thread

    public static void pilot(double x, double y, double level, double yawDeg) {
        pilotX = x; pilotY = y; pilotLevel = level; pilotYaw = yawDeg;
        pilotKnown = true;
        luaSeen = System.nanoTime();
    }

    /** Arrow keys in flight: the camera tilt on the frame and how wide the lens is. */
    public static void tweakCamera(double dTilt, double dFov) {
        quad.camAngle = Math.max(0, Math.min(60, quad.camAngle + dTilt));
        fov = Math.max(60, Math.min(155, fov + dFov));
    }

    public static double cameraTilt() { return quad.camAngle; }

    public static double cameraFov() { return fov; }
    static double fisheye() { return fisheye; }

    /**
     * Air temperature in Celsius and how hard it is raining, 0 to 1, from the game's weather.
     *
     * The pack cares about the first and the airframe about the second, far more than the pilot
     * cares about either.
     */
    /**
     * How strongly to draw the analogue filter, 0 when the goggles are off.
     *
     * Read every frame by the picture pass, so it has to be cheap and it has to be instant:
     * putting the goggles on is a boolean here, never a shader being built.
     */
    /**
     * How many solid squares the line from pilot to drone passes through, pushed in by Lua.
     * Eased, because a line that clips a corner for one frame should not make the picture jump.
     */
    public static void linkPath(int walls) {
        // Eased against the clock like everything else. These last two were still a fraction
        // of the gap per call, which makes the time constant whatever the frame rate is: the
        // penalty for a wall arrived five times faster on a quick machine than a slow one.
        wallsSeen += (Math.max(0, walls) - wallsSeen) * easing(EASE_WALLS, 0.9);
    }

    public static double filmStrength() { return flying ? film : 0; }

    /** Black bars down the sides, the way a 4:3 camera looks in wide goggles. */
    public static boolean framed43() { return frame43; }

    /** How hard the motors are worked, 0..1: their noise gets into the video (Fisheye). */
    public static double motorLoad() {
        return flying && quad.armed ? Math.max(0, Math.min(1, Math.abs(quad.throttle))) : 0;
    }

    /** How good the video link is right now, 1 clean and 0 nothing but noise. */
    public static double linkQuality() { return Math.max(0, Math.min(1, signal)); }

    /**
     * What is hanging under the drone: 0 nothing, 1 a charge, 2 the release off its safety.
     *
     * Two is NOT "the fuse is live", which is what this said first and what we both assumed.
     * A charge on a real dropping aircraft is not armed by a switch in flight - it is armed by
     * the drop itself, mechanically: the wire or the pin stays on the airframe and the charge
     * leaves already live. That is how aerial bombs have worked for a century, and the reason is
     * the obvious one - a live charge that hangs under the frame and comes back down with it is
     * dangerous to its own side first. The switch exists all the same, but it guards the
     * RELEASE: a safety on the catch, so that a knocked stick cannot drop the load. So two means
     * "the next flick will let it go", and that is also the honest danger in flight.
     *
     * There is no charge to hang yet - the item, the recipes and the channel are all still
     * ahead. What exists is this state and the word the goggles put over the flight mode,
     * because the pilot asked for that word first and he is right to. Until the item lands, the
     * state is moved by hand from the goggles, which is also how it will be tested after.
     */
    private static int payload;

    /**
     * How long after taking control a charge refuses to go live, seconds.
     *
     * The pilot asked for this and named the reason exactly: at the moment control is taken the
     * game can hitch, the connection can stall, something of ours can misfire - and if the
     * charge is live in that second, the player blows himself up for a fault that is not his.
     * Two seconds covers the hitch. It was ten, and then the switch was a switch that did nothing
     * for ten seconds: the maintainer took it for lag. And two still read as lag, so now none: the charge
     * hangs safe until the pilot himself flips it, and that is the protection (18.12.2026).
     */
    public static final double ARM_DELAY = 0;

    /**
     * And how close to the pilot a charge refuses to go live, metres. Part of the build.
     *
     * Both rules are needed, and they catch different faults. Time covers the moment of taking
     * control, where a hitch can kill a drone that did nothing wrong. Distance covers the rest
     * of the flight, and it matters more once the drone lives in the world rather than appearing
     * at the pilot's feet: you can walk up to a parked drone, connect to it, and be standing
     * right beside a live charge. Neither rule covers the other's case.
     *
     * Deliberately SMALL by default, and this is the pilot's decision rather than a safety
     * default gone soft. Three metres takes away the faults that are ours - a hitch, a stall, a
     * bug - and leaves the ones that are his: flying back at himself, forgetting what is hanging
     * underneath, misjudging a wall. He should be able to blow himself up. He should not be able
     * to blame us for it.
     *
     * It grows with the build, because that is what better gear really buys: a taped charge on a
     * first drone has nothing but tape, while a proper release has its own safeties. Three metres
     * taped, five with a switch, ten on a rig with claws - set from the build spec as armNear.
     */
    public static double armNear = 1;   // one tile (18.12.2026)

    /** How long until a charge may be made live, seconds; 0 when the wait is over. */
    public static double armWait() {
        return Math.max(0, ARM_DELAY - flightSeconds);
    }

    /** How much further from the pilot a charge has to be before it may go live, metres. */
    public static double armNear() {
        return Math.max(0, armNear - distance);
    }

    /**
     * The pilot's own switch, with the two safeties applied. Lua calls this one.
     *
     * The state setter below stays plain on purpose: land() and crash() set it directly and
     * should, and a guard in there made the state untestable - in a unit test there is no frame,
     * so the flight clock and the distance to the pilot are both zero and nothing could ever go
     * live. The rule is about a pilot pressing a switch, so it lives on the path a pilot uses.
     */
    public static String payloadFromPilot(int state) {
        if (state >= 2) {
            if (armWait() > 0) {
                status = "the charge stays safe for " + (int) Math.ceil(armWait()) + " s";
                return status;
            }
            if (armNear() > 0) {
                status = "too close to the pilot: " + (int) Math.ceil(armNear()) + " m further";
                return status;
            }
        }
        payload(state);
        return "";
    }

    public static void payload(int state) {
        int want = Math.max(0, Math.min(2, state));
        // Only on a change. Today this arrives from a key press, so one call is one event; the
        // moment it arrives from a switch on the transmitter it will arrive every frame, and a
        // black box that writes a row per frame is the one thing the brief forbids outright.
        // Cheaper to make that impossible here than to remember it at the call site.
        if (want == payload) return;
        // A match cannot be taken back.
        if (want == 1 && payload == 2 && charge.lit()) { status = "it is lit"; return; }
        payload = want;
        if (want == 0) charge.clear();
        else if (charge.kind == 0) charge.hang(chosen);
        if (want == 2) charge.live();
        if (want == 2 && charge.flat()) status = "its battery is flat";
        if (want == 1) charge.safe();
        Recorder.event(flightSeconds, "payload", payload + " " + charge.what().name());
    }

    /** What is on the drone, and what has left it. Payload says what each of them is. */
    static final Payload charge = new Payload(), loose = new Payload();
    /** What F6 and the bench hang, until the pilot has a bag to choose from. */
    private static int chosen = 1;
    private static boolean lying;                 // the loose one has landed and has not gone off

    static int loadKind() { return payload > 0 ? charge.kind : 0; }

    static void choose(int kind) { if (kind > 0 && kind < Payload.KINDS.length) chosen = kind; }

    /** Where the one aboard is: the drone, or where the drone lies. East, north, metres up. */
    private static double[] aboard() {
        if (flying) return new double[] { droneSquareX(), droneSquareY(), droneAltM() };
        return new double[] { parkedX, parkedY, parkedLevel * LEVEL_M + parkedUpM };
    }

    /** The clocks, every frame there is, goggles on or off. */
    private static void chargeStep(double dt) {
        quad.loadKg = payload > 0 ? charge.kg() : 0;
        if (payload > 0) {
            int what = charge.step(dt);
            double[] at = aboard();
            if (what == Payload.RING) boom(at[0], at[1], at[2], charge.kind, "rings aboard");
            if (what == Payload.GOES_OFF) goesOffAboard("its time was up");
        }
        if (loose.kind != 0) {
            int what = loose.step(dt);
            if (what == Payload.RING) boom(homeX + fallE, homeY - fallN, fallAlt, loose.kind, "rings");
            if (what == Payload.GOES_OFF) {
                boom(homeX + fallE, homeY - fallN, fallAlt, loose.kind, "its time was up");
                falling = lying = false;
                loose.clear();
            }
            if (loose.what().how() == Payload.ALARM && loose.fuse < 0 && loose.ringing <= 0) loose.clear();
        }
    }

    private static void goesOffAboard(String why) {
        double[] at = aboard();
        int kind = charge.kind;
        if (charge.what().wrecks()) {
            if (flying) { blowUp(why); return; }
            parked = false;                       // it lay there with it on
        }
        payload = 0;
        charge.clear();
        boom(at[0], at[1], at[2], kind, why);
    }

    public static int payload() { return payload; }

    // ---- the Drop: where it will land, where it did, and how far that was from the Target
    //
    // Three states live here. A Target, which the pilot puts under the mark and which stays
    // where he put it; a Payload on its way down, which is stepped by the frame; and the last
    // impact, kept for a few seconds so he can see where it went and how far that was.

    private static boolean hasTarget;
    private static double targetE, targetN, targetAlt;

    private static boolean falling;
    private static double fallE, fallN, fallAlt, fallVE, fallVN, fallVUp;

    private static double impactE, impactN, impactAlt;
    private static double impactAge = 999;          // seconds since it landed
    private static double missM = -1;

    /** The floor the Payload will land on, in metres over the world's zero, or NaN if unknown. */
    private static double groundAlt() {
        if (lastFloorM < -9000) return Double.NaN;
        return lastFloorM;
    }

    private static double droneAltM() { return homeZ * LEVEL_M + quad.pos[2]; }

    /**
     * Where a Payload let go right now would land: {east, north, altM, seconds}, or null.
     *
     * The floor is taken as the one under the drone, which is the honest limitation of this:
     * flown off the edge of a roof the mark will sit on the roof's height until the drone is
     * past it. Saying so is better than pretending - the pilot can see the mark jump when the
     * floor underneath changes, and that jump is information too.
     */
    static double[] aimPoint() {
        double ground = groundAlt();
        if (Double.isNaN(ground)) return null;
        return Drop.impact(quad.pos[0], quad.pos[1], droneAltM(),
                quad.vel[0], quad.vel[1], quad.vel[2], ground);
    }

    /** Let the Payload go. It keeps the drone's speed, which is the whole art of dropping. */
    /**
     * Let the charge go.
     *
     * Only with the safety off, which is the interlock the whole arrangement rests on: the
     * release can be knocked, brushed or bounced and nothing happens, because the thing that
     * decides is the latch the pilot has been holding deliberately since before he flew over
     * his own roof. Two decisions, and the second one is not a reflex.
     */
    public static void drop() {
        if (!flying || payload < 2) {
            if (flying && payload == 1) status = "the charge is still on its safety";
            return;
        }
        loose.take(charge);
        lying = false;
        fallE = quad.pos[0];
        fallN = quad.pos[1];
        fallAlt = droneAltM();
        fallVE = quad.vel[0];
        fallVN = quad.vel[1];
        fallVUp = quad.vel[2];
        falling = true;
        impactAge = 999;
        missM = -1;
        payload = 0;
        Recorder.event(flightSeconds, "drop", String.format(java.util.Locale.ROOT,
                "from %.1f m at %.1f km/h", fallAlt - (Double.isNaN(groundAlt()) ? fallAlt
                        : groundAlt()), quad.groundSpeed() * 3.6));
    }

    /** Put the Target where the mark is now, or take it away if it is already there. */
    public static void target() {
        if (hasTarget) {
            hasTarget = false;
            Recorder.event(flightSeconds, "target", "cleared");
            return;
        }
        double[] aim = aimPoint();
        if (aim == null) return;
        targetE = aim[0];
        targetN = aim[1];
        targetAlt = aim[2];
        hasTarget = true;
        missM = -1;
        Recorder.event(flightSeconds, "target", "set");
    }

    /** One frame of whatever is in the air that is not the drone. */
    private static void fallStep(double dt) {
        if (impactAge < 999) impactAge += dt;
        chargeStep(dt);
        if (!falling) return;
        double ground = groundAlt();
        if (Double.isNaN(ground)) ground = fallAlt - 200;    // nothing known: let it go on falling
        double[] hit = Drop.impact(fallE, fallN, fallAlt, fallVE, fallVN, fallVUp, ground);
        // Stepped by walking the same integrator a frame at a time, so the fall on screen and
        // the point the mark promised come from one piece of arithmetic.
        double step = Math.min(0.1, dt);
        double speed = Math.sqrt(fallVE * fallVE + fallVN * fallVN + fallVUp * fallVUp);
        double hold = Drop.DRAG * speed;
        fallVE -= fallVE * hold * step;
        fallVN -= fallVN * hold * step;
        fallVUp += (-Drop.G - fallVUp * hold) * step;
        fallE += fallVE * step;
        fallN += fallVN * step;
        fallAlt += fallVUp * step;
        if (fallAlt <= ground) {
            falling = false;
            impactE = hit != null ? hit[0] : fallE;
            impactN = hit != null ? hit[1] : fallN;
            impactAlt = ground;
            impactAge = 0;
            fallE = impactE; fallN = impactN; fallAlt = impactAlt;
            if (loose.knocked()) {
                boom(homeX + impactE, homeY - impactN, impactAlt, loose.kind, "it landed");
                loose.clear();
            } else {
                lying = true;
                // An alarm lies there to be seen and picked up: Lua puts the thing itself down.
                if (loose.what().how() == Payload.ALARM) {
                    boom(homeX + impactE, homeY - impactN, impactAlt, THING + loose.kind, "");
                }
            }
            if (hasTarget) {
                missM = Math.hypot(impactE - targetE, impactN - targetN);
            }
            Recorder.event(flightSeconds, "impact", missM >= 0
                    ? String.format(java.util.Locale.ROOT, "%.2f m from the target", missM)
                    : "no target set");
        }
    }

    /**
     * What the goggles draw for aiming: places on the frame, 0..1, and the numbers in metres.
     *
     * Everything here is projected with the renderer's own matrices, the same ones the collision
     * view uses, so the mark sits on the ground it means rather than near it.
     */
    public static String dropAim() {
        StringBuilder b = new StringBuilder();
        if (!flying) return "";
        // Where it would fall only for a charge that is let go: a Kamikaze's goes where the drone goes.
        if (payload >= 1 && dropper) {
            double[] aim = aimPoint();
            if (aim != null) {
                place(b, "aim", aim[0], aim[1], aim[2]);
                b.append("fall=").append(Radio.fmt(aim[3])).append(';');
                b.append("ahead=").append(Radio.fmt(
                        Math.hypot(aim[0] - quad.pos[0], aim[1] - quad.pos[1]))).append(';');
            }
        }
        if (hasTarget) place(b, "target", targetE, targetN, targetAlt);
        if (falling) place(b, "load", fallE, fallN, fallAlt);
        if (impactAge < 6) {
            place(b, "impact", impactE, impactN, impactAlt);
            if (missM >= 0) b.append("miss=").append(Radio.fmt(missM)).append(';');
        }
        return b.toString();
    }

    private static void place(StringBuilder b, String name, double east, double north, double altM) {
        double[] at = Overlay.at(homeX + east, homeY - north, altM / LEVEL_M);
        if (at == null) return;
        b.append(name).append('=').append(Radio.fmt(at[0])).append(',')
         .append(Radio.fmt(at[1])).append(';');
    }

    /**
     * The build screen's numbers, from this model rather than from a formula of the screen's own.
     *
     * Asked for when the screen opens and after a part is swapped, never per frame: it flies the
     * airframe for a few minutes of model time, which is a few milliseconds of real time but not
     * a thing to do sixty times a second. See Predict for why the screen stopped doing its own
     * arithmetic.
     */
    public static String predict(String spec) {
        return Predict.numbers(quad, rangeM, spec);
    }

    public static void weather(double tempC, double rain) {
        quad.ambientC = Double.isFinite(tempC) ? tempC : 20;
        // Kept as the weather said it, and handed to the model with the shelter applied - see
        // applyWind, where the same roof that stops the wind now stops the rain.
        rainOutside = Math.max(0, Math.min(1, Double.isFinite(rain) ? rain : 0));
    }

    /** How hard it is raining out of doors, 0 to 1, before any roof is taken into account. */
    private static double rainOutside;

    /**
     * Wind as the game's weather reports it: speed in km/h and the direction it blows towards.
     * The game's figures are for a storm front, not for a 650 gram quad - taken straight they
     * push the drone sideways hard enough to look like a fault - so they are scaled and capped.
     */
    /** The server's sandbox: the wind it allows, 0 to 1, and the pack's drain, 1 as it is. */
    private static double serverWind = 1;
    static void rules(double wind, double drain, double rain) {
        serverWind = Double.isFinite(wind) ? Math.max(0, Math.min(1, wind)) : 1;
        quad.drain = Double.isFinite(drain) && drain > 0 ? Math.min(3, drain) : 1;
        quad.misfires = Double.isFinite(rain) ? Math.max(0, Math.min(1, rain)) : 1;
    }

    public static void wind(double kph, double towardsDeg) {
        // Capped at 5 m/s: about 11 mph, inside the steady wind a five inch quad is flown in
        // routinely. Anything the game's weather claims above that would shove the drone about
        // harder than the real thing ever does, and the flight model adds gusts on top anyway.
        // Guarded like its neighbour above. Everything else that crosses into the model is
        // checked for being a real number, and this was the one gap - and the expensive kind,
        // because a NaN here travels through the wind into the forces, the velocity and the
        // position, and comes out as a camera pose of NaN that only a new flight clears.
        double want = kph * windScale * serverWind / 3.6;
        windSpeed = Double.isFinite(want) ? Math.min(5.0, want) : 0;
        windTowards = towardsDeg;
    }

    /**
     * The squares around the drone, as Lua read them on the game thread: the tile the drone is
     * over, plus its eight neighbours, nine characters of '1' and '0' in reading order from
     * (dx -1, dy -1). Keeping the whole patch is what lets the drone have a width instead of
     * being a point - it clips a wall when its props reach it, not when its centre crosses in.
     */
    /** Lua says whether the square the drone is over is under a roof. */
    public static void indoors(boolean inside) { sheltered = inside; }

    /**
     * Put the weather's wind where the drone is. Indoors there is almost none of it - a quad in
     * a room is not fighting the gale outside - and the change is eased over about a second so
     * that flying in through a window does not snap the air off.
     */
    private static void applyWind(double dt) {
        double want = sheltered ? 0.08 : 1.0;
        shelter += (want - shelter) * Math.min(1, dt / 0.8);

        // And a roof keeps the rain off, which it was not doing at all.
        //
        // The shelter has been easing away the wind since it was written, and the rain was
        // never put through it: an airframe flown indoors in a shower went on soaking up at
        // the same rate as one in the open - 662 rows of the recording are the drone wet under
        // a roof, up to 92 per cent. The eight per cent a room keeps of the wind is a draught,
        // which is real; a room keeps none of the rain, so the floor is taken out and what is
        // left is zero indoors and the weather's own figure outside.
        quad.rain = rainOutside * Math.max(0, (shelter - 0.08) / 0.92);
        double speed = windSpeed * shelter;
        double r = Math.toRadians(windTowards);
        quad.windMean[0] = Math.sin(r) * speed;       // east
        quad.windMean[1] = Math.cos(r) * speed;       // north
        quad.windMean[2] = 0;
    }

    /**
     * The walls around the drone, two bits a square: north edge then west edge, for the 4x4
     * block of squares starting at (ix - 1, iy - 1). See edgeBits.
     */
    /**
     * Everything the game thread saw this frame, in one call so it cannot come apart.
     *
     * squares is nine pairs of hex digits, one pair a square, in reading order from (dx -1, dy
     * -1); tops is
     * nine heights in centimetres; edges is sixty-four hex digits, two an edge, for the 4x4
     * block from one square before, north line then west line of each.
     */
    public static void worldFacts(int ix, int iy, String squares, String tops, String edges) {
        int[] sq = new int[SQUARES];
        double[] top = new double[SQUARES];
        int[] ed = new int[EDGES];
        for (int i = 0; i < SQUARES && squares != null && i * 2 + 1 < squares.length(); i++) {
            sq[i] = hex(squares.charAt(i * 2)) * 16 + hex(squares.charAt(i * 2 + 1));
        }
        if (tops != null) {
            String[] parts = tops.split(",", -1);
            for (int i = 0; i < SQUARES && i < parts.length; i++) {
                try { top[i] = Double.parseDouble(parts[i]) / 100.0; } catch (Exception ignored) { }
            }
        }
        for (int i = 0; i < EDGES && edges != null && i * 2 + 1 < edges.length(); i++) {
            ed[i] = hex(edges.charAt(i * 2)) * 16 + hex(edges.charAt(i * 2 + 1));
        }
        seen = new Facts(ix, iy, sq, top, ed);
        meshSeen = null;                // meshFacts follows in the same tick, or the tiles rule
    }

    // ---- the model pack's shapes in place of the tiles (08.12.2026: "fly under
    // tables, between the bars of a railing; if you hit it, you hit it"). See Meshes.

    /** What Lua says of each object: blocks its square, its north line, its west line. */
    static final int MESH_SQUARE = 1, MESH_NORTH = 2, MESH_WEST = 4;
    /** A wall, door, window, staircase or tree: its rules stay the tiles' whatever is drawn. */
    static final int MESH_KEEP = 8;
    /** The pack has a model for its sprite. */
    static final int MESH_BOUND = 16;

    /**
     * The squares and lines the shapes have taken over, and the shapes doing it: per square of
     * the 5x5, the shapes and how far each object is lifted over the storey's floor, metres.
     */
    record MeshSeen(int ix, int iy, int level, int squares, long edges, Meshes.Shape[][] shapes, double[][] lifts) { }

    private static volatile MeshSeen meshSeen;

    /**
     * What stands on the 5x5 the last worldFacts named, object by object: twenty five pieces
     * split by "/", in worldFacts' order, each "roles,lift cm,sprite;" for every object that
     * blocks something or must keep the tiles' rules. Lua sends a square only if the pack has a
     * model for something blocking on it.
     *
     * A square goes over to the shapes only if everything on it that fills it has a shape ready;
     * a line, everything on it that shuts it. One object the pack has not drawn, or one shape
     * still being read, and the tiles rule there as they always have - so nothing is ever left
     * with neither.
     */
    static void meshFacts(int ix, int iy, int level, String s) {
        Facts f = seen;
        if (s == null || f.ix() != ix || f.iy() != iy) return;
        String[] parts = s.split("/", -1);
        int squares = 0;
        long edges = 0;
        Meshes.Shape[][] shapes = new Meshes.Shape[SQUARES][];
        double[][] lifts = new double[SQUARES][];
        for (int i = 0; i < SQUARES && i < parts.length; i++) {
            if (parts[i].isEmpty()) continue;
            String[] things = parts[i].split(";");
            int[] roles = new int[things.length];
            double[] lift = new double[things.length];
            Meshes.Shape[] shape = new Meshes.Shape[things.length];
            int[] mine = new int[3], theirs = new int[3];
            for (int k = 0; k < things.length; k++) {
                String[] t = things[k].split(",", 3);
                if (t.length < 3) continue;
                try {
                    roles[k] = Integer.parseInt(t[0].trim());
                    lift[k] = Double.parseDouble(t[1].trim()) / 100.0;
                } catch (NumberFormatException e) { roles[k] = MESH_KEEP; }
                if ((roles[k] & (MESH_KEEP | MESH_BOUND)) == MESH_BOUND) shape[k] = Meshes.shape(t[2].trim());
                for (int r = 0; r < 3; r++) {
                    if ((roles[k] & (1 << r)) == 0) continue;
                    if (shape[k] != null) mine[r]++; else theirs[r]++;
                }
            }
            boolean[] taken = new boolean[3];
            for (int r = 0; r < 3; r++) taken[r] = mine[r] > 0 && theirs[r] == 0;
            if (taken[0]) squares |= 1 << i;
            if (taken[1]) edges |= 1L << (i * 2);
            if (taken[2]) edges |= 1L << (i * 2 + 1);
            java.util.List<Meshes.Shape> use = new java.util.ArrayList<>();
            java.util.List<Double> at = new java.util.ArrayList<>();
            for (int k = 0; k < things.length; k++) {
                boolean used = false;
                for (int r = 0; r < 3; r++) used |= taken[r] && (roles[k] & (1 << r)) != 0;
                if (!used || shape[k] == null) continue;
                use.add(shape[k]);
                at.add(lift[k]);
            }
            shapes[i] = use.toArray(new Meshes.Shape[0]);
            lifts[i] = at.stream().mapToDouble(Double::doubleValue).toArray();
        }
        meshSeen = new MeshSeen(ix, iy, level, squares, edges, shapes, lifts);
    }

    /** Has the drone's own square gone over to the shapes? Lua then leaves its furniture alone. */
    static boolean meshedHere() {
        MeshSeen m = meshSeen;
        return m != null && (m.squares() & (1 << (SQUARES / 2))) != 0;
    }

    /**
     * The slice of the shapes the drone is flying through: a band three to eight centimetres
     * over its lowest point. Over, so that a drone sitting on a table top does not find the top
     * in its way and get pushed off; and the top of the band is where a floor stops being
     * something to step onto and starts being something to fly into (meshLevels).
     */
    static final double BAND_LO = 0.03, BAND_HI = 0.08;

    /**
     * The highest surface of the shapes under the drone's disc and the lowest over it, metres
     * over the world: {floor, ceiling}, -inf and +inf where there is none. Split at the top of
     * the band, so that every run of cells is exactly one of floor, ceiling, or in the way.
     */
    static double[] meshLevels(double gx, double gy, double altM) {
        double[] out = { Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY };
        MeshSeen m = meshSeen;
        if (m == null) return out;
        double split = altM - quad.belly() + BAND_HI;
        for (int i = 0; i < SQUARES; i++) {
            if (m.shapes()[i] == null) continue;
            double tx = m.ix() + i % BLOCK - REACH, ty = m.iy() + i / BLOCK - REACH;
            for (int k = 0; k < m.shapes()[i].length; k++) {
                double off = m.level() * LEVEL_M + m.lifts()[i][k];
                m.shapes()[i][k].levels(gx - tx, gy - ty, hitRadius, split - off, off, out);
            }
        }
        return out;
    }

    private static int hex(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return c - 'a' + 10;
        if (c >= 'A' && c <= 'F') return c - 'A' + 10;
        return 0;
    }

    /**
     * Turn this frame's facts into this frame's obstacles, at the height the drone is at now.
     *
     * Called once a frame, before anything asks what it can fly through.
     */
    private static void ruleOnWhatWasSeen() {
        double altM = homeZ * LEVEL_M + quad.pos[2];
        double overStorey = altM - Math.floor(altM / LEVEL_M) * LEVEL_M;
        ruleOnWhatWasSeen(Double.isFinite(quad.clearance) ? quad.clearance : 99, overStorey);
    }

    /**
     * What is under the drone, metres over the world's zero, from the three things that can be.
     *
     * The storey's own floor, where the square has one - a staircase's sloped surface included,
     * because Lua sends that as part of the floor and in the same units. And the terrain, which
     * on an upper floor is the lawn two storeys down and therefore only ever the lower of the
     * two.
     *
     * Two lines, and twice as much history. The staircase step used to be added here, out of a
     * height over its storey and the storey the drone was in, and both halves went wrong. With
     * no staircase the step was zero and the expression read "the storey floor", which is a
     * floor under the drone at every storey boundary in the sky: 410 rows of "idling on the
     * ground" at 2.5, 7.4, 9.8, 12.3 and 14.7 metres while the pilot orbited a building with
     * the throttle up. And with a staircase, the frame the drone climbed past a storey line
     * re-based the same step one floor higher and threw it up 2.45 metres. A height over the
     * world has neither failure in it.
     */
    static double floorUnder(double floorAt, double terrainM) {
        return Math.max(floorAt, terrainM);
    }

    /**
     * The same, but a floor is not allowed to leap up at the drone.
     *
     * It may fall away as fast as it likes - flying off a roof, the ground is suddenly three
     * storeys down and that is simply true. Rising is different: every way a floor has come up
     * at this drone has been a fault of ours, and each cost a flight. A staircase re-based from
     * the wrong storey put it up 2.45 metres in one frame; a flight of stairs in the shaft
     * above claimed to be underfoot the moment the drone climbed past it. Six metres a second
     * is faster than any real surface arrives and slow enough that nothing teleports.
     *
     * Only a floor over the drone can leap at it. One that appears below - a slab flown onto
     * from an open shaft, where the last floor was the ground storeys down - is simply there.
     * Held back as well, it crept up at six metres a second while the drone fell past it: all
     * ten floors the recorder saw flown through were this.
     */
    static double floorUnder(double floorAt, double terrainM, double was, double dt, double altBefore) {
        double best = Math.max(floorAt, terrainM);
        if (best <= altBefore) return best;
        double rise = 6.0 * Math.max(1 / 240.0, Math.min(0.25, dt));
        if (was > -9000 && best > was + rise) return was + rise;
        return best;
    }

    /** The same, at a height the caller names. WorldRulesTest flies the real path with this. */
    static void ruleOnWhatWasSeen(double high) {
        ruleOnWhatWasSeen(high, high);
    }

    /**
     * Two heights, because a sill and a table are measured from different things.
     *
     * A table stands on the floor under the drone, so what matters there is the clearance -
     * how far the drone is above whatever it is over. A window sill is part of a storey, and
     * is a fixed distance above that storey's floor whether or not there is any floor under
     * the drone at the time.
     *
     * Outside a second-floor window those two numbers are completely different, and using the
     * clearance for both is why upper floors could never be flown into. The drone hovering at
     * a second-floor window is a metre above the second floor - right in the opening - and
     * three and a half metres above the street, which is over the lintel of every window in
     * the world. Every edge up there came back as solid wall.
     */
    static void ruleOnWhatWasSeen(double overFloor, double overStorey) {
        Facts f = seen;
        MeshSeen m = meshSeen;
        if (m != null && (m.ix() != f.ix() || m.iy() != f.iy())) m = null;
        // Furniture stands on its storey's floor. Over the drone's clearance instead, a table top it
        // had landed on became the floor everything beside it was measured from.
        double high = overStorey;
        int squares = 0;
        java.util.ArrayList<double[]> boxes = new java.util.ArrayList<>();
        for (int i = 0; i < SQUARES; i++) {
            int saw = f.squares()[i];
            double tx = f.ix() + i % BLOCK - REACH, ty = f.iy() + i / BLOCK - REACH;
            if (m != null && m.shapes()[i] != null) {
                // Taken over: what fills it is the shapes, and its tile is only a tree or stairs.
                if ((m.squares() & (1 << i)) != 0) {
                    saw &= ~(WorldRules.SOLID | WorldRules.TRANS | WorldRules.CHAIR | WorldRules.FACING * 3);
                }
                double lo = high - quad.belly() + BAND_LO, hi = high - quad.belly() + BAND_HI;
                for (int k = 0; k < m.shapes()[i].length; k++) {
                    double lift = m.lifts()[i][k];
                    for (double[] b : m.shapes()[i][k].slice(lo - lift, hi - lift)) {
                        boxes.add(new double[] { tx + b[0], ty + b[1], tx + b[2], ty + b[3] });
                    }
                }
            }
            if (WorldRules.squareBlocks(saw, f.tops()[i], high)) squares |= 1 << i;
            if ((saw & WorldRules.CHAIR) == 0 || (saw & WorldRules.SQUARE_WINDOW) != 0) continue;
            for (double[] b : WorldRules.chair(saw, high)) {
                boxes.add(new double[] { tx + b[0], ty + b[1], tx + b[2], ty + b[3] });
            }
        }
        long edges = 0, panes = 0;
        for (int i = 0; i < EDGES; i++) {
            int said = f.edges()[i];
            // A railing or a fence the shapes have taken over: open, and its bars are boxes now.
            // ponytail: no window guard here - WorldRules.edge reads WINDOW/FRAME before BLOCKED,
            // so glass stays the tiles' (and the game's) to break whatever is cleared.
            if (m != null && (m.edges() & (1L << i)) != 0) {
                said &= ~(WorldRules.BLOCKED | WorldRules.HOPPABLE);
            }
            int what = WorldRules.edge(said, overStorey);
            if (what != WorldRules.OPEN) edges |= 1L << i;
            if (what == WorldRules.GLASS) panes |= 1L << i;
        }
        around = new Obstacles(f.ix(), f.iy(), squares, f.ix(), f.iy(), edges, panes,
                boxes.toArray(new double[0][]));
    }

    /**
     * How many walls the line from the pilot to the drone crosses, from the facts Lua gathered
     * walking it: three hex digits a step, two for the edge into that square and one for what
     * stands in it. Chest height, because that is where the antennas are.
     */
    public static void linkFacts(String steps) {
        if (steps == null) { linkPath(0); return; }
        int walls = 0;
        for (int i = 0; i + 2 < steps.length(); i += 3) {
            int edge = hex(steps.charAt(i)) * 16 + hex(steps.charAt(i + 1));
            int square = hex(steps.charAt(i + 2));
            if (WorldRules.edge(edge, 2.0) != WorldRules.OPEN) walls++;
            else if (WorldRules.squareBlocks(square, 0, 2.0)) walls++;
        }
        linkPath(walls);
    }

    private static int asBits(String bits) {
        int b = 0;
        if (bits != null) {
            int n = Math.min(32, bits.length());
            for (int i = 0; i < n; i++) if (bits.charAt(i) == '1') b |= 1 << i;
        }
        return b;
    }

    /**
     * The ceiling's own height in metres over the world's zero, or 9999 where there is none.
     * Lua reads it off the storey above, so a room has one and a stairwell does not.
     */
    public static void ceiling(double metres) { ceilingM = metres; }

    /**
     * The height of the floor the drone is over, or -9999 where the square has none.
     *
     * The game asked for the terrain gives the terrain, and on the second storey of a house the
     * terrain is two floors down - so the drone fell through the floorboards and carried on to
     * the lawn. A storey has its own floor and the game knows whether this square has one, which
     * is also the right answer over a stairwell, where it has not.
     */
    public static void floorAt(double metres) { floorAtM = metres; }

    /**
     * How near a wall or a solid square the drone may come: its own radius, but never under the
     * camera's. Shrunk to a real 65 mm Tinywhoop the radius was 4.5 cm, and the lens went into
     * the wall and showed the room behind it (09.12.2026: "seeing through walls"). The model
     * pack's shapes - a hoop, a railing, a table leg - still take the drone's own radius, which
     * is where being small is the point.
     */
    static final double WALL_EYE = 0.12;
    static double wallRadius() { return Math.max(hitRadius, WALL_EYE); }

    /** Does the airframe, as a disc of hitRadius, reach into a solid square? (QuadTest checks it.) */
    static boolean touchesSolid(double gx, double gy) {
        return solidPush(gx, gy, new double[3]);
    }

    /**
     * The same test, but it also says which way out and how far: push[0..1] is a unit vector in
     * the game's axes pointing away from what was hit, push[2] is how deep the airframe is in.
     * The deepest of the squares it touches wins, which is the one worth getting out of.
     */
    static boolean solidPush(double gx, double gy, double[] push) {
        return solidPush(gx, gy, gx, gy, push);
    }

    /** True when what stopped the drone was glass rather than something solid. */
    static boolean hitGlass(double[] push) { return push.length > 3 && push[3] > 0.5; }

    /**
     * How fast the drone is going into what it has just reached, metres a second.
     *
     * The push points away from the obstacle, in the game's own axes - x east, y south - while
     * the model flies in east, north, up. So the component of the velocity along the push is
     * east times push x plus (minus north) times push y, and going into the thing is the
     * negative of that. Positive means closing, negative means leaving.
     *
     * Written out as its own line because of what the pilot reported twice: a pane taken
     * backwards at speed did not break. Nothing here knows which way the drone is facing, and
     * that is the point - the sign comes from the velocity and the wall and from nothing else,
     * so flying at a window tail first is the same arithmetic as flying at it nose first. The
     * test says so, and if it ever stops saying so the build stops.
     */
    static double intoSpeed(double[] vel, double[] push) {
        return -(vel[0] * push[0] - vel[1] * push[1]);
    }

    /**
     * The same, for a drone that has moved from (prevX, prevY) to (gx, gy) since the last look.
     *
     * Two things are asked of every wall, and the second matters more than it looks. Is the
     * airframe touching it now - and did the path from there to here go straight through it? At
     * a hundred km/h a drone crosses a square in a frame, so a test that only looks at where the
     * drone ended up lets it hop a wall without ever being inside one. At speed that is not the
     * rare case, it is the normal one.
     */
    static boolean solidPush(double prevX, double prevY, double gx, double gy, double[] push) {
        if (pushAt(prevX, prevY, gx, gy, push)) return true;

        // Nothing where it ended up - but it may have gone straight over something on the way.
        //
        // The walls are swept exactly, because a wall is a line and crossing a line is a thing
        // you can solve. A table is a square, and the honest sweep of a disc across a square is
        // more arithmetic than it is worth, so the path is simply walked in steps shorter than
        // the airframe. Same test, several places. This is what a table was missing: under it
        // and over it both worked, and at table height at sixty the drone was never once asked
        // about the square it had crossed.
        double dx = gx - prevX, dy = gy - prevY;
        double far = Math.sqrt(dx * dx + dy * dy);
        if (far < hitRadius || far > 3) return false;
        int steps = (int) Math.ceil(far / (hitRadius * 0.8));
        // Forwards, so the first contact found is where it went in - not where it came out the
        // far side, which is where walking backwards lands and is the wrong side of the table.
        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            double sx = prevX + dx * t, sy = prevY + dy * t;
            if (pushAt(prevX, prevY, sx, sy, push)) {
                // Leaving it, not arriving: it started the frame against this wall. Carried back
                // for that, and again on every pass, a drone taking off beside a wall was thrown
                // four and a half metres.
                if (dx * push[0] + dy * push[1] >= 0) continue;
                // Back to where it should have stopped, not just out of the square it is in:
                // the drone is already past, and the depth is what carries it back.
                push[2] += far * (1 - t);
                return true;
            }
        }
        return false;
    }

    /** The test at one point on the path. See solidPush, which is what callers want. */
    private static boolean pushAt(double prevX, double prevY, double gx, double gy, double[] push) {
        double wall = wallRadius();
        Obstacles map = around;                 // one read: everything below agrees with itself
        int bits = map.squares();
        long walls = map.edges();
        if (bits == 0 && walls == 0 && map.boxes().length == 0) return false;
        double best = -1, bx = 0, by = 0;
        boolean glass = false, bestSquarely = false;
        int edgeX = 0, edgeY = 0, edgeSide = -1;

        // A step of more than a few squares is not flight, it is a launch or a teleport, and
        // sweeping it would find walls the drone never passed.
        boolean sweep = Math.abs(gx - prevX) < 3 && Math.abs(gy - prevY) < 3;
        for (int i = 0; i < SQUARES && walls != 0; i++) {
            double sx = map.edgeX() + (i % BLOCK) - REACH, sy = map.edgeY() + (i / BLOCK) - REACH;
            for (int side = 0; side < 2; side++) {
                if ((walls & (1L << (i * 2 + side))) == 0) continue;
                // side 0 is the north edge, along y = sy; side 1 is the west edge, along x = sx.
                if (isHole((int) sx, (int) sy, side)) continue;
                boolean flat = side == 0;
                double along = flat ? gx : gy;              // along the wall, and across it
                double across = flat ? gy : gx;
                double pAlong = flat ? prevX : prevY;
                double pAcross = flat ? prevY : prevX;
                double lo = flat ? sx : sy, line = flat ? sy : sx;
                double depth = -1, nx = 0, ny = 0;
                // Over this stretch of line, or only within a radius of its end. A window and the
                // wall it is set in are one line and both are swept a radius past their ends, so
                // they tied on depth and whichever came first in the list was "what was hit":
                // brick went for glass, and the glass beside brick for brick.
                boolean squarely = along >= lo && along <= lo + 1;

                // Touching it, here and now.
                double near = Math.max(lo, Math.min(lo + 1, along));
                double ea = along - near, eb = across - line;
                double d = Math.sqrt(ea * ea + eb * eb);
                if (d < wall) {
                    depth = wall - d;
                    if (d > 1e-6) {
                        if (flat) { nx = ea / d; ny = eb / d; } else { nx = eb / d; ny = ea / d; }
                    } else {
                        // Dead on the line: out is back the way it came.
                        double outward = pAcross >= line ? 1 : -1;
                        if (flat) ny = outward; else nx = outward;
                    }
                }

                // Or gone clean through it between one look and the next.
                if (sweep && (pAcross - line) * (across - line) < 0) {
                    double t = (pAcross - line) / (pAcross - across);
                    double at = pAlong + (along - pAlong) * t;
                    if (at >= lo - wall && at <= lo + 1 + wall) {
                        double back = Math.abs(across - line) + wall;
                        if (back > depth) {
                            depth = back;
                            squarely = at >= lo && at <= lo + 1;
                            double outward = pAcross > line ? 1 : -1;
                            nx = 0; ny = 0;
                            if (flat) ny = outward; else nx = outward;
                        }
                    }
                }
                if (depth < 0) continue;
                if (best < 0 || squarely && !bestSquarely || squarely == bestSquarely && depth > best) {
                    best = depth; bx = nx; by = ny;
                    bestSquarely = squarely;
                    edgeX = (int) sx; edgeY = (int) sy; edgeSide = side;
                    glass = (map.panes() & (1L << (i * 2 + side))) != 0;
                }
            }
        }
        for (int dy = -REACH; dy <= REACH && bits != 0; dy++) {
            for (int dx = -REACH; dx <= REACH; dx++) {
                if ((bits & (1 << ((dy + REACH) * BLOCK + dx + REACH))) == 0) continue;
                double tx = map.squareX() + dx, ty = map.squareY() + dy;   // one tile across
                double cx = Math.max(tx, Math.min(tx + 1, gx)); // nearest point of that square
                double cy = Math.max(ty, Math.min(ty + 1, gy));
                double ex = gx - cx, ey = gy - cy;
                double d = Math.sqrt(ex * ex + ey * ey);
                if (d >= wall) continue;
                double depth = wall - d;
                if (depth <= best) continue;
                best = depth;
                glass = false;                                  // a table is not a window
                edgeSide = -1;
                if (d > 1e-6) { bx = ex / d; by = ey / d; }
                else {
                    // Centre inside the square: out is away from the middle of it.
                    double mx = gx - (tx + 0.5), my = gy - (ty + 0.5);
                    double m = Math.sqrt(mx * mx + my * my);
                    if (m > 1e-6) { bx = mx / m; by = my / m; } else { bx = 0; by = -1; }
                }
            }
        }
        for (double[] b : map.boxes()) {
            double ex = gx - Math.max(b[0], Math.min(b[2], gx));
            double ey = gy - Math.max(b[1], Math.min(b[3], gy));
            double d = Math.sqrt(ex * ex + ey * ey);
            if (d >= hitRadius || hitRadius - d <= best) continue;
            best = hitRadius - d;
            glass = false;
            edgeSide = -1;
            if (d > 1e-6) { bx = ex / d; by = ey / d; }
            else {
                double mx = gx - (b[0] + b[2]) / 2, my = gy - (b[1] + b[3]) / 2;
                double m = Math.sqrt(mx * mx + my * my);
                if (m > 1e-6) { bx = mx / m; by = my / m; } else { bx = 0; by = -1; }
            }
        }
        if (best < 0) return false;
        push[0] = bx; push[1] = by; push[2] = best;
        if (push.length > 3) push[3] = glass ? 1 : 0;
        if (push.length > 6) { push[4] = edgeX; push[5] = edgeY; push[6] = edgeSide; }
        return true;
    }

    // ---- commands

    // ---- a drone left where it was
    //
    // The first step of what the pilot asked for: leaving the goggles does not put the drone back
    // in his pocket. It stays on the floor where it was flown to, with its pack as empty as he
    // left it, and coming back means connecting to it there. The whole architecture goes this
    // way eventually - the drone as a thing in the world, the transmitter paired to it - and this
    // is the part of it that needs no items and no crafting to be true.

    private static boolean parked;
    private static double parkedX, parkedY, parkedLevel, parkedYaw, parkedUpM, parkedBelly = 0.04;

    private static double[] parkedQ = { 1, 0, 0, 0 };
    private static boolean carried;              // it was picked up, and is in somebody's bag

    /**
     * "x,y,level,yaw,rx,ry,rz,lift" of the drone lying in the world, or "" when there is none.
     *
     * The last four are how the item on the floor has to be turned to lie the way the drone lay:
     * degrees for the item's worldXRotation, worldZRotation and worldYRotation in that order,
     * and how far up its square, in storeys, so that no part of it is under the floor.
     */
    public static String parkedAt() {
        if (!parked) return "";
        double[] r = itemTurn(parkedQ);
        return String.format(java.util.Locale.ROOT, "%.3f,%.3f,%.0f,%.0f,%.1f,%.1f,%.1f,%.3f",
                parkedX, parkedY, parkedLevel, parkedYaw, r[0], r[1], r[2], itemLift());
    }

    /**
     * An attitude as the three turns of a floor item.
     *
     * Viewpoint builds it as Rx(worldX) Ry(worldZ) Rz(worldY) over a frame of east, up, north
     * (RigidCapture.item), and the game loads a mesh exported with its nose along -z as nose
     * along +z (Assimp, MAKE_LEFT_HANDED). So at nothing it points north with its right to the
     * east, and the columns below are its right, its up and its nose in that frame.
     */
    static double[] itemTurn(double[] q) {
        double[] nose = Quad.axisOf(q, 0), left = Quad.axisOf(q, 1), up = Quad.axisOf(q, 2);
        double y = Math.asin(Math.max(-1, Math.min(1, nose[0])));
        double x, z;
        if (Math.abs(nose[0]) > 0.9999) {        // dead east or west: one turn does the work of two
            x = 0;
            z = Math.atan2(-left[2], up[2]);
        } else {
            x = Math.atan2(-nose[2], nose[1]);
            z = Math.atan2(-up[0], -left[0]);
        }
        return new double[] { Math.toDegrees(x), Math.toDegrees(y), Math.toDegrees(z) };
    }

    /** A 5"'s mesh as a box, in drone space: what is used when the mesh cannot be read. */
    private static final double[] MESH = { -0.13, 0.13, -0.13, 0.13, -0.0095, 0.0522, 0.9 };

    /** The floor item is drawn half again as big as the scale its model says. */
    static double itemLift() {
        double[] box = Airframe.box(Airframe.frame);
        if (box == null) box = MESH;
        double scale = box[6] * 1.5;
        double[] nose = Quad.axisOf(parkedQ, 0), left = Quad.axisOf(parkedQ, 1), up = Quad.axisOf(parkedQ, 2);
        double low = 0;
        for (int i = 0; i < 8; i++) {
            low = Math.min(low, -left[2] * box[i & 1] + nose[2] * box[2 + (i >> 1 & 1)]
                    + up[2] * box[4 + (i >> 2)]);
        }
        return Math.max(0, (parkedUpM - parkedBelly - low * scale) / LEVEL_M);
    }

    /**
     * What of this drone has to go with the item: what is left of the pack, the water and the warmth
     * in it, what hangs under it, and the way it lies and where.
     */
    public static synchronized String state() {
        return String.format(java.util.Locale.ROOT,
                "%.1f;%.3f;%.2f;%.3f;%d;%.6f;%.6f;%.6f;%.6f;%.4f;%.4f;%.4f;%.0f;%.2f;%.4f",
                quad.mah, quad.volts, quad.packC, quad.wet, payload > 0 ? charge.kind : 0,
                parkedQ[0], parkedQ[1], parkedQ[2], parkedQ[3], parkedBelly,
                parkedX, parkedY, parkedLevel, parkedYaw, parkedUpM);
    }

    /** Back out of the item. False for one that has never flown, or for rubbish. */
    private static boolean recall(String state) {
        String[] p = state == null ? new String[0] : state.trim().split(";");
        if (p.length != 15) return false;
        double[] v = new double[15];
        try {
            for (int i = 0; i < 15; i++) v[i] = Double.parseDouble(p[i]);
        } catch (NumberFormatException e) { return false; }
        for (int i = 0; i < 15; i++) if (i != 2 && !Double.isFinite(v[i])) return false;
        double turn = Math.sqrt(v[5] * v[5] + v[6] * v[6] + v[7] * v[7] + v[8] * v[8]);
        if (turn < 0.5) return false;
        quad.mah = Math.max(0, v[0]);
        quad.volts = v[1];
        quad.packC = v[2];
        quad.wet = Math.max(0, Math.min(1, v[3]));
        payload = 0;
        charge.clear();
        if (v[4] > 0) { payload = 1; charge.hang((int) v[4]); }
        parkedQ = new double[] { v[5] / turn, v[6] / turn, v[7] / turn, v[8] / turn };
        parkedBelly = v[9];
        parkedX = v[10]; parkedY = v[11]; parkedLevel = v[12]; parkedYaw = v[13]; parkedUpM = v[14];
        return true;
    }

    /**
     * What is taped to the drone that goes up next, as its item says (FPV_Tape.lua): a kind out of
     * Payload.KINDS, safe, or none. On the ground only - in the air it is the pilot's business.
     */
    public static synchronized void hang(int kind) {
        if (flying) return;
        charge.clear();
        payload = 0;
        if (kind > 0 && kind < Payload.KINDS.length) { charge.hang(kind); payload = 1; }
    }

    /** The pilot has this one, and it is the one that goes up next. */
    public static synchronized void carry(String state) {
        if (flying) return;
        parked = false;
        // One that has never flown starts from nothing used up, and is kept from here on like any
        // other: launched as a fresh one, it threw away the half pack just plugged into it.
        if (!recall(state)) quad.reset(0, 0, 0, 0);
        carried = true;
    }

    /** It lies where it was left. */
    public static synchronized void lieAt(String state) {
        if (!flying && recall(state)) parked = true;
    }

    /** It lies here, and where it was left is not asked: somebody may have put it down since. */
    public static synchronized void lieAt(String state, double x, double y, double level) {
        if (flying) return;
        boolean flown = recall(state);
        if (!flown) quad.reset(0, 0, 0, 0);
        if (!flown || level != parkedLevel || Math.hypot(x - parkedX, y - parkedY) > 0.15) {
            parkedX = x; parkedY = y; parkedLevel = level; parkedYaw = 0;
            parkedQ = new double[] { 1, 0, 0, 0 };
            parkedBelly = parkedUpM = 0.04;
        }
        parked = true;
    }

    /** Another world has been loaded, and everything remembered is of the last one. */
    public static synchronized void forget() {
        if (flying) land();
        parked = carried = false;
        payload = 0;
        charge.clear();
        loose.clear();
        falling = lying = false;
    }

    /** The item is no longer on the floor where it was left: somebody has it. */
    public static synchronized void pickedUp() {
        if (!parked) return;
        if (payload == 2) payload(1);           // whoever picks it up switches the alarm off
        parked = false;
        carried = true;
        Recorder.event(0, "pickup", String.format(java.util.Locale.ROOT, "from %.1f %.1f level %.0f",
                parkedX, parkedY, parkedLevel));
    }

    /**
     * Fly the drone that is lying in the world, from where it lies and as it is.
     *
     * The pack, the water in it, the warmth of it and the wear are kept: this is the same drone,
     * not a new one, and that is the whole point of leaving it there. launch() resets all of
     * that - it is the one that puts a fresh drone down - so the state is lifted out and put
     * back around it rather than launch() being taught a second meaning.
     */
    public static synchronized void resume() {
        if (!parked) return;
        double[] q = parkedQ;
        sameDrone(() -> fresh(parkedX, parkedY, parkedLevel, parkedYaw));
        // Where it lies, not a hand's height over the storey: launch() sets a fresh drone down
        // from 30 cm, which made this one hop, and on a staircase put it inside the steps.
        quad.pos[2] = parkedUpM;
        quad.q = q.clone();
        parked = false;
        Recorder.event(0, "resume", String.format(java.util.Locale.ROOT,
                "at %.1f %.1f level %.0f, %.0f%% left", parkedX, parkedY, parkedLevel,
                quad.soc() * 100));
    }

    /** Set it down somewhere and keep everything that was used up. */
    private static void sameDrone(Runnable setDown) {
        double mah = quad.mah, volts = quad.volts, packC = quad.packC, wet = quad.wet;
        double[] motorC = quad.motorC.clone();
        setDown.run();
        quad.mah = mah;
        quad.volts = volts;
        quad.packC = packC;
        quad.wet = wet;
        System.arraycopy(motorC, 0, quad.motorC, 0, motorC.length);
    }

    /** From the pilot's own place. The one he picked up is the one he flies, pack and all. */
    public static synchronized void launch(double x, double y, double level, double yawDeg) {
        if (!carried) { fresh(x, y, level, yawDeg); return; }
        carried = false;
        sameDrone(() -> fresh(x, y, level, yawDeg));
    }

    /**
     * Set down on the floor where the pilot put it (27.11.2026: the 5" is put down in front of
     * the feet, FPV_Place5): standing on its belly there, not dropped from 30 cm.
     */
    public static synchronized void launchOn(double x, double y, double level, double yawDeg) {
        launch(x, y, level, yawDeg);
        quad.pos[2] = quad.belly();
        quad.updatePose();
    }

    /**
     * Off the palm (27.11.2026): a Tinywhoop lifts from the hand and hangs in front of the face,
     * armed, holding itself level and at height until the pilot takes the throttle - nobody has the
     * sticks sorted the moment the goggles come down.
     */
    public static synchronized void launchFromHand(double x, double y, double level, double yawDeg, double upM) {
        // It leaves the hand nose first, as it was held, and turns round to put its camera on the
        // pilot (27.11.2026: flying off, you see yourself) - a turn, not a jump.
        launch(x, y, level, yawDeg);
        quad.pos[2] = upM;
        quad.updatePose();
        double[] nose = quad.bodyAxis(0);
        turnX = -nose[0];
        turnY = -nose[1];
        turning = true;
        setArmed(true, "off the hand");
        status = "armed";
        handHold = true;
    }

    /** Off the hand, still turning to face the pilot, towards this way (east, north). */
    private static boolean turning;
    private static double turnX, turnY;

    /**
     * The turn after the throw, on the yaw stick, until it faces the pilot or the pilot steers.
     * Proportional and capped, so it eases in at the end instead of overshooting.
     */
    static void turnToPilot() {
        if (!turning) return;
        if (Math.abs(quad.stickYaw) > 0.05 || Math.abs(mouseDps) > 3) { turning = false; return; }
        double[] n = quad.bodyAxis(0);
        double left = Math.atan2(n[0] * turnY - n[1] * turnX, n[0] * turnX + n[1] * turnY);
        if (Math.abs(left) < Math.toRadians(3)) { turning = false; return; }
        quad.stickYaw = -Math.max(-0.5, Math.min(0.5, left / Math.toRadians(60)));
        quad.yawDps = Double.NaN;
    }

    /** Hanging where it left the hand, until the pilot takes the throttle. See launchFromHand. */
    static boolean handHold;
    /** The throttle that takes it off the hold. */
    static final double TAKE_THROTTLE = 0.3;

    private static boolean saidLost;

    /** Which drone, where and how long up: what a bug report's console.txt has to say. */
    private static String whereNow() {
        return String.format(java.util.Locale.ROOT, "%s at %.0f %.0f, %.1f m up, after %.0f s",
                Airframe.frame, homeX + quad.pos[0], homeY - quad.pos[1], quad.pos[2], flightSeconds);
    }

    private static void fresh(double x, double y, double level, double yawDeg) {
        handHold = false;
        mouseX = Double.NaN;
        mouseDps = 0;
        turning = false;
        homeX = x; homeY = y; homeZ = level; homeYaw = yawDeg;
        pilotX = x; pilotY = y; pilotLevel = level;
        quad.reset(0, 0, 0.3, yawDeg);        // 30 cm off the ground, where you set it down
        easy.reset();
        setArmed(false, "the drone was put away");
        quad.angleMode = false;
        // Both of these used to live through a landing. A single deliberate disarm left
        // armBlocked set for the rest of the session, so every later flight refused to arm on
        // throttle-down while the screen said to hold it down; and a flight begun in 3D handed
        // the next one 3D as well, with the keyboard unable to take it off again.
        quad.mode3D = false;
        armBlocked = false;
        armSwitchWas = null;
        Recorder.flight();
        saidLost = false;
        Main.info(String.format(java.util.Locale.ROOT, "take-off: %s at %.0f %.0f level %.0f, %.0f%% pack, %s",
                Airframe.frame, x, y, level, quad.soc() * 100, radio.connected() ? "radio" : "keyboard"));
        Recorder.event(0, "launch", String.format(java.util.Locale.ROOT,
                "at %.1f %.1f level %.0f, %.0f C, %s", x, y, level, quad.ambientC,
                radio.connected() ? "radio" : "keyboard"));
        around = NOTHING;
        seen = NOTHING_SEEN;
        ceilingM = 9999;
        floorAtM = -9999;
        lastFloorM = -9999;
        altBeforeM = 9999;
        falling = false;
        hasTarget = false;
        impactAge = 999;
        missM = -1;
        holes.clear();
        takeSmashed();
        snow.forget();
        shake = 0;
        prevGx = x; prevGy = y;
        crashed = false;
        flightSeconds = 0;
        oneWas = null; latchWas = null;     // a switch is read fresh each flight, never from the last one
        topKph = 0; scrubs = 0; groundings = 0; onGround = false;
        signal = 1;
        worldLeft = 1;
        flying = true;
        restoreFrames = 0;
        status = "on the ground";
        lastNs = 0;
        leaving = false;
        wrecked = false;
        selfArming = false;
        wakeView();
    }

    private static long frameAt = System.nanoTime() - 10_000_000_000L;
    private static int blindTicks;

    /**
     * Viewpoint's 3D view on, if it is off. With it off Viewpoint sends no frames, and everything
     * here happens on a frame: the drone left the bag and was nowhere (Literally Shotai,
     * 19.12.2026). Asking for a view switches it on, and letting go of it switches it off again.
     */
    private static void wakeView() {
        blindTicks = 0;
        if (ctx == null || viewLock != null || System.nanoTime() - frameAt < 500_000_000L) return;
        try {
            viewLock = ctx.camera().view().request(ViewMode.FIRST_PERSON);
            modeBefore = ViewMode.ISOMETRIC;
            restoreFrames = 0;
            Main.info("view: the 3D view was off, asked for");
        } catch (Throwable t) { Main.warn("view: the 3D view is off and would not come on (" + t + ")"); }
    }

    /** Two seconds of ticks in the air with not one frame: Viewpoint cannot show it. */
    static final int BLIND_TICKS = 120;

    /**
     * Asked once a game tick. Counted in ticks and not seconds, so that a long hitch, when neither
     * comes, is not taken for it. The drone is put down where it is: nothing flies unseen.
     */
    static synchronized boolean blind() {
        if (!flying || ++blindTicks < BLIND_TICKS) return false;
        Main.warn("view: no frames from Viewpoint since take-off, the drone is put down");
        land();
        return true;
    }

    private static boolean leaving;
    private static double leaveBy;

    /**
     * The pilot wants out of the goggles.
     *
     * Landed, that is the end of it. In the air the motors stop and the goggles stay on until
     * the drone is down - it falls by the same model it flies by, floors and walls included, for
     * a second or three, and lies where it fell. Cut off at once it was put on the floor of its
     * storey whether there was one or not: the recorder has a drone left hanging six metres up.
     *
     * Asked twice, or if there is no ground to be found, the goggles come off anyway.
     */
    public static synchronized void leave() {
        if (!flying) return;
        if (wrecked || leaving || onGround && quad.groundSpeed() < 0.5) { land(); return; }
        leaving = true;
        leaveBy = flightSeconds + 8;
        setArmed(false, "goggles off in the air");
        Main.info("goggles off asked for in the air: it falls first");
    }

    /** Once a frame, after the world has had its say. */
    private static void leaveStep() {
        if (!leaving) return;
        status = "motors off, falling";
        if (onGround && quad.groundSpeed() < 0.5 && Math.abs(quad.vel[2]) < 0.5 || flightSeconds > leaveBy) land();
    }

    public static synchronized void land() {
        cars = new double[0][];
        eyesOn = true;
        if (flying) {
            Main.info(String.format(java.util.Locale.ROOT,
                    "flight over: " + whereNow() + ", top %.0f km/h, %d scrapes against geometry, %d touches of the"
                    + " ground, %.0f%% pack left", topKph, scrubs, groundings, quad.soc() * 100));
            Recorder.event(flightSeconds, "land", String.format(java.util.Locale.ROOT,
                    "%.0f s, top %.0f km/h, %d scrapes, %d touches, %.0f%% left, %.0f C hottest",
                    flightSeconds, topKph, scrubs, groundings, quad.soc() * 100,
                    quad.hottestMotor()));
        }
        if (flying && !wrecked) {
            // Where it is now, in the game's own coordinates, so Lua can put the model there.
            parkedX = homeX + quad.pos[0];
            parkedY = homeY - quad.pos[1];
            parkedBelly = quad.belly();
            double alt = droneAltM();
            // On whatever is under it, when that is known, and never hanging over it.
            if (lastFloorM > -9000) alt = Math.min(alt, lastFloorM + parkedBelly);
            parkedLevel = Math.floor((alt - parkedBelly + 0.05) / LEVEL_M);
            parkedYaw = quad.vpYaw();
            parkedUpM = alt - parkedLevel * LEVEL_M;
            parkedQ = quad.q.clone();
            parked = true;
            leaving = false;
        }
        flying = false;
        wrecked = false;
        selfArming = false;
        // Putting the drone away puts the release back on its safety, and leaves the charge
        // hanging where it was. The charge is fair: you folded the drone up with the bomb still
        // on it. A release left off its safety is not - it would ride in the backpack one knock
        // away from dropping, and start the next flight the same way. This is not a balance
        // decision; it is the only way round that makes sense, which is why it needed no
        // argument once we understood what the switch actually guards.
        // An alarm goes on ringing: left somewhere and walked away from is what it is for.
        if (payload == 2 && charge.what().how() != Payload.ALARM) payload(1);   // a lit one stays lit
        setArmed(false, "the drone was put away");
        releaseCamera();
        GamePad.mute(false);
        status = "idle";
    }

    /** For radios with no spare switch: the keyboard picks the flight mode. */
    public static void mode(boolean angle) { quad.angleMode = angle; }

    /**
     * Arming, the way a flight controller does it: not while the throttle is up. Half a stick of
     * throttle on a quad that suddenly spins up is how people lose fingers, and a drone that
     * leaps away the moment it arms is no better.
     */
    /**
     * The one way arming changes, and it says who changed it.
     *
     * Arming stopped working and none of the paths that clear it explained the recording: it
     * armed, and one frame later it was off again, with the pack full, the signal at a hundred
     * and the drone sitting on the ground. Six places could have done it. Rather than reason
     * about six places, they all go through here now, and the black box gets a line naming the
     * one that did - which turns an evening of guessing into one flight.
     */
    static void setArmed(boolean on, String why) {
        if (quad.armed == on) return;
        quad.armed = on;
        Recorder.event(flightSeconds, on ? "arm" : "disarm", why);
    }

    public static void arm(boolean on) {
        if (!flying || crashed) return;
        // Where "down" is depends on the mode. In 3D the motors stop at the middle of the
        // stick, so the middle is the safe place - and this used to ask for the bottom, which
        // in 3D is full reverse. The switch simply never armed; the only way in was to shove
        // the stick to the floor.
        double idle = quad.mode3D ? Math.abs(quad.throttle - 0.5) : quad.throttle;
        if (on && idle > 0.05) {
            status = "throttle down first, then arm";
            return;
        }
        setArmed(on, on ? "switch or key" : "switch or key, deliberate");
        status = on ? "armed" : "disarmed";
        if (!on) armBlocked = true;          // a deliberate disarm stays until the throttle moves
    }

    /**
     * The throttle at the bottom arms it: hold it down for a moment and the motors are live, no
     * switch needed. Disarming by hand blocks that until the throttle has been up again, so a
     * deliberate disarm is not undone half a second later.
     */
    private static void armOnThrottleDown() {
        if (!flying || crashed) return;
        // In 3D the motors stop at the middle of the stick, not at the bottom, so that is where
        // it is safe to arm.
        double idle = quad.mode3D ? Math.abs(quad.throttle - 0.5) : quad.throttle;
        if (idle > 0.10) armBlocked = false;                 // stick moved away: ready to arm again
        if (quad.armed || armBlocked) { lowSince = 0; return; }
        if (idle >= 0.02) { lowSince = 0; return; }
        long now = System.currentTimeMillis();
        if (lowSince == 0) { lowSince = now; return; }
        if (now - lowSince >= 400) {
            setArmed(true, "throttle held at the bottom");
            status = "armed";
            lowSince = 0;
            Main.info("armed: throttle at the bottom");
        }
    }

    public static boolean flying() { return flying; }

    /**
     * Whether a thing at these game coordinates is in the drone's picture: thirty squares round it,
     * two floors up or down. The game decides what is seen from where the character stands, and
     * fades out and half-animates everything else - see fpvaddon.Sight.
     */
    public static boolean nearDrone(double x, double y, double z) {
        if (!flying) return false;
        double dx = x - droneSquareX(), dy = y - droneSquareY();
        return dx * dx + dy * dy <= 30 * 30 && Math.abs(z - droneAltM() / LEVEL_M) <= 2;
    }

    /**
     * When fpvaddon.Sight last heard from the game. Viewpoint puts an addon's hooks in only at the
     * main menu, on the loading screen, or paused with its window open (never in a running
     * multiplayer game), and may suspend one later. An addon switched on in mid-game therefore
     * flies, and Sight is silent: that is flames with nobody in them (Literally Shotai, 19.12.2026).
     */
    public static volatile long sightAt;
    private static int sweeps;

    static boolean unhooked() { return flying && System.nanoTime() - sightAt > 500_000_000L; }

    /**
     * Sight's work without its hook, once a tick from the game's own thread: the game takes some
     * 2 to 6 percent off a zombie's alpha a frame, and the body only at nothing.
     */
    static void seen(java.util.List<?> zombies) throws ReflectiveOperationException {
        boolean any = false;
        for (Object z : zombies) {
            Class<?> c = z.getClass();
            if (!nearDrone(((Number) c.getMethod("getX").invoke(z)).doubleValue(),
                           ((Number) c.getMethod("getY").invoke(z)).doubleValue(),
                           ((Number) c.getMethod("getZ").invoke(z)).doubleValue())) continue;
            c.getMethod("setAlphaAndTarget", float.class).invoke(z, 1f);
            any = true;
        }
        if (any && ++sweeps == 60) Main.warn("Viewpoint has not put the drone's hooks in (live: "
                + (ctx != null && ctx.hooksLive()) + "), so zombies near the drone are kept in sight from the tick; "
                + "the main menu and back puts them in");
    }

    /** Well inside the picture, not at its edge: 3 to 25 squares off, within 30 degrees of the nose. */
    public static boolean inFrame(double x, double y) {
        if (!flying) return false;
        double east = x - droneSquareX(), north = droneSquareY() - y, d = Math.hypot(east, north);
        return d >= 3 && d <= 25 && Math.abs(quad.headingBearing(east, north)) <= 30;
    }

    /** Squares from the launch point, which is where the pilot stands. */
    public static double fromLaunch(double x, double y) { return Math.hypot(x - homeX, y - homeY); }

    /**
     * Read the calibration file again, right now. The wizard outside the game writes it while
     * the game is running, and this is what saves a restart after every change: run it, press
     * the button in the settings window, and the new channels and directions are live.
     */
    private static java.nio.file.Path zomboidFile(String file) {
        String home = System.getenv("ZOMBOID_FOLDER");
        return home != null && !home.isEmpty()
                ? java.nio.file.Paths.get(home, file)
                : java.nio.file.Paths.get(System.getProperty("user.home"), "Zomboid", file);
    }

    /** The device the pilot chose, kept for the next session. See Radio.pick. */
    public static void pickDevice(String pick) {
        radio.pick(pick);
        try {
            java.nio.file.Files.write(zomboidFile("fpv-device.cfg"),
                    radio.picked().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Throwable t) { Main.warn("cannot keep the device choice (" + t + ")"); }
    }

    private static void loadPick() {
        try {
            java.nio.file.Path p = zomboidFile("fpv-device.cfg");
            if (java.nio.file.Files.exists(p))
                radio.pick(new String(java.nio.file.Files.readAllBytes(p), java.nio.charset.StandardCharsets.UTF_8));
        } catch (Throwable t) { Main.warn("cannot read the device choice (" + t + ")"); }
    }

    public static String reloadCalibration() {
        try {
            java.nio.file.Path p = zomboidFile("fpv-radio.cfg");
            if (!java.nio.file.Files.exists(p)) return "no file at " + p;
            radio.load(new String(java.nio.file.Files.readAllBytes(p),
                    java.nio.charset.StandardCharsets.UTF_8));
            readSettings();          // the settings may force a channel on top of the file
            Main.info("calibration re-read from " + p);
            return "loaded: throttle ch" + (radio.chThrottle + 1) + ", roll ch" + (radio.chRoll + 1)
                    + ", pitch ch" + (radio.chPitch + 1) + ", yaw ch" + (radio.chYaw + 1);
        } catch (Throwable t) {
            Main.warn("cannot re-read the calibration (" + t + ")");
            return "failed: " + t;
        }
    }

    public static String mapText() {
        return "thr ch" + (radio.chThrottle + 1) + "  roll ch" + (radio.chRoll + 1)
                + "  pitch ch" + (radio.chPitch + 1) + "  yaw ch" + (radio.chYaw + 1);
    }

    /** For the settings window, which keeps working even when the game stops taking keys. */
    public static void toggleArm() { arm(!quad.armed); }

    public static String statusText() {
        if (!flying) return "put away";
        return (quad.armed ? "armed, " : "disarmed, ") + status;
    }

    /**
     * Why the sticks are not reaching the motors right now, and "" when they are.
     *
     * The chain has five places that can swallow a command and each of them used to say so only
     * by not doing anything. One sentence, in the order the frame checks them, is the difference
     * between "the mod is broken" and "the pack is flat".
     */
    static String blockReason() {
        if (!flying) return "the drone is put away";
        if (crashed) return "crashed - land and put it out again";
        if (signal <= 0) return "no video link";
        if (quad.soc() <= 0) return "pack empty";
        if (!quad.armed) {
            return armBlocked ? "disarmed by hand - move the throttle up, then down again"
                              : "disarmed - hold the throttle at the bottom to arm";
        }
        if (radio.binding >= 0) return "waiting for a stick to bind";
        return "";
    }

    /** Seconds into this flight, for stamping diagnostic lines next to the black box's rows. */
    static double flightTime() { return flightSeconds; }

    /** The wear since the last time this was asked, and none after. */
    static double takeWear() {
        double w = wear;
        wear = 0;
        return w;
    }

    /**
     * Give the camera back. The view is asked to return to whatever it was before the flight
     * first, and the hold is only let go a few frames later - drop it in the same breath and
     * Viewpoint stays in first person, which looks exactly like being stuck inside the drone.
     */
    private static void releaseCamera() {
        if (claim != null) { claim.close(); claim = null; }
        try { ctx.camera().look().stopFollowing(); } catch (Throwable ignored) { }
        if (viewLock != null && restoreFrames == 0) {
            ViewMode back = modeBefore == null ? ViewMode.ISOMETRIC : modeBefore;
            Main.info("view: the drone's camera let go, back to " + back);
            // Back to no 3D view at all is letting go and nothing more: after that there are no
            // frames to count the six on, and a hold never dropped kept the 3D view off for good.
            if (back == ViewMode.ISOMETRIC) { viewLock.close(); viewLock = null; return; }
            try { viewLock.request(back); } catch (Throwable t) { Main.warn("view restore: " + t); }
            restoreFrames = 6;
        }
    }

    private static void finishRestore(ViewState state) {
        if (restoreFrames > 0) {
            if (--restoreFrames == 0 && viewLock != null) { viewLock.close(); viewLock = null; }
            return;
        }
        modeBefore = state.mode();          // remember where to come back to
    }

    // ---- per frame, on Viewpoint's render thread

    private static ViewMode modeSeen;

    private static void onFrame(ViewState state) {
        frameAt = System.nanoTime();
        blindTicks = 0;
        try {
            CameraMotion.hold(seeing());
            CameraMotion.holdOverhead(viewLock != null);          // the goggles' view, not the overhead anchor
            // 06.12.2026: out of the bag the picture went far back before the drone's came.
            // That is Viewpoint's own switch to and from the isometric view; who asked for it shows here.
            // ponytail: a log line, not a fix; goes once the cause is known.
            if (state.mode() != modeSeen) {
                Main.info("view: " + modeSeen + " -> " + state.mode() + (flying ? ", flying" : "")
                        + ", eyes " + (eyesOn ? "on" : "off") + ", claim " + (claim != null ? "held" : "none")
                        + ", lock " + (viewLock != null ? "held" : "none") + ", before " + modeBefore);
                modeSeen = state.mode();
            }
            radio.poll();
            newRadio();
            // While a switch is being told what it is for, it is for nothing.
            if (radio.survey == null && radio.binding < 0) {
                toggleSwitch();
                payloadSwitch();
                dropSwitch();
                tiltFromKnob();
            } else if (radio.survey == null) {
                radio.fresh = true;
            }
            if (!flying) {
                firstPerson = false;        // the next flight starts not yet looking out of it
                releaseCamera();
                finishRestore(state);
                GamePad.mute(false);
                // A charge let go goes on falling when the goggles are off.
                long at = System.nanoTime();
                if (lastNs != 0) fallStep(Math.min(0.1, (at - lastNs) / 1e9));
                lastNs = at;
                return;
            }
            // Whether Viewpoint is looking out of the drone yet: the claim is held a few frames
            // before the view has gone over, and in those frames it was the pilot from behind.
            firstPerson = state.mode() == ViewMode.FIRST_PERSON;
            // Under OldPoint's overhead view the look is its orbit, and turning it spun the map.
            if (!eyesOn && !watch && claim == null) keepInSight(state);
            // The sticks fly the drone and nothing else while it is up.
            if (radio.connected()) GamePad.mute(true);

            long now = System.nanoTime();
            // A tenth of a second at most. What is under the drone and round it is known for one
            // storey and two squares, as of the last tick: through a hitch of a quarter second a
            // falling drone passed a whole storey between two looks, floor and all. Time stands
            // still for the rest of the hitch instead.
            double dt = lastNs == 0 ? 0 : Math.min(0.1, (now - lastNs) / 1e9);
            lastNs = now;
            frameDt = Math.max(1 / 240.0, Math.min(0.25, dt));

            if (wrecked) {
                flightSeconds += dt;
                shake *= Math.exp(-dt * 7);
                signal = 0;
                fallStep(dt);
                pose();
                if (flightSeconds - wreckedAt > DEAD_PICTURE) land();
                return;
            }
            if (selfArming && payload == 1 && charge.what().how() == Payload.IMPACT) payloadFromPilot(2);

            sticks();
            applyWind(dt);
            armOnThrottleDown();
            if (leaving) setArmed(false, "goggles off in the air");
            quad.step(dt);
            if (endlessPack) quad.mah = 0;
            shake *= Math.exp(-Math.min(0.25, dt) * 7);
            // The same quarter second the physics refuses to integrate past: a hitch while the
        // world streams in used to put thirty seconds on the flight clock while the drone
        // moved for a quarter of one, and the clock stayed wrong for the rest of the flight.
        flightSeconds += Math.min(0.25, dt);
            if (quad.armed) wear += Math.min(0.25, dt) * WEAR_A_MINUTE / 60;
            world(state);
            fallStep(dt);
            if (quad.soc() <= 0) { setArmed(false, "pack empty"); status = "pack empty"; }
            leaveStep();
            pose();
        } catch (Throwable t) {
            Main.error("frame", t);
            land();
        }
    }

    /**
     * The switch on the radio that takes you into the drone and back out. Flicked up it sets the
     * drone down in front of the pilot and the camera goes to it; flicked down it is put away.
     * The keyboard's F8 does the same thing and the two do not fight: whoever moves last wins.
     */
    /**
     * The charge's safety, read off the transmitter every frame.
     *
     * A latch, not an edge, so it is read as a state and applied as a state - the drone is
     * whatever the switch says it is. payload() ignores a value it already holds, so handing it
     * the same thing sixty times a second costs nothing and writes nothing.
     *
     * Three rules in six lines, and each is there for a reason the pilot gave:
     *  - with nothing hung, the switch means nothing at all. That is the multi-purpose control
     *    he asked for: the meaning comes from what is under the drone, not from the switch;
     *  - going live goes through payloadFromPilot, so the ten seconds and the three metres still
     *    apply. A switch must not be a way round a safety;
     *  - going back on safe is immediate and never refused. A safety that can be declined is
     *    not a safety.
     */
    private static void payloadSwitch() {
        // The bench's bomb looks after its own safety, whatever switch the pilot has or has not.
        if (selfArming) return;
        if (!radio.connected() || !payloadBound()) return;
        // A flick, so one nobody has touched yet is nothing; a latch is believed once it has moved.
        if (dropper && oneControl()) oneSwitch(radio.payloadOn());
        else if (radio.hasPayloadSource()) payloadLatch(radio.payloadOn());
    }

    private static boolean payloadBound() { return radio.chPayload >= 0 || radio.payloadButton > 0; }

    /** What the one under the drone is for: to be let go, or to go off with the drone. */
    static boolean dropper;

    /** A radio with nothing left to put the Drop on: the Payload switch is all there is. */
    static boolean oneControl() {
        return radio.chDrop < 0 && radio.dropButton <= 0
                || Radio.sameSource(radio.dropButton, radio.chDrop, radio.payloadButton, radio.chPayload);
    }

    private static Boolean oneWas;

    /**
     * One is off, three is let go, whatever hangs there: it is made live as it leaves, lit or
     * switched on. On the flick and not on the position: a switch left up at take-off would drop
     * it the moment the ten seconds were over.
     */
    static void oneSwitch(boolean up) {
        boolean moved = flying && oneWas != null && oneWas != up;
        oneWas = flying ? up : null;
        if (!moved || payload == 0) return;
        if (up && payloadFromPilot(2).isEmpty()) drop();
    }

    /**
     * Only in the air. On the ground flightSeconds and distance still hold the last flight's
     * numbers, so a latch left up used to make the charge live again the frame after land() had
     * made it safe, and the next flight then started live, past both safeties.
     */
    static void payloadLatch(boolean live) {
        // Live only on a flick made in the air: with no wait after take-off any more, a latch
        // left up would otherwise go live by itself the moment the drone is a tile away, and
        // the pilot asked for exactly that never to happen (18.12.2026).
        boolean flicked = flying && latchWas != null && !latchWas && live;
        latchWas = flying ? live : null;
        if (payload == 0) return;
        if (!live) payload(1);
        else if (flicked && payload != 2) payloadFromPilot(2);
    }

    private static Boolean latchWas;

    private static boolean dropWasOn;

    /**
     * The release, read off the transmitter the same way the goggles switch is.
     *
     * On the rising edge only. Held down it must not go on releasing, and flicked back it must
     * not release again - a charge let go is gone, and the one thing this must never do is go
     * off twice because a switch bounced.
     */
    private static void dropSwitch() {
        if (!radio.connected() || !radio.hasDropSource()) return;
        boolean on = radio.dropOn();
        if (on == dropWasOn) return;
        dropWasOn = on;
        // On the pilot's feet there is nothing to let go of, and a drone to be found.
        if (!flying) {
            if (on && parked) beep();
            return;
        }
        // One switch for the safety and the release is no safety at all: it would arm and drop
        // in the same flick. Refused, and the checks page says why.
        if (!selfArming
                && Radio.sameSource(radio.dropButton, radio.chDrop, radio.payloadButton, radio.chPayload)) return;
        if (on) dropOrLight();
    }

    /**
     * The Beeper: the drone that is lying somewhere says where. On a control that is already
     * there, because out of the goggles the ones that fly it do nothing.
     */
    private static volatile boolean beeping;
    static void beep() { if (parked && !flying) beeping = true; }

    /** Where to beep, "x,y,storeys", once for each time it was asked. */
    static String takeBeep() {
        if (!beeping) return "";
        beeping = false;
        return parked ? String.format(java.util.Locale.ROOT, "%.3f,%.3f,%.3f", parkedX, parkedY,
                parkedLevel + parkedUpM / LEVEL_M) : "";
    }

    /** The bench has one control for both: what has to be lit is lit first, and let go second. */
    /**
     * The keyboard's one trigger, the mouse button or F: a charge to let go is made live as it
     * leaves, as with the one-switch radio; a Kamikaze's goes live, and safe again. The ten seconds
     * and the three metres still hold - they are in payloadFromPilot.
     */
    static void fire() {
        if (!flying || payload == 0) return;
        if (!dropper) payloadFromPilot(payload == 2 ? 1 : 2);
        else if (payloadFromPilot(2).isEmpty()) drop();
    }

    static void dropOrLight() {
        int how = charge.what().how();
        if (selfArming && payload == 1 && (how == Payload.LIT || how == Payload.CLOCK)) payload(2);
        else drop();
    }

    /**
     * Did the pilot just flick it? The way back of a momentary button is not a second flick.
     *
     * Following the level instead made one press on the pilot's radio two commands: in the log
     * every "drone away" is followed by "drone out" 0.10 to 0.23 s later, which is a finger.
     * ponytail: a press held past FLICK_S counts twice; needs a per-binding "momentary" flag.
     */
    static final double FLICK_S = 0.7;

    static boolean flick(boolean on, double now) {
        if (on == toggleWasOn) return false;
        toggleWasOn = on;
        if (now - flickAt < FLICK_S) return false;
        flickAt = now;
        return true;
    }

    private static volatile boolean askedOut;
    private static volatile long luaSeen = System.nanoTime() - 10_000_000_000L;

    /** Whether the switch has asked for the drone since Lua last looked. */
    static boolean takeAsked() {
        boolean a = askedOut;
        askedOut = false;
        return a;
    }

    /** A radio found again says where its switches are, and nobody has moved them. */
    static void newRadio() {
        if (!radio.fresh) return;
        radio.fresh = false;
        toggleWasOn = radio.toggleOn();
        dropWasOn = radio.dropOn();
        armSwitchWas = null;
    }

    private static void toggleSwitch() {
        if (!radio.connected() || !radio.hasToggleSource()) return;
        if (!flick(radio.toggleOn(), System.nanoTime() / 1e9)) return;
        if (!flying) {
            // The pilot puts the goggles on first, and Lua is who can do that.
            if (System.nanoTime() - luaSeen < 1_000_000_000L) { askedOut = true; return; }
            // The same thing F8 does: a drone lying in the world is connected to, not replaced.
            if (parked) {
                resume();
                Main.info("toggle switch: back to the drone left at " + parkedAt());
                return;
            }
            if (!pilotKnown) { Main.warn("toggle: the pilot's place is not known yet"); return; }
            launch(pilotX, pilotY, pilotLevel, pilotYaw);
            Main.info("toggle switch: drone out");
        } else {
            leave();
            Main.info("toggle switch: " + (flying ? "goggles off when it is down" : "drone away"));
        }
    }

    /**
     * A three position switch, which is what most radios have spare. It either picks the flight
     * mode - down angle, middle acro, up 3D with the throttle counting from the centre - or it
     * steps the camera tilt through 25, 35 and 45 degrees, which is what the three settings of a
     * racing quad usually are. Which of the two is a setting.
     */
    private static void modeSwitch(int position) {
        if (modeSwitchPicksCamera) {
            quad.camAngle = position == 0 ? 25 : position == 1 ? 35 : 45;
            quad.mode3D = false;
            return;
        }
        quad.angleMode = position == 0;
        // 3D has to be asked for. In it the throttle counts from the centre of its travel, so
        // the bottom of the stick is full thrust the other way - switch it on without knowing
        // that and the drone bolts the moment it arms.
        quad.mode3D = allow3D && position == 2;
    }

    static void sticks() {
        // Off the hand it holds itself until the radio's throttle comes up to take it; on the keys
        // the easy flight below holds it anyway.
        if (handHold && radio.flies() && radio.throttle() < TAKE_THROTTLE && !crashed && signal > 0) {
            keyboard = false;
            easy.fly(quad, 0, 0, 0, frameDt);
            quad.stickYaw = 0;
            turnToPilot();
            return;
        }
        handHold = false;
        quad.yawDps = Double.NaN;                   // the stick, unless the keys below say otherwise
        if (radio.flies()) {
            keyboard = false;
            quad.stickRoll = radio.axis(radio.chRoll);
            quad.stickPitch = radio.axis(radio.chPitch);
            quad.stickYaw = radio.axis(radio.chYaw);
            // Through the profile's throttle curve: Mid, Expo, Limit (08.12.2026). Arming
            // still reads the stick itself - a limit must not make a raised stick look idle.
            quad.throttle = quad.rates.throttle(radio.throttle());
            // Only let the radio hold arming and the mode if it really sends them; a four axis
            // radio with its switches unmapped would otherwise keep the drone disarmed for good.
            // The switch commands arming, but through the same guard the keys use, so a switch
            // cannot arm a quad with the throttle up either.
            if (radio.hasArmSource() && !crashed) {
                boolean want = radio.armOn();
                // Only on the flick. A switch position is news when it changes and at no other
                // time - see armSwitchWas. The first look of a flight only remembers it, so
                // wherever the switch happens to be resting is not read as a command.
                if (armSwitchWas != null && want != armSwitchWas) arm(want);
                armSwitchWas = want;
            }
            if (radio.hasModeSource()) modeSwitch(radio.modePos());
        } else {
            keyboard = true;
            easy.fly(quad, kbPitch, kbRoll, kbThrottle, frameDt);
            quad.stickYaw = kbYaw;
            quad.yawDps = quad.rates.dps(2, kbYaw) + mouseTurn(mouseDX(), frameDt);
        }
        turnToPilot();
        if (crashed || signal <= 0) {
            setArmed(false, crashed ? "crashed" : "no signal");
            quad.throttle = 0;
        }
        if (signal <= 0) {
            status = "no signal";
            if (!saidLost && !wrecked) Main.info("video link lost: " + whereNow());
        }
        saidLost = signal <= 0;
    }

    /**
     * How much world is left in front of the drone, 1 down to 0 at the edge of it.
     *
     * This is the black screen. The game keeps the world around the player and nowhere else -
     * Viewpoint says so in the log at startup, "chunk grid 19 x 19, the near world reaches 72
     * squares" - and our radio was good for four hundred. So the drone flew out of the world
     * five times further than the world went, and the picture simply stopped: black, with a
     * straight diagonal edge to it, because the loaded area is a rectangle of squares and a
     * rectangle of squares seen from the game's angle is a diamond.
     *
     * A hard stop at a number would be wrong in both directions - the grid is a setting, and a
     * machine that streams further deserves to fly further. So instead the drone feels for the
     * edge: the ground is asked about at a few distances further out along the line it is
     * flying away on, and the first place the game has nothing to say is the edge. Then the
     * link fades on the way to it, which is the FPV answer anyway - you lose the picture before
     * you lose the drone, and you turn round because the picture told you to.
     *
     * The feeling is done in Lua, on the game's own squares (FPV_OSD.lua, pushSolidMap): an
     * unloaded square is nil there. It used to be Viewpoint's terrain height, which on the maintainer's
     * world on 04.12.2026 knew nothing sixteen squares out, and the link sat at 25 % next to the
     * pilot.
     */
    static volatile double worldLeft = 1;

    /**
     * How much of the way to close a gap this call, for a smoothing that takes `seconds`.
     *
     * Against the wall clock, so the same number means the same speed on every machine.
     */
    /**
     * Each smoothing keeps its own clock, and that is the whole point of the array.
     *
     * One shared timestamp was the bug: two of these are called at different moments in the
     * same frame, and whichever ran second measured the time since the first ran - a few
     * microseconds - so it moved a few millionths of the way to where it was going and sat
     * there. On screen the link read a steady ninety per cent whatever the drone did, which
     * looks exactly like a number that is loading rather than a number that is measuring.
     */
    private static final long[] easedAt = new long[4];

    static final int EASE_WALLS = 0;
    static final int EASE_EYES = 1;

    private static double easing(int who, double seconds) {
        long now = System.nanoTime();
        double dt = easedAt[who] == 0 ? 1.0 / 60 : (now - easedAt[who]) / 1e9;
        easedAt[who] = now;
        return Math.max(0.0, Math.min(1.0, dt / Math.max(0.01, seconds)));
    }

    /** Ground, obstacles, and how far the radio still reaches. */
    private static void world(ViewState state) {
        double gx = homeX + quad.pos[0];
        double gy = homeY - quad.pos[1];
        double level = homeZ + quad.pos[2] / LEVEL_M;

        // An analog link fades with distance, and the game only keeps the world around the
        // player loaded anyway, so this is a fence as much as it is flavour.
        double dx = gx - pilotX, dy = gy - pilotY, dz = (level - pilotLevel) * LEVEL_M;
        distance = Math.sqrt(dx * dx + dy * dy + dz * dz);

        // The pilot, in the flight model's axes - east, north - from where the camera looks:
        // up when it faces them. Right overhead there is no direction, and the last one stands.
        double toPilot = quad.headingBearing(-dx, dy);
        if (!Double.isNaN(toPilot)) homeDeg = toPilot;

        // And the wind, the same way: where it is pushing, drawn on the picture the pilot has
        // rather than on a compass they cannot see. The mean is used and not the gusts, so the
        // arrow says which way to lean instead of shivering. Indoors the mean is nearly
        // nothing and the bearing is undefined, so the last direction stands - which is the
        // honest reading for a drone in a room: the wind is still out there.
        double windOnScreen = quad.screenBearing(quad.windMean[0], quad.windMean[1], 0);
        if (!Double.isNaN(windOnScreen)) windDeg = windOnScreen;
        topKph = Math.max(topKph, quad.groundSpeed() * 3.6);
        // Distance, and then what is in the way. Each wall between the two antennas costs
        // about a quarter of what is left - a figure that sounds mild and is not, because
        // three of them in a row leave well under half. This is why a drone that was fine a
        // moment ago goes to pieces the instant it slips behind a building.
        double reach = Math.max(0, Math.min(1, 1.15 - distance / rangeM));
        double throughWalls = Math.max(WALLS_FLOOR, Math.pow(wallLoss, wallsSeen));
        signal = reach * Math.max(0, Math.min(1, worldLeft)) * throughWalls;

        OptionalDouble ground = state.terrainHeight(gx, gy);
        double altM = homeZ * LEVEL_M + quad.pos[2];
        // A table top or a rail the model pack drew is a floor from above and a ceiling from below.
        double[] shaped = meshLevels(gx, gy, altM);
        double ceiling = Math.min(ceilingM, shaped[1]);
        // Whichever is higher: the ground under the building, or the floor of the storey the
        // drone is actually in.
        double underneath = floorUnder(Math.max(floorAtM, shaped[0]),
                ground.isPresent() ? ground.getAsDouble() * LEVEL_M : -9999,
                lastFloorM, frameDt, altBeforeM);
        altBeforeM = altM;
        // And the step of a staircase, if the drone is over one: a ramp is floor, and this is
        // where its floor is. Only the drone's own square counts - the step beside it is not
        // under it, and a drone lifted by the staircase in the next room would be a ghost.

        if (underneath < -9000) {
            // Out past what the game has streamed in there is no ground to know about, so there
            // is nothing to hit. Taking the launch height as the floor instead - which is what
            // this did - dropped an invisible slab under the drone the moment it flew out of
            // the loaded squares, and it crashed into thin air.
            quad.clearance = Double.POSITIVE_INFINITY;
            quad.overhead = Double.POSITIVE_INFINITY;
            onGround = false;                  // nothing out here to be on
            if (!crashed) status = quad.armed ? (quad.angleMode ? "angle" : "acro") : "falling";
            // Out here there is no floor, but there are still walls, and the drone is still
            // told what it hit. This used to skip the reset below and ask with a three-slot
            // array, so the last hit was reported for ever and glass could not be broken -
            // and the branch is not rare: it is taken every time the drone flies past what
            // the game has streamed in, which the radio link deliberately allows.
            ruleOnWhatWasSeen();
            walls();
            return;
        }
        double belly = quad.belly();
        boolean wasInSnow = snow.in();
        double floorM = snow.holds(underneath, altM - belly,
                Math.sqrt(quad.vel[0] * quad.vel[0] + quad.vel[1] * quad.vel[1] + quad.vel[2] * quad.vel[2]));
        if (snow.in()) {
            double keep = snow.keeps(frameDt);
            quad.vel[0] *= keep; quad.vel[1] *= keep;
            if (quad.vel[2] < 0) quad.vel[2] *= keep;
            // Propellers in it throw it about, and what they throw melts on the motors.
            if (quad.armed) quad.wet = Math.min(1, quad.wet + frameDt * 0.012);
            if (!wasInSnow) tracks.add(String.format(java.util.Locale.ROOT, "%d,%d",
                    (int) Math.floor(gx), (int) Math.floor(gy)));
        }
        quad.clearance = altM - floorM;        // the flight model floats it near the ground
        if (altM <= floorM + belly) {
            // Snow is the softest thing there is to come down in.
            boolean hard = !snow.in() && (quad.vel[2] < -3.0 || quad.groundSpeed() > 6.0);
            double fell = Math.hypot(quad.vel[2], quad.groundSpeed());
            if (hard && quad.armed) crash("hit the ground", fell);
            else if (hard && !onGround && !noCrash) wear += blow(fell);     // motors off, and down it came

            // A floor can be stood on. It cannot pick the drone up and carry it.
            //
            // Lifting the drone to wherever the floor now is was fine while a floor was a
            // storey: it only ever arrived from below, as the drone came down onto it. A
            // staircase arrives from the side - fly at the third step of a flight and the
            // surface under you is suddenly a metre and a half up - and lifting it there in
            // one frame is the teleport the pilot saw. Beyond a stride's worth the drone is
            // put back where it came from, the way a wall would, and then allowed to rise out
            // at a speed that can be watched. Up stays free, so nothing can be trapped.
            // Which of the two it is: the drone came down through the floor, or the floor
            // came up at the drone. Only the second one is a staircase, and only the second
            // one may push back - this branch used to take both, and a fast dive to the
            // ground is exactly the first: at thirty metres a second the drone is half a
            // metre under the floor the frame it arrives, which looked like a wall arriving
            // and yanked it back by the collar. That is the "near the ground something is
            // off" of a pilot who flies low and fast, and it was mine.
            double lift = (floorM + belly) - altM;
            boolean cameUpAtIt = floorM - lastFloorM > 0.35;
            if (lift > 0.35 && cameUpAtIt) {
                if (quad.armed && quad.groundSpeed() > 2.0) crash("flew into the steps", quad.groundSpeed());
                quad.pos[0] = prevGx - homeX;
                quad.pos[1] = homeY - prevGy;
                quad.vel[0] *= 0.1;
                quad.vel[1] *= 0.1;
                // A glide, not a shove. This is a safety net and nothing else now: Lua never
                // offers a floor more than a stride over the drone, so the only way to be
                // deep under one is a hitch in the frame rate. At four metres a second the
                // net was itself the complaint - "it still pushes me up".
                quad.pos[2] += Math.min(lift, 1.2 * frameDt);
            } else {
                quad.pos[2] += lift;
            }
            if (quad.vel[2] < 0) quad.vel[2] = 0;
            // Once a touch, not once a frame. A flight spent low over a street reported
            // eight hundred and seventy one "touches" for about thirty seconds of skimming,
            // which is the frame rate wearing a different hat - and a summary that counts
            // frames and calls them touches is a document that lies.
            if (!onGround) {
                groundings++;
                if (quad.armed && !snow.in()) quad.strike();
            }
            onGround = true;
            // Skimming is not landing.
            //
            // This used to take nine tenths of the horizontal speed every frame the drone was
            // within four centimetres of the floor, and a flight spent low over a street
            // touched seventy six times - so it could never get past about fifty. A quad
            // brushing the ground scrubs a little and keeps going; only one that has actually
            // stopped flying slides to a halt, and that is what the throttle tells us.
            // On its back or its side with a stick pushed over: that is the pilot flipping it
            // upright, and the sticks are his whatever the throttle says.
            boolean flipping = quad.armed && quad.bodyAxis(2)[2] < 0.7
                    && Math.max(Math.abs(quad.stickRoll), Math.abs(quad.stickPitch)) > 0.5;
            boolean resting = !flipping && (!quad.armed || quad.throttle < 0.08);
            if (resting) { quad.vel[0] *= 0.1; quad.vel[1] *= 0.1; quad.settle(frameDt); }
            else quad.touch(frameDt);
            if (resting) quad.rate[0] = quad.rate[1] = quad.rate[2] = 0;
            if (!crashed) status = quad.armed ? "idling on the ground" : "landed";
        } else {
            onGround = false;
            if (!crashed) status = quad.armed ? (quad.angleMode ? "angle" : "acro") : "falling";
        }

        // The ceiling. Without this a drone flown up inside a house left through the roof, and
        // the floor above was the only thing that could ever have stopped it. Treated like the
        // ground upside down: put back under it, the climb taken off, and called a crash only
        // if it arrived hard - a quad brushing a ceiling indoors is an everyday thing.
        double roof = ceiling - 0.12;
        if (altM > roof) {
            if (quad.vel[2] > 2.5 && quad.armed) crash("hit the ceiling", quad.vel[2]);
            quad.pos[2] -= altM - roof;
            altM = roof;
            quad.clearance = altM - floorM;
            if (quad.vel[2] > 0) quad.vel[2] = 0;
            quad.vel[0] *= 0.97; quad.vel[1] *= 0.97;
        }
        quad.overhead = ceiling < 9000 ? ceiling - altM : Double.POSITIVE_INFINITY;   // it sucks up under one

        // What the facts mean at the height the drone is at this instant.
        ruleOnWhatWasSeen();

        walls();

        lastFloorM = floorM;

        // The black box. It decides for itself how often to take a row, so this costs one
        // comparison a frame when it is off and one more when it is on.
        Facts f = seen;
        Recorder.row(flightSeconds, quad, gx, gy, level, signal, (int) Math.round(wallsSeen),
                     String.format(java.util.Locale.ROOT, "%.2f,%.2f,%02x,%.2f",
                                   ceilingM, floorAtM, f.squares()[SQUARES / 2],
                                   f.tops()[SQUARES / 2]),
                     status);
    }

    /**
     * A wall, a window, a tree: hit when the airframe reaches it, not when its centre does.
     *
     * More than once a frame. Being pushed out of one wall moves the drone, and that move used to
     * be nobody's business: into a corner at speed both walls were crossed in the same frame, one
     * was answered, and by the next frame the drone had started from beyond the other.
     *
     * Armed or not: a drone falling with its motors off is stopped by a wall like any other.
     */
    static void walls() {
        hitX = Integer.MIN_VALUE; hitY = Integer.MIN_VALUE; hitKph = 0;
        smashed = false;
        forgetHoles(frameDt);
        for (int hop = 0; hop < 4; hop++) {
            double gx = homeX + quad.pos[0], gy = homeY - quad.pos[1];
            double[] push = new double[7];
            if (!solidPush(prevGx, prevGy, gx, gy, push)) break;
            if (push[2] < 1e-9) break;
            // The far square of the edge that was hit, for whoever wants to say where.
            int ex = (int) push[4], ey = (int) push[5];
            if (push[6] == 0) { hitX = ex; hitY = push[1] > 0 ? ey - 1 : ey; }
            else if (push[6] == 1) { hitX = push[0] > 0 ? ex - 1 : ex; hitY = ey; }
            else { hitX = (int) Math.floor(gx); hitY = (int) Math.floor(gy); }
            hitKph = Math.max(hitKph, quad.groundSpeed() * 3.6);

            // Glass, hit hard enough: through it, not stopped by it.
            //
            // The speed that counts is the speed into the pane, not over the ground - skimming
            // the front of a house at eighty is not hitting the window at eighty. And going
            // through costs: the glass and its frame take about a third of the speed with them,
            // so breaking in is a decision rather than a free doorway.
            //
            // The pane that was crossed, by name, into a list Lua empties. It used to be "the
            // square the drone is in now and the one behind it", worked out after the crossing:
            // eleven panes in the pilot's log, eight of them looked for one square too far on.
            double into = intoSpeed(quad.vel, push);
            if (hitGlass(push) && breaksGlass(quad.mass, into)) {
                hitKph = into * 3.6;
                quad.vel[0] *= 0.68; quad.vel[1] *= 0.68; quad.vel[2] *= 0.68;
                shake = 1;
                smashed = true;
                smash(push, homeZ + quad.pos[2] / LEVEL_M);
                status = "through the glass";
                Recorder.event(flightSeconds, "glass", String.format(java.util.Locale.ROOT,
                        "through a pane at %.0f km/h, %d %d side %d", hitKph, ex, ey, (int) push[6]));
            } else {
                hitSolid(push);
            }
        }
        carHits();
        prevGx = homeX + quad.pos[0]; prevGy = homeY - quad.pos[1];
    }

    // ---- cars

    /**
     * The cars near the drone, as Lua saw them this tick: centre x, y and heading x, y in
     * squares (y south), half width, half length, base and roof in metres over the world, and
     * velocity x, y in m/s. A car is not on the square map - it is a box turned by its heading
     * and moving - so it is asked about on its own (27.11.2026: "to crash into a car; a car
     * with a player in it knocks the drone down").
     */
    private static double[][] cars = new double[0][];

    static synchronized void cars(String s) {
        java.util.ArrayList<double[]> got = new java.util.ArrayList<>();
        for (String one : (s == null ? "" : s).split(";")) {
            String[] f = one.split(",");
            if (f.length != 10) continue;
            double[] c = new double[10];
            try { for (int i = 0; i < 10; i++) c[i] = Double.parseDouble(f[i]); }
            catch (NumberFormatException e) { continue; }
            got.add(c);
        }
        cars = got.toArray(new double[0][]);
    }

    /**
     * How far an airframe of radius r is into a car and which way is out: {nx, ny, nz, depth},
     * with nx, ny in squares (y south), or null when it is clear. Out by the shortest way - over
     * the roof, off the nose or tail, or off a side.
     */
    static double[] carPush(double gx, double gy, double altM, double r, double[] c) {
        double dx = gx - c[0], dy = gy - c[1];
        double along = dx * c[2] + dy * c[3];
        double across = -dx * c[3] + dy * c[2];
        double up = altM - c[6];
        double pa = c[5] + r - Math.abs(along), pc = c[4] + r - Math.abs(across);
        double pt = c[7] - c[6] + r - up;
        if (pa <= 0 || pc <= 0 || pt <= 0 || up < -r) return null;
        if (pt <= pa && pt <= pc) return new double[] {0, 0, 1, pt};
        if (pa <= pc) {
            double sa = along < 0 ? -1 : 1;
            return new double[] {c[2] * sa, c[3] * sa, 0, pa};
        }
        double sc = across < 0 ? -1 : 1;
        return new double[] {-c[3] * sc, c[2] * sc, 0, pc};
    }

    /**
     * Out of every car it is in. What counts is the speed between the two: flying into a
     * parked car is a wall, a car driven into the drone throws it with the car's speed and that
     * is a crash, and the roof is somewhere to land.
     */
    static void carHits() {
        for (double[] c : cars) {
            double gx = homeX + quad.pos[0], gy = homeY - quad.pos[1];
            double[] p = carPush(gx, gy, homeZ * LEVEL_M + quad.pos[2], hitRadius, c);
            if (p == null) continue;
            // The map counts y southwards, the flight model northwards.
            double nx = p[0], ny = -p[1], nz = p[2];
            double cvx = c[8], cvy = -c[9];
            quad.pos[0] += nx * p[3]; quad.pos[1] += ny * p[3]; quad.pos[2] += nz * p[3];
            double into = (quad.vel[0] - cvx) * nx + (quad.vel[1] - cvy) * ny + quad.vel[2] * nz;
            if (into >= 0) continue;
            quad.vel[0] -= nx * into * 1.2;
            quad.vel[1] -= ny * into * 1.2;
            quad.vel[2] -= nz * into * 1.2;
            if (nz > 0) {
                // On the roof it rides along, the way anything set on a car does.
                quad.vel[0] = cvx + (quad.vel[0] - cvx) * 0.85;
                quad.vel[1] = cvy + (quad.vel[1] - cvy) * 0.85;
                if (-into > 2.5 && quad.armed) crash("came down on a car", -into);
                else if (!crashed) status = "on a car";
                continue;
            }
            boolean drivenAtIt = cvx * nx + cvy * ny > 8 / 3.6;
            if (drivenAtIt) crash("hit by a car", -into);
            else if (-into > 4.0) crash("hit a car", -into);
            else if (!crashed) status = "scraped a car";
        }
    }

    /**
     * Push the drone back out of whatever it has reached into, and take away only the speed that
     * was going into it.
     *
     * Killing all of the speed instead - which is what this used to do - meant that a drone
     * resting against a wall had its velocity wiped every frame: full throttle and it would not
     * budge, which is no way to turn round a post. Now it slides along what it is touching, the
     * way a quad brushing a wall does, and bleeds a little speed into the scrape.
     */
    static void hitSolid(double[] push) {
        double nx = push[0], ny = push[1], depth = push[2];
        // The map counts y southwards, the flight model northwards.
        double fx = nx, fy = -ny;
        quad.pos[0] += fx * depth;
        quad.pos[1] += fy * depth;
        double into = quad.vel[0] * fx + quad.vel[1] * fy;
        if (into < 0) {                                  // only when it is still going in
            scrubs++;
            quad.vel[0] -= fx * into * 1.2;              // stop it, with a fifth of it back
            quad.vel[1] -= fy * into * 1.2;
            // And a scrape along the surface, as hard as the hit was. It was 15 per cent of the
            // speed every frame it touched: held against a wall at an angle that is nothing left
            // in a second, and the drone stuck in walls and corners instead of sliding off them
            // (09.12.2026: "sometimes I get stuck in walls"). Friction goes with how hard it is
            // pressed, so a brush keeps its way and a crash still loses it.
            double ax = quad.vel[0] - fx * (quad.vel[0] * fx + quad.vel[1] * fy);
            double ay = quad.vel[1] - fy * (quad.vel[0] * fx + quad.vel[1] * fy);
            double along = Math.hypot(ax, ay);
            if (along > 1e-9) {
                double keep = Math.max(0, along - WALL_GRIP * -into) / along;
                quad.vel[0] -= ax * (1 - keep);
                quad.vel[1] -= ay * (1 - keep);
            }

            // Hard enough to break something, or just a brush?
            //
            // The ground has had a threshold since the beginning and so has the ceiling, and
            // walls had none: a tenth of a metre a second into a doorframe ended the flight.
            // Nudging a wall while turning round a post is the most ordinary thing a quad does
            // indoors, and it is the reason to fly a small one inside at all. Four metres a
            // second into a wall is a real crash; below that it is a scrape and a story.
            if (-into > 4.0) crash("hit something solid", -into);
            else if (!crashed) status = "scraped a wall";
        }
    }

    /** How much of the speed into a wall is taken off the speed along it: a scrape, not glue. */
    static final double WALL_GRIP = 0.4;

    // ---- what goes off

    private static final java.util.ArrayDeque<String> booms = new java.util.ArrayDeque<>();

    /** An explosion, in squares, squares and metres over the world. Lua makes it happen. */
    /** Added to a kind: not going off, only lying there. */
    static final int THING = 100;

    /** How hot it is where the drone is, over the air: 0 nowhere near a fire, 1 in it. */
    public static void fire(double near) {
        quad.fireC = 250 * Math.max(0, Math.min(1, Double.isFinite(near) ? near : 0));
    }

    private static void boom(double x, double y, double altM, int kind, String why) {
        synchronized (booms) {
            booms.add(String.format(java.util.Locale.ROOT, "%.3f,%.3f,%.3f,%d", x, y, altM / LEVEL_M, kind));
            while (booms.size() > 16) booms.poll();
        }
        if (kind > THING || Payload.of(kind).how() == Payload.ALARM) return;
        double near = Math.sqrt(Math.pow(x - droneSquareX(), 2) + Math.pow(y - droneSquareY(), 2)
                + Math.pow(altM - droneAltM(), 2));
        if (flying && near < 20) shake = Math.max(shake, 1 - near / 20);
        Recorder.event(flightSeconds, "boom", String.format(java.util.Locale.ROOT,
                "at %.1f %.1f %.1f m: %s, %s", x, y, altM, Payload.of(kind).name(), why));
    }

    /** "x,y,storeys,kind;" for everything that went off or rang since Lua last asked. */
    static String takeBooms() {
        synchronized (booms) {
            if (booms.isEmpty()) return "";
            String all = String.join(";", booms) + ";";
            booms.clear();
            return all;
        }
    }

    /** It went off and took the drone with it: this many seconds of dead picture, and it is over. */
    private static final double DEAD_PICTURE = 1.2;
    private static boolean wrecked;
    private static double wreckedAt;

    /**
     * A live Payload flown into something. There is no drone after this: nothing lies on the floor
     * and nothing can be flown from there.
     */
    private static void blowUp(String why) {
        int kind = charge.kind;
        payload = 0;
        charge.clear();
        wrecked = true;
        wreckedAt = flightSeconds;
        setArmed(false, "it blew up");
        quad.vel[0] = quad.vel[1] = quad.vel[2] = 0;
        signal = 0;
        status = "no signal";
        boom(droneSquareX(), droneSquareY(), droneAltM(), kind, "the drone, " + why);
        Main.info("the drone blew up: " + why + ", " + whereNow());
    }

    /** The bench: a fresh drone at the pilot's place with a Payload that makes itself live. */
    private static boolean selfArming;
    static synchronized void bomber() {
        if (flying || !pilotKnown) return;
        parked = false;
        carried = false;
        fresh(pilotX, pilotY, pilotLevel, pilotYaw);
        freshPack();
        payload = 0;
        charge.clear();
        payload(1);
        selfArming = !(radio.connected() && payloadBound());
        oneWas = null;
        Main.info("bench: out with a Payload");
    }

    static final Snow snow = new Snow();
    private static final java.util.concurrent.ConcurrentLinkedQueue<String> tracks =
            new java.util.concurrent.ConcurrentLinkedQueue<>();

    /** "x,y;" for every square it has come down into the snow of, since Lua last asked. */
    static String takeTracks() {
        StringBuilder b = new StringBuilder();
        for (String t; (t = tracks.poll()) != null; ) b.append(t).append(';');
        return b.toString();
    }

    private static void crash(String why, double mps) {
        if (payload == 2 && flying && !wrecked && charge.knocked()) {
            goesOffAboard(why);
            if (wrecked) return;
        }
        Recorder.event(flightSeconds, noCrash ? "bump" : "crash", why + " at "
                + Math.round(quad.groundSpeed() * 3.6) + " km/h");
        // Stopping the drone is the caller's business - hitSolid pushes it out and takes away
        // the speed going into the wall, the ground does its own thing - because wiping all of
        // the velocity here left a drone against a wall unable to move at full throttle.
        if (noCrash) { status = "bumped: " + why; return; }
        if (crashed) return;
        crashed = true;
        wear += blow(mps);
        // What is taped on stays on: a safe charge went into nothing here, out of the pilot's bag.
        setArmed(false, "the drone was put away");
        status = "crashed: " + why;
        Main.info(status + ", " + whereNow());
    }

    /**
     * The camera's tilt from a knob, when the pilot has one to spare.
     *
     * A real set runs the camera's servo off a pot or a slider, and pilots use it constantly:
     * down to look at what is underneath, up to lie the quad over and go. The arrows still
     * work; this is simply the way it is done when there is a spare channel, and the pilot
     * said two of his were sitting idle.
     */
    private static void tiltFromKnob() {
        if (radio.chTilt < 0) return;
        double u = (radio.axis(radio.chTilt) + 1) * 0.5;        // -1..1 of travel to 0..1
        if (!Double.isFinite(u)) return;
        quad.camAngle = Math.max(0, Math.min(60, u * 60));       // level to steeply up
    }

    private static boolean watch;
    /**
     * Whether the pilot's goggles are down. A drone thrown or set down first hangs in the air
     * while the character still looks out of their own eyes, and the picture goes to the drone
     * when the goggles come down (27.11.2026: take it out, throw it, goggles, radio, camera).
     */
    private static volatile boolean eyesOn = true;
    /** Viewpoint's view is first person this frame: see onFrame. */
    private static volatile boolean firstPerson;
    static void eyes(boolean on) { eyesOn = on; }

    /**
     * Flying without the goggles, the pilot's own eyes keep the drone in the middle of the
     * picture (08.12.2026: both hands are on the radio, the mouse cannot follow it too).
     * Viewpoint's look is turned by the gap, a fifth of a second to close it, so the view swings
     * after the drone the way a head does and the mouse can still be used against it.
     */
    private static void keepInSight(ViewState state) {
        try {
            var e = state.eye();
            double[] gap = lookGap(e.x(), e.y(), e.z(), e.yaw(), e.pitch(),
                    homeX + quad.pos[0], homeY - quad.pos[1], homeZ + quad.pos[2] / LEVEL_M);
            if (gap == null) return;
            double k = easing(EASE_EYES, 0.2);
            ctx.camera().look().turn(gap[0] * k, gap[1] * k);
        } catch (Throwable t) {
            Main.warn("keep in sight: " + t);
        }
    }

    /**
     * How far to turn from where the eyes look to look at a point: {yaw, pitch} in degrees,
     * Viewpoint's way round (yaw grows towards the game's +y, pitch up). Positions are the
     * game's: squares east and south, and levels. Null closer than half a metre, where there is
     * no direction to look in.
     */
    static double[] lookGap(double ex, double ey, double ez, double yaw, double pitch,
                            double tx, double ty, double tz) {
        double dx = tx - ex, dy = ty - ey, dz = (tz - ez) * LEVEL_M;
        double flat = Math.hypot(dx, dy);
        if (Math.hypot(flat, dz) < 0.5) return null;
        double turn = Math.toDegrees(Math.atan2(dy, dx)) - yaw;
        turn = ((turn % 360) + 540) % 360 - 180;
        return new double[]{ turn, Math.toDegrees(Math.atan2(dz, flat)) - pitch };
    }

    /** The bench's view from outside: the camera stays the player's and the drone is looked at. */
    static void watch(boolean on) { watch = on; }
    static boolean watching() { return watch; }

    /**
     * The picture is the drone's own camera: goggles down and the view gone over to it. The lens,
     * the analogue picture and the props in front of the lens belong to this and to nothing before
     * it (08.12.2026: out of the bag the lens bent the pilot's own view first, then the props
     * hung in the pilot's head, and only then was the drone standing on the floor). Until then the
     * drone is a thing on the floor, seen from outside like any other.
     */
    static boolean seeing() { return !watch && eyesOn && firstPerson && claim != null && claim.held(); }

    private static void pose() {
        if (watch || !eyesOn) {
            if (!watch && viewLock == null && CameraMotion.overheadOn()) { anchorOverhead(); return; }
            if (claim != null) { restoreFrames = 0; releaseCamera(); }
            return;
        }
        // Goggles down from under OldPoint's view: that claim was only an anchor, start over.
        if (claim != null && viewLock == null) { claim.close(); claim = null; }
        if (claim == null) {
            claim = ctx.camera().claim(physicalCamera);
            Main.info("view: the drone's camera taken, view lock " + (viewLock != null ? "held" : "new"));
            // Going out again before the view has finished going back - six frames - used to ask
            // for a second view claim while the first was still open, which Viewpoint refuses.
            // The one we already hold is simply pointed back into the goggles instead.
            restoreFrames = 0;
            if (viewLock == null) viewLock = ctx.camera().view().request(ViewMode.FIRST_PERSON);
            else viewLock.request(ViewMode.FIRST_PERSON);

            // Take the mouse out of it for as long as the goggles are on.
            //
            // A pilot in goggles is standing still with their eyes shut, and the mouse is not
            // their head - it is the radio that flies the drone. This used to be done by setting
            // the look back to where the pilot was facing, once every frame, and that is a tug
            // of war rather than a fix: the mouse turned the head, the next frame put it back,
            // and the picture pulled towards one direction the whole time, which is exactly what
            // it looked like. Viewpoint has the two things that actually say it - hold the look
            // where it is, and take the cursor - so say it once and let go of it on landing.
            try { ctx.camera().look().follow(homeYaw, 0); } catch (Throwable t) {
                Main.warn("look follow: " + t);
            }
            // No cursor claim. Claiming the cursor is how an addon says "I want the mouse
            // pointer" - for its own interface - so it put an arrow in the middle of the
            // goggles. Holding the look is the whole of what was wanted: the mouse then moves
            // nothing, which is the point, and the pointer stays hidden as the game left it.
        }
        if (!claim.held()) { status = "camera taken by something else"; return; }

        // The camera is not in the middle of the airframe.
        //
        // On a real quad it sits on the nose, a few centimetres above the plate, and that is
        // not a detail: resting on the ground the airframe's centre is four centimetres up,
        // which puts the lens level with the floor it is standing on, and you see under the
        // texture. Raised along the body's own up, it looks right standing still and stays
        // right inverted, where "up" is somewhere else entirely.
        double[] up = quad.camUp();
        double rise = 0.055;

        // And the shake, if something has just been broken. Two notes well apart in frequency
        // and nothing random: a jolt wants to look like a frame ringing, not like noise, and a
        // random number here would also make the same flight look different every replay.
        double sh = shake * shake;
        double t = flightSeconds;
        claim.pose(homeX + quad.pos[0] + up[0] * rise,
                   homeY - (quad.pos[1] + up[1] * rise),
                   homeZ + (quad.pos[2] + up[2] * rise) / LEVEL_M,
                   quad.vpYaw() + Math.sin(t * 71) * 3.4 * sh,
                   quad.vpPitch() + Math.sin(t * 97 + 1.3) * 2.6 * sh,
                   quad.vpRoll() + Math.sin(t * 53 + 2.1) * 6.0 * sh).fov(Fisheye.verticalFov());
    }

    /**
     * Flown without the goggles under OldPoint's overhead view, the drone in the middle of it
     * (11.12.2026: "so that it is in the centre in OldPoint mode"). OldPoint hangs its camera off
     * Viewpoint's eye - CameraDrawing.position is Frame.eye plus its own orbit - so holding a
     * camera at the drone moves the whole overhead view onto it, and OldPoint still has the
     * angle, the height and the cut-away. No view lock: first person would take it down.
     */
    private static void anchorOverhead() {
        if (claim == null) {
            claim = ctx.camera().claim(physicalCamera);
            Main.info("view: OldPoint's overhead view hung over the drone");
        }
        if (!claim.held()) return;
        claim.pose(homeX + quad.pos[0], homeY - quad.pos[1], homeZ + quad.pos[2] / LEVEL_M,
                   quad.vpYaw(), 0, 0);
    }

    // ---- telemetry for the OSD (FPV_OSD.lua names the fields in this order)

    public static String telemetry() {
        StringBuilder b = new StringBuilder();
        add(b, "flying", flying ? 1 : 0);
        add(b, "armed", quad.armed ? 1 : 0);
        add(b, "crashed", crashed ? 1 : 0);
        add(b, "angle", quad.mode3D ? 2 : (quad.angleMode ? 1 : 0));
        add(b, "alt", quad.pos[2]);                       // height above the launch point, m
        add(b, "vspd", quad.vel[2]);                       // climb, m/s
        add(b, "kph", quad.groundSpeed() * 3.6);          // km/h
        add(b, "roll", quad.shownRoll());     // what the picture is doing, not what Viewpoint is told
        add(b, "pitch", quad.vpPitch());
        add(b, "yaw", quad.vpYaw());
        add(b, "thr", quad.throttle * 100);
        add(b, "volts", quad.volts);
        add(b, "mah", quad.mah);
        add(b, "soc", quad.soc() * 100);
        add(b, "amps", quad.amps);
        add(b, "tempC", quad.ambientC);
        // The pack's own temperature, which is not the air's and matters more: a cold pack is
        // the reason the first punch of a winter flight does nothing, and it warms as it works.
        add(b, "packC", Double.isFinite(quad.packC) ? quad.packC : quad.ambientC);
        add(b, "windDir", windTowards);
        add(b, "wet", quad.wet * 100);
        add(b, "restV", quad.restVolts);                    // judged by, while volts is shown
        add(b, "cells", quad.cells);                        // so the OSD can show volts per cell
        // What the pack can still give today, not what is printed on it: in the cold the
        // printed figure would promise minutes that are not there.
        add(b, "leftMah", Math.max(0, quad.usableMah - quad.mah));
        add(b, "sig", signal * 100);
        add(b, "time", flightSeconds);
        add(b, "dist", distance);
        add(b, "wind", Math.sqrt(quad.wind[0] * quad.wind[0] + quad.wind[1] * quad.wind[1]) * 3.6);
        add(b, "wx", homeX + quad.pos[0]);               // where it is in the world: prop noise, squares
        add(b, "wy", homeY - quad.pos[1]);
        add(b, "wlevel", homeZ + quad.pos[2] / LEVEL_M);
        // How far it is above whatever is under it: Lua decides with this whether a table is
        // in the way or beneath, since the game's own answer is the whole square either way.
        add(b, "clear", Double.isFinite(quad.clearance) ? Math.min(99, quad.clearance) : 99);
        add(b, "hit", hitX == Integer.MIN_VALUE ? 0 : 1);     // did it just hit something
        add(b, "hitX", hitX == Integer.MIN_VALUE ? 0 : hitX);
        add(b, "hitY", hitY == Integer.MIN_VALUE ? 0 : hitY);
        add(b, "hitKph", hitKph);
        add(b, "m1", quad.motorShare(0) * 100);
        add(b, "m2", quad.motorShare(1) * 100);
        add(b, "m3", quad.motorShare(2) * 100);
        add(b, "m4", quad.motorShare(3) * 100);
        add(b, "motorC", quad.hottestMotor());
        add(b, "sRoll", quad.stickRoll);                    // the sticks, for the two boxes on the OSD
        add(b, "sPitch", quad.stickPitch);
        add(b, "sYaw", quad.stickYaw);
        add(b, "homeDeg", homeDeg);
        add(b, "smashed", smashed ? 1 : 0);          // Lua breaks the pane the model has just gone through
        add(b, "radio", radio.connected() ? 1 : 0);
        add(b, "windDeg", windDeg);
        add(b, "payload", payload);                 // 0 nothing, 1 a charge, 2 live
        add(b, "armWait", armWait());               // seconds until a charge may be made live
        add(b, "armNear", armNear());               // metres of the pilot's safety circle left
        add(b, "kind", payload > 0 ? charge.kind : 0);      // what hangs there, Payload.KINDS
        add(b, "fuse", payload > 0 ? charge.fuse : -1);     // seconds it has left, or -1
        add(b, "lit", payload > 0 && charge.lit() ? 1 : 0);
        // Whose picture it is (05.12.2026: the pilot from behind with the whole OSD over him,
        // a hitch, then the drone): 0 the pilot's, goggles not down yet, so nothing of the drone
        // on it; 1 the drone's, readings over it; 2 goggles down but the view not gone over yet,
        // so static. The bench's view from outside counts as the drone's - it is there to read them.
        boolean seen = watch || seeing();
        add(b, "eyes", seen ? 1 : (eyesOn ? 2 : 0));
        b.append(',').append(status.replace(',', ' '));   // the status has no name: it is the rest
        namesTaken = true;
        return b.toString();
    }

    /**
     * One value, with the name Lua knows it by.
     *
     * The name is not written into the line - the line stays a bare list of numbers, which is
     * what Lua is fastest at reading. It is collected instead, once, so that SeamTest can hold
     * the two sides against each other name by name. The line is positional: a value inserted
     * in Java without the matching name in Lua does not fail, it shifts every field after it,
     * and the pilot gets a battery gauge showing the wind speed. Counting them is not enough -
     * swap two and the count is the same - so they are compared in order.
     */
    private static final java.util.List<String> FIELD_NAMES = new java.util.ArrayList<>();
    private static volatile boolean namesTaken;

    /** The names, in the order they go out. QuadTest's seam check reads this. */
    public static java.util.List<String> fieldNames() {
        if (!namesTaken) telemetry();
        return java.util.List.copyOf(FIELD_NAMES);
    }

    private static void add(StringBuilder b, String name, double v) {
        if (!namesTaken) FIELD_NAMES.add(name);
        if (b.length() > 0) b.append(',');
        b.append(Radio.fmt(v));
    }
}
