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

package fpv;

/**
 * The little camera's exposure catching up with the light.
 *
 * A real FPV camera meters the middle of its frame and takes a moment to follow: fly out of a
 * dark house into daylight and the picture is blown white, then settles; turn from a lamp into
 * the dark and it is black, then lifts. Looking into a light, the rest of the frame goes milky.
 *
 * The picture underneath is whatever the player's own shaders made of the world, and that look
 * is theirs (DVD 08.12.2026: "чтоб сильно внешний вид не менялся"). So the camera never settles
 * anywhere of its own: once it has caught up the gain is 1 and the picture is exactly as it was.
 * Only the catching up shows - brighter than it should be for a moment after the light grew,
 * darker after it fell.
 *
 * What the camera sees comes from a tiny copy of the frame (about 15 x 8), read back two frames
 * late so the read never waits for the video card (Fisheye#meterRead).
 */
public final class Exposure {
    private Exposure() {}

    static final double UP = 0.35;          // seconds to catch up when the light grows
    static final double DOWN = 0.9;         // ...and when it falls: opening up is slower
    static final double STRENGTH = 0.6;     // how much of the difference shows
    static final double GAIN_MIN = 0.5, GAIN_MAX = 2.5;

    private static double seen = Double.NaN;    // log brightness the camera is set for
    private static double glare;                // 0..1, eased
    private static long at;

    /**
     * What the camera meters in one small picture: { centre weighted log brightness, how much of
     * the frame is a light (0..1), the brightness a light starts at }.
     * A light is what stands well clear of the rest, not what is merely white: a snowfield at
     * noon is not a lamp, and it does not glow.
     * @param rgba bytes as the video card gives them, rows from the bottom
     */
    static double[] meter(byte[] rgba, int w, int h) {
        int n = w * h;
        double[] lum = new double[n];
        double log = 0, weights = 0, mean = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x, b = i * 4;
                double l = 0.2126 * (rgba[b] & 255) / 255.0 + 0.7152 * (rgba[b + 1] & 255) / 255.0
                        + 0.0722 * (rgba[b + 2] & 255) / 255.0;
                lum[i] = l;
                double dx = (x + 0.5) / w - 0.5, dy = (y + 0.5) / h - 0.5;
                double wt = 0.25 + Math.exp(-(dx * dx + dy * dy) / 0.08);
                log += wt * Math.log(l + 0.02);
                weights += wt;
                mean += l;
            }
        }
        mean /= n;
        double threshold = Math.max(0.8, mean + 0.3);
        double lit = 0;
        for (double l : lum) if (l > threshold) lit++;
        return new double[] { log / weights, lit / n, threshold };
    }

    /**
     * One frame on: { gain, glare 0..1, threshold }. The first meter after reset is taken as it
     * is, so a flight starts with the camera already set.
     */
    static double[] step(double[] metered, double dt) {
        double l = metered[0];
        if (Double.isNaN(seen)) seen = l;
        double tau = l > seen ? UP : DOWN;
        double gain = Math.exp(STRENGTH * (l - seen));
        seen += (l - seen) * (1 - Math.exp(-dt / tau));
        // A light in the frame: quick to flood, slower to clear.
        double want = Math.min(1, metered[1] * 6);
        glare += (want - glare) * (1 - Math.exp(-dt / (want > glare ? 0.08 : 0.4)));
        return new double[] { Math.max(GAIN_MIN, Math.min(GAIN_MAX, gain)), glare, metered[2] };
    }

    /** One frame on, timed by the clock. */
    static double[] step(double[] metered) {
        long now = System.nanoTime();
        double dt = at == 0 ? 1.0 / 60 : Math.min(0.25, (now - at) / 1e9);
        at = now;
        return step(metered, dt);
    }

    /** Not flying: the next flight starts with a camera that is already set. */
    static void reset() {
        seen = Double.NaN;
        glare = 0;
        at = 0;
    }
}
