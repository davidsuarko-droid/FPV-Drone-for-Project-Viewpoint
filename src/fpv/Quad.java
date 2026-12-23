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
 * Rigid-body quadcopter. Pure maths, no game imports, so QuadTest runs it standalone.
 * What each effect is, why it is here and where its numbers come from: docs/physics.md.
 *
 * Units: SI. Frame ENU, right handed: X east, Y north, Z up (the game's y axis points south,
 * so Drone flips it at the boundary). Body: x forward, y right, z up; thrust along body +z.
 * Angles out (vpYaw/vpPitch/vpRoll) are degrees in Viewpoint's convention:
 * yaw 0 = east and grows towards the game's +y, pitch+ = nose up, roll+ = right side down.
 */
public final class Quad {
    public static final double G = 9.81;

    // ---- airframe (5 inch freestyle quad, all settable from the settings page)
    public double mass = 0.65;          // kg
    /** What hangs under it. The motors are the airframe's and do not grow with it. */
    public double loadKg = 0;
    // Four, not nine, and the settings file says four too - see the note in FPV_Debug.lua.
    // A quad built out of a scrapyard does not lift nine times its own weight; nine to one is a
    // machine from before all this. This number is also the fallback when the settings cannot
    // be read at all, so it has to be the drone a player would otherwise have been given.
    public double twr = 4.0;            // max static thrust / weight at a full pack
    // Rates the way a flight controller states them, in any of Betaflight's four kinds: see
    // Rates. The drone flies the pilot's profile in use; a Quad made on its own (the tests) gets
    // the standard one, which is what DVD flies: actual, 180 round the centre, 700 at full stick.
    public Rates.Profile rates = Rates.Profile.standard();
    public double tauRate = 0.018;      // s, how fast the loop reaches the asked rate
    public double maxAngAcc = 180.0;    // rad/s^2, motor authority ceiling
    /** How much of roll's authority yaw gets: propeller drag against propeller thrust. */
    public double yawPower = 0.45;
    public double motorTau = 0.030;     // s, how long the motors take to change speed
    /** How much of the motors' thrust hard rotation eats, 0..1. Flips cost lift on a real quad. */
    public double rotationCost = 0.30;
    /** Extra lift within GROUND_REACH of the floor, 0..1. */
    public double groundEffect = 0.18;
    /** Shakiness when dropping through the quad's own wake. */
    public double propwash = 0.45;
    /** Lift lost in the vortex ring, 0..1: up to a fifth on a real quad (Veismann, Caltech). */
    public double vrsLoss = 0.2;

    /** How long the air the quad has thrown down keeps moving, as a share of what physics says. */
    public double wakeLife = 1.0;

    /** Height above whatever is below, in metres; Drone keeps it fed. Infinite means open air. */
    public double clearance = Double.POSITIVE_INFINITY;
    /** Room up to the ceiling from the centre, metres; Drone keeps it fed. Infinite outdoors. */
    public double overhead = Double.POSITIVE_INFINITY;

    // ---- the air the quad has thrown down (DVD 08.12.2026: "дрон же режет воздух и создает
    // такую типо линию и еще мы можем врезаться в свой же воздух"). Puffs of moving air left
    // behind along the way: each sinks, drifts with the wind, spreads and slows, and a quad
    // flying back through one loses lift and is shaken.
    private static final int PUFFS = 128;
    private static final double RHO = 1.225;            // kg/m^3, air
    private final double[] puffAt = new double[3 * PUFFS], puffGo = new double[3 * PUFFS];
    private final double[] puffR = new double[PUFFS], puffAge = new double[PUFFS], puffV0 = new double[PUFFS];
    { java.util.Arrays.fill(puffAge, 99); }
    private int puffNext;
    private double puffWait;                            // seconds since the last puff
    private final double[] puffLast = new double[3];    // where the last one was left
    private final double[] wakeAir = new double[3];     // what the old air is doing where the quad is
    private double wakeDirt;                            // m/s of churn in it
    private double washT;                               // the lift coming and going in churned air

    private double thrustNow;           // the thrust the motors are actually making
    /** What each of the four motors is being asked for, 0 to 1. Front right first, going round. */
    public final double[] motor = new double[4];
    /** Winding temperature of each motor, Celsius. */
    public final double[] motorC = { 20, 20, 20, 20 };
    private int deadMotor;
    private double misfire;             // seconds left of a motor missing its beat, from water
    private double wash;                // how badly the air under the quad is churned up
    private double washP, washQ;        // the wobble the loop has not caught yet
    private final java.util.Random noise = new java.util.Random(7);
    // Drag per body axis, N per (m/s)^2, from frontal area times Cd. Nose on and side on are
    // about the same on a quad - the arms and the camera make up for the narrower front - and
    // the sideways scrubbing a pilot feels is rotorDrag below, not this.
    // The old comment follows: the belly is the big face,
    // which is why a quad tilted over for speed stops accelerating around 130 km/h and why a dead
    // one falls at about 17 m/s instead of forever.
    public double dragX = 0.016, dragY = 0.016, dragZ = 0.022;
    /**
     * Rotor drag, newtons per (m/s) of sideways airspeed at hover thrust. Scales with the thrust
     * the motors are actually making, and acts only in the plane of the discs.
     *
     * This is what a simulator means by a quad's "corner grip": how hard it bites into a turn
     * instead of drifting wide out of it. Measured against the alternatives, raising it is the
     * one change that sharpens cornering without costing anything at the top end - a drift of
     * eight metres a second dies in two seconds instead of nearly four, the coast after letting
     * go drops by a third, and the quad still reaches a hundred and sixty an hour, because in
     * fast flight the air meets the discs from the front rather than across them.
     */
    public double rotorDrag = 0.30;
    /** The mass rotorDrag was measured at: the reference 5". */
    static final double ROTOR_DRAG_MASS = 0.65;
    /**
     * A knob on all of the drag at once, because how much a quad coasts is the one thing a pilot
     * feels immediately and no table of coefficients can settle: below one it carries its speed
     * further, above one it scrubs off sooner.
     */
    public double dragScale = 1.0;
    public double maxLean = 70.0;       // deg, angle mode (DVD 08.12.2026: 55 leaned too little)
    public double angleP = 7.0;         // 1/s, angle error to rate
    public double hoverVolts = 14.8;    // nominal pack voltage the thrust figure is rated at

    // ---- battery (4S 2200 mAh)
    public int cells = 4;
    // A 4S 2200, not the 1300 a freestyle five inch races on: about seven minutes rather than four
    // (DVD 08.12.2026: "батарейки посильнее, быстро разряжаются"). ponytail: the 80 g it weighs
    // over a 1300 is not in `mass` - the drone flies as it did, only longer.
    public double capacityMah = 2200;
    public double maxAmps = 85;         // at full throttle, fresh pack
    /**
     * Internal resistance of the pack, ohms.
     *
     * This one number decides whether a half-flown pack still flies. At 0.030 it did not: at
     * mid charge full throttle pulled the pack to 2.86 volts a cell and left sixty per cent of
     * the thrust, so the drone went soft halfway through every flight and sank out of turns.
     * A good four cell pack with fat leads sits nearer 0.014 - at mid charge that is 3.48 a
     * cell under full load and eighty-eight per cent of the thrust, which is a pack you can
     * fly on. The sag is still there, and still bites at the end; it just no longer arrives
     * in the first minute.
     */
    /**
     * Ohms, the whole pack. This is what "a good pack" means: fourteen milliohms is a fresh
     * race pack of about three and a half a cell, thirty is a tired or cheap one, sixty is a
     * pack that should be in a bin. Everything a bad pack does - sagging early, dying under a
     * punch, warming in your hand - comes out of this one number, so crafting a worse pack
     * later is setting it higher and nothing else.
     */
    public double resistance = 0.014;   // ohm, internal

    // ---- state
    public double[] pos = {0, 0, 0};    // m, ENU
    public double[] vel = {0, 0, 0};    // m/s, ENU
    public double[] q = {1, 0, 0, 0};   // body to world, (w,x,y,z)
    public double[] rate = {0, 0, 0};   // rad/s, body (p roll, q pitch, r yaw)
    public double mah = 0;              // consumed
    public double drain = 1;            // the server's battery drain, 1 as the pack is
    public double misfires = 1;         // the server's rain on the motors: 1 as it is, under 1 mild, 0 none
    public double volts = 16.8;
    /**
     * What the pack would read with the motors off.
     *
     * The loaded voltage is the honest one to show and the wrong one to judge by: under a punch
     * a healthy pack dives a volt a cell and comes straight back, so a warning that reads it
     * cries wolf in the middle of every flip. This is what is left, and warnings watch this.
     */
    public double restVolts = 16.8;

    /**
     * The air temperature, in Celsius, and how hard it is raining, 0 to 1. Drone handed them
     * from the game's weather.
     */
    public double ambientC = 20;
    /** Degrees a fire adds to the air round the drone. */
    public double fireC;
    public double rain = 0;
    /** How wet the airframe has got, 0 dry to 1 soaked through. */
    public double wet = 0;
    /** What the pack can actually give at today's temperature, mAh. */
    public double usableMah = 2600;
    /** What the pack itself is at, not the air: it heats itself and that changes how it flies. */
    public double packC = Double.NaN;   // not known until the air temperature is
    private double slowSag = 0;         // the part of the sag that takes a second to let go

    /**
     * How much of the stick the speed controllers are letting through, one down to nothing.
     *
     * It falls in a twentieth of a second and comes back over a second and a half, and that
     * asymmetry is the whole point. Deciding it fresh every frame does not end a flight: the
     * controllers cut, the pack stops being asked for anything, the voltage springs back, and
     * the next frame gives full thrust again - an empty pack climbing at seventeen metres a
     * second on a fifty per cent duty cycle. A real controller holds the power back until the
     * pack has genuinely recovered, so the pack is loaded again before it has, and what the
     * pilot gets is the sputter everyone knows: one last weak climb, and then the ground.
     */
    private double escPower = 1;
    public double amps = 0;
    public boolean armed = false;
    public boolean angleMode = false;
    /**
     * 3D mode, as on a real quad with reversible props: the throttle counts from the middle of
     * its travel, down of centre spins the motors the other way and pushes the other way. That
     * is what lets you hang inverted instead of falling out of a flip.
     */
    public boolean mode3D = false;
    /**
     * Wind, in metres per second, ENU. `windMean` is what the weather says; what the drone
     * actually feels is that plus gusts plus buffeting, which is the honest way round.
     *
     * For a 650 gram five inch quad the steady wind is rarely the problem - it just means the
     * drone leans into it and drifts if you let it. What throws it about is the gusting: pilots
     * fly in 15-20 mph of steady wind routinely and get caught out by gusts half again as
     * strong, and by the mechanical turbulence that rolls off buildings and trees. So the steady
     * part is capped low, and the character comes from two noise terms: slow gusts of a few
     * seconds and fast buffeting of a fraction of a second.
     */
    public double[] windMean = {0, 0, 0};
    public double[] wind = {0, 0, 0};   // what it feels this instant: mean + gust + buffet
    public double gustiness = 0.45;     // gust size as a share of the steady wind
    public double turbulence = 0.7;     // m/s of broadband buffeting in moving air
    private final double[] gust = new double[3];
    private final double[] buffet = new double[3];

    /**
     * Sticks, -1..1 (throttle 0..1). What the pilot sees in the goggles: roll+ tips the horizon
     * right side down, pitch+ puts the nose down (elevator away, the quad flies forward),
     * yaw+ turns the view right. Radio.invert lets a channel be flipped if a stick reads the
     * other way round. ponytail: the roll sign is the one thing I could not settle without
     * flying it - the "Mirror roll" setting flips it in place if the horizon tips wrongly.
     */
    public double stickRoll, stickPitch, stickYaw, throttle;
    /** The turn asked in degrees a second, past the rates (the mouse on the keys); NaN: the yaw stick. */
    public double yawDps = Double.NaN;
    public boolean mirrorRoll = false;

    public void reset(double x, double y, double z, double yawDeg) {
        pos = new double[]{x, y, z};
        vel = new double[]{0, 0, 0};
        rate = new double[]{0, 0, 0};
        setYaw(yawDeg);
        updatePose();
        mah = 0;
        thrustNow = 0;
        wash = 0;
        washT = 0;
        wakeDirt = 0;
        java.util.Arrays.fill(wakeAir, 0);
        java.util.Arrays.fill(puffAge, 99);
        puffWait = 99;
        struck = 0;
        washP = 0;
        washQ = 0;
        volts = fullVolts();
        amps = 0;
        packC = Double.NaN;
        slowSag = 0;
        escPower = 1;
        // Water and a dead motor are damage to THIS airframe, and drying happens only while
        // the model is stepping. Left standing, a drone put away wet came back out wet: the
        // screen flashed WATER IN MOTORS over a fresh pack and two thirds of the thrust was
        // gone, for every flight after the one it rained on, until the game was restarted.
        wet = 0;
        misfire = 0;
        clearance = Double.POSITIVE_INFINITY;
        overhead = Double.POSITIVE_INFINITY;
        for (int i = 0; i < 4; i++) { motor[i] = 0; motorC[i] = ambientC; }
    }

    public double fullVolts() { return cells * 4.2; }

    /**
     * The flight controller makes up for the sag, as Betaflight's sag compensation does: a stick
     * gives what it gave on a full pack for as long as the pack has it to give. So the hover
     * stays where it was through the flight and the thrust holds to about three volts a cell,
     * then goes - instead of the drone going soft from the first minute (DVD 27.11.2026, from
     * a simulator and from a real three inch). What a tired pack loses is the top of the
     * stick, the punch, which is what a real one loses.
     */
    double compensated() { double f = fullVolts() / hoverVolts; return f * f; }

    /**
     * What one cell sits at, with nothing drawn from it, against how much is left in it.
     *
     * This was a curve of two terms picked to look about right, and about right is not what a
     * pilot reads. A lithium pack does three different things on the way down: it drops sharply
     * over the first fifth, then holds an almost flat plateau for most of the flight, then falls
     * off a cliff at the end - and no two-term curve has all three. The old one read 3.50 a cell
     * at a fifth left, where a real pack reads 3.70, so the whole second half of every flight
     * looked more desperate than it was.
     *
     * These are the numbers off a bench chart, every tenth, and the shape comes for free.
     */
    private static final double[] RESTING = {
        3.30, 3.60, 3.70, 3.75, 3.79, 3.82, 3.87, 3.93, 4.00, 4.08, 4.20
    };

    static double restingCell(double soc) {
        double at = Math.max(0, Math.min(1, soc)) * (RESTING.length - 1);
        int i = (int) at;
        if (i >= RESTING.length - 1) return RESTING[RESTING.length - 1];
        return RESTING[i] + (RESTING[i + 1] - RESTING[i]) * (at - i);
    }

    private void setYaw(double vpYawDeg) {
        // vpYaw grows towards the game's +y, which is -Y here, so the maths heading is its negative.
        double h = Math.toRadians(-vpYawDeg) * 0.5;
        q = new double[]{Math.cos(h), 0, 0, Math.sin(h)};
    }

    /** One step. dt is split so that a 30 fps frame still integrates a 500 Hz loop. */
    public void step(double dt) {
        if (dt <= 0) return;
        if (dt > 0.25) dt = 0.25;                 // a stall must not teleport the drone
        int n = (int) Math.ceil(dt / 0.002);
        double h = dt / n;
        wake(dt);
        for (int i = 0; i < n; i++) sub(h);
        updatePose(dt);
    }

    /**
     * Propeller radius, metres, from the weight: a 650 g five inch has 63.5 mm, and props grow
     * as the cube root of what they lift (a 30 g whoop about 23 mm). No spec key for it.
     */
    double rotorR() { return 0.0635 * Math.cbrt(Math.max(0.01, mass) / 0.65); }

    /** How fast four discs push the air down to make this thrust, hanging still: momentum theory. */
    double inducedV(double thrust) {
        double r = rotorR();
        return Math.sqrt(Math.max(0, thrust) / (8 * RHO * Math.PI * r * r));
    }

    /**
     * Once a frame: leave a puff of the air just pushed down, age the old ones, and add up what
     * those the quad is in are doing. A puff is not looked at in its first quarter second - that
     * air is still the quad's own stream, which the vortex ring in sub() already covers.
     *
     * Numbers (the research of 08.12.2026): the air leaves at the induced speed, 7 m/s for a five
     * inch hanging still and less the faster it flies (Glauert); it slows with a time of 68 rotor
     * radii over that speed, 0.6 s, and sooner in turbulent wind; it spreads at 0.08 of its speed.
     * ponytail: a fixed ring of 128, the oldest overwritten; at 20 m/s that is two seconds of
     * line, about as long as a real wake keeps its shape.
     */
    private void wake(double dt) {
        double r = rotorR();
        double hoverV = inducedV((mass + loadKg) * G);
        double meanSpeed = Math.hypot(windMean[0], windMean[1]);
        double tau = wakeLife * 68 * r / Math.max(0.5, hoverV) / (1 + turbulence * Math.min(1, meanSpeed / 4.0));
        double fade = Math.exp(-dt / Math.max(0.05, tau));

        double[] up = bodyAxis(2);
        puffWait += dt;
        double moved = Math.sqrt(sq(pos[0] - puffLast[0]) + sq(pos[1] - puffLast[1]) + sq(pos[2] - puffLast[2]));
        if (armed && thrustNow > 0.15 * (mass + loadKg) * G && (puffWait >= 0.05 || moved > 1.5 * r)) {
            double ax = wind[0] - vel[0], ay = wind[1] - vel[1], az = wind[2] - vel[2];
            double along = ax * up[0] + ay * up[1] + az * up[2];
            double side2 = Math.max(0, ax * ax + ay * ay + az * az - along * along);
            double vh = inducedV(thrustNow);
            double vi = Math.sqrt(Math.max(0, (-side2 + Math.sqrt(side2 * side2 + 4 * sq(sq(vh)))) / 2));
            int k = puffNext;
            puffNext = (puffNext + 1) % PUFFS;
            for (int i = 0; i < 3; i++) {
                puffAt[3 * k + i] = pos[i] - up[i] * 0.08;
                puffGo[3 * k + i] = -up[i] * vi;
                puffLast[i] = pos[i];
            }
            puffR[k] = 2.7 * r;
            puffAge[k] = 0;
            puffV0[k] = vi;
            puffWait = 0;
        }

        wakeAir[0] = wakeAir[1] = wakeAir[2] = 0;
        wakeDirt = 0;
        for (int k = 0; k < PUFFS; k++) {
            if (puffAge[k] > 3) continue;
            puffAge[k] += dt;
            double speed = 0;
            for (int i = 0; i < 3; i++) {
                puffGo[3 * k + i] *= fade;
                puffAt[3 * k + i] += (wind[i] + puffGo[3 * k + i]) * dt;
                speed += sq(puffGo[3 * k + i]);
            }
            speed = Math.sqrt(speed);
            puffR[k] += (0.08 * speed + 0.05) * dt;
            if (puffAge[k] < 0.25) continue;
            double d2 = sq(pos[0] - puffAt[3 * k]) + sq(pos[1] - puffAt[3 * k + 1]) + sq(pos[2] - puffAt[3 * k + 2]);
            double r2 = sq(puffR[k]);
            if (d2 >= r2) continue;
            double in = sq(1 - d2 / r2);
            for (int i = 0; i < 3; i++) wakeAir[i] += in * puffGo[3 * k + i];
            // The mean flow dies first; the churn it leaves behind lasts a while longer.
            wakeDirt += in * (speed + 0.25 * puffV0[k] * Math.exp(-puffAge[k] / (2.5 * tau)));
        }
    }

    private static double sq(double v) { return v * v; }

    private static double smooth(double a, double b, double v) {
        double t = Math.max(0, Math.min(1, (v - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    /** For the tests: how hard the old air is churning where the quad is, m/s. */
    double wakeDirt() { return wakeDirt; }
    /** For the tests: how churned the air through the discs is, 0..1. */
    double wash() { return wash; }

    /** Centre to the rim of a propeller, and how far over the centre its disc stands. */
    private static final double RIM = 0.11 + 0.0635, RIM_UP = 0.016;
    /** What an armed motor turns at with nothing asked of it. Betaflight's own five and a half. */
    static final double IDLE = 0.055;
    private double struck;                  // seconds of propellers still recovering

    /** How high the centre is when something first touches: the belly, or a rim if tilted. */
    public double belly() {
        double up = bodyAxis(2)[2];
        double lean = Math.sqrt(Math.max(0, 1 - up * up));
        return Math.max(0.04, RIM * lean - RIM_UP * up);
    }

    /**
     * It has just arrived on the ground.
     *
     * Flat on its belly it skids. Leaned over - and a quad going anywhere is leaned over - the
     * first thing down is the rim of a propeller, and a rim does not skid: it catches, and the
     * drone goes on over it. The blow is once, on arriving. Dealt every frame it was on the
     * ground, the motors kept feeding it: fourteen hundred degrees a second in the recording,
     * with the sticks dead for as long as any rim touched anything.
     */
    public void strike() {
        double speed = groundSpeed();
        if (belly() <= 0.045 || speed < 2.5) return;
        double ex = vel[0] / speed, ey = vel[1] / speed;
        vel[0] *= 0.6; vel[1] *= 0.6;
        // About the level axis to the left of the way it was going: the top goes on ahead.
        double spin = Math.min(8, speed * 0.9);
        for (int i = 0; i < 3; i++) {
            double[] b = bodyAxis(i);
            rate[i] += spin * (-ey * b[0] + ex * b[1]);
        }
        struck = 0.2;
    }

    /** On the ground with the motors running: it takes what its weight on it allows. */
    public void touch(double dt) {
        tipping = 0;
        double speed = groundSpeed();
        if (speed < 0.05) return;
        double weight = Math.max(0, G - thrustNow * bodyAxis(2)[2] / (mass + loadKg));
        double keep = 1 - Math.min(speed, 0.6 * weight * dt) / speed;
        vel[0] *= keep; vel[1] *= keep;
    }

    /**
     * Left alone on the ground it lies flat, on its belly or on its back, whichever is nearer.
     * Standing on one propeller at thirty degrees it took off sideways into the ground again.
     *
     * It falls flat, the way a thing tipped on an edge does: slow to start, quickest as it lands.
     * It used to swing level at one even rate and stop dead, which in the goggles was the camera
     * being straightened by a hand (DVD 09.12.2026: "должен как бы упасть").
     */
    private double tipping;
    private double kickDeg = 140;            // how hard the corner of a missed beat drops                  // radians a second it is falling over at
    public void settle(double dt) {
        double[] up = bodyAxis(2);
        double side = up[2] < -0.2 ? -1 : 1;
        double ax = up[1] * side, ay = -up[0] * side;                // up x (0, 0, side)
        double sin = Math.sqrt(ax * ax + ay * ay);
        double off = Math.atan2(sin, up[2] * side);
        tipping = Math.min(14, tipping + (8 + 90 * Math.sin(off)) * dt);   // g over a rim's ten centimetres
        double turn = Math.min(tipping * dt, off);
        if (turn >= off) tipping = 0;                               // down: the fall ends on the floor
        if (turn < 1e-6) return;
        // Dead on its edge there is no nearer way: over its own left.
        double[] left = bodyAxis(1);
        if (sin < 1e-6) { ax = left[0]; ay = left[1]; sin = Math.max(1e-6, Math.hypot(ax, ay)); }
        double c = Math.cos(turn / 2), s = Math.sin(turn / 2) / sin;
        double x = ax * s, y = ay * s;
        // A turn of the world, so it goes on the left of the attitude.
        q = new double[] { c * q[0] - x * q[1] - y * q[2],
                           c * q[1] + x * q[0] + y * q[3],
                           c * q[2] + y * q[0] - x * q[3],
                           c * q[3] + x * q[2] - y * q[1] };
        normalise();
    }

    private void sub(double dt) {
        // ---- rate target from the sticks.
        // In this frame a positive body rate p puts the LEFT side down, q puts the nose down and
        // r turns the view LEFT, while the sticks are named as the pilot sees them, so the two
        // that disagree carry a minus. euler() reads back the other way round: roll+ is right
        // side down, pitch+ is nose up.
        double tp, tq, tr;
        if (armed && angleMode) {
            double[] e = euler();
            double wantRoll = Math.toRadians(maxLean) * clampStick(stickRoll);    // right stick, right side down
            double wantPitch = -Math.toRadians(maxLean) * clampStick(stickPitch); // stick away, nose down
            tp = angleP * (wantRoll - e[0]);
            tq = -angleP * (wantPitch - e[1]);
            tr = Double.isNaN(yawDps) ? -rateFor(2, stickYaw) : -Math.toRadians(yawDps);
        } else if (armed) {
            tp = rateFor(0, stickRoll);
            tq = rateFor(1, stickPitch);
            tr = Double.isNaN(yawDps) ? -rateFor(2, stickYaw) : -Math.toRadians(yawDps);
        } else {
            tp = tq = tr = 0;                            // disarmed: motors off, it just falls
        }
        // How much authority the motors have right now. Near idle they can barely differentiate,
        // which is why a quad at zero throttle answers the sticks so poorly, and churned air
        // under the quad costs authority as well.
        double spin = Math.sqrt(Math.max(0.02, armed ? Math.min(1, throttle) : 0.02));
        double authority = (0.25 + 0.75 * spin) * (1 - 0.35 * wash);
        double lag = tauRate / Math.max(0.2, authority);
        // Propellers that have just met the ground are not steering anything.
        if (struck > 0) { struck -= dt; authority *= 0.12; }
        double cap = maxAngAcc * authority;
        rate[0] = track(rate[0], tp, dt, lag, cap);
        rate[1] = track(rate[1], tq, dt, lag, cap);

        // Yaw is not made the way roll and pitch are, and it shows.
        //
        // Rolling means pushing two motors harder and two softer: a difference in thrust, on a
        // long arm, and it is immediate. Yawing means letting the two motors that spin one way
        // run ahead of the two that spin the other, and what turns the quad is the difference in
        // the drag their propellers meet - a far smaller force, through the quad's own heaviest
        // axis, and it cannot appear until the motors have actually changed speed. So yaw builds
        // slower and tops out lower than the stick asks, and it needs revs to exist at all: at
        // idle there is no headroom to run anything ahead and the quad barely turns.
        //
        // That is the same thing a per-axis inertia tensor would say - these quads are about
        // twice as hard to turn about yaw as about pitch - said in the terms this model uses.
        double yawing = yawPower * (0.4 + 0.6 * spin) * (1 - 0.35 * wash);
        // The revs limit not only how fast yaw comes up but how far it gets: running two motors
        // ahead of two needs somewhere for the other two to go, and at idle there is nowhere.
        // Full rate from hover revs upwards, where both pairs have somewhere to go; sharply
        // less below, where the pair that must slow down is already at its floor.
        double yawReach = Math.min(1, 0.25 + 1.3 * spin);
        rate[2] = track(rate[2], tr * yawReach, dt,
                        tauRate / Math.max(0.1, yawing), maxAngAcc * yawing);

        // Dropping through its own wake shakes a quad about: this is propwash. It is kept out of
        // the rate the loop is holding, because what you see is what the loop has not caught yet.
        double shake = Math.toRadians(40) * wash * propwash;
        // A shiver of five to ten a second, the part of the real 20-100 Hz a screen can show.
        washP += (noise.nextGaussian() * shake - washP) * Math.min(1, dt / 0.03);
        washQ += (noise.nextGaussian() * shake - washQ) * Math.min(1, dt / 0.03);

        // ---- attitude: qdot = 0.5 * q times omega
        double p = rate[0] + washP, qq = rate[1] + washQ, r = rate[2];
        double w0 = q[0], x0 = q[1], y0 = q[2], z0 = q[3];
        double dw = 0.5 * (-x0 * p - y0 * qq - z0 * r);
        double dx = 0.5 * (w0 * p + y0 * r - z0 * qq);
        double dy = 0.5 * (w0 * qq - x0 * r + z0 * p);
        double dz = 0.5 * (w0 * r + x0 * qq - y0 * p);
        q[0] += dw * dt; q[1] += dx * dt; q[2] += dy * dt; q[3] += dz * dt;
        normalise();

        // ---- thrust. Props give thrust about rpm squared and the ESC maps the stick about
        // linearly to rpm, so a squared curve is what a real quad feels like (hover near half
        // stick at 4:1).
        // Thrust goes as the square of the revs and the revs go with the voltage, so what a sag
        // costs is its square. Taking it straight cost far too little: an empty pack still left
        // nine tenths of the thrust, and the drone simply flew on at nought per cent.
        double sagV = Math.max(0.05, volts / hoverVolts);
        double volt2 = sagV * sagV;
        double sag = 1;

        // The speed controllers give up before the pack does.
        //
        // A real ESC watches the voltage in front of it and shuts down around three volts a
        // cell, partly to save the pack and partly because below that it cannot commutate
        // reliably. Without that the model let an empty pack keep flying: the voltage
        // collapsed, the thrust fell with its square, and a quarter of nine to one is still
        // enough to hover. This is what makes the end of a flight unmistakable rather than
        // merely sluggish - it hovers, and then it stops.
        //
        // And a controller that has shut down is not drawing current while it does it, which
        // is the half that was missing. With the thrust cut but the pack still being asked for
        // eighty amps, the voltage went on collapsing - five volts across four cells in one
        // recording, a number no pack has ever shown and lived - and nothing could end it.
        // Taking the current away with the thrust lets the voltage come back, which starts the
        // controllers again, which pulls it down again: the stutter a real quad does on a flat
        // pack, out of the same two rules rather than out of a special case.
        double perCell = volts / Math.max(1, cells);
        double letThrough = perCell < 3.1 ? Math.max(0, (perCell - 2.8) / 0.3) : 1;
        escPower += (letThrough - escPower)
                * Math.min(1, dt / (letThrough < escPower ? 0.05 : 1.5));
        double escCut = Math.max(0, Math.min(1, escPower));
        sag *= escCut;

        // Cold air is denser, and a propeller bites denser air harder: about four per cent more
        // thrust for every ten degrees below twenty. Pilots do notice their quads punching
        // better in winter - and then notice the other half of the bargain, below.
        double density = (273.15 + 20) / Math.max(200, 273.15 + ambientC);
        sag *= density;
        double thr = armed ? Math.max(0, Math.min(1, throttle)) : 0;
        double asked;
        if (!armed) {
            // Disarmed means stopped, and it has to be said separately because of what zero
            // means in each mode. In angle and acro a zero stick is already no thrust, so
            // dropping the throttle to zero was enough. In 3D a zero stick is FULL REVERSE -
            // the centre is where the motors stop - so the same zero used to turn a disarmed
            // quad into one driving itself at the ground, at sixty amps, because thr came back
            // out of the branch below as abs(-1). Both numbers belong to a flying drone, and a
            // disarmed one is not flying.
            asked = 0;
            thr = 0;
        } else if (mode3D) {
            double t = (thr - 0.5) * 2;                 // centre stick is motors stopped
            asked = twr * mass * G * sag * Math.signum(t) * Math.min(compensated() * t * t, volt2);
            thr = Math.abs(t);                          // the pack sees the same current either way
        } else {
            asked = twr * mass * G * sag * Math.min(compensated() * thr * thr, volt2);
        }

        // The four motors, at last, instead of one number.
        //
        // A flight controller mixes the throttle with what it is asking of each axis: two
        // motors up and two down for a roll, the diagonal pairs for yaw. Working that mix out
        // costs almost nothing and gives three things this model was faking separately - what
        // each motor is doing (which is what an OSD shows), what is lost when a motor runs out
        // of travel at the top (which was a guessed "rotation cost"), and how hard each one is
        // working (which is heat, below). It is also simply true, which is the real argument.
        double axisScale = Math.toRadians(Math.max(60, rates.max(0)));
        // How much of a motor's travel each axis asks for at full rate. At a half it saturated
        // the pair outright even at half throttle, which no real quad does; a third leaves
        // headroom everywhere except wide open, where running out is the point.
        double dRoll  = 0.30 * rate[0] / axisScale;
        double dPitch = 0.30 * rate[1] / axisScale;
        double dYaw   = 0.20 * rate[2] / axisScale;
        double wanted = 0, got = 0;
        for (int i = 0; i < 4; i++) {
            // X layout. Which motor is which corner is not a matter of opinion - it falls
            // out of these signs, and it was written down wrong here for a while, which put
            // the four dials on the pilot's screen in the wrong corners. Measured, by asking
            // the model for a nose-down and then a right roll and seeing which pair works:
            // 0 is the REAR RIGHT, and 1, 2, 3 go round from there - rear left, front left,
            // front right. QuadTest.theMotorsSitWhereTheySay pins it so it cannot drift again.
            double sRoll = (i == 0 || i == 3) ? -1 : 1;  // right pair eases off for a right roll
            double sPitch = (i < 2) ? 1 : -1;            // rear pair pushes for a nose-down pitch
            // Props out, as the modeller built it: front right and rear left clockwise. A turn to
            // the left is what the frame does when the clockwise pair runs ahead.
            double sYaw = (i == 1 || i == 3) ? 1 : -1;
            double want = thr + sRoll * dRoll + sPitch * dPitch + sYaw * dYaw;
            wanted += Math.abs(want);
            // A flight controller never lets an armed motor stop: started again in the air it may
            // not start. In 3D the middle of the stick is stopped, and says so.
            motor[i] = Math.max(armed && !mode3D ? IDLE : 0, Math.min(1, want));
            got += motor[i];
        }

        // What the mix could not deliver, because a motor hit the top or the bottom. This is
        // the honest version of the old guess: at a third of the stick nothing is clipped and
        // a roll costs nothing, wide open the upper pair has nowhere to go and it costs plenty.
        if (wanted > 1e-6) asked *= Math.max(0.35, got / wanted);

        // Heat. A winding turns current into warmth by its square and loses it to the air it
        // is flown through, so the worst thing a quad can do is hang still at high throttle -
        // full load, no airflow - and the easiest is to go fast. Hovering costs a motor about
        // twenty seven degrees, full throttle standing still settles near eighty five, and it
        // takes half a minute either way: slow enough that freestyle never notices, which is
        // right, and quick enough that holding a hover over something does.
        double airflow = 1 + groundSpeed() / 6.0;
        double hottest = 0;
        for (int i = 0; i < 4; i++) {
            double heat = 160 * motor[i] * motor[i] * 0.012;
            // Flames are not a breeze: what comes off them is the same however fast it is flown through.
            double lost = (motorC[i] - ambientC) * 0.03 * airflow - fireC * 0.06;
            motorC[i] += (heat - lost) * dt;
            if (motorC[i] > hottest) hottest = motorC[i];
        }
        // Past about ninety a motor starts giving back less than it is given, and the drone
        // sags before anything breaks - which is the warning a pilot can act on.
        if (hottest > 90) asked *= Math.max(0.4, 1 - (hottest - 90) / 90.0);

        // Rain. A quad is not sealed: a few minutes of drizzle is survivable and pilots do fly
        // in it, but water finds the motors and the board eventually, and when it does the
        // first sign is not a clean failure - it is a motor missing a beat.
        //
        // What dries it is its own propellers. Left lying it takes ten minutes; hovering under a
        // roof, a couple. It was ten either way, and a drone flown into a house stayed soaked.
        if (rain > 0.02) {
            wet = Math.min(1, wet + rain * dt / 90.0);
        } else {
            double blown = (motor[0] + motor[1] + motor[2] + motor[3]) / 4;
            wet = Math.max(0, wet - dt * (1 / 600.0 + (armed ? blown / 50.0 : 0)));
        }
        if (wet > 0.55) {
            double risk = (wet - 0.55) / 0.45;
            misfire = Math.max(0, misfire - dt);
            // Soaked through it misses a beat about every second and drops the corner hard - the
            // realistic setting, and DVD likes it (09.12.2026). The server's mild one misses every
            // two or three seconds, shorter and softer; off is never.
            boolean hard = misfires >= 1;
            if (misfire <= 0 && armed && misfires > 0 && noise.nextDouble() < risk * dt * (hard ? 1.5 : 0.6)) {
                misfire = hard ? 0.12 + noise.nextDouble() * 0.2 : 0.08 + noise.nextDouble() * 0.12;
                kickDeg = hard ? 140 : 90;
                deadMotor = noise.nextInt(4);
            }
            // One motor, and the drone drops that corner. All four at once for a fifth of a
            // second, which is what this used to be, was a dip nobody could tell from a gust.
            if (misfire > 0) {
                motor[deadMotor] = 0;
                asked *= 0.75;
                double kick = Math.toRadians(kickDeg) * Math.min(1, dt / 0.04);
                washP += (deadMotor == 1 || deadMotor == 2 ? 1 : -1) * kick;       // the left side down
                washQ += (deadMotor >= 2 ? 1 : -1) * kick;                         // the nose down
                washP = Math.max(-1.1, Math.min(1.1, washP));
                washQ = Math.max(-1.1, Math.min(1.1, washQ));
            }
        }

        // Motors take a moment to change speed: the punch out of a dive is not instant.
        thrustNow += (asked - thrustNow) * Math.min(1, dt / Math.max(1e-4, motorTau));
        double force = thrustNow;

        // Close to the ground the air it pushes down comes back: a quad floats on landing.
        // Ground effect reaches about one rotor across, not half a metre: a five inch prop is
        // 13 cm, and the cushion is gone by the time the quad is knee high. The old reach made
        // it float where a real one would already be falling. The reach goes with the propeller:
        // 2.4 radii, 15 cm on a five inch and 5 on a whoop, which floated a hand high before.
        double rotor = rotorR();
        double reach = 2.4 * rotor;
        if (clearance < reach && clearance >= 0) {
            force *= 1 + groundEffect * (1 - clearance / reach);
        }
        // And close under a ceiling the air cannot get in above the discs: the quad is sucked
        // up. Sanchez-Cuevas' fit, T/T0 = 1 / (1 - (R / (z + 0.0378))^2 / 6.924): +3 % at 10 cm
        // on a five inch, +8 % at 5, and it grows as it closes, so it pulls the quad in.
        if (overhead < 0.5 && overhead >= 0) {
            double z = Math.max(0.005, overhead - RIM_UP);
            force *= 1 / Math.max(0.6, 1 - sq(rotor / (z + 0.0378)) / 6.924);
        }

        // ---- its own air. The vortex ring: coming down the axis of the thrust into the air it
        // is pushing down, it recirculates through the discs - lift drops a fifth and comes and
        // goes, the quad shakes. In shares of the induced speed (Johnson, NASA TP-2005-213477):
        // felt from 0.2, the whole of it from 0.45 to 1.5, gone in the windmill state past 2, and
        // gone too once it moves sideways faster than 0.95 of it - flying forward out of propwash
        // works, as pilots know. A drop on zero throttle is clean: there is no stream to fall into.
        double[] up = bodyAxis(2);
        double vi = Math.max(0.5, inducedV(thrustNow));
        double airX = wind[0] + wakeAir[0] - vel[0], airY = wind[1] + wakeAir[1] - vel[1], airZ = wind[2] + wakeAir[2] - vel[2];
        double axial = airX * up[0] + airY * up[1] + airZ * up[2];
        double across2 = Math.max(0, airX * airX + airY * airY + airZ * airZ - axial * axial);
        double x = axial / vi;
        double vrs = smooth(0.2, 0.45, x) * (1 - smooth(1.5, 2.0, x)) * Math.max(0, 1 - across2 / sq(0.95 * vi));
        // Old air coming down through the discs takes its share of the bite (a five inch's blades
        // meet the air at about 3.7 times the induced speed), and its churn shakes like propwash.
        double down = -(wakeAir[0] * up[0] + wakeAir[1] * up[1] + wakeAir[2] * up[2]);
        force *= 1 - Math.max(0, Math.min(0.5, down / (3.7 * vi)));
        // Just over the floor the stream comes back round the sides: a little churn there too.
        double floorChurn = clearance >= 0 ? 0.3 * Math.max(0, 1 - clearance / (4 * rotor)) * Math.min(1, thrustNow / Math.max(1e-6, mass * G)) : 0;
        double churn = Math.min(1, Math.max(Math.max(vrs, floorChurn), wakeDirt / Math.max(vi, 0.5 * inducedV(mass * G))));
        wash += (churn - wash) * Math.min(1, dt / 0.25);
        washT += (noise.nextGaussian() - washT) * Math.min(1, dt / 0.15);
        force *= 1 - vrsLoss * vrs + 0.1 * wash * washT;
        double ax = up[0] * force, ay = up[1] * force, az = up[2] * force - (mass + loadKg) * G;

        // ---- what the air is doing right now
        double meanSpeed = Math.sqrt(windMean[0] * windMean[0] + windMean[1] * windMean[1]);
        double gustShake = turbulence * Math.min(1, meanSpeed / 4.0);
        for (int i = 0; i < 3; i++) {
            double gustSize = gustiness * meanSpeed * (i == 2 ? 0.3 : 1);
            gust[i] += (noise.nextGaussian() * gustSize - gust[i]) * Math.min(1, dt / 3.0);
            buffet[i] += (noise.nextGaussian() * gustShake - buffet[i]) * Math.min(1, dt / 0.4);
            wind[i] = windMean[i] + gust[i] + buffet[i];
        }

        // ---- drag on the airspeed, per body axis
        double rx = vel[0] - wind[0] - wakeAir[0], ry = vel[1] - wind[1] - wakeAir[1], rz = vel[2] - wind[2] - wakeAir[2];
        double[] bx = bodyAxis(0), by = bodyAxis(1);
        double vbx = rx * bx[0] + ry * bx[1] + rz * bx[2];
        double vby = rx * by[0] + ry * by[1] + rz * by[2];
        double vbz = rx * up[0] + ry * up[1] + rz * up[2];
        double fbx = -dragX * dragScale * vbx * Math.abs(vbx);
        double fby = -dragY * dragScale * vby * Math.abs(vby);
        double fbz = -dragZ * dragScale * vbz * Math.abs(vbz);

        // Rotor drag, which is most of why a real quad slows down.
        //
        // A spinning disc moving sideways through the air meets it unevenly: the blade coming
        // forward bites more than the one going back, and the difference is a force in the plane
        // of the disc, against the motion. Unlike the body's drag it rises with speed only
        // linearly, and it rises with how hard the motors are working, so it is strongest where
        // the frame's own drag is weakest - drifting at walking pace with the props loaded.
        //
        // This is also why the two complaints about the feel were both right at once. With only
        // the body's quadratic drag the quad skated at low speed and felt over-damped at high
        // speed, and no single coefficient could fix both ends: they need different curves.
        // Taken in the body's own plane, this term fades by itself in fast flight, where the air
        // meets the disc from the front rather than across it.
        //
        // It goes with the thrust, so with the weight held up: rotorDrag is the 5"'s, and a lighter
        // quad has as much less of it as it is lighter. Taken as one number for every size, a 30 g
        // Tinywhoop met the 650 g quad's rotor drag and crawled - 6 km/h on the keys at a 30
        // degree lean (DVD 27.11.2026, the black box).
        double load = thrustNow / Math.max(1e-6, mass * G);
        double inPlane = rotorDrag * dragScale * load * mass / ROTOR_DRAG_MASS;
        fbx += -inPlane * vbx;
        fby += -inPlane * vby;
        ax += (bx[0] * fbx + by[0] * fby + up[0] * fbz);
        ay += (bx[1] * fbx + by[1] * fby + up[1] * fbz);
        az += (bx[2] * fbx + by[2] * fby + up[2] * fbz);

        double heavy = mass + loadKg;
        vel[0] += ax / heavy * dt; vel[1] += ay / heavy * dt; vel[2] += az / heavy * dt;
        pos[0] += vel[0] * dt; pos[1] += vel[1] * dt; pos[2] += vel[2] * dt;

        // ---- battery: the current rises faster than the thrust, the sag follows the draw
        // Current against stick. The exponent is set by where a quad actually hovers: a five
        // inch on four cells pulls ten or eleven amps hanging still, and hanging still is a
        // third of the stick on a nine to one quad. At 1.5 that came out half again too
        // thirsty; at 1.85 hovering costs eleven amps and punches cost relatively more, which
        // is both truer and how it feels.
        // What the stick asks for. What the pack can actually give is settled further down,
        // once its state is known: a tired pack cannot be made to deliver its rated current
        // by asking harder, and pretending otherwise took the voltage somewhere no pack goes.
        double wantedAmps = maxAmps * Math.pow(thr, 1.85) * escCut;
        amps = wantedAmps;

        // Hammering a pack gets less out of it than cruising does.
        //
        // Charge is not a tank of fuel: drawn hard, some of it never comes out at all, and the
        // faster it is drawn the more is lost. A pack rated for a gentle hour gives up a good
        // fifth of itself when it is emptied in four minutes. So a punchy flight is shorter than
        // the same milliamp-hours flown smoothly, which is a thing every pilot knows and no
        // counter of coulombs will ever show. Below about five times its own capacity an hour
        // the loss is not worth counting.
        double cRate = amps / Math.max(0.1, capacityMah / 1000.0);
        double greedy = 1 + 0.005 * Math.max(0, cRate - 5);
        mah += amps * greedy * drain * 1000.0 * dt / 3600.0;
        // A cold pack is a smaller pack. Below about twenty degrees a lithium cell gives up
        // part of its charge and its internal resistance climbs steeply - at freezing a pack
        // hands over something like three quarters of what it holds and sags twice as hard,
        // which is why winter pilots keep their packs inside their coats until the moment they
        // fly. This is the other half of the winter bargain: more punch, far less of it.
        double chill = Math.max(0, Math.min(1, (20 - ambientC) / 30.0));
        // And then there is proper cold, which the curve above says nothing about.
        //
        // That one is full at minus ten and flat below it, so minus eighty flew exactly like
        // minus ten - the pilot tried it and asked what it was supposed to change. Lithium does
        // not work that way: at minus twenty a pack gives about half of itself, and somewhere
        // around minus forty the electrolyte stops carrying ions at all and the pack is a
        // brick. This is that second regime, and it begins where the first one ends, so
        // ordinary weather is untouched.
        double deepFreeze = Math.max(0, Math.min(1, (-10 - ambientC) / 25.0));
        usableMah = Math.max(50, capacityMah * (1 - 0.35 * chill - 0.45 * deepFreeze));
        double soc = Math.max(0, 1 - mah / usableMah);

        // The pack heats itself, and a warm pack is a better pack.
        //
        // Every amp through the internal resistance becomes heat inside the pack - forty amps
        // through fifteen milliohms is twenty-odd watts in a lump the size of a sandwich - and
        // packs come down from a hard flight warm to the hand. It matters because resistance
        // falls as they warm: the first punch of a winter flight is the feeblest one, and the
        // quad comes alive after half a minute. Pilots warm their packs in a coat pocket for
        // exactly this, and now so can the drone.
        //
        // Capacity is left on the air temperature on purpose. A warming pack really does get
        // some of its charge back, but a fuel gauge that climbs while you fly is read as broken
        // even when it is honest.
        // A pack left out starts at the temperature of the air around it. Which air, though, is
        // not known until the weather says - and it says after the quad is built, so this waits
        // rather than assuming a room.
        if (!Double.isFinite(packC)) packC = ambientC;
        packC += (amps * amps * resistance / 310.0 - (packC - ambientC) * 0.004 + fireC * 0.02) * dt;
        double packChill = Math.max(0, Math.min(1, (20 - packC) / 30.0));
        // The same second regime for the resistance: a frozen pack does not sag, it refuses.
        double packFreeze = Math.max(0, Math.min(1, (-10 - packC) / 25.0));

        // A lithium pack holds its voltage for most of the flight and then lets go: 4.2 a cell
        // charged, still 3.8 at half, 3.5 at a fifth, and the last of it falls away quickly.
        // A straight line from 4.2 to 3.3 has none of that shape, and the shape is the whole
        // reason pilots land on a timer and not on a percentage.
        double open = cells * restingCell(soc);

        // And a spent pack fights back: its internal resistance climbs as the chemistry gives
        // out, so the same current pulls the voltage down two or three times as far as it did
        // when the pack was fresh. This is what makes the end of a flight unmistakable - it
        // hovers, and then dies the moment you ask for anything.
        // The climb in resistance is flat for most of the flight and then very steep: a pack
        // at half charge should fly as well as a full one, and a pack at nought should not fly
        // at all. A gentle square did neither - it made the middle of every flight feel tired
        // and still let an empty pack climb at full throttle.
        //
        // The fourth power did not deliver what that paragraph promises either, and the black
        // box is what said so: at a third of the pack and only forty amps the recording showed
        // two and a half volts a cell, the speed controllers cut, and the drone sank at eighty
        // per cent throttle. A real 4S at a third charge holds three and a third under that
        // current. The fourth power is already two and a half times the resistance there -
        // most of a flight spent on a pack behaving like a worn one. The eighth is flat where
        // a pack is flat and falls off a cliff where a pack falls off a cliff: a tenth left
        // and it is seven times stiffer, which hovers and dies the moment you ask.
        //
        // How good the pack is belongs to the pack, not to this curve: that is `resistance`,
        // above, which crafting will set from what the pack was built out of. A cheap or worn
        // cell is a higher number there, and it sags in the middle of the flight because it
        // really is worse - not because every pack in the game is.
        double gone = 1 - soc;
        double g4 = gone * gone * gone * gone;
        double tiredPack = 1 + 14 * g4 * g4;
        double rNow = resistance * tiredPack * (1 + 2 * packChill + 6 * packFreeze);
        restVolts = open;
        // No floor worth the name: a spent pack pulled hard really does collapse towards
        // nothing, and the speed controllers cut out when it does. Holding it up at two volts a
        // cell left the drone climbing at full throttle on an empty pack.
        //
        // The sag comes in two parts, and the second one is why the number on the screen moves
        // the way it does. Resistance is instant: the voltage drops the moment the throttle
        // does and returns the moment it is let go. But a pack also runs out of ions at the
        // surface of its plates faster than they can be replaced, and that part takes a second
        // or two to build and a second or two to let go. It is what a pilot sees as the pack
        // "coming back" after a punch - and with only the instant part, the reading snapped
        // back the same frame, which never looks like a battery.
        double rSlow = resistance * 0.6 * tiredPack;

        // How much of what was asked for the pack can actually deliver.
        //
        // A motor is not a current source. At a given throttle it draws what the voltage in
        // front of it allows, so as the pack sags the current falls with it, and the two
        // settle together somewhere below what the stick asked for. Taking the asked-for
        // current regardless is what let a flight recording show five and a half volts across
        // four cells - a number no lithium pack has ever reached and lived, and a sure sign
        // the model was solving only half of the problem.
        //
        // Solved rather than guessed. Writing down what the two sentences above mean -
        // I = Iw (Vopen - I R - S) / Vfull - and rearranging gives the answer in one line.
        // The obvious loop does not converge here: on a tired pack it swings between almost
        // nothing and almost everything and whichever pass ends last is the answer you keep.
        double full = cells * 4.2;
        amps = wantedAmps * Math.max(0, open - slowSag) / (full + wantedAmps * rNow);
        mah -= (wantedAmps - amps) * greedy * drain * 1000.0 * dt / 3600.0;  // only what was drawn

        slowSag += (amps * rSlow - slowSag) * Math.min(1, dt / 1.4);
        volts = Math.max(0.5, open - amps * rNow - slowSag);
    }

    private double track(double now, double want, double dt, double lag, double maxAcc) {
        double next = now + (want - now) * Math.min(1, dt / Math.max(1e-4, lag));
        double cap = maxAcc * dt;
        if (next - now > cap) next = now + cap;
        if (now - next > cap) next = now - cap;
        return next;
    }

    private static double clampStick(double s) { return s < -1 ? -1 : (s > 1 ? 1 : s); }

    /**
     * Stick to turn rate on an axis (0 roll, 1 pitch, 2 yaw), in radians per second, on the
     * curve of the profile in use - the same curve the flight controller in a real quad applies,
     * so a rate profile copied off one lands in the same place.
     * ponytail: no PID loop under it - track() below is a first order lag with an acceleration
     * ceiling, which flies like a tuned quad. Swap in a real PID if anyone wants to tune one.
     */
    public double rateFor(int axis, double stick) {
        return Math.toRadians(rates.dps(axis, stick));
    }

    private void normalise() {
        double n = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        if (n < 1e-9) { q = new double[]{1, 0, 0, 0}; return; }
        q[0] /= n; q[1] /= n; q[2] /= n; q[3] /= n;
    }

    /**
     * Column i of the body to world rotation: 0 = forward, 1 = LEFT, 2 = up.
     *
     * Left, not right. The world frame here is east, north, up, which is right handed, and in a
     * right handed frame whose x is forward and z is up, the remaining axis points to the left -
     * face east with up overhead and your left hand points north, which is +y. Reading column 1
     * as "right" is what made the drone bank one way in the picture and fly the other way: the
     * camera said right side down and the thrust leaned left. Use bodyRight() when you mean
     * right.
     */
    public double[] bodyAxis(int i) { return axisOf(q, i); }

    /** The body's right: the opposite of column 1. */
    /** Where the camera really looks, in the flight model's axes (east, north, up). */
    public double[] camForward() { return axisOf(camQuat(), 0); }

    /** Which way is up for the camera, same axes. */
    public double[] camUp() { return axisOf(camQuat(), 2); }

    /** The camera's right, same axes. */
    public double[] camRight() {
        double[] left = axisOf(camQuat(), 1);
        return new double[]{ -left[0], -left[1], -left[2] };
    }

    /**
     * Where a direction lands on the screen: degrees clockwise from straight up, 0 = dead ahead.
     *
     * Not a bearing. A bearing is flat, and the picture is not: banked into a turn, or fifty
     * metres above something almost underneath, a flat bearing and the screen disagree by a lot.
     * This projects the direction onto the screen with the camera's own right and up, so ahead
     * is up, behind is down, and below is down.
     *
     * NaN within about three degrees of dead ahead, where there is no direction left to read -
     * and the caller should leave the arrow where it was. Dead behind is just as degenerate and
     * is not the same answer: there the arrow points down, which is where it has been heading.
     */
    public double screenBearing(double east, double north, double up) {
        double[] u = camUp(), rt = camRight();
        double len = Math.sqrt(east * east + north * north + up * up);
        double side = east * rt[0] + north * rt[1] + up * rt[2];
        double over = east * u[0] + north * u[1] + up * u[2];
        if (Math.hypot(side, over) <= 0.05 * Math.max(1, len)) {
            double[] f = camForward();
            return east * f[0] + north * f[1] + up * f[2] >= 0 ? Double.NaN : 180;
        }
        return Math.toDegrees(Math.atan2(side, over));
    }

    /**
     * Where a point lies from where the camera looks, flat: degrees clockwise, 0 = the camera
     * faces it, 90 = it is to the right, 180 = behind. Height and roll do not count.
     *
     * The arrow home used the screen projection above, and in the air that answered a different
     * question: the pilot ahead and below sat under the picture, so facing them read "down",
     * and dead ahead read nothing at all. The pilot asked for the other thing - up when the
     * camera looks at them - which is the heading home, the one every goggle OSD draws.
     *
     * Looking straight down there is no heading, so the top of the picture stands in for it.
     * NaN right overhead, where no direction means anything; the caller keeps the last one.
     */
    public double headingBearing(double east, double north) {
        if (Math.hypot(east, north) < 1) return Double.NaN;
        double[] f = camForward();
        if (Math.hypot(f[0], f[1]) < 0.1) f = camUp();
        double ahead = east * f[0] + north * f[1];
        double side = east * f[1] - north * f[0];      // forward turned a quarter clockwise
        return Math.toDegrees(Math.atan2(side, ahead));
    }

    public double[] bodyRight() {
        double[] left = axisOf(q, 1);
        return new double[]{ -left[0], -left[1], -left[2] };
    }

    static double[] axisOf(double[] q, int i) {
        double w = q[0], x = q[1], y = q[2], z = q[3];
        switch (i) {
            case 0: return new double[]{1 - 2 * (y * y + z * z), 2 * (x * y + w * z), 2 * (x * z - w * y)};
            case 1: return new double[]{2 * (x * y - w * z), 1 - 2 * (x * x + z * z), 2 * (y * z + w * x)};
            default: return new double[]{2 * (x * z + w * y), 2 * (y * z - w * x), 1 - 2 * (x * x + y * y)};
        }
    }

    /** {roll, pitch, yaw} in radians, maths frame (yaw counter-clockwise from east). */
    public double[] euler() {
        double[] f = bodyAxis(0), rt = bodyRight(), up = bodyAxis(2);
        double pitch = Math.asin(Math.max(-1, Math.min(1, f[2])));
        double yaw = Math.atan2(f[1], f[0]);
        double roll = Math.atan2(-rt[2], up[2]);        // right side below the horizon is positive
        return new double[]{roll, pitch, yaw};
    }

    // ---- the camera pose, and how a loop gets through the one hole in it.
    //
    // Viewpoint takes yaw / pitch / roll and refuses |pitch| > 89, so pointing the nose dead
    // straight up or down cannot be expressed. Everything else can, inverted included: upside
    // down level flight is simply roll 180, and roll is not limited. Going over the top, the
    // atan2 readings flip by 180 in both yaw and roll on their own, which at pitch 89 is a
    // different orientation by all of 2 degrees - so a loop looks continuous. The only care
    // needed is inside that last degree, where yaw and roll stop being separable: there the
    // last good pair is held for the frame or two the nose spends there (2.5 ms at 800 deg/s).
    private double lastYaw, lastRoll, lastPitch;
    private double trueYaw;             // the heading as it really is, before the rate limit
    /**
     * How far the shown view may lag the real one, in degrees, while it catches up.
     *
     * Measured against the alternative: at 2 degrees the view was two degrees out at the pole;
     * at 0.8 it is 0.91 and the picture moves no less smoothly - the frame to frame step is
     * actually a hair smaller. Below 0.8 nothing improves, because what is left is not the lag
     * at all but Viewpoint's own limit: it will not take a pitch past 89, so looking straight
     * down is always about a degree short. That last degree cannot be bought back from here.
     */
    public double viewBudget = 0.8;
    /** How fast the shown heading catches up once it has been held back, deg/s. */
    public double yawCatchup = 240;

    /**
     * How far the camera looks up from the airframe, degrees - the same tilt you set on a real
     * quad by leaning the camera back. It is what lets you fly fast and still see ahead: the
     * quad holds its nose down, the picture stays level. 0 is a camera bolted straight forward.
     */
    public double camAngle = 0;

    /** The camera's orientation: the airframe turned up about its own right axis by camAngle. */
    private double[] camQuat() {
        if (camAngle == 0) return q;
        double h = Math.toRadians(-camAngle) * 0.5;      // about +y, which is nose down
        double cw = Math.cos(h), cy = Math.sin(h);
        return new double[]{
            q[0] * cw - q[2] * cy,
            q[1] * cw - q[3] * cy,
            q[0] * cy + q[2] * cw,
            q[1] * cy + q[3] * cw
        };
    }

    /**
     * Recompute the camera angles together; step() calls it, so the getters stay cheap.
     *
     * One path, no special case for looking straight down. The heading comes from where the
     * camera actually points, which stays well defined right up to the pole, and the pitch is
     * clamped to the 89 degrees Viewpoint accepts - so the view is never more than a degree off
     * the truth, and never stops following the drone.
     *
     * The roll is then whatever is left: the angle between the camera's real up and the level up
     * of that heading and pitch. Solving it against the clamped pitch rather than reading it off
     * the body is what keeps the picture right when the pitch has been clamped, and it means a
     * dive through vertical comes out the far side without the image flipping or spinning.
     */
    public void updatePose() { updatePose(0); }

    public void updatePose(double dt) {
        double[] cq = camQuat();
        double[] f = axisOf(cq, 0), u = axisOf(cq, 2);

        // The heading as it really is. Dead on the pole the horizontal part vanishes and every
        // heading describes the same view, so the last one stands; a hair off it, it is usable.
        double flat = Math.hypot(f[0], f[1]);
        if (flat > 1e-9) trueYaw = near(trueYaw, Math.toDegrees(Math.atan2(-f[1], f[0])));
        lastPitch = Math.max(-89, Math.min(89, Math.toDegrees(Math.asin(clamp1(f[2])))));

        // Looking almost straight down, the heading swings wildly for a view that barely moves -
        // a hundred degrees in a frame is normal there - and the roll below takes it straight
        // back out, so the orientation is right either way. The game draws sprites, though, and
        // it turns the whole picture to do it, which is the lurch the pilot sees going over
        // vertical. So the shown heading is allowed to lag the real one, by as much as is worth
        // less than viewBudget degrees of view at this pitch, and it walks back at yawCatchup -
        // which spreads the turn over a few tenths of a second instead of one frame.
        double behind = trueYaw - lastYaw;
        double lag = Math.abs(behind);
        if (dt <= 0) {
            lastYaw = trueYaw;
        } else if (lag > 1e-9) {
            double tilt = Math.max(0.0175, Math.cos(Math.toRadians(lastPitch)));
            double allowed = Math.min(150, viewBudget / tilt);
            double move = Math.max(lag - allowed, Math.min(lag, yawCatchup * dt));
            lastYaw += Math.signum(behind) * Math.min(lag, move);
        }

        // The level right and level up of that heading and pitch, in the flight model's axes
        // (yaw turns towards the game's +y, which is -y here).
        double y = Math.toRadians(lastYaw), p = Math.toRadians(lastPitch);
        double sy = Math.sin(y), cy = Math.cos(y), sp = Math.sin(p), cp = Math.cos(p);
        double rx = -sy, ry = -cy;                                  // right, flat
        double ax = -cy * sp, ay = sy * sp, az = cp;                // up, level with that pitch

        // Whatever turn is left over is the roll, which has no limit - so holding the heading
        // back above does not lose any of the drone's rotation, it just moves it to the axis the
        // game can actually show.
        double side = u[0] * rx + u[1] * ry;
        double over = u[0] * ax + u[1] * ay + u[2] * az;
        lastRoll = near(lastRoll, Math.toDegrees(Math.atan2(side, over)));
    }

    private static double clamp1(double v) { return v < -1 ? -1 : v > 1 ? 1 : v; }

    /**
     * The same angle, written as the number closest to the one before it.
     *
     * An angle read back from a rotation comes out between -180 and 180, so a quad rolling
     * through inverted hands the camera +179 and then -179: the same place, a 358 degree jump on
     * paper. Viewpoint eases the camera between the poses it is given, so it dutifully swings
     * the long way round - which is why a roll or a flip looked like the drone was fighting
     * itself at the far side. Letting the number run on past 180 keeps the motion what it is.
     */
    private static double near(double previous, double angle) {
        double d = angle - previous;
        d -= 360 * Math.floor(d / 360 + 0.5);
        return previous + d;
    }

    /**
     * The angles as Viewpoint gets them, each folded back into -180..180.
     *
     * The numbers are kept running on inside updatePose so that the turn is continuous there,
     * but Viewpoint takes them straight into cos and sin without easing between frames (its
     * capture() copies the claim as it stands), so a value of 900 degrees buys nothing and only
     * risks whatever else reads it. Folding is exact: the same angle, written small.
     */
    /**
     * The roll the picture actually has, which is not the roll handed to Viewpoint.
     *
     * vpRoll() is bent on purpose, because Viewpoint bends it back - see there. Anything that
     * has to line up with what the pilot sees, the artificial horizon above all, needs the
     * real angle: at a steep pitch the two are tens of degrees apart, and a horizon line that
     * disagrees with the horizon is worse than no horizon line.
     */
    public double shownRoll() { return fold(lastRoll); }

    public double vpYaw() { return fold(lastYaw); }
    public double vpPitch() { return lastPitch; }

    /**
     * The roll, bent so that Viewpoint draws the roll we meant.
     *
     * Viewpoint builds the camera's up vector as its level right times the sine of the roll plus
     * the *world* up times the cosine. That is exact looking at the horizon and wrong looking
     * down: the part it takes from the world up only counts for cos(pitch) of itself once it is
     * squared up against the view, so the roll it actually draws is atan(tan(roll)/cos(pitch)).
     * Near vertical that multiplies by fifty and more - a roll of one degree is drawn as forty
     * five, and crossing zero flips the picture right over, which is the lurch a pilot sees
     * going over the top of a flip. Inverting it here costs nothing at the horizon, where
     * cos(pitch) is one, and hands back a picture that follows the drone all the way down.
     */
    public double vpRoll() {
        double r = Math.toRadians(mirrorRoll ? -lastRoll : lastRoll);
        double cp = Math.cos(Math.toRadians(lastPitch));
        return fold(Math.toDegrees(Math.atan2(Math.sin(r) * cp, Math.cos(r))));
    }

    private static double fold(double degrees) {
        return degrees - 360 * Math.floor(degrees / 360 + 0.5);
    }

    public double speed() { return Math.sqrt(vel[0] * vel[0] + vel[1] * vel[1] + vel[2] * vel[2]); }
    public double groundSpeed() { return Math.sqrt(vel[0] * vel[0] + vel[1] * vel[1]); }
    /**
     * What is left, against what the pack can give *today* rather than what is printed on it:
     * in the cold that is a good deal less, and a gauge that ignored the weather would promise
     * charge the pack cannot hand over.
     */
    /** The hottest winding right now, Celsius: what a temperature warning should watch. */
    public double hottestMotor() {
        double hot = motorC[0];
        for (double c : motorC) if (c > hot) hot = c;
        return hot;
    }

    /** Revs of one motor as a share of full, which is what an OSD shows. */
    public double motorShare(int i) { return i >= 0 && i < 4 ? motor[i] : 0; }

    public double soc() { return Math.max(0, 1 - mah / Math.max(1, usableMah)); }
}
