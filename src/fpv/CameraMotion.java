package fpv;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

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

    /**
     * OldPoint (workshop 3815999052): while its overhead view is on, it rewrites Viewpoint's eye,
     * direction and field of view every frame, whatever view the drone asked for - the goggles
     * would show the pilot from above. Its own mode switch takes it out (1 = first person) and
     * puts it back after (3 = overhead).
     *
     * Putting it back is asked a quarter of a second after the drone has let go, and again every
     * quarter second until it holds, for a second and a half (DVD 11.12.2026: off the goggles it
     * came back in third person). Asked in the same frame, it went up and was knocked straight
     * back down: the log has Viewpoint's own hand-back, first person then third, in the very next
     * two frames. A refusal (paused, a window open) does not count against the second and a half.
     */
    static String oldPoint = "oldpoint.viewpoint.Bridge";
    private static Method overhead, mode;
    private static boolean opLooked, opHeld, opWas;
    private static int opWait;
    static final int OP_EVERY = 15, OP_GIVE_UP = 90;   // frames

    private static boolean opFound() {
        if (!opLooked) {
            opLooked = true;
            Class<?> c = find(oldPoint);
            try {
                overhead = c.getMethod("topDownActive");
                mode = c.getMethod("requestCameraMode", int.class);
                Main.info("OldPoint found: its overhead view steps aside while the goggles are on");
            } catch (Throwable t) {
                overhead = mode = null;
            }
        }
        return overhead != null;
    }

    /** OldPoint's overhead view is on now. False without the mod. */
    static boolean overheadOn() {
        if (!opFound()) return false;
        try { return (Boolean) overhead.invoke(null); } catch (Throwable t) { return false; }
    }

    /** Every frame. True while the goggles have the view, its hand-back included. */
    static void holdOverhead(boolean on) {
        if (!on && !opHeld) return;
        if (!opFound()) return;
        try {
            boolean over = (Boolean) overhead.invoke(null);
            if (on) {
                if (!opHeld) opWas = over;
                if (over) mode.invoke(null, 1);
                opHeld = true;
                opWait = 0;
                return;
            }
            if (!opWas || over || ++opWait > OP_GIVE_UP) { opHeld = false; return; }
            if (opWait % OP_EVERY == 0 && !(Boolean) mode.invoke(null, 3)) opWait = 1;   // refused: wait on
        } catch (Throwable t) {
            overhead = null;
            Main.warn("OldPoint: could not " + (on ? "leave" : "return to") + " its overhead view (" + t + ")");
        }
    }

    private static Class<?> find(String cls) {
        // ZombieBuddy may load each mod's jar apart: ours first, then the thread's, then the game's.
        for (ClassLoader l : new ClassLoader[] { CameraMotion.class.getClassLoader(),
                Thread.currentThread().getContextClassLoader(), ClassLoader.getSystemClassLoader() }) {
            try {
                return Class.forName(cls, false, l);
            } catch (Throwable t) {
                // not in this one
            }
        }
        return null;
    }

    private static Field field(String cls, String name) {
        try {
            Field f = find(cls).getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Tests only. */
    static void forget() {
        looked = held = was = false; enabled = lastSig = null;
        opLooked = opHeld = opWas = false; opWait = 0; overhead = mode = null;
    }

    private CameraMotion() {}
}
