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

/**
 * Lying snow, as a thing to fall into. How deep it is here comes from Lua, which asks the mod that
 * draws it deep, if there is one, and the game's own weather if there is not.
 *
 * The drone goes in as far as its speed takes it and lies there, under the surface and over the
 * ground. Coming out it starts again.
 */
final class Snow {
    /** Metres of it on the drone's square, soft: a trodden path has less. */
    volatile double depth;

    private boolean in;
    private double sunk;

    /** A quad is 650 g on four arms: this is how far it settles with no speed at all. */
    private static final double SETTLES = 0.06;
    private static final double A_METRE_A_SECOND = 0.055;

    boolean in() { return in; }
    double sunk() { return in ? sunk : 0; }

    void forget() { in = false; sunk = 0; }

    /** Where it holds, over a floor, for a belly at this height arriving at this speed. */
    double holds(double floorM, double bellyM, double speed) {
        double d = depth;
        if (d < 0.03 || bellyM >= floorM + d) { forget(); return floorM; }
        if (!in) {
            in = true;
            sunk = Math.min(d, SETTLES + A_METRE_A_SECOND * speed);
        }
        return floorM + Math.max(0, d - sunk);
    }

    /** The share of its speed it keeps, for a step in it. */
    double keeps(double dt) { return in ? Math.exp(-5 * dt) : 1; }
}
