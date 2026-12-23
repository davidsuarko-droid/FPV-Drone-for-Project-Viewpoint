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
 * Where a dropped Payload lands.
 *
 * The numbers here are the ones a pilot will learn by feel, and they are worth pinning because
 * the whole point of CCIP is that the mark can be trusted: it is ahead of the drone, it moves
 * with speed and height, and if it ever stopped doing either, the pilot would find out by
 * missing and not know why.
 */
public final class DropTest {
    private static int checks;

    public static void main(String[] args) {
        // Ten metres up, standing still: straight down, and the time a stone takes.
        double[] still = Drop.impact(0, 0, 10, 0, 0, 0, 0);
        check("standing still it lands underneath, " + r(Math.hypot(still[0], still[1])) + " m off",
                Math.hypot(still[0], still[1]) < 0.01);
        check("and takes about sqrt(2h/g) = 1.43 s, got " + r(still[3]),
                Math.abs(still[3] - 1.43) < 0.05);

        // The whole art of dropping from a quad: the load keeps the drone's speed. Twenty metres
        // a second is seventy-two an hour, which is ordinary cruising, and from ten metres up
        // that puts the impact a long way ahead - far enough that aiming by eye cannot work.
        double[] moving = Drop.impact(0, 0, 10, 0, 20, 0, 0);
        check("at 20 m/s it lands 25..29 m ahead, got " + r(moving[1]),
                moving[1] > 25 && moving[1] < 29);
        check("and lands no later than it would standing still, " + r(moving[3]),
                moving[3] <= still[3] + 0.02);

        double[] higher = Drop.impact(0, 0, 20, 0, 20, 0, 0);
        check("from twice the height it falls longer, " + r(higher[3]) + " against " + r(still[3]),
                higher[3] > still[3]);
        check("and lands further ahead, " + r(higher[1]) + " against " + r(moving[1]),
                higher[1] > moving[1]);

        // Drag, which only shows itself over a long fall. In a vacuum 500 m takes 10.1 s.
        double[] far = Drop.impact(0, 0, 500, 0, 0, 0, 0);
        check("a 500 m fall takes longer than the vacuum's 10.1 s, got " + r(far[3]),
                far[3] > 10.5 && far[3] < 20);

        // And the two answers that are not falls at all.
        double[] onTheGround = Drop.impact(3, 4, 0, 0, 10, 0, 0);
        check("already on the floor, it lands where it is, in no time",
                onTheGround[3] == 0 && onTheGround[0] == 3 && onTheGround[1] == 4);
        check("with no floor within twenty seconds there is no answer at all",
                Drop.impact(0, 0, 0, 0, 0, 0, -10000) == null);

        landsOnTheFloorItWasGiven();

        System.out.println("DropTest: " + checks + " checks passed");
    }

    /**
     * The floor is where it was asked to be, not where the step happened to end.
     *
     * Without splitting the last step the impact lands up to a step's worth of fall below the
     * floor - a few centimetres at two metres and most of a metre from a roof - and the mark on
     * the screen would sit in the ground by that much.
     */
    private static void landsOnTheFloorItWasGiven() {
        for (double floor : new double[] { 0, 2.4494895935058594, 7.3, -3.5 }) {
            double[] hit = Drop.impact(0, 0, floor + 9, 0, 12, 0, floor);
            check("dropped onto a floor at " + r(floor) + " m it lands exactly there, got "
                            + r(hit[2]), Math.abs(hit[2] - floor) < 1e-9);
        }
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what);
        System.out.println("  ok: " + what);
    }

    private static String r(double v) { return String.format(java.util.Locale.ROOT, "%.2f", v); }

    private DropTest() {}
}
