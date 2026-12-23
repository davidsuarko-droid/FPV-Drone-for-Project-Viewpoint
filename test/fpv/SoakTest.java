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
 * Hours of flying, in seconds of waiting.
 *
 * The other suites each ask one question and answer it in a tenth of a second. This one asks
 * the question those cannot: what happens after a long time. The bugs it is for do not fail a
 * step, they accumulate over one - a heading that grows without bound until a float stops
 * having digits, a smoothing that never quite settles, a counter that creeps, a quaternion
 * that drifts off the unit sphere one rounding at a time. None of that shows in a check that
 * runs for two seconds of model time, and all of it shows to a pilot ten minutes into a flight.
 *
 * So the model is flown continuously, through everything a pilot does - hovering, circling,
 * punching out, flipping, sitting on the ground - and after every single frame it is asked
 * whether it is still describing a quadcopter. Twenty minutes of flight at sixty frames a
 * second is seventy-two thousand of those questions, and it costs about a second.
 */
public final class SoakTest {
    private static final double DT = 1.0 / 60;
    private static final double MINUTES = 20;

    private static int checks;
    private static int frames;

    public static void main(String[] args) {
        Quad q = new Quad();
        q.reset(0, 0, 10, 0);
        q.armed = true;

        double worstYaw = 0, worstPos = 0, worstNorm = 0;
        double packs = 0;

        int total = (int) (MINUTES * 60 / DT);
        for (int i = 0; i < total; i++) {
            fly(q, i * DT);

            // A pack lasts a few minutes; a pilot lands and puts a fresh one in. The model
            // must survive that as many times as the session lasts, not just the first.
            if (q.soc() < 0.05) {
                q.mah = 0;
                q.reset(q.pos[0], q.pos[1], 10, q.vpYaw());
                q.armed = true;
                packs++;
            }

            q.step(DT);
            ground(q);
            frames++;

            everyFrame(q, i * DT);
            worstYaw = Math.max(worstYaw, Math.abs(rawHeading(q)));
            worstPos = Math.max(worstPos, Math.abs(q.pos[0]) + Math.abs(q.pos[1]));
            worstNorm = Math.max(worstNorm, Math.abs(1 - length(q.q)));
        }

        System.out.printf("  flew %.0f minutes in %d frames, %.0f packs%n", MINUTES, frames, packs);
        // Honest about what this measures. The heading that comes out is folded, so it cannot
        // run away by construction; the one that can is the model's own running total, and it
        // is a double, where twenty minutes of hard yaw lands around a million degrees and
        // still has ten digits of precision left. What is worth pinning is that the angle
        // handed out never leaves its range, which is what Viewpoint is given.
        check("the heading handed out stays folded: worst " + Math.round(worstYaw)
                + " degrees", worstYaw <= 180.0001);
        check("the quaternion stays on the unit sphere: worst drift "
                + String.format("%.2e", worstNorm), worstNorm < 1e-6);
        check("it never leaves the map it could reach: worst " + Math.round(worstPos)
                + " m from home", worstPos < 1e6);
        System.out.println("SoakTest: " + checks + " checks passed over " + frames + " frames");
    }

    /**
     * The floor, which the flight model does not have.
     *
     * Quad is pure physics and deliberately knows nothing about the world; the ground lives in
     * Drone, where the game can be asked how high it is. A soak that leaves it out is a soak of
     * a drone falling for ever, so the harness puts a floor under it the same way Drone does.
     */
    private static void ground(Quad q) {
        if (q.pos[2] < 0.04) {
            q.pos[2] = 0.04;
            if (q.vel[2] < 0) q.vel[2] = 0;
            boolean resting = !q.armed || q.throttle < 0.08;
            double keep = resting ? 0.1 : 0.985;
            q.vel[0] *= keep;
            q.vel[1] *= keep;
            if (resting) q.rate[0] = q.rate[1] = q.rate[2] = 0;
        }
    }

    /** Everything a pilot does, on a loop, so no one state is ever held for long. */
    private static void fly(Quad q, double t) {
        double phase = t % 60;
        if (phase < 15) {                       // a circle, held hard
            q.throttle = 0.55;
            q.stickRoll = 0.6;
            q.stickPitch = -0.25;
            q.stickYaw = 0.35;
        } else if (phase < 25) {                // out of it, flat out
            q.throttle = 1.0;
            q.stickRoll = 0;
            q.stickPitch = 0.8;
            q.stickYaw = 0;
        } else if (phase < 32) {                // flips, one after another
            q.throttle = 0.5;
            q.stickRoll = 1.0;
            q.stickPitch = 0;
            q.stickYaw = 0;
        } else if (phase < 40) {                // and the other way, which is the harder one
            q.throttle = 0.5;
            q.stickRoll = 0;
            q.stickPitch = -1.0;
            q.stickYaw = -1.0;
        } else if (phase < 50) {                // hanging about
            q.throttle = 0.34;
            q.stickRoll = 0;
            q.stickPitch = 0;
            q.stickYaw = 0;
        } else {                                // sat on the ground with the motors stopped
            q.throttle = 0;
            q.stickRoll = 0;
            q.stickPitch = 0;
            q.stickYaw = 0;
            q.clearance = 0.02;
        }
        if (phase >= 50 && phase < 51) q.armed = false;
        if (phase >= 51) q.armed = true;
        if (phase < 50) q.clearance = Double.POSITIVE_INFINITY;
    }

    /** Asked after every frame: is this still a quadcopter? */
    private static void everyFrame(Quad q, double t) {
        at(t, "position is a number", finite(q.pos));
        at(t, "velocity is a number", finite(q.vel));
        at(t, "rotation is a number", finite(q.q) && finite(q.rate));
        at(t, "the camera angles are numbers",
                Double.isFinite(q.vpYaw()) && Double.isFinite(q.vpPitch())
                        && Double.isFinite(q.vpRoll()) && Double.isFinite(q.shownRoll()));
        at(t, "the camera angles stay inside what Viewpoint accepts",
                Math.abs(q.vpPitch()) <= 89.0001 && Math.abs(q.vpYaw()) <= 180.0001
                        && Math.abs(q.vpRoll()) <= 180.0001);
        at(t, "the pack is a number and never negative",
                Double.isFinite(q.volts) && q.volts > 0 && Double.isFinite(q.mah) && q.mah >= 0);
        at(t, "the motors stay between stopped and full",
                q.motorShare(0) >= 0 && q.motorShare(0) <= 1.0001
                        && q.motorShare(3) >= 0 && q.motorShare(3) <= 1.0001);
        at(t, "the motors do not run away in temperature",
                Double.isFinite(q.hottestMotor()) && q.hottestMotor() < 300);
        at(t, "the pack does not run away in temperature",
                !Double.isFinite(q.packC) || (q.packC > -60 && q.packC < 120));
        at(t, "nothing is dragged below the world", q.pos[2] > -1000);
    }

    /** The heading as the rest of the world sees it. */
    private static double rawHeading(Quad q) {
        double[] e = q.euler();
        return Math.toDegrees(e[2]);
    }

    private static boolean finite(double[] v) {
        for (double x : v) if (!Double.isFinite(x)) return false;
        return true;
    }

    private static double length(double[] v) {
        double s = 0;
        for (double x : v) s += x * x;
        return Math.sqrt(s);
    }

    /** A failure names the second it happened at, because a soak that fails at random is noise. */
    private static void at(double t, String what, boolean ok) {
        if (!ok) {
            throw new AssertionError(String.format("after %.1f s of flying: %s", t, what));
        }
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what);
        System.out.println("  ok: " + what);
    }

    private SoakTest() { }
}
