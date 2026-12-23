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
 * Easy flight, for a pilot with a keyboard or a gamepad and no radio. The keys say where to go -
 * ahead, aside, up - and this works out the lean and the throttle that take the quad there.
 * Underneath it is the same quad and the same physics, flown in angle mode by something steadier
 * than a thumb on a key. Let go of everything and it brakes and hangs where it is.
 *
 * Not a radio pilot's mode and it does not try to be: a key is on or off, and flying a real quad
 * with on and off sticks is no fun at all (DVD 26.11.2026).
 */
final class Assist {

    static final double SPEED = 7;              // m/s, a key held
    static final double CLIMB = 3;              // m/s, up or down
    static final double LEAN = 30;              // degrees at most, well inside angle mode's own
    private static final double GAIN = 1.5;     // 1/s: how hard a wrong speed is put right
    private static final double G = 9.81;

    private double hover = -1;                  // the throttle that holds height, learnt flying
    // The lean the air's drag takes at speed, learnt the same way: without it the quad settles
    // short of the speed asked, where what is left to correct just balances the drag.
    private double dragAlong, dragAcross;
    private double lastSpeed = Double.NaN;
    private double extra;                       // degrees past LEAN it may lean, held back by a wind

    void reset() { hover = -1; dragAlong = dragAcross = 0; lastSpeed = Double.NaN; extra = 0; }

    /** Sticks for this frame. Ahead, aside and up are -1..1; right and up are positive. */
    void fly(Quad q, double ahead, double aside, double up, double dt) {
        q.angleMode = true;
        // Low down and asked to go somewhere, it gets up first (DVD 27.11.2026: on the ground W only
        // leaned it where it stood, and only Space ever took it off). Half a metre, then held.
        if (q.clearance < 0.5 && up <= 0 && (Math.abs(ahead) > 0.05 || Math.abs(aside) > 0.05)) up = 0.5;
        double[] e = q.euler();
        double c = Math.cos(e[2]), s = Math.sin(e[2]);
        double along = q.vel[0] * c + q.vel[1] * s;      // along the nose
        double across = q.vel[0] * s - q.vel[1] * c;     // to its right
        double offAlong = clamp(ahead) * SPEED - along, offAcross = clamp(aside) * SPEED - across;
        dragAlong = Math.max(-4, Math.min(4, dragAlong + 0.8 * offAlong * dt));
        dragAcross = Math.max(-4, Math.min(4, dragAcross + 0.8 * offAcross * dt));
        // Held back - asked to go and not getting any faster, a headwind - it may lean further, as far
        // as the airframe's angle mode, and comes back to LEAN once it is moving (DVD 28.11.2026: a
        // 30 g Tinywhoop at a flat 30 degrees could not get upwind).
        double gained = Double.isNaN(lastSpeed) || dt <= 0 ? 0 : (Math.hypot(along, across) - lastSpeed) / dt;
        lastSpeed = Math.hypot(along, across);
        boolean held = Math.hypot(offAlong, offAcross) > 1.5 && Math.abs(gained) < 0.5;
        extra = Math.max(0, Math.min(Math.max(0, q.maxLean - LEAN), extra + (held ? 15 : -40) * dt));
        q.stickPitch = lean(GAIN * offAlong + dragAlong, q);
        q.stickRoll = lean(GAIN * offAcross + dragAcross, q);

        // Height: the throttle that hangs it, from the thrust to weight ratio - the sag compensation
        // holds it there through the pack -
        // and then whatever the climb rate says that guess was off by.
        if (hover < 0) {
            hover = 1 / Math.sqrt(Math.max(1, q.twr * q.compensated()));
        }
        double wrong = clamp(up) * CLIMB - q.vel[2];
        if (q.armed) hover = Math.max(0.05, Math.min(0.95, hover + 0.12 * wrong * dt));
        double tilt = Math.max(0.5, Math.cos(e[0]) * Math.cos(e[1]));
        double thr = (hover + 0.1 * wrong) / tilt;
        // On the ground with nothing asked it sits there idling, and does not hop.
        boolean down = q.clearance < 0.05 && up <= 0 && q.groundSpeed() < 0.3;
        q.throttle = down ? 0 : Math.max(0, Math.min(1, thr));
    }

    private double lean(double accel, Quad q) {
        double deg = Math.toDegrees(Math.atan(accel / G));
        double cap = LEAN + extra;
        deg = Math.max(-cap, Math.min(cap, deg));
        return deg / q.maxLean;
    }

    private static double clamp(double v) { return Math.max(-1, Math.min(1, v)); }
}
