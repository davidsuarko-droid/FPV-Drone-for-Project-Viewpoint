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

import viewpoint.api.patch.Hook;
import viewpoint.api.patch.HookCall;
import viewpoint.api.patch.HookKind;

/**
 * The pilot's hands are on the drone. Flown from the keyboard, W and Space and Ctrl are the drone's
 * and not the character's: without this the character walked off, shoved and crouched with every
 * key that flew. Everything the character does from a keyboard or a gamepad asks the game which of
 * the two it is listening to, and while the hands are busy the answer is neither.
 *
 * A radio pilot keeps the character: the radio is not the keyboard, and walking with a drone up is
 * the point of having one.
 */
public final class Hands {

    private static Object none;

    private Hands() {}

    @Hook.After(target = "zombie.characters.component.CharacterInputComponent", method = "getInputMode",
                descriptor = "()Lzombie/characters/CharacterInputMode;", kind = HookKind.RETURN)
    public static void inputMode(HookCall call) {
        if (!fpv.Drone.handsBusy()) return;
        try {
            if (none == null) none = noInput();
            call.setReturn(none);
        } catch (Throwable t) {
            fpv.Main.warn("cannot keep the keys off the character (" + t + ")");
        }
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static Object noInput() throws ClassNotFoundException {
        return Enum.valueOf((Class) Class.forName("zombie.characters.CharacterInputMode"), "NONE");
    }
}
