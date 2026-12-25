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

    public static void main(String[] args) throws Exception {
        modeComesFromAButtonToo();
        axisIsNormalisedAroundItsCentre();
        directionIsAppliedOnce();
        throttleRunsFromItsOwnFloor();
        ratesAreBetaflightActual();
        rateKindsAndProfiles();
        aBrokenThrottleChannelDoesNotThrow();
        calibrationFileSurvivesNonsense();
        theSnapshotNamesEveryStep();
        theChecksFindTheUsualMistakes();
        disarmStopsTheMotorsInEveryMode();
        armCanBeBoundLikeAnythingElse();
        theBlackBoxRowMatchesItsHeader();
        thePayloadOnlyLogsWhenItChanges();
        theLastFiveFlightsAreKept();
        swappingThePackChargesIt();
        puttingTheDroneAwayTakesTheFuseOff();
        theReleaseNeedsTheSafetyOff();
        theLatchIsDeadOnTheGround();
        oneSwitchForAllOfIt();
        oneFlickIsOneCommand();
        theRadioThatCameBack();
        theDeviceChosen();
        anUntouchedDeviceDoesNotFly();
        theFileBeatsThePage();
        whatTheDroneSees();
        offTheHand();
        theKeyboardTrigger();
        cars();
        whatIsTapedOnGoesUp();
        anyRadioIsLaidOut();
        twoFunctionsOnOneSwitch();
        aFunctionCanBeTakenOff();
        comingBackDoesNotMoveIt();
        legsStandOnTheFloor();
        System.out.println("InputTest: " + checks + " checks passed");
    }

    /**
     * Putting the drone away puts the release back on safety and leaves the charge on.
     *
     * The charge staying is fair - you folded the drone up with the bomb still on it. A release
     * left live is not: it would ride in the backpack one knock away from dropping. A crash is
     * different and already handled - there the whole charge is down there with the wreck.
     */
    private static void puttingTheDroneAwayTakesTheFuseOff() {
        Drone.payload(2);
        check("the release is off its safety before", Drone.payload() == 2);
        Drone.land();
        check("put away: safety back on, charge still hanging", Drone.payload() == 1);
        Drone.land();
        check("and putting it away again changes nothing", Drone.payload() == 1);
        Drone.payload(0);
    }

    private static void theLatchIsDeadOnTheGround() throws Exception {
        Drone.armNear = 0;                                  // both safeties already satisfied,
        Drone.land();
        java.lang.reflect.Field f = Drone.class.getDeclaredField("flightSeconds");
        f.setAccessible(true);                              // as after a real flight
        f.setDouble(null, 60);
        Drone.payload(1);
        Drone.payloadLatch(true);
        check("a latch left up does nothing on the ground", Drone.payload() == 1);
        Drone.launch(100, 100, 0, 0);
        Drone.payloadLatch(true);
        check("and a flight that begins with it up begins safe", Drone.payload() == 1);
        Drone.payload(2);
        Drone.payloadLatch(false);
        check("latch down is safe, at once", Drone.payload() == 1);
        Drone.payloadLatch(true);
        check("and only a flick up in the air makes it live", Drone.payload() == 2);
        Drone.payload(2);
        Drone.land();
        Drone.payloadLatch(true);
        check("landing with the latch up stays safe", Drone.payload() == 1);
        Drone.payload(0);
        Drone.armNear = 1;
    }

    /**
     * The floor item stands on whatever of it reaches lowest: a Delivery's legs, not a 5"'s
     * belly (05.12.2026: "the legs get stuck in the ground").
     */
    private static void legsStandOnTheFloor() {
        String was = Airframe.frame;
        Drone.launch(100, 200, 0, 0);
        Drone.quad.q = new double[] { 1, 0, 0, 0 };
        Drone.land();
        Airframe.frame = "bleatley";
        double five = Drone.itemLift() * Drone.LEVEL_M;
        Airframe.frame = "delivery7";
        double seven = Drone.itemLift() * Drone.LEVEL_M;
        Airframe.frame = was;
        Drone.pickedUp();
        // Legs 8.5 cm down against the 5"'s 0.95 cm, on an item drawn at 0.9 times 1.5.
        check("a Delivery on the floor stands on its legs, 10 cm higher than a 5\": " + f(five) + " " + f(seven),
                near(seven - five, (0.085 - 0.0095) * 0.9 * 1.5, 0.002));
    }

    private static void comingBackDoesNotMoveIt() {
        Drone.launch(100, 200, 1, 90);
        Drone.quad.pos[0] = 3.4; Drone.quad.pos[1] = -2.2; Drone.quad.pos[2] = 3.1;
        double x = 103.4, y = 202.2, alt = Drone.LEVEL_M + 3.1;
        Drone.quad.q = new double[] { 0.6, 0.8, 0, 0 };
        Drone.quad.mah = 321;
        Drone.land();
        Drone.resume();
        check("it lies as it fell and flies from there as it lay", Math.abs(Drone.quad.q[1] - 0.8) < 1e-9);
        check("the drone is where it was left",
                Math.abs(Drone.droneSquareX() - x) < 1e-6 && Math.abs(Drone.droneSquareY() - y) < 1e-6);
        double now = (Drone.homeLevel() * Drone.LEVEL_M) + Drone.droneUpM();
        check("and at the height it was left, " + now + " against " + alt, Math.abs(now - alt) < 1e-6);
        Drone.land();

        // Picked up, it is not there to be flown from there: it goes up from the pilot, as it is.
        Drone.pickedUp();
        check("picked up, it lies nowhere", Drone.parkedAt().isEmpty());
        Drone.resume();
        check("and cannot be flown from where it lay", !Drone.flying());
        Drone.launch(50, 60, 0, 0);
        check("it goes up from the pilot with the pack it had, " + Drone.quad.mah,
                Drone.droneSquareX() == 50 && Drone.quad.mah == 321);
        Drone.land();
        Drone.pickedUp();
        Drone.launch(50, 60, 0, 0);

        Drone.land();

        // What goes with the item is the whole drone, and another world knows nothing of it.
        Drone.choose(4);
        Drone.payload(1);
        Drone.quad.wet = 0.25;
        String kept = Drone.state(), at = Drone.parkedAt();
        Drone.forget();
        check("another world: nothing lies there and nothing hangs", Drone.parkedAt().isEmpty() && Drone.payload() == 0);
        Drone.quad.reset(0, 0, 0, 0);
        Drone.lieAt(kept);
        check("out of the item it lies where it lay: " + at + " and " + Drone.parkedAt(), Drone.parkedAt().equals(at));
        check("with the pack and the water it had, and what hung there", near(Drone.quad.mah, 321)
                && near(Drone.quad.wet, 0.25) && Drone.payload() == 1 && Drone.charge.kind == 4);
        Drone.carry("");
        Drone.launch(50, 60, 0, 0);
        check("one that has never flown starts with a full pack", near(Drone.quad.mah, 0));
        Drone.land();
        Drone.carry(kept);
        Drone.launch(50, 60, 0, 0);
        check("and one that has, with its own", near(Drone.quad.mah, 321));
        Drone.land();
        Drone.lieAt(kept, 500.5, 600.5, 2);
        check("somebody put it down elsewhere: " + Drone.parkedAt(), Drone.parkedAt().startsWith("500.500,600.500,2,"));
        check("and it is still itself", near(Drone.quad.mah, 321));
        for (String bad : new String[] { "", "null", "1;2;3", kept.replace(';', ','), kept.replaceFirst("[^;]*;", "x;"), kept.replaceFirst("[^;]*;", "NaN;") }) {
            Drone.carry(bad);
            Drone.lieAt(bad);
            check("rubbish in the item is a drone that has never flown: " + bad, Drone.parkedAt().isEmpty());
        }
        Drone.payload(0);
        Drone.choose(1);
        Drone.carry(kept);
        Drone.payload(0);
        Drone.launch(50, 60, 0, 0);

        // Out of the goggles in the air: not yet, motors off. Asked twice: now.
        Drone.quad.armed = true;
        Drone.leave();
        check("in the air the motors stop and the goggles stay", Drone.flying() && !Drone.quad.armed);
        Drone.leave();
        check("asked again, they come off", !Drone.flying());
        theItemLiesAsTheDroneLay();
        aLiveOneFlownIntoAWallIsGone();
        everyKindDoesItsOwn();
        snowIsSoft();
    }

    private static void snowIsSoft() {
        Snow s = new Snow();
        s.depth = 0.8;
        check("over it there is only the ground", s.holds(0, 1.0, 5) == 0 && !s.in());
        double gently = s.holds(0, 0.75, 0.3);
        check("set down gently it lies near the top, " + gently, gently > 0.6 && gently < 0.75 && s.in());
        check("and stays there, not deeper every frame", s.holds(0, 0.70, 0) == gently);
        check("taken off it starts again", s.holds(0, 0.9, 4) == 0 && !s.in());
        double hard = s.holds(0, 0.75, 8);
        check("dropped from a height it goes in, " + hard, hard < gently - 0.3 && hard >= 0);
        s.forget();
        check("and never through the ground", s.holds(0, 0.1, 90) == 0);
        s.depth = 0.01;
        check("a dusting is ground", s.holds(0, 0.005, 1) == 0 && !s.in());
        check("in it, it does not slide", s.keeps(0.1) == 1);
        s.depth = 0.5;
        s.holds(0, 0.2, 1);
        check("or slides very little, " + s.keeps(0.5), s.keeps(0.5) < 0.1);

        Drone.launch(50, 60, 0, 0);
        Drone.beep();
        check("in the air there is nothing to find", Drone.takeBeep().isEmpty());
        Drone.land();
        Drone.beep();
        check("lying, it says where, once: ", Drone.takeBeep().startsWith("50.000,60.000,") && Drone.takeBeep().isEmpty());
        Drone.pickedUp();
        Drone.beep();
        check("in the bag, it does not", Drone.takeBeep().isEmpty());
        Drone.launch(50, 60, 0, 0);
        Drone.land();
        Drone.pickedUp();
    }

    /** A charge's clock run for so many seconds: how often it went off, and how often it rang. */
    private static int[] run(Payload p, double seconds) {
        int off = 0, rang = 0;
        for (double t = 0; t < seconds; t += 0.05) {
            int what = p.step(0.05);
            if (what == Payload.GOES_OFF) off++;
            if (what == Payload.RING) rang++;
        }
        return new int[] { off, rang };
    }

    private static void everyKindDoesItsOwn() {
        Payload p = new Payload();
        p.hang(1);
        p.live();
        check("a pipe bomb has no clock and waits for a knock", run(p, 60)[0] == 0 && p.knocked());
        p.hang(4);
        check("a Molotov nobody lit does nothing, knocked or not", run(p, 60)[0] == 0 && !p.knocked());
        p.live();
        check("lit, a knock breaks it", p.lit() && p.knocked());
        check("and it goes off by itself in fifteen seconds, once", run(p, 14)[0] == 0 && run(p, 60)[0] == 1);
        p.hang(5);
        p.live();
        check("a firecracker cares for its fuse and not for knocks", !p.knocked() && run(p, 10)[0] == 1);
        p.hang(8);
        check("an alarm nobody switched on is quiet", run(p, 120)[1] == 0 && !p.lit() && !p.knocked());
        p.live();
        int[] rang = run(p, 120);
        check("rings for a minute and does not go off, " + rang[1] + " rings", rang[0] == 0 && rang[1] > 55 && rang[1] < 65);

        // The clock goes with it.
        Payload away = new Payload();
        p.hang(4);
        p.live();
        run(p, 5);
        away.take(p);
        check("let go, it burns on where it goes: " + away.fuse, p.kind == 0 && away.kind == 4 && Math.abs(away.fuse - 10) < 0.2);

        // Lit aboard and not let go.
        Drone.takeBooms();
        Drone.pilot(50, 60, 0, 0);
        Drone.choose(4);
        Drone.bomber();
        Drone.dropOrLight();
        check("the bench's one control lights it first", Drone.payload() == 2 && Drone.charge.lit());
        Drone.payload(1);
        check("and it cannot be put out", Drone.payload() == 2);
        Drone.dropOrLight();
        check("and lets it go second", Drone.payload() == 0 && Drone.loose.kind == 4 && Drone.charge.kind == 0);
        Drone.land();
        Drone.pickedUp();
        Drone.loose.clear();
        Drone.choose(1);

        // What it weighs is what the motors have left over.
        Quad light = new Quad(), laden = new Quad();
        for (Quad q : new Quad[] { light, laden }) { q.reset(0, 0, 50, 0); q.armed = true; q.throttle = 0.8; }
        laden.loadKg = Payload.of(1).weight() * Payload.KG;
        for (int i = 0; i < 60; i++) { light.step(1 / 60.0); laden.step(1 / 60.0); }
        check("with a pipe bomb on it climbs slower and still climbs: " + light.vel[2] + " against " + laden.vel[2],
                laden.vel[2] > 0.5 && light.vel[2] > laden.vel[2] + 2);
        // And sideways, where gravity has no say: the same push, more to push.
        Quad a = new Quad(), b = new Quad();
        for (Quad q : new Quad[] { a, b }) { q.reset(0, 0, 50, 0); q.armed = true; q.throttle = 0.6; q.q = new double[] { Math.cos(0.2), 0, Math.sin(0.2), 0 }; }
        b.loadKg = 0.65;
        for (int i = 0; i < 20; i++) { a.step(1 / 60.0); b.step(1 / 60.0); }
        check("twice the weight is half the push sideways: " + a.vel[0] + " against " + b.vel[0],
                b.vel[0] > a.vel[0] * 0.4 && b.vel[0] < a.vel[0] * 0.62);
    }

    private static void aLiveOneFlownIntoAWallIsGone() {
        Drone.takeBooms();
        Drone.pilot(50, 60, 0, 0);
        for (int live = 0; live < 2; live++) {
            Drone.bomber();
            check("the bench sends one up with a Payload on it", Drone.flying() && Drone.payload() == 1);
            if (live == 1) Drone.payload(2);
            String none = "0000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000";
            // Blocked along the north side of the drone's own square: the middle of twenty-five.
            String wall = none.substring(0, 48) + "08" + none.substring(50);
            Drone.worldFacts(50, 60, "00".repeat(25), "0,".repeat(24) + "0", wall);
            Drone.ruleOnWhatWasSeen(0.3, 0.3);
            Drone.quad.pos[0] = 0.5; Drone.quad.pos[1] = -0.5;
            Drone.quad.vel[1] = 0;
            Drone.walls();
            Drone.quad.pos[1] = 0.2;
            Drone.quad.vel[1] = 12;                                     // north, into it
            Drone.walls();
            String said = Drone.takeBooms();
            if (live == 0) {
                check("safe, it is a bump", said.isEmpty() && Drone.payload() == 1);
                Drone.land();
                Drone.pickedUp();
            } else {
                check("live, it goes off where it hit: " + said, said.startsWith("50.5") && said.endsWith(";"));
                check("once", Drone.takeBooms().isEmpty() && Drone.payload() == 0);
                Drone.leave();
                check("and leaves nothing on the floor", !Drone.flying() && Drone.parkedAt().isEmpty());
            }
        }
        Drone.payload(0);
    }

    /** The three turns put together again the way Viewpoint does, against the drone's own axes. */
    private static void theItemLiesAsTheDroneLay() {
        java.util.Random r = new java.util.Random(4);
        double worst = 0;
        for (int n = 0; n < 2000; n++) {
            Quad quad = new Quad();
            if (n < 8) {
                quad.reset(0, 0, 0, n * 45);                      // east, west and the rest, level
            } else {
                double[] q = new double[4];
                double len = 0;
                for (int i = 0; i < 4; i++) { q[i] = r.nextGaussian(); len += q[i] * q[i]; }
                for (int i = 0; i < 4; i++) q[i] /= Math.sqrt(len);
                quad.q = q;
            }
            double[] t = Drone.itemTurn(quad.q);
            double a = Math.toRadians(t[0]), b = Math.toRadians(t[1]), c = Math.toRadians(t[2]);
            double[][] m = times(times(
                    new double[][] { { 1, 0, 0 }, { 0, Math.cos(a), -Math.sin(a) }, { 0, Math.sin(a), Math.cos(a) } },
                    new double[][] { { Math.cos(b), 0, Math.sin(b) }, { 0, 1, 0 }, { -Math.sin(b), 0, Math.cos(b) } }),
                    new double[][] { { Math.cos(c), -Math.sin(c), 0 }, { Math.sin(c), Math.cos(c), 0 }, { 0, 0, 1 } });
            double[] nose = quad.bodyAxis(0), left = quad.bodyAxis(1), up = quad.bodyAxis(2);
            // East, up, north against right, up, nose.
            double[][] want = { { -left[0], up[0], nose[0] }, { -left[2], up[2], nose[2] }, { -left[1], up[1], nose[1] } };
            for (int i = 0; i < 3; i++) for (int k = 0; k < 3; k++) worst = Math.max(worst, Math.abs(m[i][k] - want[i][k]));
        }
        check("the item on the floor lies as the drone lay, off by " + worst, worst < 0.03);
        Quad east = new Quad();
        east.reset(0, 0, 0, 0);
        check("level and facing east is a quarter turn from north", Math.abs(Drone.itemTurn(east.q)[1] - 90) < 0.1);
    }

    private static double[][] times(double[][] a, double[][] b) {
        double[][] o = new double[3][3];
        for (int i = 0; i < 3; i++) for (int k = 0; k < 3; k++) for (int j = 0; j < 3; j++) o[i][k] += a[i][j] * b[j][k];
        return o;
    }

    private static void aFunctionCanBeTakenOff() {
        Radio r = new Radio();
        r.chPayload = 6; r.payloadButton = 2;
        r.startBinding(Radio.F_PAYLOAD);
        r.unbind(Radio.F_PAYLOAD);
        check("taken off, it is on nothing and nobody is waiting",
                r.chPayload == -1 && r.payloadButton == 0 && r.binding == -1);
        check("and has no source to read", !r.hasPayloadSource());
        Radio again = new Radio();
        again.load(r.save());
        check("a function taken off stays off after a restart", again.chPayload == -1);
        r.unbind(Radio.F_THROTTLE);
        check("a stick cannot be taken off", r.chThrottle >= 0);
    }

    private static void twoFunctionsOnOneSwitch() {
        check("one channel twice is one source", Radio.sameSource(0, 6, 0, 6));
        check("two channels are two", !Radio.sameSource(0, 6, 0, 7));
        check("unbound twice is not a clash", !Radio.sameSource(0, -1, 0, -1));
        check("one button twice is one source", Radio.sameSource(3, -1, 3, 6));
        check("a button and a channel are two", !Radio.sameSource(3, 6, 0, 6));
    }

    /** The widths are the ones measured in the pilot's log: 0.10 to 0.23 s of a finger. */
    private static void oneFlickIsOneCommand() {
        Drone.flick(true, 0);                               // wherever it was resting
        int n = 0;
        for (double t : new double[] { 10, 50, 90 }) {
            if (Drone.flick(false, t)) n++;
            if (Drone.flick(true, t + 0.17)) n++;
        }
        check("three presses of a button are three commands, got " + n, n == 3);
        n = 0;
        if (Drone.flick(false, 200)) n++;
        if (Drone.flick(true, 260)) n++;
        check("and a latch acts on each flick, got " + n, n == 2);
    }

    /** One go at a radio: each thing is "at, value, seconds" in a row, the rest staying where it was. */
    private static Survey flicked(int channels, int pressable, double[]... moves) {
        float[] raw = new float[channels];
        boolean[] pressed = new boolean[pressable];
        java.util.Arrays.fill(raw, -1);
        for (int i = 0; i < 4; i++) raw[i] = 0;
        double[] now = { 0 };
        Survey s = new Survey(raw, channels, pressed, pressable, 0);
        for (double[] m : moves) {
            int at = (int) m[0];
            if (at >= 100) pressed[at - 100] = m[1] > 0; else raw[at] = (float) m[1];
            for (double t = 0; t < m[2]; t += 0.016) s.look(raw, pressed, now[0] += 0.016);
        }
        return s;
    }

    private static String laidOut(Survey s) {
        StringBuilder b = new StringBuilder();
        for (Survey.Organ o : Survey.propose(s.organs())) b.append(o == null ? "-" : (o.button() ? "b" : "c") + (o.index() + 1)).append(' ');
        return b.toString().trim();
    }

    /** Whatever the radio sends is what it is laid out from. Arm, Payload, Mode, goggles, Drop. */
    private static void anyRadioIsLaidOut() {
        java.util.List<double[]> t8l = new java.util.ArrayList<>();
        // The maintainer's: two latches, a button, three positions, and sticks all over the place.
        for (double v = -1; v <= 1; v += 0.05) t8l.add(new double[] { 0, v, 0.016 });
        t8l.add(new double[] { 0, 0, 0.5 });
        for (double[] m : new double[][] { {4, 1, 1}, {4, -1, 1}, {5, 1, 0.2}, {5, -1, 0.5}, {5, 1, 0.2}, {5, -1, 0.5},
                {6, 1, 1}, {6, -1, 1}, {7, 0, 1}, {7, 1, 1}, {7, 0, 1}, {7, -1, 1} }) t8l.add(m);
        Survey s = flicked(8, 8, t8l.toArray(new double[0][]));
        check("a T8L: " + laidOut(s), laidOut(s).equals("c5 c7 c8 c6 -"));

        // A flick through the middle of a three position switch is not its middle position.
        s = flicked(8, 0, new double[][] { {4, 0, 0.03}, {4, 1, 1}, {4, 0, 0.03}, {4, -1, 1} });
        check("passed through is not a position", s.organs().size() == 1 && s.organs().get(0).kind() == Survey.TWO);

        // Gone round all three in well under a second, as a hand does: still three positions.
        s = flicked(8, 0, new double[][] { {7, 0, 0.25}, {7, 1, 0.25}, {7, 0, 0.1}, {7, -1, 1} });
        check("a three position switch flicked round quickly is still one",
                s.organs().size() == 1 && s.organs().get(0).kind() == Survey.THREE);

        // EdgeTX: over CH8 everything is a button, held for as long as the switch is.
        s = flicked(4, 24, new double[][] { {100, 1, 1}, {100, 0, 1}, {101, 1, 1}, {101, 0, 1}, {102, 1, 0.2}, {102, 0, 0.5} });
        check("switches that are buttons: " + laidOut(s), laidOut(s).equals("b1 b2 - b3 -"));

        s = flicked(5, 0, new double[][] { {4, 1, 1}, {4, -1, 1} });
        check("one switch is the Arm: " + laidOut(s), laidOut(s).equals("c5 - - - -"));
        s = flicked(5, 0, new double[][] { {4, 1, 0.2}, {4, -1, 1} });
        check("a button is never the Arm: " + laidOut(s), laidOut(s).equals("- - - c5 -"));
        check("four sticks and nothing else is nothing", laidOut(flicked(4, 0, new double[0][])).equals("- - - - -"));

        // And onto the radio itself: what rested up is off when it is up.
        Radio r = Drone.radio;
        String was = r.save();
        int jid = r.jid, count = r.count;
        r.jid = 0; r.count = 8;
        java.util.Arrays.fill(r.raw, -1);
        r.raw[4] = 1;
        r.startSurvey();
        r.raw[4] = -1;
        double t = System.nanoTime() / 1e9;
        for (int i = 0; i < 100; i++) r.survey.look(r.raw, r.buttons, t += 0.016);
        r.raw[4] = 1;
        r.survey.look(r.raw, r.buttons, t += 0.016);
        check("it is said while it goes on", r.surveyText().startsWith("on;c,5,1,0," + Radio.F_ARM));
        r.chDrop = 6;
        r.applySurvey();
        check("used, it is on the radio and over", r.chArm == 4 && r.survey == null && r.surveyText().isEmpty());
        check("what there was nothing left for is taken off", r.chDrop == -1 && r.chMode == -1);
        check("where it rested is off", !r.armOn());
        r.raw[4] = -1;
        check("and the other way is on", r.armOn());
        check("and nobody has flicked anything", r.fresh);
        r.fresh = false;
        r.jid = jid; r.count = count;
        r.load(was);
    }

    /** A Tinywhoop off the palm hangs there armed until the radio's throttle comes up to take it. */
    private static void offTheHand() {
        Radio r = Drone.radio;
        int wasJid = r.jid, wasCount = r.count, wasThr = r.chThrottle;
        String wasName = r.name, wasWant = r.wantDevice;
        float wasRaw = r.raw[0], wasMin = r.min[0], wasMax = r.max[0];
        boolean wasInv = r.invert[0];
        r.jid = 0; r.name = "R"; r.wantDevice = "R"; r.count = 8; r.chThrottle = 0;
        r.min[0] = -1; r.max[0] = 1; r.invert[0] = false; r.raw[0] = -1;
        Drone.launchFromHand(100, 100, 0, 0, 1.15);
        check("off the hand it is armed, at the height of the palm", Drone.quad.armed && Math.abs(Drone.quad.pos[2] - 1.15) < 1e-9);
        Drone.sticks();
        check("with the throttle down it holds itself up", Drone.handHold && Drone.quad.throttle > 0.1);
        r.raw[0] = 0;
        Drone.sticks();
        check("the throttle taken, the radio has it", !Drone.handHold && Math.abs(Drone.quad.throttle - r.throttle()) < 1e-9);
        Drone.land();
        r.jid = wasJid; r.name = wasName; r.wantDevice = wasWant; r.count = wasCount; r.chThrottle = wasThr;
        r.raw[0] = wasRaw; r.min[0] = wasMin; r.max[0] = wasMax; r.invert[0] = wasInv;
    }

    /** fpvaddon.Sight: thirty squares round the drone and two floors either way count as seen. */
    private static void whatTheDroneSees() {
        Drone.launch(100, 100, 0, 0);
        double x = Drone.droneSquareX(), y = Drone.droneSquareY();
        check("a zombie under the drone is in its picture", Drone.nearDrone(x + 5, y - 5, 0));
        check("one forty squares off is not", !Drone.nearDrone(x + 40, y, 0));
        check("nor one three floors up", !Drone.nearDrone(x, y, 3));
        // Launched facing east: ahead is in the frame, behind and right under the drone are not.
        check("ten squares ahead is in the frame", Drone.inFrame(x + 10, y));
        check("ten squares behind is not in the frame", !Drone.inFrame(x - 10, y));
        check("right under the drone is not in the frame", !Drone.inFrame(x + 1, y));
        // The addon switched on in mid-game: no hook, so the tick keeps the zombies in sight.
        Dead near = new Dead(x + 10, y), far = new Dead(x + 40, y);
        try { Drone.seen(java.util.List.of(near, far)); } catch (ReflectiveOperationException e) { check("seen: " + e, false); }
        check("without the hook a zombie by the drone is made seen, one far off is left alone",
                near.alpha == 1 && far.alpha == 0);
        Drone.sightAt = System.nanoTime();
        check("with the hook heard from the tick keeps out of it", !Drone.unhooked());
        Drone.sightAt = System.nanoTime() - 1_000_000_000L;
        check("a second of silence and the tick takes over", Drone.unhooked());
        Drone.land();
        check("on the ground there is nothing to take over", !Drone.unhooked());
        check("and on the ground the drone sees nothing", !Drone.nearDrone(x, y, 0));
    }

    /** The four things Drone.seen asks of a zombie; the game's own has them, LuaSmokeTest checks. */
    public static final class Dead {
        final double x, y;
        float alpha;
        Dead(double x, double y) { this.x = x; this.y = y; }
        public float getX() { return (float) x; }
        public float getY() { return (float) y; }
        public float getZ() { return 0; }
        public void setAlphaAndTarget(float a) { alpha = a; }
    }

    /** Mode on channel 8 from F10, and the settings page still saying 6 from long ago. */
    private static void theFileBeatsThePage() {
        Radio r = Drone.radio;
        boolean was = r.fromFile;
        r.fromFile = false;
        check("with no calibration the page picks the channel", Drone.pageChannel(6, 7) == 5);
        Radio f = new Radio();
        f.load("map=0,1,2,3,4,7");
        r.fromFile = f.fromFile;
        check("once F10 or its file has, the page does not move it", Drone.pageChannel(6, 7) == 7);
        r.fromFile = was;
    }

    /** vJoy took the drone off the keyboard with its axes at half and nobody's hands on them. */
    private static void anUntouchedDeviceDoesNotFly() {
        Radio r = Drone.radio;
        int wasJid = r.jid, wasCount = r.count, wasButtons = r.buttonCount;
        String wasName = r.name, wasWant = r.wantDevice;
        boolean[] wasMoved = r.moved.clone(), wasPressed = r.everPressed.clone();
        r.pick("");
        r.jid = 0; r.name = "vJoy Device"; r.wantDevice = "RadioMaster"; r.count = 8; r.buttonCount = 8;
        java.util.Arrays.fill(r.moved, false);
        java.util.Arrays.fill(r.everPressed, false);
        check("a device nobody has touched leaves the drone to the keys", !r.flies());
        r.moved[3] = true;
        check("touched, it flies", r.flies());
        r.moved[3] = false;
        r.everPressed[2] = true;
        check("a button pressed counts as touched", r.flies());
        r.everPressed[2] = false;
        r.name = "RadioMaster";
        check("the one calibrated on flies at once", r.flies());
        System.arraycopy(wasMoved, 0, r.moved, 0, wasMoved.length);
        System.arraycopy(wasPressed, 0, r.everPressed, 0, wasPressed.length);
        r.jid = wasJid; r.name = wasName; r.wantDevice = wasWant; r.count = wasCount; r.buttonCount = wasButtons;
    }

    /** The item says what is taped on (VFPV_Tape.lua), and that is what goes up - and only on the ground. */
    private static void whatIsTapedOnGoesUp() {
        Drone.land();
        Drone.hang(4);
        Drone.launch(100, 100, 0, 0);
        check("a Molotov taped on goes up on it, safe", Drone.payload() == 1 && Drone.charge.kind == 4);
        Drone.hang(0);
        check("and in the air the item has no say", Drone.payload() == 1 && Drone.charge.kind == 4);
        Drone.payload(0);
        Drone.land();
        Drone.hang(0);
        Drone.launch(100, 100, 0, 0);
        check("nothing taped on, nothing goes up", Drone.payload() == 0 && Drone.charge.kind == 0);
        Drone.land();
        Drone.hang(99);
        check("and a number that is no charge is nothing", Drone.payload() == 0);
        Drone.launch(100, 100, 0, 30);
        double[] put = Drone.quad.bodyAxis(0).clone();
        Drone.land();
        Drone.launchFromHand(100, 100, 0, 30, 1.15);
        double[] thrown = Drone.quad.bodyAxis(0).clone();
        check("a whoop leaves the hand nose first, as it was held",
                Math.abs(put[0] - thrown[0]) < 1e-6 && Math.abs(put[1] - thrown[1]) < 1e-6);
        for (int i = 0; i < 180; i++) {
            Drone.quad.stickYaw = 0;
            Drone.turnToPilot();
            Drone.quad.step(1 / 60.0);
        }
        double[] turned = Drone.quad.bodyAxis(0);
        double back = (put[0] * turned[0] + put[1] * turned[1]) / Math.hypot(turned[0], turned[1]);
        check("and turns round in three seconds to put its camera on the pilot, " + back, back < -0.98);
        Drone.land();
        Drone.launch(100, 100, 0, 0);
        Drone.packTo(0.5);
        check("a pack put on at half is half, and rests at a half pack's voltage, " + Drone.packSoc(),
                Math.abs(Drone.packSoc() - 0.5) < 0.01
                && Math.abs(Drone.quad.volts - Drone.quad.cells * Quad.restingCell(0.5)) < 1e-9);
        Drone.land();
        // Plugged in before the first flight ever: the flight used to begin with a full one.
        Drone.quad.wet = 0.7;
        Drone.carry("");
        check("a drone that has never flown is dry, whatever flew before it", Drone.quad.wet == 0);
        Drone.packTo(0.5);
        Drone.launch(100, 100, 0, 0);
        check("a half pack put on a drone that has never flown goes up half, " + Drone.packSoc(),
                Math.abs(Drone.packSoc() - 0.5) < 0.01);
        Drone.land();
        Drone.launch(100, 100, 0, 0);
        int ticks = 1;
        while (!Drone.blind() && ticks < 1000) ticks++;
        check("two seconds in the air with no frame from Viewpoint and it is put down, " + ticks,
                ticks == Drone.BLIND_TICKS && !Drone.flying() && !Drone.parkedAt().isEmpty() && !Drone.blind());
        Drone.launch(100, 100, 0, 0);
        double slow = 0, fast = 0;
        for (int i = 0; i < 30; i++) slow = Drone.mouseTurn(1, 1 / 60.0);
        for (int i = 0; i < 30; i++) fast = Drone.mouseTurn(4, 1 / 60.0);
        Quad spun = new Quad();
        spun.reset(0, 0, 10, 0);
        spun.armed = true; spun.angleMode = true; spun.throttle = 0.35; spun.yawDps = 90;
        double yaw0 = spun.euler()[2];
        for (int i = 0; i < 60; i++) spun.step(1 / 60.0);
        double swung = Math.toDegrees(Math.abs(spun.euler()[2] - yaw0));
        check("on the keys the mouse turns it as far as it moved, with no steps: 1 px a frame "
                + String.format("%.1f", slow) + " deg/s, 4 px " + String.format("%.1f", fast) + ", and 90 deg/s for a second swings it " + String.format("%.0f", swung),
                Math.abs(slow - 9) < 0.1 && Math.abs(fast - 36) < 0.1 && swung > 75 && swung < 95);
        Drone.land();
        Drone.launchOn(100, 100, 0, 0);
        check("a 5\" put down stands on the floor rather than 30 cm up, " + Drone.droneUpM(),
                Math.abs(Drone.droneUpM() - Drone.quad.belly()) < 1e-9 && Drone.droneUpM() < 0.1);
        Drone.land();
    }

    /** A parked car is a wall with a roof, a driven one knocks the drone down (27.11.2026). */
    private static void cars() throws Exception {
        // A car pointing east at 100,100: 0.9 wide each side, 2.2 long each way, roof at 1.4 m.
        double[] parked = { 100, 100, 1, 0, 0.9, 2.2, 0, 1.4, 0, 0 };
        check("beside a car is clear", Drone.carPush(100, 101.3, 0.8, 0.15, parked) == null);
        double[] side = Drone.carPush(100, 100.95, 0.8, 0.15, parked);
        check("into its side, out sideways", side != null && side[1] > 0.99 && near(side[3], 0.1));
        double[] nose = Drone.carPush(102.3, 100, 0.8, 0.15, parked);
        check("into its nose, out ahead of it", nose != null && nose[0] > 0.99 && near(nose[3], 0.05));
        double[] roof = Drone.carPush(100, 100, 1.5, 0.15, parked);
        check("on the roof, out upwards", roof != null && roof[2] == 1 && near(roof[3], 0.05));
        check("above the roof is clear", Drone.carPush(100, 100, 1.6, 0.15, parked) == null);
        double[] turned = { 100, 100, 0, 1, 0.9, 2.2, 0, 1.4, 0, 0 };   // nose to the south
        check("a car turned is turned: its length is now north-south",
                Drone.carPush(100, 102.0, 0.8, 0.15, turned) != null
                && Drone.carPush(102.0, 100, 0.8, 0.15, turned) == null);

        java.lang.reflect.Field crashed = Drone.class.getDeclaredField("crashed");
        crashed.setAccessible(true);
        java.lang.reflect.Field noCrash = Drone.class.getDeclaredField("noCrash");
        noCrash.setAccessible(true);
        boolean wasNoCrash = noCrash.getBoolean(null);
        noCrash.setBoolean(null, false);
        Drone.launch(100, 100, 0, 0);
        Drone.quad.pos[0] = 0; Drone.quad.pos[1] = -0.95; Drone.quad.pos[2] = 0.8;   // south side
        Drone.quad.vel[0] = 0; Drone.quad.vel[1] = 1.0; Drone.quad.vel[2] = 0;       // drifting north
        Drone.cars("100,100,1,0,0.9,2.2,0,1.4,0,0");
        Drone.carHits();
        check("drifting into a parked car is a scrape", !crashed.getBoolean(null) && Drone.quad.vel[1] <= 0);
        Drone.quad.pos[0] = 0; Drone.quad.pos[1] = -0.95; Drone.quad.vel[1] = 6;
        Drone.carHits();
        check("flying into it at 22 km/h is a crash", crashed.getBoolean(null));
        double soft = Drone.takeWear();
        check("and wears it by how hard the hit was: 22 km/h " + soft + ", 72 km/h " + Drone.blow(20),
                near(soft, Drone.blow(6)) && soft < 6 && Drone.blow(20) > 20 && Drone.takeWear() == 0);
        Drone.land();

        Drone.launch(100, 100, 0, 0);
        Drone.quad.pos[0] = 0; Drone.quad.pos[1] = -2.3; Drone.quad.pos[2] = 0.8;    // off its nose
        Drone.quad.vel[0] = 0; Drone.quad.vel[1] = 0; Drone.quad.vel[2] = 0;          // hanging still
        Drone.cars("100,100,0,1,0.9,2.2,0,1.4,0,8");     // nose south, doing 29 km/h at it
        Drone.carHits();
        check("a car driven into it knocks it down and throws it on", crashed.getBoolean(null)
                && Drone.quad.vel[1] < -8);
        Drone.land();
        java.lang.reflect.Field cars = Drone.class.getDeclaredField("cars");
        cars.setAccessible(true);
        check("landing forgets the cars", ((double[][]) cars.get(null)).length == 0);
        noCrash.setBoolean(null, wasNoCrash);
    }

    /** The mouse button or F: a Drop lets go in one press, a Kamikaze goes live and safe again. */
    private static void theKeyboardTrigger() throws Exception {
        java.lang.reflect.Field f = Drone.class.getDeclaredField("flightSeconds");
        f.setAccessible(true);
        Drone.armNear = 0;
        boolean was = Drone.dropper;
        Drone.dropper = true;
        Drone.choose(1);
        Drone.loose.clear();
        Drone.launch(100, 100, 0, 0);
        Drone.payload(1);
        f.setDouble(null, 0.1);                         // straight after take-off: no wait any more
        Drone.fire();
        check("a Drop: one press lets it go", Drone.payload() == 0 && Drone.loose.kind == 1);
        Drone.loose.clear();
        Drone.land();
        Drone.dropper = false;
        Drone.launch(100, 100, 0, 0);
        Drone.payload(1);
        f.setDouble(null, 60);
        Drone.fire();
        check("a Kamikaze: one press makes it live and it stays on", Drone.payload() == 2 && Drone.loose.kind == 0);
        Drone.fire();
        check("and another makes it safe", Drone.payload() == 1);
        Drone.payload(0);
        Drone.land();
        Drone.dropper = was;
    }

    /** Both plugged in, and the pilot says which: the other one does not fly it. */
    private static void theDeviceChosen() {
        Radio r = Drone.radio;
        int wasJid = r.jid;
        String wasName = r.name;
        String[] pad = {"Xbox pad", "EdgeTX"};
        int[] six = {16, 8};
        check("a gamepad chosen by hand beats the radio", Radio.choose(pad, six, "", "Xbox pad") == 0);
        r.jid = 1; r.name = "EdgeTX";
        r.pick("Xbox pad");
        check("choosing the gamepad lets go of the radio it was on", r.jid == -1 && "Xbox pad".equals(r.picked()));
        r.jid = 0; r.name = "Xbox pad";
        r.pick("Xbox pad");
        check("and choosing the one it is on keeps it", r.jid == 0);
        r.pick("keyboard");
        r.jid = 0;
        r.poll();
        check("the keyboard chosen, nothing plugged in is taken", !r.connected());
        r.pick("");
        check("and back to any", "".equals(r.picked()));
        r.jid = wasJid; r.name = wasName;
    }

    /** The cable out and in: the pilot's radio is waited for, and its switches are not flicks. */
    private static void theRadioThatCameBack() {
        String[] both = {"vJoy Device", "RADIOMASTER SIM"}, vjoy = {"vJoy Device", null}, pad = {"Xbox pad", "EdgeTX"};
        int[] eight = {8, 8}, six = {16, 8};
        check("the calibrated radio is picked over vJoy", Radio.choose(both, eight, "RADIOMASTER SIM", "") == 1);
        check("and so it is before anything was calibrated", Radio.choose(both, eight, "", "") == 1);
        check("with its cable out nothing else flies the drone",
                Radio.choose(vjoy, eight, "RADIOMASTER SIM", "RADIOMASTER SIM") == -1);
        check("and back in, it is the one again",
                Radio.choose(both, eight, "RADIOMASTER SIM", "RADIOMASTER SIM") == 1);
        check("somebody who flies through vJoy alone still can", Radio.choose(vjoy, eight, "", "") == 0);
        check("a radio beats a gamepad with more axes", Radio.choose(pad, six, "", "") == 1);

        Radio r = Drone.radio;
        int wasJid = r.jid, wasToggle = r.chToggle, wasButton = r.toggleButton;
        boolean was = r.buttons[0];
        Drone.flick(false, 1e5);
        r.jid = 0;
        r.toggleButton = 1;
        r.buttons[0] = true;
        r.fresh = true;
        Drone.newRadio();
        check("a switch that is up when the radio comes back is not a flick", !Drone.flick(true, 1e6));
        check("and is one when the pilot moves it", Drone.flick(false, 1e6 + 10));
        r.buttons[0] = was;
        r.jid = wasJid;
        r.chToggle = wasToggle;
        r.toggleButton = wasButton;
    }

    /**
     * The release does nothing while the safety is on, and that is the whole arrangement.
     *
     * The transmitter has a latch for the charge and a press for the release, the way an
     * aircraft has a master arm switch and a firing button, and the point of the pair is that
     * the quick one cannot act alone. Knock the release, brush it, let the switch bounce - the
     * charge stays on the drone, because what decides is the latch the pilot flipped on purpose
     * while he was still a long way from his own roof.
     *
     * Checked at the only place it can be checked: drop() itself. A test that only asked
     * whether the switch was read would pass with the interlock deleted.
     */
    /** A radio with one switch left: for a kamikaze it is the safety, for a Lifter it is the Drop. */
    private static void oneSwitchForAllOfIt() throws Exception {
        java.lang.reflect.Field f = Drone.class.getDeclaredField("flightSeconds");
        f.setAccessible(true);
        Drone.armNear = 0;
        for (int kind : new int[] { 1, 4, 5, 8 }) {
            Drone.choose(kind);
            Drone.loose.clear();
            Drone.launch(100, 100, 0, 0);
            Drone.payload(0);
            Drone.payload(1);
            Drone.oneSwitch(true);
            f.setDouble(null, 60);
            Drone.oneSwitch(true);
            check(kind + ": a switch left up at take-off lets nothing go", Drone.payload() == 1);
            Drone.oneSwitch(false);
            check(kind + ": nor does putting it down", Drone.payload() == 1 && Drone.loose.kind == 0);
            f.setDouble(null, 0.1);                     // no wait after take-off any more
            Drone.oneSwitch(true);
            check(kind + ": up lets it go", Drone.payload() == 0 && Drone.loose.kind == kind);
            check(kind + ": and it leaves live", kind == 1 ? Drone.loose.knocked() : Drone.loose.fuse > 0);
            Drone.oneSwitch(false);
            check(kind + ": and down does nothing more", Drone.loose.kind == kind);
            Drone.loose.clear();
            Drone.land();
        }
        Drone.choose(8);
        Drone.launch(100, 100, 0, 0);
        Drone.payload(1);
        Drone.payload(2);
        check("an alarm made live rings in five seconds",
                Drone.charge.step(4.9) == Payload.NOTHING && Drone.charge.step(0.2) == Payload.RING);
        Drone.payload(1);
        check("made safe it stops", Drone.charge.step(30) == Payload.NOTHING && Drone.charge.ringing <= 0);
        Drone.payload(2);
        check("and it can be switched on again", Drone.charge.step(5.1) == Payload.RING);
        Drone.land();
        check("left with it ringing, it goes on", Drone.payload() == 2 && Drone.charge.ringing > 50);
        Drone.payloadLatch(false);
        check("until the switch says no", Drone.payload() == 1 && Drone.charge.ringing <= 0);
        Drone.payload(2);
        Drone.charge.step(5.1);
        Drone.pickedUp();
        check("or somebody picks it up", Drone.payload() == 1 && Drone.charge.ringing <= 0);
        // Its battery: switched on and off, it rings on what is left, and then not at all.
        Drone.payload(0);
        Drone.launch(100, 100, 0, 0);
        Drone.payload(1);
        Drone.payload(2);
        Drone.charge.step(5.1);
        for (int i = 0; i < 40; i++) Drone.charge.step(1);
        Drone.payload(1);
        Drone.payload(2);
        Drone.charge.step(5.1);
        check("switched on again it rings on what is left, " + Drone.charge.ringing,
                Drone.charge.ringing > 15 && Drone.charge.ringing < 25);
        for (int i = 0; i < 25; i++) Drone.charge.step(1);
        check("and then its battery is flat and it is quiet", Drone.charge.flat() && Drone.charge.ringing <= 0
                && Drone.charge.step(1) == Payload.NOTHING);
        Drone.payload(1);
        Drone.payload(2);
        check("the switch does nothing to a flat one", Drone.charge.step(10) == Payload.NOTHING
                && Drone.charge.ringing <= 0);
        Drone.land();
        Drone.choose(7);
        Drone.payload(0);
        Drone.payload(1);
        check("a noise maker does not mind a knock", !Drone.charge.knocked());
        Drone.payload(2);
        check("and is an alarm like the others", Drone.charge.step(5.1) == Payload.RING);
        Drone.payload(0);
        Drone.land();
        Drone.choose(1);
        Drone.armNear = 1;

        Radio r = Drone.radio;
        int ch = r.chDrop, btn = r.dropButton, pch = r.chPayload, pbtn = r.payloadButton;
        r.chDrop = -1; r.dropButton = 0; r.chPayload = 6; r.payloadButton = 0;
        check("no Drop of its own: one control", Drone.oneControl());
        r.chDrop = 6;
        check("both on one switch: one control", Drone.oneControl());
        r.chDrop = 7;
        check("each on its own: two", !Drone.oneControl());
        r.chDrop = ch; r.dropButton = btn; r.chPayload = pch; r.payloadButton = pbtn;
    }

    private static void theReleaseNeedsTheSafetyOff() {
        Drone.launch(100, 100, 0, 0);
        Drone.arm(true);

        Drone.payload(1);                                  // hung, and on its safety
        Drone.drop();
        check("a charge on its safety does not fall", Drone.payload() == 1);

        Drone.payload(2);                                  // the pilot flips the latch
        Drone.drop();
        check("off its safety, the same press lets it go", Drone.payload() == 0);

        Drone.drop();
        check("and there is nothing left to drop twice", Drone.payload() == 0);
        Drone.land();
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

    /** A file a flight, the last five and no more (23.12.2026), and a restart costs none. */
    private static void theLastFiveFlightsAreKept() {
        try {
            java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("fpv-five");
            System.setProperty("user.home", dir.toString());
            for (int i = 1; i <= 7; i++) {
                Recorder.enabled(true);
                Recorder.flight();
                Recorder.row(1.0, new Quad(), i, 0, 0, 1.0, 0, "0,0,0,0", "flight" + i);
                Recorder.enabled(false);
                Recorder.enabled(true);             // the game started again, and nobody flew
                Recorder.enabled(false);
            }
            StringBuilder kept = new StringBuilder();
            for (String n : new String[] { "", "-1", "-2", "-3", "-4", "-5" }) {
                java.nio.file.Path f = dir.resolve("Zomboid/fpv-flight" + n + ".csv");
                if (!java.nio.file.Files.exists(f)) { kept.append('-'); continue; }
                for (String l : java.nio.file.Files.readAllLines(f))
                    if (l.startsWith("S,")) kept.append(l.charAt(l.length() - 1));
            }
            check("the last five flights are kept, a file each, newest first: " + kept, kept.toString().equals("76543-"));
        } catch (java.io.IOException e) {
            throw new AssertionError("five flights: " + e);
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
        check("bindings() carries a row per function, the safety last", rows.length == 10);
        check("the arm row names its button", rows[7].split(",")[1].equals("12"));
        // Drop ships bound to nothing at all: a release that arrives by accident is a charge
        // on the ground, and there is no taking one back.
        check("drop starts unbound", rows[8].split(",")[0].equals("-1")
                && rows[8].split(",")[1].equals("0"));

        // Out of range must still be refused, or the screen could bind nothing to nothing.
        check("the payload safety starts unbound too", rows[9].split(",")[0].equals("-1")
                && rows[9].split(",")[1].equals("0"));

        r.startBinding(10);
        check("there is no function ten", r.binding == -1);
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
        q.rates = new Rates.Profile("t", Rates.ACTUAL, new double[][] { { 210, 700, 0.57 }, { 210, 700, 0.57 }, { 210, 700, 0.57 } });

        double full = Math.toDegrees(q.rateFor(0, 1));
        check("full stick is the max rate, got " + f(full), near(full, 700, 0.01));
        double half = Math.toDegrees(q.rateFor(0, 0.5));
        check("half stick is 162.0 deg/s, got " + f(half), near(half, 162.04, 0.05));
        check("centre stick is still", q.rateFor(0, 0) == 0);
        double back = Math.toDegrees(q.rateFor(0, -0.5));
        check("the curve is odd: -0.5 mirrors 0.5, got " + f(back), near(back, -162.04, 0.05));
        // The curve leaves centre at the centre sensitivity and bends up from there, so the
        // slope has to be read very near zero: at a hundredth of a stick it is already 212.
        double tiny = Math.toDegrees(q.rateFor(0, 0.001));
        check("the slope at centre is the centre sensitivity, got " + f(tiny / 0.001),
                near(tiny / 0.001, 210, 0.5));
        double over = Math.toDegrees(q.rateFor(0, 1.7));
        check("a stick past its end is clamped, got " + f(over), near(over, 700, 0.01));

        // Monotonic: no part of the travel where pushing further turns less.
        double last = -1e9;
        boolean rises = true;
        for (double s = -1; s <= 1.0001; s += 0.01) {
            double v = q.rateFor(0, s);
            if (v < last - 1e-9) rises = false;
            last = v;
        }
        check("the whole travel rises", rises);
    }

    /**
     * The other three of Betaflight's curves, against numbers worked out by hand from rc.c, and
     * the profiles: kept, named, read back from the file as they were left (05.12.2026).
     */
    private static void rateKindsAndProfiles() throws Exception {
        double[][] bf = { { 1.0, 0.7, 0 }, { 1.0, 0.7, 0 }, { 1.0, 0.7, 0 } };
        Rates.Profile b = new Rates.Profile("b", Rates.BETAFLIGHT, bf);
        check("betaflight 1.00 / 0.70: full stick 666.7, got " + f(b.dps(0, 1)), near(b.dps(0, 1), 666.67, 0.05));
        check("and half stick 153.8, got " + f(b.dps(0, 0.5)), near(b.dps(0, 0.5), 153.85, 0.05));
        Rates.Profile fast = new Rates.Profile("f", Rates.BETAFLIGHT, new double[][] { { 2.2, 0, 0 }, { 2.2, 0, 0 }, { 2.2, 0, 0 } });
        check("an RC Rate past 2 climbs steeply, as in the firmware: 1021.6, got " + f(fast.dps(0, 1)), near(fast.dps(0, 1), 1021.6, 0.05));
        Rates.Profile ex = new Rates.Profile("e", Rates.BETAFLIGHT, new double[][] { { 1.0, 0.7, 0.5 }, { 1.0, 0.7, 0.5 }, { 1.0, 0.7, 0.5 } });
        check("RC Expo 0.5 softens half stick to 86.5, got " + f(ex.dps(0, 0.5)), near(ex.dps(0, 0.5), 86.54, 0.05));
        Rates.Profile k = new Rates.Profile("k", Rates.KISS, bf);
        check("kiss 1.00 / 0.70: full 666.7 and half 153.8, got " + f(k.dps(0, 1)) + " " + f(k.dps(0, 0.5)),
                near(k.dps(0, 1), 666.67, 0.05) && near(k.dps(0, 0.5), 153.85, 0.05));
        Rates.Profile qk = new Rates.Profile("q", Rates.QUICK, new double[][] { { 200, 670, 0 }, { 200, 670, 0 }, { 200, 670, 0 } });
        check("quick 200 / 670: full stick is the max rate and half is 154.0, got " + f(qk.dps(0, 1)) + " " + f(qk.dps(0, 0.5)),
                near(qk.dps(0, 1), 670, 0.05) && near(qk.dps(0, 0.5), 154.02, 0.05));
        boolean odd = true;
        for (int t = 0; t < 4; t++) {
            Rates.Profile p = new Rates.Profile("o", t, t == 1 ? new double[][] { { 180, 700, 0.4 }, { 180, 700, 0.4 }, { 180, 700, 0.4 } }
                    : t == 3 ? qk.v : bf);
            odd &= Math.abs(p.dps(0, 0.6) + p.dps(0, -0.6)) < 1e-9 && p.dps(0, 0) == 0;
        }
        check("every kind is still at centre and mirrors left to right", odd);
        // Throttle curve (08.12.2026: "thortle, mid, ... expo"): Betaflight's Mid, Expo and Limit.
        Rates.Profile th = new Rates.Profile("t", Rates.ACTUAL, bf);
        boolean same = true;
        for (double x = 0; x <= 1.0001; x += 0.05) same &= near(th.throttle(x), x, 1e-12);
        th.thr[1] = 1;
        double soft = th.throttle(0.75), low = th.throttle(0.25);
        th.thr[0] = 0.3;
        double ends = th.throttle(1) + th.throttle(0), mid = th.throttle(0.3);
        th.thr[1] = 0; th.thr[0] = 0.5; th.thr[2] = 80;
        check("throttle: Mid 0.5, Expo 0, Limit 100 is the stick itself; Expo 1 flattens around Mid (0.75 to 0.5625, 0.25 to 0.4375); ends and Mid stay put; Limit 80 caps full stick at 0.8, got "
                + f(soft) + " " + f(low) + " " + f(ends) + " " + f(mid) + " " + f(th.throttle(1)),
                same && near(soft, 0.5625, 1e-9) && near(low, 0.4375, 1e-9) && near(ends, 1, 1e-9) && near(mid, 0.3, 1e-9)
                && near(th.throttle(1), 0.8, 1e-9) && near(th.throttle(0.5), 0.4, 1e-9));

        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("fpv-rates");
        java.nio.file.Path file = dir.resolve("fpv-rates.cfg");
        Rates.reset(file);
        boolean one = Rates.count() == 1 && Rates.active().type == Rates.ACTUAL;
        Rates.type(Rates.BETAFLIGHT);
        Rates.step(0, 0, +1);
        for (int i = 0; i < 40; i++) Rates.step(0, 1, +1);
        check("an edit flies at once and reaches the file only on Save",
                Drone.quad.rates == Rates.active() && Rates.dirty() && !java.nio.file.Files.exists(file));
        boolean named = Rates.save("Race|y");
        String kept = Rates.text();
        Rates.reset(file);
        Rates.Profile back = Rates.active();
        check("saved under a typed name, a new profile comes back from the file as it was left: " + kept.replace('\n', ' '),
                one && named && Rates.count() == 2 && Rates.activeIndex() == 1 && "Race y".equals(back.name)
                && back.type == Rates.BETAFLIGHT && near(back.v[0][0], 1.05, 1e-9) && near(back.v[0][1], 0.99, 1e-9)
                && "Freestyle".equals(Rates.name(0)) && !Rates.dirty());
        Rates.step(0, 0, +1);
        boolean over = Rates.exists("race y") && Rates.save("RACE Y") && Rates.count() == 2 && Rates.activeIndex() == 1
                && near(Rates.active().v[0][0], 1.10, 1e-9);
        Rates.select(0);
        Rates.step(0, 0, +1);
        Rates.select(1);
        Rates.select(0);
        boolean dropped = Rates.active().v[0][0] == 180 && Rates.active().type == Rates.ACTUAL;
        check("saving over a name replaces that profile, loading another drops what was not saved, and a blank name saves nothing",
                over && dropped && !Rates.save("  ") && Rates.count() == 2);
        for (int i = 0; i < 6; i++) Rates.save("P" + i);
        boolean full = Rates.count() == 8 && !Rates.save("one more") && Rates.save("P0") && Rates.count() == 8;
        while (Rates.count() > 1) Rates.remove();
        check("eight at most, and the last one cannot be deleted", full && !Rates.remove() && Rates.count() == 1);
        // A number typed in: rounded to its step, held to its range, a non-number ignored.
        Rates.type(Rates.BETAFLIGHT);
        Rates.set(0, 0, 1.234);
        Rates.set(1, 1, 5);
        Rates.set(Rates.THROTTLE, 0, 0.456);
        Rates.set(Rates.THROTTLE, 1, -3);
        Rates.set(Rates.THROTTLE, 2, 150);
        double yawRate = Rates.active().v[2][0];
        Rates.set(2, 0, Double.NaN);
        Rates.set(4, 0, 1);
        Rates.Profile typed = Rates.active();
        boolean setOk = near(typed.v[0][0], 1.25, 1e-9) && near(typed.v[1][1], 0.99, 1e-9) && near(typed.thr[0], 0.46, 1e-9)
                && typed.thr[1] == 0 && typed.thr[2] == 100 && typed.v[2][0] == yawRate && Drone.quad.rates == typed && Rates.dirty();
        Rates.set(Rates.THROTTLE, 2, 62);
        Rates.save("Thr");
        Rates.reset(file);
        Rates.Profile thrBack = Rates.active();
        check("a typed number is rounded to its step and held to its range, and the throttle curve comes back from the file",
                setOk && near(thrBack.thr[0], 0.46, 1e-9) && thrBack.thr[2] == 62 && near(thrBack.v[0][0], 1.25, 1e-9));
        Rates.load("active=7\nprofile=broken\nprofile=ok|kiss|1,0.5,0|1,0.5,0|9,9,9\n");
        check("a hand-edited file loses only its bad lines, and numbers are held to their limits",
                Rates.count() == 1 && Rates.activeIndex() == 0 && Rates.active().v[2][0] == 2.55 && Rates.active().v[2][1] == 0.99);
        Rates.load("profile=old|kiss|1,0.5,0|1,0.5,0|1,0.5,0\nprofile=new|kiss|1,0.5,0|1,0.5,0|1,0.5,0|0.4,0.3,250\n");
        check("a line from before the throttle curve keeps its defaults, and a curve too far is held to its limits",
                Rates.count() == 2 && Rates.active().thr[2] == 100 && Rates.active().thr[0] == 0.5 && pick(1)
                && near(Rates.active().thr[0], 0.4, 1e-9) && near(Rates.active().thr[1], 0.3, 1e-9) && Rates.active().thr[2] == 100);
        Rates.reset(null);
        java.nio.file.Files.deleteIfExists(file);
        java.nio.file.Files.deleteIfExists(dir);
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

    private static boolean pick(int i) { Rates.select(i); return Rates.activeIndex() == i; }

    private static String f(double v) { return String.format(java.util.Locale.ROOT, "%.3f", v); }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what);
        System.out.println("  ok: " + what);
    }

    private InputTest() {}
}
