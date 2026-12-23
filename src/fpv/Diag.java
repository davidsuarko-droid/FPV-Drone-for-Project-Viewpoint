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

import java.util.Locale;

/**
 * Where the command is, at every step from the device to the model.
 *
 * The whole point: when the pilot says "it does not react", the answer is one of six places -
 * no device, the channel is not the one bound, the calibration turns the travel into nothing,
 * the direction is reversed twice, the command never gets past arming, or the model is being
 * told something else entirely. Each of those looks identical from inside the goggles, and each
 * is one line here.
 *
 * Two shapes, and nothing else:
 *
 * - {@link #snapshot()} is the state right now, high frequency, read per frame by a screen.
 * - {@link #checks()} is the list of things that look wrong, slow, read when someone asks.
 *
 * Both are flat text, because the only way across the Lua seam is a string, and both carry
 * their units in the key name. Nothing here computes physics or touches the world: it reads
 * what Radio and Quad already hold, so it cannot change what it is measuring.
 *
 * ponytail: text, not objects. A screen that wants fields can split on ';' and '=' in four
 * lines of Lua; a parser pair would be two files to keep in step for the same four lines.
 */
public final class Diag {
    private Diag() {}

    /** Format version, so a screen written against this can refuse a line it cannot read. */
    public static final int VERSION = 1;

    /** Which half of the chain is holding the sticks right now. */
    public static String context() {
        Radio r = Drone.radio;
        if (r.binding >= 0) return "binding";
        if (r.calStage != Radio.CAL_OFF) return "calibrating";
        if (!Drone.flying()) return "idle";
        return r.connected() ? "flying-radio" : "flying-keyboard";
    }

    /**
     * The whole chain as one line of `key=value;` pairs.
     *
     * Read it left to right and it is the pipeline: the device, then the raw channel, then the
     * calibrated stick, then what the model was actually told, then what it is doing about it.
     * A step whose value is missing is a step that never ran.
     */
    public static String snapshot() {
        Radio r = Drone.radio;
        Quad q = Drone.quad;
        StringBuilder b = new StringBuilder(640);

        kv(b, "v", String.valueOf(VERSION));
        kv(b, "ctx", context());

        // ---- the device
        kv(b, "dev", r.connected() ? clean(r.name) : "none");
        kv(b, "jid", String.valueOf(r.jid));
        kv(b, "axes", String.valueOf(r.count));
        kv(b, "btns", String.valueOf(r.buttonCount));
        kv(b, "glfw", r.usable ? "1" : "0");
        // Three different clocks, named apart on purpose: how often we ask, how long since the
        // device answered, how long since anything moved. See Radio's own note.
        num(b, "pollHz", r.hz, 1);
        num(b, "sampleAgeMs", r.sampleAgeMs(), 1);
        num(b, "stillMs", r.stillForMs(), 0);
        kv(b, "calStage", String.valueOf(r.calStage));
        kv(b, "wantDev", clean(r.wantDevice));

        // ---- raw channels, as the device sent them
        for (int i = 0; i < r.count; i++) num(b, "raw" + i, r.raw[i], 3);
        StringBuilder bits = new StringBuilder();
        for (int i = 0; i < r.buttonCount; i++) bits.append(r.buttons[i] ? '1' : '0');
        kv(b, "btnBits", bits.toString());

        // ---- the four axes, each one all the way down
        axis(b, "thr", r, r.chThrottle, r.throttle());
        axis(b, "roll", r, r.chRoll, r.axis(r.chRoll));
        axis(b, "pitch", r, r.chPitch, r.axis(r.chPitch));
        axis(b, "yaw", r, r.chYaw, r.axis(r.chYaw));
        num(b, "deadband", r.deadband, 3);

        // ---- the switches: where they are read from and where they stand
        kv(b, "src.arm", source(r.armButton, r.chArm, r.hasArmSource()));
        kv(b, "src.mode", source(r.modeButton, r.chMode, r.hasModeSource()));
        kv(b, "src.toggle", source(r.toggleButton, r.chToggle, r.hasToggleSource()));
        kv(b, "src.tilt", r.chTilt >= 0 ? "ch" + (r.chTilt + 1) : "none");
        kv(b, "src.drop", source(r.dropButton, r.chDrop, r.hasDropSource()));
        kv(b, "src.payload", source(r.payloadButton, r.chPayload, r.hasPayloadSource()));
        kv(b, "modePos", r.hasModeSource() ? String.valueOf(r.modePos()) : "-");
        kv(b, "armOn", r.hasArmSource() ? (r.armOn() ? "1" : "0") : "-");

        // ---- what the model was told, and what it is doing
        kv(b, "flying", Drone.flying() ? "1" : "0");
        kv(b, "armed", q.armed ? "1" : "0");
        kv(b, "mode", q.mode3D ? "3d" : (q.angleMode ? "angle" : "acro"));
        kv(b, "input", Drone.keyboard ? "keyboard" : "radio");
        num(b, "stickRoll", q.stickRoll, 3);
        num(b, "stickPitch", q.stickPitch, 3);
        num(b, "stickYaw", q.stickYaw, 3);
        num(b, "throttle", q.throttle, 3);
        // Commanded is what the rates curve asked for; actual is what the model is holding.
        // Not a measurement of anything outside the model - see the note in the reference.
        num(b, "cmdRollDps", Math.toDegrees(q.rateFor(0, q.stickRoll)), 1);
        num(b, "cmdPitchDps", Math.toDegrees(q.rateFor(1, q.stickPitch)), 1);
        num(b, "cmdYawDps", Math.toDegrees(q.rateFor(2, q.stickYaw)), 1);
        num(b, "actRollDps", Math.toDegrees(q.rate[0]), 1);
        num(b, "actPitchDps", Math.toDegrees(q.rate[1]), 1);
        num(b, "actYawDps", -Math.toDegrees(q.rate[2]), 1);
        // The airframe as the settings have it, so a setting that is quietly wrong can be seen.
        //
        // This cost an evening. The pilot flew a drone whose thrust to weight was four while
        // everything - the physics, the hover point, the climb, every number of it - had been
        // tuned at nine, and it read as "the throttle behaves oddly, I cannot say how".
        // Nothing was broken: the setting said four and the model obeyed. A number that
        // changes how the whole thing flies has to be on a screen somewhere.
        num(b, "twr", q.twr, 2);
        num(b, "massKg", q.mass, 3);
        num(b, "cells", q.cells, 0);
        num(b, "capacity", q.capacityMah, 0);
        num(b, "linkQ", Drone.linkQuality(), 3);
        num(b, "socPct", q.soc() * 100, 1);
        num(b, "flightS", Drone.flightTime(), 1);
        kv(b, "rates", Rates.TYPES[q.rates.type]);       // which of the four curves is flown
        kv(b, "block", clean(Drone.blockReason()));
        kv(b, "status", clean(Drone.statusText()));
        return b.toString();
    }

    /** One axis, raw through to the number the model got. */
    private static void axis(StringBuilder b, String name, Radio r, int ch, double out) {
        kv(b, name + ".ch", ch >= 0 ? String.valueOf(ch + 1) : "none");
        if (ch < 0 || ch >= Radio.CHANNELS) { kv(b, name + ".out", "-"); return; }
        num(b, name + ".raw", r.raw[ch], 3);
        num(b, name + ".min", r.min[ch], 3);
        num(b, name + ".mid", r.mid[ch], 3);
        num(b, name + ".max", r.max[ch], 3);
        // Two layers of direction, shown apart. They are exclusive-or'd, so a stick reversed in
        // the calibration and reversed again on the settings page is not reversed at all - and
        // on one bar that reads as "the reverse button does nothing".
        kv(b, name + ".inv", (r.invert[ch] ? "1" : "0") + (r.flip[ch] ? "1" : "0"));
        num(b, name + ".out", out, 3);
    }

    private static String source(int button, int channel, boolean live) {
        String where = button > 0 ? "btn" + button
                : channel >= 0 ? "ch" + (channel + 1) : "none";
        // A source that exists in the settings but has never been touched is not yet in charge:
        // that is what keeps an unmapped arm channel from holding the drone disarmed for ever.
        return where + (live ? "" : "/unseen");
    }

    /**
     * Everything that looks wrong, one per line: `code|severity|component|evidence|what to do`.
     *
     * Only things that can be told from what we hold. A guess dressed as a diagnosis costs more
     * than silence: it sends the pilot to rewire a radio that was never the problem.
     */
    public static String checks() {
        Radio r = Drone.radio;
        StringBuilder b = new StringBuilder();

        if (!r.usable) {
            add(b, "NO_GLFW", "warn", "device",
                "GLFW did not answer",
                "flying on the keyboard; nothing to do unless a transmitter is expected");
        } else if (!r.connected()) {
            add(b, "NO_DEVICE", "warn", "device",
                "no joystick with four or more axes",
                "plug the radio in and put it in USB Joystick mode");
        } else {
            double age = r.sampleAgeMs();
            if (age > 500) {
                add(b, "STALE_INPUT", "error", "device",
                    String.format(Locale.ROOT, "last answer %.0f ms ago", age),
                    "the device stopped answering: replug it");
            }
            if (!r.wantDevice.isEmpty() && !r.wantDevice.equals(r.name)) {
                add(b, "OTHER_DEVICE", "warn", "device",
                    "calibrated on '" + clean(r.wantDevice) + "', using '" + clean(r.name) + "'",
                    "Windows can show one radio twice with a different axis order: pick the "
                    + "device with the joystick setting, or calibrate this one");
            }
            if (r.count < 4) {
                add(b, "FEW_AXES", "error", "device",
                    r.count + " axes",
                    "four sticks are the minimum: check the radio's USB mode");
            }
            if (r.buttonCount == 0) {
                add(b, "NO_BUTTONS", "info", "device",
                    "no buttons reported",
                    "in EdgeTX Classic mode channels 9 and up arrive as buttons - add mixer "
                    + "outputs above CH8 to get switches");
            }
        }

        if (r.connected()) {
            String[] names = { "throttle", "roll", "pitch", "yaw" };
            int[] chs = { r.chThrottle, r.chRoll, r.chPitch, r.chYaw };
            for (int i = 0; i < chs.length; i++) {
                int ch = chs[i];
                if (ch < 0 || ch >= Radio.CHANNELS) {
                    add(b, "AXIS_UNBOUND", "error", names[i],
                        "no channel", "bind it on the setup screen or run calibrate.ps1");
                    continue;
                }
                if (ch >= r.count) {
                    add(b, "AXIS_OFF_DEVICE", "error", names[i],
                        "channel " + (ch + 1) + " but the device sends " + r.count,
                        "bind it again: the calibration is from a device with more channels");
                    continue;
                }
                double span = r.max[ch] - r.min[ch];
                if (span < 0.2) {
                    add(b, "SPAN_COLLAPSED", "error", names[i],
                        String.format(Locale.ROOT, "channel %d travel %.2f", ch + 1, span),
                        "the calibration never saw this stick move: sweep the ends again");
                }
                if (r.invert[ch] && r.flip[ch]) {
                    add(b, "REVERSED_TWICE", "warn", names[i],
                        "reversed in the calibration and on the settings page",
                        "turn one of the two off: together they cancel out");
                }
                for (int j = i + 1; j < chs.length; j++) {
                    if (ch >= 0 && ch == chs[j]) {
                        add(b, "SAME_CHANNEL", "error", names[i] + "+" + names[j],
                            "both on channel " + (ch + 1),
                            "bind one of them to another channel");
                    }
                }
            }
            // The switches, against each other and against the sticks.
            String[] swNames = { "throttle", "roll", "pitch", "yaw", "arm", "mode", "drone out",
                                 "camera tilt", "drop", "payload" };
            int[] swCh = { r.chThrottle, r.chRoll, r.chPitch, r.chYaw, r.chArm, r.chMode,
                           r.chToggle, r.chTilt, r.chDrop, r.chPayload };
            int[] swBtn = { 0, 0, 0, 0, r.armButton, r.modeButton, r.toggleButton, 0,
                            r.dropButton, r.payloadButton };
            for (int i = 0; i < swCh.length; i++) {
                for (int j = Math.max(i + 1, 4); j < swCh.length; j++) {
                    if (!Radio.sameSource(swBtn[i], swCh[i], swBtn[j], swCh[j])) continue;
                    add(b, "SAME_CHANNEL", "error", swNames[i] + "+" + swNames[j],
                        "both on " + (swBtn[i] > 0 ? "button " + swBtn[i] : "channel " + (swCh[i] + 1)),
                        "bind one of them to another switch");
                }
            }
            // Only worth saying when the quad is not being flown: in flight a stick that is off
            // centre is a pilot holding it there.
            if (!Drone.flying()) {
                String[] stickNames = { "roll", "pitch", "yaw" };
                int[] sticks = { r.chRoll, r.chPitch, r.chYaw };
                for (int i = 0; i < sticks.length; i++) {
                    double v = r.axis(sticks[i]);
                    if (Math.abs(v) > 0.15) {
                        add(b, "STICK_OFF_CENTRE", "warn", stickNames[i],
                            String.format(Locale.ROOT, "reads %.2f at rest", v),
                            "take the centres again with the sticks let go, or trim the radio");
                    }
                }
                double thr = r.throttle();
                if (thr > 0.1) {
                    add(b, "THROTTLE_NOT_IDLE", "warn", "throttle",
                        String.format(Locale.ROOT, "reads %.2f at rest", thr),
                        "if the throttle is down, it is reversed: use the reverse button");
                }
            }
            if (r.deadband > 0.15) {
                add(b, "DEADBAND_BIG", "warn", "calibration",
                    String.format(Locale.ROOT, "%.2f of the travel", r.deadband),
                    "a tenth is already a lot: lower it in the settings");
            }
            if (!r.hasArmSource()) {
                add(b, "NO_ARM_SOURCE", "info", "arming",
                    source(r.armButton, r.chArm, false),
                    "arming is on the throttle held at the bottom, and on the Viewpoint "
                    + "window's Arm button");
            }
            if (!r.hasModeSource()) {
                add(b, "NO_MODE_SOURCE", "info", "mode",
                    source(r.modeButton, r.chMode, false),
                    "the flight mode is on F7 until a switch is bound");
            }
        }

        String block = Drone.blockReason();
        if (Drone.flying() && !block.isEmpty()) {
            add(b, "COMMAND_BLOCKED", "info", "flight", clean(block),
                "this is why the sticks are not reaching the motors");
        }
        return b.toString();
    }

    private static void add(StringBuilder b, String code, String severity, String component,
                            String evidence, String advice) {
        if (b.length() > 0) b.append('\n');
        b.append(code).append('|').append(severity).append('|').append(component)
         .append('|').append(clean(evidence)).append('|').append(clean(advice));
    }

    private static void kv(StringBuilder b, String key, String value) {
        b.append(key).append('=').append(value).append(';');
    }

    private static void num(StringBuilder b, String key, double v, int places) {
        if (!Double.isFinite(v)) { kv(b, key, "nan"); return; }
        kv(b, key, String.format(Locale.ROOT, "%." + places + "f", v));
    }

    /** The separators are ours, so a device name or a status line must not carry them. */
    private static String clean(String s) {
        if (s == null) return "";
        return s.replace(';', ' ').replace('=', ' ').replace('|', ' ')
                .replace('\n', ' ').replace('\r', ' ').trim();
    }
}
