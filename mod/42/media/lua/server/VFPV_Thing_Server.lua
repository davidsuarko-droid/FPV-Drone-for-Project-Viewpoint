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
    The drone as a thing, on a server (docs/multiplayer.md, stage 2). In single player
    VFPV_Thing.lua moves the item itself and none of this runs.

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

require "TimedActions/ISClothingExtraAction"

VFPVThingServer = VFPVThingServer or {}

local MODULE = "VFPVDrone"
local LIFT_REACH = 200          -- squares from the pilot: what their client can have in view
local HANDS = 3                 -- squares: a drone worked on is walked up to first
local FAR = 150                 -- squares: who is told how a drone on a floor is now, as VFPV_Net_Server
local RETRY = 1000              -- ms between looks for the square a landing waits for
--- A drone of somebody else's is made one's own (fpvPilot) only after this long at it: the client's
--- ISVFPVFlash is 30 s, and a client that says it is done sooner is not believed (DVD 08.12.2026:
--- taking one is allowed, but re-flashing it takes far longer than connecting).
local FLASH_MS = 25000
VFPVThingServer.flashing = VFPVThingServer.flashing or {}
local KINDS = { ["Base.VFPVBleatley"] = true, ["Base.VFPVTablas"] = true,
                ["Base.VFPVPillBody"] = true, ["Base.VFPVDelivery7"] = true }

local function number(v) return type(v) == "number" and v - v == 0 end

--- What is kept: air[pilot] in the air, landed[pilot] the last put down for them and where,
--- waiting[pilot] a landing whose square is not there yet.
function VFPVThingServer.book()
    local b = ModData.getOrCreate("VFPVDrone")
    b.air = b.air or {}
    b.landed = b.landed or {}
    b.waiting = b.waiting or {}
    return b
end

--- The drone's own as a plain table: what the item says of itself, nothing that is a table.
--- From a client: only names and plain values, and not without end.
function VFPVThingServer.flat(md)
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

--- owner: the pilot it flies for from now on, written on it (fpvPilot): another player's side
--- does not take it up by chance (VFPV_Thing.lua, othersOn), and this does not let them.
local function describe(item, id, owner)
    local md = VFPVThingServer.flat(item:getModData())
    md.fpvId, md.fpvPilot = id, owner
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

--- The drone with this number on a square. One put down by hand may not know a number the
--- player's side gave it (VFPV_Thing.lua, idOf): the first of that kind without one is it, and now does.
local function onFloor(sq, id, kind)
    local objs = sq and sq:getWorldObjects()
    local none
    for i = 0, (objs and objs:size() or 0) - 1 do
        local o = objs:get(i)
        local item = o and o.getItem and o:getItem()
        if item and KINDS[item:getFullType()] then
            local md = item:getModData()
            if md.fpvId == id then return o end
            if not none and not md.fpvId and item:getFullType() == kind then none = o end
        end
    end
    if none then none:getItem():getModData().fpvId = id end
    return none
end

--- The charge a client says went off or was dropped, against what the server itself has seen taped to
--- that pilot's drone (DVD 23.12.2026): the one in the air, the one just lost, the one put down last.
--- Spent once. An alarm ringing does nothing to the world and is not asked about. The bench sends
--- drones up with charges that were never items: whoever has the bench on a server may.
VFPVThingServer.gone = VFPVThingServer.gone or {}
function VFPVThingServer.spend(player, number)
    local kind = VFPVBoom.KINDS[number]
    if kind and kind.ring then return true end
    if not kind then number = number - 100 end
    local b, owner = VFPVThingServer.book(), player:getUsername()
    local landed = b.landed[owner]
    for _, d in pairs({ b.air[owner] or false, VFPVThingServer.gone[owner] or false, landed and landed.d or false }) do
        if d and d.md and d.md.fpvCharge == number then
            d.md.fpvCharge = 0
            -- Lying with it still on: the thing on the floor has not got it any more either.
            local obj = landed and d == landed.d and onFloor(getCell():getGridSquare(landed.x, landed.y, landed.z), d.id)
            if obj then obj:getItem():getModData().fpvCharge = 0 end
            return true
        end
    end
    local ok, admin = pcall(function() return player:getRole():hasCapability(Capability.TeleportToCoordinates) end)
    return ok and admin == true
end

--- The drone a player asks about: in their things by the game's number, or on a floor in reach.
local function droneOf(player, a)
    if number(a.iid) then
        local item = player:getInventory():getItemWithIDRecursiv(a.iid)
        return item and KINDS[item:getFullType()] and item or nil
    end
    if not (type(a.id) == "string" and number(a.x) and number(a.y) and number(a.z)) then return nil end
    if math.max(math.abs(player:getX() - a.x), math.abs(player:getY() - a.y)) > HANDS then return nil end
    local obj = onFloor(getCell():getGridSquare(a.x, a.y, a.z), a.id, a.type)
    return obj and obj:getItem(), obj
end

--- Something of theirs, by the game's number, of a kind it has to be.
local function theirs(player, iid, kind)
    if not (number(iid) and kind) then return nil end
    local item = player:getInventory():getItemWithIDRecursiv(iid)
    return item and item:getFullType() == kind and item or nil
end

--- How the drone is now, to whoever has a copy of it: the player whose bag it is in, or all near
--- the floor it lies on (VFPV_Thing.lua, VFPVDrone.told).
function VFPVThingServer.tell(player, drone, obj)
    local out = { md = VFPVThingServer.flat(drone:getModData()), cond = drone:getCondition() }
    if not obj then
        out.iid = drone:getID()
        sendServerCommand(player, MODULE, "drone", out)
        return
    end
    local sq = obj:getSquare()
    out.id, out.x, out.y, out.z = drone:getModData().fpvId, sq:getX(), sq:getY(), sq:getZ()
    local list = getOnlinePlayers()
    for i = 0, (list and list:size() or 0) - 1 do
        local p = list:get(i)
        if math.max(math.abs(p:getX() - out.x), math.abs(p:getY() - out.y)) <= FAR then
            sendServerCommand(p, MODULE, "drone", out)
        end
    end
end

--- The pack on and off, a charge on and off, a go of mending: the same work as in single player
--- (VFPV_Pack, VFPV_Tape, VFPV_Craft), done here to the server's own copies, and only what may be.
function VFPVThingServer.work(command, player, args)
    local drone, obj = droneOf(player, args)
    if not drone then return end
    local md = drone:getModData()
    if command == "flash" then
        local owner = player:getUsername()
        if not md.fpvPilot or md.fpvPilot == owner then return end
        local key, now = tostring(md.fpvId or drone:getID()), getTimestampMs()
        if args.start == 1 then
            VFPVThingServer.flashing[owner] = { key = key, at = now }
            return
        end
        local f = VFPVThingServer.flashing[owner]
        if not (f and f.key == key and now - f.at >= FLASH_MS) then return end
        VFPVThingServer.flashing[owner] = nil
        md.fpvPilot = owner
    elseif command == "pack" then
        if args.pack == nil then
            if VFPVPack.soc(drone) == nil then return end
            VFPVPack.takeOff(player, drone)
        else
            local pack = theirs(player, args.pack, VFPVPack.FOR[drone:getFullType()])
            if not pack or VFPVPack.soc(drone) ~= nil then return end
            VFPVPack.putOn(player, drone, pack)
        end
    elseif command == "tape" then
        local how = VFPVTape.DRONES[drone:getFullType()]
        if not how then return end
        if args.charge == nil then
            if (md.fpvCharge or 0) == 0 then return end
            VFPVTape.done(player, drone, nil, 0, 0)
        else
            local k = args.kind
            local charge = number(k) and theirs(player, args.charge, VFPVTape.KINDS[k])
            if not charge or (md.fpvCharge or 0) > 0 then return end
            local goes = how == "tape" and VFPVTape.tapeFor(k) or 0
            if VFPVTape.tapeHas(player) < goes then return end
            VFPVTape.done(player, drone, charge, k, goes)
        end
    elseif command == "repair" then
        if drone:getCondition() >= drone:getConditionMax() then return end
        if not VFPVCraft.repairOnce(player, drone) then return end
    elseif command == "paint" then
        if not VFPVLooks.can(drone, args.what, args.color) then return end
        VFPVLooks.paint(drone, args.what, args.color)
    else
        return
    end
    VFPVThingServer.tell(player, drone, obj)
end

--- The landing waiting for this pilot, put down if its square is there. True when it was.
function VFPVThingServer.place(owner)
    local b = VFPVThingServer.book()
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

function VFPVThingServer.command(command, player, args)
    local owner = player and player:getUsername()
    if not owner then return end
    args = type(args) == "table" and args or {}
    local b = VFPVThingServer.book()
    local id = type(args.id) == "string" and args.id or nil

    if command == "up" then
        if not (id and number(args.iid)) then return end
        local item = player:getInventory():getItemWithIDRecursiv(args.iid)
        if not (item and KINDS[item:getFullType()]) then return end
        -- Somebody else's flies only once re-flashed (flash).
        local who = item:getModData().fpvPilot
        if who and who ~= owner then return end
        b.air[owner] = describe(item, id, owner)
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
        local obj = onFloor(sq, id, nil)
        if not obj then return end
        local who = obj:getItem():getModData().fpvPilot
        if who and who ~= owner then return end
        local l = b.landed[owner]
        -- The same drone left lying elsewhere, flown from where the client had no square for it,
        -- and since landed again: this one is only taken away.
        local old = l and l.d.id == id and not (l.x == args.x and l.y == args.y and l.z == args.z)
        if not old then b.air[owner] = describe(obj:getItem(), id, owner) end
        sq:transmitRemoveItemFromSquare(obj)
        pcall(function() obj:getItem():setWorldItem(nil) end)

    elseif command == "land" then
        local was = b.air[owner]
        -- Or the one put down for them last, flown from where their client had no square to take
        -- it up from (VFPV_Thing.lua, stale): that one is taken away when the square is there.
        if not (was and was.id == id) then was = b.landed[owner] and b.landed[owner].d end
        if not (was and was.id == id and args.type == was.type) then return end
        for _, k in ipairs({ "x", "y", "z", "fx", "fy", "fz", "rx", "ry", "rz" }) do
            if not number(args[k]) then return end
        end
        local cond = number(args.cond) and math.min(args.cond, was.cond or args.cond) or was.cond
        local d = { id = id, type = was.type, md = VFPVThingServer.flat(args.md), cond = cond,
                    name = type(args.name) == "string" and #args.name < 128 and args.name or nil }
        d.md.fpvPilot = owner
        -- What hangs on it is what the server saw taped on, or nothing: not a bomb out of thin air.
        -- Let go of and still falling, it is remembered for when it goes off.
        local had = was.md and was.md.fpvCharge or 0
        if (d.md.fpvCharge or 0) ~= had then d.md.fpvCharge = 0 end
        VFPVThingServer.gone[owner] = d.md.fpvCharge ~= had and was or nil
        local x, y, z = math.floor(args.x), math.floor(args.y), math.floor(args.z)
        b.air[owner] = nil
        b.landed[owner] = { d = d, x = x, y = y, z = z }
        b.waiting[owner] = { d = d, x = x, y = y, z = z, fx = args.fx, fy = args.fy, fz = args.fz,
                             rx = args.rx, ry = args.ry, rz = args.rz }
        VFPVThingServer.place(owner)

    elseif command == "back" then
        local was = b.air[owner]
        if not was then return end
        local d = was
        if id == was.id and type(args.md) == "table" then
            d = { id = was.id, type = was.type, md = VFPVThingServer.flat(args.md), cond = was.cond, name = was.name }
            d.md.fpvPilot = owner
            if (d.md.fpvCharge or 0) ~= (was.md.fpvCharge or 0) then d.md.fpvCharge = 0 end
        end
        b.air[owner] = nil
        local item = make(d)
        if not item then return end
        player:getInventory():AddItem(item)
        sendAddItemToContainer(player:getInventory(), item)

    elseif command == "lost" then
        VFPVThingServer.gone[owner] = b.air[owner]      -- the blast that took it may be told of after
        b.air[owner] = nil

    elseif command == "pack" or command == "tape" or command == "repair" or command == "paint"
            or command == "flash" then
        VFPVThingServer.work(command, player, args)

    elseif command == "swap" then
        VFPVThingServer.swap(player, args.from, args.to)
    end
end

--- Goggles up and down, the transmitter from the strap to the hands and back (VFPV_Wear.lua): one
--- worn thing for another, as the game's own ISClothingExtraAction:complete does it.
local SWAPS = { ["Base.VFPVGoggles"] = "Base.VFPVGogglesDown", ["Base.VFPVGogglesDown"] = "Base.VFPVGoggles",
                ["Base.VFPVController"] = "Base.VFPVControllerHeld", ["Base.VFPVControllerHeld"] = "Base.VFPVController" }

function VFPVThingServer.swap(player, from, to)
    if type(from) ~= "string" or SWAPS[from] ~= to then return false end
    local worn, item = player:getWornItems(), nil
    for i = 0, worn:size() - 1 do
        local it = worn:get(i):getItem()
        if it and it:getFullType() == from then item = it break end
    end
    if not item then return false end
    local inv = player:getInventory()
    local new = ISClothingExtraAction.createItemNew(ISClothingExtraAction, item, instanceItem(to))
    player:removeWornItem(item, false)
    inv:Remove(item)
    sendRemoveItemFromContainer(inv, item)
    inv:AddItem(new)
    sendAddItemToContainer(inv, new)
    player:setWornItem(new:getBodyLocation(), new)
    sendClothing(player, new:getBodyLocation(), new)
    syncVisuals(player)
    triggerEvent("OnClothingUpdated", player)
    return true
end

local next = 0
--- Landings waiting for their square: looked at once a second, there are only ever a few.
function VFPVThingServer.tick(now)
    if now < next then return end
    next = now + RETRY
    for owner in pairs(VFPVThingServer.book().waiting) do VFPVThingServer.place(owner) end
end

Events.OnClientCommand.Add(function(module, command, player, args)
    if module ~= MODULE then return end
    VFPVThingServer.command(command, player, args)
end)
Events.OnTick.Add(function() if isServer() then VFPVThingServer.tick(getTimestampMs()) end end)
