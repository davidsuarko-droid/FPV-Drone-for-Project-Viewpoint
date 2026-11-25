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
    The drone as a thing, and it is the same thing all along: in the bag, in the air, on a floor
    and in the next session. The item itself is moved and never made again, because everything
    that is the drone's own - its number, what is left of its pack, later its wear and whose
    Controller it answers to - is in the item's modData.

    Java owns where the drone is and whether it is up. This moves the item to match, once a tick.
--]]

FPVDrone = FPVDrone or {}

local TYPE = "Base.FPVBleatley"
local REACH = 8             -- squares: how far off a drone lying about can be connected to

local air                   -- the item that is up, which is in nobody's container
local lying                 -- { id, x, y, z } of the one Java says is lying somewhere
local placedAt              -- the parkedAt() that item was put down for
local seen = false          -- whether it has been seen lying: until it has, not seeing it says nothing
local wasOut = false
local lastId                -- the one flown last, which is the one flown next if it is there
local stale                 -- { id, x, y, z } to be taken away when that square is there again

--- Whose number it is. Not the game's item ID: that one changes whenever an item is made anew.
local function idOf(item)
    local md = item:getModData()
    md.fpvId = md.fpvId or getRandomUUID()
    return md.fpvId
end

local function store() return getPlayer():getModData() end

--- The drones lying on a square, however they came to be there.
local function dronesOn(sq)
    local found = {}
    local objs = sq and sq.getWorldObjects and sq:getWorldObjects()
    for i = 0, (objs and objs:size() or 0) - 1 do
        local o = objs:get(i)
        local item = o and o.getItem and o:getItem()
        if item and item.getFullType and item:getFullType() == TYPE then found[#found + 1] = o end
    end
    return found
end

local function lyingOn(sq, id)
    for _, o in ipairs(dronesOn(sq)) do
        if o:getItem():getModData().fpvId == id then return o end
    end
end

--- Off the floor. A square that was unloaded and came back has the same drone on it as another
--- object, so it is found by its number and not by what was remembered.
local function lift(at)
    local sq = getCell():getGridSquare(at.x, at.y, at.z)
    local obj = sq and lyingOn(sq, at.id)
    if not obj then return nil, sq end
    local item = obj:getItem()
    pcall(function() sq:transmitRemoveItemFromSquare(obj) end)
    pcall(function() sq:removeWorldObject(obj) end)
    pcall(function() item:setWorldItem(nil) end)
    return item, sq
end

--- What of the drone has to outlive this session while the item is in nobody's hands.
local function remember()
    local md = store()
    if air then
        local copy = {}
        for k, v in pairs(air:getModData()) do
            if type(v) ~= "table" then copy[k] = v end
        end
        md.fpvAir = copy
    else
        md.fpvAir = nil
    end
    md.fpvLies = lying and { id = lying.id, state = lying.state } or nil
    md.fpvStale = stale
end

--- Put down where Java says it lies. False when the square is not there yet.
local function putDown(at)
    local n = {}
    for part in string.gmatch(at .. ",", "([^,]*),") do n[#n + 1] = tonumber(part) end
    local x, y, level = n[1], n[2], n[3]
    if not x or not level then return false end
    local sq = getCell():getGridSquare(math.floor(x), math.floor(y), level)
    -- Not loaded. Said nothing and tried again next tick: it usually arrives a moment later.
    if not sq then return false end
    -- The bench's own has no item until it lies somewhere.
    local item = air or instanceItem(TYPE)
    if not air and stale then item:getModData().fpvId = stale.id end
    local id = idOf(item)
    local state = FPVDroneJ.state()
    item:getModData().fpvState = state
    -- The item is asked for its world object, not AddWorldInventoryItem: that returns a ComboItem.
    sq:AddWorldInventoryItem(item, x - math.floor(x), y - math.floor(y), n[8] or 0)
    -- The way it lay: three turns Java worked out, see Drone.itemTurn. Left alone, the game lays
    -- every dropped thing down at a random angle.
    item:setWorldXRotation(n[5] or 0)
    item:setWorldZRotation(n[6] or 0)
    item:setWorldYRotation(n[7] or 0)
    air = nil
    lying = { id = id, x = math.floor(x), y = math.floor(y), z = level, state = state }
    lastId, placedAt, seen = id, at, false
    remember()
    print("[FPVDrone] parked at " .. at .. " as " .. id)
    return true
end

--- Make the item match what the drone side says, once a tick.
function FPVDrone.syncParked()
    local at = (FPVDroneJ.parkedAt and FPVDroneJ.parkedAt()) or ""
    local out = FPVDroneJ.flying()
    if stale then
        local item, sq = lift(stale)
        if sq then
            stale = nil
            if out and item and not air then air = item end
            remember()
        end
    end
    if out and not wasOut then
        if FPVDebug.bombing then
            -- The bench's is nobody's. The pilot's own stays lying where it is, a thing on a floor.
            lying, air = nil, nil
        elseif lying and not air then
            local item, sq = lift(lying)
            air = item
            -- Connected to far off, where there are no squares to take it up from yet.
            if not sq then stale = lying end
            lying = nil
        end
        FPVDebug.bombing = false
        placedAt, seen = nil, false
        remember()
    elseif wasOut and not out and at == "" then
        if air then print("[FPVDrone] there is no drone any more: " .. idOf(air)) end
        air, stale = nil, nil
        remember()
    end
    wasOut = out
    if out or at == "" then return end
    if placedAt ~= at then
        if lying and not air then
            -- From another session: it is there, or somebody has been.
            local sq = getCell():getGridSquare(lying.x, lying.y, lying.z)
            if not sq then return end
            placedAt, seen = at, true
        elseif not putDown(at) then
            return
        end
    end
    local sq = lying and getCell():getGridSquare(lying.x, lying.y, lying.z)
    if not sq then return end
    if lyingOn(sq, lying.id) then
        seen = true
    elseif seen then
        print("[FPVDrone] picked up: the drone is with somebody now")
        lying, placedAt, seen = nil, nil, false
        FPVDroneJ.pickedUp()
        remember()
    end
end

--- The drone the pilot has: the one flown last, else the one in the hands, else the first.
function FPVDrone.mine(p)
    local list = p:getInventory():getAllTypeRecurse(TYPE)
    local first
    for i = 0, (list and list:size() or 0) - 1 do
        local item = list:get(i)
        if lastId and item:getModData().fpvId == lastId then return item end
        if not first or p:isPrimaryHandItem(item) or p:isSecondaryHandItem(item) then first = item end
    end
    return first
end

--- Out of the bag, the hands or off the backpack, for good.
local function takeOut(p, item)
    pcall(function()
        if item:getAttachedSlot() ~= -1 then getPlayerHotbar(p:getPlayerNum()):removeItem(item, false) end
    end)
    pcall(function() p:removeFromHands(item) end)
    local from = item:getContainer()
    if not from then return end
    if isClient() then sendRemoveItemFromContainer(from, item) end
    from:DoRemoveItem(item)
end

--- The nearest drone lying about, and where.
local function nearest(p)
    local px, py, pz = math.floor(p:getX()), math.floor(p:getY()), math.floor(p:getZ())
    local best, bestSq, bestD
    for dx = -REACH, REACH do
        for dy = -REACH, REACH do
            local d = dx * dx + dy * dy
            if not bestD or d < bestD then
                local sq = getCell():getGridSquare(px + dx, py + dy, pz)
                local obj = dronesOn(sq)[1]
                if obj then best, bestSq, bestD = obj, sq, d end
            end
        end
    end
    return best, bestSq
end

--- Up: the one that lies connected to, the one in the bag, the one lying about. With none of them
--- there is nothing to fly, and it is said.
function FPVDrone.sendUp(p, yaw)
    if ((FPVDroneJ.parkedAt and FPVDroneJ.parkedAt()) or "") ~= "" then
        FPVDroneJ.resume()
        return
    end
    local item = FPVDrone.mine(p)
    if item then
        FPVDroneJ.carry(item:getModData().fpvState or "")
        FPVDroneJ.launch(p:getX(), p:getY(), p:getZ(), yaw)
        if not FPVDroneJ.flying() then return end
        lastId = idOf(item)
        takeOut(p, item)
        air, lying = item, nil
        remember()
        print("[FPVDrone] out of the bag and into the air: " .. lastId)
        return
    end
    local obj, sq = nearest(p)
    if obj then
        item = obj:getItem()
        local id = idOf(item)
        local x, y = obj:getWorldPosX(), obj:getWorldPosY()
        FPVDroneJ.lieHere(item:getModData().fpvState or "", x, y, sq:getZ())
        lying = { id = id, x = sq:getX(), y = sq:getY(), z = sq:getZ(), state = item:getModData().fpvState }
        lastId, placedAt, seen = id, FPVDroneJ.parkedAt(), true
        FPVDroneJ.resume()
        return
    end
    print("[FPVDrone] no drone: none in the bag and none within " .. REACH .. " squares")
    pcall(function() p:setHaloNote(getText("UI_FPV_NoDrone"), 255, 200, 120, 300) end)
end

--- A world has been loaded. What Java remembers is another one's.
function FPVDrone.wake()
    local p = getPlayer()
    if not p then return end
    FPVDroneJ.forget()
    air, lying, placedAt, seen, wasOut, stale = nil, nil, nil, false, false, nil
    local md = p:getModData()
    if md.fpvAir then
        -- The game was left in the middle of a flight, and the item was in nobody's container.
        local item = instanceItem(TYPE)
        for k, v in pairs(md.fpvAir) do item:getModData()[k] = v end
        p:getInventory():AddItem(item)
        print("[FPVDrone] the drone that was in the air is in the bag: " .. idOf(item))
        md.fpvAir = nil
    end
    stale = md.fpvStale
    if md.fpvLies and md.fpvLies.state then
        FPVDroneJ.lieAt(md.fpvLies.state)
        local at = FPVDroneJ.parkedAt() or ""
        local x, y, z = string.match(at, "^([%d%.%-]+),([%d%.%-]+),([%d%.%-]+)")
        if x then
            lying = { id = md.fpvLies.id, state = md.fpvLies.state, x = math.floor(tonumber(x)),
                      y = math.floor(tonumber(y)), z = math.floor(tonumber(z)) }
            lastId = lying.id
            print("[FPVDrone] the drone lies where it was left: " .. at)
        end
    end
end

--- The bench: every drone lying near the pilot, whoever put it there.
function FPVDrone.sweep(radius)
    local p = getPlayer()
    local px, py, pz = math.floor(p:getX()), math.floor(p:getY()), math.floor(p:getZ())
    local n = 0
    for dx = -radius, radius do
        for dy = -radius, radius do
            local sq = getCell():getGridSquare(px + dx, py + dy, pz)
            for _, o in ipairs(dronesOn(sq)) do
                if pcall(function() sq:removeWorldObject(o) end) then n = n + 1 end
            end
        end
    end
    return n
end

Events.OnGameStart.Add(function()
    if FPVDroneJ then pcall(FPVDrone.wake) end
end)
