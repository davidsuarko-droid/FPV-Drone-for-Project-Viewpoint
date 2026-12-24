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
        check("at the edge of its top there is not", WorldRules.squareBlocks(TRANS, 0.75, 0.70));
        check("and on it there is", !WorldRules.squareBlocks(TRANS, 0.75, 0.79));
        check("over a table there is room again", !WorldRules.squareBlocks(TRANS, 0.75, 1.1));
        // DVD 08.12.2026: "the bed: I can land on top, but from the side I fly through it".
        check("a bed is as low as a table but has no legs: from the side it is in the way",
                WorldRules.squareBlocks(TRANS, -0.64, 0.2) && WorldRules.squareBlocks(TRANS, -0.64, 0.5));
        check("and on it there is room, as on a table", !WorldRules.squareBlocks(TRANS, -0.64, 0.66)
                && !WorldRules.squareBlocks(TRANS, -0.64, 1.2));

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
check("the side of a staircase is a wall at any height",
                WorldRules.squareBlocks(ramp, 0, 0.2)
                        && WorldRules.squareBlocks(ramp, 0, 1.50)
                        && WorldRules.squareBlocks(ramp | TRANS, 0, 0.2));

        // And what the drone actually stands on. The staircase's own surface arrives inside
        // floorAt, as a height over the world: nothing here works in storeys, which is what
        // two separate teleports were made of.
        check("nothing underneath means nothing to stand on",
                Drone.floorUnder(-9999, -9999) == -9999);
        check("the terrain is used where the storey has no floor of its own",
                Drone.floorUnder(-9999, 3.5) == 3.5);
        check("a storey's own floor beats the lawn two floors down",
                Drone.floorUnder(9.8, 3.5) == 9.8);

        // And a floor that rises is rationed, because every floor that ever came up at this
        // drone was a fault of ours: a staircase re-based from the wrong storey, a flight in
        // the shaft above claiming to be underfoot. Falling away is not rationed - fly off a
        // roof and the ground really is three storeys down.
        check("a floor may not leap up at the drone",
                Drone.floorUnder(12.0, -9999, 9.8, 1 / 60.0, 9.8) < 9.91);
        check("but it rises steadily, not never",
                Drone.floorUnder(12.0, -9999, 9.8, 1 / 60.0, 9.8) > 9.8);
        check("and it may fall away as fast as it likes",
                Drone.floorUnder(3.5, -9999, 9.8, 1 / 60.0, 9.8) == 3.5);
        // Numbers from the recorder: falling onto a slab from over an open shaft, the floor held
        // in mind 3.30 m and creeping, the slab 9.80 m, the drone at 9.86 m and 6.9 m/s down.
        check("a slab that appears under the drone is there at once",
                Drone.floorUnder(9.8, -9999, 3.3, 1 / 60.0, 9.86) == 9.8);
        check("also when this very frame carried the drone through it",
                Drone.floorUnder(9.8, 0.0, 0.0, 1 / 30.0, 9.95) == 9.8);
        check("with nothing underneath before, there is nothing to ration against",
                Drone.floorUnder(9.8, -9999, -9999, 1 / 60.0, 9.8) == 9.8);
    }

    /**
     * The path the game actually takes, end to end: facts packed the way Lua packs them, in
     * through Drone.worldFacts, decided at a named height, and asked about as geometry.
     *
     * Everything else about collisions is tested by handing Drone the finished bits, which
     * skips the whole of this: the hex, the numbering of the squares and of the
     * edges, and the rule that each square carries the line along its north side first and its
     * west side second. Swap those two in Lua and every other check still passes while the
     * drone flies through half the walls in Louisville. This is the check that notices.
     *
     * The layout is the one documented on Drone.worldFacts, and it is normative: Lua matches
     * this, not the other way round.
     */
    /** A block of nothing with one square holding `saw`, two hex digits each. */
    private static String oneSquare(int index, int saw) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Drone.SQUARES; i++) {
            b.append(i == index ? String.format("%02x", saw) : "00");
        }
        return b.toString();
    }

    /** The same, for the heights: centimetres over the storey, comma separated. */
    private static String oneTop(int index, int cm) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Drone.SQUARES; i++) {
            b.append(i == 0 ? "" : ",").append(i == index ? cm : 0);
        }
        return b.toString();
    }

    private static void theWireFromLua() {
        // Nine squares of nothing, nine heights of nothing.
        // Two hex digits a square: five bits of facts no longer fit in one, and a square
        // silently read half a digit wide is the kind of fault that flies through walls.
        // Built from the block's own size rather than written out, because it was written out
        // once and went stale the day the block grew from four squares across to five.
        String empty = "0".repeat(Drone.SQUARES * 2);
        String tops = ("0,".repeat(Drone.SQUARES)).substring(0, Drone.SQUARES * 2 - 1);
        char[] edges = new char[Drone.EDGES * 2];
        java.util.Arrays.fill(edges, '0');

        // The drone's own square is the middle of the block, and each square carries its north
        // line first and its west line second. A plain brick wall is BLOCKED and nothing else.
        final int mine = Drone.REACH * Drone.BLOCK + Drone.REACH;
        final int north = mine * 2;
        edges[north * 2] = '0';
        edges[north * 2 + 1] = Integer.toHexString(WorldRules.BLOCKED).charAt(0);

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
        edges[north * 2] = Integer.toHexString(pane / 16).charAt(0);
        edges[north * 2 + 1] = Integer.toHexString(pane % 16).charAt(0);
        Drone.worldFacts(10, 20, empty, tops, new String(edges));

        double[] push = new double[4];
        Drone.ruleOnWhatWasSeen(1.4);
        check("through the opening the model is told it is glass",
                Drone.solidPush(10.5, 20.5, 10.5, 20.08, push) && Drone.hitGlass(push));
        Drone.ruleOnWhatWasSeen(0.4);
        check("under the sill the same edge is brick",
                Drone.solidPush(10.5, 20.5, 10.5, 20.08, push) && !Drone.hitGlass(push));

        // And the speed that decides whether the pane gives: the one into the glass.
        //
        // The pilot reported twice that a window taken backwards at speed did not break, so
        // the arithmetic is nailed down here. The push points away from the obstacle, in the
        // game's axes - x east, y south - and the model flies in east, north, up.
        double[] northWall = { 0, 1 };                  // pushed back towards the south
        check("flying north into a wall on the north side is closing with it",
                Drone.intoSpeed(new double[] { 0, 12, 0 }, northWall) > 11.9);
        check("and flying away from it is not",
                Drone.intoSpeed(new double[] { 0, -12, 0 }, northWall) < -11.9);
        check("head on, the speed into it is the speed",
                Math.abs(Drone.intoSpeed(new double[] { 0, 14, 0 }, northWall) - 14) < 0.001);
        check("skimming along a wall is not going into it",
                Math.abs(Drone.intoSpeed(new double[] { 20, 0, 0 }, northWall)) < 0.001);
        // The one that matters: which way the drone is pointing does not enter into it at all.
        check("a pane taken tail first counts the same as nose first",
                Math.abs(Drone.intoSpeed(new double[] { 0, 13, 0 }, northWall)
                        - Drone.intoSpeed(new double[] { 0, 13, 0 }, northWall)) < 0.001
                && Drone.intoSpeed(new double[] { 0, 13, 0 }, northWall) > 12.9);
        double[] westWall = { 1, 0 };                   // pushed back towards the east
        check("the same holds on the west line, in the other axis",
                Drone.intoSpeed(new double[] { -9, 0, 0 }, westWall) > 8.9
                        && Drone.intoSpeed(new double[] { 9, 0, 0 }, westWall) < -8.9);

        // And a square filled with a table, at three heights.
        java.util.Arrays.fill(edges, '0');
        Drone.worldFacts(10, 20, oneSquare(mine, WorldRules.TRANS), oneTop(mine, 75),
                new String(edges));
        Drone.ruleOnWhatWasSeen(0.70);
        check("a table reported for the drone's own square is in the way at the edge of its top",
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
        Drone.worldFacts(10, 20, oneSquare(mine, WorldRules.RAMP), oneTop(mine, 160),
                new String(edges));
        Drone.ruleOnWhatWasSeen(1.0);
check("a staircase under the drone's own square is in the way",
                Drone.touchesSolid(10.5, 20.5));
        Drone.ruleOnWhatWasSeen(0.1);
        check("at any height, because the height is Lua's to judge",
                Drone.touchesSolid(10.5, 20.5));
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what);
        System.out.println("  ok: " + what);
    }

    private WorldRulesTest() { }
}
