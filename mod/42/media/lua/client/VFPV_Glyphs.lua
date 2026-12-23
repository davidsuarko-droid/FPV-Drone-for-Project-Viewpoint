-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
--
-- This program is free software: you can redistribute it and/or modify it under
-- the terms of the GNU General Public License as published by the Free Software
-- Foundation, either version 3 of the License, or (at your option) any later
-- version. See <https://www.gnu.org/licenses/> for the full text.
--
-- SPDX-License-Identifier: GPL-3.0-or-later
-- With the linking exception in LICENSE-EXCEPTION.md (GPL section 7).

--[[
    The OSD's own characters.

    A flight controller draws its screen with one bitmap font of 12 by 18 pixel cells, and its
    icons - battery, satellite, arrow home - are more characters of the same font. That is why
    those screens look of a piece, and why putting the game's ordinary UI font next to a drawn
    icon never does. So the numbers are drawn the same way the icons are: one small texture each,
    laid out on a grid, by tools/MakeFont.java.

    Project Zomboid cannot draw part of a texture, so every character is its own file. That is
    fine - they are tiny, the game caches them, and a screenful is a few dozen draws.
--]]

VFPVGlyph = VFPVGlyph or {}

local CELL_W, CELL_H = 12, 18          -- the shape of a cell, which fixes the aspect
--- How far the pen moves per character, as a share of the cell. A touch under one, because
--- the letters are centred in their cells and a full step leaves them looking spelled out.
local ADVANCE = 0.80
local cache = {}

--- The texture for one glyph, remembered - including the fact that it is missing, so a wrong
--- name costs one failed lookup rather than one per frame.
---
--- Asked for three ways. The game indexes everything under media/textures by its bare name,
--- which is how a mod's own files are found reliably; the full paths are there because the
--- first attempt at this put the files where that index does not reach, and the OSD quietly
--- fell back to plain text with nothing to say about why.
local function tex(name)
    local got = cache[name]
    if got == nil then
        for _, where in ipairs({ name, "media/textures/fpv/" .. name .. ".png",
                                 "media/ui/fpv/" .. name .. ".png" }) do
            local ok, t = pcall(function() return getTexture(where) end)
            if ok and t then got = t break end
        end
        if got == nil then got = false end
        cache[name] = got
    end
    return got or nil
end

--- How wide a string will be at this cell height, so it can be right aligned or centred.
--- @param size number height of a cell in pixels
function VFPVGlyph.width(text, size)
    return #text * (size * CELL_W / CELL_H) * ADVANCE
end

--- Draw a string. Unknown characters leave a gap of their own width, which keeps columns of
--- numbers lined up even when something has no glyph.
function VFPVGlyph.draw(ui, text, x, y, size, r, g, b, a)
    local w = size * CELL_W / CELL_H
    for i = 1, #text do
        local c = text:sub(i, i)
        if c ~= " " then
            local t = tex("fpv_g" .. string.byte(c))
            if t then ui:drawTextureScaled(t, x, y, w, size, a or 1, r or 1, g or 1, b or 1) end
        end
        x = x + w * ADVANCE
    end
    return x
end

--- Right aligned, for the columns down the edge of the screen.
function VFPVGlyph.drawRight(ui, text, x, y, size, r, g, b, a)
    return VFPVGlyph.draw(ui, text, x - VFPVGlyph.width(text, size), y, size, r, g, b, a)
end

--- One icon by name: battery, satellite, home, speed, altitude, quad, signal, degrees.
function VFPVGlyph.icon(ui, name, x, y, size, r, g, b, a)
    local t = tex("fpv_" .. name)
    if t then
        ui:drawTextureScaled(t, x, y, size * CELL_W / CELL_H, size, a or 1,
                r or 1, g or 1, b or 1)
    end
    return x + size * CELL_W / CELL_H
end

--- True when the glyphs are actually on disk, so the OSD can fall back to plain text rather
--- than drawing nothing at all if the files are ever missing.
function VFPVGlyph.ready()
    return tex("fpv_g48") ~= nil
end
