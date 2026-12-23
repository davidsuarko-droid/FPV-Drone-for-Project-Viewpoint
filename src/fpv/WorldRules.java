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
 * What is in the way, decided from facts - and nothing else in here knows about the game.
 *
 * These rules used to live in FPV_OSD.lua, mixed in with the drawing, where they could not be
 * tested: they talked to the game, and the game cannot be started from a test. Over one evening
 * five things silently stopped working in them - glass stopped breaking, the wall under a
 * window became flyable, the drone fell through a staircase, and twice something was fixed by
 * breaking something else - while the flight model next door, with its hundred-odd checks,
 * lost nothing at all. The difference was never the difficulty. It was the tests.
 *
 * So the asking stays in Lua, where it has to be, and the deciding moved here. Lua looks at a
 * square and reports what it saw - a tree, a window, how tall the furniture is - and these
 * functions say whether a drone at a given height gets through. Facts in, verdict out, no
 * state, nothing to mock: exactly the shape a test can hold.
 *
 * Heights are metres above the floor of the storey the drone is over.
 */
public final class WorldRules {

    /** Where a window opening starts and stops. Under and over it, a window is wall. */
    public static final double SILL = 0.85;
    public static final double LINTEL = 2.05;

    /** Over this, anything a person could climb is beneath the drone rather than in its way. */
    public static final double HOP = 1.10;

    /** Furniture at or under this stands on legs, so there is room beneath it. */
    public static final double ON_LEGS = 0.85;

    /** Half the airframe, near enough: the margin around a surface that counts as touching it. */
    public static final double REACH = 0.15;

    /** Nothing was said about how tall it is, so assume a counter and be careful. */
    public static final double ASSUMED = 0.95;

    // What Lua saw on a square.
    public static final int TREE = 1;
    public static final int SOLID = 2;
    public static final int TRANS = 4;          // see-through but solid: furniture, railings
    public static final int SQUARE_WINDOW = 8;  // a window stands on this square
    public static final int RAMP = 16;          // a staircase or a slope, and tops[] is its height

    public static final int CHAIR = 32;         // and which way it faces in the two bits above
    public static final int FACING = 64;        // times 0 north, 1 east, 2 south, 3 west

    /** A seat, and the top of the back behind it. A chair is no surface to the game, so no height. */
    public static final double SEAT = 0.45, BACK = 1.0;

    /** Under a top by less than this is on it. */
    public static final double SKIN = 0.02;

    /**
     * A chair at a height, as boxes inside its square: x from, y from, x to, y to. Under the seat
     * there is nothing, and over it there is a back, on the side it does not face.
     */
    public static double[][] chair(int saw, double high) {
        if (high > SEAT - REACH && high < SEAT - SKIN) return new double[][] { { 0.22, 0.22, 0.78, 0.78 } };
        if (high < SEAT - SKIN || high >= BACK) return new double[0][];
        switch ((saw / FACING) & 3) {
            case 0: return new double[][] { { 0.22, 0.70, 0.78, 0.80 } };
            case 1: return new double[][] { { 0.20, 0.22, 0.30, 0.78 } };
            case 2: return new double[][] { { 0.22, 0.20, 0.78, 0.30 } };
            default: return new double[][] { { 0.70, 0.22, 0.80, 0.78 } };
        }
    }

    // What Lua saw on the line between two squares.
    public static final int WINDOW = 1;
    public static final int GONE = 2;           // smashed, destroyed or swung open
    public static final int FRAME = 4;          // a frame with no window in it
    public static final int BLOCKED = 8;        // the game's own "you cannot get from here to there"
    public static final int DOOR_OPEN = 16;
    public static final int HOPPABLE = 32;      // a person could climb it

    /**
     * A staircase is a sloped floor read from above and a wall read from below.
     *
     * It is not an obstacle, which is why squareBlocks says nothing about it beyond letting it
     * through. Made an obstacle - solid from the floor up to the step, which is what it looks
     * like from the side - it did stop the drone and then trapped it: a drone that got inside
     * the square had no direction left to be pushed out in, so it hung there being shoved
     * between opposite walls for as long as the pilot held the stick.
     *
     * The surface itself comes from Lua as part of the floor under the drone, as a height over
     * the world, because that is where the storey number is known. See pushLevels, and
     * Drone.floorUnder for what the two halves of getting that wrong cost.
     */
    /** What an edge does to a drone. */
    public static final int OPEN = 0;
    public static final int WALL = 1;
    public static final int GLASS = 2;          // blocked, and breakable by something fast enough

    /**
     * Does what stands inside this square block a drone flying `high` over its floor?
     *
     * Walls and windows are not here: they stand on the lines between squares, and {@link
     * #edge} is what decides those. This is only about things that fill a square.
     */
    public static boolean squareBlocks(int saw, double topM, double high) {
        if ((saw & TREE) != 0) return true;
        if ((saw & SOLID) != 0) return true;

        // The side of a staircase, which is a wall.
        //
        // One sloped surface read two ways: from above it is floor, and Lua sends it as the
        // floor under the drone; from below it is the thing the drone has flown into. Lua sets
        // this bit only where the step at that point is over the drone's head, so the two
        // readings can never both be true, and no height is needed here to tell them apart.
        //
        // Being a wall only from below is also what keeps it from trapping anything. The first
        // attempt was a slab from the floor to the step, solid at every height, and a drone
        // that got inside the square had no direction left to be pushed out in: it hung there
        // being shoved between opposite walls for as long as the pilot held the stick. Here,
        // climbing always works - rise to the step and the bit goes out.
        if ((saw & RAMP) != 0) return true;

        // A frame is see-through and solid and it is an edge, so edge() has already ruled on
        // it. Counting it here as well would lay a waist-high slab across the whole square and
        // the drone would never get through the opening, which is the one thing this is for.
        if ((saw & SQUARE_WINDOW) != 0) return false;

        if ((saw & TRANS) == 0) return false;
        if ((saw & CHAIR) != 0) return false;       // it has a shape of its own: chair()
        // A top below nought is a bed, a crate, a low cabinet: no legs, so nothing under it to
        // fly through however low it is. Only a table is a table (DVD 08.12.2026).
        double top = topM != 0 ? Math.abs(topM) : ASSUMED;
        if (topM >= 0 && top <= ON_LEGS) {
            // A table, a chair, a bench: only the top is in the way, and under it is air.
            // The edge of it, that is. Over the edge it is a floor, and Lua says so: told it was in
            // the way there too, a drone coming down onto a table was pushed off it sideways.
            return high > top - REACH && high < top - SKIN;
        }
        // Taller than that and it is a counter or a cabinet: solid from the floor up.
        return high < top - SKIN;
    }

    /**
     * What the line between two squares does to a drone flying `high` over the floor.
     *
     * The window is settled first, before the game's own answer is consulted at all. Asking
     * that first and only looking for a window if it said "blocked" is what stopped glass
     * breaking: on an edge where the game answers "not blocked", the whole line then opens at
     * every height, no pane is ever flagged, and the flight model never learns there was glass
     * to break. A window is a thing we can see for ourselves, so it rules on its own edge.
     */
    public static int edge(int saw, double high) {
        if ((saw & (WINDOW | FRAME)) != 0) {
            if (high < SILL || high > LINTEL) return WALL;    // the bricks under and over it
            if ((saw & WINDOW) == 0) return OPEN;             // an empty frame is a hole
            return (saw & GONE) != 0 ? OPEN : GLASS;
        }
        if ((saw & BLOCKED) == 0) return OPEN;
        if ((saw & DOOR_OPEN) != 0) return OPEN;
        if ((saw & HOPPABLE) != 0) return high < HOP ? WALL : OPEN;
        return WALL;
    }

    private WorldRules() { }
}
