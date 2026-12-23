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

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * The transmitter wizard, run outside the game the way a simulator does it: it asks for one
 * stick at a time, works out which channel that is and which way round it goes, catches the
 * switches, and writes Zomboid/fpv-radio.cfg. The mod reads that file when the game starts.
 *
 * It reads the sticks through the same GLFW the game uses, so the channel numbers it writes are
 * the numbers the mod will see. That is why it runs on the game's own Java with the game's jar
 * on the class path - calibrate.ps1 does that.
 */
public final class Calibrate {
    private static final Radio radio = new Radio();
    private static final float[] rest = new float[Radio.CHANNELS];

    public static void main(String[] args) throws Exception {
        if (!glfwInit()) {
            say("GLFW did not start. Run this through calibrate.ps1 so the game's own Java and");
            say("its libraries are used.");
            return;
        }
        if (args.length > 0) {
            try { radio.forceJid = Integer.parseInt(args[0].trim()); } catch (NumberFormatException ignored) { }
        }

        say("");
        say("=== FPV drone: transmitter setup ===");
        say("Put the radio in USB Joystick mode and leave this window in front.");
        say("");

        for (int i = 0; i < 40 && !radio.connected(); i++) { radio.poll(); sleep(250); }
        if (!radio.connected()) { say("No transmitter found. Is it plugged in and in USB mode?"); return; }
        say("Found: " + radio.name + " - " + radio.count + " channels, " + radio.buttonCount + " buttons");
        say("");

        // ---- 1. what everything reads when it is left alone
        countdown("Hands off the sticks", 3);
        sample(1200);
        System.arraycopy(radio.raw, 0, rest, 0, Radio.CHANNELS);

        // ---- 2. the ends of every channel
        say("");
        say("Now sweep EVERY stick into all four corners, and flip every switch both ways.");
        countdown("Starting", 3);
        for (int i = 0; i < Radio.CHANNELS; i++) { radio.min[i] = rest[i]; radio.max[i] = rest[i]; }
        long until = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < until) {
            radio.poll();
            for (int i = 0; i < radio.count; i++) {
                if (radio.raw[i] < radio.min[i]) radio.min[i] = radio.raw[i];
                if (radio.raw[i] > radio.max[i]) radio.max[i] = radio.raw[i];
            }
            sleep(15);
            if ((until - System.currentTimeMillis()) % 1000 < 20) System.out.print(".");
        }
        say("");
        int used = 0;
        for (int i = 0; i < radio.count; i++) {
            if (radio.max[i] - radio.min[i] < 0.2f) {          // nothing is wired to this one
                radio.min[i] = -1; radio.mid[i] = 0; radio.max[i] = 1;
            } else {
                radio.mid[i] = rest[i];
                used++;
            }
        }
        say("Channels that moved: " + used);

        // ---- 3. which channel is which, and which way round
        say("");
        radio.chThrottle = learnAxis("Throttle: push it all the way UP", true, radio.chThrottle);
        radio.chRoll = learnAxis("Roll: hold the right stick RIGHT", false, radio.chRoll);
        radio.chPitch = learnAxis("Pitch: push the pitch stick AWAY from you (nose down)", false,
                radio.chPitch);
        radio.chYaw = learnAxis("Yaw: hold the yaw stick RIGHT", false, radio.chYaw);

        // The throttle rests at one end, so its centre is meaningless: put it in the middle.
        int thr = radio.chThrottle;
        if (thr >= 0 && thr < Radio.CHANNELS) {
            radio.mid[thr] = (radio.min[thr] + radio.max[thr]) * 0.5f;
        }

        // ---- 4. the switches
        say("");
        learnSwitch("Arm switch: flip it to ARMED", ARM);
        learnSwitch("Flight mode switch: flip it to ACRO (or skip - wait it out)", MODE);
        learnSwitch("Goggles switch: flip the switch that sends the drone up (or skip)", TOGGLE);

        // ---- 5. write it where the mod looks
        Path file = zomboidFolder().resolve("fpv-radio.cfg");
        Files.createDirectories(file.getParent());
        Files.write(file, radio.save().getBytes(java.nio.charset.StandardCharsets.UTF_8));

        say("");
        say("=== done ===");
        say("throttle = channel " + (radio.chThrottle + 1) + reversedNote(radio.chThrottle));
        say("roll     = channel " + (radio.chRoll + 1) + reversedNote(radio.chRoll));
        say("pitch    = channel " + (radio.chPitch + 1) + reversedNote(radio.chPitch));
        say("yaw      = channel " + (radio.chYaw + 1) + reversedNote(radio.chYaw));
        // No key arms the drone: F9 was written here and never bound, which sent pilots looking
        // for a key that does nothing. Arming without a switch is the throttle held at the
        // bottom, or the Arm button in Viewpoint's own settings window.
        say("arm      = " + (radio.armButton > 0 ? "button " + radio.armButton
                : radio.chArm >= 0 ? "channel " + (radio.chArm + 1)
                : "no switch - throttle held down arms it"));
        say("mode     = " + (radio.modeButton > 0 ? "button " + radio.modeButton
                : radio.chMode >= 0 ? "channel " + (radio.chMode + 1) : "keyboard only (F7)"));
        say("goggles  = " + (radio.toggleButton > 0 ? "button " + radio.toggleButton
                : radio.chToggle >= 0 ? "channel " + (radio.chToggle + 1) : "keyboard only (F8)"));
        say("");
        say("Written to " + file);
        say("The game picks it up the next time you start it.");
    }

    private static String reversedNote(int ch) {
        if (ch < 0 || ch >= Radio.CHANNELS) return " - not bound";
        return radio.invert[ch] ? " (reversed)" : "";
    }

    /**
     * Ask for one stick, then take the channel that moved furthest and the way it went.
     *
     * @param current what this function is bound to now, which is what a stick that never moved
     *                keeps. It used to return 0 while saying "leaving this one as it was", so a
     *                skipped step silently bound that function to channel 1 - and channel 1 is
     *                usually roll, which is how yaw ended up rolling the quad.
     */
    private static int learnAxis(String prompt, boolean holdAtEnd, int current) {
        say(prompt);
        countdown("  reading in", 2);
        int best = -1;
        double bestDelta = 0;
        long until = System.currentTimeMillis() + 2500;
        while (System.currentTimeMillis() < until) {
            radio.poll();
            for (int i = 0; i < radio.count; i++) {
                double d = radio.raw[i] - rest[i];
                if (Math.abs(d) > Math.abs(bestDelta) + 1e-6) { bestDelta = d; best = i; }
            }
            sleep(15);
        }
        if (best < 0 || Math.abs(bestDelta) < 0.25) {
            say("  nothing moved - leaving this one as it was"
                    + (current >= 0 ? " (channel " + (current + 1) + ")" : ""));
            return current;
        }
        radio.invert[best] = bestDelta < 0;     // it should read positive in the asked direction
        say("  channel " + (best + 1) + (radio.invert[best] ? " (reversed)" : "")
                + (holdAtEnd ? ", you can let it go" : ""));
        return best;
    }

    private static final int ARM = 0, MODE = 1, TOGGLE = 2;

    /** A switch can arrive as a button or as a channel: catch whichever one changes. */
    private static void learnSwitch(String prompt, int which) {
        say(prompt);
        countdown("  reading in", 2);
        boolean[] before = radio.buttons.clone();
        int button = 0, channel = -1;
        double bestDelta = 0;
        long until = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < until && button == 0) {
            radio.poll();
            for (int i = 0; i < radio.buttonCount; i++) {
                if (radio.buttons[i] && !before[i]) { button = i + 1; break; }
            }
            for (int i = 0; i < radio.count; i++) {
                if (i == radio.chRoll || i == radio.chPitch || i == radio.chYaw || i == radio.chThrottle) continue;
                double d = radio.raw[i] - rest[i];
                if (Math.abs(d) > Math.abs(bestDelta) + 1e-6) { bestDelta = d; channel = i; }
            }
            sleep(15);
        }
        if (button > 0) {
            if (which == ARM) radio.armButton = button;
            else if (which == MODE) radio.modeButton = button;
            else radio.toggleButton = button;
            say("  button " + button);
            return;
        }
        if (channel >= 0 && Math.abs(bestDelta) > 0.25) {
            radio.invert[channel] = bestDelta < 0;       // flipped one way must read high
            if (which == ARM) { radio.chArm = channel; radio.armButton = 0; }
            else if (which == MODE) { radio.chMode = channel; radio.modeButton = 0; }
            else { radio.chToggle = channel; radio.toggleButton = 0; }
            say("  channel " + (channel + 1) + (radio.invert[channel] ? " (reversed)" : ""));
            return;
        }
        if (which == ARM) { radio.chArm = -1; radio.armButton = 0; }
        else if (which == MODE) { radio.chMode = -1; radio.modeButton = 0; }
        else { radio.chToggle = -1; radio.toggleButton = 0; }
        say("  nothing caught - the keyboard keeps this one");
    }

    private static void sample(int ms) {
        long until = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < until) { radio.poll(); sleep(15); }
    }

    private static void countdown(String what, int seconds) {
        for (int s = seconds; s > 0; s--) {
            System.out.print("\r" + what + " ... " + s + "  ");
            sample(1000);
        }
        System.out.print("\r" + what + " ... now      \n");
    }

    private static boolean glfwInit() {
        try {
            Class<?> glfw = Class.forName("org.lwjgl.glfw.GLFW");
            Object ok = glfw.getMethod("glfwInit").invoke(null);
            return Boolean.TRUE.equals(ok);
        } catch (Throwable t) {
            say("GLFW: " + t);
            return false;
        }
    }

    /** Where the game keeps its settings, which is where the mod reads the calibration from. */
    private static Path zomboidFolder() {
        String env = System.getenv("ZOMBOID_FOLDER");
        if (env != null && !env.isEmpty()) return Paths.get(env);
        return Paths.get(System.getProperty("user.home"), "Zomboid");
    }

    private static void say(String s) { System.out.println(s); }

    private static void sleep(int ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private Calibrate() {}
}
