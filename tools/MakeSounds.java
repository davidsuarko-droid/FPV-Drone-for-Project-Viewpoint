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
 * A quadcopter is four small propellers, and what you hear is the blades passing: a tone at the
 * blade-pass frequency with its harmonics, over the broadband rush of the air they throw down.
 * That is what this writes - a few seconds of it, an exact number of cycles long so it loops with
 * no click, and the game shifts its pitch with the throttle at runtime.
 *
 *   javac -d out tools/MakeSounds.java && java -cp out MakeSounds mod/42/media/sound
 */
public final class MakeSounds {
    private static final int RATE = 44100;

    public static void main(String[] args) throws IOException {
        Path dir = Paths.get(args.length > 0 ? args[0] : "mod/42/media/sound");
        Files.createDirectories(dir);
        Files.write(dir.resolve("fpv_motor.wav"), wav(motor()));
        Files.write(dir.resolve("fpv_crash.wav"), wav(crash()));
        Files.write(dir.resolve("fpv_static.wav"), wav(staticBurst()));
        System.out.println("written to " + dir.toAbsolutePath());
    }

    /** Three seconds of four motors, loopable. */
    private static double[] motor() {
        // Four motors, but not four equal voices.
        //
        // Summing four copies of the same harmonic series a few hertz apart is what a quad
        // really is, and it is also a tremolo: the copies drift in and out of step and the
        // loudness swings between nothing and four times. Measured, the old mix pulsed by 160%
        // of its own level about twelve times a second - which is heard as the sound stuttering,
        // and no amount of work on the 3D side could have fixed it.
        //
        // So one motor carries the note, with its whole series, and the other three add only
        // their upper harmonics, quietly. The loudest part of the sound no longer beats at all;
        // what is left shimmers at around twenty hertz, which the ear takes as grain rather than
        // as stutter. Measured: 36%, and up where it belongs.
        double lead = 317.0;                        // 5 inch two blade prop, about 9500 rpm
        double[] others = { 323.5, 311.0, 329.0 };
        double[] leadHarmonics = { 1.0, 0.55, 0.32, 0.22, 0.14, 0.09 };
        double[] otherHarmonics = { 0, 0.14, 0.10, 0.07, 0.05 };   // no fundamental: that is the
                                                                   // part that must stay steady
        double seconds = 3;
        int n = (int) (RATE * seconds);
        double[] out = new double[n];
        Random rnd = new Random(11);

        // Partials, each with a phase of its own: starting them all at zero piles every crest on
        // the same instant and makes the clip louder at the seam than anywhere else.
        java.util.List<double[]> parts = new java.util.ArrayList<>();   // {frequency, level, phase}
        for (int h = 0; h < leadHarmonics.length; h++) {
            // A whole number of cycles over the whole buffer, so the loop joins with no click;
            // over three seconds that still leaves a third of a hertz of room.
            parts.add(new double[]{ Math.round(lead * (h + 1) * seconds) / seconds,
                                    leadHarmonics[h], rnd.nextDouble() * 2 * Math.PI });
        }
        for (double f0 : others) {
            for (int h = 1; h < otherHarmonics.length; h++) {
                parts.add(new double[]{ Math.round(f0 * (h + 1) * seconds) / seconds,
                                        otherHarmonics[h], rnd.nextDouble() * 2 * Math.PI });
            }
        }

        double hiss = 0, rumble = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / RATE;
            double v = 0;
            for (double[] part : parts) {
                v += part[1] * Math.sin(2 * Math.PI * part[0] * t + part[2]);
            }
            v /= 2.6;

            // The air they throw down - a trace of it, no more. This used to carry a rumble at
            // half the weight of the motors themselves, which was the dirt heard inside the note.
            double white = rnd.nextDouble() * 2 - 1;
            hiss += (white - hiss) * 0.45;
            rumble += (white - rumble) * 0.04;
            v += hiss * 0.03 + rumble * 0.06;
            out[i] = v;
        }
        crossfadeSeam(out, 1800);
        normalise(out, 0.82);
        return out;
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

    /** Fade the end of the buffer into its own start, so a loop has no click at the join. */
    private static void crossfadeSeam(double[] buf, int fade) {
        for (int i = 0; i < fade; i++) {
            double k = (double) i / fade;
            int tail = buf.length - fade + i;
            buf[tail] = buf[tail] * (1 - k) + buf[i] * k;
        }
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
