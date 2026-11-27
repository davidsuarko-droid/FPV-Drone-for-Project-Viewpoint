-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
--
-- This program is free software: you can redistribute it and/or modify it under
-- the terms of the GNU General Public License as published by the Free Software
-- Foundation, either version 3 of the License, or (at your option) any later
-- version. See <https://www.gnu.org/licenses/> for the full text.
--
-- SPDX-License-Identifier: GPL-3.0-or-later

--[[ FPV Drone: the game's events, so that a file read again is not hooked in twice.

     The bench reads the mod's Lua again while the game runs (DVD 27.11.2026: no restart for
     every change). A file that says Events.OnTick.Add(f) says it again when it is read again,
     and then f runs twice a tick, then three times. Here each hook has a name, is added to the
     game once, and calls whatever was last given under that name - the newest code.
]]

FPVHook = FPVHook or { fn = {}, added = {} }

function FPVHook.on(event, name, f)
    FPVHook.fn[name] = f
    if FPVHook.added[name] then return end
    FPVHook.added[name] = true
    Events[event].Add(function(...) return FPVHook.fn[name](...) end)
end
