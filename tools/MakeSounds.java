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
        System.out.println("written to " + dir.toAbsolutePath());
    }

    /** Three seconds of four motors, loopable. */
    private static double[] motor() {
        // Four motors never run at quite the same speed, and that beating is most of the
        // character: a single clean tone sounds like a kazoo, four slightly apart sound like a
        // quad. A 5 inch two blade prop at a lazy 9500 rpm passes a blade 317 times a second,
        // and the game stretches that up to about 620 Hz at full throttle - which is a 5 inch
        // on 4S, not the low drone of a big cinelifter.
        // Four motors, but only just apart. A wide spread beats several times a second, and
        // that throb is heard as the sound stuttering rather than as character; a percent or so
        // between them gives the gentle one or two hertz of a real quad.
        double[] base = { 317.0, 318.6, 315.8, 319.9 };
        // Blade pass and its harmonics. The fifth and sixth land where the ear is sharpest,
        // and the game stretches the whole clip up by a further two thirds at full throttle,
        // so they are kept faint - loud ones are what made it hard to listen to.
        double[] harmonic = { 1.0, 0.45, 0.22, 0.12, 0.06, 0.03 };
        // Three seconds, not one: a one second loop of a steady tone over steady hiss is short
        // enough that the ear learns it and hears the join come round again.
        double seconds = 3;
        int n = (int) (RATE * seconds);
        double[] out = new double[n];
        Random rnd = new Random(11);
        double hiss = 0, rumble = 0, soft = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / RATE;
            double v = 0;
            for (double f0 : base) {
                for (int h = 0; h < harmonic.length; h++) {
                    // A whole number of cycles over the whole buffer, so the loop joins with no
                    // click - and over three seconds that still leaves a third of a hertz of
                    // room, so the four motors stay genuinely apart and keep beating.
                    double f = Math.round(f0 * (h + 1) * seconds) / seconds;
                    v += harmonic[h] * Math.sin(2 * Math.PI * f * t);
                }
            }
            v /= base.length * 1.9;

            // The air they throw down. Enough to sit under the note, not enough to be heard as
            // static: the old mix had the rumble nearly as loud as the motors themselves.
            double white = rnd.nextDouble() * 2 - 1;
            hiss += (white - hiss) * 0.30;
            rumble += (white - rumble) * 0.04;
            v += hiss * 0.09 + rumble * 0.18;

            // A gentle top off the whole thing, so nothing is harsh once the game pitches it up.
            soft += (v - soft) * 0.55;
            out[i] = soft;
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
