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
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what);
        System.out.println("  ok: " + what);
    }

    private WorldRulesTest() { }
}
