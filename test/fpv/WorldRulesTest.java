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
 */

package fpv;

import static fpv.WorldRules.BLOCKED;
import static fpv.WorldRules.DOOR_OPEN;
import static fpv.WorldRules.FRAME;
import static fpv.WorldRules.GLASS;
import static fpv.WorldRules.GONE;
import static fpv.WorldRules.HOPPABLE;
import static fpv.WorldRules.OPEN;
import static fpv.WorldRules.SOLID;
import static fpv.WorldRules.SQUARE_WINDOW;
import static fpv.WorldRules.TRANS;
import static fpv.WorldRules.TREE;
import static fpv.WorldRules.WALL;
import static fpv.WorldRules.WINDOW;

/**
 * The rules about what a drone can get through, every one of them.
 *
 * These are here because this is the part of the mod that kept quietly breaking. Every check
 * below is something that worked, stopped working, and was only noticed after someone flew
 * into it: glass that would not break, brickwork under a window you could fly through, a
 * staircase the drone fell past. None of them would have survived a minute with these in place.
 */
public final class WorldRulesTest {
    private static int checks;

    public static void main(String[] args) {
        windowsAreHolesInWalls();
        glassIsTheOneWallYouMayGoThrough();
        fencesAreFlownOver();
        plainWallsAndDoors();
        whatStandsInsideASquare();
        theWireFromLua();
        System.out.println("WorldRulesTest: " + checks + " checks passed");
    }

    /** A window is a hole in a wall, and the wall around the hole is still a wall. */
    private static void windowsAreHolesInWalls() {
        int shut = WINDOW | BLOCKED;
        check("through the opening, whole glass stops the drone",
                WorldRules.edge(shut, 1.4) == GLASS);
        check("under the sill it is brickwork, not glass",
                WorldRules.edge(shut, 0.4) == WALL);
        check("over the lintel it is brickwork too",
                WorldRules.edge(shut, 2.3) == WALL);

        int broken = WINDOW | GONE | BLOCKED;
        check("broken glass opens the hole", WorldRules.edge(broken, 1.4) == OPEN);
        check("but not the wall under it - that was the bug",
                WorldRules.edge(broken, 0.4) == WALL);
        check("nor the wall over it", WorldRules.edge(broken, 2.3) == WALL);

        check("a frame with no glass in it is a hole",
                WorldRules.edge(FRAME | BLOCKED, 1.4) == OPEN);
        check("and brickwork below it all the same",
                WorldRules.edge(FRAME | BLOCKED, 0.3) == WALL);
    }

    /**
     * The window decides its own edge, whatever the game says about getting from here to there.
     * Glass stopped breaking because that answer was asked first and believed.
     */
    private static void glassIsTheOneWallYouMayGoThrough() {
        check("whole glass is glass even where the game says the way is open",
                WorldRules.edge(WINDOW, 1.4) == GLASS);
        check("and still brickwork below, with the same answer",
                WorldRules.edge(WINDOW, 0.3) == WALL);
        check("a plain wall is never glass", WorldRules.edge(BLOCKED, 1.4) == WALL);
        check("so something that hits the bricks cannot break the pane above them",
                WorldRules.edge(WINDOW | BLOCKED, 0.5) != GLASS);
    }

    /** Anything a person can climb is waist high, and a drone goes over it. */
    private static void fencesAreFlownOver() {
        int fence = BLOCKED | HOPPABLE;
        check("a fence stops a drone flying at knee height",
                WorldRules.edge(fence, 0.5) == WALL);
        check("and not one flying over it", WorldRules.edge(fence, 1.5) == OPEN);
        check("a wall nobody could climb stops it at any height",
                WorldRules.edge(BLOCKED, 1.5) == WALL && WorldRules.edge(BLOCKED, 6.0) == WALL);
    }

    private static void plainWallsAndDoors() {
        check("open air is open", WorldRules.edge(0, 1.0) == OPEN);
        check("a shut door is a wall", WorldRules.edge(BLOCKED, 1.0) == WALL);
        check("an open one is a doorway",
                WorldRules.edge(BLOCKED | DOOR_OPEN, 1.0) == OPEN);
    }

    /** Trees, counters and tables - the things that fill a square rather than edge it. */
    private static void whatStandsInsideASquare() {
        check("a tree is solid all the way up",
                WorldRules.squareBlocks(TREE, 0, 0.3)
                        && WorldRules.squareBlocks(TREE, 0, 5.0));
        check("so is a solid tile", WorldRules.squareBlocks(SOLID, 0, 4.0));
        check("bare floor is not", !WorldRules.squareBlocks(0, 0, 0.5));

        // A dining table, 75 cm to the top.
        check("under a table there is room", !WorldRules.squareBlocks(TRANS, 0.75, 0.4));
        check("at table height there is not", WorldRules.squareBlocks(TRANS, 0.75, 0.75));
        check("over a table there is room again", !WorldRules.squareBlocks(TRANS, 0.75, 1.1));

        // A kitchen counter, 95 cm, with no legs to speak of.
        check("a counter is solid to the floor",
                WorldRules.squareBlocks(TRANS, 0.95, 0.3)
                        && WorldRules.squareBlocks(TRANS, 0.95, 0.9));
        check("and clear above it", !WorldRules.squareBlocks(TRANS, 0.95, 1.3));
        check("nothing said about height is treated as a counter",
                WorldRules.squareBlocks(TRANS, 0, 0.5));

        check("a square holding a window is left to the edge rules",
                !WorldRules.squareBlocks(TRANS | SQUARE_WINDOW, 0.95, 0.3));

        // A staircase is floor and never wall - see WorldRules.rampTop. As an obstacle it did
        // stop the drone and then trapped it: inside the square there was no direction left to
        // be pushed out in, so it hung there being shoved between opposite walls.
        int ramp = WorldRules.RAMP;
        check("a staircase is never a wall",
                !WorldRules.squareBlocks(ramp, 1.60, 0.2)
                        && !WorldRules.squareBlocks(ramp, 1.60, 1.50)
                        && !WorldRules.squareBlocks(ramp | TRANS, 1.60, 0.2));
        check("it is floor at the height of its step", WorldRules.rampTop(ramp, 1.60) == 1.60);
        check("a square with no staircase has no step", WorldRules.rampTop(TRANS, 1.60) == 0);

        // And what the drone actually stands on, which is where that cost a flight.
        double storey = 12.25;                    // the fifth storey of a building
        check("with no staircase the drone is not stood on its storey floor",
                Drone.floorUnder(-9999, -9999, storey, 0) == -9999);
        check("the terrain is used where the storey has no floor of its own",
                Drone.floorUnder(-9999, 3.5, storey, 0) == 3.5);
        check("a storey's own floor beats the lawn two floors down",
                Drone.floorUnder(9.8, 3.5, storey, 0) == 9.8);
        check("a staircase step is floor, measured from its storey",
                Drone.floorUnder(9.8, 3.5, 9.8, 1.6) == 11.4);
        check("and a step lower than the floor under it changes nothing",
                Drone.floorUnder(9.8, 3.5, 9.8, 0) == 9.8);
    }

    /**
     * The path the game actually takes, end to end: facts packed the way Lua packs them, in
     * through Drone.worldFacts, decided at a named height, and asked about as geometry.
     *
     * Everything else about collisions is tested by handing Drone the finished bits, which
     * skips the whole of this: the hex, the numbering of the nine squares and the thirty-two
     * edges, and the rule that each square carries the line along its north side first and its
     * west side second. Swap those two in Lua and every other check still passes while the
     * drone flies through half the walls in Louisville. This is the check that notices.
     *
     * The layout is the one documented on Drone.worldFacts, and it is normative: Lua matches
     * this, not the other way round.
     */
    private static void theWireFromLua() {
        // Nine squares of nothing, nine heights of nothing.
        // Two hex digits a square: five bits of facts no longer fit in one, and a square
        // silently read half a digit wide is the kind of fault that flies through walls.
        String empty = "000000000000000000";
        String tops = "0,0,0,0,0,0,0,0,0";
        char[] edges = new char[64];
        java.util.Arrays.fill(edges, '0');

        // The drone's own square is the middle of the 4x4 block that starts one before it:
        // dx 0, dy 0 is index (0+1)*4 + (0+1) = 5, so its north line is edge 10 and its west
        // line is edge 11. A plain brick wall is BLOCKED and nothing else.
        edges[10 * 2] = '0';
        edges[10 * 2 + 1] = Integer.toHexString(WorldRules.BLOCKED).charAt(0);

        Drone.worldFacts(10, 20, empty, tops, new String(edges));
        Drone.ruleOnWhatWasSeen(1.4);
        check("a wall on the north line of the drone's square stops it there",
                Drone.touchesSolid(10.5, 20.08));
        check("and not in the middle of that square",
                !Drone.touchesSolid(10.5, 20.5));
        check("nor on the square's other sides",
                !Drone.touchesSolid(10.08, 20.5) && !Drone.touchesSolid(10.92, 20.5));

        // The same wall, now glass, at a height inside the opening and below the sill.
        int pane = WorldRules.WINDOW | WorldRules.BLOCKED;
        edges[10 * 2] = Integer.toHexString(pane / 16).charAt(0);
        edges[10 * 2 + 1] = Integer.toHexString(pane % 16).charAt(0);
        Drone.worldFacts(10, 20, empty, tops, new String(edges));

        double[] push = new double[4];
        Drone.ruleOnWhatWasSeen(1.4);
        check("through the opening the model is told it is glass",
                Drone.solidPush(10.5, 20.5, 10.5, 20.08, push) && Drone.hitGlass(push));
        Drone.ruleOnWhatWasSeen(0.4);
        check("under the sill the same edge is brick",
                Drone.solidPush(10.5, 20.5, 10.5, 20.08, push) && !Drone.hitGlass(push));

        // And a square filled with a table, at three heights.
        java.util.Arrays.fill(edges, '0');
        String table = "00000000" + String.format("%02x", WorldRules.TRANS) + "00000000";
        Drone.worldFacts(10, 20, table, "0,0,0,0,75,0,0,0,0", new String(edges));
        Drone.ruleOnWhatWasSeen(0.75);
        check("a table reported for the drone's own square is in the way at table height",
                Drone.touchesSolid(10.5, 20.5));
        Drone.ruleOnWhatWasSeen(0.3);
        check("and not under it", !Drone.touchesSolid(10.5, 20.5));
        Drone.ruleOnWhatWasSeen(1.2);
        check("and not over it", !Drone.touchesSolid(10.5, 20.5));

        Drone.worldFacts(10, 20, empty, tops, new String(new char[64]).replace(' ', '0'));
        Drone.ruleOnWhatWasSeen(1.0);
        check("nothing reported, nothing in the way", !Drone.touchesSolid(10.5, 20.5));

        // And the staircase through the wire, where the height comes across in centimetres.
        java.util.Arrays.fill(edges, '0');
        String stairs = "00000000" + String.format("%02x", WorldRules.RAMP) + "00000000";
        Drone.worldFacts(10, 20, stairs, "0,0,0,0,160,0,0,0,0", new String(edges));
        Drone.ruleOnWhatWasSeen(1.0);
        check("a staircase is not something to collide with", !Drone.touchesSolid(10.5, 20.5));
        check("and its step arrives as a height: " + Drone.stepUnderDrone() + " m",
                Math.abs(Drone.stepUnderDrone() - 1.60) < 0.001);
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what);
        System.out.println("  ok: " + what);
    }

    private WorldRulesTest() { }
}
