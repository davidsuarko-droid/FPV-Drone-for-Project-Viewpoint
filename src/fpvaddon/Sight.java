/*
 * FPV Drone for Project Viewpoint
 * Copyright (C) 2026 ViewpointFPVDrone authors
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version. See <https://www.gnu.org/licenses/> for the full text.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * With the linking exception in LICENSE-EXCEPTION.md (GPL section 7).
 */
package fpvaddon;

import java.lang.reflect.Method;
import viewpoint.api.patch.Hook;
import viewpoint.api.patch.HookCall;
import viewpoint.api.patch.HookKind;

/**
 * What the drone sees, the game counts as seen. The game fades out every zombie the character
 * cannot see, and one faded under 0.03 is animated a frame in several - so through the drone's
 * camera, far from the character, zombies vanished and ran in jumps, ten times too fast
 * (27.11.2026). Near the drone they are made seen, and so whole and smooth again. While this hook
 * is not in, Drone.seen does the same from the tick.
 */
public final class Sight {

    private static Method setAlpha, getX, getY, getZ;
    private static boolean broken;

    /** One zombie at a time is watched for a missing body, and one report a session is enough. */
    private static Object suspect;
    private static long since;
    private static boolean told;

    private Sight() {}

    @Hook.After(target = "zombie.characters.IsoZombie", method = "updateAlpha",
                descriptor = "(IFF)V", kind = HookKind.OBSERVE)
    public static void alpha(HookCall call) {
        if (broken || !fpv.Drone.flying()) return;
        fpv.Drone.sightAt = System.nanoTime();
        try {
            Object z = call.self();
            if (setAlpha == null) {
                Class<?> c = Class.forName("zombie.characters.IsoZombie");
                getX = c.getMethod("getX");
                getY = c.getMethod("getY");
                getZ = c.getMethod("getZ");
                setAlpha = c.getMethod("setAlphaAndTarget", int.class, float.class);
            }
            double x = ((Number) getX.invoke(z)).doubleValue(), y = ((Number) getY.invoke(z)).doubleValue();
            if (!fpv.Drone.nearDrone(x, y, ((Number) getZ.invoke(z)).doubleValue())) return;
            if (!told) watch(z, x, y, (Integer) call.arg(0));
            setAlpha.invoke(z, call.arg(0), 1f);
        } catch (Throwable t) {
            broken = true;
            fpv.Main.warn("zombies near the drone stay as the character sees them (" + t + ")");
        }
    }

    /**
     * Flames with nobody in them (19.12.2026, a tester's video): the game takes the model off a
     * zombie it counts as unseen, and Viewpoint draws the fire without asking for a body. The
     * alpha above should prevent that and did not, so a zombie two seconds in the middle of the
     * picture without a model says in console.txt what the game thought of it.
     */
    private static void watch(Object z, double x, double y, int player) {
        if (suspect != null && z != suspect && System.currentTimeMillis() - since < 5000) return;
        try {
            Class<?> c = z.getClass();
            boolean culled = false, bare = false;
            if (fpv.Drone.inFrame(x, y)) {
                culled = (Boolean) c.getMethod("isSceneCulled").invoke(z);
                // Viewpoint leaves a body out as well while its texture is still to be made.
                Object model = c.getMethod("getModelInstance").invoke(z);
                bare = model == null || model.getClass().getField("tex").get(model) == null;
            }
            if (!culled && !bare) {
                if (z == suspect) suspect = null;
                return;
            }
            long now = System.currentTimeMillis();
            if (z != suspect) { suspect = z; since = now; }
            if (now - since < 2000) return;
            told = true;
            suspect = null;
            Object legs = c.getField("legsSprite").get(z), def = legs.getClass().getField("def").get(legs);
            fpv.Main.warn(String.format(java.util.Locale.ROOT, "a zombie in the drone's frame has no body: "
                    + "%.0f squares from the launch point, taken off by the game %s, no texture %s, alpha %s, "
                    + "sprite alpha %s, on fire %s, fake dead %s",
                    fpv.Drone.fromLaunch(x, y), culled, bare, c.getMethod("getAlpha", int.class).invoke(z, player),
                    def.getClass().getField("alpha").get(def), c.getMethod("isOnFire").invoke(z),
                    c.getMethod("isFakeDead").invoke(z)));
        } catch (Throwable t) {
            told = true;
            fpv.Main.warn("cannot tell why a zombie has no body (" + t + ")");
        }
    }
}
