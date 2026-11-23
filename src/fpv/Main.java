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

package fpv;

/**
 * ZombieBuddy entry point and the Lua side of the mod, exposed as the table FPVDroneJ.
 *
 * Everything the game's Lua needs goes through here: the OSD reads telemetry, the keybinds send
 * commands. Each method catches its own errors, so a broken drone never takes the UI down with it.
 * Values arrive from Kahlua as Double / Boolean / String.
 */
@me.zed_0xff.zombie_buddy.Exposer.LuaClass(name = "FPVDroneJ")
public final class Main {
    /**
     * The mod's version, and the only place it is written down.
     *
     * mod.info and addon.properties have to agree with this, and build.ps1 refuses to build
     * when they do not - three copies of a number drift apart the moment nobody is looking,
     * and a version that lies is worse than no version at all.
     */
    /** Series and build count, written here by build.ps1. Do not edit by hand. */
    public static final String VERSION = "0.5.133";

    /** The commit it was built from, with a + if the working copy had changes. */
    public static final String BUILD = "903906a+";
    private static boolean attached;

    public static void main(String[] args) {
        info("FPV Drone " + VERSION + " (" + BUILD + ") loaded; waiting for Viewpoint"
                + " to enable the addon");
    }

    // ---- called by the Viewpoint addon entry

    public static void attached(boolean on) { attached = on; }

    private static volatile boolean calibrationToSave;

    static void calibrationDone() { calibrationToSave = true; }

    // ---- Lua surface

    public static String version() { return VERSION + " " + BUILD; }

    public static Boolean ready() { return attached; }

    public static Boolean flying() {
        try { return attached && Drone.flying(); } catch (Throwable t) { return false; }
    }

    public static Boolean keyboardMode() {
        try { return attached && Drone.keyboard; } catch (Throwable t) { return false; }
    }

    /** One comma separated line; FPV_OSD.lua names the fields. */
    public static String telemetry() {
        try { return attached ? Drone.telemetry() : ""; } catch (Throwable t) { return ""; }
    }

    /**
     * "key=value;" for the build screen: speed, flight time and hover throttle from the model.
     *
     * The argument is a build described in the settings page's words - "twr=6.4;capacity=1300;"
     * and so on - which is answered for without touching the drone the pilot is flying. An
     * empty string asks about the drone as it is. Always pass a string; there is one method on
     * purpose, so that the screen cannot ask the cheaper question by accident.
     */
    public static String predict(Object spec) {
        try {
            return attached ? Drone.predict(spec == null ? null : String.valueOf(spec)) : "";
        } catch (Throwable t) {
            return "";
        }
    }

    /** "name,channelCount,calStage,secondsLeft,ch0,ch1,..." for the calibration screen. */
    public static String channels() {
        try { return attached ? Drone.radio.report() : ""; } catch (Throwable t) { return ""; }
    }

    public static void launch(Object x, Object y, Object level, Object yaw) {
        try { Drone.launch(num(x), num(y), num(level), num(yaw)); }
        catch (Throwable t) { error("launch", t); }
    }

    public static void land() {
        try { Drone.land(); } catch (Throwable t) { error("land", t); }
    }

    public static void arm(Object on) {
        try { Drone.arm(truth(on)); } catch (Throwable t) { error("arm", t); }
    }

    public static void mode(Object angle) {
        try { Drone.mode(truth(angle)); } catch (Throwable t) { error("mode", t); }
    }

    // ---- the setup screen in the game

    /** Start waiting for a stick or switch to be moved for this function (0..7, see Radio). */
    public static void bind(Object function) {
        try {
            // Not in the air. Binding watches for the first thing that moves far enough, and
            // while the drone is up that same movement is flying it: the pilot would be pushing
            // the stick they are trying to bind and rolling the quad over with it.
            if (Drone.flying()) {
                Drone.radio.bindMessage = "land the drone first, then bind";
                return;
            }
            Drone.radio.startBinding((int) num(function));
        } catch (Throwable t) { error("bind", t); }
    }

    /** One line of `key=value` pairs, the whole input chain as it stands. See Diag. */
    public static String diagnostics() {
        try { return attached ? Diag.snapshot() : ""; } catch (Throwable t) { return ""; }
    }

    /** One problem per line: `code|severity|component|evidence|what to do`. Empty when clean. */
    public static String checks() {
        try { return attached ? Diag.checks() : ""; } catch (Throwable t) { return ""; }
    }

    public static void bindCancel() {
        try { Drone.radio.cancelBinding(); } catch (Throwable t) { error("bindCancel", t); }
    }

    /** "channel,button,invert;..." for throttle, roll, pitch, yaw, mode, goggles, tilt, arm. */
    public static String bindings() {
        try { return attached ? Drone.radio.bindings() : ""; } catch (Throwable t) { return ""; }
    }

    /** -1 when nothing is being bound, otherwise the function waiting for a stick. */
    public static Double binding() {
        try { return (double) Drone.radio.binding; } catch (Throwable t) { return -1.0; }
    }

    public static String bindMessage() {
        try { return Drone.radio.bindMessage; } catch (Throwable t) { return ""; }
    }

    public static void flip(Object function) {
        try { Drone.radio.flip((int) num(function)); } catch (Throwable t) { error("flip", t); }
    }

    public static void calibrateCentre() {
        try { Drone.radio.centreNow(); } catch (Throwable t) { error("calibrateCentre", t); }
    }

    public static void calibrateEnds() {
        try { Drone.radio.startEnds(); } catch (Throwable t) { error("calibrateEnds", t); }
    }

    /** The calibration as text at any time, for the setup screen's save button. */
    public static String calibrationText() {
        try { return attached ? Drone.radio.save() : ""; } catch (Throwable t) { return ""; }
    }

    public static void calibrate() {
        try { Drone.radio.startCalibration(); } catch (Throwable t) { error("calibrate", t); }
    }

    public static void calibrateCancel() {
        try { Drone.radio.cancelCalibration(); } catch (Throwable t) { error("calibrate", t); }
    }

    // ---- what the game thread feeds in (Lua runs there, this jar never touches the game itself)

    /** Where the pilot is standing and which way they face: link range, and where to set it down. */
    public static void pilot(Object x, Object y, Object level, Object yaw) {
        try { Drone.pilot(num(x), num(y), num(level), num(yaw)); }
        catch (Throwable t) { error("pilot", t); }
    }

    /** Arrow keys while flying: camera tilt up and down, field of view left and right. */
    public static void tweakCamera(Object tilt, Object fov) {
        try { Drone.tweakCamera(num(tilt), num(fov)); } catch (Throwable t) { error("tweakCamera", t); }
    }

    /** "tilt,fov,switch" — the third field is what the mode switch reads, or "-" if unseen. */
    public static String camera() {
        try {
            if (!attached) return "";
            String sw = Drone.radio.hasModeSource()
                    ? String.valueOf(Drone.radio.switchPos(Drone.radio.chMode)) : "-";
            return Radio.fmt(Drone.cameraTilt()) + "," + Radio.fmt(Drone.cameraFov()) + "," + sw;
        } catch (Throwable t) { return ""; }
    }

    /** How many solid squares stand between the pilot and the drone, for the video link. */
    public static void linkPath(Object walls) {
        try { Drone.linkPath((int) num(walls)); } catch (Throwable t) { error("linkPath", t); }
    }

    /** Air temperature in Celsius and rain 0..1: a cold pack is a small pack, and water kills. */
    public static void weather(Object tempC, Object rain) {
        try { Drone.weather(num(tempC), num(rain)); } catch (Throwable t) { error("weather", t); }
    }

    /** Weather wind: speed in km/h and the direction it blows towards, in degrees. */
    public static void wind(Object kph, Object towardsDeg) {
        try { Drone.wind(num(kph), num(towardsDeg)); } catch (Throwable t) { error("wind", t); }
    }

    /** The 3x3 of squares around the drone as nine '1'/'0' characters, from (dx -1, dy -1). */
    /** True when the drone is under a roof: the weather's wind does not reach in there. */
    public static void indoors(Object inside) {
        try { Drone.indoors(truth(inside)); } catch (Throwable t) { error("indoors", t); }
    }

    public static void obstacleMap(Object ix, Object iy, Object bits) {
        try {
            Drone.obstacleMap((int) num(ix), (int) num(iy), bits == null ? null : bits.toString());
        } catch (Throwable t) { error("obstacleMap", t); }
    }

    public static void worldFacts(Object ix, Object iy, Object squares, Object tops,
                                  Object edges) {
        try {
            Drone.worldFacts((int) num(ix), (int) num(iy),
                             squares == null ? null : squares.toString(),
                             tops == null ? null : tops.toString(),
                             edges == null ? null : edges.toString());
        } catch (Throwable t) { error("worldFacts", t); }
    }

    public static void linkFacts(Object steps) {
        try { Drone.linkFacts(steps == null ? null : steps.toString()); }
        catch (Throwable t) { error("linkFacts", t); }
    }

    public static void edgeMap(Object ix, Object iy, Object bits, Object panes) {
        try {
            Drone.edgeMap((int) num(ix), (int) num(iy),
                          bits == null ? null : bits.toString(),
                          panes == null ? null : panes.toString());
        } catch (Throwable t) { error("edgeMap", t); }
    }

    public static void ceiling(Object metres) {
        try { Drone.ceiling(num(metres)); } catch (Throwable t) { error("ceiling", t); }
    }

    public static void floorAt(Object metres) {
        try { Drone.floorAt(num(metres)); } catch (Throwable t) { error("floorAt", t); }
    }

    /** The calibration as text when there is a fresh one to write, otherwise empty. Lua saves it. */
    public static String takeCalibration() {
        try {
            if (!calibrationToSave) return "";
            calibrationToSave = false;
            return Drone.radio.save();
        } catch (Throwable t) { error("takeCalibration", t); return ""; }
    }

    public static void loadCalibration(Object text) {
        try {
            Drone.radio.load(text == null ? null : text.toString());
            info("radio: calibration loaded");
        } catch (Throwable t) { error("loadCalibration", t); }
    }

    /** Keyboard flying, for when no radio is plugged in. Sticks as -1..1, throttle 0..1. */
    public static void keys(Object throttle, Object roll, Object pitch, Object yaw) {
        try {
            Drone.kbThrottle = num(throttle);
            Drone.kbRoll = num(roll);
            Drone.kbPitch = num(pitch);
            Drone.kbYaw = num(yaw);
        } catch (Throwable t) { error("keys", t); }
    }

    private static double num(Object o) { return o instanceof Number ? ((Number) o).doubleValue() : 0; }

    private static boolean truth(Object o) {
        if (o instanceof Boolean) return (Boolean) o;
        if (o instanceof Number) return ((Number) o).doubleValue() != 0;
        return false;
    }

    // ---- log, all of it tagged so console.txt can be grepped

    public static void info(String m) { System.out.println("[FPVDrone] " + m); }
    public static void warn(String m) { System.out.println("[FPVDrone] WARN " + m); }
    public static void error(String m, Throwable t) {
        System.out.println("[FPVDrone] ERROR " + m + ": " + t);
        t.printStackTrace();
    }

    private Main() {}
}
