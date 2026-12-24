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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Rates: stick to turn rate, the four ways Betaflight offers, in named profiles the pilot keeps
 * (DVD 05.12.2026: "different kinds, like actual, betaflight", saved, named and picked in F10).
 *
 * Each profile has one type and three numbers per axis, in the units Betaflight Configurator
 * shows them in, so a profile copied off a real quad lands in the same place:
 *   betaflight  RC Rate, Super Rate, RC Expo
 *   actual      Center Sensitivity (deg/s), Max Rate (deg/s), Expo
 *   kiss        RC Rate, Rate, RC Curve
 *   quick       RC Rate (deg/s), Max Rate (deg/s), Expo
 * The curves are Betaflight's own (rc.c, applyXxxRates), written out below.
 *
 * Kept in Zomboid/fpv-rates.cfg, one profile a line. The numbers being edited are a working copy:
 * they fly at once, and reach the file only when the pilot saves them under a name (DVD 05.12.2026:
 * "type the text, then save the profile"; edits "fly at once, into the file only on Save").
 */
public final class Rates {
    public static final String[] TYPES = { "betaflight", "actual", "kiss", "quick" };
    public static final int BETAFLIGHT = 0, ACTUAL = 1, KISS = 2, QUICK = 3;
    /** Betaflight's ceiling on any rate, deg/s. */
    static final double LIMIT = 1998;
    static final int MAX_PROFILES = 8;

    /** Per type and column: step, lowest, highest. */
    private static final double[][][] LIMITS = {
        { { 0.05, 0.01, 2.55 }, { 0.01, 0, 0.99 }, { 0.01, 0, 1 } },     // betaflight
        { { 10, 10, 2000 },     { 10, 10, 2000 },  { 0.01, 0, 1 } },     // actual
        { { 0.05, 0.01, 2.55 }, { 0.01, 0, 0.99 }, { 0.01, 0, 1 } },     // kiss
        { { 10, 10, 1000 },     { 10, 10, 2000 },  { 0.01, 0, 1 } },     // quick
    };

    /**
     * The throttle curve, as Betaflight keeps it in the rate profile: Throttle Mid, Throttle Expo,
     * Throttle Limit (DVD 08.12.2026). Step, lowest, highest; the limit in per cent.
     */
    static final double[][] THR_LIMITS = { { 0.01, 0, 1 }, { 0.01, 0, 1 }, { 1, 25, 100 } };
    static final double[] THR_DEFAULT = { 0.5, 0, 100 };
    /** The row the throttle is on, after roll, pitch and yaw. */
    public static final int THROTTLE = 3;

    /** What a type starts from when picked: roll, pitch, yaw. */
    private static double[][] defaults(int type) {
        switch (type) {
            case BETAFLIGHT: return new double[][] { { 1.0, 0.7, 0 }, { 1.0, 0.7, 0 }, { 1.0, 0.7, 0 } };
            case KISS:       return new double[][] { { 1.0, 0.7, 0 }, { 1.0, 0.7, 0 }, { 1.0, 0.7, 0 } };
            case QUICK:      return new double[][] { { 200, 670, 0 }, { 200, 670, 0 }, { 200, 670, 0 } };
            default:
                // What DVD flies: 180 round the centre, 700 at full stick, expo 0.40, yaw 600.
                return new double[][] { { 180, 700, 0.4 }, { 180, 700, 0.4 }, { 180, 600, 0.4 } };
        }
    }

    public static final class Profile {
        public String name;
        public int type;
        public final double[][] v;
        /** Throttle Mid, Throttle Expo, Throttle Limit (%). */
        public final double[] thr = THR_DEFAULT.clone();

        public Profile(String name, int type, double[][] v) {
            this.name = name;
            this.type = type;
            this.v = v;
        }

        public static Profile standard() { return new Profile("Freestyle", ACTUAL, defaults(ACTUAL)); }

        Profile copy(String newName) {
            double[][] c = new double[3][];
            for (int i = 0; i < 3; i++) c[i] = v[i].clone();
            Profile p = new Profile(newName, type, c);
            System.arraycopy(thr, 0, p.thr, 0, 3);
            return p;
        }

        /**
         * Stick to throttle, 0..1 both: Betaflight 4.5's curve (rc.c, the throttle lookup table; 2025.12 swapped it for Bezier segments) - a
         * line through Mid, bent by Expo flatter around Mid and steeper towards the ends, then
         * scaled down by Limit. Mid 0.5, Expo 0 and Limit 100 give the stick back unchanged.
         */
        public double throttle(double stick) {
            double x = Math.max(0, Math.min(1, stick));
            double mid = thr[0], expo = thr[1];
            double t = x - mid;
            double span = t > 0 ? 1 - mid : mid;
            double out = span <= 1e-9 ? x : mid + t * (1 - expo + expo * t * t / (span * span));
            return Math.max(0, Math.min(1, out)) * thr[2] / 100;
        }

        /** Degrees a second for a stick on an axis (0 roll, 1 pitch, 2 yaw). */
        public double dps(int axis, double stick) {
            double x = Math.max(-1, Math.min(1, stick));
            double ax = Math.abs(x);
            double a = v[axis][0], b = v[axis][1], c = v[axis][2];
            switch (type) {
                case BETAFLIGHT: {
                    double cmd = c > 0 ? x * ax * ax * ax * c + x * (1 - c) : x;
                    double r = a > 2 ? a + 14.54 * (a - 2) : a;
                    double rate = 200 * r * cmd;
                    if (b > 0) rate /= Math.max(0.01, Math.min(1, 1 - ax * b));
                    return rate;
                }
                case KISS: {
                    double use = 1 / Math.max(0.01, Math.min(1, 1 - ax * b));
                    double cmd = (x * x * x * c + x * (1 - c)) * (a / 10);
                    return clamp(2000 * use * cmd, -LIMIT, LIMIT);
                }
                case QUICK: {
                    double rcRate = Math.max(1, a);
                    double max = Math.max(b, rcRate);
                    double sfc = (max / rcRate - 1) / (max / rcRate);
                    double curve = ax * ax * ax * c + ax * (1 - c);
                    double sf = 1 / Math.max(0.01, Math.min(1, 1 - curve * sfc));
                    return clamp(x * rcRate * sf, -LIMIT, LIMIT);
                }
                default: {
                    double x5 = x * x * x * x * x;
                    double expof = ax * (x5 * c + x * (1 - c));
                    return x * a + Math.max(0, b - a) * expof;
                }
            }
        }

        /** Full stick. */
        public double max(int axis) { return Math.abs(dps(axis, 1)); }

        /** The slope round centre stick, deg/s per whole stick: how twitchy it is to fly. */
        public double centre(int axis) {
            double a = v[axis][0], c = v[axis][2];
            switch (type) {
                case BETAFLIGHT: return 200 * (a > 2 ? a + 14.54 * (a - 2) : a) * (1 - c);
                case KISS:       return 200 * a * (1 - c);
                case QUICK:      return Math.max(1, a) * (1 - c);
                default:         return a;
            }
        }

        String line() {
            StringBuilder b = new StringBuilder(clean(name)).append('|').append(TYPES[type]);
            for (double[] axis : v) {
                b.append('|').append(String.format(Locale.ROOT, "%.2f,%.2f,%.2f", axis[0], axis[1], axis[2]));
            }
            return b.append(String.format(Locale.ROOT, "|%.2f,%.2f,%.0f", thr[0], thr[1], thr[2])).toString();
        }

        static Profile parse(String line) {
            String[] p = line.split("\\|");
            // Six fields with the throttle curve; five from before it, which keep the defaults.
            if (p.length != 5 && p.length != 6) return null;
            int type = -1;
            for (int i = 0; i < TYPES.length; i++) if (TYPES[i].equals(p[1].trim())) type = i;
            if (type < 0) return null;
            double[][] v = new double[3][3];
            for (int axis = 0; axis < 3; axis++) {
                String[] n = p[2 + axis].split(",");
                if (n.length != 3) return null;
                for (int col = 0; col < 3; col++) {
                    double d;
                    try { d = Double.parseDouble(n[col].trim()); } catch (NumberFormatException e) { return null; }
                    double[] lim = LIMITS[type][col];
                    if (!Double.isFinite(d)) return null;
                    v[axis][col] = clamp(d, lim[1], lim[2]);
                }
            }
            String name = clean(p[0]);
            Profile out = new Profile(name.isEmpty() ? "?" : name, type, v);
            if (p.length == 6) {
                String[] n = p[5].split(",");
                if (n.length != 3) return null;
                for (int col = 0; col < 3; col++) {
                    double d;
                    try { d = Double.parseDouble(n[col].trim()); } catch (NumberFormatException e) { return null; }
                    if (!Double.isFinite(d)) return null;
                    out.thr[col] = clamp(d, THR_LIMITS[col][1], THR_LIMITS[col][2]);
                }
            }
            return out;
        }
    }

    private static final List<Profile> profiles = new ArrayList<>();
    private static int active;
    /** The numbers being flown and edited; null until asked for, then a copy of the stored one. */
    private static Profile work;
    private static boolean loaded;
    /** Where the file goes; null keeps it in memory (the tests). */
    static Path file = defaultFile();

    private Rates() {}

    private static Path defaultFile() {
        try {
            String home = System.getenv("ZOMBOID_FOLDER");
            return home != null && !home.isEmpty() ? Paths.get(home, "fpv-rates.cfg")
                    : Paths.get(System.getProperty("user.home"), "Zomboid", "fpv-rates.cfg");
        } catch (Throwable t) { return null; }
    }

    static double clamp(double v, double lo, double hi) { return v < lo ? lo : (v > hi ? hi : v); }

    /** Names end up between bars and on one line in the file, and on one line on the screen. */
    static String clean(String s) {
        String t = s == null ? "" : s.replaceAll("[|\\r\\n;]", " ").trim();
        return t.length() > 24 ? t.substring(0, 24).trim() : t;
    }

    // ---- the list

    private static void ensure() {
        if (loaded) return;
        loaded = true;
        String text = null;
        try { if (file != null && Files.exists(file)) text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8); }
        catch (Throwable t) { Main.warn("cannot read the rates (" + t + ")"); }
        if (text != null) load(text);
        if (profiles.isEmpty()) profiles.add(Profile.standard());
        Drone.quad.rates = active();
    }

    /** The file's text into the list. Lines that do not read are skipped, not fatal. */
    static void load(String text) {
        profiles.clear();
        int want = 0;
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.startsWith("active=")) {
                try { want = Integer.parseInt(line.substring(7).trim()); } catch (NumberFormatException ignored) { }
            } else if (line.startsWith("profile=") && profiles.size() < MAX_PROFILES) {
                Profile p = Profile.parse(line.substring(8));
                if (p != null) profiles.add(p);
            }
        }
        active = profiles.isEmpty() ? 0 : (int) clamp(want, 0, profiles.size() - 1);
        work = null;
    }

    static String text() {
        StringBuilder b = new StringBuilder("# FPV Drone rate profiles: name|type|roll|pitch|yaw|throttle mid,expo,limit\n");
        b.append("active=").append(active).append('\n');
        for (Profile p : profiles) b.append("profile=").append(p.line()).append('\n');
        return b.toString();
    }

    /** What the drone flies on: the working copy, saved or not. */
    private static void fly() { Drone.quad.rates = active(); }

    private static void keep() {
        if (file == null) return;
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, text().getBytes(StandardCharsets.UTF_8));
        } catch (Throwable t) { Main.warn("cannot keep the rates (" + t + ")"); }
    }

    /** Only once, and only with no file yet: the rates the settings page used to hold. */
    static void seed(double centre, double roll, double pitch, double yaw, double expo) {
        if (loaded || (file != null && Files.exists(file))) return;
        if (!(centre > 0 && roll > 0 && pitch > 0 && yaw > 0 && expo >= 0 && expo <= 1)) return;
        loaded = true;
        profiles.clear();
        profiles.add(new Profile("Freestyle", ACTUAL, new double[][] {
                { centre, roll, expo }, { centre, pitch, expo }, { centre, yaw, expo } }));
        active = 0;
        work = null;
        fly();
    }

    public static Profile active() {
        ensure();
        if (work == null) work = profiles.get(active).copy(profiles.get(active).name);
        return work;
    }
    public static int activeIndex() { ensure(); return active; }
    public static int count() { ensure(); return profiles.size(); }
    public static String name(int i) { ensure(); return profiles.get((int) clamp(i, 0, profiles.size() - 1)).name; }

    /** Load a stored profile. Edits not saved are dropped: that is what loading another one means. */
    public static void select(int i) {
        ensure();
        active = Math.floorMod(i, profiles.size());
        work = null;
        fly();
        keep();
    }

    /** Edited and not saved yet. */
    public static boolean dirty() { return !active().line().equals(profiles.get(active).line()); }

    private static int find(String n) {
        for (int i = 0; i < profiles.size(); i++) if (profiles.get(i).name.equalsIgnoreCase(n)) return i;
        return -1;
    }

    public static boolean exists(String name) {
        ensure();
        String n = clean(name);
        return !n.isEmpty() && find(n) >= 0;
    }

    /**
     * The numbers being flown, kept under a name: over the profile of that name if there is one
     * (F10 asks first), as a new one if not. False with no name, or with no room for a new one.
     */
    public static boolean save(String name) {
        Profile w = active();
        String n = clean(name);
        if (n.isEmpty()) return false;
        int at = find(n);
        if (at < 0) {
            if (profiles.size() >= MAX_PROFILES) return false;
            profiles.add(null);
            at = profiles.size() - 1;
        }
        w.name = n;
        profiles.set(at, w.copy(n));
        active = at;
        keep();
        return true;
    }

    /** One click of a number: dir +1 or -1. Axis 0..2 roll, pitch, yaw; THROTTLE the curve. */
    public static void step(int axis, int col, int dir) {
        Profile p = active();
        if (axis < 0 || axis > THROTTLE || col < 0 || col > 2) return;
        double now = axis == THROTTLE ? p.thr[col] : p.v[axis][col];
        set(axis, col, now + Math.signum(dir) * limits(p, axis, col)[0]);
    }

    /**
     * A number typed in (DVD 08.12.2026: "you select the number and type"): kept inside the range the
     * configurator allows and rounded to its step, so 0.123 is 0.12 and ten clicks of 0.01 do not
     * come out at 0.0999999. Not a number changes nothing.
     */
    public static void set(int axis, int col, double value) {
        Profile p = active();
        if (axis < 0 || axis > THROTTLE || col < 0 || col > 2 || !Double.isFinite(value)) return;
        double[] lim = limits(p, axis, col);
        double next = clamp(Math.round(value / lim[0]) * lim[0], lim[1], lim[2]);
        if (axis == THROTTLE) p.thr[col] = next; else p.v[axis][col] = next;
        fly();
    }

    private static double[] limits(Profile p, int axis, int col) {
        return axis == THROTTLE ? THR_LIMITS[col] : LIMITS[p.type][col];
    }

    /** A different kind of curve starts from that kind's own defaults, as the configurator does. */
    public static void type(int t) {
        Profile p = active();
        if (t < 0 || t >= TYPES.length || t == p.type) return;
        p.type = t;
        double[][] d = defaults(t);
        for (int i = 0; i < 3; i++) p.v[i] = d[i];
        fly();
    }

    /** The last one cannot go: there is always something to fly on. */
    public static boolean remove() {
        ensure();
        if (profiles.size() <= 1) return false;
        profiles.remove(active);
        active = Math.min(active, profiles.size() - 1);
        work = null;
        fly();
        keep();
        return true;
    }

    /** For tests: forget everything and keep nothing on disk. */
    static void reset(Path to) {
        file = to;
        profiles.clear();
        active = 0;
        work = null;
        loaded = false;
        Drone.quad.rates = Profile.standard();
    }
}
