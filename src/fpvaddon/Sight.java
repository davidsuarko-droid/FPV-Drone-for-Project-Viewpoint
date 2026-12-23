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
 * (DVD 27.11.2026). Near the drone they are made seen, and so whole and smooth again.
 */
public final class Sight {

    private static Method setAlpha, getX, getY, getZ;
    private static boolean broken;

    private Sight() {}

    @Hook.After(target = "zombie.characters.IsoZombie", method = "updateAlpha",
                descriptor = "(IFF)V", kind = HookKind.OBSERVE)
    public static void alpha(HookCall call) {
        if (broken || !fpv.Drone.flying()) return;
        try {
            Object z = call.self();
            if (setAlpha == null) {
                Class<?> c = Class.forName("zombie.characters.IsoZombie");
                getX = c.getMethod("getX");
                getY = c.getMethod("getY");
                getZ = c.getMethod("getZ");
                setAlpha = c.getMethod("setAlphaAndTarget", int.class, float.class);
            }
            if (!fpv.Drone.nearDrone(((Number) getX.invoke(z)).doubleValue(),
                    ((Number) getY.invoke(z)).doubleValue(), ((Number) getZ.invoke(z)).doubleValue())) return;
            setAlpha.invoke(z, call.arg(0), 1f);
        } catch (Throwable t) {
            broken = true;
            fpv.Main.warn("zombies near the drone stay as the character sees them (" + t + ")");
        }
    }
}
