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

import java.util.HashMap;
import java.util.Map;

/**
 * The build screen's numbers, checked against the model they are supposed to come from.
 *
 * The point of Predict is that the screen stops keeping a second model of the quad, so the one
 * thing worth testing is that these numbers still behave like the physics does: hover where the
 * thrust law says, slow down when the airframe gets heavy, last longer on a bigger pack - and,
 * above all, that predicting does not touch the drone the pilot is flying.
 */
public final class PredictTest {
    private static int checks;

    public static void main(String[] args) {
        Map<String, Double> p = parse(Predict.numbers(new Quad(), 150));

        // Hover is the one figure the model settles analytically: thrust goes as the square of
        // the stick, so holding a four-to-one quad up takes half of it, and a nine-to-one one a
        // third. Taken from the drone rather than written out: the literal 9 here was a copy of
        // a default, and it broke the day that default was corrected - a test about a formula
        // failing because of a number it was not testing.
        double twr = new Quad().twr;
        double hov = 1 / Math.sqrt(twr * new Quad().compensated());
        check("hover throttle is 1/sqrt(twr), on a full pack's thrust = " + r(hov)
                        + ", got " + r(p.get("hoverThr")),
                Math.abs(p.get("hoverThr") - hov) < 0.01);

        // The comments in Quad put a tilted five inch quad near 130 and the flat out figure near
        // 160. These bounds are wide on purpose: they are here to catch a prediction that has
        // stopped flying the model, not to pin a coefficient nobody has agreed on.
        check("tilted speed is 90..170 kph, got " + r(p.get("tiltedKph")),
                p.get("tiltedKph") > 90 && p.get("tiltedKph") < 170);
        check("flat out is at least as fast as angle mode allows",
                p.get("topKph") >= p.get("tiltedKph") - 0.01);
        check("flat out is under 220 kph, got " + r(p.get("topKph")), p.get("topKph") < 220);

        // Half throttle is what QuadTest measures the pack against, and hovering has to be the
        // longer of the two or the prediction has them the wrong way round.
        //
        // Two and a half to five minutes, matching QuadTest: that is a 4S 1300 on a 650 gram
        // five inch, which is what a real freestyle quad carries and how long it really lasts.
        // The old band was three to nine, written when the default pack was twice this size.
        check("half throttle lasts 2.5..5 min, got " + r(p.get("halfMinutes")),
                p.get("halfMinutes") > 2.5 && p.get("halfMinutes") < 5);
        check("a good build hovers, and hovering lasts longer than half throttle, "
                        + r(p.get("hoverMinutes")) + " vs " + r(p.get("halfMinutes")),
                p.get("canHover") == 1 && p.get("hoverMinutes") > p.get("halfMinutes"));

        // The build that caught the old names out: at two to one it hovers at 0.69 of the stick,
        // which costs more than half throttle, so hovering is the SHORTER flight - and by the
        // end of the pack it cannot hold height at all.
        Map<String, Double> junk = parse(Predict.numbers(new Quad(), 150,
                "mass=0.466;twr=2.124;drag=1.45;cells=3;capacity=1100;maxAmps=56;packR=42;"));
        check("a weak build hovers for less than it flies at half throttle, "
                        + r(junk.get("hoverMinutes")) + " vs " + r(junk.get("halfMinutes")),
                junk.get("hoverMinutes") < junk.get("halfMinutes"));
        check("and it is reported as not hovering to the end, stick at "
                        + r(junk.get("hoverThrEnd")),
                junk.get("canHover") == 0 && junk.get("hoverThrEnd") >= 0.999);
        // A good pack under sag compensation: the hover stays where it was to the end, which is
        // the whole point of it (DVD 27.11.2026). The weak build above is where it does not.
        check("on a good pack the hover holds to the end, " + r(p.get("hoverThrEnd"))
                        + " against " + r(p.get("hoverThr")),
                Math.abs(p.get("hoverThrEnd") - p.get("hoverThr")) < 0.03);

        check("the video range follows the link setting, got " + r(p.get("videoM")),
                Math.abs(p.get("videoM") - 150 * 1.15) < 1);

        theShopWindow();
        aSpecCannotAskForWhatTheGameRefuses();
        heavierIsSlower();
        biggerPackLastsLonger();
        predictingDoesNotMoveTheDrone();

        System.out.println("PredictTest: " + checks + " checks passed");
    }

    /**
     * The shop window: a build described rather than built.
     *
     * This is the whole reason the setup screen can compare two packs without installing either
     * of them, so the two things to hold are that the spec really reaches the model and that the
     * live drone is untouched afterwards - the second one is checked in full further down, for
     * the spec path as well.
     */
    private static void theShopWindow() {
        Quad live = new Quad();

        // Everything asked for here is deliberately NOT what the live drone has, and it is
        // derived from the live drone so that it can never accidentally become what it has.
        // Writing the numbers out by hand is what broke this check: the spec said twr 4 to
        // prove the spec wins, the default later became 4 as well, and a test about one value
        // overriding another could no longer tell the two apart.
        double askTwr = live.twr + 3;
        double askCap = live.capacityMah / 2;
        int askCells = live.cells + 2;
        double askDrag = live.dragScale + 0.4;

        Map<String, Double> stock = parse(Predict.numbers(live, 150, ""));
        Map<String, Double> asked = parse(Predict.numbers(live, 150, String.format(
                java.util.Locale.ROOT, "twr=%.3f;capacity=%.0f;cells=%d;drag=%.3f;range=400;",
                askTwr, askCap, askCells, askDrag)));

        check("the spec is echoed, not the live airframe: twr " + r(asked.get("twr")),
                Math.abs(asked.get("twr") - askTwr) < 1e-6
                        && Math.abs(stock.get("twr") - live.twr) < 1e-6);
        check("the pack it was asked for is answered for, got " + r(asked.get("cells")) + " cells",
                asked.get("cells") == askCells);
        check("half the capacity does not last as long, " + r(asked.get("halfMinutes"))
                        + " against " + r(stock.get("halfMinutes")),
                asked.get("halfMinutes") < stock.get("halfMinutes"));
        check("a draggier airframe is slower for all its extra thrust, " + r(asked.get("topKph"))
                        + " against " + r(stock.get("topKph")),
                asked.get("topKph") < stock.get("topKph") * askTwr / live.twr);
        check("the link setting travels in the spec too, got " + r(asked.get("videoM")),
                Math.abs(asked.get("videoM") - 400 * 1.15) < 1);
        check("a good spec is not reported as clamped",
                !Predict.numbers(live, 150, "twr=4.0;capacity=1300;").contains("clamped"));

        // The screen will send keys this does not read, and a pilot editing a file by hand will
        // send nonsense. Neither may take the build page down.
        check("keys it does not read are ignored",
                parse(Predict.numbers(live, 150, "rateYaw=900;nonsense=1;")).get("twr") == live.twr);
        check("so is rubbish, and an empty spec is the live drone",
                parse(Predict.numbers(live, 150, ";;=4;twr=;x")).get("twr") == live.twr);
    }

    /**
     * A shop window may not promise what the shop will not build.
     *
     * The settings page clamps every one of these silently, so a spec that slipped past the same
     * limits would predict an airframe nobody can install - and the screen says which knob it
     * was, rather than quietly answering about a different drone.
     */
    private static void aSpecCannotAskForWhatTheGameRefuses() {
        String line = Predict.numbers(new Quad(), 150, "twr=50;capacity=99999;cells=12;");
        Map<String, Double> p = parse(line.replaceAll("clamped=[^;]*;", ""));
        check("thrust is held at the game's ceiling of 12, got " + r(p.get("twr")),
                Math.abs(p.get("twr") - 12) < 1e-6);
        check("so is the pack, at 10000 mAh, got " + r(p.get("capacity")),
                Math.abs(p.get("capacity") - 10000) < 1e-6);
        check("and the cell count, at 8, got " + r(p.get("cells")), p.get("cells") == 8);
        check("and every clamped knob is named: " + line,
                line.contains("clamped=") && line.contains("twr")
                        && line.contains("capacity") && line.contains("cells"));
    }

    /**
     * A build is worth predicting only if the prediction answers to the parts - and this is
     * where the first version of this test was wrong about the model, which is worth writing
     * down because the build screen is about to make the same mistake.
     *
     * Mass on its own is not a performance figure here. twr is a RATIO - max thrust over weight
     * - so doubling the mass while leaving twr at nine doubles the thrust as well, and the drag
     * coefficients do not change, so the heavy one flies FASTER: 270 against 192. That is the
     * model being consistent, not the model being wrong. What a heavier battery really does to
     * a quad is leave the motors as they were, which lowers twr - and that is the number the
     * screen has to work out from the parts and hand us. A screen that only raises the mass
     * will promise a heavier drone is quicker.
     */
    private static void heavierIsSlower() {
        Quad light = new Quad();
        Quad heavy = new Quad();
        heavy.mass = light.mass * 2;
        heavy.twr = light.twr / 2;              // the same motors under twice the weight
        double a = parse(Predict.numbers(light, 150)).get("topKph");
        double b = parse(Predict.numbers(heavy, 150)).get("topKph");
        check("the same motors under twice the weight fly slower, "
                + r(b) + " against " + r(a), b < a);

        Quad sameMotors = new Quad();
        sameMotors.mass = light.mass * 2;       // twr left alone: twice the thrust as well
        double c = parse(Predict.numbers(sameMotors, 150)).get("topKph");
        check("while mass alone, at the same ratio, flies faster - twr is a ratio, "
                + r(c) + " against " + r(a), c > a);
    }

    private static void biggerPackLastsLonger() {
        Quad small = new Quad();
        Quad big = new Quad();
        big.capacityMah = small.capacityMah * 2;
        double a = parse(Predict.numbers(small, 150)).get("halfMinutes");
        double b = parse(Predict.numbers(big, 150)).get("halfMinutes");
        // Not twice as long: a bigger pack is also a harder worked one by the end of it.
        check("twice the capacity flies longer, " + r(b) + " against " + r(a), b > a * 1.3);
    }

    /**
     * The one that matters. Predict copies the airframe by reflection, and the copy must not be
     * sharing the live drone's position, velocity or pose: handing those arrays to a simulation
     * would fly the drone the pilot is holding. Fifteen minutes of model time are run against a
     * quad sitting at a known place with a known pack, and afterwards it must be exactly where
     * it was.
     */
    private static void predictingDoesNotMoveTheDrone() {
        Quad live = new Quad();
        live.reset(10, 20, 30, 90);
        live.armed = true;
        live.throttle = 0.4;
        for (int i = 0; i < 50; i++) live.step(0.02);
        double[] pos = live.pos.clone();
        double[] vel = live.vel.clone();
        double[] q = live.q.clone();
        double mah = live.mah, volts = live.volts, maxLean = live.maxLean;
        boolean angle = live.angleMode;

        Predict.numbers(live, 150);
        // And the same for the shop window, which is the path that writes into an airframe.
        // Taken from the drone itself, not written out here: this check is about the live
        // drone being left alone, and a list of expected numbers in a test only means that
        // changing a default breaks a test that was never about defaults.
        double wasTwr = live.twr, wasMass = live.mass, wasMah2 = live.capacityMah;
        double wasDrag = live.dragScale;
        int wasCells = live.cells;
        Predict.numbers(live, 150, "twr=12;mass=4;cells=8;capacity=9000;drag=2.5;maxLean=80;");

        check("the drone did not move while being predicted",
                pos[0] == live.pos[0] && pos[1] == live.pos[1] && pos[2] == live.pos[2]);
        check("its speed did not change",
                vel[0] == live.vel[0] && vel[1] == live.vel[1] && vel[2] == live.vel[2]);
        check("its attitude did not change",
                q[0] == live.q[0] && q[1] == live.q[1] && q[2] == live.q[2] && q[3] == live.q[3]);
        check("its pack was not drained, " + r(mah) + " mAh still",
                mah == live.mah && volts == live.volts);
        check("and the lean limit the prediction leans past is back where it was",
                maxLean == live.maxLean && angle == live.angleMode);
        check("a spec did not rebuild the drone under the pilot: twr " + r(live.twr)
                        + ", mass " + r(live.mass) + ", " + live.cells + " cells",
                live.twr == wasTwr && live.mass == wasMass && live.cells == wasCells
                        && live.capacityMah == wasMah2 && live.dragScale == wasDrag);
    }

    private static Map<String, Double> parse(String line) {
        Map<String, Double> out = new HashMap<>();
        for (String part : line.split(";")) {
            if (part.isEmpty()) continue;
            String[] kv = part.split("=", 2);
            check("every field parses: " + part, kv.length == 2);
            out.put(kv[0], Double.parseDouble(kv[1]));
        }
        return out;
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what);
        System.out.println("  ok: " + what);
    }

    private static String r(double v) { return String.format(java.util.Locale.ROOT, "%.2f", v); }

    private PredictTest() {}
}
