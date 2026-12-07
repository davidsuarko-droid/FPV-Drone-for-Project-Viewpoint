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
    The drone as a thing, on a server (docs/multiplayer.md, stage 2). In single player
    FPV_Thing.lua moves the item itself and none of this runs.

    On a server only the server can put a thing on a floor or take one off it for everyone: a
    client doing it does it for itself, the others go on seeing it, and it is back when the
    client comes again. So the pilot's client says what happened and this does it:

      up    {id, iid}     out of the pilot's bag into the air
      lift  {id, x,y,z}   off a floor into the air
      land  {id, ...}     down onto a floor, as the pilot's flight left it
      back  {id?, md?}    the game was left in the air: into the bag again
      lost  {}            it is no more (blown up, or the bench's)

    What is in the air is in nobody's container, so it is written down here (ModData, kept with
    the server's save): which drone, of what kind, how worn. A landing is taken only for the drone
    this pilot has in the air, of that kind and no less worn - a client cannot land a drone it
    never had. The rest of the drone (its pack, its charge, its state) is the pilot's flight and
    comes from the pilot, as it does in single player.

    A drone flies far from its pilot, and the server has squares only near players: a landing
    where there are none yet waits here and is put down when the square is there.
--]]

FPVThingServer = FPVThingServer or {}

local MODULE = "FPVDrone"
local LIFT_REACH = 200          -- squares from the pilot: what their client can have in view
local RETRY = 1000              -- ms between looks for the square a landing waits for
local KINDS = { ["Base.FPVBleatley"] = true, ["Base.FPVTablas"] = true,
                ["Base.FPVPillBody"] = true, ["Base.FPVDelivery7"] = true }

local function number(v) return type(v) == "number" and v - v == 0 end

--- What is kept: air[pilot] in the air, landed[pilot] the last put down for them and where,
--- waiting[pilot] a landing whose square is not there yet.
function FPVThingServer.book()
    local b = ModData.getOrCreate("FPVDrone")
    b.air = b.air or {}
    b.landed = b.landed or {}
    b.waiting = b.waiting or {}
    return b
end

--- The drone's own as a plain table: what the item says of itself, nothing that is a table.
--- From a client: only names and plain values, and not without end.
function FPVThingServer.flat(md)
    local out, n = {}, 0
    if type(md) ~= "table" then return out end
    for k, v in pairs(md) do
        local t = type(v)
        if type(k) == "string" and #k < 64 and (t == "number" or t == "boolean" or (t == "string" and #v < 4096)) then
            n = n + 1
            if n > 200 then break end
            out[k] = v
        end
    end
    return out
end

local function describe(item, id)
    local md = FPVThingServer.flat(item:getModData())
    md.fpvId = id
    return { id = id, type = item:getFullType(), md = md, cond = item:getCondition(),
             name = item:isCustomName() and item:getName() or nil }
end

--- The item again, from what was written down.
local function make(d)
    local item = instanceItem(d.type)
    if not item then return nil end
    local md = item:getModData()
    for k, v in pairs(d.md or {}) do md[k] = v end
    md.fpvId = d.id
    if d.cond then item:setCondition(d.cond) end
    if d.name then item:setName(d.name) item:setCustomName(true) end
    return item
end

local function onFloor(sq, id)
    local objs = sq and sq:getWorldObjects()
    for i = 0, (objs and objs:size() or 0) - 1 do
        local o = objs:get(i)
        local item = o and o.getItem and o:getItem()
        if item and KINDS[item:getFullType()] and item:getModData().fpvId == id then return o end
    end
end

--- The landing waiting for this pilot, put down if its square is there. True when it was.
function FPVThingServer.place(owner)
    local b = FPVThingServer.book()
    local w = b.waiting[owner]
    if not w then return false end
    local sq = getCell():getGridSquare(w.x, w.y, w.z)
    if not sq then return false end
    b.waiting[owner] = nil
    local item = make(w.d)
    if not item then return false end
    -- Sent to everyone near by the game itself, on a server.
    sq:AddWorldInventoryItem(item, w.fx, w.fy, w.fz)
    -- The way it lay. A new world object lays it flat and turned anyhow, so it is turned after,
    -- and the game's own placing tool tells the others (ISExtendedPlacementUI does the same).
    item:setWorldXRotation(w.rx)
    item:setWorldYRotation(w.ry)
    item:setWorldZRotation(w.rz)
    local wi = item.getWorldItem and item:getWorldItem()
    if wi and wi.syncExtendedPlacement then wi:syncExtendedPlacement() end
    return true
end

function FPVThingServer.command(command, player, args)
    local owner = player and player:getUsername()
    if not owner then return end
    args = type(args) == "table" and args or {}
    local b = FPVThingServer.book()
    local id = type(args.id) == "string" and args.id or nil

    if command == "up" then
        if not (id and number(args.iid)) then return end
        local item = player:getInventory():getItemWithIDRecursiv(args.iid)
        if not (item and KINDS[item:getFullType()]) then return end
        b.air[owner] = describe(item, id)
        -- Out of the hands and off the belt in the server's copy too, as the client did in its own.
        pcall(function() player:removeFromHands(item) end)
        pcall(function() player:removeAttachedItem(item) end)
        local from = item:getContainer()
        if from then
            from:DoRemoveItem(item)
            sendRemoveItemFromContainer(from, item)
        end

    elseif command == "lift" then
        if not (id and number(args.x) and number(args.y) and number(args.z)) then return end
        local w = b.waiting[owner]
        if w and w.d.id == id and w.x == args.x and w.y == args.y and w.z == args.z then
            -- Up again before it was ever put down.
            b.waiting[owner], b.air[owner] = nil, w.d
            return
        end
        if math.max(math.abs(player:getX() - args.x), math.abs(player:getY() - args.y)) > LIFT_REACH then return end
        local sq = getCell():getGridSquare(args.x, args.y, args.z)
        local obj = onFloor(sq, id)
        if not obj then return end
        local l = b.landed[owner]
        -- The same drone left lying elsewhere, flown from where the client had no square for it,
        -- and since landed again: this one is only taken away.
        local old = l and l.d.id == id and not (l.x == args.x and l.y == args.y and l.z == args.z)
        if not old then b.air[owner] = describe(obj:getItem(), id) end
        sq:transmitRemoveItemFromSquare(obj)
        pcall(function() obj:getItem():setWorldItem(nil) end)

    elseif command == "land" then
        local was = b.air[owner]
        -- Or the one put down for them last, flown from where their client had no square to take
        -- it up from (FPV_Thing.lua, stale): that one is taken away when the square is there.
        if not (was and was.id == id) then was = b.landed[owner] and b.landed[owner].d end
        if not (was and was.id == id and args.type == was.type) then return end
        for _, k in ipairs({ "x", "y", "z", "fx", "fy", "fz", "rx", "ry", "rz" }) do
            if not number(args[k]) then return end
        end
        local cond = number(args.cond) and math.min(args.cond, was.cond or args.cond) or was.cond
        local d = { id = id, type = was.type, md = FPVThingServer.flat(args.md), cond = cond,
                    name = type(args.name) == "string" and #args.name < 128 and args.name or nil }
        local x, y, z = math.floor(args.x), math.floor(args.y), math.floor(args.z)
        b.air[owner] = nil
        b.landed[owner] = { d = d, x = x, y = y, z = z }
        b.waiting[owner] = { d = d, x = x, y = y, z = z, fx = args.fx, fy = args.fy, fz = args.fz,
                             rx = args.rx, ry = args.ry, rz = args.rz }
        FPVThingServer.place(owner)

    elseif command == "back" then
        local was = b.air[owner]
        if not was then return end
        local d = was
        if id == was.id and type(args.md) == "table" then
            d = { id = was.id, type = was.type, md = FPVThingServer.flat(args.md), cond = was.cond, name = was.name }
        end
        b.air[owner] = nil
        local item = make(d)
        if not item then return end
        player:getInventory():AddItem(item)
        sendAddItemToContainer(player:getInventory(), item)

    elseif command == "lost" then
        b.air[owner] = nil
    end
end

local next = 0
--- Landings waiting for their square: looked at once a second, there are only ever a few.
function FPVThingServer.tick(now)
    if now < next then return end
    next = now + RETRY
    for owner in pairs(FPVThingServer.book().waiting) do FPVThingServer.place(owner) end
end

Events.OnClientCommand.Add(function(module, command, player, args)
    if module ~= MODULE then return end
    FPVThingServer.command(command, player, args)
end)
Events.OnTick.Add(function() if isServer() then FPVThingServer.tick(getTimestampMs()) end end)
