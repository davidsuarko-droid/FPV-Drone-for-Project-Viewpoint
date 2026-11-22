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
           .setting("mass").setting("twr").setting("drag").setting("fov").setting("camAngle")
           .setting("physicalCamera").setting("film").setting("frame43")
           .section("Rates")
           .setting("rateRoll").setting("ratePitch").setting("rateYaw")
           .setting("centreSens").setting("expo").setting("deadband").setting("maxLean").setting("mirrorRoll")
           .setting("modeSwitchCamera").setting("allow3D")
           .section("Pack and link")
           .setting("cells").setting("capacity").setting("packR").setting("maxAmps")
           .setting("range")
           .setting("hitRadius").setting("noCrash").setting("windScale")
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
           .setting("chArm").setting("chMode")
           .setting("armButton").setting("modeButton")
           .setting("chToggle").setting("toggleButton")
           .section("Invert stick directions")
           .setting("invRoll").setting("invPitch").setting("invThrottle").setting("invYaw");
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
