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
 */

package fpvaddon;

import viewpoint.api.Addon;
import viewpoint.api.AddonContext;

/**
 * The Viewpoint addon entry. It only hands the context over: the flight code lives in the mod's
 * ZombieBuddy jar (package fpv), which is loaded higher up than this addon, so this side can see
 * it while Lua can still reach it through ZombieBuddy.
 */
public final class Entry implements Addon {
    private final Film film = new Film();

    @Override
    public void enable(AddonContext ctx) {
        fpv.Drone.attach(ctx);
        fpv.Main.attached(true);
        try {
            film.attach(ctx);
        } catch (Throwable t) {
            // No picture filter is a disappointment; no drone is a bug.
            fpv.Main.warn("film pass not registered (" + t + ")");
        }
        try {
            page(ctx);
        } catch (Throwable t) {
            // A settings page that will not build must not keep the drone on the ground.
            fpv.Main.warn("settings page not built (" + t + ")");
        }
    }

    private void page(AddonContext ctx) {
        ctx.settings().page()
           .tab("Flight")
           // The way out that does not go through the game's keyboard: this window is drawn by
           // Viewpoint itself, so it answers even when something else is eating key presses.
           .section("Drone")
           .value("State", fpv.Drone::statusText)
           .button("Land and put the drone away", () -> fpv.Drone.land())
           .button("Arm / disarm", () -> fpv.Drone.toggleArm())
           .section("Airframe")
           .setting("mass").setting("twr").setting("drag").setting("lensFov").setting("fisheye").setting("camAngle")
           .setting("physicalCamera").setting("film").setting("frame43")
           .section("Rates")
           .setting("rateRoll").setting("ratePitch").setting("rateYaw")
           .setting("centreSens").setting("expo").setting("deadband").setting("maxLean").setting("mirrorRoll")
           .setting("modeSwitchCamera")
           // ponytail: 3D is in the code and off the page (DVD 27.11.2026: Angle and Acro first);
           // whoever wants it puts allow3D=true in the settings file, or back on this page.
           .section("Pack and link")
           .setting("cells").setting("capacity").setting("packR").setting("maxAmps")
           .setting("range")
           .setting("hitRadius").setting("noCrash").setting("windScale")
           // Both of these were declared, read, and on no page at all, so neither could be
           // changed from inside the game. wallLoss is how much a wall costs the video link;
           // record writes every flight to Zomboid/fpv-flight.csv and was on by default, which
           // is a file quietly growing for anyone who installs this.
           .setting("wallLoss").setting("record")
           .tab("Transmitter")
           .section("Transmitter")
           .value("Found", () -> fpv.Drone.radio.connected()
                   ? fpv.Drone.radio.name + " (" + fpv.Drone.radio.count + " channels)"
                   : "nothing plugged in - flying on the keyboard")
           .value("Calibration", fpvaddon.Entry::calibrationState)
           .value("Channels now", fpv.Drone::mapText)
           .button("Re-read the calibration file (after running calibrate.ps1)",
                   () -> fpv.Main.info(fpv.Drone.reloadCalibration()))
           .button("Calibrate: centre the sticks, then sweep the ends",
                   () -> fpv.Drone.radio.startCalibration())
           .section("Channels")
           .setting("joystick")
           .setting("chRoll").setting("chPitch").setting("chThrottle").setting("chYaw")
           .setting("chArm").setting("chDrop").setting("dropButton")
           .setting("chPayload").setting("payloadButton").setting("chMode")
           .setting("armButton").setting("modeButton")
           .setting("chToggle").setting("toggleButton")
           .section("Invert stick directions")
           .setting("invRoll").setting("invPitch").setting("invThrottle").setting("invYaw")
           // Diagnostics, not a new screen: the same window, three rows, so that a flight that
           // went wrong can be looked at without a rebuild. The full lines go to the console
           // because they are a hundred characters wide and meant to be pasted into a report.
           .section("Diagnostics")
           .value("Setup", fpvaddon.Entry::firstProblem)
           .value("Reading", () -> fpv.Diag.context() + ", "
                   + String.format(java.util.Locale.ROOT, "%.0f Hz", fpv.Drone.radio.hz))
           .button("Write the input chain to the console",
                   () -> fpv.Main.info("input chain: " + fpv.Diag.snapshot()))
           .button("Check the setup now", () -> {
               String problems = fpv.Diag.checks();
               fpv.Main.info(problems.isEmpty() ? "setup checks: nothing wrong"
                                                : "setup checks:\n" + problems);
           });
    }

    /** The worst thing the checks found, short enough for a settings row. */
    private static String firstProblem() {
        String problems = fpv.Diag.checks();
        if (problems.isEmpty()) return "nothing wrong";
        String[] lines = problems.split("\n");
        String pick = lines[0];
        for (String line : lines) if (line.contains("|error|")) { pick = line; break; }
        String[] p = pick.split("\\|");
        String text = p.length >= 4 ? p[0] + " (" + p[2] + "): " + p[3] : pick;
        return lines.length > 1 ? text + " [+" + (lines.length - 1) + " more]" : text;
    }

    private static String calibrationState() {
        fpv.Radio r = fpv.Drone.radio;
        switch (r.calStage) {
            case fpv.Radio.CAL_CENTRE:
                return "centre every stick, throttle down (" + r.calSecondsLeft() + "s)";
            case fpv.Radio.CAL_ENDS:
                return "now sweep every stick and switch to both ends (" + r.calSecondsLeft() + "s)";
            default:
                return r.connected() ? "saved" : "no transmitter";
        }
    }

    @Override
    public void disable() {
        fpv.Main.attached(false);
        fpv.Drone.detach();
    }
}
