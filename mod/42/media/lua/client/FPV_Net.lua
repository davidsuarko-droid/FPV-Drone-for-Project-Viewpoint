-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
--
-- This program is free software: you can redistribute it and/or modify it under
-- the terms of the GNU General Public License as published by the Free Software
-- Foundation, either version 3 of the License, or (at your option) any later
-- version. See <https://www.gnu.org/licenses/> for the full text.
--
-- SPDX-License-Identifier: GPL-3.0-or-later

--[[
    Telling other people where your drone is, and hearing about theirs.

    Only in a game with other people: in single player every function here returns immediately,
    and the sound comes straight from the flight model as before.

    What travels is the least that is useful - where it is, how hard it is working, whether it
    is armed - ten times a second. The drone is flown and simulated entirely on its owner's
    machine; everyone else only ever hears it, so nothing here needs to be authoritative and a
    dropped packet costs nothing but a moment of a steady note.
--]]

FPVNet = FPVNet or {}

local MODULE = "FPVDrone"
local EVERY = 100               -- ms between updates: plenty for a sound, cheap on the wire
local lastSent = 0

--- Called every frame by the OSD with your own drone's state, or nil when it is not out.
function FPVNet.mine(s)
    if not isClient() then return end
    local now = getTimestampMs()
    if s == nil then
        if lastSent ~= 0 then
            lastSent = 0
            sendClientCommand(MODULE, "gone", {})
        end
        return
    end
    if now - lastSent < EVERY then return end
    lastSent = now
    sendClientCommand(MODULE, "state", {
        x = s.x, y = s.y, z = s.z, throttle = s.throttle,
        armed = s.armed and 1 or 0, kind = s.kind,
    })
end

FPVHook.on("OnServerCommand", "FPV_Net.OnServerCommand", function(module, command, args)
    if module ~= MODULE or not args then return end
    local owner = args.owner
    if not owner then return end
    local me = getPlayer()
    if me and owner == me:getUsername() then return end     -- ours is fed directly, not round trip
    if command == "state" then
        FPVSound.seen(owner, {
            x = args.x or 0, y = args.y or 0, z = args.z or 0,
            throttle = args.throttle or 0, armed = args.armed == 1, kind = args.kind,
        })
    elseif command == "gone" then
        FPVSound.gone(owner)
    elseif command == "bang" then
        FPVSound.bang(args.x or 0, args.y or 0, args.z or 0)
    end
end)
