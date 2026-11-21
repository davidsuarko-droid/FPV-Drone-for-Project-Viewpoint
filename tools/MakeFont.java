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

    private static final String LETTERS =
            "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ.:/%-+<>()*";

    public static void main(String[] args) throws IOException {
        Path dir = Paths.get(args.length > 0 ? args[0] : "mod/42/media/ui/fpv");
        Files.createDirectories(dir);

        for (char c : LETTERS.toCharArray()) write(dir, name(c), letter(c));
        for (String[] icon : ICONS) write(dir, icon[0], art(icon));
        System.out.println(LETTERS.length() + " letters and " + ICONS.length
                + " icons written to " + dir.toAbsolutePath());
    }

    /** The file a character lives in: its code, so no character needs escaping in a filename. */
    static String name(char c) { return "g" + (int) c; }

    /**
     * One letter or digit: drawn once at the size of the cell with every smoothing turned off, so
     * the shapes come out as hard pixels rather than as grey edges, then enlarged by whole pixels.
     */
    private static BufferedImage letter(char c) {
        BufferedImage small = new BufferedImage(CW, CH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = small.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        // A square sans face, not the typewriter one: Font.MONOSPACED lands on Courier here and
        // brings serifs with it, which is the one thing these screens never have. Each glyph is
        // centred in its own cell below, so the face need not be monospaced itself.
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
        g.setColor(Color.WHITE);
        java.awt.FontMetrics fm = g.getFontMetrics();
        String s = String.valueOf(c);
        int x = (CW - fm.stringWidth(s)) / 2;
        int y = (CH - fm.getHeight()) / 2 + fm.getAscent();
        g.drawString(s, x, y);
        g.dispose();
        return zoom(threshold(small));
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
          "#########...",
          "#.......#...",
          "#.##.##.####",
          "#.##.##.#..#",
          "#.##.##.#..#",
          "#.##.##.####",
          "#.......#...",
          "#########...",
          "............",
          "............",
          "............",
          "............",
          "............",
          "............" },
        { "satellite",
          "............",
          "......####..",
          ".....##..##.",
          "....##....#.",
          "...##.....#.",
          "..##.....##.",
          ".##.....##..",
          "##.....##...",
          "#.....##....",
          "#....##.....",
          "##..##......",
          ".####.......",
          "............",
          "...#####....",
          "..#.....#...",
          ".#.......#..",
          "............",
          "............" },
        { "home",
          "............",
          "............",
          ".....#......",
          "....###.....",
          "...#####....",
          "..#######...",
          ".#########..",
          "...#####....",
          "...#...#....",
          "...#...#....",
          "...#.#.#....",
          "...#.#.#....",
          "...#####....",
          "............",
          "............",
          "............",
          "............",
          "............" },
        { "speed",
          "............",
          "............",
          "...#####....",
          "..##...##...",
          ".##.....##..",
          "##...#...##.",
          "##..##...##.",
          "##.###...##.",
          "##.......##.",
          ".##.....##..",
          "..##...##...",
          "...#####....",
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

    private static BufferedImage art(String[] icon) {
        BufferedImage small = new BufferedImage(CW, CH, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < CH; y++) {
            String row = y + 1 < icon.length ? icon[y + 1] : "";
            for (int x = 0; x < CW; x++) {
                boolean on = x < row.length() && row.charAt(x) == '#';
                small.setRGB(x, y, on ? 0xFFFFFFFF : 0x00000000);
            }
        }
        return zoom(small);
    }

    private static void write(Path dir, String name, BufferedImage img) throws IOException {
        ImageIO.write(img, "PNG", dir.resolve(name + ".png").toFile());
    }

    private MakeFont() {}
}
