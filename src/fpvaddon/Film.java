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

package fpvaddon;

import viewpoint.api.AddonContext;
import viewpoint.api.render.DrawPoint;

/**
 * The analogue video link: hooks the camera pass (fpv.Fisheye#draw) onto the finished frame.
 *
 * It used to be a pass of its own laid over the top, which could only paint specks: Viewpoint
 * does not hand an addon the finished colour, so it never had the picture to work with. The lens
 * has its own copy of the picture, and now the whole analogue look is worked out there
 * (DVD 08.12.2026). Nothing here when not flying: not a single instruction spent.
 */
final class Film {
    /** Registers the pass. Called once, when the addon starts. */
    void attach(AddonContext ctx) {
        ctx.render().draw(DrawPoint.FINAL, fpv.Fisheye::draw);
    }
}
