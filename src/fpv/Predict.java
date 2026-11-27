package fpv;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * What the build screen says about an airframe, worked out by the flight model itself.
 *
 * The screen used to answer this with formulas of its own: thrust from the motor and the props,
 * a top speed of 45*sqrt(T/W)*(1.2/drag), a flight time of capacity over hover current times a
 * "game" factor of one and a half. Each of those is a second model of something this one already
 * decides, and two models of one quad disagree the first time anybody touches a coefficient -
 * the pilot would catch it in a single flight, with the shop window promising a hundred and
 * thirty-five and the air giving a hundred and sixty. So the screen asks instead, and this is the
 * answer: the real Quad, flown by the real step(), for a few minutes of model time.
 *
 * These are paper figures on purpose - twenty degrees, no wind, no rain, a fresh pack. Today's
 * weather has its own line on the screen, which is where the pilot should see what the cold
 * takes off them, because that is a different question from what the build is worth.
 */
final class Predict {
    private Predict() {}

    /** Where the goggles start saying LAND NOW, so where a flight is over. */
    private static final double LAND_AT = 0.25;
    /** Seconds per call into the model. step() splits it into its own 500 Hz loop regardless. */
    private static final double STEP = 0.02;

    /** "key=value;" for the build screen, about the drone as it is now. */
    static String numbers(Quad live, double rangeM) {
        return numbers(live, rangeM, null);
    }

    /**
     * "key=value;" for the build screen, about a build that may not exist yet.
     *
     * This is the shop window, and it is what a build page is for: swap the pack, see what
     * happened to the four numbers at the bottom, swap it back. Without it, comparing two packs
     * means installing one of them - which rewrites the settings of the drone the pilot actually
     * flies, twice, to answer a question. So a spec is a build described rather than built, in
     * the same words the settings page uses, and nothing about the live drone changes.
     *
     * Keys it reads: mass, twr, drag, cells, capacity, packR, maxAmps, maxLean, range. Anything
     * else is ignored - rates, channels and the camera move none of these numbers. Whatever the
     * spec leaves out is taken from the drone as it is now.
     */
    static String numbers(Quad live, double rangeM, String spec) {
        java.util.Map<String, Double> asked = parse(spec);
        StringBuilder clamped = new StringBuilder();
        Quad shown = copy(live, asked, clamped);
        if (asked.containsKey("range")) {
            rangeM = lim("range", asked.get("range"), 20, 5000, clamped);
        }
        double tilted = steadyKph(shown, shown.maxLean);
        // The fastest it can fly at all, which is not the fastest angle mode will let it.
        // Leaning further trades lift for speed, and a nine-to-one quad can give away most of
        // its lift before it stops holding height - that is the number "how fast is this build"
        // actually asks for, and steadyKph refuses the leans that sink.
        double top = tilted;
        for (double lean = 10; lean <= 85; lean += 5) top = Math.max(top, steadyKph(shown, lean));

        StringBuilder b = new StringBuilder();
        // Echoed back on purpose: the screen should show which airframe these numbers are about,
        // and the one it asked about is a different thing the moment a part is outside what the
        // game will build.
        put(b, "twr", shown.twr);
        put(b, "massKg", shown.mass);
        put(b, "cells", shown.cells);
        put(b, "capacity", shown.capacityMah);
        put(b, "hoverThr", 1 / Math.sqrt(Math.max(1.05, shown.twr * shown.compensated())));
        put(b, "tiltedKph", tilted);
        put(b, "topKph", top);
        // Not minMinutes and maxMinutes, which is what these were called until a weak build
        // went through: a two-to-one airframe hovers at 0.69 of the stick, which costs MORE
        // current than half throttle, so "max" came out at 1.7 minutes against a "min" of 3.6.
        // The two numbers are two ways of flying, not bounds, and a crafting game is full of the
        // builds where the order swaps. Named for what they are now.
        put(b, "halfMinutes", minutes(shown, 0.5));
        double hoverRun = minutes(shown, -1);
        put(b, "hoverMinutes", hoverRun);
        // And whether it hovers at all. The junk build above needs full throttle to hold height
        // before the pack is done, so its hover figure is the time until it stopped hovering -
        // a different thing, and the screen should say so rather than print a smaller number.
        put(b, "canHover", hovered ? 1 : 0);
        // Where the stick sits to hold a hover on the last of the pack. A formula gives the
        // first figure and nothing gives this one. The sag compensation keeps it where it was
        // for as long as the pack has the thrust; a build whose pack runs out of it first
        // shows here, where the same hover costs more stick than it did on takeoff.
        put(b, "hoverThrEnd", endThrottle);
        put(b, "rangeM", rangeM);
        // Where the picture goes, in the open: the link has 15 per cent of headroom over its
        // rated range, and every wall between the antennas eats into what is left.
        put(b, "videoM", rangeM * 1.15);
        // Which asked-for knobs the game would not have accepted. Empty almost always, and when
        // it is not, the screen has offered a part the game would have clamped without saying
        // so - which is the one way a shop window can still lie after all of this.
        if (clamped.length() > 0) b.append("clamped=").append(clamped).append(';');
        return b.toString();
    }

    /**
     * A build described in the settings page's own words, with the settings page's own limits.
     *
     * The limits are stated here as well as in Drone's settings reader. That duplicate is worth
     * it: a spec that slipped past them would have this screen predict an airframe the game
     * refuses to build, and the pilot would read a promise nothing can keep. The names are the
     * settings file's rather than the field names, so the screen has one vocabulary both for
     * describing a build and for installing it.
     */
    static void applySpec(Quad q, java.util.Map<String, Double> spec, StringBuilder bad) {
        for (java.util.Map.Entry<String, Double> e : spec.entrySet()) {
            double v = e.getValue();
            switch (e.getKey()) {
                case "mass":     q.mass = lim("mass", v, 0.02, 5, bad); break;
                case "twr":      q.twr = lim("twr", v, 1.5, 12, bad); break;
                case "drag":     q.dragScale = lim("drag", v, 0.3, 2.5, bad); break;
                case "capacity": q.capacityMah = lim("capacity", v, 100, 10000, bad); break;
                case "maxAmps":  q.maxAmps = lim("maxAmps", v, 5, 300, bad); break;
                case "maxLean":  q.maxLean = lim("maxLean", v, 5, 80, bad); break;
                // Milliohms in the settings file, ohms in the model, exactly as Drone reads it.
                case "packR":    q.resistance = lim("packR", v, 4, 150, bad) / 1000.0; break;
                case "cells":
                    q.cells = (int) lim("cells", v, 1, 8, bad);
                    // The thrust figure is rated at the nominal pack voltage, so a pack with
                    // more cells in it is a different drone, not just a longer flight.
                    q.hoverVolts = q.cells * 3.7;
                    break;
                default: break;     // range belongs to the link, the rest moves none of this
            }
        }
    }

    private static double lim(String name, double v, double lo, double hi, StringBuilder bad) {
        if (!Double.isFinite(v)) return lo;
        if (v < lo || v > hi) {
            if (bad.length() > 0) bad.append(' ');
            bad.append(name);
        }
        return Math.max(lo, Math.min(hi, v));
    }

    /** A spec, or an empty map when nothing was asked. Rubbish in it is ignored, never thrown. */
    static java.util.Map<String, Double> parse(String spec) {
        java.util.Map<String, Double> out = new java.util.LinkedHashMap<>();
        if (spec == null) return out;
        for (String part : spec.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            try {
                out.put(part.substring(0, eq).trim(),
                        Double.parseDouble(part.substring(eq + 1).trim()));
            } catch (NumberFormatException ignored) {
                // A key the screen sent wrong is a key this prediction does without.
            }
        }
        return out;
    }

    /**
     * How fast it settles at one lean angle, kilometres an hour, full throttle.
     *
     * Flown rather than solved: three different drags act here - the body's own by axis, the
     * rotor drag in the plane of the discs, which scales with the thrust being made, and the
     * overall scale knob - and they do not combine into an expression anybody would trust.
     * A lean it cannot hold height at is not a speed it can fly, so that answers zero.
     */
    private static double steadyKph(Quad ready, double leanDeg) {
        Quad q = copy(ready);
        q.angleMode = true;
        q.maxLean = leanDeg;
        q.throttle = 1;
        q.stickPitch = 1;
        double fastest = 0;
        for (double t = 0; t < 15; t += STEP) {
            q.step(STEP);
            // The first moment is the motors spooling up, when everything sinks a little.
            if (t > 3 && q.vel[2] < -0.5) return 0;
            fastest = Math.max(fastest, Math.hypot(q.vel[0], q.vel[1]));
        }
        return fastest * 3.6;
    }

    /**
     * Minutes until the pack is where the goggles say land, at a fixed throttle, or hovering
     * when fixedThrottle is negative.
     *
     * Hovering is not a throttle setting, it is a height held. As the pack sags the same stick
     * makes less thrust and the pilot feeds in more, so the current climbs all flight - which is
     * most of the reason a flight time is not capacity over a hover current. The stick here is
     * worked out by inverting the model's own thrust law rather than by a controller of its own:
     * thrust is twr * weight * throttle^2, so the throttle for a wanted acceleration is simply
     * the square root of it, and what sag and the ESC take off that the next step corrects.
     *
     * Forty minutes is where it stops counting. A pack that outlasts that answers exactly 40,
     * which the screen should read as "forty and more" rather than as a measurement - the
     * alternative is a button that thinks for a second and a half on a ten amp hour pack.
     */
    /** Where the hover stick ended up, filled in by the hovering run of minutes(). */
    private static double endThrottle;
    /** Whether that run held its height all the way, or ran out of stick first. */
    private static boolean hovered;

    private static double minutes(Quad ready, double fixedThrottle) {
        Quad q = copy(ready);
        double hold = q.pos[2];
        if (fixedThrottle < 0) hovered = true;
        for (double t = 0; t < 40 * 60; t += STEP) {
            if (fixedThrottle >= 0) {
                q.throttle = fixedThrottle;
            } else {
                double want = -0.5 * (q.pos[2] - hold) - 1.2 * q.vel[2];
                double stick = Math.sqrt(Math.max(0, 1 + want / 9.81) / Math.max(1.05, q.twr));
                if (stick > 1) hovered = false;      // out of stick: it is sinking from here
                q.throttle = Math.max(0, Math.min(1, stick));
            }
            q.step(STEP);
            if (q.soc() <= LAND_AT) {
                if (fixedThrottle < 0) endThrottle = q.throttle;
                return t / 60;
            }
        }
        return 40;
    }

    /**
     * The same airframe on a fresh pack at twenty degrees, and none of the live drone's state.
     *
     * Every tunable is copied by reflection on purpose: the alternative is a list of thirty
     * field names that silently stops being complete the first time anybody adds a knob, and a
     * build screen quietly predicting the wrong airframe is worse than one that will not open.
     * Only primitives are copied - pos, vel, the quaternion and the wind are arrays, and copying
     * those would hand the prediction the live drone's own arrays to fly, which would move the
     * drone the pilot is flying.
     */
    private static Quad copy(Quad live) {
        return copy(live, java.util.Collections.emptyMap(), new StringBuilder());
    }

    private static Quad copy(Quad live, java.util.Map<String, Double> spec, StringBuilder bad) {
        Quad q = new Quad();
        for (Field f : Quad.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || Modifier.isFinal(f.getModifiers())) continue;
            if (!f.getType().isPrimitive()) continue;
            try {
                f.setAccessible(true);
                f.set(q, f.get(live));
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // A knob that will not copy is one this prediction does without.
            }
        }
        applySpec(q, spec, bad);
        // The spec first, because reset() fills the pack to the voltage the cells it now has
        // would rest at.
        q.reset(0, 0, 100, 0);
        q.armed = true;
        q.angleMode = false;
        q.mode3D = false;
        q.ambientC = 20;
        q.rain = 0;
        q.clearance = Double.POSITIVE_INFINITY;
        return q;
    }

    private static void put(StringBuilder b, String name, double v) {
        b.append(name).append('=').append(Radio.fmt(v)).append(';');
    }
}
