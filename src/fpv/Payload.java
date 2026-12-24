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
 * What can be hung under the drone: nine things the game already has. What each of them is in the
 * world - the item, the sound, the fire - is in FPV_Boom.lua under the same number.
 *
 * One charge, wherever it is: on the drone, falling, or lying where it fell. It has a clock of its
 * own, which the fall does not stop.
 */
final class Payload {
    /** Set off by a hard enough knock, once its safety is off. */
    static final int IMPACT = 0;
    /** Lit. It cannot be put out, it goes off by itself, and a knock sets it off too. */
    static final int LIT = 1;
    /** Lit, and only the clock sets it off: it goes off where it has got to. */
    static final int CLOCK = 2;
    /** Switched on it rings in a moment, on the drone or off it, and can be switched off. */
    static final int ALARM = 3;

    /**
     * @param weight   the game's own, for the item and whatever is taped to it
     * @param fuse     seconds, for those that have a clock
     * @param wrecks   the drone does not survive it going off aboard
     */
    record Kind(String name, double weight, double fuse, int how, boolean wrecks) { }

    static final Kind[] KINDS = {
        new Kind("", 0, 0, IMPACT, false),
        new Kind("PIPE BOMB", 1.5, 0, IMPACT, true),
        new Kind("AEROSOL BOMB", 1.5, 0, IMPACT, true),
        new Kind("FLAME TRAP", 1.5, 0, IMPACT, true),
        new Kind("MOLOTOV", 1.5, 15, LIT, true),
        new Kind("FIRECRACKER", 0.1, 5, CLOCK, false),
        new Kind("SMOKE BOMB", 1.5, 0, IMPACT, false),
        new Kind("NOISE MAKER", 1.5, 5, ALARM, false),
        new Kind("ALARM CLOCK", 1.0, 5, ALARM, false),
        new Kind("SIREN", 1.8, 5, ALARM, false),          // a digital watch on a Speaker
    };

    /**
     * Kilograms for a unit of the game's weight.
     *
     * The game's 1.5 is not a kilogram and a half: a pipe bomb would be two and a bit times the
     * drone that carries it, and a five inch quad would not leave the ground. Three tenths makes
     * it 450 g, which it lifts and feels.
     */
    static final double KG = 0.3;

    /**
     * How long an alarm rings in all before its battery is flat (DVD 27.11.2026: "it does not ring
     * forever, for some time, and then it sort of runs flat"). Switched off it keeps what is left;
     * switched on again it rings on that, and once it is gone the switch does nothing.
     */
    static final double RINGS = 60;

    int kind;
    double fuse = -1;               // seconds left, or -1: not lit, not set
    double ringing;                 // seconds of ringing left this time it was switched on
    double battery = RINGS;         // seconds of ringing left in it at all
    private double said;            // until the next ring that is heard

    static Kind of(int kind) { return KINDS[kind > 0 && kind < KINDS.length ? kind : 0]; }

    Kind what() { return of(kind); }
    double kg() { return what().weight * KG; }
    boolean lit() { return fuse >= 0 && what().how != ALARM; }

    void hang(int k) {
        kind = k > 0 && k < KINDS.length ? k : 1;
        fuse = -1;
        ringing = 0;
        battery = RINGS;
    }

    void clear() { kind = 0; fuse = -1; ringing = 0; battery = RINGS; }

    /** An alarm whose battery is gone: it will not ring again. */
    boolean flat() { return what().how == ALARM && battery <= 0; }

    /** Its safety off, a match to it, or an alarm switched on. */
    void live() {
        if (fuse < 0 && ringing <= 0 && what().how != IMPACT && !flat()) fuse = what().fuse;
    }

    /** Back on its safety. An alarm is switched off, to be switched on again. */
    void safe() {
        if (what().how != ALARM) return;
        fuse = -1;
        ringing = 0;
    }

    /** It has changed hands: off the drone and into the air. */
    void take(Payload from) {
        kind = from.kind;
        fuse = from.fuse;
        ringing = from.ringing;
        battery = from.battery;
        from.clear();
    }

    /** Whether a knock sets it off. */
    boolean knocked() { return kind != 0 && (what().how == IMPACT || lit() && what().how == LIT); }

    static final int NOTHING = 0, GOES_OFF = 1, RING = 2;

    /** A step of its clock, and what came of it. */
    int step(double dt) {
        if (kind == 0) return NOTHING;
        if (ringing > 0) {
            ringing -= dt;
            battery = Math.max(0, battery - dt);
            if (battery <= 0) ringing = 0;
            said -= dt;
            if (said > 0) return NOTHING;
            said = 1;
            return RING;
        }
        if (fuse < 0) return NOTHING;
        fuse -= dt;
        if (fuse > 0) return NOTHING;
        fuse = -1;
        if (what().how == ALARM) {
            if (flat()) return NOTHING;
            ringing = battery;
            said = 1;
            return RING;
        }
        return GOES_OFF;
    }
}
