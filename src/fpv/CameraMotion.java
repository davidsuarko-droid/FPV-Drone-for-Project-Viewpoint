package fpv;

import java.lang.reflect.Field;

/**
 * Viewpoint Immersive Camera Motion (Bodycam, workshop 3818432217) turns Viewpoint's view after it is
 * built: sway from the mouse, a step from the pilot's feet, a chest mount below the eye, its own lens.
 * Through the goggles the view is the drone's, so its switch is held off while the drone is seen and
 * given back after. DVD 08.12.2026: the mouse tilted the drone, walking made it step.
 *
 * Its Settings.enabled is what it checks every frame; LiveOptions copies Viewpoint's settings window
 * into Settings only when a value there changes, so a forgotten lastSig makes it copy them all again.
 */
final class CameraMotion {
    static String settings = "vpbodycam.Settings", options = "vpbodycam.LiveOptions";

    private static Field enabled, lastSig;
    private static boolean looked, held, was;

    /** Every frame. True while the drone's picture is on: Bodycam off, even if its window turns it on
     *  meanwhile. False: back as it was. */
    static void hold(boolean on) {
        if (!on && !held) return;
        if (!found()) return;
        try {
            if (on) {
                if (!held) was = enabled.getBoolean(null);
                enabled.setBoolean(null, false);
            } else {
                enabled.setBoolean(null, was);
                if (lastSig != null) lastSig.setLong(null, Long.MIN_VALUE);  // read the window again
            }
            held = on;
        } catch (Throwable t) {
            enabled = null;
            Main.warn("Camera Motion: could not " + (on ? "pause" : "resume") + " it (" + t + ")");
        }
    }

    private static boolean found() {
        if (!looked) {
            looked = true;
            enabled = field(settings, "enabled");
            lastSig = field(options, "lastSig");
            if (enabled != null) Main.info("Camera Motion found: paused while the goggles show the drone");
        }
        return enabled != null;
    }

    private static Field field(String cls, String name) {
        // ZombieBuddy may load each mod's jar apart: ours first, then the thread's, then the game's.
        for (ClassLoader l : new ClassLoader[] { CameraMotion.class.getClassLoader(),
                Thread.currentThread().getContextClassLoader(), ClassLoader.getSystemClassLoader() }) {
            try {
                Field f = Class.forName(cls, false, l).getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (Throwable t) {
                // not in this one
            }
        }
        return null;
    }

    /** Tests only. */
    static void forget() { looked = held = was = false; enabled = lastSig = null; }

    private CameraMotion() {}
}
