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
    Passing drone positions between players (DVD 07.12.2026: ten drones up at once, in
    different places, and nobody loaded with what is far from them).

    The server does not simulate anything here - the drone is flown on its owner's machine - it
    stamps who a message came from, so a client cannot claim to be someone else's drone, and
    passes it on only to those it matters to:

      * within NEAR squares of a player, or of that player's own drone in the air (a pilot sees
        from their drone, not from where they stand), every message: ten a second;
      * within FAR, one message in FAR_EVERY: twice a second, enough to hear it and see it go by;
      * further, nothing. The client forgets a drone it has not heard of for three seconds.

    Ten drones near ten players is then a hundred small messages a second each way at most, and
    a drone over the other side of the map costs a player nothing. A client sending faster than
    an honest one is cut back to the honest rate, and what it sends must be numbers. What a
    drone looks like (look) the pilot sends when it changes; it is kept here and given to each
    player once, when the drone comes near them.
--]]

VFPVNetServer = VFPVNetServer or {}

local MODULE = "VFPVDrone"
local NEAR, FAR, FAR_EVERY = 60, 150, 5
local FASTEST = 80              -- ms between one pilot's messages; theirs come every 100
local BANG_EVERY = 300          -- and between their crashes
local QUIET = 3000              -- ms without a word from a drone and it is not in the air
local BOOM_EVERY = 200          -- ms between one pilot's booms: an alarm rings once a second
local BOOM_REACH = 40           -- squares from the pilot or from where their drone last was
local SEEN_FOR = 15000          -- how long where their drone was counts: a charge falls after it lands
--- How far from its pilot a drone can be, in squares. Past the world the game keeps around a player
--- (72 squares at the default chunk grid) there is nothing to fly in: further is a lie, and a
--- lie about where a drone is would be a blast anywhere on the map (BOOM_REACH is counted from it).
--- ponytail: a fixed number, not the pilot's radio range - that is a setting on their side.
local MAX_AWAY = 300

--- By pilot: { x, y, at, n, look, told = { [player] = at }, bang }.
VFPVNetServer.drones = VFPVNetServer.drones or {}
local drones = VFPVNetServer.drones
--- By pilot, where their drone was last and when, kept after it is gone; and their last boom.
VFPVNetServer.seen = VFPVNetServer.seen or {}
VFPVNetServer.boomed = VFPVNetServer.boomed or {}
local seen, boomed = VFPVNetServer.seen, VFPVNetServer.boomed

local function number(v) return type(v) == "number" and v - v == 0 end      -- not NaN, not infinite

local function players()
    local list, out = getOnlinePlayers(), {}
    if not list then return out end
    for i = 0, list:size() - 1 do out[#out + 1] = list:get(i) end
    return out
end

--- How far a drone at x, y is from player p, or from p's own drone in the air if that is nearer.
function VFPVNetServer.away(p, x, y, now)
    local d = math.max(math.abs(p:getX() - x), math.abs(p:getY() - y))
    local own = drones[p:getUsername()]
    if own and now - own.at < QUIET then
        d = math.min(d, math.max(math.abs(own.x - x), math.abs(own.y - y)))
    end
    return d
end

function VFPVNetServer.command(module, command, player, args, now)
    if module ~= MODULE or not player then return end
    local owner = player:getUsername()
    if not owner then return end
    args = type(args) == "table" and args or {}
    local d = drones[owner]

    if command == "gone" then
        drones[owner] = nil
        sendServerCommand(MODULE, "gone", { owner = owner })       -- rare, and to all who may have it
        return
    end
    if command ~= "state" and command ~= "bang" and command ~= "boom" and command ~= "beep" then return end
    if not (number(args.x) and number(args.y) and number(args.z)) then return end
    if math.max(math.abs(player:getX() - args.x), math.abs(player:getY() - args.y)) > MAX_AWAY then return end

    -- A blast, a dropped thing or an alarm, and a Beeper starting (VFPV_Boom.lua): what it does to
    -- the world is done here, where it stays done, and the others near are shown it. Only near
    -- the pilot or where their drone just was, not as often as asked, only kinds there are, and only
    -- a charge the server saw taped to their drone.
    if command == "boom" or command == "beep" then
        local k = args.kind
        if command == "boom" and not (number(k) and k == math.floor(k) and VFPVBoom
                and (VFPVBoom.KINDS[k] or VFPVBoom.KINDS[k - 100])) then return end
        if boomed[owner] and now - boomed[owner] < BOOM_EVERY then return end
        local where = seen[owner]
        local reach = math.max(math.abs(player:getX() - args.x), math.abs(player:getY() - args.y))
        if where and now - where.at < SEEN_FOR then
            reach = math.min(reach, math.max(math.abs(where.x - args.x), math.abs(where.y - args.y)))
        end
        if reach > BOOM_REACH then return end
        if command == "boom" and not VFPVThingServer.spend(player, k) then return end
        boomed[owner] = now
        if command == "boom" then VFPVBoom.world(args.x, args.y, args.z, k, player) end
        local out = { owner = owner, x = args.x, y = args.y, z = args.z, kind = k }
        for _, p in ipairs(players()) do
            if p ~= player and VFPVNetServer.away(p, args.x, args.y, now) <= FAR then
                sendServerCommand(p, MODULE, command, out)
            end
        end
        return
    end

    if command == "bang" then
        if d and d.bang and now - d.bang < BANG_EVERY then return end
        if d then d.bang = now end
        local out = { owner = owner, x = args.x, y = args.y, z = args.z }
        for _, p in ipairs(players()) do
            if p ~= player and VFPVNetServer.away(p, args.x, args.y, now) <= FAR then
                sendServerCommand(p, MODULE, "bang", out)
            end
        end
        return
    end

    if d and now - d.at < FASTEST then return end
    if not d or now - d.at >= QUIET then
        d = { told = {}, n = 0, look = d and d.look }
        drones[owner] = d
    end
    d.x, d.y, d.at, d.n = args.x, args.y, now, d.n + 1
    seen[owner] = { x = args.x, y = args.y, at = now }
    if type(args.look) == "string" and args.look ~= d.look then d.look, d.told = args.look, {} end

    local out = {
        owner = owner, x = args.x, y = args.y, z = args.z,
        throttle = number(args.throttle) and args.throttle or 0, armed = args.armed == 1 and 1 or 0,
        kind = type(args.kind) == "string" and args.kind or nil,
        pose = type(args.pose) == "string" and #args.pose < 64 and args.pose or nil,
    }
    for _, p in ipairs(players()) do
        -- The pilot too, when they asked for the echo (VFPV_Net.lua): no second player to look with.
        if p ~= player or args.echo == 1 then
            local away = VFPVNetServer.away(p, args.x, args.y, now)
            if away <= NEAR or (away <= FAR and d.n % FAR_EVERY == 0) then
                local name = p:getUsername()
                -- Told the look, unless it has been out of their hearing long enough to be forgotten.
                local told = d.told[name]
                out.look = (d.look and (not told or now - told >= QUIET)) and d.look or nil
                d.told[name] = now
                sendServerCommand(p, MODULE, "state", out)
            end
        end
    end
end

Events.OnClientCommand.Add(function(module, command, player, args)
    if module ~= MODULE then return end
    VFPVNetServer.command(module, command, player, args, getTimestampMs())
end)
