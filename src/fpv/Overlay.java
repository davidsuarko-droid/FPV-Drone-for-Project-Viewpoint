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

import viewpoint.api.AddonContext;
import viewpoint.api.Registration;
import viewpoint.api.render.DrawContext;
import viewpoint.api.render.DrawPoint;
import viewpoint.api.render.FrameView;

/**
 * The collision debug view: what the game thinks is in the way, drawn over the picture.
 *
 * Every obstacle fault in this mod has been debugged by reading numbers out of a CSV - the
 * stairs took a month that way, and the whole of it was spent working out where the game thought
 * a surface was. The answer was always in the facts we already gather; nobody could see them.
 *
 * So this draws them. Viewpoint hands an addon the frame's own view and projection matrices
 * (FrameView), which is the part that makes this honest rather than approximate: the lines are
 * placed by the same arithmetic the renderer used, so a box around a wall is where that wall is
 * on screen, not near it. No guessing at the field of view, no fudge factor to tune.
 *
 * What it does not do is hide behind walls. There is no depth test here: the shapes are projected
 * to screen and drawn over everything, which for a debug view is the right way round - the
 * surface you need to see is usually the one you have just flown into.
 */
final class Overlay {
    private Overlay() {}

    /** The frame's own matrices, as the renderer used them. Null until the first frame. */
    private static volatile float[] view;
    private static volatile float[] proj;
    private static volatile double originX, originY, originZ;
    private static volatile boolean on;

    /**
     * Which way round the matrices are read: 0 not settled, 1 column major, 2 row major.
     *
     * OpenGL keeps a matrix in columns and that is what this expects, but "a float[16] from
     * somebody else's renderer" is not a thing to be sure about from reading a signature. So it
     * is settled by measurement instead of by belief: a point a few metres in front of the
     * camera has to land on the screen, and whichever reading puts it there is the right one.
     * One frame answers it, and nothing after that costs anything.
     */

    private static Registration reg;

    static void attach(AddonContext ctx) {
        try {
            reg = ctx.render().draw(DrawPoint.FINAL, Overlay::frame);
            Main.info("overlay: listening for frames");
        } catch (Throwable t) {
            // An older Viewpoint without the render API is not a reason to lose the drone.
            Main.warn("overlay: this Viewpoint does not hand out frames (" + t + ")");
        }
    }

    static void detach() {
        if (reg != null) {
            try { reg.close(); } catch (Throwable ignored) { }
            reg = null;
        }
        forget();
    }

    /** Whether the pilot has the debug view switched on. Nothing is computed while it is off. */
    static void enabled(boolean yes) { on = yes; }
    static boolean enabled() { return on; }

    private static void frame(DrawContext c) {
        // The matrices are taken every frame, whether the collision view is on or not: the drop
        // mark needs them too, and keeping two references and three doubles costs nothing. What
        // is gated by the switch is the work - walking the facts and projecting them.
        try {
            FrameView v = c.view();
            useFrame(v.view(), v.projection(),
                    v.sceneOrigin().x(), v.sceneOrigin().y(), v.sceneOrigin().z());
        } catch (Throwable t) {
            Main.warn("overlay: frame refused (" + t + ")");
            on = false;
        }
    }

    /**
     * Take a frame's matrices, whoever they came from.
     *
     * The renderer is the only thing that calls this in the game, and the test is the only other
     * thing that can: a projection cannot be checked without matrices, and matrices do not exist
     * outside a frame. So this is the seam, and it is the same arithmetic on both sides of it.
     */
    static void useFrame(float[] vm, float[] pm, double ox, double oy, double oz) {
        if (vm == null || pm == null || vm.length < 16 || pm.length < 16) return;
        view = vm;
        proj = pm;
        originX = ox;
        originY = oy;
        originZ = oz;
    }

    /** Where a point in game units lands on the frame, 0..1 across and down, or null. */
    static double[] at(double gx, double gy, double gz) { return place(gx, gy, gz); }

    /** Forget the frame and which way round its matrices were. */
    static void forget() {
        view = null;
        proj = null;
    }

    /** One matrix times one column, in whichever order the matrices turn out to be kept. */
    private static void mul(float[] m, double[] v, double[] out, int how) {
        for (int r = 0; r < 4; r++) {
            double s = 0;
            for (int k = 0; k < 4; k++) {
                s += (how == 1 ? m[k * 4 + r] : m[r * 4 + k]) * v[k];
            }
            out[r] = s;
        }
    }

    /**
     * A point in game units to a place on the frame, 0..1 across and down.
     *
     * Returns null for anything behind the camera or outside the frame by more than its own
     * width: a line with one end behind the eye has no place on the screen, and letting it
     * through draws a streak across the picture instead.
     */
    private static double[] place(double gx, double gy, double gz) {
        float[] vm = view, pm = proj;
        if (vm == null || pm == null) return null;
        // The scene is x west, y up in metres, z north (viewpoint.input.WorldPose). Written as x,
        // y, level this drew south as up, and a ceiling far overhead that came down as you neared.
        double[] p = { originX - gx, (gz - originZ) * Drone.LEVEL_M, originY - gy, 1 };
        return run(vm, pm, p, 1);      // columns: Viewpoint hands out Matrix4f.get(float[])
    }

    private static double[] run(float[] vm, float[] pm, double[] p, int how) {
        double[] eye = new double[4], clip = new double[4];
        mul(vm, p, eye, how);
        mul(pm, eye, clip, how);
        if (clip[3] <= 0.0001) return null;                  // behind the lens
        double x = clip[0] / clip[3], y = clip[1] / clip[3];
        if (x < -3 || x > 3 || y < -3 || y > 3) return null;  // off the frame, and far off
        double[] seen = { x, y };
        Fisheye.bend(seen);                                   // where the lens puts it
        return new double[] { seen[0] * 0.5 + 0.5, 0.5 - seen[1] * 0.5 };
    }

    // ---- the shapes themselves

    private static final int WALL = 1, GLASS = 2, SOFT = 3, RAMP = 4, DRONE = 5;

    /**
     * Everything worth drawing this frame: "kind,x1,y1,x2,y2;" with the places 0..1 of the frame.
     *
     * The facts are the same ones the flight model flies by - the sixteen squares round the drone
     * and the thirty-two lines between them - so what is drawn here is what the model believes,
     * which is the point. A box in the wrong place is then a fault worth having found.
     */
    static String shapes() {
        if (!on || view == null) return "";
        StringBuilder b = new StringBuilder();
        Drone.Facts f = Drone.seenFacts();
        double lvl = Math.floor(Drone.homeLevel() + Drone.droneUpM() / Drone.LEVEL_M);

        // From the facts' own square, not the drone's.
        //
        // These two are the same square almost always and different exactly when the drone has
        // just crossed a line, because the facts are gathered on the game thread and the drone
        // moves on the render thread. Drawn from the drone's square, every box jumped a whole
        // square sideways on the frames that mattered most - which is "collisions are drawn
        // crooked" and made the view untrustworthy precisely when it was being read.
        int reach = Drone.BLOCK / 2;
        for (int dy = -reach; dy <= reach; dy++) {
            for (int dx = -reach; dx <= reach; dx++) {
                int i = ((dy + reach) * Drone.BLOCK + (dx + reach)) * 2;
                if (i + 1 >= f.edges().length) continue;
                double sx = f.ix() + dx, sy = f.iy() + dy;
                // North line of this square: along x, at this y.
                edge(b, f.edges()[i], sx, sy, sx + 1, sy, lvl);
                // West line: along y, at this x.
                edge(b, f.edges()[i + 1], sx, sy, sx, sy + 1, lvl);

                // And the staircase, which is the one thing that is a square rather than a line.
                {
                    int s = (dy + reach) * Drone.BLOCK + (dx + reach);
                    if (s < f.squares().length && (f.squares()[s] & WorldRules.RAMP) != 0) {
                        double z = f.tops()[s] / Drone.LEVEL_M;
                        box(b, RAMP, sx, sy, sx + 1, sy + 1, z);
                    }
                }
            }
        }

        // The drone's own hitbox, because "I crashed into nothing" is first of all a question
        // about where the drone is and how big we think it is.
        double cx = Drone.droneSquareX(), cy = Drone.droneSquareY();
        double cz = lvl + (Drone.droneUpM() % Drone.LEVEL_M) / Drone.LEVEL_M;
        double r = Drone.hitRadiusM();
        box(b, DRONE, cx - r, cy - r, cx + r, cy + r, cz);

        return b.toString();
    }

    /** One line between two squares, as a rectangle standing on the storey floor. */
    private static void edge(StringBuilder b, int bits, double x1, double y1, double x2, double y2,
                             double lvl) {
        if (bits == 0) return;
        int kind;
        if ((bits & WorldRules.WINDOW) != 0 && (bits & WorldRules.GONE) == 0) {
            kind = GLASS;
        } else if ((bits & WorldRules.BLOCKED) != 0 && (bits & WorldRules.DOOR_OPEN) == 0) {
            kind = WALL;
        } else if ((bits & (WorldRules.HOPPABLE | WorldRules.DOOR_OPEN | WorldRules.FRAME)) != 0) {
            kind = SOFT;
        } else {
            return;
        }
        // A storey is a storey tall. Glass is drawn only between the sill and the lintel, which
        // is where the model lets it stop the drone - the brick above and below a window is a
        // wall, and drawing the pane over all of it would hide that distinction.
        double lo = lvl, hi = lvl + 1;
        if (kind == GLASS) {
            lo = lvl + WorldRules.SILL / Drone.LEVEL_M;
            hi = lvl + WorldRules.LINTEL / Drone.LEVEL_M;
        }
        line(b, kind, x1, y1, lo, x2, y2, lo);
        line(b, kind, x1, y1, hi, x2, y2, hi);
        line(b, kind, x1, y1, lo, x1, y1, hi);
        line(b, kind, x2, y2, lo, x2, y2, hi);
    }

    /** A flat rectangle at one height: a staircase surface, or the airframe. */
    private static void box(StringBuilder b, int kind, double x1, double y1, double x2, double y2,
                            double z) {
        line(b, kind, x1, y1, z, x2, y1, z);
        line(b, kind, x2, y1, z, x2, y2, z);
        line(b, kind, x2, y2, z, x1, y2, z);
        line(b, kind, x1, y2, z, x1, y1, z);
    }

    private static void line(StringBuilder b, int kind, double x1, double y1, double z1,
                             double x2, double y2, double z2) {
        double[] a = place(x1, y1, z1);
        double[] c = place(x2, y2, z2);
        if (a == null || c == null) return;          // one end off the frame: no line to draw
        b.append(kind).append(',')
         .append(Radio.fmt(a[0])).append(',').append(Radio.fmt(a[1])).append(',')
         .append(Radio.fmt(c[0])).append(',').append(Radio.fmt(c[1])).append(';');
    }
}
