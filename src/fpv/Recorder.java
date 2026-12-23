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

package fpv;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * The black box: everything the drone did, written down.
 *
 * Whoever is fixing this cannot always be the person flying it. A bug described as "it went
 * strange after a while" is unfixable from the description and obvious from a trace, so the
 * drone keeps one: where it was, which way it was pointing, how fast, what the motors and the
 * pack were doing, and every event worth a line of its own - armed, hit something, went
 * through glass, lost the link, crashed, landed.
 *
 * Two rules it must never break, because it is a debugging aid and a debugging aid that costs
 * a flight is worse than none.
 *
 * It never throws into the frame. Everything here is wrapped; a disk that is full, a folder
 * that is read-only, a file someone has open in an editor - all of it ends with the recorder
 * switching itself off and saying so once, and the drone flying on.
 *
 * It never writes on the frame thread. Lines go into a queue, and a thread of its own drains
 * it. Sixty lines a second of text is nothing to write and quite a lot to wait for a disk on.
 */
public final class Recorder {

    /** Rows a second. Ten is enough to see a crash coming and small enough to read by eye. */
    private static final double HZ = 10;

    /** Past this the file is rolled over, so a long session cannot fill a disk. */
    private static final long MAX_BYTES = 24L * 1024 * 1024;

    private static final int QUEUE_LIMIT = 20000;

    /** Flights kept, a file each: fpv-flight.csv is the newest, -1 the one before it (DVD 23.12.2026). */
    private static final int KEEP = 5;

    /** Not a row: in the queue it says that what follows is another flight, for another file. */
    private static final String NEXT = "NEXT";
    private static boolean flown;           // the file has a flight in it; the writer's own

    private static volatile boolean on;
    private static volatile boolean broken;
    private static Path file;
    private static Thread writer;
    private static final Deque<String> queue = new ArrayDeque<>();
    private static long written;
    private static double nextRow;
    private static long flightStarted;

    /** Turned on and off from the settings page; off costs one boolean a frame. */
    public static void enabled(boolean want) {
        if (want == on) return;
        on = want;
        if (want) start(); else stop();
    }

    public static boolean on() { return on && !broken; }

    /** Another flight begins: its rows go into a file of their own. */
    public static void flight() { if (on()) put(NEXT); }

    /**
     * A line of its own, for something that happened rather than something that is.
     *
     * Events are what a reader scans for first - the row before a crash is worth more than the
     * ten thousand rows before that - so they are tagged and never dropped for rate.
     */
    public static void event(double seconds, String what, String detail) {
        if (!on()) return;
        // The flight clock as well as the wall clock: an event is only worth having if it can
        // be put next to the rows around it, and the rows are stamped in flight seconds.
        put(String.format(java.util.Locale.ROOT, "E,%d,%.3f,%s,%s",
                stamp(), seconds, clean(what), clean(detail)));
    }

    /**
     * The state of the drone, at most HZ times a second.
     *
     * @param seconds flight time, for lining rows up with the events between them
     */
    /**
     * @param world what the game said about the square the drone is over, as four fields:
     *              the ceiling and the floor in metres, the square's own fact bits in hex, and
     *              the height of whatever stands in it. Without these a report of "I still fly
     *              through the staircase" cannot be told apart from "the game never said there
     *              was one", and that difference is a whole evening.
     */
    public static void row(double seconds, Quad q, double worldX, double worldY, double level,
                           double signal, int wallsSeen, String world, String status) {
        if (!on()) return;
        // A new flight starts its clock at zero, and the last one left nextRow wherever it
        // stopped - so every row of every later flight was "too early" and thrown away. Eleven
        // flights went into one file and only the first was in it, which is a black box that
        // records the one flight you already understand. The clock going backwards is the one
        // honest sign that a new flight has begun, and it costs a comparison to notice.
        if (seconds < nextRow - 1.0 / HZ) nextRow = 0;
        if (seconds < nextRow) return;
        nextRow = seconds + 1.0 / HZ;
        StringBuilder b = new StringBuilder(220);
        b.append("S,").append(stamp()).append(',');
        f(b, seconds); f(b, worldX); f(b, worldY); f(b, level);
        f(b, q.pos[2]);
        f(b, q.vel[0]); f(b, q.vel[1]); f(b, q.vel[2]);
        f(b, q.groundSpeed() * 3.6);
        f(b, q.vpYaw()); f(b, q.vpPitch()); f(b, q.shownRoll());
        f(b, Math.toDegrees(q.rate[0])); f(b, Math.toDegrees(q.rate[1]));
        f(b, Math.toDegrees(q.rate[2]));
        f(b, q.throttle * 100);
        // What the pilot was doing, not what the drone ended up doing. These are the sticks the
        // model was handed - after calibration, reverse and the dead band - so a recorded flight
        // can be fed back to the model without the radio or its settings file. Raw channels
        // would make the recording depend on fpv-radio.cfg, and then it is not a recording.
        // Throttle is already up there, so it is not repeated here.
        f(b, q.stickRoll * 100); f(b, q.stickPitch * 100); f(b, q.stickYaw * 100);
        f(b, q.motorShare(0) * 100); f(b, q.motorShare(1) * 100);
        f(b, q.motorShare(2) * 100); f(b, q.motorShare(3) * 100);
        f(b, q.hottestMotor());
        f(b, q.volts); f(b, q.amps); f(b, q.mah); f(b, q.soc() * 100);
        f(b, Double.isFinite(q.clearance) ? Math.min(99, q.clearance) : 99);
        f(b, signal * 100);
        f(b, q.ambientC);
        f(b, Double.isFinite(q.packC) ? q.packC : q.ambientC);
        f(b, Math.sqrt(q.wind[0] * q.wind[0] + q.wind[1] * q.wind[1]) * 3.6);
        f(b, q.wet * 100);
        // Not through clean(): these four arrive as one string with its own commas, and clean
        // turns a comma into a space so that a status line cannot split a row. Cleaned, the
        // four columns became one field, every row was three columns short of its header, and
        // every reader of the file quietly found no rows at all.
        b.append(wallsSeen).append(',').append(world).append(',');
        b.append(q.armed ? 1 : 0).append(',');
        b.append(clean(status));
        put(b.toString());
    }

    /** The names of the columns above, written at the top of every file. */
    private static final String HEADER =
            "kind,ms,seconds,worldX,worldY,level,heightM,velE,velN,velUp,kph,"
            + "yaw,pitch,roll,rateRoll,ratePitch,rateYaw,throttle,"
            + "stickRoll,stickPitch,stickYaw,"
            + "m1,m2,m3,m4,hottestC,volts,amps,mah,soc,clearance,signal,"
            + "airC,packC,windKph,wet,walls,"
            + "ceilM,floorM,sqHex,sqTopM,"
            + "armed,status";

    private static void start() {
        try {
            broken = false;
            written = 0;
            nextRow = 0;
            flightStarted = System.currentTimeMillis();
            file = where();
            Files.createDirectories(file.getParent());
            // Last night is not scrap: the file is gone on with, and the next flight moves it back.
            // Written over at the start of the game, it lost the very flights being asked about.
            flown = false;
            if (Files.exists(file) && Files.size(file) > HEADER.length()) {
                try (java.util.stream.Stream<String> lines = Files.lines(file)) {
                    flown = lines.anyMatch(l -> l.startsWith("S,"));
                }
                written = Files.size(file);
            } else {
                Files.writeString(file, HEADER + System.lineSeparator(), StandardCharsets.UTF_8);
            }
            writer = new Thread(Recorder::drain, "FPV flight recorder");
            writer.setDaemon(true);
            writer.start();
            Main.warn("recording flights to " + file);
        } catch (Throwable t) {
            broken = true;
            Main.warn("flight recorder could not start, carrying on without it (" + t + ")");
        }
    }

    private static void stop() {
        Thread t = writer;
        writer = null;
        // Not interrupted: that closes the file under a line half written. Told, and waited for.
        synchronized (queue) { queue.notifyAll(); }
        if (t != null) try { t.join(1000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        // Whatever was still queued belongs in the file. Interrupting the writer and walking
        // away threw those lines out, and they are the worst ones to lose: the last rows before
        // the recording stopped are the rows next to whatever made someone stop it. Writing them
        // here is safe because the writer has already been told to stand down.
        flushRest();
    }

    /** Write out what is left in the queue, on the caller's thread, once nobody else will. */
    private static void flushRest() {
        String[] batch;
        synchronized (queue) {
            if (queue.isEmpty()) return;
            batch = queue.toArray(new String[0]);
            queue.clear();
        }
        if (file == null || broken) return;
        try { write(batch); }
        catch (IOException e) {
            broken = true;
            Main.warn("flight recorder could not write its last lines (" + e + ")");
        }
    }

    /** The lines into the file, and into the next one from where another flight begins. */
    private static void write(String[] batch) throws IOException {
        int i = 0;
        while (i < batch.length && !broken) {
            if (batch[i].equals(NEXT)) {
                i++;
                if (flown) roll();
                continue;
            }
            try (BufferedWriter out = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
                for (; i < batch.length && !batch[i].equals(NEXT); i++) {
                    if (batch[i].startsWith("S,")) flown = true;
                    out.write(batch[i]);
                    out.newLine();
                    written += batch[i].length() + 1;
                }
            }
        }
    }

    private static Path where() {
        String home = System.getenv("ZOMBOID_FOLDER");
        Path base = home != null && !home.isEmpty()
                ? Paths.get(home)
                : Paths.get(System.getProperty("user.home"), "Zomboid");
        return base.resolve("fpv-flight.csv");
    }

    private static void put(String line) {
        synchronized (queue) {
            // A queue that grows without bound turns a slow disk into a memory leak. Past the
            // limit the oldest rows go, because the newest are the ones nearest whatever the
            // reader is looking for.
            if (queue.size() >= QUEUE_LIMIT) queue.pollFirst();
            queue.addLast(line);
            queue.notifyAll();
        }
    }

    private static void drain() {
        while (writer == Thread.currentThread()) {
            String[] batch;
            synchronized (queue) {
                while (queue.isEmpty() && writer == Thread.currentThread()) {
                    try { queue.wait(500); } catch (InterruptedException e) { return; }
                }
                batch = queue.toArray(new String[0]);
                queue.clear();
            }
            if (batch.length == 0) continue;
            try { write(batch); }
            catch (IOException e) {
                broken = true;
                Main.warn("flight recorder stopped writing (" + e + ")");
                return;
            }
            if (written > MAX_BYTES) roll();
        }
    }

    private static void roll() {
        try {
            for (int n = KEEP - 1; n > 0; n--) {
                Path newer = n == 1 ? file : file.resolveSibling("fpv-flight-" + (n - 1) + ".csv");
                if (Files.exists(newer)) Files.move(newer, file.resolveSibling("fpv-flight-" + n + ".csv"),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            Files.writeString(file, HEADER + System.lineSeparator(), StandardCharsets.UTF_8);
            written = 0;
            flown = false;
        } catch (Throwable t) {
            broken = true;
            Main.warn("flight recorder could not roll its file over (" + t + ")");
        }
    }

    private static long stamp() { return System.currentTimeMillis() - flightStarted; }

    private static void f(StringBuilder b, double v) {
        b.append(Double.isFinite(v) ? String.format(java.util.Locale.ROOT, "%.3f", v) : "nan");
        b.append(',');
    }

    /** No commas and no newlines, so a row stays a row. */
    private static String clean(String s) {
        if (s == null) return "";
        return s.replace(',', ' ').replace('\n', ' ').replace('\r', ' ');
    }

    private Recorder() { }
}
