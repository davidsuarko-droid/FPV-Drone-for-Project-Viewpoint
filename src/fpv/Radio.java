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

import java.nio.FloatBuffer;
import java.util.Locale;

/**
 * The transmitter. An EdgeTX radio (RadioMaster TX12 / Boxer / Pocket / TX16S) in USB Joystick
 * mode shows up as a plain HID gamepad with one axis per channel, so GLFW - which the game
 * already runs its window on - hands us the raw channels with no mapping in between.
 *
 * Nothing here knows about the game. Channels are read as they come, 16 of them, then shaped by
 * the calibration: the radio sends its own curves and expo already, so all we need per channel
 * is min / centre / max and a direction.
 */
public final class Radio {
    public static final int CHANNELS = 16;
    private static final int MAX_JOY = 16;

    /** Raw channel values as the radio sent them, -1..1. */
    public final float[] raw = new float[CHANNELS];
    public final float[] min = new float[CHANNELS];
    public final float[] mid = new float[CHANNELS];
    public final float[] max = new float[CHANNELS];
    /** Direction as the calibration found it, saved in the calibration file. */
    public final boolean[] invert = new boolean[CHANNELS];
    /** The settings' own reverse switches, applied on top of the calibration. */
    public final boolean[] flip = new boolean[CHANNELS];
    public int count;                  // channels the radio actually reports
    /** Switches often arrive as buttons rather than channels, so both are read. */
    public static final int BUTTONS = 32;
    public final boolean[] buttons = new boolean[BUTTONS];
    public int buttonCount;

    // A radio reports more axes than it uses, so an arm channel that nothing is assigned to
    // would sit at one value and hold the drone disarmed for ever, with no way to arm by hand.
    // A channel only counts as a real switch once it has actually been moved, and a button once
    // it has actually been pressed.
    private final float[] firstSeen = new float[CHANNELS];
    private final boolean[] everSeen = new boolean[CHANNELS];
    public final boolean[] moved = new boolean[CHANNELS];
    public final boolean[] everPressed = new boolean[BUTTONS];
    public int jid = -1;               // GLFW joystick id, -1 = nothing plugged in
    public String name = "";
    public boolean usable;             // GLFW answered at least once

    /**
     * When the device last answered, when it last moved, and how often it is being read.
     *
     * Three different numbers that get mixed up the moment they are not written down: how often
     * we ask (hz, which is the render rate because poll() runs per frame), how long ago the last
     * answer was (sampleAge, which goes up when GLFW stops answering) and how long everything
     * has been still (stillFor, which is the pilot's hands and not a fault). A frozen stick and
     * a still stick look the same on a bar and are not the same problem at all.
     */
    public long lastSampleNs;
    public long lastChangeNs;
    public double hz;
    private long prevSampleNs;
    /** Device changes worth a line in the black box, rather than per frame noise. */
    private String lastDevice = "";

    /** Which channel does what. AETR by default: the usual EdgeTX order. */
    public int chRoll = 0, chPitch = 1, chThrottle = 2, chYaw = 3, chArm = 4, chMode = 5;
    /** The switch that puts the drone up and brings it back; -1 / 0 when there is none. */
    public int chToggle = -1;
    /** A pot or slider for the camera's tilt, if the pilot has one spare. -1 when not bound. */
    public int chTilt = -1;
    /** 0 = take arm / mode / toggle off a channel, 1..32 = take it off that button instead. */
    public int armButton = 0, modeButton = 0, toggleButton = 0, dropButton = 0,
            payloadButton = 0;

    /**
     * The release, on a switch of the pilot's own choosing.
     *
     * It started on F5, which is no place for it: the pilot has both hands on the transmitter
     * and nothing spare for a keyboard. Unbound by default (-1) rather than squatting on a
     * channel, because the thing it does cannot be taken back - a charge let go is gone - and a
     * function like that must never arrive by accident on whatever happens to sit there.
     */
    public int chDrop = -1;

    /**
     * The charge's safety, and it is a latch rather than a press.
     *
     * A press has no resting state: you cannot look at a button and see whether the thing under
     * your drone is live. A latch can only be in one of two places and one of them means safe,
     * which is what a safety is for - the same reason an aircraft has a master arm switch and
     * not a master arm button. The pilot is holding it the whole time he flies over his own
     * roof.
     *
     * Unbound by default, like the release.
     */
    public int chPayload = -1;
    /**
     * The same three as the calibration file set them. The settings page uses 0 to mean "as
     * calibrated", so without keeping the file's own value a button number, once set on the
     * page, could never be taken off again.
     */
    public int fileArmButton = 0, fileModeButton = 0, fileToggleButton = 0, fileDropButton = 0,
            filePayloadButton = 0;

    // ---- binding, the way a game binds keys: pick the row, then move the stick you want
    public static final int F_THROTTLE = 0, F_ROLL = 1, F_PITCH = 2, F_YAW = 3, F_MODE = 4,
            F_GOGGLES = 5, F_TILT = 6, F_ARM = 7, F_DROP = 8, F_PAYLOAD = 9;
    private static final String[] F_NAMES =
            { "throttle", "roll", "pitch", "yaw", "mode", "goggles", "camera tilt", "arm",
              "drop", "payload safety" };

    /** Which function is waiting to be bound, -1 when nothing is. */
    public int binding = -1;
    private final float[] bindRest = new float[CHANNELS];
    private boolean[] bindButtons = new boolean[BUTTONS];
    public String bindMessage = "";

    public void startBinding(int function) {
        if (function < 0 || function >= F_NAMES.length) return;
        binding = function;
        System.arraycopy(raw, 0, bindRest, 0, CHANNELS);
        bindButtons = buttons.clone();
        bindMessage = "move the stick or switch for " + F_NAMES[function];
    }

    public void cancelBinding() { binding = -1; bindMessage = ""; }

    /**
     * Watch for the first thing that moves far enough, take it, and note which way it went.
     *
     * Package private, not private, so the test in this package can drive it: poll() needs GLFW
     * to answer and there is no GLFW outside the game, so a test that went through poll() would
     * be testing nothing at all.
     */
    void catchBinding() {
        if (binding < 0) return;
        for (int i = 0; i < buttonCount; i++) {
            if (buttons[i] && !bindButtons[i]) { assign(binding, -1, i + 1, 1); return; }
        }
        int best = -1;
        double bestDelta = 0;
        for (int i = 0; i < count; i++) {
            double d = raw[i] - bindRest[i];
            if (Math.abs(d) > Math.abs(bestDelta)) { bestDelta = d; best = i; }
        }
        if (best >= 0 && Math.abs(bestDelta) > 0.4) assign(binding, best, 0, bestDelta);
    }

    private void assign(int function, int channel, int button, double direction) {
        if (channel >= 0) invert[channel] = direction < 0;      // the way it was moved reads high
        switch (function) {
            case F_THROTTLE: if (channel >= 0) chThrottle = channel; break;
            case F_ROLL: if (channel >= 0) chRoll = channel; break;
            case F_PITCH: if (channel >= 0) chPitch = channel; break;
            case F_YAW: if (channel >= 0) chYaw = channel; break;
            case F_MODE: chMode = channel; modeButton = button; break;
            case F_GOGGLES: chToggle = channel; toggleButton = button; break;
            // A knob for the camera, the way a real set has one on a slider or a pot: pilots
            // tilt the camera in flight, down to look at what is under them and up to go fast.
            case F_TILT: chTilt = channel; break;
            // Arm was the one function the screen could not bind: chArm shipped on channel five
            // and armButton only came out of the file, so whatever happened to sit on CH5 was
            // commanding the motors. It is also the function a pilot needs most - a disarm in
            // the air is the emergency stop that saves the props - so it belongs on a switch of
            // the pilot's own choosing, like every other one.
            case F_ARM: chArm = channel; armButton = button; break;
            case F_DROP: chDrop = channel; dropButton = button; break;
            case F_PAYLOAD: chPayload = channel; payloadButton = button; break;
            default: break;
        }
        bindMessage = F_NAMES[function] + " = " + (button > 0 ? "button " + button
                : "channel " + (channel + 1) + (invert[channel] ? " reversed" : ""));
        Main.info("bound " + bindMessage);
        binding = -1;
        Main.calibrationDone();                 // written down at once, not when "save" is found
    }

    /** Everything on the radio being flicked, for the setup screen's wizard; null when it is not. */
    Survey survey;

    void startSurvey() {
        cancelBinding();
        cancelCalibration();
        survey = jid < 0 ? null : new Survey(raw, count, buttons, buttonCount, System.nanoTime() / 1e9);
    }

    /** Over, and where the switches now stand is nobody's flick. */
    void endSurvey() {
        if (survey != null) fresh = true;
        survey = null;
    }

    /** What was found goes where it suits; a function nothing is left for is taken off. */
    void applySurvey() {
        if (survey == null) return;
        Survey.Organ[] got = Survey.propose(survey.organs());
        Main.info("wizard saw:" + survey.report());
        endSurvey();
        // Off first: a thing that moves from one function to another must not be left on both.
        for (int f : Survey.FUNCTIONS) unbind(f);
        for (int i = 0; i < got.length; i++) {
            Survey.Organ o = got[i];
            if (o == null) continue;
            if (!o.button()) {
                min[o.index()] = o.lo();
                mid[o.index()] = (o.lo() + o.hi()) / 2;
                max[o.index()] = o.hi();
            }
            assign(Survey.FUNCTIONS[i], o.button() ? -1 : o.index(), o.button() ? o.index() + 1 : 0, o.restHigh() ? -1 : 1);
        }
        Main.calibrationDone();
    }

    /** "c|b,number,kind,on now,function or -1;..." for the setup screen; nothing when there is none. */
    String surveyText() {
        Survey s = survey;
        if (s == null) return "";
        java.util.List<Survey.Organ> all = s.organs();
        Survey.Organ[] got = Survey.propose(all);
        StringBuilder b = new StringBuilder("on;");
        for (Survey.Organ o : all) {
            int f = -1;
            for (int i = 0; i < got.length; i++) if (o.equals(got[i])) f = Survey.FUNCTIONS[i];
            double at = o.button() ? (buttons[o.index()] ? 1 : -1) : raw[o.index()];
            double rest = o.button() ? -1 : o.restHigh() ? o.hi() : o.lo();
            b.append(o.button() ? 'b' : 'c').append(',').append(o.index() + 1).append(',').append(o.kind())
             .append(',').append(Math.abs(at - rest) > 0.2 ? 1 : 0).append(',').append(f).append(';');
        }
        return b.toString();
    }

    /** Take a function off whatever it sits on. The four sticks always sit on something. */
    public void unbind(int function) {
        binding = -1;
        switch (function) {
            case F_MODE: chMode = -1; modeButton = fileModeButton = 0; break;
            case F_GOGGLES: chToggle = -1; toggleButton = fileToggleButton = 0; break;
            case F_TILT: chTilt = -1; break;
            case F_ARM: chArm = -1; armButton = fileArmButton = 0; break;
            case F_DROP: chDrop = -1; dropButton = fileDropButton = 0; break;
            case F_PAYLOAD: chPayload = -1; payloadButton = filePayloadButton = 0; break;
            default: return;
        }
        bindMessage = F_NAMES[function] + " = nothing";
        Main.info("bound " + bindMessage);
        Main.calibrationDone();
    }

    /** What each function is bound to, for the setup screen: "channel,invert" per line. */
    public String bindings() {
        StringBuilder b = new StringBuilder();
        int[] ch = { chThrottle, chRoll, chPitch, chYaw, chMode, chToggle, chTilt, chArm, chDrop,
                     chPayload };
        int[] bt = { 0, 0, 0, 0, modeButton, toggleButton, 0, armButton, dropButton,
                     payloadButton };
        for (int i = 0; i < ch.length; i++) {
            if (i > 0) b.append(';');
            b.append(ch[i]).append(',').append(bt[i]).append(',')
             .append(ch[i] >= 0 && ch[i] < CHANNELS && invert[ch[i]] ? 1 : 0);
        }
        return b.toString();
    }

    /** Turn one function's direction around by hand. */
    public void flip(int function) {
        int[] ch = { chThrottle, chRoll, chPitch, chYaw, chMode, chToggle, chTilt, chArm, chDrop,
                     chPayload };
        if (function < 0 || function >= ch.length) return;
        int c = ch[function];
        if (c >= 0 && c < CHANNELS) invert[c] = !invert[c];
    }

    // ---- calibration
    public static final int CAL_OFF = 0, CAL_CENTRE = 1, CAL_ENDS = 2;
    public int calStage = CAL_OFF;
    private long calUntil;

    public Radio() { defaults(); }

    public void defaults() {
        for (int i = 0; i < CHANNELS; i++) { min[i] = -1; mid[i] = 0; max[i] = 1; invert[i] = false; }
    }

    // GLFW is the game's own window library, so the joystick is already there to be read. It is
    // reached by name because the game's classes are built for a newer Java than this jar is.
    private static java.lang.reflect.Method mPresent, mAxes, mName, mButtons;
    private static boolean glfwTried;

    private static boolean glfw() {
        if (!glfwTried) {
            glfwTried = true;
            try {
                Class<?> c = Class.forName("org.lwjgl.glfw.GLFW");
                mPresent = c.getMethod("glfwJoystickPresent", int.class);
                mAxes = c.getMethod("glfwGetJoystickAxes", int.class);
                mName = c.getMethod("glfwGetJoystickName", int.class);
                mButtons = c.getMethod("glfwGetJoystickButtons", int.class);
            } catch (Throwable t) {
                Main.warn("no GLFW to read a transmitter from (" + t + "); keyboard only");
                mPresent = null;
            }
        }
        return mPresent != null;
    }

    private static boolean present(int j) throws Exception {
        return Boolean.TRUE.equals(mPresent.invoke(null, j));
    }

    private static FloatBuffer axesOf(int j) throws Exception {
        return (FloatBuffer) mAxes.invoke(null, j);
    }

    /** Which joystick to use: -1 picks one, otherwise that GLFW id. */
    public int forceJid = -1;
    /**
     * The device the calibration was made on. Windows can show one radio twice - as an XInput
     * gamepad with six axes and as a plain HID device with eight - and the axis order differs
     * between them, so a calibration made on one is nonsense on the other. The name is saved
     * with the calibration and the same device is picked again.
     */
    public String wantDevice = "";
    private long nextSearch;
    private boolean listed;
    /** The pilot's own radio, once it has answered: gone, it is waited for and not replaced. */
    private String held = "";
    /** Set when a device is picked up: where its switches stand is where they stand, not a flick. */
    boolean fresh;

    /**
     * What the pilot chose in the setup window: "" is whatever is found, as before; KEYBOARD is no
     * device at all, with the radio still plugged in; anything else is a device by its name, and
     * nothing else flies the drone while it is away (DVD 27.11.2026: a radio and a gamepad both
     * plugged in, and pulling a cable out to choose is no way to choose).
     */
    static final String KEYBOARD = "keyboard";
    private String pick = "";
    private String devices = "";
    private long devicesAt;

    public String picked() { return pick; }

    public void pick(String p) {
        pick = p == null ? "" : p.trim();
        held = KEYBOARD.equals(pick) ? "" : pick;
        if (jid >= 0 && !pick.equals(name)) {
            lost(pick.isEmpty() ? "chose any device" : "chose " + pick);
            jid = -1;
            name = "";
        }
        nextSearch = 0;
        Main.info("device: " + (pick.isEmpty() ? "any" : pick));
    }

    /** What is plugged in that could fly it, "name|name|", asked of the system once a second. */
    public String devices() {
        long now = System.currentTimeMillis();
        if (now < devicesAt) return devices;
        devicesAt = now + 1000;
        StringBuilder b = new StringBuilder();
        try {
            if (glfw()) {
                for (int j = 0; j < MAX_JOY; j++) {
                    if (!present(j)) continue;
                    FloatBuffer axes = axesOf(j);
                    if (axes == null || axes.remaining() < 4) continue;      // the same test as find()
                    String n = nameOf(j).replace('|', ' ') + '|';
                    if (b.indexOf(n) < 0) b.append(n);                       // two of a name are one choice
                }
            }
        } catch (Throwable t) { /* nothing listed, the keyboard is still there */ }
        devices = b.toString();
        return devices;
    }

    /** Called once per frame. Finds the radio, reads its channels, keeps the calibration going. */
    public void poll() {
        if (KEYBOARD.equals(pick)) { usable = true; jid = -1; return; }
        if (!glfw()) { usable = false; jid = -1; return; }
        try {
            if (jid < 0 || !present(jid)) {
                if (jid >= 0) lost("unplugged");
                // Searching asks the system about sixteen devices, so it waits a second between
                // tries instead of doing that on every frame.
                long now = System.currentTimeMillis();
                if (now < nextSearch) { usable = true; return; }
                nextSearch = now + 1000;
                find();
            } else if (forceJid < 0 && pick.isEmpty() && !wantDevice.isEmpty() && !wantDevice.equals(name)
                    && System.currentTimeMillis() >= nextSearch) {
                // On something else because the calibrated one was not there. It may be now.
                nextSearch = System.currentTimeMillis() + 1000;
                for (int j = 0; j < MAX_JOY; j++) if (present(j) && wantDevice.equals(nameOf(j))) { find(); break; }
            }
            if (jid < 0) { usable = true; return; }
            FloatBuffer axes = axesOf(jid);
            if (axes == null) { lost("no axes answered"); jid = -1; return; }
            count = Math.min(axes.remaining(), CHANNELS);
            boolean changed = false;
            for (int i = 0; i < count; i++) {
                float v = axes.get(axes.position() + i);
                // A hair of movement is the device still being alive; the 0.35 below is a
                // channel being used for something. Two different questions, two thresholds.
                if (Math.abs(v - raw[i]) > 0.002f) changed = true;
                raw[i] = v;
                if (!everSeen[i]) { everSeen[i] = true; firstSeen[i] = raw[i]; }
                else if (Math.abs(raw[i] - firstSeen[i]) > 0.35f) moved[i] = true;
            }
            boolean[] was = buttons.clone();
            readButtons();
            for (int i = 0; i < buttonCount; i++) {
                if (buttons[i]) everPressed[i] = true;
                if (buttons[i] != was[i]) changed = true;
            }
            stamp(changed);
            usable = true;
        } catch (Throwable t) {
            // GLFW is not reachable from this thread or this build: keyboard flying still works.
            if (usable) Main.warn("radio: GLFW joystick read failed (" + t + "); keyboard only");
            if (jid >= 0) lost("read failed: " + t);
            usable = false;
            jid = -1;
        }
        calibrate();
        if (survey != null) survey.look(raw, buttons, System.nanoTime() / 1e9);
        catchBinding();
    }

    /** One reading arrived: note when, how fast they are arriving, and whether it was new. */
    private void stamp(boolean changed) {
        long now = System.nanoTime();
        if (prevSampleNs != 0) {
            double dt = (now - prevSampleNs) / 1e9;
            if (dt > 1e-6 && dt < 1) hz = hz == 0 ? 1 / dt : hz * 0.9 + (1 / dt) * 0.1;
        }
        prevSampleNs = now;
        lastSampleNs = now;
        if (changed) lastChangeNs = now;
    }

    /** How long ago the device last answered, in milliseconds; -1 when it never has. */
    public double sampleAgeMs() {
        return lastSampleNs == 0 ? -1 : (System.nanoTime() - lastSampleNs) / 1e6;
    }

    /** How long everything has been still, in milliseconds; -1 when nothing ever moved. */
    public double stillForMs() {
        return lastChangeNs == 0 ? -1 : (System.nanoTime() - lastChangeNs) / 1e6;
    }

    private void readButtons() throws Exception {
        Object b = mButtons.invoke(null, jid);
        if (!(b instanceof java.nio.ByteBuffer)) { buttonCount = 0; return; }
        java.nio.ByteBuffer bb = (java.nio.ByteBuffer) b;
        buttonCount = Math.min(bb.remaining(), BUTTONS);
        for (int i = 0; i < buttonCount; i++) buttons[i] = bb.get(bb.position() + i) != 0;
    }

    /** A button by its 1 based number, the way the settings and the OSD count them. */
    public boolean button(int oneBased) {
        int i = oneBased - 1;
        return i >= 0 && i < buttonCount && buttons[i];
    }

    /**
     * Pick a transmitter. With a gamepad plugged in as well, the first device found is often the
     * wrong one, so the choice goes to the device with the most axes, and anything that names
     * itself a gamepad loses unless nothing else is there. The settings can also name one outright.
     */
    private void find() throws Exception {
        jid = -1;
        name = "";
        if (forceJid >= 0) {
            if (present(forceJid)) {
                FloatBuffer axes = axesOf(forceJid);
                if (axes != null && axes.remaining() >= 2) { take(forceJid, axes.remaining()); return; }
            }
            Main.warn("radio: joystick " + forceJid + " asked for in the settings is not there");
            return;
        }
        String[] names = new String[MAX_JOY];
        int[] axesOn = new int[MAX_JOY];
        boolean list = !listed;                  // once per session, so the log shows the choice
        listed = true;
        for (int j = 0; j < MAX_JOY; j++) {
            if (!present(j)) continue;
            FloatBuffer axes = axesOf(j);
            if (axes == null || axes.remaining() < 4) continue;      // not a radio: 4 sticks minimum
            String n = nameOf(j);
            if (list) Main.info("joystick " + j + ": '" + n + "', " + axes.remaining() + " axes");
            names[j] = n;
            axesOn[j] = axes.remaining();
        }
        int best = choose(names, axesOn, wantDevice, held);
        if (best >= 0) take(best, axesOn[best]);
    }

    /** Which of these is the transmitter, or -1. Null is nothing there. */
    static int choose(String[] names, int[] axes, String want, String held) {
        int best = -1, bestScore = Integer.MIN_VALUE;
        for (int j = 0; j < names.length; j++) {
            if (names[j] == null || (!held.isEmpty() && !held.equals(names[j]))) continue;
            // vJoy answers with eight axes and nobody's hands on them.
            int score = axes[j] - (looksLikeGamepad(names[j]) ? 100 : 0) - (isVirtual(names[j]) ? 200 : 0);
            // The device the calibration was made on wins over everything else.
            if (!want.isEmpty() && want.equals(names[j])) score += 1000;
            if (score > bestScore) { bestScore = score; best = j; }
        }
        return best;
    }

    private static boolean isVirtual(String n) { return n.toLowerCase(Locale.ROOT).contains("vjoy"); }

    private void take(int j, int axes) {
        jid = j;
        name = nameOf(j);
        fresh = true;
        if (wantDevice.isEmpty() ? !isVirtual(name) : wantDevice.equals(name)) held = name;
        Main.info("radio: " + name + " on joystick " + j + ", " + axes + " channels");
        // The black box gets the device too: half the reports that read as "the sticks stopped
        // working" are a radio that was found a second time as a different device.
        if (!name.equals(lastDevice)) {
            lastDevice = name;
            Recorder.event(0, "DEVICE/found", name + ", joystick " + j + ", " + axes + " axes"
                    + (wantDevice.isEmpty() || wantDevice.equals(name)
                            ? "" : ", calibrated on '" + wantDevice + "'"));
        }
    }

    /** The device went away. Said once, with the reason, not once per frame. */
    private void lost(String why) {
        endSurvey();
        if (lastDevice.isEmpty()) return;
        Main.warn("radio: " + lastDevice + " gone (" + why + "); keyboard until it is back");
        Recorder.event(0, "DEVICE/lost", lastDevice + ", " + why);
        lastDevice = "";
    }

    private String nameOf(int j) {
        try {
            Object n = mName.invoke(null, j);
            return n == null ? ("joystick " + j) : n.toString();
        } catch (Throwable t) { return "joystick " + j; }
    }

    private static boolean looksLikeGamepad(String n) {
        String s = n.toLowerCase(Locale.ROOT);
        return s.contains("xbox") || s.contains("gamepad") || s.contains("dualshock")
            || s.contains("dualsense") || s.contains("playstation") || s.contains("steam")
            || s.contains("wireless controller") || s.contains("360");
    }

    // ---- calibration, the way a sim does it: centre everything, then sweep the ends.

    /** Take the centres right now: sticks centred, switches in the middle, throttle down. */
    public void centreNow() {
        for (int i = 0; i < count; i++) mid[i] = raw[i];
        if (chThrottle >= 0 && chThrottle < CHANNELS) {
            mid[chThrottle] = (min[chThrottle] + max[chThrottle]) * 0.5f;
        }
        Main.info("calibration: centres taken");
    }

    /** Start watching for the ends; sweep every stick and switch while it runs. */
    public void startEnds() {
        for (int i = 0; i < count; i++) { min[i] = raw[i]; max[i] = raw[i]; }
        calStage = CAL_ENDS;
        calUntil = System.currentTimeMillis() + 10000;
        Main.info("calibration: sweeping for the ends");
    }

    public void startCalibration() {
        if (jid < 0) { Main.info("calibration: no radio found"); return; }
        calStage = CAL_CENTRE;
        calUntil = System.currentTimeMillis() + 2500;
        Main.info("calibration: centre the sticks, throttle down");
    }

    public void cancelCalibration() { calStage = CAL_OFF; }

    private void calibrate() {
        if (calStage == CAL_OFF || jid < 0) return;
        long now = System.currentTimeMillis();
        if (calStage == CAL_CENTRE) {
            for (int i = 0; i < count; i++) mid[i] = raw[i];
            if (now >= calUntil) {
                for (int i = 0; i < count; i++) { min[i] = mid[i]; max[i] = mid[i]; }
                calStage = CAL_ENDS;
                calUntil = now + 8000;
                Main.info("calibration: now sweep every stick and switch to both ends");
            }
            return;
        }
        for (int i = 0; i < count; i++) {
            if (raw[i] < min[i]) min[i] = raw[i];
            if (raw[i] > max[i]) max[i] = raw[i];
        }
        if (now >= calUntil) finishEnds();
    }

    /**
     * The sweep is over: throw away the channels nothing is wired to and put the throttle's
     * centre in the middle of its travel.
     *
     * Package-private because this is where the arithmetic lives, and a test can run it without
     * a device plugged in - which is the only way to check that it survives a throttle channel
     * of -1 (a hand edited fpv-radio.cfg, which sane() turns into -1). It used to index the
     * arrays with that -1, inside poll(), inside the frame's own try: finishing a calibration
     * with a broken file put the drone away instead of saving anything.
     */
    void finishEnds() {
        for (int i = 0; i < count; i++) {
            if (max[i] - min[i] < 0.2f) { min[i] = -1; mid[i] = 0; max[i] = 1; }   // untouched
        }
        if (chThrottle >= 0 && chThrottle < CHANNELS) {
            mid[chThrottle] = (min[chThrottle] + max[chThrottle]) * 0.5f;
        }
        calStage = CAL_OFF;
        Main.info("calibration: done");
        Main.calibrationDone();
    }

    public int calSecondsLeft() {
        return calStage == CAL_OFF ? 0 : (int) Math.max(0, (calUntil - System.currentTimeMillis() + 999) / 1000);
    }

    // ---- channel to stick

    /** Channel as -1..1 around its calibrated centre. */
    /**
     * A channel number from the file, or -1 if the file is talking nonsense.
     *
     * fpv-radio.cfg is plain text, it is written while the game may be reading it, and people
     * edit it by hand. A number out of range used to go straight into chThrottle and come back
     * as an array index. The throw then landed outside the frame's own try/catch, so every
     * attempt to calibrate put the drone away; and in readSettings it threw halfway down, so
     * every setting below that line silently stopped being applied. The per-channel lines were
     * already checked this way - this is the same check on the ones that name a channel.
     */
    private static int sane(int channel) {
        return channel >= 0 && channel < CHANNELS ? channel : -1;
    }

    public double axis(int ch) {
        if (ch < 0 || ch >= CHANNELS) return 0;
        float v = raw[ch], c = mid[ch];
        double out;
        if (v >= c) {
            double span = max[ch] - c;
            out = span > 1e-4 ? (v - c) / span : 0;
        } else {
            double span = c - min[ch];
            out = span > 1e-4 ? (v - c) / span : 0;
        }
        if (out > 1) out = 1; else if (out < -1) out = -1;
        // A dead band around centre, as every radio has. Without it a stick that rests a percent
        // off centre is a standing command, and in acro a standing roll command simply rolls the
        // quad over on its own - which looks exactly like the drone leaning away by itself.
        double d = Math.abs(out);
        if (d <= deadband) return 0;
        out = Math.signum(out) * (d - deadband) / (1 - deadband);
        return reversed(ch) ? -out : out;
    }

    /** Stick travel around centre that counts as centre, 0..0.2. */
    public double deadband = 0.03;

    /** The calibration's direction, turned round again if the settings ask for it. */
    public boolean reversed(int ch) { return invert[ch] ^ flip[ch]; }

    /** Throttle channel as 0..1 over its whole travel. */
    public double throttle() {
        int ch = chThrottle;
        if (ch < 0 || ch >= CHANNELS) return 0;
        double span = max[ch] - min[ch];
        // A collapsed span means the calibration never finished (the radio was unplugged in the
        // middle of it). Idle is the only safe answer; reversing a zero would give full throttle.
        if (span <= 1e-4) return 0;
        double out = (raw[ch] - min[ch]) / span;
        if (out > 1) out = 1; else if (out < 0) out = 0;
        return reversed(ch) ? 1 - out : out;
    }

    /**
     * A two or three position switch: 0 low, 1 middle, 2 high.
     *
     * Measured over the whole travel, not around the calibrated centre. A switch rests at one of
     * its ends, and the centre step of the calibration records exactly where everything rests -
     * so for a switch the "centre" is an end, and anything measured against it loses a detent.
     * That cost us a flight: with the switch resting low, the three detents came out as middle,
     * high, high, angle mode was unreachable, and the drone flew acro while the pilot believed
     * it was levelling itself.
     */
    public int switchPos(int ch) {
        if (ch < 0 || ch >= CHANNELS) return 1;
        double span = max[ch] - min[ch];
        double u = span > 1e-4 ? (raw[ch] - min[ch]) / span : 0.5;      // 0..1 across the travel
        if (reversed(ch)) u = 1 - u;
        return u > 0.7 ? 2 : (u < 0.3 ? 0 : 1);
    }

    public boolean connected() { return jid >= 0; }

    /**
     * Whether it flies the drone, or the keys do. The one chosen by name or calibrated on flies at
     * once; anything else has to be touched first. vJoy answers with eight centred axes and nobody's
     * hands on them, and took the drone off the keyboard with the throttle stuck at half, so it
     * never armed (DVD 27.11.2026).
     */
    public boolean flies() {
        if (jid < 0) return false;
        if (!pick.isEmpty() || (!wantDevice.isEmpty() && wantDevice.equals(name))) return true;
        for (int i = 0; i < count; i++) if (moved[i]) return true;
        for (int i = 0; i < buttonCount; i++) if (everPressed[i]) return true;
        return false;
    }

    /**
     * Is there anywhere to read arming from? A radio in USB joystick mode often sends only the
     * four sticks as axes and its switches as buttons, so a channel that does not exist must not
     * be allowed to hold the drone disarmed forever.
     */
    public boolean hasArmSource() { return hasSource(armButton, chArm); }

    public boolean hasModeSource() { return hasSource(modeButton, chMode); }

    /** The switch that takes you into the drone and back out again. */
    public boolean hasToggleSource() { return hasSource(toggleButton, chToggle); }

    public boolean toggleOn() {
        return toggleButton > 0 ? button(toggleButton) : switchPos(chToggle) == 2;
    }

    /** Is there anywhere to read the release from? Nothing is bound to it by default. */
    public boolean hasDropSource() { return hasSource(dropButton, chDrop); }

    public boolean dropOn() {
        return dropButton > 0 ? button(dropButton) : switchPos(chDrop) == 2;
    }

    /** A button wins over a channel, as it does wherever the two are read. */
    static boolean sameSource(int btnA, int chA, int btnB, int chB) {
        if (btnA > 0 || btnB > 0) return btnA == btnB;
        return chA >= 0 && chA == chB;
    }

    /** Is there anywhere to read the charge's safety from? */
    public boolean hasPayloadSource() { return hasSource(payloadButton, chPayload); }

    /** True when the safety is off the charge, which is to say the charge is live. */
    public boolean payloadOn() {
        return payloadButton > 0 ? button(payloadButton) : switchPos(chPayload) == 2;
    }

    /** A switch counts only once it has been used, so the keyboard stays in charge until then. */
    private boolean hasSource(int button, int channel) {
        if (button > 0) return button <= buttonCount && everPressed[button - 1];
        return channel >= 0 && channel < count && moved[channel];
    }

    /** True when the arm source says armed. */
    public boolean armOn() {
        return armButton > 0 ? button(armButton) : switchPos(chArm) == 2;
    }

    /**
     * Where the flight mode source stands: 0 angle, 1 acro, 2 three dimensional.
     *
     * This is the bug behind "the mode switch does nothing". The mode was read straight off
     * switchPos(chMode), and a radio in USB joystick mode sends its switches as buttons - so
     * chMode is -1, switchPos answers its safe middle, and the drone sat in acro whatever the
     * switch did. A button has two states and gets the two modes a two state source can mean;
     * three dimensional has to be asked for by a real three position switch, because in it the
     * bottom of the throttle is full thrust the other way round.
     */
    public int modePos() {
        if (modeButton > 0) return button(modeButton) ? 1 : 0;
        return switchPos(chMode);
    }

    /** Raw channels for the on-screen calibration bars: "ch0,ch1,..." as sent, then the mapped ones. */
    public String report() {
        StringBuilder b = new StringBuilder();
        b.append(connected() ? name.replace(',', ' ') : "no radio").append(',');
        b.append(count).append(',').append(calStage).append(',').append(calSecondsLeft());
        for (int i = 0; i < count; i++) b.append(',').append(fmt(raw[i]));
        b.append(',');
        for (int i = 0; i < buttonCount; i++) b.append(buttons[i] ? '1' : '0');
        return b.toString();
    }

    static String fmt(double v) { return String.format(Locale.ROOT, "%.3f", v); }

    /**
     * The channels came from F10 or its file, and the settings page's numbers no longer move them.
     * The page's Mode stayed on 6 from long ago and took the Mode off channel 8 at every start, so
     * it had to be bound again in F10 each time (DVD 27.11.2026).
     */
    public boolean fromFile;

    public String save() {
        fromFile = true;
        StringBuilder b = new StringBuilder("# FPV drone radio calibration\n");
        b.append("device=").append(connected() ? name : wantDevice).append('\n');
        b.append("map=").append(chRoll).append(',').append(chPitch).append(',').append(chThrottle)
         .append(',').append(chYaw).append(',').append(chArm).append(',').append(chMode).append('\n');
        b.append("buttons=").append(armButton).append(',').append(modeButton)
         .append(',').append(toggleButton).append(',').append(dropButton)
         .append(',').append(payloadButton).append('\n');
        b.append("toggle=").append(chToggle).append('\n');
        // Read back by load() and, until now, never written: the camera tilt knob was bound in
        // the wizard, worked for that session, and was gone by the next start.
        b.append("tilt=").append(chTilt).append('\n');
        b.append("drop=").append(chDrop).append('\n');
        b.append("payload=").append(chPayload).append('\n');
        for (int i = 0; i < CHANNELS; i++) {
            b.append("ch").append(i).append('=').append(fmt(min[i])).append(',').append(fmt(mid[i]))
             .append(',').append(fmt(max[i])).append(',').append(invert[i]).append('\n');
        }
        return b.toString();
    }

    public void load(String text) {
        if (text == null) return;
        for (String line : text.split("\\R")) {
            line = line.trim();
            int eq = line.indexOf('=');
            if (line.startsWith("#") || eq <= 0) continue;
            String key = line.substring(0, eq), val = line.substring(eq + 1);
            String[] p = val.split(",");
            try {
                if (key.equals("map") && p.length >= 6) {
                    fromFile = true;
                    chRoll = sane(Integer.parseInt(p[0].trim()));
                    chPitch = sane(Integer.parseInt(p[1].trim()));
                    chThrottle = sane(Integer.parseInt(p[2].trim()));
                    chYaw = sane(Integer.parseInt(p[3].trim()));
                    chArm = sane(Integer.parseInt(p[4].trim()));
                    chMode = sane(Integer.parseInt(p[5].trim()));
                } else if (key.equals("buttons") && p.length >= 2) {
                    armButton = fileArmButton = Integer.parseInt(p[0].trim());
                    modeButton = fileModeButton = Integer.parseInt(p[1].trim());
                    if (p.length >= 3) toggleButton = fileToggleButton = Integer.parseInt(p[2].trim());
                    if (p.length >= 4) dropButton = fileDropButton = Integer.parseInt(p[3].trim());
                    if (p.length >= 5) payloadButton = filePayloadButton = Integer.parseInt(p[4].trim());
                } else if (key.equals("device")) {
                    wantDevice = val.trim();
                } else if (key.equals("toggle")) {
                    chToggle = sane(Integer.parseInt(val.trim()));
                } else if (key.equals("tilt")) {
                    chTilt = sane(Integer.parseInt(val.trim()));
                } else if (key.equals("drop")) {
                    chDrop = sane(Integer.parseInt(val.trim()));
                } else if (key.equals("payload")) {
                    chPayload = sane(Integer.parseInt(val.trim()));
                } else if (key.startsWith("ch") && p.length >= 4) {
                    int i = Integer.parseInt(key.substring(2).trim());
                    if (i < 0 || i >= CHANNELS) continue;
                    min[i] = Float.parseFloat(p[0].trim());
                    mid[i] = Float.parseFloat(p[1].trim());
                    max[i] = Float.parseFloat(p[2].trim());
                    invert[i] = Boolean.parseBoolean(p[3].trim());
                }
            } catch (RuntimeException e) {
                Main.warn("radio calibration: cannot read line " + line);
            }
        }
    }
}
