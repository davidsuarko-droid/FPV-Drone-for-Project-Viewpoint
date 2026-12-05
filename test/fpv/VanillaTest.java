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
 */

package fpv;

import java.io.File;
import java.util.Map;

/**
 * The game's own charges, read out of the install this is built against, and put where the
 * modeller said. The bottoms are the modeller's own numbers (27.11.2026): if the reading or the
 * matrix were wrong, a charge would be somewhere else, or on its side, or a hundred times too big.
 */
public final class VanillaTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        File game = new File(args[0]);
        Map<String, float[]> parts = Airframe.read(Airframe.resource("airframe.mesh"));
        // The modeller's: on the Kamikaze Molotov's bottom at -0.0865 and Noise Maker's at -0.0829.
        Map<String, Double> bottom = Map.of("Molotov", -0.0865, "NoiseMaker", -0.0829);
        for (String[] c : Vanilla.CHARGES) {
            if (c == null) continue;
            File f = new File(game, c[1]);
            float[] raw = Vanilla.model(f);
            check(c[0] + ": the game's file reads as triangles, " + raw.length / 24,
                    raw.length >= 24 * 20 && raw.length % 24 == 0);
            check(c[0] + ": and its picture is there", new File(game, c[2]).isFile());
            for (String where : new String[] { "kamikaze.", "delivery7." }) {
                float[] t = Vanilla.place(raw, parts.get(where + c[0]));
                float[] lo = { 9, 9, 9 }, hi = { -9, -9, -9 };
                boolean unit = true, uv = true;
                for (int i = 0; i < t.length; i += 8) {
                    for (int k = 0; k < 3; k++) { lo[k] = Math.min(lo[k], t[i + k]); hi[k] = Math.max(hi[k], t[i + k]); }
                    double n = Math.sqrt(t[i + 3] * t[i + 3] + t[i + 4] * t[i + 4] + t[i + 5] * t[i + 5]);
                    unit &= Math.abs(n - 1) < 1e-3;
                    uv &= Math.abs(t[i + 6]) < 3 && Math.abs(t[i + 7]) < 3;   // the game tiles some past 1
                }
                String at = String.format(java.util.Locale.ROOT, "x %.3f..%.3f y %.3f..%.3f z %.3f..%.3f",
                        lo[0], hi[0], lo[1], hi[1], lo[2], hi[2]);
                check(c[0] + " on the " + where + " under the frame and within it, " + at,
                        lo[0] > -0.07 && hi[0] < 0.07 && lo[1] > -0.13 && hi[1] < 0.13
                        && hi[2] < 0.01 && lo[2] > -0.1 && hi[0] - lo[0] > 0.01);
                check(c[0] + ": its normals are whole and its picture is on it", unit && uv);
                if (where.equals("kamikaze.") && bottom.containsKey(c[0])) {
                    check(c[0] + "'s bottom is where the modeller measured it, " + lo[2],
                            Math.abs(lo[2] - bottom.get(c[0])) < 0.002);
                }
            }
        }
        // The Delivery's lunchbox sticker (DVD 05.12.2026): the game's picture is there, and the
        // modeller's cover sits on the body, a little outside it, with its picture inside 0..1.
        check("the Delivery's lunchbox picture is the game's own and there", new File(game, Vanilla.LID).isFile());
        float[] lid = parts.get("delivery7.lid"), body = parts.get("delivery7.body");
        boolean inPicture = lid != null && lid.length >= 8 * 3 * 100;
        float[] lo = { 9, 9, 9 }, hi = { -9, -9, -9 }, blo = { 9, 9, 9 }, bhi = { -9, -9, -9 };
        for (int i = 0; lid != null && i < lid.length; i += 8) {
            for (int k = 0; k < 3; k++) { lo[k] = Math.min(lo[k], lid[i + k]); hi[k] = Math.max(hi[k], lid[i + k]); }
            inPicture &= lid[i + 6] >= 0 && lid[i + 6] <= 1 && lid[i + 7] >= 0 && lid[i + 7] <= 1;
        }
        for (int i = 0; i < body.length; i += 8)
            for (int k = 0; k < 3; k++) { blo[k] = Math.min(blo[k], body[i + k]); bhi[k] = Math.max(bhi[k], body[i + k]); }
        boolean within = true;
        for (int k = 0; k < 3; k++) within &= lo[k] > blo[k] && hi[k] < bhi[k] && hi[k] - lo[k] > 0.02;
        check("the lunchbox sticker is a cover on the Delivery's body, its picture on it", inPicture && within);
        System.out.println("VanillaTest: " + checks + " checks passed");
    }

    private static void check(String what, boolean ok) {
        if (!ok) throw new AssertionError(what);
        checks++;
        System.out.println("  ok: " + what);
    }
}
