/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package fpv;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * While the drone is in the air the transmitter flies it and nothing else. A radio in USB
 * joystick mode looks like an ordinary gamepad to the game, so the same sticks would walk and
 * aim the character at the same time.
 *
 * The dead zones of the four axes the character uses are widened past full stick while flying
 * and put back on landing, so the keyboard and the mouse keep working and the character stays
 * yours to move. They are set on the controller itself and not on the game's joypad record:
 * the game refreshes that record from the controller every time it reads an axis, so a value
 * written there is gone again within the frame.
 *
 * Everything is reached by name - the game's classes are built for a newer Java than this jar -
 * and any failure just means the drone flies without the separation.
 */
final class GamePad {
    private static final float MUTED = 2.0f;              // past anything a stick can reach

    private static Object controller;                     // org.lwjglx.input.Controller
    private static Method getDeadZone, setDeadZone;
    private static int[] axes;                            // movement x/y and aiming x/y
    private static float[] saved;
    private static boolean muted;
    private static boolean broken;

    private GamePad() {}

    /** Call every frame while flying, and once with false when the drone is put away. */
    static synchronized void mute(boolean on) {
        if (broken) return;
        if (!on && !muted) return;
        try {
            if (on) {
                if (!find()) return;
                if (!muted) {
                    for (int i = 0; i < axes.length; i++) saved[i] = deadZone(axes[i]);
                    muted = true;
                    Main.info("transmitter detached from the character while flying");
                }
                for (int i = 0; i < axes.length; i++) {
                    if (deadZone(axes[i]) != MUTED) setDeadZone.invoke(controller, axes[i], MUTED);
                }
            } else if (muted) {
                for (int i = 0; i < axes.length; i++) {
                    setDeadZone.invoke(controller, axes[i], saved[i]);
                }
                muted = false;
                Main.info("transmitter handed back to the character");
            }
        } catch (Throwable t) {
            broken = true;
            muted = false;
            Main.warn("cannot separate the transmitter from the character (" + t + ")");
        }
    }

    private static float deadZone(int axis) throws Exception {
        return ((Number) getDeadZone.invoke(controller, axis)).floatValue();
    }

    private static boolean find() throws Exception {
        if (controller != null) return true;

        Class<?> manager = Class.forName("zombie.input.JoypadManager");
        Object instance = manager.getField("instance").get(null);
        Object pad = manager.getMethod("getFromPlayer", int.class).invoke(instance, 0);
        if (pad == null) return false;                    // no controller bound to the player

        int id = intField(pad, "id");
        int[] wanted = {
            intField(pad, "movementAxisX"), intField(pad, "movementAxisY"),
            intField(pad, "aimingAxisX"), intField(pad, "aimingAxisY"),
        };

        Object input = Class.forName("zombie.GameWindow").getField("GameInput").get(null);
        int axisCount = ((Number) input.getClass().getMethod("getAxisCount", int.class)
                .invoke(input, id)).intValue();
        Object c = input.getClass().getMethod("getController", int.class).invoke(input, id);
        if (c == null) return false;

        int n = 0;
        for (int a : wanted) if (a >= 0 && a < axisCount) n++;
        if (n == 0) return false;
        int[] keep = new int[n];
        int k = 0;
        for (int a : wanted) if (a >= 0 && a < axisCount) keep[k++] = a;

        getDeadZone = c.getClass().getMethod("getDeadZone", int.class);
        setDeadZone = c.getClass().getMethod("setDeadZone", int.class, float.class);
        controller = c;
        axes = keep;
        saved = new float[n];
        return true;
    }

    private static int intField(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.getInt(o);
    }

    /** Forget the controller, so one plugged in later is looked up again. */
    static synchronized void forget() {
        mute(false);
        controller = null;
        axes = null;
    }
}
