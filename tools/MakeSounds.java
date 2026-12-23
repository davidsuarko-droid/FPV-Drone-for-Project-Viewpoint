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
 * With the linking exception in LICENSE-EXCEPTION.md (GPL section 7).
 */

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Random;

/**
 * Makes the mod's sounds, so nothing has to be shipped from anywhere else.
 *
 * Not the motors: those are tools/make_motor.py.
 *
 *   javac -d out tools/MakeSounds.java && java -cp out MakeSounds mod/42/media/sound
 */
public final class MakeSounds {
    private static final int RATE = 44100;

    public static void main(String[] args) throws IOException {
        Path dir = Paths.get(args.length > 0 ? args[0] : "mod/42/media/sound");
        Files.createDirectories(dir);
        Files.write(dir.resolve("fpv_crash.wav"), wav(crash()));
        Files.write(dir.resolve("fpv_static.wav"), wav(staticBurst()));
        System.out.println("written to " + dir.toAbsolutePath());
    }

    /** A short crack and tumble for hitting something. */
    private static double[] crash() {
        int n = RATE * 7 / 10;
        double[] out = new double[n];
        Random rnd = new Random(5);
        double low = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / RATE;
            double white = rnd.nextDouble() * 2 - 1;
            low += (white - low) * 0.06;
            double crack = white * Math.exp(-t * 28);          // the plastic snapping
            double thud = low * 2.2 * Math.exp(-t * 9);        // the body hitting the ground
            double skitter = white * 0.25 * Math.exp(-t * 3) * (Math.sin(2 * Math.PI * 37 * t) > 0 ? 1 : 0.2);
            out[i] = crack + thud + skitter;
        }
        normalise(out, 0.9);
        return out;
    }

    /**
     * The picture breaking up for a moment: static, the way an analogue link answers a knock.
     *
     * Not a sound of glass. The pilot asked for this specifically, and the reason is good: the
     * game already plays glass at the window, and that is what glass is supposed to sound like
     * - from where the character is standing, and only if they are near enough. What the
     * goggles add is not a second window breaking but the link flinching: the drone has just
     * taken a hit, and for a tenth of a second the feed hisses. A shatter of our own was tried
     * and it sounded like a second, closer window, which is a lie about where the pilot is.
     *
     * Band limited noise, because a radio link is: everything above a few kilohertz is gone in
     * the receiver, so the burst is noise pushed through a one pole low pass, with a crackle of
     * its own at the front and a quick decay.
     */
    private static double[] staticBurst() {
        int n = RATE * 2 / 5;
        double[] out = new double[n];
        Random rnd = new Random(23);
        double lp = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / RATE;
            double white = rnd.nextDouble() * 2 - 1;
            lp += (white - lp) * 0.30;                       // the receiver's own band
            double body = lp * 2.0 * Math.exp(-t * 11);
            // The front of it: a few hard crackles, like a sync pulse being lost.
            double crack = (rnd.nextDouble() < 0.06 ? white : 0) * Math.exp(-t * 30) * 0.8;
            out[i] = body + crack;
        }
        normalise(out, 0.85);
        return out;
    }

    /**
     * A pane going, and then the pieces landing.
     *
     * The drone used to play the crash clip for this, because that was the only bang there
     * was, and the pilot heard it for what it is: a hiss, like static at an explosion. Glass
     * is the opposite of a thud - almost nothing below two kilohertz - so the body here is
     * white noise with the low end differentiated out of it, decaying fast, and the tail is a
     * couple of dozen short bright rings scattered over half a second, which is what shards
     * on a floor actually are.
     */
    private static double[] glass() {
        int n = RATE * 9 / 10;
        double[] out = new double[n];
        Random rnd = new Random(11);
        double hp = 0, prev = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / RATE;
            double white = rnd.nextDouble() * 2 - 1;
            // A one pole difference, which is all the high pass this needs.
            hp = 0.85 * (hp + white - prev);
            prev = white;
            out[i] = hp * Math.exp(-t * 26) * 0.9;
        }
        for (int k = 0; k < 20; k++) {
            int at = (int) (RATE * (0.03 + rnd.nextDouble() * 0.55));
            double freq = 2200 + rnd.nextDouble() * 4400;
            double amp = 0.30 * (1 - (double) at / n);
            for (int i = at; i < Math.min(n, at + RATE / 12); i++) {
                double dt = (double) (i - at) / RATE;
                out[i] += Math.sin(2 * Math.PI * freq * dt) * amp * Math.exp(-dt * 55);
            }
        }
        normalise(out, 0.92);
        return out;
    }

    private static void normalise(double[] buf, double peak) {
        double max = 1e-9;
        for (double v : buf) max = Math.max(max, Math.abs(v));
        double k = peak / max;
        for (int i = 0; i < buf.length; i++) buf[i] *= k;
    }

    /** 16 bit mono PCM wav. */
    private static byte[] wav(double[] samples) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        for (double s : samples) {
            int v = (int) Math.round(Math.max(-1, Math.min(1, s)) * 32767);
            data.write(v & 0xFF);
            data.write((v >> 8) & 0xFF);
        }
        byte[] pcm = data.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write("RIFF".getBytes("US-ASCII"));
        writeInt(out, 36 + pcm.length);
        out.write("WAVEfmt ".getBytes("US-ASCII"));
        writeInt(out, 16);
        writeShort(out, 1);                 // PCM
        writeShort(out, 1);                 // mono
        writeInt(out, RATE);
        writeInt(out, RATE * 2);            // bytes per second
        writeShort(out, 2);                 // block align
        writeShort(out, 16);                // bits
        out.write("data".getBytes("US-ASCII"));
        writeInt(out, pcm.length);
        out.write(pcm);
        return out.toByteArray();
    }

    private static void writeInt(ByteArrayOutputStream o, int v) {
        o.write(v & 0xFF); o.write((v >> 8) & 0xFF); o.write((v >> 16) & 0xFF); o.write((v >> 24) & 0xFF);
    }

    private static void writeShort(ByteArrayOutputStream o, int v) {
        o.write(v & 0xFF); o.write((v >> 8) & 0xFF);
    }

    private MakeSounds() {}
}
