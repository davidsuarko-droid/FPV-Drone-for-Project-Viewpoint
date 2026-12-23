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

import java.util.ArrayList;
import java.util.List;

/**
 * What a transmitter has besides its sticks, learnt by watching the pilot flick all of it.
 *
 * Not by the model's name: radios of one name send different things, and what a pilot's own sends
 * is set up in the radio. Switches start off; a latch is held a second in each place, a button is
 * pressed short.
 */
final class Survey {

    static final int STICK = 0, TWO = 1, THREE = 2, PRESS = 3;

    /** Longer away from where it rested than this, and it is something that stays where it is put. */
    static final double HELD = 0.8;
    /** Still this long, and it is a place the switch has rather than one it passed through. */
    private static final double PLACE = 0.1;

    /** A thing on the radio. Channels and buttons count from nought here. */
    record Organ(boolean button, int index, int kind, boolean restHigh, float lo, float hi) { }

    private static final class Track {
        double rest, last, stillSince, awaySince = -1, longest;
        float lo, hi;
        long visited, placed;
        boolean moved;

        Track(double at, double now) {
            rest = last = at;
            lo = hi = (float) at;
            stillSince = now;
            visited = placed = bit(at);
        }

        private static long bit(double v) { return 1L << Math.max(0, Math.min(20, (int) Math.round((v + 1) * 10))); }

        void look(double v, double now) {
            if (Math.abs(v - last) > 0.05) { last = v; stillSince = now; }
            visited |= bit(v);
            if (now - stillSince >= PLACE) placed |= bit(v);
            lo = Math.min(lo, (float) v);
            hi = Math.max(hi, (float) v);
            boolean away = Math.abs(v - rest) > 0.2;
            moved |= Math.abs(v - rest) > 0.4;
            if (!away) awaySince = -1;
            else if (awaySince < 0) awaySince = now;
            else longest = Math.max(longest, now - awaySince);
        }

        /** Places, two beside each other being one that fell across the line between them. */
        private static int places(long bits) {
            int n = 0;
            for (int i = 0; i <= 20; i++) if ((bits >> i & 1) != 0 && (i == 0 || (bits >> (i - 1) & 1) == 0)) n++;
            return n;
        }

        int kind() {
            if (places(visited) > 4 || Long.bitCount(visited) > 6) return STICK;
            // Three places it stood in is three positions, however quickly it went round them: no
            // button has a middle. Flicked round in under a second it was taken for a button and
            // never offered as the Mode (DVD 26.11.2026, ch8 on the RadioMaster).
            if (places(placed) >= 3) return THREE;
            return longest < HELD ? PRESS : TWO;
        }
    }

    private final Track[] channels, buttons;

    Survey(float[] raw, int count, boolean[] pressed, int pressable, double now) {
        channels = new Track[count];
        for (int i = 0; i < count; i++) channels[i] = new Track(raw[i], now);
        buttons = new Track[pressable];
        for (int i = 0; i < pressable; i++) buttons[i] = new Track(pressed[i] ? 1 : -1, now);
    }

    void look(float[] raw, boolean[] pressed, double now) {
        for (int i = 0; i < channels.length; i++) channels[i].look(raw[i], now);
        for (int i = 0; i < buttons.length; i++) buttons[i].look(pressed[i] ? 1 : -1, now);
    }

    /** Everything that has moved and is not a stick or a knob. */
    List<Organ> organs() {
        List<Organ> out = new ArrayList<>();
        for (int b = 0; b < 2; b++) {
            Track[] all = b == 0 ? channels : buttons;
            for (int i = 0; i < all.length; i++) {
                Track t = all[i];
                int kind = t.moved ? t.kind() : STICK;
                if (kind != STICK) out.add(new Organ(b == 1, i, kind, t.rest > (t.lo + t.hi) / 2, t.lo, t.hi));
            }
        }
        return out;
    }

    /**
     * What it made of every channel and button, for the log: a switch the pilot flicked and the
     * wizard did not offer is otherwise a guess afterwards.
     */
    String report() {
        StringBuilder b = new StringBuilder();
        for (int k = 0; k < 2; k++) {
            Track[] all = k == 0 ? channels : buttons;
            for (int i = 0; i < all.length; i++) {
                Track t = all[i];
                b.append(k == 0 ? " ch" : " b").append(i + 1).append('=')
                 .append(!t.moved ? "still" : new String[] { "stick", "two", "three", "press" }[t.kind()])
                 .append(String.format(java.util.Locale.ROOT, "[%.2f..%.2f held %.1fs]", t.lo, t.hi, t.longest));
            }
        }
        return b.toString();
    }

    /** The functions by what they matter, and how well each kind of thing suits: two, three, press. */
    static final int[] FUNCTIONS = { Radio.F_ARM, Radio.F_PAYLOAD, Radio.F_MODE, Radio.F_GOGGLES, Radio.F_DROP };
    private static final int[][] SUITS = {
            { 3, 2, 0 },        // arm: where it stands is whether it is armed
            { 3, 2, 0 },        // a safety has to be seen to be on
            { 1, 3, 0 },        // three modes
            { 1, 1, 3 },        // goggles on, goggles off
            { 2, 1, 3 },
    };

    /** Which thing for which function, by the order of FUNCTIONS; null is none left for it. */
    static Organ[] propose(List<Organ> organs) {
        List<Organ> left = new ArrayList<>(organs);
        Organ[] out = new Organ[FUNCTIONS.length];
        for (int f = 0; f < FUNCTIONS.length; f++) {
            int best = 0;
            for (Organ o : left) {
                int suits = SUITS[f][o.kind - 1];
                if (suits > best) { best = suits; out[f] = o; }
            }
            left.remove(out[f]);
        }
        return out;
    }
}
