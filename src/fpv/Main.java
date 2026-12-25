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

/**
 * ZombieBuddy entry point and the Lua side of the mod, exposed as the table VFPVDroneJ.
 *
 * Everything the game's Lua needs goes through here: the OSD reads telemetry, the keybinds send
 * commands. Each method catches its own errors, so a broken drone never takes the UI down with it.
 * Values arrive from Kahlua as Double / Boolean / String.
 */
@me.zed_0xff.zombie_buddy.Exposer.LuaClass(name = "VFPVDroneJ")
public final class Main {
    /**
     * The mod's version, and the only place it is written down.
     *
     * mod.info and addon.properties have to agree with this, and build.ps1 refuses to build
     * when they do not - three copies of a number drift apart the moment nobody is looking,
     * and a version that lies is worse than no version at all.
     */
    /** Series and build count, written here by build.ps1. Do not edit by hand. */
    public static final String VERSION = "0.6.512";

    /** The commit it was built from, with a + if the working copy had changes. */
    public static final String BUILD = "ce57b84";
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

    /** Whether the zombies near the drone need seen() this tick: see Drone.sightAt. */
    public static Boolean unhooked() { return attached && Drone.unhooked(); }

    public static void seen(Object zombies) {
        try { Drone.seen((java.util.List<?>) zombies); } catch (Throwable t) { error("seen", t); }
    }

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

    /**
     * Read the transmitter once, for a screen that is open with no drone in the air.
     *
     * Polling twice in a frame would have the radio's edge detection see every flick twice, so
     * something has to stop that. This used to be "only when the addon is not attached", on the
     * grounds that the drone's own frame polls otherwise - and that was wrong in the case that
     * matters most. The drone's frame runs only while Viewpoint is drawing, and the setup screen
     * is most often opened in the plain isometric game, where no frame ever comes. With the
     * addon attached and no drone in the air, nobody polled at all and every stick on the screen
     * sat dead still while the same sticks flew the drone perfectly.
     *
     * So the guard is the age of the last sample instead. It cannot poll twice in a frame, it
     * cannot care who is attached, and there is no third case to get wrong.
     */
    public static void pollRadio() {
        try {
            double age = Drone.radio.sampleAgeMs();
            if (age < 0 || age > 15) Drone.radio.poll();
        } catch (Throwable t) { error("pollRadio", t); }
    }

    /**
     * The rates curve, sampled from the very function that flies the drone.
     *
     * The screen used to print three numbers and call that a rates page, and the pilot said the
     * obvious thing: he cannot see the curve. A curve is a shape, and a shape has to be drawn.
     *
     * It is sampled here rather than worked out in Lua on purpose. Lua drawing a curve of its
     * own would be a second implementation of the rates, free to drift from the first, and then
     * the page would be showing a curve the drone does not fly. Forty-one points is enough for
     * a line a few hundred pixels wide, and it costs nothing: the page asks once a second.
     *
     * Not gated on the addon. The curve belongs to the settings, not to a drone in the air, and
     * the whole point of this screen is that it opens in a plain game.
     *
     * "stick,roll,pitch,yaw;" with the rates in degrees a second.
     */
    public static String rateCurve() {
        try {
            StringBuilder out = new StringBuilder(1200);
            for (int i = 0; i <= 40; i++) {
                double s = i / 20.0 - 1.0;
                out.append(String.format(java.util.Locale.ROOT, "%.3f,%.1f,%.1f,%.1f;", s,
                        Rates.active().dps(0, s), Rates.active().dps(1, s), Rates.active().dps(2, s)));
            }
            return out.toString();
        } catch (Throwable t) { error("rateCurve", t); return ""; }
    }

    // ---- rate profiles, for the F10 page (see Rates)

    /**
     * The rates page in one line: "active;type;name1|name2|...;a,b,c,max;a,b,c,max;a,b,c,max;dirty",
     * the three axes roll, pitch, yaw, the numbers as the configurator shows them and max the
     * deg/s at full stick, then 1 if they are edited and not saved. Nothing is worked out in Lua:
     * it draws what this says.
     */
    public static String rates() {
        try {
            Rates.Profile p = Rates.active();
            StringBuilder b = new StringBuilder();
            b.append(Rates.activeIndex()).append(';').append(Rates.TYPES[p.type]).append(';');
            for (int i = 0; i < Rates.count(); i++) b.append(i == 0 ? "" : "|").append(Rates.name(i));
            for (int axis = 0; axis < 3; axis++) {
                b.append(String.format(java.util.Locale.ROOT, ";%.2f,%.2f,%.2f,%.0f",
                        p.v[axis][0], p.v[axis][1], p.v[axis][2], p.max(axis)));
            }
            b.append(Rates.dirty() ? ";1" : ";0");
            // Then the throttle curve: Mid, Expo, Limit.
            return b.append(String.format(java.util.Locale.ROOT, ";%.2f,%.2f,%.0f", p.thr[0], p.thr[1], p.thr[2])).toString();
        } catch (Throwable t) { error("rates", t); return ""; }
    }

    public static void rateSelect(Object i) {
        try { Rates.select((int) num(i)); } catch (Throwable t) { error("rateSelect", t); }
    }

    /** One click: axis 0..2, column 0..2, dir +1 or -1. */
    public static void rateStep(Object axis, Object col, Object dir) {
        try { Rates.step((int) num(axis), (int) num(col), (int) num(dir)); } catch (Throwable t) { error("rateStep", t); }
    }

    /** A number typed in: axis 0..2, or 3 for the throttle curve; column 0..2. */
    public static void rateSet(Object axis, Object col, Object value) {
        try { Rates.set((int) num(axis), (int) num(col), num(value)); } catch (Throwable t) { error("rateSet", t); }
    }

    public static void rateType(Object t) {
        try { Rates.type((int) num(t)); } catch (Throwable t2) { error("rateType", t2); }
    }

    public static Boolean rateSave(Object name) {
        try { return Rates.save(name == null ? "" : name.toString()); } catch (Throwable t) { error("rateSave", t); return false; }
    }

    public static Boolean rateExists(Object name) {
        try { return Rates.exists(name == null ? "" : name.toString()); } catch (Throwable t) { error("rateExists", t); return false; }
    }

    public static Boolean rateRemove() {
        try { return Rates.remove(); } catch (Throwable t) { error("rateRemove", t); return false; }
    }

    /** "name,channelCount,calStage,secondsLeft,ch0,ch1,..." for the calibration screen. */
    public static String channels() {
        try { return attached ? Drone.radio.report() : ""; } catch (Throwable t) { return ""; }
    }

    public static void launchFromHand(Object x, Object y, Object level, Object yaw, Object upM) {
        try { Drone.launchFromHand(num(x), num(y), num(level), num(yaw), num(upM)); }
        catch (Throwable t) { error("launchFromHand", t); }
    }

    public static void launch(Object x, Object y, Object level, Object yaw) {
        try { Drone.launch(num(x), num(y), num(level), num(yaw)); }
        catch (Throwable t) { error("launch", t); }
    }

    /** "x,y,level,yaw" of the drone lying in the world, or "" when there is none. */
    public static String parkedAt() {
        try { return Drone.parkedAt(); } catch (Throwable t) { return ""; }
    }

    /** Take control of the drone lying in the world, from where it lies and as it is. */
    public static void resume() {
        try { if (attached) Drone.resume(); } catch (Throwable t) { error("resume", t); }
    }

    /** Whether the flight had to be called off because Viewpoint shows nothing. Once a tick. */
    public static Boolean blind() {
        try { return attached && Drone.blind(); } catch (Throwable t) { error("blind", t); return false; }
    }

    public static void land() {
        try { Drone.leave(); } catch (Throwable t) { error("land", t); }
    }

    /** The drone's item is gone from the floor it was left on. */
    /** What of the drone goes with the item. See Drone.state. */
    public static String state() {
        try { return Drone.state(); } catch (Throwable t) { error("state", t); return ""; }
    }

    public static void carry(Object state) {
        try { Drone.carry(String.valueOf(state)); } catch (Throwable t) { error("carry", t); }
    }

    /** It lies where it was left. */
    public static void lieAt(Object state) {
        try { Drone.lieAt(String.valueOf(state)); } catch (Throwable t) { error("lieAt", t); }
    }

    /** It lies on this square. */
    public static void lieHere(Object state, Object x, Object y, Object level) {
        try { Drone.lieAt(String.valueOf(state), num(x), num(y), num(level)); }
        catch (Throwable t) { error("lieHere", t); }
    }

    public static void forget() {
        try { Drone.forget(); } catch (Throwable t) { error("forget", t); }
    }

    public static void pickedUp() {
        try { Drone.pickedUp(); } catch (Throwable t) { error("pickedUp", t); }
    }

    public static void arm(Object on) {
        try { Drone.arm(truth(on)); } catch (Throwable t) { error("arm", t); }
    }

    public static void mode(Object angle) {
        try { Drone.mode(truth(angle)); } catch (Throwable t) { error("mode", t); }
    }

    // ---- the debug bench

    /** Draw what the game thinks is in the way, over the picture. */
    public static void debugOverlay(Object on) {
        try { Overlay.enabled(truth(on)); } catch (Throwable t) { error("debugOverlay", t); }
    }

    /** "kind,x1,y1,x2,y2;..." with every place 0..1 of the frame; empty while the view is off. */
    public static String debugShapes() {
        try { return attached ? Overlay.shapes() : ""; } catch (Throwable t) { return ""; }
    }

    /** Build an airframe now, in the settings page's own words. Answers with what was clamped. */
    public static String applySpec(Object spec) {
        try {
            return attached ? Drone.applySpec(spec == null ? "" : String.valueOf(spec)) : "";
        } catch (Throwable t) {
            error("applySpec", t);
            return "";
        }
    }

    /** "x,y,side,storey;" for every pane flown through since the last time this was asked. */
    public static String smashedPanes() {
        try { return Drone.takeSmashed(); } catch (Throwable t) { error("smashedPanes", t); return ""; }
    }

    /** How deep the snow is on the drone's square, metres; nought where there is a roof or a floor. */
    /** How near a fire the drone is, 0 to 1. */
    public static void fire(Object near) {
        try { Drone.fire(num(near)); } catch (Throwable t) { error("fire", t); }
    }

    /**
     * Where the game reads one of the mod's files from, as a full path: the bench hands it to the
     * game's reloadLuaFile, which wants the path it loaded the file by.
     */
    public static String luaPath(Object rel) {
        try {
            Object fs = Class.forName("zombie.ZomboidFileSystem").getField("instance").get(null);
            Object got = fs.getClass().getMethod("getString", String.class).invoke(fs, rel.toString());
            return got == null ? rel.toString() : got.toString().replace('\\', '/');
        } catch (Throwable t) { error("luaPath", t); return String.valueOf(rel); }
    }

    /** The goggles down (true) or not yet (false): the picture goes to the drone with them. */
    public static void eyes(Object on) {
        try { Drone.eyes(truth(on)); } catch (Throwable t) { error("eyes", t); }
    }

    /** A pack with this much left (0..1) plugged into the drone that goes up next. */
    public static void packTo(Object soc) {
        try { Drone.packTo(num(soc)); } catch (Throwable t) { error("packTo", t); }
    }

    /** What is left in the drone's pack, 0..1. */
    public static Double packSoc() {
        try { return Drone.packSoc(); } catch (Throwable t) { return 1d; }
    }

    /** A 5" put down on the floor by the pilot, standing on it there: see Drone.launchOn. */
    public static void launchOn(Object x, Object y, Object level, Object yaw) {
        try { Drone.launchOn(num(x), num(y), num(level), num(yaw)); } catch (Throwable t) { error("launchOn", t); }
    }

    /** What is taped to the drone that goes up next, by Payload.KINDS; 0 for nothing. */
    public static void hang(Object kind) {
        try { Drone.hang((int) Math.round(num(kind))); } catch (Throwable t) { error("hang", t); }
    }

    /** The drone's looks, from its Looks menu: propellers, motors and a Delivery's lunchbox, "" for the factory look. */
    public static void looks(Object prop, Object motor, Object body) {
        try {
            String p = prop == null ? "" : prop.toString(), m = motor == null ? "" : motor.toString();
            String b = body == null ? "" : body.toString();
            Airframe.propColour = p.isEmpty() ? null : p;
            Airframe.motorColour = m.isEmpty() ? null : m;
            Airframe.bodyColour = b.isEmpty() ? null : b;
        } catch (Throwable t) { error("looks", t); }
    }

    /** This client's drone as other players see it (FPV_Net.lua): lean, propellers, then its look. "" on the ground. */
    public static String wire() {
        try {
            if (!attached || !Drone.flying()) return "";
            Quad q = Drone.quad;
            double spin = 0;
            if (q.armed) for (double m : q.motor) spin += m / 4;
            String hung = Drone.payload() > 0 ? Vanilla.name(Drone.charge.kind) : null;
            // East, south, up: the world's way round, not the flight model's east, north, up.
            double[] v = { q.vel[0], -q.vel[1], q.vel[2] / Drone.LEVEL_M };
            return Others.wire(q.q, spin, v, Airframe.frame, Airframe.propColour, Airframe.motorColour, Airframe.bodyColour, hung);
        } catch (Throwable t) { return ""; }
    }

    /** Word of another player's drone (FPV_Net.lua): x, y in squares, level in storeys; look nil when unchanged. */
    public static void other(Object owner, Object x, Object y, Object level, Object pose, Object look, Object light) {
        try {
            if (owner == null) return;
            Others.heard(owner.toString(), num(x), num(y), num(level), pose == null ? null : pose.toString(),
                    look == null ? null : look.toString(), light instanceof Number ? num(light) : Double.NaN, Others.now());
        } catch (Throwable t) { error("other", t); }
    }

    /** Another player's drone came down or its pilot left. */
    public static void otherGone(Object owner) {
        try { Others.gone(owner == null ? null : owner.toString()); } catch (Throwable t) { error("otherGone", t); }
    }

    /** Which drone goes up, as fpv.Airframe draws it: bleatley, tablas, pillbody or delivery7. */
    public static void airframe(Object name) {
        try { if (name != null) Airframe.frame = name.toString(); } catch (Throwable t) { error("airframe", t); }
    }

    /** The cars near the drone, "cx,cy,fx,fy,halfW,halfL,baseM,topM,vx,vy;" each - see Drone.cars. */
    public static void cars(Object s) {
        try { Drone.cars(s == null ? "" : s.toString()); } catch (Throwable t) { error("cars", t); }
    }

    public static void snow(Object depth) {
        try {
            double d = num(depth);
            Drone.snow.depth = Double.isFinite(d) ? Math.max(0, Math.min(3, d)) : 0;
        } catch (Throwable t) { error("snow", t); }
    }

    /** "x,y;" for every square of snow the drone has come down in since this was last asked. */
    public static String snowTracks() {
        try { return Drone.takeTracks(); } catch (Throwable t) { error("snowTracks", t); return ""; }
    }

    /** Whether the switch on the transmitter has asked for the drone, once for each time it has. */
    public static boolean takeAsked() {
        try { return Drone.takeAsked(); } catch (Throwable t) { error("takeAsked", t); return false; }
    }

    /** Make the drone that is lying somewhere beep. */
    public static void beep() {
        try { Drone.beep(); } catch (Throwable t) { error("beep", t); }
    }

    /** "x,y,storeys" of a beep that was asked for, or "". */
    public static String takeBeep() {
        try { return Drone.takeBeep(); } catch (Throwable t) { error("takeBeep", t); return ""; }
    }

    /** "x,y,storeys,kind;" for everything that went off or rang since the last time this was asked. */
    public static String booms() {
        try { return Drone.takeBooms(); } catch (Throwable t) { error("booms", t); return ""; }
    }

    /** Show one, at squares, squares, storeys: how big, and what of it (Blast.ALL and the rest). */
    public static void blast(Object x, Object y, Object level, Object size, Object what) {
        try { Blast.at(num(x), num(y), num(level), num(size), (int) num(what)); } catch (Throwable t) { error("blast", t); }
    }

    /** What the next Payload is: a number in Payload.KINDS. */
    public static void choosePayload(Object kind) {
        try { Drone.choose((int) num(kind)); } catch (Throwable t) { error("choosePayload", t); }
    }

    /** What the drone wore since this was last asked, in points of condition: FPV_Thing takes it off the item. */
    public static Double wear() {
        try { return Drone.takeWear(); } catch (Throwable t) { return 0d; }
    }

    /** What hangs under the drone now, by kind, 0 for nothing: the item is named for it. */
    public static Double loadKind() {
        try { return (double) Drone.loadKind(); } catch (Throwable t) { return 0d; }
    }

    /** A name for it, or "" past the last. */
    public static String payloadName(Object kind) {
        try { return Payload.of((int) num(kind)).name(); } catch (Throwable t) { return ""; }
    }

    /** The bench: a fresh drone with a Payload on it. */
    public static void bomber() {
        try { if (attached) Drone.bomber(); } catch (Throwable t) { error("bomber", t); }
    }

    /** Whether the Payload is for letting go of. */
    public static void dropper(Object on) {
        try { Drone.dropper = truth(on); } catch (Throwable t) { error("dropper", t); }
    }

    public static void endlessPack(Object on) {
        try { Drone.endlessPack(truth(on)); } catch (Throwable t) { error("endlessPack", t); }
    }

    public static void freshPack() {
        try { if (attached) Drone.freshPack(); } catch (Throwable t) { error("freshPack", t); }
    }

    public static void uncrash() {
        try { if (attached) Drone.uncrash(); } catch (Throwable t) { error("uncrash", t); }
    }

    /** Let the Payload go. */
    public static void fire() {
        try { if (attached) Drone.fire(); } catch (Throwable t) { error("fire", t); }
    }

    public static void drop() {
        try { if (attached) Drone.dropOrLight(); } catch (Throwable t) { error("drop", t); }
    }

    /** Put the Target under the mark, or take it away. */
    public static void target() {
        try { if (attached) Drone.target(); } catch (Throwable t) { error("target", t); }
    }

    /** "aim=x,y;fall=s;ahead=m;target=x,y;load=x,y;impact=x,y;miss=m;" - places 0..1 of the frame. */
    public static String dropAim() {
        try { return attached ? Drone.dropAim() : ""; } catch (Throwable t) { return ""; }
    }

    /**
     * What the drone is carrying: 0 nothing, 1 a charge, 2 live.
     *
     * This is the pilot's switch, so the two safeties apply here: a charge will not go live in
     * the first seconds after control is taken, nor while the drone is close enough to the pilot
     * to hurt him. Answers with the reason when it refuses, and an empty string when it did it.
     */
    public static String payload(Object state) {
        try {
            return attached ? Drone.payloadFromPilot((int) num(state)) : "";
        } catch (Throwable t) {
            error("payload", t);
            return "";
        }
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
    /**
     * The whole input chain, as a snapshot. Answers whether or not the addon is attached.
     *
     * It used to answer only while attached, which meant the setup screen was blank in a game
     * where Viewpoint had not started - and setting a transmitter up is exactly what a pilot
     * does before any of that. None of this needs the renderer: it reads the radio and the
     * flight model, both of which exist from the moment the mod is loaded.
     */
    public static String diagnostics() {
        try { return Diag.snapshot(); } catch (Throwable t) { return ""; }
    }

    /** One problem per line: `code|severity|component|evidence|what to do`. Empty when clean. */
    public static String checks() {
        try { return Diag.checks(); } catch (Throwable t) { return ""; }
    }

    /** Look at the drone from where the player stands, instead of out of it. */
    public static void watch(Object on) {
        try { Drone.watch(truth(on)); } catch (Throwable t) { error("watch", t); }
    }

    /** How light it is where the drone is, 0..1. */
    public static void modelLight(Object level) {
        try {
            double l = num(level);
            if (Double.isFinite(l)) Airframe.light = (float) Math.max(0.02, Math.min(1, l));
        } catch (Throwable t) { error("modelLight", t); }
    }

    public static void unbind(Object function) {
        try { Drone.radio.unbind((int) num(function)); } catch (Throwable t) { error("unbind", t); }
    }

    /** The wizard: watch everything on the radio being flicked. Not in the air. */
    public static void surveyStart() {
        try { if (!Drone.flying()) Drone.radio.startSurvey(); } catch (Throwable t) { error("surveyStart", t); }
    }

    public static void surveyEnd() {
        try { Drone.radio.endSurvey(); } catch (Throwable t) { error("surveyEnd", t); }
    }

    public static void surveyApply() {
        try { Drone.radio.applySurvey(); } catch (Throwable t) { error("surveyApply", t); }
    }

    /** See Radio.surveyText. */
    public static String survey() {
        try { return Drone.radio.surveyText(); } catch (Throwable t) { return ""; }
    }

    public static void bindCancel() {
        try { Drone.radio.cancelBinding(); } catch (Throwable t) { error("bindCancel", t); }
    }

    /** "channel,button,invert;..." for throttle, roll, pitch, yaw, mode, goggles, tilt, arm. */
    public static String bindings() {
        try { return Drone.radio.bindings(); } catch (Throwable t) { return ""; }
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

    /** The server's sandbox: how much of the wind (0..1) and how fast a pack runs down. */
    public static void rules(Object wind, Object drain, Object rain) {
        try { Drone.rules(num(wind), num(drain), num(rain)); } catch (Throwable t) { error("rules", t); }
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

    public static void worldFacts(Object ix, Object iy, Object squares, Object tops,
                                  Object edges) {
        try {
            Drone.worldFacts((int) num(ix), (int) num(iy),
                             squares == null ? null : squares.toString(),
                             tops == null ? null : tops.toString(),
                             edges == null ? null : edges.toString());
        } catch (Throwable t) { error("worldFacts", t); }
    }

    /** The model pack's shapes in place of the tiles: see Meshes and Drone.meshFacts. */
    public static Boolean meshPack(Object modDir) {
        try { return Meshes.open(modDir == null ? null : modDir.toString()); }
        catch (Throwable t) { error("meshPack", t); return false; }
    }

    public static Boolean meshesReady() { return Meshes.ready(); }

    public static Boolean meshed(Object sprite) {
        return sprite != null && Meshes.bound(sprite.toString());
    }

    /** A thing on a line the pack has no model of: is its picture a shape? See Meshes.trace. */
    public static Boolean trace(Object sprite, Object name, Object north, Object west) {
        try {
            return sprite != null && name != null && Meshes.trace(name.toString(), sprite,
                    Boolean.TRUE.equals(north), Boolean.TRUE.equals(west)) != null;
        } catch (Throwable t) { error("trace", t); return false; }
    }

    public static void meshFacts(Object ix, Object iy, Object level, Object things) {
        try {
            Drone.meshFacts((int) num(ix), (int) num(iy), (int) num(level),
                            things == null ? null : things.toString());
        } catch (Throwable t) { error("meshFacts", t); }
    }

    public static Boolean meshedHere() { return Drone.meshedHere(); }

    public static void linkFacts(Object steps) {
        try { Drone.linkFacts(steps == null ? null : steps.toString()); }
        catch (Throwable t) { error("linkFacts", t); }
    }

    public static void ceiling(Object metres) {
        try { Drone.ceiling(num(metres)); } catch (Throwable t) { error("ceiling", t); }
    }

    public static void floorAt(Object metres) {
        try { Drone.floorAt(num(metres)); } catch (Throwable t) { error("floorAt", t); }
    }

    /** The calibration as text when there is a fresh one to write, otherwise empty. Lua saves it. */
    /** For the setup window: what is plugged in, what was chosen, and choosing. See Radio.pick. */
    public static String devices() {
        try { return Drone.radio.devices(); } catch (Throwable t) { error("devices", t); return ""; }
    }

    public static String pickedDevice() {
        try { return Drone.radio.picked(); } catch (Throwable t) { return ""; }
    }

    public static void pickDevice(Object pick) {
        try { Drone.pickDevice(pick == null ? "" : pick.toString()); } catch (Throwable t) { error("pickDevice", t); }
    }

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

    /** How much world is left ahead of the drone, 0..1: FPV_OSD.lua feels for it on the game's squares. */
    public static void worldAhead(Object left) {
        try { Drone.worldLeft = num(left); } catch (Throwable t) { error("worldAhead", t); }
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
