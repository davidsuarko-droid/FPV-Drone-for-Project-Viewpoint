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
 * It is a mirror, not the thing itself: the real screen is drawn by FPV_OSD.lua, and the two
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
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        sky(g);

        int cx = W / 2, cy = H / 2;
        int inner = (int) (Math.min(W, H) * 0.30);
        int leftX = cx - inner, rightX = cx + inner;
        int small = Math.max(14, H / 40), mid = (int) (small * 1.35), big = small * 2;

        // the horizon and the crosshair, roughly as the OSD draws them
        g.setColor(new Color(255, 255, 255, 200));
        for (int i = -5; i <= 5; i++) {
            if (i == 0) continue;
            g.fillRect(cx + i * 34 - 12, cy - 1, 24, 2);
        }
        g.drawOval(cx - 5, cy - 5, 10, 10);

        text(g, "ACRO", leftX, cy - 190, mid, false);
        right(g, "RSSI 100%", rightX, cy - 190, small, false);

        int ly = cy - 110;
        String[] left = { "ALT 24M", "HOME 61M", "WIND 11" };
        for (String s : left) { text(g, s, leftX, ly, small, false); ly += small + 6; }
        text(g, "VSI +3.4", leftX, ly, small, false); ly += small + 6;
        text(g, "AIR +2C", leftX, ly, small, true);

        right(g, "47", rightX, cy - 110, big, false);
        right(g, "KM/H", rightX, cy - 110 + big + 2, small - 3, false);

        // the pack, standing up
        int blocks = 6, bw = 46, bh = 18, gap = 4;
        int gx = rightX - bw, gy = cy - 20, tall = blocks * (bh + gap) - gap;
        double nowFill = 0.62, restFill = 0.71;
        g.setColor(new Color(255, 255, 255, 200));
        g.fillRect(gx + bw / 2 - 7, gy - 7, 14, 5);
        g.setColor(new Color(0, 0, 0, 90));
        g.fillRect(gx - 4, gy - 4, bw + 8, tall + 8);
        for (int i = 0; i < blocks; i++) {
            double share = (blocks - i) / (double) blocks;
            boolean lit = nowFill >= share - 0.5 / blocks;
            g.setColor(new Color(255, 255, 255, lit ? 215 : 30));
            g.fillRect(gx, gy + i * (bh + gap), bw, bh);
        }
        g.setColor(new Color(255, 255, 255, 230));
        g.fillRect(gx - 6, (int) (gy + (1 - restFill) * tall) - 1, bw + 12, 3);
        right(g, "3.81V", rightX, gy + tall + 10, mid, false);
        right(g, "1180MAH", rightX, gy + tall + 12 + mid, small, false);

        // the two stick boxes
        int size = 110, boxGap = 34, top = H - 300;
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
        text(g, "THR 46%", cx - 120, top + 124, small, false);

        ImageIO.write(img, "PNG", new File(args.length > 0 ? args[0] : "preview.png"));
        System.out.println("written to " + (args.length > 0 ? args[0] : "preview.png"));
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
