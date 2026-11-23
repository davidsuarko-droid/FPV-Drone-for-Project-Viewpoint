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
 * The input chain on its own: no device, no game, no window.
 *
 * Everything here is a mistake that has actually been made, and every one of them looked the
 * same from the goggles - "it does not react". A channel out of range, a switch that arrives as
 * a button, a direction reversed twice, a sweep that never happened. They are cheap to check
 * and expensive to find by flying.
 *
 * QuadTest owns the flight model and the switch detents; this one owns everything between the
 * device and the sticks the model is handed.
 */
public final class InputTest {
    private static int checks;

    public static void main(String[] args) {
        modeComesFromAButtonToo();
        axisIsNormalisedAroundItsCentre();
        directionIsAppliedOnce();
        throttleRunsFromItsOwnFloor();
        ratesAreBetaflightActual();
        aBrokenThrottleChannelDoesNotThrow();
        calibrationFileSurvivesNonsense();
        theSnapshotNamesEveryStep();
        theChecksFindTheUsualMistakes();
        disarmStopsTheMotorsInEveryMode();
        armCanBeBoundLikeAnythingElse();
        theBlackBoxRowMatchesItsHeader();
        thePayloadOnlyLogsWhenItChanges();
        swappingThePackChargesIt();
        puttingTheDroneAwayTakesTheFuseOff();
        System.out.println("InputTest: " + checks + " checks passed");
    }

    /**
     * Putting the drone away takes the fuse off and leaves the charge on.
     *
     * The charge staying is fair - you folded the drone up with the bomb still on it. A live
     * fuse staying is not: it would ride in the backpack and arm the next flight by itself,
     * and the rule for this is that arming a fuse is something you do on purpose. A crash is
     * different and already handled: there the whole charge is down there with the wreck.
     */
    private static void puttingTheDroneAwayTakesTheFuseOff() {
        Drone.payload(2);
        check("the fuse is live before", Drone.payload() == 2);
        Drone.land();
        check("put away: the charge is still on it", Drone.payload() == 1);
        Drone.land();
        check("and putting it away again changes nothing", Drone.payload() == 1);
        Drone.payload(0);
    }

    /**
     * Building a different pack on the bench gives you a charged one.
     *
     * Thrust goes as the square of the voltage - sag is (volts / hoverVolts)^2 - so six cells
     * holding three cells' worth of charge make a third of their thrust. Without this, the
     * strongest build on the bench flew like the weakest, and the bench reported that six cells
     * were worse than three. That is the one failure mode a bench must not have: it does not
     * crash, it lies, and it lies about the thing you built it to measure.
     */
    private static void swappingThePackChargesIt() {
        Quad q = new Quad();
        q.cells = 3;
        q.hoverVolts = 3 * 3.7;
        q.volts = q.fullVolts();
        q.mah = 400;
        StringBuilder bad = new StringBuilder();
        Predict.applySpec(q, Predict.parse("cells=6;capacity=1400;"), bad);
        q.hoverVolts = q.cells * 3.7;
        // Predict alone leaves the charge where it was: that is what Drone.applySpec has to fix.
        check("six cells now", q.cells == 6);
        check("and the raw spec left the old voltage behind", q.volts < q.fullVolts() * 0.75);

        // Through the drone, the way the bench builds, the pack comes up full and empty of use.
        Drone.applySpec("cells=6;capacity=1400;");
        check("the bench charges a swapped pack", near(Drone.quad.volts, Drone.quad.fullVolts()));
        check("and it has not been used yet", near(Drone.quad.mah, 0));
        // Changing nothing about the pack must not quietly refill it mid-flight.
        Drone.quad.mah = 500;
        double was = Drone.quad.mah;
        Drone.applySpec("twr=7.0;");
        check("a build that leaves the pack alone does not refill it", near(Drone.quad.mah, was));
    }

    /**
     * Setting the payload to what it already is writes nothing.
     *
     * It arrives from a key press today, so one call is one event. The moment it arrives from a
     * switch on the transmitter it will arrive every frame - a switch is read every frame - and
     * a black box that writes a row per frame is the one thing the brief rules out. The guard
     * belongs here rather than at the call site, where it has to be remembered.
     */
    private static void thePayloadOnlyLogsWhenItChanges() {
        java.nio.file.Path dir = null;
        try {
            dir = java.nio.file.Files.createTempDirectory("fpv-load");
            System.setProperty("user.home", dir.toString());
            Recorder.enabled(true);
            Drone.payload(0);
            for (int i = 0; i < 300; i++) Drone.payload(1);     // five seconds of a held switch
            Drone.payload(2);
            for (int i = 0; i < 300; i++) Drone.payload(2);
            Recorder.enabled(false);

            java.nio.file.Path csv;
            try (java.util.stream.Stream<java.nio.file.Path> walk =
                         java.nio.file.Files.walk(dir)) {
                csv = walk.filter(f -> f.getFileName().toString().endsWith(".csv"))
                        .findFirst().orElse(null);
            }
            long rows = csv == null ? -1 : java.nio.file.Files.readAllLines(csv).stream()
                    .filter(l -> l.contains("payload")).count();
            check("six hundred calls, two events: got " + rows, rows == 2);
            check("and the state is the last one asked for", Drone.payload() == 2);
            Drone.payload(0);
        } catch (java.io.IOException e) {
            throw new AssertionError("payload log: " + e);
        } finally {
            Recorder.enabled(false);
        }
    }

    /**
     * Every column in a black box row has a name at the top of the file.
     *
     * This has gone wrong before, and silently: four world fields arrive as one string with its
     * own commas, so a cleaner that turned commas into spaces left every row three columns short
     * of its header, and every reader of the file then found no rows at all. Adding the three
     * stick columns is exactly the same kind of change, so it gets exactly that check. The row
     * is written to a file in the scratch directory and read back, because that is the artefact
     * anyone debugging a flight actually opens.
     */
    private static void theBlackBoxRowMatchesItsHeader() {
        java.nio.file.Path dir = null;
        try {
            dir = java.nio.file.Files.createTempDirectory("fpv-box");
            System.setProperty("user.home", dir.toString());
            Recorder.enabled(true);
            Quad q = new Quad();
            q.armed = true;
            q.stickRoll = 0.4; q.stickPitch = -0.25; q.stickYaw = 0.1; q.throttle = 0.6;
            q.step(0.02);
            Recorder.row(1.0, q, 10700, 9100, 0, 1.0, 2, "3.0,0.0,1f,0.0", "ok");
            Recorder.enabled(false);

            java.nio.file.Path csv;
            try (java.util.stream.Stream<java.nio.file.Path> walk =
                         java.nio.file.Files.walk(dir)) {
                csv = walk.filter(f -> f.getFileName().toString().endsWith(".csv"))
                        .findFirst().orElse(null);
            }
            check("the black box wrote a file", csv != null);
            java.util.List<String> lines = java.nio.file.Files.readAllLines(csv);
            String header = lines.get(0);
            String row = lines.stream().filter(l -> l.startsWith("S,")).findFirst().orElse("");
            check("and a state row in it", !row.isEmpty());
            int names = header.split(",", -1).length;
            int fields = row.split(",", -1).length;
            check("one name per column: " + names + " names, " + fields + " fields",
                    names == fields);
            check("the sticks are named", header.contains("stickRoll,stickPitch,stickYaw"));
            // The pilot's own input has to survive into the file, or the recording cannot be
            // played back through the model.
            check("and the sticks are in the row", row.contains("40.000,-25.000,10.000"));
        } catch (java.io.IOException e) {
            throw new AssertionError("black box: " + e);
        } finally {
            Recorder.enabled(false);
        }
    }

    /**
     * Arm is bindable from the screen, like every other function.
     *
     * It was not, for a long time: chArm shipped on channel five and armButton only ever came
     * out of the calibration file, so whatever happened to sit on CH5 of a sixteen channel radio
     * was commanding the motors, and the pilot had no way to move it. That is the function a
     * pilot needs most - a disarm in the air is the emergency stop - so the screen has to reach
     * it. The row has to survive in bindings() too, or the screen cannot show what it is on.
     */
    private static void armCanBeBoundLikeAnythingElse() {
        Radio r = plain();
        r.chArm = 4;
        r.armButton = 0;

        r.startBinding(Radio.F_ARM);
        check("arm binding starts", r.binding == Radio.F_ARM);
        r.raw[6] = 0.9f;                                  // the pilot moves CH7
        r.catchBinding();
        check("arm took the channel that moved", r.chArm == 6);
        check("arm binding finished", r.binding == -1);

        r.buttonCount = 24;                               // CH9 and up arrive as buttons 1..24
        r.startBinding(Radio.F_ARM);
        r.buttons[11] = true;                             // and then a button instead
        r.catchBinding();
        check("arm took the button that was pressed", r.armButton == 12);
        check("a button clears the arm channel", r.chArm == -1);

        String[] rows = r.bindings().split(";", -1);
        check("bindings() carries a row per function, arm last", rows.length == 8);
        check("the arm row names its button", rows[7].split(",")[1].equals("12"));

        // Out of range must still be refused, or the screen could bind nothing to nothing.
        r.startBinding(8);
        check("there is no function eight", r.binding == -1);
    }

    /**
     * A disarmed quad makes no thrust and draws no current, in either mode.
     *
     * In angle and acro a zero stick already meant no thrust, so this was true by accident. In
     * 3D the centre of the stick is where the motors stop, so a zero stick is full reverse: a
     * "disarmed" quad used to drive itself at the ground at fifty metres a second while pulling
     * sixty amps. The screen says "disarm works in the air, the motors stop at once", and that
     * sentence has to be true in every mode, not in two of three.
     */
    private static void disarmStopsTheMotorsInEveryMode() {
        for (boolean threeD : new boolean[] { false, true }) {
            Quad q = new Quad();
            q.mode3D = threeD;
            q.armed = true;
            q.throttle = threeD ? 0.85 : 0.7;             // climbing in both cases
            for (int i = 0; i < 100; i++) q.step(0.01);
            final String where = threeD ? "3D" : "acro";
            check("climbing before the disarm in " + where, q.vel[2] > 1);
            check("drawing current before the disarm in " + where, q.amps > 1);

            q.armed = false;
            q.throttle = 0;
            q.step(0.01);
            check("no current the frame after a disarm in " + where, near(q.amps, 0, 1e-9));
            double before = q.vel[2];
            for (int i = 0; i < 100; i++) q.step(0.01);
            // A quad that stopped falls: gravity, plus the air pushing back on twenty metres a
            // second of climb, costs about fifteen. One that reversed instead loses seventy in
            // the same second and ends up going down faster than it ever went up. The gap
            // between the two is wide enough that a loose bound tells them apart.
            check("falls after a disarm in " + where + ", not driven down", q.vel[2] > before - 30);
            check("never goes down faster than it climbed in " + where, q.vel[2] > -20);
            check("still no current a second later in " + where, near(q.amps, 0, 1e-9));
        }
    }

    /** A radio with nothing wired up, so each check says what it means to set. */
    private static Radio plain() {
        Radio r = new Radio();
        r.count = 8;
        r.jid = 0;
        r.usable = true;
        r.name = "test radio";
        return r;
    }

    /**
     * The bug behind "the mode switch does nothing". In USB joystick mode EdgeTX sends switches
     * as buttons, so the mode channel is -1 and reading the mode off the channel answers the
     * safe middle for ever - acro, whatever the pilot flicks.
     */
    private static void modeComesFromAButtonToo() {
        Radio r = plain();
        r.chMode = -1;
        r.modeButton = 3;
        r.buttonCount = 8;
        r.everPressed[2] = true;              // it has been pressed once, so it counts
        r.buttons[2] = false;
        check("a mode button released is angle, got " + r.modePos(), r.modePos() == 0);
        r.buttons[2] = true;
        check("a mode button pressed is acro, got " + r.modePos(), r.modePos() == 1);
        check("a button is a live mode source", r.hasModeSource());

        // Three dimensional mode has to come from a real three position switch: on a button
        // there is no third place to put it, and the bottom of the throttle is full reverse.
        check("a button never asks for 3D", r.modePos() != 2);

        Radio ch = plain();
        ch.chMode = 5;
        ch.min[5] = -1; ch.max[5] = 1; ch.mid[5] = -1;
        ch.moved[5] = true;
        ch.raw[5] = 1;
        check("a three position switch still reads its top detent, got " + ch.modePos(),
                ch.modePos() == 2);
        ch.raw[5] = -1;
        check("and its bottom one, got " + ch.modePos(), ch.modePos() == 0);
    }

    /** Raw to -1..1 around the centre the calibration took, dead band taken off the middle. */
    private static void axisIsNormalisedAroundItsCentre() {
        Radio r = plain();
        int c = 1;
        r.chRoll = c;
        r.min[c] = -0.8f; r.mid[c] = 0.1f; r.max[c] = 0.6f;   // off centre travel, as radios are
        r.deadband = 0.05;

        r.raw[c] = 0.6f;
        check("full one way is 1, got " + f(r.axis(c)), near(r.axis(c), 1));
        r.raw[c] = -0.8f;
        check("full the other way is -1, got " + f(r.axis(c)), near(r.axis(c), -1));
        r.raw[c] = 0.1f;
        check("resting at the calibrated centre is 0, got " + f(r.axis(c)), r.axis(c) == 0);
        r.raw[c] = 0.11f;
        check("inside the dead band is still 0, got " + f(r.axis(c)), r.axis(c) == 0);
        r.raw[c] = 2f;
        check("past the calibrated end is clamped to 1, got " + f(r.axis(c)), near(r.axis(c), 1));
        check("a channel that does not exist is 0, not an exception", r.axis(-1) == 0);
        check("and neither is one past the end", r.axis(99) == 0);

        // Half travel one way reads about a half: the dead band is taken off the middle and the
        // rest is stretched back out, so the ends still reach 1.
        r.raw[c] = (float) (0.1 + 0.5 * 0.5);
        double half = r.axis(c);
        check("half the travel is about a half, got " + f(half), half > 0.4 && half < 0.6);
    }

    /**
     * Two layers of direction - the calibration's and the settings page's - and they are
     * exclusive-or'd. Both on is not reversed at all, which is exactly how the reverse button
     * came to look broken. The behaviour is deliberate; what it must not do is apply twice.
     */
    private static void directionIsAppliedOnce() {
        Radio r = plain();
        int c = 2;
        r.min[c] = -1; r.mid[c] = 0; r.max[c] = 1;
        r.raw[c] = 1;
        check("plain: reads 1", near(r.axis(c), 1));
        r.invert[c] = true;
        check("reversed by the calibration: reads -1", near(r.axis(c), -1));
        r.flip[c] = true;
        check("reversed again by the settings: reads 1 again", near(r.axis(c), 1));
        check("and reversed() says so", !r.reversed(c));
    }

    /** The throttle is not a centred axis: it runs 0..1 over its whole travel. */
    private static void throttleRunsFromItsOwnFloor() {
        Radio r = plain();
        int c = 2;
        r.chThrottle = c;
        r.min[c] = -1; r.mid[c] = 0; r.max[c] = 1;
        r.raw[c] = -1;
        check("stick down is 0, got " + f(r.throttle()), near(r.throttle(), 0));
        r.raw[c] = 0;
        check("stick in the middle is a half, got " + f(r.throttle()), near(r.throttle(), 0.5));
        r.raw[c] = 1;
        check("stick up is 1, got " + f(r.throttle()), near(r.throttle(), 1));
        r.invert[c] = true;
        r.raw[c] = -1;
        check("reversed, stick down is full, got " + f(r.throttle()), near(r.throttle(), 1));
        Radio unbound = plain();
        unbound.chThrottle = -1;
        check("an unbound throttle is idle, not an exception", unbound.throttle() == 0);
    }

    /**
     * Betaflight's actual rates, against numbers worked out from the published formula rather
     * than from this code: angleRate = s*centre + (max-centre) * |s|*(s^5*expo + s*(1-expo)).
     * With the defaults (700 deg/s, centre 210, expo 0.57) half stick is 162.0 deg/s.
     */
    private static void ratesAreBetaflightActual() {
        Quad q = new Quad();
        q.rateRoll = 700; q.centreSens = 210; q.expo = 0.57;

        double full = Math.toDegrees(q.rateFor(1, q.rateRoll));
        check("full stick is the max rate, got " + f(full), near(full, 700, 0.01));
        double half = Math.toDegrees(q.rateFor(0.5, q.rateRoll));
        check("half stick is 162.0 deg/s, got " + f(half), near(half, 162.04, 0.05));
        check("centre stick is still", q.rateFor(0, q.rateRoll) == 0);
        double back = Math.toDegrees(q.rateFor(-0.5, q.rateRoll));
        check("the curve is odd: -0.5 mirrors 0.5, got " + f(back), near(back, -162.04, 0.05));
        // The curve leaves centre at the centre sensitivity and bends up from there, so the
        // slope has to be read very near zero: at a hundredth of a stick it is already 212.
        double tiny = Math.toDegrees(q.rateFor(0.001, q.rateRoll));
        check("the slope at centre is the centre sensitivity, got " + f(tiny / 0.001),
                near(tiny / 0.001, 210, 0.5));
        double over = Math.toDegrees(q.rateFor(1.7, q.rateRoll));
        check("a stick past its end is clamped, got " + f(over), near(over, 700, 0.01));

        // Monotonic: no part of the travel where pushing further turns less.
        double last = -1e9;
        boolean rises = true;
        for (double s = -1; s <= 1.0001; s += 0.01) {
            double v = q.rateFor(s, q.rateRoll);
            if (v < last - 1e-9) rises = false;
            last = v;
        }
        check("the whole travel rises", rises);
    }

    /** A calibration finished with a nonsense throttle channel used to land the drone. */
    private static void aBrokenThrottleChannelDoesNotThrow() {
        Radio r = plain();
        r.chThrottle = -1;
        r.startEnds();
        r.finishEnds();
        check("finishing a sweep with no throttle channel is survivable", r.calStage == Radio.CAL_OFF);

        Radio ok = plain();
        ok.chThrottle = 2;
        ok.startEnds();
        ok.min[2] = -1; ok.max[2] = 1;
        ok.finishEnds();
        check("the throttle's centre goes to the middle of its travel, got " + f(ok.mid[2]),
                near(ok.mid[2], 0));
    }

    /** The file is plain text and people edit it. A channel number out of range must not stick. */
    private static void calibrationFileSurvivesNonsense() {
        Radio r = plain();
        r.load("map=99,-7,abc,3,4,5\nbuttons=2,3,4\ntoggle=250\ntilt=6\nch0=-1,0,1,false\n");
        check("a channel past the end becomes none, got " + r.chRoll, r.chRoll == -1);
        check("a negative channel becomes none, got " + r.chPitch, r.chPitch == -1);
        check("a channel that is not a number is left alone, got " + r.chThrottle,
                r.chThrottle == 2);
        check("the good ones are read, got " + r.chYaw, r.chYaw == 3);
        check("buttons are read", r.armButton == 2 && r.modeButton == 3 && r.toggleButton == 4);
        check("a nonsense toggle channel becomes none, got " + r.chToggle, r.chToggle == -1);
        check("the camera knob is read, got " + r.chTilt, r.chTilt == 6);

        // What is written must read back the same way, or a saved session comes back wrong.
        Radio again = new Radio();
        again.load(r.save());
        check("saved and loaded again gives the same map",
                again.chYaw == r.chYaw && again.chTilt == r.chTilt
                && again.armButton == r.armButton && again.chToggle == r.chToggle);
    }

    /** The snapshot is the contract a screen will read: every step of the chain is in it. */
    private static void theSnapshotNamesEveryStep() {
        Drone.radio.name = "rad;io=weird|name";       // our own separators, in a device name
        Drone.radio.jid = 0;
        Drone.radio.count = 8;
        String s = Diag.snapshot();
        for (String key : new String[]{ "v=", "ctx=", "dev=", "pollHz=", "sampleAgeMs=",
                "thr.ch=", "thr.out=", "roll.raw=", "roll.inv=", "roll.out=", "src.arm=",
                "src.mode=", "modePos=", "armed=", "mode=", "input=", "cmdRollDps=",
                "actRollDps=", "rates=", "block=" }) {
            check("the snapshot has " + key, s.contains(key));
        }
        check("a device name cannot break the line apart",
                !s.contains("rad;io") && !s.contains("io=weird") && !s.contains("weird|name"));
        check("every pair is a pair", everyPairIsAPair(s));
        check("not flying is said plainly, not left blank", s.contains("block=the drone is put away"));
    }

    private static boolean everyPairIsAPair(String snapshot) {
        for (String pair : snapshot.split(";")) {
            if (pair.isEmpty()) continue;
            int eq = pair.indexOf('=');
            if (eq <= 0 || pair.indexOf('=', eq + 1) >= 0) return false;
        }
        return true;
    }

    /** The checks have to name the mistake, not just say something is wrong. */
    private static void theChecksFindTheUsualMistakes() {
        Radio r = Drone.radio;
        r.jid = -1;
        r.usable = true;
        check("no device is reported as such", Diag.checks().contains("NO_DEVICE"));

        r.jid = 0;
        r.name = "test radio";
        r.count = 8;
        r.buttonCount = 0;
        r.lastSampleNs = System.nanoTime();
        r.defaults();
        r.chRoll = 0; r.chPitch = 0;                  // the same channel twice
        r.chThrottle = 2; r.chYaw = 3;
        r.min[2] = 0.5f; r.max[2] = 0.5f;             // a sweep that never happened
        r.invert[3] = true; r.flip[3] = true;         // reversed twice
        r.deadband = 0.18;                            // most of the stick
        String problems = Diag.checks();
        for (String code : new String[]{ "SAME_CHANNEL", "SPAN_COLLAPSED", "REVERSED_TWICE",
                "DEADBAND_BIG", "NO_BUTTONS" }) {
            check("the checks find " + code, problems.contains(code));
        }
        check("every problem has all five fields", everyProblemHasFiveFields(problems));

        // A channel the calibration names but the device does not have: the calibration came
        // from a radio with more channels, and that axis is simply never going to move.
        r.chYaw = 12;
        check("a channel past the device's own is caught",
                Diag.checks().contains("AXIS_OFF_DEVICE"));

        // And a sane setup is quiet about all of it.
        sane();
        String quiet = Diag.checks();
        for (String code : new String[]{ "SAME_CHANNEL", "SPAN_COLLAPSED", "REVERSED_TWICE",
                "DEADBAND_BIG", "NO_DEVICE", "NO_BUTTONS" }) {
            check("a sane setup does not report " + code, !quiet.contains(code));
        }
    }

    /** The checks read the one radio the drone flies on, so a case has to be put there. */
    private static void sane() {
        Radio r = Drone.radio;
        r.defaults();
        r.jid = 0; r.usable = true; r.count = 8; r.buttonCount = 8;
        r.lastSampleNs = System.nanoTime();
        r.chRoll = 0; r.chPitch = 1; r.chThrottle = 2; r.chYaw = 3;
        r.chTilt = -1;
        r.deadband = 0.03;
        r.name = "test radio";
        r.wantDevice = "";
    }

    private static boolean everyProblemHasFiveFields(String problems) {
        for (String line : problems.split("\n")) {
            if (line.isEmpty()) continue;
            if (line.split("\\|", -1).length != 5) return false;
        }
        return true;
    }

    private static boolean near(double a, double b) { return near(a, b, 1e-6); }

    private static boolean near(double a, double b, double eps) { return Math.abs(a - b) <= eps; }

    private static String f(double v) { return String.format(java.util.Locale.ROOT, "%.3f", v); }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what);
        System.out.println("  ok: " + what);
    }

    private InputTest() {}
}
