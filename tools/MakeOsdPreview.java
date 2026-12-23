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

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.GradientPaint;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

/**
 * Draws the OSD on its own, so it can be looked at without starting the game.
 *
 * Every change to the layout used to cost a restart, a load and a flight, which is a slow way
 * to find out that a number is two pixels too far left. This puts the same glyphs at the same
 * coordinates over a stand-in sky, writes a PNG, and takes a second.
 *
 * It is a mirror, not the thing itself: the real screen is drawn by VFPV_OSD.lua, and the two
 * can drift. It is for judging layout, size and colour - where the eye goes, whether a column
 * crowds the middle, whether white reads over bright ground - not for proving what ships.
 *
 *   javac -d out tools/MakeOsdPreview.java && java -cp out MakeOsdPreview preview.png
 */
public final class MakeOsdPreview {
    static final int W = 1280, H = 720;
    static final String GLYPHS = "mod/42/media/textures/fpv/";
    static final int CELL_W = 12, CELL_H = 18;

    public static void main(String[] args) throws IOException {
        if (args.length > 1 && args[1].equals("--before")) { before(args[0]); return; }
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        sky(g);

        int cx = W / 2, cy = H / 2;
        double boxH = H * 0.78, boxW = Math.min(W * 0.92, boxH * 4 / 3);
        int x0 = (int) (cx - boxW / 2), x1 = (int) (cx + boxW / 2);
        int y0 = (int) (cy - boxH / 2), y1 = (int) (cy + boxH / 2);
        int r = Math.max(19, H / 26), big = (int) (r * 1.7), step = (int) (r * 1.45);

        // the horizon: the same dashes, banked, with the little aircraft that never moves
        horizon(g, cx, cy, -9, 1.5, H / 110.0);

        // top left: how high, the way home, how far, and the lens
        text(g, "24M", x0, y0, r, false);
        arrow(g, x0 + r * 0.9, y0 + step + r * 0.5, r * 1.9, 35);
        text(g, "61M", (int) (x0 + r * 2.1), y0 + step, r, false);
        double cell = r * CELL_W / (double) CELL_H;
        icon(g, "angle", x0, y0 + step * 2, r);
        text(g, "25", (int) (x0 + cell), y0 + step * 2, r, false);
        text(g, "FOV 100", (int) (x0 + cell + 2 * cell * 0.80 + r * 0.45),
                y0 + step * 2, r, false);

        // top right: the link
        right(g, "87%", x1 - (int) (r * 1.3), y0, r, false);
        bars(g, (int) (x1 - r * 1.1), y0, r, 0.87);

        // the notes column, each one saying what it is
        int ry = y0 + step * 2;
        right(g, "CLIMB +2.3 M/S", x1, ry, r, false); ry += step;
        double arrowW = r * 1.7;
        String wind = "1.4 M/S";
        double windW = wind.length() * r * CELL_W / (double) CELL_H * 0.80;
        right(g, wind, x1, ry, r, false);
        arrow(g, x1 - windW - arrowW * 0.55, ry + r * 0.45, arrowW, 118);
        ry += step;
        double ring = r * CELL_W / (double) CELL_H * 0.80;
        right(g, "AIR +3", (int) (x1 - ring * 2), ry, r, true);
        icon(g, "degrees", (int) (x1 - ring * 2), ry, r);
        text(g, "C", (int) (x1 - ring), ry, r, true);
        ry += step;
        right(g, "PACK +6", (int) (x1 - ring * 2), ry, r, false);
        icon(g, "degrees", (int) (x1 - ring * 2), ry, r);
        text(g, "C", (int) (x1 - ring), ry, r, false);

        // bottom left: the mode, the lens, the pack - one column, biggest first
        double bh = r * 2.0, bw = r * 0.95;
        int by = (int) (y1 - step * 2 - bh + r);
        text(g, "ACRO", x0, (int) (by - step * 2 - r * 0.4), big, false);
        text(g, "52%", x0, by - step, r, false);
        battery(g, x0, by, (int) bw, (int) bh, 0.52, 0.64);
        int tx = (int) (x0 + bw + r * 0.5), ty = (int) (by + bh * 0.1);
        text(g, "3.81V", tx, ty, r, false);
        text(g, "18A", tx, ty + step, r, false);
        text(g, "1180MAH", tx, ty + step * 2, r, false);
        text(g, "2:14 LEFT", tx, ty + step * 3, r, false);

        // the four motors, laid out the way they sit on the airframe, the draw in the middle
        double mSize = r * 1.70, radius = mSize * 0.80, mGap = mSize * 0.55;
        double span = radius * 4 + mGap;
        double mx = x1 - span, my = y1 - step * 3 - span;
        int[] shares = { 61, 88, 54, 72 };
        for (int i = 0; i < 4; i++) {
            int col = (i == 1 || i == 2) ? 0 : 1, row = i < 2 ? 1 : 0;
            dial(g, mx + radius + col * (radius * 2 + mGap),
                 my + radius + row * (radius * 2 + mGap),
                 radius, shares[i] / 100.0, shares[i] + "%", r);
        }
        int wSize = (int) (mSize * 0.62);
        String watts = "412W";
        text(g, watts, (int) (mx + span / 2
                - watts.length() * wSize * CELL_W / (double) CELL_H * 0.80 / 2),
                (int) (my + span / 2 - wSize / 2.0), wSize, false);

        // bottom right: speed, its unit, the clock
        right(g, "47", x1, y1 - step * 2 - big + r, big, false);
        right(g, "KM/H", x1, y1 - step, r, false);
        right(g, "2:14", x1, y1, r, false);

        // the two stick boxes
        int size = 110, boxGap = 34, top = y1 - 150;
        for (int i = 0; i < 2; i++) {
            int bx = i == 0 ? cx - size - boxGap / 2 : cx + boxGap / 2;
            g.setColor(new Color(0, 0, 0, 70));
            g.fillRect(bx, top, size, size);
            g.setColor(new Color(255, 255, 255, 150));
            g.drawRect(bx, top, size, size);
            g.fillRect(bx + size / 2 - 1, top + size / 2 - 1, 2, 2);
            int px = bx + size / 2 + (i == 0 ? 0 : 38), py = top + size / 2 + (i == 0 ? 30 : -22);
            g.fillOval(px - 4, py - 4, 8, 8);
        }

        ImageIO.write(img, "PNG", new File(args.length > 0 ? args[0] : "preview.png"));
        System.out.println("written to " + (args.length > 0 ? args[0] : "preview.png"));
        g.dispose();
    }

    /**
     * The screen as it stood before this round of changes, for putting the two side by side.
     *
     * Kept deliberately: "is the new one busier than the old one" is a question about two
     * pictures, and two pictures is the only honest way to answer it. Drawn from the same
     * arithmetic, so the comparison is of the layout and not of two different renderers.
     */
    private static void before(String out) throws IOException {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        sky(g);
        int cx = W / 2, cy = H / 2;
        double boxH = H * 0.78, boxW = Math.min(W * 0.92, boxH * 4 / 3);
        int x0 = (int) (cx - boxW / 2), x1 = (int) (cx + boxW / 2);
        int y0 = (int) (cy - boxH / 2), y1 = (int) (cy + boxH / 2);
        int r = Math.max(19, H / 26), big = (int) (r * 1.7), step = (int) (r * 1.45);

        horizon(g, cx, cy, -9, 1.5, H / 110.0);

        text(g, "24M", x0, y0, r, false);
        arrow(g, x0 + r * 0.9, y0 + step + r * 0.5, r * 1.9, 35);
        text(g, "61M", (int) (x0 + r * 2.1), y0 + step, r, false);
        text(g, "CAM 25  FOV 100", x0, y0 + step * 2, r, false);

        right(g, "ACRO", x1, y0, r, false);
        right(g, "87%", x1 - (int) (r * 1.3), y0 + step, r, false);
        bars(g, (int) (x1 - r * 1.1), y0 + step, r, 0.87);

        int ry = y0 + step * 2;
        right(g, "CLIMB +2.3 M/S", x1, ry, r, false); ry += step;
        right(g, "WIND 5 KM/H", x1, ry, r, false); ry += step;
        right(g, "AIR +3C", x1, ry, r, true); ry += step;
        right(g, "PACK +6C", x1, ry, r, false);

        double bh = r * 2.0, bw = r * 0.95;
        int by = (int) (y1 - step * 2 - bh + r);
        battery(g, x0, by, (int) bw, (int) bh, 0.52, 0.64);
        text(g, "52%", x0, by - step, r, false);
        int tx = (int) (x0 + bw + r * 0.5), ty = (int) (by + bh * 0.1);
        text(g, "3.81V", tx, ty, r, false);
        text(g, "18A", tx, ty + step, r, false);
        text(g, "1180MAH", tx, ty + step * 2, r, false);
        text(g, "2:14 LEFT", tx, ty + step * 3, r, false);

        double mSize = r * 1.70, radius = mSize * 0.80, mGap = mSize * 0.55;
        double span = radius * 4 + mGap, mx = x1 - span, my = y1 - step * 3 - span;
        int[] shares = { 61, 88, 54, 72 };
        String[] watts = { "148W", "214W", "131W", "175W" };
        for (int i = 0; i < 4; i++) {
            int col = (i == 1 || i == 2) ? 0 : 1, row = i < 2 ? 1 : 0;
            dial(g, mx + radius + col * (radius * 2 + mGap),
                 my + radius + row * (radius * 2 + mGap),
                 radius, shares[i] / 100.0, watts[i], r);
        }

        right(g, "47", x1, y1 - step * 2 - big + r, big, false);
        right(g, "KM/H", x1, y1 - step, r, false);
        right(g, "2:14", x1, y1, r, false);

        int size = 110, boxGap = 34, top = y1 - 150;
        for (int i = 0; i < 2; i++) {
            int bx = i == 0 ? cx - size - boxGap / 2 : cx + boxGap / 2;
            g.setColor(new Color(0, 0, 0, 70));
            g.fillRect(bx, top, size, size);
            g.setColor(new Color(255, 255, 255, 150));
            g.drawRect(bx, top, size, size);
            g.fillRect(bx + size / 2 - 1, top + size / 2 - 1, 2, 2);
            int px = bx + size / 2 + (i == 0 ? 0 : 38), py = top + size / 2 + (i == 0 ? 30 : -22);
            g.fillOval(px - 4, py - 4, 8, 8);
        }
        ImageIO.write(img, "PNG", new File(out));
        System.out.println("written to " + out);
        g.dispose();
    }

    /** The dashes, banked and dropped by the pitch, and the aircraft that never moves. */
    private static void horizon(Graphics2D g, int cx, int cy, double roll, double pitch,
            double pxPerDeg) {
        double rad = -Math.toRadians(roll);
        double dx = Math.cos(rad), dy = Math.sin(rad), drop = pitch * pxPerDeg;
        g.setColor(new Color(255, 255, 255, 217));
        for (double d = -230; d <= 230; d += 14) {
            if (Math.abs(d) <= 34) continue;
            g.fillRect((int) (cx + dx * d), (int) (cy + dy * d + drop), 11, 2);
        }
        g.setColor(new Color(255, 255, 255, 242));
        g.fillRect(cx - 26, cy - 1, 16, 2);
        g.fillRect(cx + 10, cy - 1, 16, 2);
        g.setColor(new Color(255, 255, 255, 178));
        g.fillRect(cx - 7, cy - 1, 14, 2);
        g.fillRect(cx - 1, cy - 7, 2, 14);
    }

    /** The arrow the OSD draws: fine dots, not a triangle. Degrees clockwise from screen up. */
    private static void arrow(Graphics2D g, double cx, double cy, double size, double deg) {
        double a = Math.toRadians(deg - 90);
        double dx = Math.cos(a), dy = Math.sin(a), px = -dy, py = dx;
        double dot = Math.max(2, size * 0.07);
        g.setColor(new Color(255, 255, 255, 230));
        for (double t = -size * 0.5; t <= size * 0.42; t += dot * 0.5) {
            g.fillRect((int) (cx + dx * t - dot / 2), (int) (cy + dy * t - dot / 2),
                    (int) dot, (int) dot);
        }
        double tipX = cx + dx * size * 0.5, tipY = cy + dy * size * 0.5;
        for (int side = -1; side <= 1; side += 2) {
            for (double k = 0; k <= size * 0.34; k += dot * 0.5) {
                g.fillRect((int) (tipX - dx * k + px * side * k * 0.75 - dot / 2),
                        (int) (tipY - dy * k + py * side * k * 0.75 - dot / 2),
                        (int) dot, (int) dot);
            }
        }
    }

    /** Five bars, lit from the left, the lit ones standing taller. */
    private static void bars(Graphics2D g, int x, int y, int size, double quality) {
        int w = Math.max(2, (int) (size * 0.13)), gap = Math.max(1, (int) (size * 0.07));
        int lit = (int) (quality * 5 + 0.001);
        for (int i = 0; i < 5; i++) {
            int tall = (int) (size * (0.28 + 0.18 * i));
            g.setColor(new Color(255, 255, 255, i < lit ? 230 : 46));
            g.fillRect(x + i * (w + gap), y + size - tall, w, tall);
        }
    }

    /** One motor dial: a ring of little squares that fills clockwise, the figure in the middle. */
    private static void dial(Graphics2D g, double cx, double cy, double radius, double fill,
            String label, int r) throws IOException {
        // The same wedges the Lua draws, so the mirror shows the real thing and not a nicer
        // circle than the game can make.
        int steps = 40;
        double inner = radius * 0.80;
        double lit = Math.max(0, Math.min(1, fill)) * steps;
        for (int i = 0; i < steps; i++) {
            double a0 = (i / (double) steps) * 2 * Math.PI - Math.PI / 2;
            double a1 = ((i + 1) / (double) steps) * 2 * Math.PI - Math.PI / 2;
            int[] xs = { (int) (cx + Math.cos(a0) * inner), (int) (cx + Math.cos(a0) * radius),
                         (int) (cx + Math.cos(a1) * radius), (int) (cx + Math.cos(a1) * inner) };
            int[] ys = { (int) (cy + Math.sin(a0) * inner), (int) (cy + Math.sin(a0) * radius),
                         (int) (cy + Math.sin(a1) * radius), (int) (cy + Math.sin(a1) * inner) };
            g.setColor(new Color(255, 255, 255, i < lit ? 242 : 38));
            g.fillPolygon(xs, ys, 4);
        }
        // Shrunk to fit the hole, exactly as the Lua does it.
        double room = radius * 1.55;
        int size = (int) (radius * 0.80);
        int w = (int) (label.length() * size * CELL_W / (double) CELL_H * 0.80);
        for (int i = 0; i < 6 && w > room; i++) {
            size = (int) (size * 0.88);
            w = (int) (label.length() * size * CELL_W / (double) CELL_H * 0.80);
        }
        text(g, label, (int) (cx - w / 2.0), (int) (cy - size / 2.0), size, false);
    }

    /** A stand-in for what the camera sees: bright sky over dull ground, the hard case. */
    private static void sky(Graphics2D g) {
        g.setPaint(new GradientPaint(0, 0, new Color(214, 226, 238), 0, H * 0.55f,
                new Color(238, 240, 240)));
        g.fillRect(0, 0, W, (int) (H * 0.56));
        g.setPaint(new GradientPaint(0, H * 0.56f, new Color(104, 108, 96), 0, H,
                new Color(62, 64, 58)));
        g.fillRect(0, (int) (H * 0.56), W, H);
    }

    /** The same battery the OSD draws: a level that moves and a mark where the pack rests. */
    private static void battery(Graphics2D g, int x, int y, int w, int h,
            double loaded, double rested) {
        int nub = Math.max(3, (int) (h * 0.05)), wall = Math.max(2, (int) (w * 0.09));
        g.setColor(new Color(255, 255, 255, 230));
        g.fillRect((int) (x + w * 0.32), y, (int) (w * 0.36), nub);
        int top = y + nub, body = h - nub;
        g.setColor(new Color(0, 0, 0, 80));
        g.fillRect(x, top, w, body);
        g.setColor(new Color(255, 255, 255, 230));
        g.fillRect(x, top, w, wall);
        g.fillRect(x, top + body - wall, w, wall);
        g.fillRect(x, top, wall, body);
        g.fillRect(x + w - wall, top, wall, body);
        int inner = body - wall * 2;
        g.setColor(new Color(255, 255, 255, 190));
        g.fillRect(x + wall, (int) (top + wall + inner * (1 - loaded)), w - wall * 2,
                (int) (inner * loaded));
        g.setColor(new Color(255, 255, 255, 240));
        g.fillRect(x - wall, (int) (top + wall + inner * (1 - rested)) - 1, w + wall * 2, 2);
    }

    private static void icon(Graphics2D g, String name, int x, int y, int size)
            throws IOException {
        File f = new File(GLYPHS + "fpv_" + name + ".png");
        if (f.exists()) {
            g.drawImage(ImageIO.read(f), x, y,
                    (int) Math.round(size * CELL_W / (double) CELL_H), size, null);
        }
    }

    private static void text(Graphics2D g, String s, int x, int y, int size, boolean bad)
            throws IOException {
        double w = size * CELL_W / (double) CELL_H;
        double advance = w * 0.80;
        for (char c : s.toCharArray()) {
            if (c != ' ') {
                File f = new File(GLYPHS + "fpv_g" + (int) c + ".png");
                if (f.exists()) {
                    BufferedImage t = tinted(ImageIO.read(f), bad);
                    g.drawImage(t, x, y, (int) Math.round(w), size, null);
                }
            }
            x += advance;
        }
    }

    private static void right(Graphics2D g, String s, int x, int y, int size, boolean bad)
            throws IOException {
        text(g, s, x - (int) Math.round(s.length() * size * CELL_W / (double) CELL_H * 0.80),
                y, size, bad);
    }

    /** White glyphs stay white; a warning turns its lit pixels red and keeps its black edge. */
    private static BufferedImage tinted(BufferedImage in, boolean bad) {
        if (!bad) return in;
        BufferedImage out = new BufferedImage(in.getWidth(), in.getHeight(),
                BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < in.getHeight(); y++) {
            for (int x = 0; x < in.getWidth(); x++) {
                int p = in.getRGB(x, y);
                int a = p >>> 24;
                boolean lit = (p & 0xFF) > 128;
                out.setRGB(x, y, a == 0 ? 0 : (lit ? 0xFFFF5544 : 0xFF000000));
            }
        }
        return out;
    }

    private MakeOsdPreview() {}
}
