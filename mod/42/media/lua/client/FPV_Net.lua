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

    The drone is flown and simulated entirely on its owner's machine; everyone else hears it
    (FPVSound) and, with the Java side running, sees it (fpv.Others, drawn by fpv.Airframe).
    What travels is where it is, how hard it is working, how it leans: ten times a second while
    it moves, once a second while it stands still, so a landed drone does not cost a hundred
    messages a minute for nothing. What it looks like goes only when it changes; the server keeps
    it and gives it once to each who comes near (FPV_Net_Server.lua). Nothing here needs to be
    authoritative and a dropped packet costs nothing but a moment of a steady note.
--]]

FPVNet = FPVNet or {}

--- The echo (DVD 07.12.2026: no second player to look with). This client's own drone comes back
--- to it as someone else's, ECHO_EAST squares east of where it flies: through the server and
--- back on a server, through the same functions without one. A bench switch, F10.
FPVNet.echo = FPVNet.echo or false
FPVNet.ECHO = "echo"
FPVNet.ECHO_EAST = 2

local MODULE = "FPVDrone"
local EVERY = 100               -- ms between updates while it moves
local STILL = 1000              -- and while it does not: fpv.Others forgets it after 3 s of nothing
local lastSent, lastKey, lastLook = 0, nil, nil

local function myName()
    local me = getPlayer()
    return me and me:getUsername() or "me"
end

--- This client's drone as fpv.Others draws it: the lean and propellers, and the look; nil, nil without the Java side.
local function wire()
    local ok, w = pcall(function() return FPVDroneJ and FPVDroneJ.wire and FPVDroneJ.wire() end)
    if not ok or type(w) ~= "string" then return nil, nil end
    return w:match("^([^;]+);(.+)$")
end

--- Out to the server, or with none and the echo on, straight back as the server would send it.
local function send(command, args)
    if isClient() then
        sendClientCommand(MODULE, command, args)
    else
        args.owner = myName()
        FPVNet.heard(command, args)
    end
end

--- Called every frame by the OSD with your own drone's state, or nil when it is not out.
function FPVNet.mine(s)
    if not isClient() and not FPVNet.echo then return end
    local now = getTimestampMs()
    if s == nil then
        if lastSent ~= 0 then
            lastSent, lastKey, lastLook = 0, nil, nil
            send("gone", {})
        end
        return
    end
    if now - lastSent < EVERY then return end
    local pose, look = wire()
    local key = string.format("%.2f %.2f %.2f %.0f %s", s.x, s.y, s.z, s.throttle or 0, pose or "")
    if key == lastKey and now - lastSent < STILL then return end
    lastSent, lastKey = now, key
    local args = {
        x = s.x, y = s.y, z = s.z, throttle = s.throttle,
        armed = s.armed and 1 or 0, kind = s.kind, pose = pose,
        echo = FPVNet.echo and 1 or nil,
    }
    if look ~= lastLook then args.look, lastLook = look, look end
    send("state", args)
end

--- The echo on or off. Off, its drone goes at once; on, the look goes again for it to wear.
function FPVNet.echoToggle()
    FPVNet.echo = not FPVNet.echo
    lastLook = nil
    if not FPVNet.echo then
        FPVSound.gone(FPVNet.ECHO)
        if FPVDroneJ and FPVDroneJ.otherGone then FPVDroneJ.otherGone(FPVNet.ECHO) end
    end
end

--- How light it is where someone's drone is, 0..1, or nil where this client has no square there.
function FPVNet.light(x, y, z)
    local ok, l = pcall(function()
        local sq = getCell():getGridSquare(math.floor(x), math.floor(y), math.floor(z))
        return sq and sq:getLightLevel(0)
    end)
    return ok and type(l) == "number" and l or nil
end

--- Word of a drone, from the server or from the echo.
function FPVNet.heard(command, args)
    local owner = args.owner
    if not owner then return end
    local east = 0
    if owner == myName() then
        if not FPVNet.echo then return end                  -- ours is fed directly, not round trip
        owner, east = FPVNet.ECHO, FPVNet.ECHO_EAST
    end
    if command == "state" then
        local x, y, z = (args.x or 0) + east, args.y or 0, args.z or 0
        FPVSound.seen(owner, {
            x = x, y = y, z = z,
            throttle = args.throttle or 0, armed = args.armed == 1, kind = args.kind,
        })
        if args.pose and FPVDroneJ and FPVDroneJ.other then
            FPVDroneJ.other(owner, x, y, z, args.pose, args.look, FPVNet.light(x, y, z))
        end
    elseif command == "gone" then
        FPVSound.gone(owner)
        if FPVDroneJ and FPVDroneJ.otherGone then FPVDroneJ.otherGone(owner) end
    elseif command == "bang" then
        FPVSound.bang((args.x or 0) + east, args.y or 0, args.z or 0)
    elseif command == "boom" and FPVBoom then
        FPVBoom.show((args.x or 0) + east, args.y or 0, args.z or 0, args.kind, true)
    elseif command == "beep" and FPVBoom then
        FPVBoom.beepAt((args.x or 0) + east, args.y or 0, args.z or 0, true)
    end
end

FPVHook.on("OnServerCommand", "FPV_Net.OnServerCommand", function(module, command, args)
    if module ~= MODULE or not args then return end
    FPVNet.heard(command, args)
end)
