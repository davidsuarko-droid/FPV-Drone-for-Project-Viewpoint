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

--[[ FPV Drone: the game's events, so that a file read again is not hooked in twice.

     The bench reads the mod's Lua again while the game runs (DVD 27.11.2026: no restart for
     every change). A file that says Events.OnTick.Add(f) says it again when it is read again,
     and then f runs twice a tick, then three times. Here each hook has a name, is added to the
     game once, and calls whatever was last given under that name - the newest code.
]]

VFPVHook = VFPVHook or { fn = {}, added = {} }

--- The right-click menus: what the mod puts in one goes to its top. Added after the game's own,
--- under all of them, it was lost (DVD 06.12.2026: "Connect Transmitter" and the pack, too far down).
local MENUS = { OnFillInventoryObjectContextMenu = true, OnFillWorldObjectContextMenu = true }

--- Options past the first `from` to the top of the menu, in the order they were added.
function VFPVHook.lift(context, from)
    local opts = context and context.options
    if type(opts) ~= "table" or #opts <= from then return end
    local moved = {}
    for i = from + 1, #opts do moved[#moved + 1] = opts[i] end
    for i = 1, from do moved[#moved + 1] = opts[i] end
    for i, o in ipairs(moved) do o.id = i opts[i] = o end
end

function VFPVHook.on(event, name, f)
    VFPVHook.fn[name] = f
    if VFPVHook.added[name] then return end
    VFPVHook.added[name] = true
    if not MENUS[event] then
        Events[event].Add(function(...) return VFPVHook.fn[name](...) end)
        return
    end
    Events[event].Add(function(playerNum, context, ...)
        local from = context and type(context.options) == "table" and #context.options or 0
        local r = VFPVHook.fn[name](playerNum, context, ...)
        pcall(VFPVHook.lift, context, from)
        return r
    end)
end
