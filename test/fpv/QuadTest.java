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
 * The flight model on its own, no game needed: run build.ps1 and it runs this.
 * It checks the things that would make the drone feel wrong rather than crash:
 * where hover sits, whether the asked rate is the rate it turns at, which way each stick goes,
 * that angle mode levels off, and that a dead quad falls.
 */
public final class QuadTest {
    private static int checks;

    public static void main(String[] args) {
        hoverNearHalfStick();
        rateCurve();
        rateMatchesTheSetting();
        stickDirections();
        angleModeLevelsOff();
        cameraTilt();
        arrowFindsThePilot();
        homeIsUpWhenFacingThePilot();
        hitbox();
        slidesAlongWalls();
        wallsAreOnTheEdges();
        realQuadBehaviour();
        rotorDragSlowsDrift();
        itsOwnAir();
        yawIsTheWeakAxis();
        theFourMotorsShareTheWork();
        theMotorsSitWhereTheySay();
        switchDetents();
        windIsBounded();
        rotationKeepsGoing();
        fliesWhereItLooks();
        banksTowardsItsLean();
        pictureFollowsTheDrone();
        slowlyLookingStraightDown();
        loopsAndFliesInverted();
        disarmedFalls();
        packRunsDown();
        aWhoopOnOneCell();
        thePackBehavesLikeAPack();
        anEmptyPackCannotFly();
        winterCutsThePackDown();
        rainSoaksItThrough();
        easyFlight();
        System.out.println("QuadTest: " + checks + " checks passed");
    }

    /**
     * Hover throttle follows from the thrust to weight ratio alone: thrust goes as the square of
     * the stick, so a 9:1 quad hangs at a third of it. That is where a real 5 inch freestyle quad
     * sits, and the headroom above it is what stops you when you are travelling.
     */
    private static void hoverNearHalfStick() {
        double lo = 0, hi = 1;
        for (int i = 0; i < 40; i++) {                 // bisect on "does it still climb?"
            double t = (lo + hi) / 2;
            Quad q = fresh();
            q.throttle = t;
            run(q, 2.0);
            if (q.vel[2] > 0) hi = t; else lo = t;
        }
        double hover = (lo + hi) / 2;

        // 1/sqrt(twr) is the hover point at the pack's NOMINAL voltage, and the controller flies
        // every stick as a full pack would - 4.2 a cell against 3.7, and thrust goes as the
        // square of that. So the honest expectation carries that (Quad.compensated).
        //
        // Written without it, this check was quietly wrong and survived on a tolerance wide
        // enough to hide the error: at nine to one it was out by 0.04 and passed, and the day
        // the default became four to one it was out by 0.05 and failed. The number it was
        // testing had not changed - only how much of the error fitted inside the slack.
        Quad at = fresh();
        double want = 1 / Math.sqrt(at.twr * at.compensated());
        check("hover throttle with a full pack is " + r(want) + ", got " + r(hover),
                Math.abs(hover - want) < 0.02);

        Quad q = fresh();
        q.throttle = hover;
        run(q, 3.0);
        check("holds height within 1.5 m at hover throttle, drifted " + r(q.pos[2] - 10),
                Math.abs(q.pos[2] - 10) < 1.5);

        // And three quarters into the pack the same stick still hangs it: the thrust holds to
        // the end of the pack, as on a flight controller with sag compensation (DVD 27.11).
        Quad tired = fresh();
        tired.mah = tired.capacityMah * 0.75;
        tired.throttle = hover;
        run(tired, 3.0);
        check("a quarter left, the full pack's hover still holds height, drifted " + r(tired.pos[2] - 10),
                Math.abs(tired.pos[2] - 10) < 1.5);
    }

    /** The stick curve itself: full stick is the max rate, and it only ever gets steeper. */
    private static void rateCurve() {
        Quad q = new Quad();
        check("full stick is the max rate, got " + r(Math.toDegrees(q.rateFor(0, 1))),
                Math.abs(Math.toDegrees(q.rateFor(0, 1)) - q.rates.max(0)) < 0.01);
        check("centre stick is still, got " + r(Math.toDegrees(q.rateFor(0, 0))),
                Math.abs(q.rateFor(0, 0)) < 1e-9);
        double half = Math.toDegrees(q.rateFor(0, 0.5));
        check("half stick is calm, well under half the max: " + r(half),
                half > 90 && half < q.rates.max(0) * 0.35);
        double prev = -1e9, prevSlope = -1;
        boolean rising = true, steepening = true;
        for (int i = 0; i <= 100; i++) {
            double v = Math.toDegrees(q.rateFor(0, i / 100.0));
            if (v < prev - 1e-9) rising = false;
            double slope = v - prev;
            if (i > 1 && slope < prevSlope - 1e-6) steepening = false;
            prevSlope = slope;
            prev = v;
        }
        check("the curve never goes backwards", rising);
        check("and gets steeper towards the ends", steepening);
        check("it is symmetric, " + r(Math.toDegrees(q.rateFor(0, -0.7))) + " vs "
                        + r(Math.toDegrees(q.rateFor(0, 0.7))),
                Math.abs(q.rateFor(0, -0.7) + q.rateFor(0, 0.7)) < 1e-9);
    }

    /** Full stick must turn the drone at the rate the settings promise. */
    private static void rateMatchesTheSetting() {
        Quad q = fresh();
        q.throttle = 0.5;
        q.stickRoll = 1;
        run(q, 0.3);
        double got = Math.toDegrees(Math.abs(q.rate[0]));
        check("roll rate reaches the setting (" + q.rates.max(0) + "), got " + r(got),
                Math.abs(got - q.rates.max(0)) < q.rates.max(0) * 0.05);

        Quad y = fresh();
        y.throttle = 0.5;
        y.stickYaw = 1;
        run(y, 0.3);
        double gotYaw = Math.toDegrees(Math.abs(y.rate[2]));
        check("yaw rate reaches the setting (" + y.rates.max(2) + "), got " + r(gotYaw),
                Math.abs(gotYaw - y.rates.max(2)) < y.rates.max(2) * 0.05);
    }

    /** The signs the pilot feels: right rolls right, stick away drops the nose, right yaw turns right. */
    private static void stickDirections() {
        Quad q = fresh();
        q.throttle = 0.5;
        q.stickRoll = 1;
        run(q, 0.05);
        check("right roll stick puts the right side down, roll = " + r(q.vpRoll()), q.vpRoll() > 2);

        q = fresh();
        q.throttle = 0.5;
        q.stickPitch = 1;
        run(q, 0.05);
        check("pitch stick away drops the nose, pitch = " + r(q.vpPitch()), q.vpPitch() < -2);

        q = fresh();
        q.throttle = 0.5;
        q.stickYaw = 1;
        run(q, 0.05);
        check("right yaw stick turns the view right, yaw = " + r(q.vpYaw()), q.vpYaw() > 2);

        // Nose down in angle mode has to fly it forwards, towards where it is looking (east).
        q = fresh();
        q.angleMode = true;
        q.throttle = 0.6;
        q.stickPitch = 1;
        run(q, 2.0);
        check("nose down flies east (where it faces), moved " + r(q.pos[0]) + " m", q.pos[0] > 3);
        check("and does not drift sideways more than a metre, drift " + r(q.pos[1]) + " m",
                Math.abs(q.pos[1]) < 1.0);
    }

    private static void angleModeLevelsOff() {
        Quad q = fresh();
        q.angleMode = true;
        q.throttle = 0.5;
        q.stickRoll = 1;
        run(q, 1.5);
        check("angle mode holds the lean limit (" + q.maxLean + "), got " + r(q.vpRoll()),
                Math.abs(q.vpRoll() - q.maxLean) < 8);
        q.stickRoll = 0;
        run(q, 2.0);
        check("and levels off when the stick is let go, roll = " + r(q.vpRoll()),
                Math.abs(q.vpRoll()) < 5);
    }

    /** The camera tilt on the frame: the whole point is seeing ahead while the nose is down. */
    private static void cameraTilt() {
        Quad q = new Quad();
        q.camAngle = 25;
        q.reset(0, 0, 10, 90);
        check("a 25 degree camera looks 25 degrees up when the quad is level, got "
                + r(q.vpPitch()), Math.abs(q.vpPitch() - 25) < 0.01);
        check("and the tilt does not turn the heading, yaw " + r(q.vpYaw()),
                Math.abs(q.vpYaw() - 90) < 0.01);
        check("nor roll it, roll " + r(q.vpRoll()), Math.abs(q.vpRoll()) < 0.01);

        q.armed = true;
        q.angleMode = true;
        q.maxLean = 55;                         // the geometry, not the limit, is what is checked
        q.throttle = 0.6;
        q.stickPitch = 1;                       // nose down to fly forward
        run(q, 2.0);
        check("nose 55 down with a 25 degree camera looks about 30 down, got " + r(q.vpPitch()),
                q.vpPitch() > -33 && q.vpPitch() < -25);
    }

    /**
     * A full loop and a roll, which is the thing Viewpoint's pitch limit could have broken.
     * The camera angles are turned back into a view direction and the turn between two frames is
     * measured: at 800 deg/s and 60 fps that is about 13 degrees a frame, and it must never jump
     * the way a broken representation would (a 180 degree snap). It also has to actually go
     * upside down on the way round.
     */
    private static void loopsAndFliesInverted() {
        for (int axis = 0; axis < 2; axis++) {
            Quad q = fresh();
            q.throttle = 0.7;
            if (axis == 0) q.stickPitch = -1; else q.stickRoll = 1;   // loop, then roll
            double[] prev = look(q);
            double worst = 0;
            boolean inverted = false;
            for (int i = 0; i < 120; i++) {                            // 2 s: several turns
                q.step(1 / 60.0);
                double[] now = look(q);
                worst = Math.max(worst, angleBetween(prev, now));
                prev = now;
                if (upIsDown(q)) inverted = true;
            }
            String what = axis == 0 ? "loop" : "roll";
            check(what + ": the view never snaps, worst frame step " + r(worst) + " deg", worst < 30);
            check(what + ": it does go upside down", inverted);
        }
    }

    /** Where the camera points, from the three angles Viewpoint is given (east, south, up). */
    private static double[] look(Quad q) {
        double y = Math.toRadians(q.vpYaw()), p = Math.toRadians(q.vpPitch());
        return new double[]{Math.cos(y) * Math.cos(p), Math.sin(y) * Math.cos(p), Math.sin(p)};
    }

    /** The camera's own up axis points below the horizon: upside down. */
    private static boolean upIsDown(Quad q) {
        return Math.cos(Math.toRadians(q.vpRoll())) * Math.cos(Math.toRadians(q.vpPitch())) < -0.2;
    }

    private static double angleBetween(double[] a, double[] b) {
        double d = a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, d))));
    }

    /**
     * The hitbox. The drone is a disc of 15 cm on a one metre grid, so it must clip a wall when
     * its props reach it and not before - and the nine squares have to be read the right way
     * round, which is the easy thing to get backwards.
     */
    /**
     * The arrow home. It is drawn over the picture, so it has to be worked out in the picture:
     * flat from the heading it pointed beside the player when banked and straight ahead when the
     * player was underneath. Facing north: a pilot to the east is to the right, one behind is
     * down, one below is down. Rolled ninety degrees right, the world turns the other way in the
     * picture, so the one to the east is now above.
     */
    private static void arrowFindsThePilot() {
        Quad q = new Quad();
        q.reset(0, 0, 10, -90);                 // vpYaw -90 grows towards +y, so this is north
        check("facing north, the pilot due north is dead ahead",
                Double.isNaN(q.screenBearing(0, 100, 0)));
        check("due east is to the right, got " + r(q.screenBearing(100, 0, 0)),
                Math.abs(q.screenBearing(100, 0, 0) - 90) < 0.5);
        check("due west is to the left, got " + r(q.screenBearing(-100, 0, 0)),
                Math.abs(q.screenBearing(-100, 0, 0) + 90) < 0.5);
        check("behind is down, got " + r(q.screenBearing(0, -100, 0)),
                Math.abs(Math.abs(q.screenBearing(0, -100, 0)) - 180) < 0.5);
        check("straight below is down, got " + r(q.screenBearing(0, 0, -100)),
                Math.abs(Math.abs(q.screenBearing(0, 0, -100)) - 180) < 0.5);
        check("a flat bearing cannot say that: it is the same 'ahead' either way",
                Double.isNaN(q.screenBearing(0, 100, 0)));

        // Rolled right: the picture turns with the camera, so what was to the right climbs
        // towards the top of the frame, degree for degree. That is the whole point - the arrow
        // lives in the picture, and the picture is rolling.
        q.armed = true;
        q.stickRoll = 1;
        run(q, 0.12);
        double rolled = q.screenBearing(100, 0, 0);
        double off = ((rolled - (90 - q.vpRoll())) % 360 + 540) % 360 - 180;
        check("rolled " + r(q.vpRoll()) + " right, the pilot due east climbs by as much: "
                + r(rolled), Math.abs(off) < 2 && q.vpRoll() > 20);
    }

    /**
     * The arrow home, as the pilot asked for it: up when the camera faces them, whatever the
     * height. The screen projection read a pilot ahead and far below as "down" and dead ahead as
     * nothing, and that was the arrow that looked like it pointed by the world, not the camera.
     */
    private static void homeIsUpWhenFacingThePilot() {
        Quad q = new Quad();
        q.reset(0, 0, 10, -90);                 // facing north
        check("facing the pilot is up, got " + r(q.headingBearing(0, 100)),
                Math.abs(q.headingBearing(0, 100)) < 0.5);
        check("facing them from high above is still up, got " + r(q.headingBearing(0, 30)),
                Math.abs(q.headingBearing(0, 30)) < 0.5);
        check("to the east is right, got " + r(q.headingBearing(100, 0)),
                Math.abs(q.headingBearing(100, 0) - 90) < 0.5);
        check("to the west is left, got " + r(q.headingBearing(-100, 0)),
                Math.abs(q.headingBearing(-100, 0) + 90) < 0.5);
        check("behind is down, got " + r(q.headingBearing(0, -100)),
                Math.abs(Math.abs(q.headingBearing(0, -100)) - 180) < 0.5);
        check("right overhead there is no direction",
                Double.isNaN(q.headingBearing(0, 0.5)));

        q.reset(0, 0, 10, 0);                   // turned to face east
        check("turn to face the pilot in the east and the arrow is up, got "
                + r(q.headingBearing(100, 0)), Math.abs(q.headingBearing(100, 0)) < 0.5);
        check("and the one in the north is now to the left, got " + r(q.headingBearing(0, 100)),
                Math.abs(q.headingBearing(0, 100) + 90) < 0.5);
    }

    // ---------------------------------------------------------------- the world, as Lua sends it
    //
    // These helpers exist because the geometry tests used to set the world up through
    // Drone.obstacleMap and Drone.edgeMap, and the game calls neither. Those two take verdicts
    // already made - "this square is solid", "this edge is blocked" - and write them straight
    // into the collision map. The live path is worldFacts: Lua sends what it SAW, in the bytes
    // it really builds, and WorldRules turns that into the verdict.
    //
    // So twenty-eight checks were testing a road with no traffic on it. WorldRules.SILL could
    // change, the bit layout between Lua and WorldRules could be renumbered, squareBlocks could
    // start answering backwards, and every one of them would stay green. That is how a drone
    // kept flying through windows and floors with the suite passing.
    //
    // Now they go in as facts and come out as verdicts, through the same two functions the
    // game runs. The bytes below are the ones Lua writes: see WorldRules for what each bit is.

    /** The nine squares around the drone, two hex digits each, SOLID wherever the mask says 1. */
    private static String squaresFrom(String mask) {
        // The mask is still written as the 3x3 around the drone, because that is all a test is
        // ever about; the block it goes into is 5x5, so it is laid into the middle of it.
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Drone.SQUARES; i++) {
            int dx = i % Drone.BLOCK - Drone.REACH, dy = i / Drone.BLOCK - Drone.REACH;
            boolean solid = dx >= -1 && dx <= 1 && dy >= -1 && dy <= 1
                    && mask.charAt((dy + 1) * 3 + dx + 1) == '1';
            b.append(solid ? String.format("%02x", WorldRules.SOLID) : "00");
        }
        return b.toString();
    }

    /**
     * One edge of the 4x4 block, as the 64 characters Lua sends: two hex digits per edge.
     * `side` 0 is the north line of that square, 1 is the west one. `saw` is what Lua saw there.
     */
    private static String oneEdge(int dx, int dy, int side, int saw) {
        StringBuilder b = new StringBuilder();
        int want = ((dy + Drone.REACH) * Drone.BLOCK + (dx + Drone.REACH)) * 2 + side;
        for (int i = 0; i < Drone.EDGES; i++) {
            b.append(i == want ? String.format("%02x", saw) : "00");
        }
        return b.toString();
    }

    /** One height per square of the block, all of them the floor. */
    private static String flatTops() {
        return ("0,".repeat(Drone.SQUARES)).substring(0, Drone.SQUARES * 2 - 1);
    }

    private static String noEdges() { return oneEdge(99, 99, 0, 0); }

    /**
     * Put a world around the drone and let the rules rule on it.
     *
     * The height is 1.2 m over the floor and over the storey, which is deliberately between
     * WorldRules.SILL and WorldRules.LINTEL: that is the band where a window is glass rather
     * than the brickwork under or over it, so a pane here is a pane.
     */
    private static void world(int ix, int iy, String mask, String edges) {
        Drone.worldFacts(ix, iy, squaresFrom(mask), flatTops(), edges);
        Drone.ruleOnWhatWasSeen(1.2, 1.2);
    }

    private static void hitbox() {
        //          dx -1  0 +1
        // dy -1       .  .  .
        // dy  0       .  X  .      only the square under the drone is solid
        // dy +1       .  .  .
        world(10, 20, "000010000", noEdges());
        check("inside a solid square is a hit", Drone.touchesSolid(10.5, 20.5));
        check("20 cm clear of it is not", !Drone.touchesSolid(9.8, 20.5));
        check("10 cm clear of it is a hit", Drone.touchesSolid(9.92, 20.5));

        // Now only the square to the east (dx +1, dy 0), which is character index 5.
        world(10, 20, "000001000", noEdges());
        check("a wall one square east is a hit at 10 cm", Drone.touchesSolid(10.92, 20.5));
        check("and not at 25 cm", !Drone.touchesSolid(10.75, 20.5));
        check("the square the drone is over is now clear", !Drone.touchesSolid(10.5, 20.5));

        // And the one to the south (dx 0, dy +1), character index 7: the game's y grows south.
        world(10, 20, "000000010", noEdges());
        check("a wall one square south is a hit at 10 cm", Drone.touchesSolid(10.5, 20.92));
        check("nothing to the north", !Drone.touchesSolid(10.5, 20.08));

        // And crossing a solid square between two looks, which is a table at speed: the square
        // east of the drone, flown over from west of it to east of it in one frame.
        world(10, 20, "000001000", noEdges());
        double[] over = new double[4];
        check("a square crossed in one frame is still a hit",
                Drone.solidPush(10.5, 20.5, 12.5, 20.5, over));
        check("and the push carries it back out, " + r(over[2]) + " m", over[2] > 1.0);

        world(10, 20, "000000000", noEdges());
        check("open air is never a hit", !Drone.touchesSolid(10.5, 20.5));
    }

    /** The things a quad does that a plain thrust-and-drag model does not. */
    /**
     * Brushing a wall has to slide, not stick. A drone held against one used to have all of its
     * velocity wiped every frame, so full throttle would not move it - which is what turned a
     * lap round a post into being glued to it.
     */
    private static void slidesAlongWalls() {
        // Only the square to the east is solid, so out is westwards: push[0] = -1.
        world(10, 20, "000001000", noEdges());
        double[] push = new double[3];
        check("a wall to the east pushes back west",
                Drone.solidPush(10.95, 20.5, push) && push[0] < -0.99 && Math.abs(push[1]) < 0.01);
        check("and says how deep it is in, " + r(push[2]) + " m", push[2] > 0 && push[2] < 0.3);

        // The square to the south, so out is northwards - the game counts y southwards.
        world(10, 20, "000000010", noEdges());
        check("a wall to the south pushes back north",
                Drone.solidPush(10.5, 20.95, push) && push[1] < -0.99 && Math.abs(push[0]) < 0.01);

        check("open air pushes nowhere", !Drone.solidPush(10.5, 20.08, push));

        // Held against a wall at an angle for a second, as a pilot does rounding a corner: it
        // slides along it (DVD 09.12.2026: stuck in walls). A wall to the east, flying north-east.
        Quad q = Drone.quad;
        double[] east = { -1, 0, 0.001 };
        for (int frame = 0; frame < 60; frame++) {
            // The pilot keeps pressing into it: a 30 degree lean is 5 m/s2, 0.08 m/s a frame.
            q.vel[0] = Math.max(q.vel[0], 0.08);
            if (frame == 0) q.vel[1] = 5;
            Drone.hitSolid(east);
        }
        check("pressed into a wall it slides along it, " + r(q.vel[1]) + " m/s of 5 left after a second",
                q.vel[1] > 2.5);
        q.vel[0] = 8; q.vel[1] = 4;
        Drone.hitSolid(east);
        check("a hard hit still loses the way along it, " + r(q.vel[1]) + " m/s of 4", q.vel[1] < 1.5);
        q.vel[0] = q.vel[1] = q.vel[2] = 0;
    }

    /**
     * Walls stand on the lines between squares, which is the thing that let a drone fly through
     * a house: every wall in town is a square that answers "not solid" twice over. Two things
     * are checked here - that an edge stops the drone exactly at the edge and not a square short
     * of it, which is what a pane you were too slow for used to do, and that crossing one inside
     * a single frame is caught. At a hundred km/h a drone covers a square between two looks, so
     * a test that only asks where it ended up would let it hop the wall clean.
     *
     * The edges go in as what Lua saw, not as "blocked": BLOCKED is the game's own "you cannot
     * get from here to there", WINDOW is a pane. Which of those becomes a wall and which becomes
     * glass is WorldRules.edge's business, and now it is actually asked.
     */
    private static void wallsAreOnTheEdges() {
        double[] push = new double[3];
        theGroundTripsIt();

        // A drone smaller than the lens may come to a wall: it stops where the camera does.
        Drone.applySpec("hitRadius=0.045;");
        world(10, 20, "000000000", oneEdge(0, 0, 0, WorldRules.BLOCKED));
        check("a 4.5 cm Tinywhoop keeps its camera out of the wall: 10 cm off it is still a hit",
                Drone.touchesSolid(10.5, 20.10) && !Drone.touchesSolid(10.5, 20.13));
        Drone.applySpec("hitRadius=0.15;");

        // The north side of the square the drone is over: the line y = 20, x from 10 to 11.
        world(10, 20, "000000000", oneEdge(0, 0, 0, WorldRules.BLOCKED));
        check("the middle of the square is clear - a wall is not a solid square",
                !Drone.touchesSolid(10.5, 20.5));
        check("8 cm south of the wall is a hit",
                Drone.solidPush(10.5, 20.08, push) && push[1] > 0.99);
        check("20 cm south of it is not", !Drone.touchesSolid(10.5, 20.20));
        check("and it does not reach along into the next square",
                !Drone.touchesSolid(12.5, 20.08));

        // Flying north at speed: one look either side of the wall, never touching it.
        check("crossing it in one frame is still a hit",
                Drone.solidPush(10.5, 20.5, 10.5, 19.5, push));
        check("and it is pushed back to the side it came from, " + r(push[2]) + " m",
                push[1] > 0.99 && push[2] > 0.6 && push[2] < 0.7);

        // A pane on the far side of the next square east: the line x = 11.
        world(10, 20, "000000000", oneEdge(1, 0, 1, WorldRules.BLOCKED));
        check("a pane one square east stops the drone at the pane, not at the square",
                !Drone.touchesSolid(10.84, 20.5) && Drone.touchesSolid(10.88, 20.5));
        check("pushing back west", Drone.solidPush(10.88, 20.5, push) && push[0] < -0.99);

        // A launch, or a teleport, must not find walls the drone never passed.
        check("a jump of several squares is not swept",
                !Drone.solidPush(10.5, 20.5, 40.5, 20.5, push));

        // Glass is told apart from brick, because it is the one wall the drone may go through.
        // A window at chest height is glass; the same line read at ankle height is the brickwork
        // under the sill, and that difference is WorldRules.edge's, not ours.
        double[] pane = new double[4];
        world(10, 20, "000000000", oneEdge(0, 0, 0, WorldRules.WINDOW));
        check("a pane stops the drone like a wall does",
                Drone.solidPush(10.5, 20.5, 10.5, 20.08, pane));
        check("and says it was glass", Drone.hitGlass(pane));

        world(10, 20, "000000000", oneEdge(0, 0, 0, WorldRules.BLOCKED));
        check("a brick wall in the same place says it was not",
                Drone.solidPush(10.5, 20.5, 10.5, 20.08, pane) && !Drone.hitGlass(pane));

        // The bricks under the sill: the same window, met at ankle height, is a wall and not a
        // pane. Nothing in the old tests could tell these two apart, because they never asked
        // WorldRules anything.
        Drone.worldFacts(10, 20, squaresFrom("000000000"), flatTops(),
                oneEdge(0, 0, 0, WorldRules.WINDOW));
        Drone.ruleOnWhatWasSeen(0.3, 0.3);
        check("the same window at ankle height is brickwork, not glass",
                Drone.solidPush(10.5, 20.5, 10.5, 20.08, pane) && !Drone.hitGlass(pane));

        // The pilot's own recording: a pane on the line y = 20, crossed going north in one frame.
        // What has to come out is the pane that was crossed, not the square the drone ended up in.
        double[] hit = new double[7];
        world(10, 20, "000000000", oneEdge(0, 0, 0, WorldRules.WINDOW));
        check("crossing a pane in one frame names that pane",
                Drone.solidPush(10.5, 20.2, 10.5, 19.8, hit) && Drone.hitGlass(hit)
                && hit[4] == 10 && hit[5] == 20 && hit[6] == 0);

        // The blow breaks it, not the speed: heavier goes through slower, a whoop never does.
        check("a five inch at 30 km/h goes through", Drone.breaksGlass(0.65, 30 / 3.6));
        check("but not at 25", !Drone.breaksGlass(0.65, 25 / 3.6));
        check("the Lifter goes through at 15", Drone.breaksGlass(1.4, 15 / 3.6));
        check("a Tinywhoop bounces off even at 100", !Drone.breaksGlass(0.10, 100 / 3.6));

        // Once through it is a hole, for as long as Lua may need to break it, and not for ever.
        Drone.smash(hit, 2.4);
        check("and tells Lua which: " + "10,20,0,2;", Drone.takeSmashed().equals("10,20,0,2;"));
        check("once", Drone.takeSmashed().isEmpty());
        check("behind it there is a hole", !Drone.solidPush(10.5, 19.8, 10.5, 20.2, hit));
        Drone.forgetHoles(1.1);
        check("which closes if nobody broke the glass", Drone.solidPush(10.5, 19.8, 10.5, 20.2, hit));

        // Brick beside glass, on one line. Each is what it is wherever on it you arrive.
        String beside = bothEdges(oneEdge(0, 0, 0, WorldRules.WINDOW), oneEdge(1, 0, 0, WorldRules.BLOCKED));
        String other = bothEdges(oneEdge(0, 0, 0, WorldRules.BLOCKED), oneEdge(1, 0, 0, WorldRules.WINDOW));
        boolean brick = true, glass = true;
        for (double x = 11.01; x < 11.99; x += 0.02) {
            world(10, 20, "000000000", beside);
            brick &= Drone.solidPush(x, 20.3, x, 19.7, hit) && !Drone.hitGlass(hit);
            world(10, 20, "000000000", other);
            glass &= Drone.solidPush(x, 20.3, x, 19.7, hit) && Drone.hitGlass(hit);
        }
        check("a wall beside a window is a wall from end to end", brick);
        check("and a window beside a wall is glass from end to end", glass);

        // A chair facing south: a seat with room under it and a back on its north side.
        String chair = "00".repeat(12) + String.format("%02x", WorldRules.TRANS + WorldRules.CHAIR + 2 * WorldRules.FACING)
                + "00".repeat(12);
        double[] into = new double[7];
        Drone.worldFacts(10, 20, chair, flatTops(), noEdges());
        Drone.ruleOnWhatWasSeen(0.1, 0.1);
        check("under a chair there is room", !Drone.solidPush(10.5, 20.5, 10.5, 20.5, into));
        Drone.ruleOnWhatWasSeen(0.38, 0.38);
        check("its seat is hit on the edge", Drone.solidPush(10.5, 19.9, 10.5, 20.12, into) && into[1] < -0.9);
        check("and not a whole square away from it", !Drone.solidPush(10.05, 20.5, 10.05, 20.5, into));
        Drone.ruleOnWhatWasSeen(0.7, 0.7);
        check("its back is hit from the north", Drone.solidPush(10.5, 20.0, 10.5, 20.1, into));
        check("and over the seat there is room", !Drone.solidPush(10.5, 20.6, 10.5, 20.6, into));
        Drone.ruleOnWhatWasSeen(1.1, 1.1);
        check("and over the back", !Drone.solidPush(10.5, 20.25, 10.5, 20.25, into));

        // A table, and what the drone does on it: nothing pushes it off.
        String table = "00".repeat(12) + "04" + "00".repeat(12);
        String tops = "0,".repeat(12) + "75," + "0,".repeat(11) + "0";
        Drone.worldFacts(10, 20, table, tops, noEdges());
        Drone.ruleOnWhatWasSeen(0.04, 0.79);
        check("standing on a table it is not pushed off it", !Drone.solidPush(10.5, 20.5, 10.5, 20.5, into));
        Drone.ruleOnWhatWasSeen(0.66, 0.66);
        check("flown at its edge it is stopped", Drone.solidPush(10.5, 19.7, 10.5, 19.95, into));
        Drone.ruleOnWhatWasSeen(0.4, 0.4);
        check("and under it there is room", !Drone.solidPush(10.5, 20.5, 10.5, 20.5, into));

        // Away from a wall it was touching, fast: nothing to do with the wall any more.
        Drone.launch(10.5, 20.05, 0, 0);
        world(10, 20, "000000000", oneEdge(0, 0, 0, WorldRules.BLOCKED));
        Drone.quad.pos[1] -= 0.7; Drone.quad.vel[1] = -15;
        Drone.walls();
        check("leaving a wall it stood against, it is not thrown: " + r(Drone.droneSquareY()),
                Math.abs(Drone.droneSquareY() - 20.75) < 1e-6);
        Drone.land();

        // Into an inside corner, fast and on the diagonal: both walls crossed in one frame.
        Drone.launch(10.4, 20.4, 0, 0);
        world(10, 20, "000000000", bothEdges(oneEdge(0, 0, 0, WorldRules.BLOCKED), oneEdge(0, 0, 1, WorldRules.BLOCKED)));
        boolean kept = true;
        for (int i = 0; i < 30; i++) {
            Drone.quad.pos[0] -= 0.45; Drone.quad.pos[1] += 0.45;      // west and north
            Drone.quad.vel[0] = -13; Drone.quad.vel[1] = 13;
            Drone.walls();
            kept &= Drone.droneSquareX() > 10 && Drone.droneSquareY() > 20;
        }
        check("a corner holds, " + r(Drone.droneSquareX()) + " " + r(Drone.droneSquareY()), kept);
        Drone.land();

        // And a window someone has already smashed is a hole to fly through.
        world(10, 20, "000000000", oneEdge(0, 0, 0, WorldRules.WINDOW | WorldRules.GONE));
        check("a smashed window is an opening, not a wall",
                !Drone.touchesSolid(10.5, 20.08));

        // The outermost lines the block knows about, one per side.
        world(10, 20, "000000000", oneEdge(-2, 0, 1, WorldRules.BLOCKED));
        check("a wall two squares west is caught when it is crossed",
                Drone.solidPush(8.5, 20.5, 7.5, 20.5, push) && push[0] > 0.99);
        world(10, 20, "000000000", oneEdge(2, 0, 1, WorldRules.BLOCKED));
        check("and two squares east, the side that always used to work",
                Drone.solidPush(11.5, 20.5, 12.5, 20.5, push) && push[0] < -0.99);
        world(10, 20, "000000000", oneEdge(0, -2, 0, WorldRules.BLOCKED));
        check("two squares north as well",
                Drone.solidPush(10.5, 18.5, 10.5, 17.5, push) && push[1] > 0.99);
        world(10, 20, "000000000", oneEdge(0, 2, 0, WorldRules.BLOCKED));
        check("and two squares south",
                Drone.solidPush(10.5, 21.5, 10.5, 22.5, push) && push[1] < -0.99);

        world(10, 20, "000000000", noEdges());
        check("no walls, no hits", !Drone.touchesSolid(10.5, 20.08));
    }

    private static void realQuadBehaviour() {
        // A hard roll is made by pushing two motors harder, and they run out: height is lost.
        double hover = hoverThrottle();
        Quad level = fresh();
        level.throttle = hover;
        run(level, 1.5);
        Quad rolling = fresh();
        rolling.throttle = hover;
        rolling.stickRoll = 1;
        run(rolling, 1.5);
        check("a hard roll costs lift: " + r(rolling.vel[2]) + " against " + r(level.vel[2]) + " m/s",
                rolling.vel[2] < level.vel[2] - 0.5);

        // Within a rotor's width of the ground the air comes back and holds it up.
        Quad low = fresh();
        low.clearance = 0.05;
        low.throttle = hover;
        run(low, 1.0);
        Quad high = fresh();
        high.throttle = hover;
        run(high, 1.0);
        check("ground effect holds it up near the floor: " + r(low.vel[2]) + " against "
                + r(high.vel[2]) + " m/s", low.vel[2] > high.vel[2] + 0.3);

        // Motors take a moment: the first instant of a punch gives less than a moment later.
        Quad punch = fresh();
        punch.throttle = 1;
        run(punch, 0.03);
        double early = punch.vel[2];
        run(punch, 0.25);
        double later = punch.vel[2] - early;
        check("the motors spool rather than jump: " + r(early) + " then " + r(later) + " m/s",
                later > early * 2);

        // Dropping fast into its own wake shakes it, with the sticks centred.
        Quad washy = fresh();
        washy.throttle = 0.35;
        washy.vel[2] = -9;
        double worst = 0;
        for (int i = 0; i < 120; i++) {
            washy.step(1 / 60.0);
            worst = Math.max(worst, Math.abs(washy.vpRoll()) + Math.abs(washy.vpPitch()));
        }
        check("propwash shakes it on a fast drop, worst tilt " + r(worst) + " deg", worst > 0.6);

        Quad calm = fresh();
        calm.propwash = 0;
        calm.throttle = 0.35;
        calm.vel[2] = -9;
        double still = 0;
        for (int i = 0; i < 120; i++) {
            calm.step(1 / 60.0);
            still = Math.max(still, Math.abs(calm.vpRoll()) + Math.abs(calm.vpPitch()));
        }
        check("and with propwash off it stays put, worst tilt " + r(still) + " deg", still < 0.2);
    }

    private static double hoverThrottle() {
        double lo = 0, hi = 1;
        for (int i = 0; i < 30; i++) {
            double t = (lo + hi) / 2;
            Quad q = fresh();
            q.throttle = t;
            run(q, 2.0);
            if (q.vel[2] > 0) hi = t; else lo = t;
        }
        return (lo + hi) / 2;
    }

    /**
     * A three position switch has to give all three positions wherever it happens to rest. The
     * centre step of the calibration records where everything rests, and a switch rests at an
     * end - so measuring it against that "centre" loses a detent and the pilot loses angle mode.
     */
    /**
     * A quad coasts, but it does not skate. Most of what stops one is its own rotors: a disc
     * moving sideways meets the air unevenly and pushes back, the harder the more thrust it is
     * making. Without that term the drone kept its speed for a minute and felt like ice; with it
     * a hover drift dies in a few seconds, which is what a real one does.
     */
    private static void rotorDragSlowsDrift() {
        Quad q = fresh();
        q.throttle = 1 / Math.sqrt(q.twr * q.compensated());   // hovering
        q.vel = new double[]{8, 0, 0};                  // shoved sideways at 8 m/s
        double stopped = -1;
        for (int i = 0; i < 60 * 10; i++) {
            q.step(1 / 60.0);
            q.pos[2] = 10;                              // held at height: this is about speed
            if (stopped < 0 && q.groundSpeed() < 2) stopped = i / 60.0;
        }
        check("a hover drift of 8 m/s dies in 2..6 s, took " + r(stopped) + " s",
                stopped > 2 && stopped < 6);

        // The same shove with the rotors' share taken out, measured at the same moment.
        Quad icy = fresh();
        icy.rotorDrag = 0;
        icy.throttle = 1 / Math.sqrt(icy.twr);
        icy.vel = new double[]{8, 0, 0};
        Quad real = fresh();
        real.throttle = 1 / Math.sqrt(real.twr);
        real.vel = new double[]{8, 0, 0};
        for (int i = 0; i < 60 * 4; i++) {
            icy.step(1 / 60.0); icy.pos[2] = 10;
            real.step(1 / 60.0); real.pos[2] = 10;
        }
        check("after four seconds the rotors have taken most of it: " + r(real.groundSpeed())
                        + " against " + r(icy.groundSpeed()) + " m/s",
                icy.groundSpeed() > real.groundSpeed() * 2);

        // It must not eat the fast end, though: at speed the air meets the discs from the front,
        // not across them, so this term has to fade by itself.
        Quad fast = fresh();
        fast.throttle = 1;
        fast.angleMode = true; fast.maxLean = 80; fast.stickPitch = 1;
        for (int i = 0; i < 60 * 30; i++) { fast.step(1 / 60.0); fast.pos[2] = 50; }
        check("full tilt still reaches 100..200 km/h, got " + r(fast.groundSpeed() * 3.6),
                fast.groundSpeed() * 3.6 > 100 && fast.groundSpeed() * 3.6 < 200);
    }

    /**
     * Yaw has to be the slow axis. Rolling is a difference in thrust on a long arm; yawing is a
     * difference in how much drag the propellers meet, through the heaviest axis of the quad,
     * and it cannot happen until the motors have changed speed. A quad that yaws as hard as it
     * rolls does not feel like a quad.
     */
    private static void yawIsTheWeakAxis() {
        double rollTime = timeToReach(true, 0.5), yawTime = timeToReach(false, 0.5);
        check("yaw takes longer to come up than roll: " + r(yawTime) + " against " + r(rollTime)
                + " s", yawTime > rollTime * 1.5);

        // And it needs revs: at idle there is no headroom to run two motors ahead of two.
        Quad idle = fresh();
        idle.throttle = 0.05;
        idle.stickYaw = 1;
        run(idle, 0.3);
        Quad flying = fresh();
        flying.throttle = 0.5;
        flying.stickYaw = 1;
        run(flying, 0.3);
        check("yaw at idle is far weaker than at flying revs: " + r(Math.toDegrees(idle.rate[2]))
                        + " against " + r(Math.toDegrees(flying.rate[2])) + " deg/s",
                Math.abs(idle.rate[2]) < Math.abs(flying.rate[2]) * 0.6);
    }

    /** Seconds for an axis to reach nine tenths of what the stick asked. */
    private static double timeToReach(boolean roll, double stick) {
        Quad q = fresh();
        q.throttle = 0.5;
        if (roll) q.stickRoll = stick; else q.stickYaw = stick;
        double want = Math.abs(q.rateFor(roll ? 0 : 2, stick));
        for (int i = 0; i < 600; i++) {
            q.step(1 / 60.0);
            if (Math.abs(q.rate[roll ? 0 : 2]) >= want * 0.9) return (i + 1) / 60.0;
        }
        return 10;
    }

    /**
     * Four motors, not one number. Level and steady they do equal work; rolling, one pair goes
     * up and the other down, which is how a quad rolls at all. This is also where the loss in
     * a hard manoeuvre now comes from - a motor that has run out of travel - instead of the
     * guess it used to be.
     */
    private static void theFourMotorsShareTheWork() {
        Quad level = fresh();
        level.throttle = 0.5;
        run(level, 0.5);
        double spread = 0;
        for (int i = 0; i < 4; i++) {
            spread = Math.max(spread, Math.abs(level.motorShare(i) - level.motorShare(0)));
        }
        check("hovering level, all four do the same work, spread " + r(spread * 100) + "%",
                spread < 0.02);

        Quad rolling = fresh();
        rolling.throttle = 0.5;
        rolling.stickRoll = 1;
        run(rolling, 0.5);
        double left = rolling.motorShare(1) + rolling.motorShare(2);
        double right = rolling.motorShare(0) + rolling.motorShare(3);
        check("rolling right, the left pair works harder: " + r(left * 100) + "% against "
                + r(right * 100) + "%", left > right + 0.15);

        // And the one thing the mix is really for: wide open there is nowhere left to go.
        Quad full = fresh();
        full.throttle = 1;
        full.stickRoll = 1;
        run(full, 0.5);
        check("wide open the upper pair is clipped at full, " + r(full.motorShare(1) * 100) + "%",
                full.motorShare(1) > 0.999);
        check("and at half throttle it still has room, " + r(rolling.motorShare(1) * 100) + "%",
                rolling.motorShare(1) < 0.95);
    }

    /**
     * Which motor is which corner of the airframe.
     *
     * Nobody chooses this: it falls out of the signs in the mixer, and it was written down
     * wrong in a comment for a while, which put the four dials on the pilot's screen in the
     * wrong corners - the columns each held one left motor and one right, so a roll to the
     * right lit a diagonal. The screen cannot be tested from here, but the thing it has to
     * agree with can be, and that is this: ask for a nose-down and see which pair pushes, ask
     * for a right roll and see which pair eases off.
     */
    private static void theMotorsSitWhereTheySay() {
        Quad nose = fresh();
        nose.armed = true;
        nose.throttle = 0.5;
        nose.stickPitch = 1;                        // nose down
        run(nose, 1.0 / 6);
        double back = nose.motorShare(0) + nose.motorShare(1);
        double front = nose.motorShare(2) + nose.motorShare(3);
        check("nose down is the back pair pushing: 0 and 1 at " + r(back * 50) + "% against "
                + r(front * 50) + "%", back > front + 0.3);

        Quad bank = fresh();
        bank.armed = true;
        bank.throttle = 0.5;
        bank.stickRoll = 1;                         // roll right
        run(bank, 1.0 / 6);
        double right = bank.motorShare(0) + bank.motorShare(3);
        double left = bank.motorShare(1) + bank.motorShare(2);
        check("rolling right is the right pair easing off: 0 and 3 at " + r(right * 50)
                + "% against " + r(left * 50) + "%", left > right + 0.3);
        // And each propeller that is drawn is turned by the motor standing under it. Stick by stick,
        // with the throttle shut: what speeds up has to be on the side that has to push.
        for (int[] t : new int[][] { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } }) {
            Quad q = fresh();
            q.armed = true;
            q.stickRoll = t[0];
            q.stickPitch = t[1];
            run(q, 0.3);
            boolean asAsked = true;
            for (int p = 0; p < 4; p++) {
                double[] hub = Airframe.HUB[p];
                // Right roll: the left pair pushes. Nose down: the back pair.
                boolean pushes = t[0] * -hub[0] + t[1] * -hub[1] > 0;
                asAsked &= q.motor[Airframe.MOTOR[p]] > 0.12 == pushes;
            }
            check("roll " + t[0] + " pitch " + t[1] + " at no throttle: the propellers that turn are the right two", asAsked);
        }
        Quad still = fresh();
        still.armed = true;
        run(still, 0.2);
        check("armed and nothing asked, all four idle", still.motorShare(0) == Quad.IDLE && still.motorShare(3) == Quad.IDLE);
        // Turning left is the clockwise pair, which on this frame is front right and rear left.
        Quad turn = fresh();
        turn.armed = true;
        turn.throttle = 0.5;
        turn.stickYaw = -1;
        run(turn, 0.3);
        check("turning left is front right and rear left running ahead",
                turn.motor[Airframe.MOTOR[0]] > turn.motor[Airframe.MOTOR[1]]
                && turn.motor[Airframe.MOTOR[2]] > turn.motor[Airframe.MOTOR[3]]);
    }

    private static void switchDetents() {
        for (double rest : new double[]{ -1, 0, 1 }) {
            Radio r = new Radio();
            int ch = 7;
            r.chMode = ch;
            r.min[ch] = -1; r.max[ch] = 1; r.mid[ch] = (float) rest;   // centre taken where it sat
            r.raw[ch] = -1;
            check("switch resting at " + r(rest) + ": low detent reads 0, got " + r.switchPos(ch),
                    r.switchPos(ch) == 0);
            r.raw[ch] = 0;
            check("switch resting at " + r(rest) + ": middle reads 1, got " + r.switchPos(ch),
                    r.switchPos(ch) == 1);
            r.raw[ch] = 1;
            check("switch resting at " + r(rest) + ": high detent reads 2, got " + r.switchPos(ch),
                    r.switchPos(ch) == 2);
        }
        Radio flipped = new Radio();
        flipped.min[3] = -1; flipped.max[3] = 1; flipped.invert[3] = true;
        flipped.raw[3] = -1;
        check("a reversed switch turns round: low reads 2, got " + flipped.switchPos(3),
                flipped.switchPos(3) == 2);

        // A calibration cut short leaves no travel at all; idle is the only safe throttle then.
        Radio broken = new Radio();
        broken.chThrottle = 2;
        broken.min[2] = 0.5f; broken.max[2] = 0.5f; broken.mid[2] = 0.5f;
        broken.invert[2] = true;
        broken.raw[2] = 0.5f;
        check("a collapsed throttle calibration reads idle, got " + r(broken.throttle()),
                broken.throttle() < 1e-9);
    }

    /** Wind pushes the drone along with it and then stops; it does not keep accelerating. */
    private static void windIsBounded() {
        // The server's sandbox: a weak drain lasts twice as long, a strong one runs out sooner.
        double[] used = new double[3];
        double[] drains = { 1, 0.5, 1.5 };
        for (int i = 0; i < 3; i++) {
            Quad d = fresh();
            d.drain = drains[i];
            d.throttle = hoverThrottle();
            run(d, 20.0);
            used[i] = d.mah;
        }
        check("the server's battery drain: weak uses half, strong half as much again, "
                        + r(used[1] / used[0]) + " and " + r(used[2] / used[0]),
                Math.abs(used[1] / used[0] - 0.5) < 0.02 && Math.abs(used[2] / used[0] - 1.5) < 0.02);

        Quad q = fresh();
        q.throttle = hoverThrottle();
        q.windMean[0] = 5;                       // five metres a second from the west
        q.gustiness = 0;                         // steady air first, so the number is readable
        q.turbulence = 0;
        run(q, 25.0);
        check("a drone left alone drifts with the wind, not past it: " + r(q.vel[0]) + " m/s",
                q.vel[0] > 2.0 && q.vel[0] < 5.2);

        Quad gusty = fresh();
        gusty.throttle = hoverThrottle();
        gusty.windMean[0] = 5;
        double worst = 0;
        for (int i = 0; i < 1800; i++) {         // half a minute of gusting
            gusty.step(1 / 60.0);
            worst = Math.max(worst, gusty.groundSpeed());
        }
        check("gusts move it about without running away: worst " + r(worst * 3.6) + " km/h",
                worst * 3.6 > 5 && worst * 3.6 < 45);
    }

    /**
     * A roll and a flip have to keep turning the same way all the way round, with the picture
     * moving the same small amount every frame. The numbers themselves are written in -180..180,
     * so a step is measured the short way round: +179 to -179 is two degrees of turning, not
     * three hundred and fifty eight.
     */
    private static void rotationKeepsGoing() {
        for (int axis = 0; axis < 2; axis++) {
            Quad q = fresh();
            q.throttle = 0.5;
            if (axis == 0) q.stickRoll = 1; else q.stickPitch = -1;
            String what = axis == 0 ? "roll" : "flip";
            double worstStep = 0, turned = 0;
            double prev = axis == 0 ? q.vpRoll() : q.vpPitch();
            for (int i = 0; i < 180; i++) {             // three seconds, several turns
                q.step(1 / 60.0);
                double now = axis == 0 ? q.vpRoll() : q.vpPitch();
                double step = shortWay(now - prev);
                worstStep = Math.max(worstStep, Math.abs(step));
                turned += step;
                prev = now;
            }
            turned = Math.abs(turned);
            check(what + ": the angle never jumps, worst step " + r(worstStep) + " deg",
                    worstStep < 25);
            if (axis == 0) {
                check("roll: it keeps turning the same way, " + r(turned) + " deg in three seconds",
                        turned > 1500);
            }
        }
    }

    /**
     * The drone must fly where the picture is pointing, from every heading - not just from the
     * one the tests happened to start at. Drone converts the flight model's place into the
     * game's with x east and y south: gx = pos[0], gy = -pos[1]. The camera reports a heading
     * in those same game axes, so flying forward has to move the drone along it.
     */
    private static void fliesWhereItLooks() {
        for (double heading : new double[]{ 0, 90, 180, 270, 45 }) {
            Quad q = new Quad();
            q.camAngle = 0;
            q.reset(0, 0, 10, heading);
            q.armed = true;
            q.angleMode = true;
            q.throttle = 0.62;
            q.stickPitch = 1;                       // nose down: fly forward
            run(q, 3.0);

            double gx = q.pos[0], gy = -q.pos[1];   // the same conversion Drone does
            double travelled = Math.sqrt(gx * gx + gy * gy);
            double wentTo = Math.toDegrees(Math.atan2(gy, gx));
            double facing = q.vpYaw();
            double off = Math.abs(((wentTo - facing) % 360 + 540) % 360 - 180);

            check("facing " + r(heading) + ": moved " + r(travelled) + " m towards " + r(wentTo)
                            + " while the camera said " + r(facing) + ", off by " + r(off),
                    travelled > 3 && off < 12);
        }
    }

    /**
     * Bank right, go right. The forward tests all passed while this was wrong, because flying
     * forward does not care which way the lateral axis points - and this is the one the pilot
     * actually felt: "it banks right and flies left, accelerating".
     */
    private static void banksTowardsItsLean() {
        for (double heading : new double[]{ 0, 90, 180, 270 }) {
            Quad q = new Quad();
            q.camAngle = 0;
            q.reset(0, 0, 50, heading);
            q.armed = true;
            q.angleMode = true;
            q.throttle = 0.62;
            q.stickRoll = 1;                       // hold it over to the right
            run(q, 2.5);

            double gx = q.pos[0], gy = -q.pos[1];                 // game axes, x east y south
            double wentTo = Math.toDegrees(Math.atan2(gy, gx));
            // Right of the camera's heading is heading + 90 in the game's axes.
            double expected = heading + 90;
            double off = Math.abs(((wentTo - expected) % 360 + 540) % 360 - 180);
            double moved = Math.sqrt(gx * gx + gy * gy);

            check("facing " + r(heading) + ", banked right: moved " + r(moved) + " m towards "
                            + r(wentTo) + ", right of the nose is " + r(expected)
                            + ", off by " + r(off),
                    moved > 2 && off < 15);
            check("and the picture says right side down, roll " + r(q.vpRoll()), q.vpRoll() > 10);
        }
    }

    /**
     * The check that would have caught the swinging: rebuild the camera from the three angles
     * the mod hands Viewpoint and compare it with the camera the drone really has, all the way
     * through a flip and a roll, with the camera tilted on the frame. Both where it looks and
     * which way up it is have to match - a picture that stays pointed right but rolls about on
     * its own is exactly what the pilot saw.
     */
    private static void pictureFollowsTheDrone() {
        // Rolling, flipping backwards, and flipping forwards - the last one takes the camera
        // down through straight-down, which is the crossing the pilot reported as a snap.
        for (int axis = 0; axis < 3; axis++) {
            Quad q = fresh();
            q.camAngle = 25;                       // the tilt is what makes this hard
            q.throttle = 0.5;
            if (axis == 0) q.stickRoll = 1;
            else if (axis == 1) q.stickPitch = -1;
            else q.stickPitch = 1;
            String what = axis == 0 ? "roll" : axis == 1 ? "backflip" : "forward flip";

            double worstLook = 0, worstUp = 0;
            for (int i = 0; i < 240; i++) {        // four seconds, several turns
                q.step(1 / 60.0);
                double[] trueF = gameAxes(q.camForward());
                double[] trueU = gameAxes(q.camUp());
                double[] shownF = shownForward(q.vpYaw(), q.vpPitch());
                double[] shownU = shownUp(q.vpYaw(), q.vpPitch(), q.vpRoll());
                worstLook = Math.max(worstLook, angleBetween(trueF, shownF));
                worstUp = Math.max(worstUp, angleBetween(trueU, shownU));
            }
            check(what + " with a tilted camera: the view points where the drone looks, worst "
                    + r(worstLook) + " deg", worstLook < 3);
            check(what + " with a tilted camera: and it is the right way up, worst "
                    + r(worstUp) + " deg", worstUp < 3);
        }
    }

    /**
     * The crossing the pilot actually found: nosing over slowly until the camera looks straight
     * down, and then past it.
     *
     * Turning at full rate skips the pole in a single frame, which is why every fast test missed
     * this. Held at a crawl the camera sits right on it frame after frame - and that is where a
     * view direction pinned at the pitch limit, or a roll solved with the wrong sign, shows up
     * as the picture spinning while the drone keeps turning smoothly.
     */
    private static void slowlyLookingStraightDown() {
        Quad q = fresh();
        q.camAngle = 25;                           // so the camera reaches vertical before the body
        q.throttle = 0.5;
        q.stickPitch = 0.09;                       // about twenty degrees a second

        q.step(1 / 60.0);                          // one step first, so the camera is on its tilt
        double[] prevF = shownForward(q.vpYaw(), q.vpPitch());
        double[] prevU = shownUp(q.vpYaw(), q.vpPitch(), q.vpRoll());
        double worstTurn = 0, worstRoll = 0, worstLook = 0, steepest = 0;
        for (int i = 0; i < 600; i++) {            // ten seconds, right over the top and past it
            q.step(1 / 60.0);
            double[] shownF = shownForward(q.vpYaw(), q.vpPitch());
            double[] shownU = shownUp(q.vpYaw(), q.vpPitch(), q.vpRoll());
            // The numbers themselves do swing hard right on the pole - the heading turns a
            // hundred degrees in a frame and the roll takes it straight back - because a pitch
            // of 89 is as steep as Viewpoint goes. What matters is that the picture they add up
            // to creeps round with the drone, so both of its axes are measured, not the numbers.
            worstTurn = Math.max(worstTurn, angleBetween(prevF, shownF));
            worstRoll = Math.max(worstRoll, angleBetween(prevU, shownU));
            worstLook = Math.max(worstLook, angleBetween(gameAxes(q.camForward()), shownF));
            worstLook = Math.max(worstLook, angleBetween(gameAxes(q.camUp()), shownU));
            steepest = Math.min(steepest, q.camForward()[2]);
            prevF = shownF;
            prevU = shownU;
        }
        check("the slow nose over really does pass straight down, steepest "
                + r(Math.toDegrees(Math.asin(steepest))) + " deg", steepest < -0.9995);
        check("crossing it, the view creeps round: worst frame step " + r(worstTurn) + " deg",
                worstTurn < 3);
        check("and the picture does not spin on its own: worst frame step " + r(worstRoll) + " deg",
                worstRoll < 8);
        check("and the picture still matches the drone, worst " + r(worstLook) + " deg",
                worstLook < 3);
    }

    /** The flight model works in east-north-up; the game and Viewpoint count y southwards. */
    private static double[] gameAxes(double[] enu) {
        return new double[]{ enu[0], -enu[1], enu[2] };
    }

    private static double[] shownForward(double yaw, double pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new double[]{ Math.cos(y) * Math.cos(p), Math.sin(y) * Math.cos(p), Math.sin(p) };
    }

    /**
     * The up vector the way Viewpoint really builds it, not the way it ought to: its level right
     * times the sine of the roll, plus the world up times the cosine, squared up against the
     * view direction afterwards. Reconstructing the picture from the engine's own formula rather
     * than from the textbook one is what makes these checks able to see the lurch at all.
     */
    private static double[] shownUp(double yaw, double pitch, double roll) {
        double[] d = shownForward(yaw, pitch);
        double flat = Math.hypot(d[0], d[1]);
        double rx = flat > 1e-9 ? -d[1] / flat : 0, ry = flat > 1e-9 ? d[0] / flat : 0;
        double sr = Math.sin(Math.toRadians(roll)), cr = Math.cos(Math.toRadians(roll));
        double[] hint = { rx * sr, ry * sr, cr };
        double along = hint[0] * d[0] + hint[1] * d[1] + hint[2] * d[2];
        double[] up = { hint[0] - along * d[0], hint[1] - along * d[1], hint[2] - along * d[2] };
        double len = Math.sqrt(up[0] * up[0] + up[1] * up[1] + up[2] * up[2]);
        return len > 1e-9 ? new double[]{ up[0] / len, up[1] / len, up[2] / len } : up;
    }

    private static void disarmedFalls() {
        Quad q = fresh();
        q.armed = false;
        q.throttle = 1;                                 // throttle means nothing while disarmed
        run(q, 1.0);
        check("a disarmed quad falls, vz = " + r(q.vel[2]), q.vel[2] < -8);
    }

    /** The 4S pack at a mixed throttle sags as it goes. */
    /**
     * An empty pack has to end the flight. It used to leave nine tenths of the thrust at nought
     * per cent, because the sag was taken straight instead of squared and a spent pack's
     * internal resistance never rose - so the drone flew on indefinitely past empty.
     */
    private static void anEmptyPackCannotFly() {
        Quad q = fresh();
        q.mah = q.capacityMah;                      // flown flat
        q.throttle = 1;
        // Measured over seconds rather than over one, because a flat pack does not switch off
        // - the controllers cut at three volts a cell, the pack springs back the moment it is
        // not being asked for anything, and they let a little through again. That buys one
        // last weak push, about a second of it, and this used to be checked inside exactly
        // that second: it wanted the drone already in free fall at one second, which only a
        // model with no sputter in it can manage. What has to be true is that the flight ends,
        // so that is what is asked - it never climbs, and shortly after it is falling.
        run(q, 2.0);
        check("at nought per cent, full throttle will not hold it up: " + r(q.vel[2]) + " m/s",
                q.vel[2] < -2);
        run(q, 3.0);
        check("and a moment later it is falling out of the sky: " + r(q.vel[2]) + " m/s",
                q.vel[2] < -7);

        Quad fresher = fresh();
        fresher.throttle = 1;
        run(fresher, 1.0);
        check("and on a charged pack the same stick climbs hard: " + r(fresher.vel[2]) + " m/s",
                fresher.vel[2] > 10);
    }

    /**
     * Winter is a bargain, and both halves of it are real. Cold air is denser, so the props
     * bite harder and the quad punches better; a cold pack hands over a good deal less of its
     * charge and sags twice as hard doing it. This is why pilots keep packs inside their coats
     * and still come home early in January.
     */
    private static void winterCutsThePackDown() {
        // Gently, where the pack is barely being asked for anything: here the denser air wins
        // and the quad is a shade livelier than it is in summer.
        Quad warm = fresh(), cold = fresh();
        cold.ambientC = -10;
        warm.throttle = 0.35; cold.throttle = 0.35;
        run(warm, 0.5); run(cold, 0.5);
        check("in the cold it is a shade livelier when asked gently: " + r(cold.vel[2])
                + " against " + r(warm.vel[2]) + " m/s", cold.vel[2] > warm.vel[2]);

        // And wide open, where the pack is the limit: the cold one cannot deliver, which is the
        // thing winter pilots actually complain about.
        Quad warmFull = fresh(), coldFull = fresh();
        coldFull.ambientC = -10;
        warmFull.throttle = 1; coldFull.throttle = 1;
        run(warmFull, 0.5); run(coldFull, 0.5);
        // Wide open the pack is the limit and the cold one gives less. How much less depends on
        // the pack: this one is a good low resistance build, so the cold costs it a tenth
        // rather than a third - which is exactly why pilots pay for good packs in winter.
        check("but wide open it gives less: " + r(coldFull.vel[2]) + " against "
                + r(warmFull.vel[2]) + " m/s", coldFull.vel[2] < warmFull.vel[2] * 0.95);

        Quad hot = fresh(), icy = fresh();
        icy.ambientC = -10;
        hot.throttle = 0.5; icy.throttle = 0.5;
        run(hot, 60.0); run(icy, 60.0);
        check("but the cold pack is further through itself: " + r(icy.soc() * 100) + "% against "
                + r(hot.soc() * 100) + "%", icy.soc() < hot.soc() - 0.05);
        check("and it sags harder doing it: " + r(icy.volts) + "V against " + r(hot.volts) + "V",
                icy.volts < hot.volts - 0.5);
    }

    /**
     * Rain does not stop a quad at once - pilots fly in drizzle - but water finds the motors in
     * the end, and the first sign is the motors missing a beat rather than a clean failure.
     */
    private static void rainSoaksItThrough() {
        Quad q = fresh();
        q.rain = 1;
        q.throttle = 0.5;
        run(q, 60.0);
        check("a minute of hard rain soaks it part way, wet " + r(q.wet * 100) + "%",
                q.wet > 0.4 && q.wet < 0.9);

        Quad lying = fresh();
        lying.wet = 1;
        lying.armed = false;
        run(lying, 120.0);
        check("lying about it hardly dries, still " + r(lying.wet * 100) + "%", lying.wet > 0.7);
        Quad flown = fresh();
        flown.wet = 1;
        flown.armed = true;
        flown.throttle = 0.5;
        run(flown, 75.0);
        check("flown under a roof it blows itself dry, " + r(flown.wet * 100) + "% after 75 s",
                flown.wet < 0.4 && flown.wet > 0.05);

        // And what water does: a motor stops for a moment, seen on it and felt as a corner dropping.
        Quad soaked = fresh(), fine = fresh();
        int stopped = 0;
        double tilt = 0, steady = 0;
        for (Quad d : new Quad[] { soaked, fine }) { d.armed = true; d.throttle = 0.5; d.rain = 1; }
        fine.rain = 0;
        soaked.wet = 1;
        for (int i = 0; i < 600; i++) {
            soaked.step(1 / 60.0);
            fine.step(1 / 60.0);
            boolean dead = false;
            for (double m : soaked.motor) dead |= m == 0;
            if (dead) stopped++;
            tilt = Math.max(tilt, 1 - soaked.bodyAxis(2)[2]);
            steady = Math.max(steady, 1 - fine.bodyAxis(2)[2]);
        }
        check("soaked, a motor stops now and then: " + stopped + " frames of 600", stopped > 60 && stopped < 350);
        check("and the drone is thrown about by it, " + r(tilt) + " against " + r(steady), tilt > 0.02 && tilt > steady * 3);

        // The server's "off": soaked through, and never a beat missed.
        Quad sealed = fresh();
        sealed.armed = true; sealed.throttle = 0.5; sealed.rain = 1; sealed.wet = 1; sealed.misfires = 0;
        int missed = 0;
        for (int i = 0; i < 600; i++) {
            sealed.step(1 / 60.0);
            for (double m : sealed.motor) if (m == 0) { missed++; break; }
        }
        check("with the server's rain in the motors off, a soaked drone never misses", missed == 0);

        Quad mild = fresh();
        mild.armed = true; mild.throttle = 0.5; mild.rain = 1; mild.wet = 1; mild.misfires = 0.5;
        int mildly = 0;
        for (int i = 0; i < 600; i++) {
            mild.step(1 / 60.0);
            for (double m : mild.motor) if (m == 0) { mildly++; break; }
        }
        check("and mild, it misses less than realistic: " + mildly + " frames against " + stopped,
                mildly > 0 && mildly < stopped);
    }

    /**
     * The four things a lithium pack does that a number going down does not.
     *
     * The curve has a plateau in the middle, the sag takes a second to let go of, hammering it
     * gets less out of it, and it warms itself up as it works.
     */
    private static void thePackBehavesLikeAPack() {
        // The shape. A real cell holds the middle of its range and then falls off a cliff; the
        // old two-term curve read a fifth left as 3.50, which is a cell nearly done.
        check("full is 4.20 a cell, got " + r(Quad.restingCell(1)),
                Math.abs(Quad.restingCell(1) - 4.20) < 0.001);
        check("half is about 3.82, got " + r(Quad.restingCell(0.5)),
                Math.abs(Quad.restingCell(0.5) - 3.82) < 0.02);
        check("a fifth left is about 3.70, got " + r(Quad.restingCell(0.2)),
                Math.abs(Quad.restingCell(0.2) - 3.70) < 0.02);
        check("and the last tenth falls away, " + r(Quad.restingCell(0.1)) + " to "
                + r(Quad.restingCell(0)), Quad.restingCell(0.1) - Quad.restingCell(0) > 0.25);
        check("the middle is flatter than the ends",
                Quad.restingCell(0.6) - Quad.restingCell(0.4)
                        < Quad.restingCell(1.0) - Quad.restingCell(0.8));

        // The spring back. Punch it, let go, and the reading must not jump straight up.
        Quad q = fresh();
        q.armed = true;
        q.throttle = 1;
        run(q, 2.0);
        double punched = q.volts;
        q.throttle = 0.33;
        run(q, 0.05);
        double justAfter = q.volts;
        run(q, 3.0);
        double settled = q.volts;
        check("a punch pulls the pack down, " + r(punched) + "V", punched < q.restVolts - 0.8);
        // And never below where a lithium pack can go. A flight recording caught five and a
        // half volts across four cells, which is not a sag, it is arithmetic nobody checked:
        // the model was taking the current the stick asked for however little the pack had
        // left to give it.
        check("but never below two and a half volts a cell, got " + r(punched / q.cells),
                punched / q.cells > 2.5);
        check("letting go does not put it straight back: " + r(justAfter) + "V against "
                + r(settled) + "V later", settled - justAfter > 0.15);
        check("and a few seconds later it is back near resting, " + r(settled) + " of "
                + r(q.restVolts), q.restVolts - settled < 0.6);

        // Hammering it. The same seconds at full throttle take more out of the pack than the
        // current alone accounts for.
        // Worked flat out on a half-empty pack, the current it actually draws is well under
        // what the stick asks for, because the voltage in front of the motors has fallen.
        Quad tired = fresh();
        tired.armed = true;
        tired.mah = tired.capacityMah * 0.75;
        tired.throttle = 1;
        run(tired, 0.5);
        check("a tired pack cannot give its rated current: " + r(tired.amps) + " A of "
                + r(tired.maxAmps), tired.amps < tired.maxAmps * 0.9 && tired.amps > 10);

        // Two thirds of the way through a good pack, pulling hard but not flat out - the
        // moment the black box caught going wrong. The recording had two and a half volts a
        // cell at forty amps there, the speed controllers cut, and the drone sank with eighty
        // per cent throttle on the stick. A fresh pack holds three and a third.
        Quad third = fresh();
        third.armed = true;
        third.mah = third.capacityMah * 0.65;
        third.throttle = 0.8;
        run(third, 2.0);
        check("two thirds through a good pack it still holds its voltage: "
                + r(third.volts / third.cells) + " V a cell at " + r(third.amps) + " A",
                third.volts / third.cells > 3.2);
        check("and it still climbs on it: " + r(third.vel[2]) + " m/s", third.vel[2] > 1);

        // And the same moment on a cheap or worn pack, which is the whole of what makes one
        // worse: the sag in the middle of the flight is a property of the pack, not of the
        // game. Crafting a bad pack later is this number and nothing else.
        Quad worn = fresh();
        worn.armed = true;
        worn.resistance = 0.040;
        worn.mah = worn.capacityMah * 0.65;
        worn.throttle = 0.8;
        run(worn, 2.0);
        check("a worn pack does sag there: " + r(worn.volts / worn.cells) + " against "
                + r(third.volts / third.cells) + " V a cell",
                worn.volts / worn.cells < third.volts / third.cells - 0.15);

        // Proper cold, which is not the same as cold.
        //
        // The first chill curve is full at minus ten and flat below it, so the pilot flew at
        // minus eighty and asked what it was meant to change - nothing did. A pack at minus
        // twenty gives about half of itself and at minus forty it is a brick, so the second
        // regime has to be there, and ordinary winter has to be left alone.
        Quad mild = fresh();
        mild.ambientC = -10;
        mild.packC = -10;
        mild.armed = true;
        mild.throttle = 1;
        run(mild, 0.5);
        Quad frozen = fresh();
        frozen.ambientC = -40;
        frozen.packC = -40;
        frozen.armed = true;
        frozen.throttle = 1;
        run(frozen, 0.5);
        check("a frozen pack holds far less than a merely cold one: "
                + r(frozen.usableMah) + " against " + r(mild.usableMah) + " mAh",
                frozen.usableMah < mild.usableMah * 0.75);
        check("and it cannot give the current either: " + r(frozen.amps) + " A against "
                + r(mild.amps), frozen.amps < mild.amps * 0.7);
        check("ordinary winter is untouched by that second curve",
                Math.abs(mild.usableMah - fresh().capacityMah * 0.65) < 1);

        Quad hard = fresh();
        hard.armed = true;
        hard.throttle = 1;
        double before = hard.mah;
        run(hard, 10.0);
        double counted = hard.amps * 1000.0 * 10.0 / 3600.0;
        check("ten seconds wide open costs more than the amps say: " + r(hard.mah - before)
                + " against " + r(counted) + " mAh", hard.mah - before > counted * 1.02);

        // And it warms itself: a pack worked hard comes down warmer than the air.
        Quad warmed = fresh();
        warmed.ambientC = 0;
        warmed.armed = true;
        warmed.throttle = 1;
        run(warmed, 60.0);
        check("a minute wide open warms the pack, " + r(warmed.packC) + "C in 0C air",
                warmed.packC > 4 && warmed.packC < 45);

        // Fire. Hovering over it the motors are past giving all they have in under ten seconds, and
        // away from it they come back.
        Quad hot = new Quad();
        hot.reset(0, 0, 50, 0);
        hot.armed = true;
        hot.throttle = 0.34;
        for (int i = 0; i < 60; i++) hot.step(0.05);
        double coolC = hot.hottestMotor(), coolPack = hot.packC;
        hot.fireC = 250;
        for (int i = 0; i < 160; i++) hot.step(0.05);
        double inFire = hot.hottestMotor();
        check("eight seconds in a fire cook the motors: " + r(coolC) + " then " + r(inFire), inFire > 90 && coolC < 60);
        check("and the pack, " + r(coolPack) + " then " + r(hot.packC), hot.packC > coolPack + 20);
        hot.fireC = 0;
        for (int i = 0; i < 1200; i++) hot.step(0.05);
        check("out of it they cool: " + r(hot.hottestMotor()), hot.hottestMotor() < 70);
    }

    private static void packRunsDown() {
        Quad q = fresh();
        q.throttle = 0.5;
        double v0 = q.volts;
        run(q, 60.0);
        // A good pack sags, but not catastrophically: half a volt over a minute of half
        // throttle is the pack working, not the pack dying.
        check("voltage sags under load, " + r(v0) + " -> " + r(q.volts), q.volts < v0 - 0.4);
        // In milliamp hours, not as a share of the pack: this is about how hard the motors
        // pull, and that does not change when a different pack is bolted on. Worded as a share
        // it quietly meant "a tenth of 2600", and the day the pack became 1300 the words were
        // wrong while the check still passed.
        check("a minute at half throttle eats 250..650 mAh, used " + r(q.mah) + " mAh",
                q.mah > 250 && q.mah < 650);
        // Half throttle is harder work than flying usually is, so this is the short end of
        // what the pack gives: hovering goes nearly three times as far.
        //
        // The pack is a 4S 2200 (DVD 08.12.2026: a 1300's three to four minutes was too short a
        // game), so the 1300's 2.5..5 minutes goes up by its size, 2200 / 1300.
        double minutes = q.capacityMah / q.mah;
        check("so the pack lasts 4..8.5 minutes at half throttle, got " + r(minutes) + " min",
                minutes > 4 && minutes < 8.5);
    }

    /**
     * A Tinywhoop on one cell (DVD 27.11.2026): a punch on a fresh pack sags it hard, as a 1S
     * whoop does, but not into the ESC cut - and it still climbs. The spec is VFPV_Debug.lua's.
     */
    private static void aWhoopOnOneCell() {
        Quad q = new Quad();
        Predict.applySpec(q, Predict.parse(
                "mass=0.03;twr=4;drag=0.6;cells=1;capacity=300;maxAmps=12;packR=55;maxLean=50;"),
                new StringBuilder());
        q.camAngle = 0;
        q.reset(0, 0, 10, 0);
        q.armed = true;
        q.throttle = 1;
        double low = 9;
        for (double t = 0; t < 2; t += 1 / 60.0) { q.step(1 / 60.0); low = Math.min(low, q.volts); }
        check("a 1S punch sags it under 3.8 V, to " + r(low), low < 3.8);
        check("but not into the cut at 3.1, lowest " + r(low), low > 3.1);
        check("and it climbs, " + r(q.vel[2]) + " m/s", q.vel[2] > 3);

        // On the keys: off the ground with W alone, and away at a whoop's pace, not a crawl.
        // Rotor drag goes with the mass; taken as the 5"'s it held this to 6 km/h.
        Quad k = new Quad();
        Predict.applySpec(k, Predict.parse(
                "mass=0.03;twr=4;drag=0.6;cells=1;capacity=300;maxAmps=12;packR=55;maxLean=50;"),
                new StringBuilder());
        k.camAngle = 0;
        k.reset(0, 0, 0.04, 0);
        k.armed = true;
        k.clearance = 0;
        Assist keys = new Assist();
        double startZ = k.pos[2];
        for (double t = 0; t < 10; t += 1 / 60.0) {
            k.clearance = k.pos[2] - startZ;
            keys.fly(k, 1, 0, 0, 1 / 60.0);
            k.step(1 / 60.0);
            // The floor, as the game has one: standing on it, it stays where it stands.
            if (k.pos[2] < startZ) { k.pos[2] = startZ; k.vel[0] = k.vel[1] = k.vel[2] = 0; }
        }
        check("on the keys W alone takes a whoop off the ground, " + r(k.pos[2] - startZ) + " m",
                k.pos[2] - startZ > 0.3);
        // About 14.5 at the keys' 30 degrees; the bug held it to 6.
        check("and away at a whoop's pace, " + r(k.groundSpeed() * 3.6) + " km/h", k.groundSpeed() * 3.6 > 12);

        // Into a 4 m/s wind on the keys it still gets upwind: it may lean as far as angle mode lets it.
        Quad w = new Quad();
        Predict.applySpec(w, Predict.parse(
                "mass=0.03;twr=4;drag=0.6;cells=1;capacity=300;maxAmps=12;packR=55;maxLean=50;"),
                new StringBuilder());
        w.camAngle = 0;
        w.reset(0, 0, 3, 0);
        w.armed = true;
        w.turbulence = 0;
        w.gustiness = 0;
        double[] nose = w.bodyAxis(0);
        w.windMean[0] = -4 * nose[0];
        w.windMean[1] = -4 * nose[1];
        Assist upwind = new Assist();
        for (double t = 0; t < 10; t += 1 / 60.0) { upwind.fly(w, 1, 0, 0, 1 / 60.0); w.step(1 / 60.0); }
        double gain = w.vel[0] * nose[0] + w.vel[1] * nose[1];
        check("a whoop on the keys gets upwind into 4 m/s, " + r(gain) + " m/s", gain > 1);
    }

    // ---- helpers

    /** The keyboard's easy flight: keys are where to go, and let go it stops and hangs. */
    private static void easyFlight() {
        Quad q = fresh();
        Assist a = new Assist();
        double most = 0;
        for (double t = 0; t < 4; t += 1 / 60.0) {
            a.fly(q, 1, 0, 0, 1 / 60.0);
            q.step(1 / 60.0);
            double[] e = q.euler();
            most = Math.max(most, Math.max(Math.abs(Math.toDegrees(e[0])), Math.abs(Math.toDegrees(e[1]))));
        }
        check("W held four seconds is " + Assist.SPEED + " m/s east, the way it faces: " + r(q.vel[0])
                + " east, " + r(q.vel[1]) + " north", Math.abs(q.vel[0] - Assist.SPEED) < 0.7 && Math.abs(q.vel[1]) < 0.5);
        check("and it keeps its height doing it: " + r(q.pos[2]), Math.abs(q.pos[2] - 10) < 1);
        check("never leaning past " + Assist.LEAN + " degrees, " + r(most), most < Assist.LEAN + 3);

        for (double t = 0; t < 3; t += 1 / 60.0) { a.fly(q, 0, 0, 0, 1 / 60.0); q.step(1 / 60.0); }
        check("let go, and in three seconds it has stopped: " + r(q.groundSpeed()) + " m/s", q.groundSpeed() < 0.4);
        double h = q.pos[2];
        for (double t = 0; t < 3; t += 1 / 60.0) { a.fly(q, 0, 0, 0, 1 / 60.0); q.step(1 / 60.0); }
        check("and it hangs there: " + r(q.pos[2] - h) + " m in three seconds", Math.abs(q.pos[2] - h) < 0.3);

        Quad side = fresh();
        Assist b = new Assist();
        for (double t = 0; t < 3; t += 1 / 60.0) { b.fly(side, 0, 1, 0, 1 / 60.0); side.step(1 / 60.0); }
        check("D goes to the right of the nose, which facing east is south, at " + Assist.SPEED + " m/s: "
                + r(side.vel[1]), Math.abs(side.vel[1] + Assist.SPEED) < 0.7 && Math.abs(side.vel[0]) < 0.5);
        for (double t = 0; t < 3; t += 1 / 60.0) { b.fly(side, 0, 0, 0, 1 / 60.0); side.step(1 / 60.0); }
        check("and let go it stops sideways too: " + r(side.groundSpeed()), side.groundSpeed() < 0.4);

        Quad climb = fresh();
        Assist c = new Assist();
        for (double t = 0; t < 3; t += 1 / 60.0) { c.fly(climb, 0, 0, 1, 1 / 60.0); climb.step(1 / 60.0); }
        check("Space climbs at " + Assist.CLIMB + " m/s: " + r(climb.vel[2]), Math.abs(climb.vel[2] - Assist.CLIMB) < 0.5);
        for (double t = 0; t < 3; t += 1 / 60.0) { c.fly(climb, 0, 0, -1, 1 / 60.0); climb.step(1 / 60.0); }
        check("and C comes down as fast: " + r(climb.vel[2]), Math.abs(climb.vel[2] + Assist.CLIMB) < 0.5);
    }

    /**
     * Its own air (DVD 08.12.2026: "врезаться в свой же воздух"): the vortex ring on a punch out
     * of a dive, gone when flying out sideways or dropping on idle; the wake left behind; the
     * ceiling pulling it up; the ground's reach going with the size of the propeller.
     */
    private static void itsOwnAir() {
        double hover = hoverThrottle();
        Quad punch = fresh();
        punch.vel[2] = -6;
        punch.throttle = 0.6;
        double ring = 0;
        for (int i = 0; i < 30; i++) { punch.step(1 / 60.0); ring = Math.max(ring, punch.wash()); }
        Quad idle = fresh();
        idle.vel[2] = -6;
        idle.throttle = 0;
        double clean = 0;
        for (int i = 0; i < 30; i++) { idle.step(1 / 60.0); clean = Math.max(clean, idle.wash()); }
        Quad out = fresh();
        out.vel[2] = -6;
        out.vel[0] = 12;
        out.throttle = 0.6;
        double away = 0;
        for (int i = 0; i < 30; i++) { out.step(1 / 60.0); away = Math.max(away, out.wash()); }
        check("punching out of a 6 m/s drop rings it (" + r(ring) + "), a drop on idle does not (" + r(clean)
                + "), nor flying out forward at 12 m/s (" + r(away) + ")", ring > 0.5 && clean < 0.1 && away < 0.1);
        Quad kept = fresh();
        kept.vrsLoss = 0;
        kept.vel[2] = -6;
        kept.throttle = 0.6;
        for (int i = 0; i < 30; i++) kept.step(1 / 60.0);
        check("and in the ring it sags: " + r(punch.vel[2]) + " against " + r(kept.vel[2]) + " m/s without",
                punch.vel[2] < kept.vel[2] - 0.2);

        // Hanging still it leaves its air sinking below; dropped a metre and a half into it, it
        // sinks faster than a quad in clean air, and is shaken.
        Quad hung = fresh();
        Quad clear = fresh();
        clear.wakeLife = 0;
        double dirt = 0;
        for (Quad q : new Quad[] { hung, clear }) {
            q.throttle = hover;
            run(q, 1.5);
            q.pos[2] -= 1.5;
            q.vel[0] = q.vel[1] = q.vel[2] = 0;
            for (int i = 0; i < 12; i++) { q.step(1 / 60.0); if (q == hung) dirt = Math.max(dirt, q.wakeDirt()); }
        }
        check("dropped into the air it left, it loses lift: " + r(hung.vel[2]) + " against " + r(clear.vel[2])
                + " m/s, churn " + r(dirt) + " m/s", hung.vel[2] < clear.vel[2] - 0.15 && dirt > 1);

        // Under a ceiling it is sucked up.
        Quad roofed = fresh();
        roofed.overhead = 0.13;
        roofed.throttle = hover;
        run(roofed, 0.5);
        Quad open = fresh();
        open.throttle = hover;
        run(open, 0.5);
        check("a ceiling close above pulls it up: " + r(roofed.vel[2]) + " against " + r(open.vel[2]) + " m/s",
                roofed.vel[2] > open.vel[2] + 0.05);

        // The cushion reaches 2.4 propeller radii: a five inch feels the floor 10 cm under, a
        // 30 g whoop does not.
        double[] gain = new double[2];
        for (int w = 0; w < 2; w++) {
            double[] v = new double[2];
            for (int g = 0; g < 2; g++) {
                Quad q = fresh();
                if (w == 1) q.mass = 0.03;
                q.throttle = 0.4;
                q.clearance = g == 0 ? 0.10 : Double.POSITIVE_INFINITY;
                run(q, 0.3);
                v[g] = q.vel[2];
            }
            gain[w] = v[0] - v[1];
        }
        check("the floor 10 cm under holds up a five inch (" + r(gain[0]) + " m/s) and not a whoop (" + r(gain[1]) + ")",
                gain[0] > 0.1 && Math.abs(gain[1]) < 0.02);
    }

    private static Quad fresh() {
        Quad q = new Quad();
        q.camAngle = 0;              // the tilt has its own check; the default is level anyway
        q.reset(0, 0, 10, 0);        // 10 m up, facing east
        q.armed = true;
        return q;
    }

    private static void run(Quad q, double seconds) {
        for (double t = 0; t < seconds; t += 1 / 60.0) q.step(1 / 60.0);
    }

    /** The same angle written in -180..180, so a wrap is not read as a leap. */
    private static double shortWay(double deg) {
        return deg - 360 * Math.floor(deg / 360 + 0.5);
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what);
        System.out.println("  ok: " + what);
    }

    private static String r(double v) { return String.format(java.util.Locale.ROOT, "%.2f", v); }

    private QuadTest() {}

    /** Two edge strings laid over one another: whichever has something there. */
    private static String bothEdges(String a, String b) {
        StringBuilder o = new StringBuilder();
        for (int i = 0; i < a.length(); i++) o.append((char) Math.max(a.charAt(i), b.charAt(i)));
        return o.toString();
    }

    private static void theGroundTripsIt() {
        // Level and flat on its belly at 10 m/s: it skids and stays the right way up.
        Quad flat = new Quad();
        flat.armed = true; flat.reset(0, 0, 0.04, 0);
        flat.vel[0] = 10;
        flat.strike();
        double before = flat.groundSpeed();
        for (int i = 0; i < 30; i++) { flat.touch(1 / 60.0); flat.step(1 / 60.0); }
        check("flat on its belly it skids, " + r(before) + " to " + r(flat.groundSpeed()) + " m/s",
                flat.groundSpeed() < 8 && flat.groundSpeed() > 4 && flat.bodyAxis(2)[2] > 0.9);

        // Nose down thirty degrees at the same speed: the front rims are the lowest thing it has.
        Quad leant = new Quad();
        leant.armed = true; leant.reset(0, 0, 0.1, 0);
        double half = Math.toRadians(30) / 2;
        leant.q = new double[] { Math.cos(half), 0, Math.sin(half), 0 };
        check("leaned over, a rim is lower than the belly: " + r(leant.belly()),
                leant.bodyAxis(0)[2] < -0.4 && leant.belly() > 0.06);
        leant.vel[0] = 10;
        leant.strike();
        double lowest = 1, fastest = 0;
        for (int i = 0; i < 30; i++) {
            leant.step(1 / 60.0);
            lowest = Math.min(lowest, leant.bodyAxis(2)[2]);
            fastest = Math.max(fastest, Math.abs(leant.rate[1]));
        }
        check("it goes over, up axis down to " + r(lowest) + ", at " + r(Math.toDegrees(fastest)) + " deg/s",
                lowest < 0.2 && Math.toDegrees(fastest) < 520);
        check("and half a second later the sticks have it again, " + r(Math.toDegrees(leant.rate[1])) + " deg/s",
                Math.abs(Math.toDegrees(leant.rate[1])) < 40);

        // Dragged along the ground it is not struck again and again.
        Quad dragged = new Quad();
        dragged.armed = true; dragged.reset(0, 0, 0.1, 0);
        dragged.q = new double[] { Math.cos(half), 0, Math.sin(half), 0 };
        dragged.throttle = 0.5;
        for (int i = 0; i < 60; i++) { dragged.vel[0] = 4; dragged.touch(1 / 60.0); dragged.step(1 / 60.0); }
        check("dragged along it does not spin up", Math.abs(Math.toDegrees(dragged.rate[1])) < 40);

        // The same at a walking pace is a nudge and not a wreck.
        Quad slow = new Quad();
        slow.armed = true; slow.reset(0, 0, 0.1, 0);
        slow.q = new double[] { Math.cos(half / 2), 0, Math.sin(half / 2), 0 };
        slow.vel[0] = 2;
        slow.strike();
        check("a gentle landing on a tilt is forgiven", slow.rate[1] == 0 && slow.vel[0] == 2);

        // Left alone it lies flat, from any way it came down.
        java.util.Random rnd = new java.util.Random(3);
        double worst = 1;
        boolean nearer = true;
        for (int n = 0; n < 300; n++) {
            Quad lies = new Quad();
            lies.q = new double[] { rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian() };
            double len = 0;
            for (double v : lies.q) len += v * v;
            for (int i = 0; i < 4; i++) lies.q[i] /= Math.sqrt(len);
            double was = lies.bodyAxis(2)[2];
            for (int i = 0; i < 60; i++) lies.settle(1 / 60.0);
            worst = Math.min(worst, Math.abs(lies.bodyAxis(2)[2]));
            nearer &= lies.bodyAxis(2)[2] > 0 == was > -0.2;
        }
        check("left alone it lies flat, " + r(worst), worst > 0.999);

        // And it falls there: from forty degrees the first twentieth of a second turns it less
        // than the last one before it is down, and it is down inside a third of a second.
        Quad tips = new Quad();
        tips.q = new double[] { Math.cos(Math.toRadians(20)), Math.sin(Math.toRadians(20)), 0, 0 };
        double[] angles = new double[30];
        for (int i = 0; i < 30; i++) { tips.settle(1 / 60.0); angles[i] = Math.toDegrees(Math.acos(Math.min(1, tips.bodyAxis(2)[2]))); }
        int down = 0;
        while (down < 29 && angles[down] > 0.01) down++;
        double first = 40 - angles[2], last = down >= 3 ? angles[down - 3] : 0;
        check("it falls flat rather than being swung level: first " + r(first) + " deg, last " + r(last)
                + ", down in " + down + " frames", first < last && down < 20);
        check("on the side it came down nearer to", nearer);
    }
}
