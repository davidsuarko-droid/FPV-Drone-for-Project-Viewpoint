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

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Other players' drones in the air, as word of them comes over the wire (DVD 07.12.2026).
 *
 * Each is flown on its own pilot's machine; here there is only what it last said: where it is, how
 * it leans, how fast its propellers go, and what it looks like. Word comes ten times a second
 * from near, twice from far (FPV_Net_Server.lua), so it is drawn one gap behind: from the place
 * before the last towards the last, arriving as the next word does. Late word stops it where it
 * was, and none for a while takes it away - flown out of range, or its pilot gone.
 */
final class Others {

    /** No word for this long and it is not there any more. */
    static final double FORGET = 3;

    /** Where and how, at a moment: x, y in squares, level in storeys, the lean (w,x,y,z), the propellers 0..1. */
    record Pose(double x, double y, double level, double[] q, double spin, double at) { }

    /** What it looks like: as Airframe's frame and colours, null for the factory look. */
    record Look(String frame, String prop, String motor, String body, String hung) {
        static final Look PLAIN = new Look("bleatley", null, null, null, null);
    }

    static final class One {
        volatile Pose before, last;
        volatile Look look = Look.PLAIN;
        volatile float light = 1;
        /** The propellers' turn, for the drawing only. */
        final double[] angle = new double[4];
    }

    static final Map<String, One> all = new ConcurrentHashMap<>();

    private Others() {}

    static double now() { return System.nanoTime() / 1e9; }

    /** "w,x,y,z,spin" from the pilot's Main.wire(); null if it is not that. */
    static double[] pose(String s) {
        if (s == null) return null;
        String[] p = s.split(",");
        if (p.length < 5) return null;
        double[] v = new double[5];
        try { for (int i = 0; i < 5; i++) v[i] = Double.parseDouble(p[i]); }
        catch (NumberFormatException e) { return null; }
        for (double d : v) if (!Double.isFinite(d)) return null;
        double n = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2] + v[3] * v[3]);
        if (n < 1e-6) return null;
        for (int i = 0; i < 4; i++) v[i] /= n;
        v[4] = Math.max(0, Math.min(1, v[4]));
        return v;
    }

    /** "frame,prop,motor,body,hung" with empty for none; null if it is not that. */
    static Look look(String s) {
        if (s == null) return null;
        String[] p = s.split(",", -1);
        if (p.length < 5 || p[0].isEmpty()) return null;
        return new Look(p[0], blank(p[1]), blank(p[2]), blank(p[3]), blank(p[4]));
    }

    private static String blank(String s) { return s.isEmpty() ? null : s; }

    /** Word of someone's drone. A look only when it has changed: the server sends it once to each. */
    static void heard(String owner, double x, double y, double level, String pose, String look, double light, double now) {
        double[] p = pose(pose);
        if (owner == null || p == null || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(level)) return;
        One o = all.computeIfAbsent(owner, k -> new One());
        Pose next = new Pose(x, y, level, new double[] { p[0], p[1], p[2], p[3] }, p[4], now);
        Pose last = o.last;
        // Far off and seen anew it would glide in from where it was last seen: start it where it is.
        o.before = last == null || now - last.at > FORGET ? next : last;
        o.last = next;
        Look l = look(look);
        if (l != null) o.look = l;
        if (Double.isFinite(light)) o.light = (float) Math.max(0.02, Math.min(1, light));
    }

    static void gone(String owner) { if (owner != null) all.remove(owner); }

    /** Where to draw it now, or null when it is forgotten (and then it is). */
    static Pose at(String owner, One o, double now) {
        Pose a = o.before, b = o.last;
        if (b == null) return null;
        if (now - b.at > FORGET) { all.remove(owner, o); return null; }
        double gap = Math.max(0.05, Math.min(1, b.at - a.at));
        double t = a == b ? 1 : Math.max(0, Math.min(1, (now - b.at) / gap));
        double[] q = new double[4];
        // The short way round: q and -q lean the same.
        double sign = a.q[0] * b.q[0] + a.q[1] * b.q[1] + a.q[2] * b.q[2] + a.q[3] * b.q[3] < 0 ? -1 : 1;
        double n = 0;
        for (int i = 0; i < 4; i++) { q[i] = a.q[i] * sign * (1 - t) + b.q[i] * t; n += q[i] * q[i]; }
        n = Math.sqrt(n);
        for (int i = 0; i < 4; i++) q[i] /= n;
        return new Pose(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.level + (b.level - a.level) * t,
                q, a.spin + (b.spin - a.spin) * t, now);
    }

    /** This client's own drone for the wire: "w,x,y,z,spin;frame,prop,motor,body,hung". */
    static String wire(double[] q, double spin, String frame, String prop, String motor, String body, String hung) {
        return String.format(Locale.ROOT, "%.3f,%.3f,%.3f,%.3f,%.2f", q[0], q[1], q[2], q[3], spin)
                + ";" + frame + "," + nz(prop) + "," + nz(motor) + "," + nz(body) + "," + nz(hung);
    }

    private static String nz(String s) { return s == null ? "" : s; }
}
