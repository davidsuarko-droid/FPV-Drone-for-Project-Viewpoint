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
    /** Set to a time, and then it rings, on the drone or off it. */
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
        new Kind("NOISE MAKER", 1.5, 0, IMPACT, false),
        new Kind("ALARM CLOCK", 1.0, 30, ALARM, false),
        new Kind("SIREN", 1.8, 30, ALARM, false),          // a digital watch on a Speaker
    };

    /**
     * Kilograms for a unit of the game's weight.
     *
     * The game's 1.5 is not a kilogram and a half: a pipe bomb would be two and a bit times the
     * drone that carries it, and a five inch quad would not leave the ground. Three tenths makes
     * it 450 g, which it lifts and feels.
     */
    static final double KG = 0.3;

    /** How long an alarm rings before the clock gives up. */
    static final double RINGS = 60;

    int kind;
    double fuse = -1;               // seconds left, or -1: not lit, not set
    double ringing;                 // seconds of ringing left
    private double said;            // until the next ring that is heard

    static Kind of(int kind) { return KINDS[kind > 0 && kind < KINDS.length ? kind : 0]; }

    Kind what() { return of(kind); }
    double kg() { return what().weight * KG; }
    boolean lit() { return fuse >= 0 && what().how != ALARM; }

    void hang(int k) {
        kind = k > 0 && k < KINDS.length ? k : 1;
        fuse = -1;
        ringing = 0;
        // An alarm is set before it is hung: there is nobody up there to turn the key.
        if (what().how == ALARM) fuse = what().fuse;
    }

    void clear() { kind = 0; fuse = -1; ringing = 0; }

    /** Its safety off, or a match to it. An alarm that was to wait for its time does not. */
    void live() {
        if (what().how == ALARM && fuse > 0) fuse = 0.01;
        if (fuse < 0 && what().how != IMPACT) fuse = what().fuse;
    }

    /** It has changed hands: off the drone and into the air. */
    void take(Payload from) {
        kind = from.kind;
        fuse = from.fuse;
        ringing = from.ringing;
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
            ringing = RINGS;
            said = 1;
            return RING;
        }
        return GOES_OFF;
    }
}
