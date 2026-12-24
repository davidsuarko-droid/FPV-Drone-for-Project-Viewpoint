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

    /** No word for this long past when it was due and it stops where it got to: a lost word or two. */
    static final double COAST = 0.25;

    /**
     * Where and how, at a moment: x, y in squares, level in storeys, the lean (w,x,y,z), the
     * propellers 0..1, and how fast it is going: squares and storeys a second.
     */
    record Pose(double x, double y, double level, double[] q, double spin, double at, double vx, double vy, double vl) { }

    /** What it looks like: as Airframe's frame and colours, null for the factory look. */
    record Look(String frame, String prop, String motor, String body, String hung) {
        static final Look PLAIN = new Look("bleatley", null, null, null, null);
    }

    static final class One {
        volatile Pose before, last;
        /** How long the last word took to come after the one before, seconds. */
        volatile double gap = 0.1;
        volatile Look look = Look.PLAIN;
        volatile float light = 1;
        /** The propellers' turn, for the drawing only. */
        final double[] angle = new double[4];
    }

    static final Map<String, One> all = new ConcurrentHashMap<>();

    private Others() {}

    static double now() { return System.nanoTime() / 1e9; }

    /** "w,x,y,z,spin[,vx,vy,vl]" from the pilot's Main.wire(); null if it is not that. No speed, standing. */
    static double[] pose(String s) {
        if (s == null) return null;
        String[] p = s.split(",");
        if (p.length < 5) return null;
        double[] v = new double[8];
        try { for (int i = 0; i < Math.min(8, p.length); i++) v[i] = Double.parseDouble(p[i]); }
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
        Pose next = new Pose(x, y, level, new double[] { p[0], p[1], p[2], p[3] }, p[4], now, p[5], p[6], p[7]);
        Pose last = o.last;
        if (last == null || now - last.at > FORGET) {
            // Far off and seen anew it would glide in from where it was last seen: start it where it is.
            o.before = next;
            o.gap = 0.1;
        } else {
            // From where it is drawn this instant, going the way it is drawn going - not from the
            // last word. Word early or late then bends the path instead of making the drone jump
            // back or stand and wait (DVD 08.12.2026: "very jerky from the outside").
            o.before = at(owner, o, now);
            o.gap = Math.max(0.05, Math.min(1, now - last.at));
        }
        o.last = next;
        Look l = look(look);
        if (l != null) o.look = l;
        if (Double.isFinite(light)) o.light = (float) Math.max(0.02, Math.min(1, light));
    }

    static void gone(String owner) { if (owner != null) all.remove(owner); }

    /**
     * Where to draw it now, or null when it is forgotten (and then it is). One gap behind: from
     * where it was drawn when the last word came to where that word put it, on a curve that leaves
     * and arrives at the speeds each said; past that, on at the last word's speed for a moment.
     */
    static Pose at(String owner, One o, double now) {
        Pose a = o.before, b = o.last;
        if (b == null || a == null) return null;
        if (now - b.at > FORGET) { all.remove(owner, o); return null; }
        double gap = o.gap, s = (now - b.at) / gap;
        if (s >= 1) {
            double on = Math.min(COAST, (s - 1) * gap);
            boolean coasting = (s - 1) * gap < COAST;
            return new Pose(b.x + b.vx * on, b.y + b.vy * on, b.level + b.vl * on, b.q, b.spin, now,
                    coasting ? b.vx : 0, coasting ? b.vy : 0, coasting ? b.vl : 0);
        }
        double t = Math.max(0, s);
        double[] x = hermite(a.x, a.vx, b.x, b.vx, t, gap), y = hermite(a.y, a.vy, b.y, b.vy, t, gap),
                 l = hermite(a.level, a.vl, b.level, b.vl, t, gap);
        double[] q = new double[4];
        // The short way round: q and -q lean the same.
        double sign = a.q[0] * b.q[0] + a.q[1] * b.q[1] + a.q[2] * b.q[2] + a.q[3] * b.q[3] < 0 ? -1 : 1;
        double n = 0;
        for (int i = 0; i < 4; i++) { q[i] = a.q[i] * sign * (1 - t) + b.q[i] * t; n += q[i] * q[i]; }
        n = Math.sqrt(n);
        for (int i = 0; i < 4; i++) q[i] /= n;
        return new Pose(x[0], y[0], l[0], q, a.spin + (b.spin - a.spin) * t, now, x[1], y[1], l[1]);
    }

    /** From p0 going v0 to p1 going v1 in h seconds, at t of the way: {where, how fast}. */
    static double[] hermite(double p0, double v0, double p1, double v1, double t, double h) {
        double t2 = t * t, t3 = t2 * t;
        double at = (2 * t3 - 3 * t2 + 1) * p0 + (t3 - 2 * t2 + t) * h * v0 + (-2 * t3 + 3 * t2) * p1 + (t3 - t2) * h * v1;
        double d = ((6 * t2 - 6 * t) * p0 + (3 * t2 - 4 * t + 1) * h * v0 + (-6 * t2 + 6 * t) * p1 + (3 * t2 - 2 * t) * h * v1) / h;
        return new double[] { at, d };
    }

    /**
     * This client's own drone for the wire: "w,x,y,z,spin,vx,vy,vl;frame,prop,motor,body,hung",
     * the speed in squares and storeys a second.
     */
    static String wire(double[] q, double spin, double[] v, String frame, String prop, String motor, String body, String hung) {
        return String.format(Locale.ROOT, "%.3f,%.3f,%.3f,%.3f,%.2f,%.2f,%.2f,%.3f", q[0], q[1], q[2], q[3], spin, v[0], v[1], v[2])
                + ";" + frame + "," + nz(prop) + "," + nz(motor) + "," + nz(body) + "," + nz(hung);
    }

    private static String nz(String s) { return s == null ? "" : s; }
}
