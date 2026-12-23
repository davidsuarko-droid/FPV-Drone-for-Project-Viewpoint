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
 * A Payload on its way down: where it will land, and where it did.
 *
 * The pilot asked to know whether he dropped on the point or not, and that is two questions. The
 * first is answered before the Drop - this is the arithmetic behind CCIP, the mark in the picture
 * that says where a load let go now would land. The second is answered after: the load really
 * falls, through the same arithmetic, and the Miss Distance is measured from the Target.
 *
 * The one thing worth knowing about dropping from a quad: the load leaves with the drone's own
 * speed and keeps it. Measured, not guessed - at twenty metres a second, which is ordinary
 * cruising, and ten metres up, it lands TWENTY-SEVEN metres ahead. A guess at that by eye is not
 * an aim, it is a hope, and that is the whole reason this draws a mark on the picture.
 *
 * Everything here is in the flight model's units: metres east and north of the launch point,
 * metres of altitude over the world's zero.
 */
final class Drop {
    private Drop() {}

    static final double G = 9.81;

    /**
     * How hard the air holds a hanging load back, per kilogram, in 1/metre.
     *
     * A grenade-sized thing with a bit of tape on it settles somewhere around fifty metres a
     * second, which is this number: drag divided by mass equals g over the square of the
     * terminal speed. Over the first ten metres of a fall it changes almost nothing, which is
     * the honest reason it is a constant here rather than a part per Payload - it only begins to
     * matter dropping from a roof, and then it matters the right way round.
     */
    static final double DRAG = G / (50 * 50);

    /** How long a fall this will follow before giving up, seconds. */
    private static final double PATIENCE = 20;

    /**
     * Where a load let go here and now would land: {east, north, altM, seconds}, or null if it
     * would not land inside PATIENCE - which means there is no floor known underneath it.
     *
     * Integrated rather than solved, because with drag there is no closed form worth trusting,
     * and because the live fall then runs the same steps: the mark in the picture and the thing
     * that falls cannot disagree if they are the same arithmetic.
     */
    static double[] impact(double east, double north, double altM,
                           double velE, double velN, double velUp, double groundAltM) {
        if (!(altM > groundAltM)) return new double[] { east, north, altM, 0 };
        double dt = 1.0 / 120;
        double t = 0;
        while (t < PATIENCE) {
            double speed = Math.sqrt(velE * velE + velN * velN + velUp * velUp);
            double hold = DRAG * speed;              // drag per mass, per unit of speed
            double aE = -velE * hold;
            double aN = -velN * hold;
            double aUp = -G - velUp * hold;
            double wasAlt = altM;
            velE += aE * dt;
            velN += aN * dt;
            velUp += aUp * dt;
            east += velE * dt;
            north += velN * dt;
            altM += velUp * dt;
            t += dt;
            if (altM <= groundAltM) {
                // Land on the floor rather than under it: the last step is split where it
                // crossed, so a fall of two metres and a fall of two hundred are both measured
                // to the same floor instead of to wherever the step happened to end.
                double over = wasAlt - groundAltM;
                double fell = wasAlt - altM;
                double part = fell > 1e-9 ? over / fell : 0;
                east -= velE * dt * (1 - part);
                north -= velN * dt * (1 - part);
                return new double[] { east, north, groundAltM, t - dt * (1 - part) };
            }
        }
        return null;
    }
}
