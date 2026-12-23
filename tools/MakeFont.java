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
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import javax.imageio.ImageIO;

/**
 * Makes the OSD's glyphs, so nothing has to be shipped from anywhere else.
 *
 * A flight controller's on-screen display is one bitmap font of 12 by 18 pixel characters, and
 * the icons - the battery, the satellite, the arrow home - are simply more characters of it. That
 * is why those screens look of a piece: the numbers and the pictures are the same thing. The best
 * known of these fonts belongs to Betaflight and is GPL, which a mod meant for sale cannot ship,
 * so this writes its own in the same manner: letters and digits rendered small with no smoothing
 * and then pixel-doubled, which is what gives the blocky edge, and the few icons drawn by hand a
 * pixel at a time.
 *
 * Project Zomboid cannot draw part of a texture, so each character is its own small file.
 *
 *   javac -d out tools/MakeFont.java && java -cp out MakeFont mod/42/media/ui/fpv
 */
public final class MakeFont {
    private static final int CW = 12, CH = 18;     // the cell a character lives in
    private static final int ZOOM = 3;             // pixel doubled, so edges stay hard
    private static final int OUTLINE = 1;          // black edge, in cell pixels

    private static final String LETTERS =
            "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ.:/%-+<>()*";

    public static void main(String[] args) throws IOException {
        Path dir = Paths.get(args.length > 0 ? args[0] : "mod/42/media/textures/fpv");
        Files.createDirectories(dir);

        // One size for the whole alphabet, found from the letter that needs the most room.
        // Fitting each glyph on its own looked tidy in a sheet and wrong in a line: a W came
        // out visibly smaller than the digits beside it, because it was the one that had to
        // shrink. A bitmap font has one size by definition, and the eye notices at once when
        // it does not.
        int size = 17;
        while (size > 7 && !allFit(size)) size--;
        for (char c : LETTERS.toCharArray()) write(dir, name(c), letter(c, size));
        // The icons, which this loop did not write for a while: the count below said nine were
        // written while the files on disk were whatever an older version of this tool had left
        // there. A tool that reports work it did not do is worse than one that does nothing.
        for (String[] icon : ICONS) write(dir, "fpv_" + icon[0], zoom(outline(art(icon))));
        System.out.println(LETTERS.length() + " letters and " + ICONS.length
                + " icons written to " + dir.toAbsolutePath());
    }

    /** The file a character lives in: its code, so no character needs escaping in a filename. */
    static String name(char c) { return "fpv_g" + (int) c; }

    /**
     * One letter or digit: drawn once at the size of the cell with every smoothing turned off, so
     * the shapes come out as hard pixels rather than as grey edges, then enlarged by whole pixels.
     */
    /** Does every character fit the cell at this size, outline included? */
    private static boolean allFit(int size) {
        for (char c : LETTERS.toCharArray()) {
            int[] box = inkOf(c, size);
            if (box == null) continue;
            // The full width of the cell: each glyph is its own texture, so an outline that
            // reaches into the next cell simply overlaps its neighbour's, which is what a
            // bitmap font does anyway. Keeping a margin here cost two sizes of letter.
            if (box[2] - box[0] + 1 > CW) return false;
            if (box[3] - box[1] + 1 > CH - 2 * OUTLINE) return false;
        }
        return true;
    }

    /** Where this character's ink lands on a roomy canvas at this size. */
    private static int[] inkOf(char c, int size) {
        BufferedImage big = new BufferedImage(CW * 3, CH * 3, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = big.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        // A square sans face, not the typewriter one: Font.MONOSPACED lands on Courier here and
        // brings serifs with it, which is the one thing these screens never have.
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
        g.setColor(Color.WHITE);
        g.drawString(String.valueOf(c), CW, CH * 2);
        g.dispose();
        return ink(threshold(big));
    }

    /** One letter at the font's one size, centred in its cell by its ink. */
    private static BufferedImage letter(char c, int size) {
        BufferedImage small = new BufferedImage(CW, CH, BufferedImage.TYPE_INT_ARGB);
        BufferedImage big = new BufferedImage(CW * 3, CH * 3, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = big.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
        g.setColor(Color.WHITE);
        g.drawString(String.valueOf(c), CW, CH * 2);
        g.dispose();
        threshold(big);

        int[] box = ink(big);
        if (box != null) {
            int iw = box[2] - box[0] + 1, ih = box[3] - box[1] + 1;
            int ox = (CW - iw) / 2 - box[0], oy = (CH - ih) / 2 - box[1];
            for (int y = box[1]; y <= box[3]; y++) {
                for (int x = box[0]; x <= box[2]; x++) {
                    int nx = x + ox, ny = y + oy;
                    if (nx < 0 || ny < 0 || nx >= CW || ny >= CH) continue;
                    if ((big.getRGB(x, y) >>> 24) > 0) small.setRGB(nx, ny, 0xFFFFFFFF);
                }
            }
        }
        return zoom(outline(small));
    }

    /** The box the lit pixels actually occupy: left, top, right, bottom. Null when nothing is lit. */
    private static int[] ink(BufferedImage in) {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = -1, y1 = -1;
        for (int y = 0; y < in.getHeight(); y++) {
            for (int x = 0; x < in.getWidth(); x++) {
                if ((in.getRGB(x, y) >>> 24) > 0) {
                    if (x < x0) x0 = x;
                    if (y < y0) y0 = y;
                    if (x > x1) x1 = x;
                    if (y > y1) y1 = y;
                }
            }
        }
        return x1 < 0 ? null : new int[]{x0, y0, x1, y1};
    }

    /**
     * A black edge around every lit pixel.
     *
     * Not decoration: an OSD is drawn over whatever the camera is looking at, and white on a
     * white sky is nothing at all. Every flight controller's font carries this, and it is why
     * their numbers stay readable against snow, sunlit concrete and bare sky alike.
     */
    private static BufferedImage outline(BufferedImage in) {
        BufferedImage out = new BufferedImage(in.getWidth(), in.getHeight(),
                BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < in.getHeight(); y++) {
            for (int x = 0; x < in.getWidth(); x++) {
                if ((in.getRGB(x, y) >>> 24) > 0) continue;
                boolean touching = false;
                for (int dy = -OUTLINE; dy <= OUTLINE && !touching; dy++) {
                    for (int dx = -OUTLINE; dx <= OUTLINE && !touching; dx++) {
                        int nx = x + dx, ny = y + dy;
                        if (nx < 0 || ny < 0 || nx >= in.getWidth() || ny >= in.getHeight()) continue;
                        if ((in.getRGB(nx, ny) >>> 24) > 0) touching = true;
                    }
                }
                if (touching) out.setRGB(x, y, 0xFF000000);
            }
        }
        for (int y = 0; y < in.getHeight(); y++) {
            for (int x = 0; x < in.getWidth(); x++) {
                if ((in.getRGB(x, y) >>> 24) > 0) out.setRGB(x, y, 0xFFFFFFFF);
            }
        }
        return out;
    }

    /** Anything part way between on and off becomes on: a bitmap font has no grey. */
    private static BufferedImage threshold(BufferedImage in) {
        for (int y = 0; y < in.getHeight(); y++) {
            for (int x = 0; x < in.getWidth(); x++) {
                int a = (in.getRGB(x, y) >>> 24);
                in.setRGB(x, y, a > 90 ? 0xFFFFFFFF : 0x00000000);
            }
        }
        return in;
    }

    private static BufferedImage zoom(BufferedImage in) {
        BufferedImage out = new BufferedImage(in.getWidth() * ZOOM, in.getHeight() * ZOOM,
                BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < out.getHeight(); y++) {
            for (int x = 0; x < out.getWidth(); x++) {
                out.setRGB(x, y, in.getRGB(x / ZOOM, y / ZOOM));
            }
        }
        return out;
    }

    /**
     * The icons, a pixel at a time. '#' is on, anything else is off; eighteen rows of twelve.
     * Hand drawing beats any clever generation here - there are only a handful of them, and each
     * has to read at a glance on a moving picture.
     */
    private static final String[][] ICONS = {
        { "battery",
          "............",
          "............",
          "............",
          "............",
          ".#########..",
          ".#.......#..",
          ".#.#.#.#.#..",
          ".#.#.#.#.##.",
          ".#.#.#.#.##.",
          ".#.#.#.#.##.",
          ".#.#.#.#.#..",
          ".#.......#..",
          ".#########..",
          "............",
          "............",
          "............",
          "............",
          "............" },
        { "satellite",
          "............",
          "....#####...",
          "...##...##..",
          "..##.....##.",
          "..##....##..",
          "...##..##...",
          "....####....",
          ".....##.....",
          ".....##.....",
          "....####....",
          "...##..##...",
          "..##....##..",
          "............",
          "............",
          "............",
          "............",
          "............",
          "............" },
        { "home",
          "............",
          "............",
          "............",
          ".....##.....",
          "....####....",
          "...######...",
          "..########..",
          ".##########.",
          "...######...",
          "...#....#...",
          "...#.##.#...",
          "...#.##.#...",
          "...######...",
          "............",
          "............",
          "............",
          "............",
          "............" },
        { "speed",
          "............",
          "............",
          "....####....",
          "..##....##..",
          ".#....##..#.",
          ".#...##....#",
          ".#..##.....#",
          ".#.........#",
          ".#.........#",
          "..##....##..",
          "....####....",
          "...#....#...",
          "............",
          "............",
          "............",
          "............",
          "............",
          "............" },
        { "altitude",
          "............",
          "....###.....",
          "...#####....",
          "..##.#.##...",
          ".##..#..##..",
          ".....#......",
          ".....#......",
          ".....#......",
          ".....#......",
          ".....#......",
          ".....#......",
          ".##..#..##..",
          "..##.#.##...",
          "...#####....",
          "....###.....",
          "............",
          "............",
          "............" },
        { "quad",
          "............",
          "###......###",
          "#.#......#.#",
          "###......###",
          "..##....##..",
          "...######...",
          "....####....",
          "....####....",
          "...######...",
          "..##....##..",
          "###......###",
          "#.#......#.#",
          "###......###",
          "............",
          "............",
          "............",
          "............",
          "............" },
        { "signal",
          "............",
          "............",
          "..........##",
          "..........##",
          ".......##.##",
          ".......##.##",
          "....##.##.##",
          "....##.##.##",
          ".##.##.##.##",
          ".##.##.##.##",
          ".##.##.##.##",
          "............",
          "............",
          "............",
          "............",
          "............",
          "............",
          "............" },
        { "wind",
          "............",
          "............",
          "............",
          ".########...",
          "........##..",
          ".........#..",
          "........##..",
          "............",
          ".##########.",
          "............",
          "............",
          ".######.....",
          "............",
          "............",
          "............",
          "............",
          "............",
          "............" },
        { "angle",
          "............",
          "............",
          "............",
          "..........#.",
          ".........##.",
          "........##..",
          ".......##...",
          "......##....",
          ".....##.....",
          "....##......",
          "...##.......",
          "..##........",
          ".##.........",
          ".##########.",
          "............",
          "............",
          "............",
          "............" },
        { "degrees",
          "............",
          "...####.....",
          "..##..##....",
          "..##..##....",
          "...####.....",
          "............",
          "............",
          "............",
          "............",
          "............",
          "............",
          "............",
          "............",
          "............",
          "............",
          "............",
          "............",
          "............" },
    };

    /** An icon's lit pixels, before the outline goes round them. */
    private static BufferedImage art(String[] icon) {
        BufferedImage small = new BufferedImage(CW, CH, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < CH; y++) {
            String row = y + 1 < icon.length ? icon[y + 1] : "";
            for (int x = 0; x < CW; x++) {
                boolean on = x < row.length() && row.charAt(x) == '#';
                small.setRGB(x, y, on ? 0xFFFFFFFF : 0x00000000);
            }
        }
        return small;
    }

    private static void write(Path dir, String name, BufferedImage img) throws IOException {
        ImageIO.write(img, "PNG", dir.resolve(name + ".png").toFile());
    }

    private MakeFont() {}
}
