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
    The drone as a thing, and it is the same thing all along: in the bag, in the air, on a floor
    and in the next session. The item itself is moved and never made again, because everything
    that is the drone's own - its number, what is left of its pack, later its wear and whose
    Controller it answers to - is in the item's modData.

    Java owns where the drone is and whether it is up. This moves the item to match, once a tick.
--]]

VFPVDrone = VFPVDrone or {}

local TYPE = "Base.VFPVBleatley"        -- what the bench's own is made as
--- Every drone there is to fly, and the bench's build it flies as (DVD 27.11.2026: a Tablas put
--- down was not a drone at all - nothing could fly it, pick it for flying, or sweep it away).
local KINDS = { ["Base.VFPVBleatley"] = "UI_VFPV_BuildStock", ["Base.VFPVTablas"] = "UI_VFPV_BuildWhoop",
                ["Base.VFPVPillBody"] = "UI_VFPV_BuildWhoop", ["Base.VFPVDelivery7"] = "UI_VFPV_BuildHeavy" }
--- And which model the renderer draws it as in the air (fpv.Airframe, the blocks of airframe.mesh).
local FRAMES = { ["Base.VFPVBleatley"] = "bleatley", ["Base.VFPVTablas"] = "tablas",
                 ["Base.VFPVPillBody"] = "pillbody", ["Base.VFPVDelivery7"] = "delivery7" }
local function ours(item) return item and item.getFullType and KINDS[item:getFullType()] ~= nil end
--- Someone else's drone, on a server: the pilot it last flew for is not this one (VFPV_Thing_Server
--- writes it down). Not flown, nor connected to (DVD 07.12.2026: players must not get each other's
--- drones by accident), until re-flashed, which takes long (ISVFPVFlash, DVD 08.12.2026). It can
--- be picked up like any thing. In single player every drone is the player's.
local function othersOn(item)
    if not isClient() then return false end
    local who = item:getModData().fpvPilot
    return who ~= nil and who ~= getPlayer():getUsername()
end
local REACH = 8             -- squares: how far off a drone lying about can be connected to

local air                   -- the item that is up, which is in nobody's container
local lying                 -- { id, x, y, z } of the one Java says is lying somewhere
local placedAt              -- the parkedAt() that item was put down for
local seen = false          -- whether it has been seen lying: until it has, not seeing it says nothing
local wasOut = false
local notedAt = 0           -- when what lies connected was last written down
local lastId                -- the one flown last, which is the one flown next if it is there
local stale                 -- { id, x, y, z } to be taken away when that square is there again
--- On a server: the item as it was landed. The server puts its own copy down (VFPV_Thing_Server.lua),
--- which may wait for its square; this one is what is flown if it goes up before it arrives.
local ghost
local MODULE = "VFPVDrone"

--- Whose number it is. Not the game's item ID: that one changes whenever an item is made anew.
local function idOf(item)
    local md = item:getModData()
    if not md.fpvId then
        md.fpvId = getRandomUUID()
        -- On a server its copy has to know it by the same number (in the bag; on a floor the
        -- server finds it anyway, see VFPV_Thing_Server.lua).
        if isClient() then pcall(function() item:syncItemFields() end) end
    end
    return md.fpvId
end

local function store() return getPlayer():getModData() end

--- What of an item's own outlives a session or crosses the wire: everything but tables.
local function flat(md)
    local copy = {}
    for k, v in pairs(md) do
        if type(v) ~= "table" then copy[k] = v end
    end
    return copy
end

--- What it is besides its modData, for making it again when the item itself is out of reach.
local function whatIs(item)
    return { type = item:getFullType(), cond = item.getCondition and item:getCondition() or nil,
             name = item.isCustomName and item:isCustomName() and item:getName() or nil }
end

--- And made again: the same drone, not a new 5" with its number (23.12.2026: a Tablas in the air
--- when the game was closed was a Bleatley in the bag).
local function again(is, md)
    local item = instanceItem(is and is.type or TYPE)
    for k, v in pairs(md or {}) do item:getModData()[k] = v end
    if is and is.cond and item.setCondition then item:setCondition(is.cond) end
    if is and is.name and item.setName then item:setName(is.name) item:setCustomName(true) end
    return item
end

--- The drones lying on a square, however they came to be there.
local function dronesOn(sq)
    local found = {}
    local objs = sq and sq.getWorldObjects and sq:getWorldObjects()
    for i = 0, (objs and objs:size() or 0) - 1 do
        local o = objs:get(i)
        local item = o and o.getItem and o:getItem()
        if ours(item) then found[#found + 1] = o end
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
    if isClient() then
        -- Only the server takes a thing off a floor for everyone. Taken off here as well, the
        -- server's word to take it would take away whatever is at its place on the square next.
        local item = obj and obj:getItem() or (ghost and ghost:getModData().fpvId == at.id and ghost) or nil
        if sq and item then sendClientCommand(MODULE, "lift", { id = at.id, x = at.x, y = at.y, z = at.z }) end
        return item, sq
    end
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
        md.fpvAir, md.fpvAirIs = flat(air:getModData()), whatIs(air)
    else
        md.fpvAir, md.fpvAirIs = nil, nil
    end
    md.fpvLies = lying and { id = lying.id, state = lying.state, is = lying.is, md = lying.md } or nil
    md.fpvStale = stale
    md.fpvLast = lastId
end

--- Named for what hangs under it: 5" drone with a Molotov cocktail, and plain again without
--- (DVD 27.11.2026). The grammar is in UI.json, the game's own names would not decline in Russian.
function VFPVDrone.rename(item, kind)
    if not item or not item.setName then return end
    local short = string.gsub(item:getFullType(), "^Base%.", "")
    if kind and kind > 0 then
        item:setName(getText("UI_VFPV_Named", getText("UI_VFPV_Size_" .. short), getText("UI_VFPV_With" .. math.floor(kind))))
        item:setCustomName(true)
    else
        item:setName(getItemNameFromFullType(item:getFullType()))
        item:setCustomName(false)
    end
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
    local item = air or again(stale and stale.is, stale and stale.md)
    if not air and stale then
        item:getModData().fpvId = stale.id
        stale.landed = true             -- it is here now, and what is still there is to go
    end
    local id = idOf(item)
    local state = VFPVDroneJ.state()
    item:getModData().fpvState, item:getModData().fpvWetAt = state, getGameTime():getWorldAgeHours()
    -- What came back still taped on: gone if it was dropped or went off.
    item:getModData().fpvCharge = VFPVDroneJ.loadKind and VFPVDroneJ.loadKind() or 0
    VFPVDrone.rename(item, item:getModData().fpvCharge)
    VFPVDrone.dress(item)
    -- How full it came back, for the bag to show and for the pack when it comes off.
    if VFPVDroneJ.packSoc then item:getModData().fpvSoc = VFPVDroneJ.packSoc() end
    item:getModData().fpvPackDirty = nil
    -- What the flight wore off it (DVD 30.11.2026): minutes in the air and crashes.
    if VFPVCraft and VFPVDroneJ.wear then VFPVCraft.wear(item, getPlayer(), VFPVDroneJ.wear()) end
    if VFPVPack then VFPVPack.describe(item) end
    if isClient() then
        -- The server puts it down, for everyone; this one is kept to fly if it goes up before.
        sendClientCommand(MODULE, "land", {
            id = id, type = item:getFullType(), x = x, y = y, z = level,
            fx = x - math.floor(x), fy = y - math.floor(y), fz = n[8] or 0,
            rx = n[5] or 0, rz = n[6] or 0, ry = n[7] or 0,
            md = flat(item:getModData()), cond = item:getCondition(),
            name = item:isCustomName() and item:getName() or nil,
        })
        ghost = item
    else
        -- The item is asked for its world object, not AddWorldInventoryItem: that returns a ComboItem.
        sq:AddWorldInventoryItem(item, x - math.floor(x), y - math.floor(y), n[8] or 0)
        -- The way it lay: three turns Java worked out, see Drone.itemTurn. Left alone, the game
        -- lays every dropped thing down at a random angle.
        item:setWorldXRotation(n[5] or 0)
        item:setWorldZRotation(n[6] or 0)
        item:setWorldYRotation(n[7] or 0)
    end
    air = nil
    lying = { id = id, x = math.floor(x), y = math.floor(y), z = level, state = state,
              is = whatIs(item), md = flat(item:getModData()) }
    lastId, placedAt, seen = id, at, false
    remember()
    print("[FPVDrone] parked at " .. at .. " as " .. id)
    return true
end

--- Make the item match what the drone side says, once a tick.
function VFPVDrone.syncParked()
    local at = (VFPVDroneJ.parkedAt and VFPVDroneJ.parkedAt()) or ""
    local out = VFPVDroneJ.flying()
    if stale then
        local item, sq = lift(stale)
        if sq then
            stale = nil
            if out and item and not air then air = item end
            remember()
        end
    end
    if out and not wasOut then
        if VFPVDebug.bombing then
            -- The bench's is nobody's. The pilot's own stays lying where it is, a thing on a floor.
            lying, air = nil, nil
        elseif lying and not air then
            local item, sq = lift(lying)
            air = item
            -- Connected to far off, where there are no squares to take it up from yet.
            if not sq then stale = lying end
            lying = nil
        end
        VFPVDebug.bombing = false
        placedAt, seen = nil, false
        remember()
    elseif wasOut and not out and at == "" then
        if air then print("[FPVDrone] there is no drone any more: " .. idOf(air)) end
        if air and isClient() then sendClientCommand(MODULE, "lost", {}) end
        air = nil
        -- Sent up from an unloaded square and lost: what is still lying there goes when it loads.
        if stale then stale.landed = true end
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
    local obj = lyingOn(sq, lying.id)
    if obj then
        -- The server's copy, come over the wire: the model on an item is not sent with it.
        if not seen and isClient() then VFPVDrone.dress(obj:getItem()) end
        seen = true
        -- As it is now, once a second: repaired, painted or taped here, it is that when it is
        -- next sent up from where its square is not loaded.
        if getTimestampMs() - notedAt > 1000 then
            notedAt = getTimestampMs()
            lying.is, lying.md = whatIs(obj:getItem()), flat(obj:getItem():getModData())
            remember()
        end
    elseif seen then
        print("[FPVDrone] picked up: the drone is with somebody now")
        lying, placedAt, seen = nil, nil, false
        VFPVDroneJ.pickedUp()
        remember()
    end
end

--- The one picked from a menu to fly next, by its number; see VFPVDrone.flyThis.
VFPVDrone.want = nil

--- The drone the pilot has: the one in the hands, else the one connected to, else the one flown
--- last, else the first. In the hand is the one meant: that is what holding it is for (DVD 04.12.2026).
function VFPVDrone.mine(p)
    local first, last, hand, picked
    for kind in pairs(KINDS) do
        local list = p:getInventory():getAllTypeRecurse(kind)
        for i = 0, (list and list:size() or 0) - 1 do
            local item = list:get(i)
            local id = item:getModData().fpvId
            if ours(item) and not othersOn(item) then
                if VFPVDrone.want and id == VFPVDrone.want then picked = item end
                if p:isPrimaryHandItem(item) or p:isSecondaryHandItem(item) then hand = item end
                if lastId and id == lastId then last = item end
                if not first then first = item end
            end
        end
    end
    return hand or picked or last or first
end

--- What the drone flies as now. A 5" until a Tinywhoop goes up: the settings page and the bench's
--- five inch builds are left as they are, and only a change of kind puts a build on.
VFPVDrone.flownAs = "UI_VFPV_BuildStock"

--- The camera's tilt and lens, kept for each kind of drone (DVD 04.12.2026: set 35 on a 5" once
--- and every 5" after has it, a Tinywhoop its own, a Delivery 7" its own). In the player's mod
--- data as "tilt,fov", so a drone lost or taken apart takes none of it with it.
local function camNow()
    local t, f = string.match(VFPVDroneJ.camera() or "", "^([^,]+),([^,]+)")
    return tonumber(t), tonumber(f)
end

function VFPVDrone.keepCamera(p)
    if not (p and VFPVDrone.cameraKind) then return end
    local t, f = camNow()
    if not (t and f) then return end
    local md = p:getModData()
    md.fpvCamera = md.fpvCamera or {}
    md.fpvCamera[VFPVDrone.cameraKind] = string.format("%.1f,%.1f", t, f)
end

function VFPVDrone.restoreCamera(p, kind)
    VFPVDrone.cameraKind = kind
    local all = p and p:getModData().fpvCamera
    local wt, wf = string.match((all and all[kind]) or "", "^([^,]+),([^,]+)$")
    local t, f = camNow()
    if wt and t and f then VFPVDroneJ.tweakCamera(tonumber(wt) - t, tonumber(wf) - f) end
end

--- The build this drone is, put on before it goes up: a Tablas flies as a Tinywhoop.
local function become(item)
    pcall(function() VFPVDroneJ.airframe(FRAMES[item:getFullType()] or "bleatley") end)
    VFPVDrone.flyingType = string.gsub(item:getFullType(), "^Base%.", "")
    -- Its colours, from the Looks menu (VFPV_Looks.lua).
    local md = item:getModData()
    pcall(function() VFPVDroneJ.looks(md.fpvPropColor or "", md.fpvMotorColor or "", md.fpvBodyColor or "") end)
    local key = KINDS[item:getFullType()]
    pcall(VFPVDrone.restoreCamera, getPlayer(), key)
    if key == VFPVDrone.flownAs then return end
    VFPVDrone.flownAs = key
    for i, b in ipairs(VFPVDebug and VFPVDebug.builds or {}) do
        if b.key == key then VFPVDebug.build(i) return end
    end
end

--- What its item says is taped on, into Java. An item that has never said (from before the
--- charge was kept on the item) keeps what its state says.
local function hangFrom(item)
    local kind = item:getModData().fpvCharge
    if kind ~= nil and VFPVDroneJ.hang then VFPVDroneJ.hang(kind) end
    -- A pack put on since it last flew: its charge, not the old pack's (VFPV_Pack.lua).
    local md = item:getModData()
    if md.fpvPackDirty and VFPVDroneJ.packTo then
        VFPVDroneJ.packTo(md.fpvSoc or 1)
        md.fpvPackDirty = nil
    end
end

--- Without a pack it does not go up, and says why; nor broken (DVD 30.11.2026: repair it first).
local function noPack(p, item)
    if item.getCondition and item.getConditionMax and item:getCondition() <= 0 and item:getConditionMax() > 0 then
        pcall(function() p:setHaloNote(getText("UI_VFPV_Broken"), 255, 200, 120, 300) end)
        print("[FPVDrone] not going up: " .. idOf(item) .. " is broken")
        return true
    end
    if not item:getModData().fpvNoPack then return false end
    pcall(function() p:setHaloNote(getText("UI_VFPV_PackNone"), 255, 200, 120, 300) end)
    print("[FPVDrone] not going up: " .. idOf(item) .. " has no pack")
    return true
end

--- A pack put on or taken off the one lying connected: Java holds its state, so it is told now.
function VFPVDrone.packChanged(item)
    local md = item:getModData()
    if lying and lying.id == idOf(item) and not VFPVDroneJ.flying() and md.fpvPackDirty and VFPVDroneJ.packTo then
        VFPVDroneJ.packTo(md.fpvSoc or 1)
    end
end

--- A charge was taped on or taken off (VFPV_Tape.lua). If this is the one lying connected, the
--- switch can send it up without asking the item again, so Java is told now.
--- The models for what is on it: a 5" with a charge shows one on the floor and in the hand.
--- The models a drone shows for what is on it and what is not: without its pack the strap or
--- tape is empty (DVD 28.11.2026), with a charge taped on a 5" shows it. Model names in the
--- item scripts are these with Parked (floor) or Held (hand) after them.
local LOOKS = {
    ["Base.VFPVBleatley"] = { plain = "VFPVBleatley", charged = "VFPVBleatleyKamikaze", bare = "VFPVBleatleyBare" },
    ["Base.VFPVTablas"] = { plain = "VFPVTablas", bare = "VFPVTablasBare" },
    ["Base.VFPVPillBody"] = { plain = "VFPVPillBody", bare = "VFPVPillBodyBare" },
    ["Base.VFPVDelivery7"] = { plain = "VFPVDelivery7", charged = "VFPVDelivery7Charged", bare = "VFPVDelivery7Bare" },
}

function VFPVDrone.look(item)
    local l = item and LOOKS[item:getFullType()]
    if not l then return nil end
    local md = item:getModData()
    if md.fpvNoPack then return l.bare end
    if (md.fpvCharge or 0) > 0 and l.charged then return l.charged end
    return l.plain
end

--- The colours from the Looks menu as a model name's tail (tools/looks.py made the models):
--- "" for the factory look, else _p<propellers>_m<motors>; one left at factory is black or grey.
--- A Delivery in another lunchbox has _b<body> first (DVD 06.12.2026, tools/looks.py).
function VFPVDrone.colorTail(item)
    local md = item and item:getModData()
    if not md then return "" end
    local body = md.fpvBodyColor and ("_b" .. md.fpvBodyColor) or ""
    if not md.fpvPropColor and not md.fpvMotorColor then return body end
    return body .. "_p" .. (md.fpvPropColor or "black") .. "_m" .. (md.fpvMotorColor or "grey")
end

function VFPVDrone.dress(item)
    local look = VFPVDrone.look(item)
    if not look then return end
    local tail = VFPVDrone.colorTail(item)
    pcall(function()
        item:setWorldStaticModel(look .. "Parked" .. tail)
        item:setStaticModel(look .. "Held" .. tail)
    end)
    -- A model already in the hands or on the back is built once and kept: the game itself asks
    -- for it again after changing one (FishingManager does it for a bent rod). Without this a
    -- charge taped on showed only after the drone was put away and taken out (DVD 05.12.2026).
    pcall(function()
        local p = getPlayer()
        if not p then return end
        if p:getPrimaryHandItem() == item or p:getSecondaryHandItem() == item then p:resetEquippedHandsModels() end
        if item.getAttachedSlot and item:getAttachedSlot() ~= -1 then p:resetModelNextFrame() end
    end)
    -- One lying on the floor is drawn once into the square's picture and kept (B42's render
    -- chunks): the square is told it changed, as the game does for what it moves. Without this
    -- a colour or a charge put on a drone on the floor did not show (DVD 06.12.2026).
    pcall(function()
        local w = item.getWorldItem and item:getWorldItem()
        if w then w:invalidateRenderChunkLevel(FBORenderChunk.DIRTY_ITEM_MODIFY) end
    end)
end

--- On a server the model set on an item does not come with it (dress): another player's drone,
--- lying here or in their hands or on their back, came over plain until the next login. Once a
--- second the ones near are dressed here, each again only when how it looks has changed.
--- ponytail: around the player's feet and on one level; around the drone too if it matters. What
--- was dressed is forgotten once a minute, so the items gone are not held on to.
local dressedAs, dressedSince = {}, 0
local nextDress = 0
local DRESS_REACH = 12
local function dressOnce(item, who)
    if not ours(item) then return end
    local as = (VFPVDrone.look(item) or "") .. VFPVDrone.colorTail(item)
    if dressedAs[item] == as then return end
    dressedAs[item] = as
    VFPVDrone.dress(item)
    if who then pcall(function() who:resetEquippedHandsModels() who:resetModelNextFrame() end) end
end

function VFPVDrone.dressNear(now)
    if not isClient() or now < nextDress then return end
    nextDress = now + 1000
    if now - dressedSince > 60000 then dressedAs, dressedSince = {}, now end
    local p, cell = getPlayer(), getCell()
    if not (p and cell) then return end
    local px, py, pz = math.floor(p:getX()), math.floor(p:getY()), math.floor(p:getZ())
    for dx = -DRESS_REACH, DRESS_REACH do
        for dy = -DRESS_REACH, DRESS_REACH do
            for _, o in ipairs(dronesOn(cell:getGridSquare(px + dx, py + dy, pz))) do dressOnce(o:getItem()) end
        end
    end
    local list = getOnlinePlayers and getOnlinePlayers()
    for i = 0, (list and list:size() or 0) - 1 do
        local o = list:get(i)
        if o ~= p then
            pcall(function()
                dressOnce(o:getPrimaryHandItem(), o)
                dressOnce(o:getSecondaryHandItem(), o)
                local att = o:getAttachedItems()
                for j = 0, att:size() - 1 do dressOnce(att:get(j):getItem(), o) end
            end)
        end
    end
end

function VFPVDrone.charged(item, kind)
    item:getModData().fpvCharge = kind
    VFPVDrone.rename(item, kind)
    VFPVDrone.dress(item)
    if VFPVPack then VFPVPack.describe(item) end
    if lying and lying.id == idOf(item) and not VFPVDroneJ.flying() and VFPVDroneJ.hang then VFPVDroneJ.hang(kind) end
end

--- Out of the bag, the hands or off the backpack, for good.
local function takeOut(p, item)
    pcall(function()
        if item:getAttachedSlot() ~= -1 then getPlayerHotbar(p:getPlayerNum()):removeItem(item, false) end
    end)
    pcall(function() p:removeFromHands(item) end)
    local from = item:getContainer()
    if not from then return end
    -- The server takes it out of its copy of the bag and keeps it as in the air.
    if isClient() then sendClientCommand(MODULE, "up", { id = idOf(item), iid = item:getID() }) end
    from:DoRemoveItem(item)
end

--- The nearest drone lying about, and where.
local function nearest(p)
    local px, py, pz = math.floor(p:getX()), math.floor(p:getY()), math.floor(p:getZ())
    local best, bestSq, bestD
    for dx = -REACH, REACH do
        for dy = -REACH, REACH do
            local d = dx * dx + dy * dy
            local sq = getCell():getGridSquare(px + dx, py + dy, pz)
            for _, obj in ipairs(dronesOn(sq)) do
                if not othersOn(obj:getItem()) then
                    -- The one picked from the menu wins at any distance within reach.
                    local picked = VFPVDrone.want and obj:getItem():getModData().fpvId == VFPVDrone.want
                    if picked then return obj, sq end
                    if not bestD or d < bestD then best, bestSq, bestD = obj, sq, d end
                end
            end
        end
    end
    return best, bestSq
end

--- Connected to the one lying here: Java holds it as lying there, and nothing goes up yet.
local function attach(obj, sq)
    local item = obj:getItem()
    local id = idOf(item)
    VFPVDroneJ.lieHere(VFPVPack.stateOf(item), obj:getWorldPosX(), obj:getWorldPosY(), sq:getZ())
    lying = { id = id, x = sq:getX(), y = sq:getY(), z = sq:getZ(), state = item:getModData().fpvState,
              is = whatIs(item), md = flat(item:getModData()) }
    lastId, placedAt, seen = id, VFPVDroneJ.parkedAt(), true
    remember()
end

--- Up: the one that lies connected to, the one in the bag, the one lying about. With none of them
--- there is nothing to fly, and it is said.
--- Where FPV_Place5 sets a 5" down: ahead of the feet and a little to the side of the hand
--- (the modeller's numbers, launch.json).
local PLACE_AHEAD, PLACE_SIDE = 0.30, 0.10

--- How the drone that goes up next leaves the pilot, for the animation to play first: from the
--- hands or the bag it is crouched down with and put on the floor, a Tinywhoop as a 5" (DVD
--- 08.12.2026: it went up off the palm, "make it the same as the others"). Nil when it is lying
--- somewhere already.
function VFPVDrone.nextLaunch(p)
    if ((VFPVDroneJ.parkedAt and VFPVDroneJ.parkedAt()) or "") ~= "" then return nil end
    local item = VFPVDrone.mine(p)
    if not item then return nil end
    local obj = nearest(p)
    if obj and VFPVDrone.want and obj:getItem():getModData().fpvId == VFPVDrone.want then return nil end
    local left = p:isSecondaryHandItem(item) and not p:isPrimaryHandItem(item)
    local side = left and "L" or "R"
    return { kind = "place5", side = side, item = item }
end

function VFPVDrone.sendUp(p, yaw, how)
    if ((VFPVDroneJ.parkedAt and VFPVDroneJ.parkedAt()) or "") ~= "" then
        -- The one lying connected goes up as what it is: its build, its model, its sound. It
        -- used to keep whatever was flown before - a Tablas came back as a 5" (DVD 28.11.2026).
        local obj = lying and lyingOn(getCell():getGridSquare(lying.x, lying.y, lying.z), lying.id)
        -- Far off its square is not loaded: what was written down of it says what it is.
        local item = obj and obj:getItem() or lying and lying.is and again(lying.is, lying.md)
        if item and noPack(p, item) then return end
        if item then
            -- Another build is another pack to Java, a full one: what this one has left is put back.
            local left = VFPVDroneJ.state()
            become(item)
            VFPVDroneJ.lieAt(left)
            hangFrom(item)
        end
        VFPVDroneJ.resume()
        return
    end
    local item = VFPVDrone.mine(p)
    local obj, sq = nearest(p)
    -- Picked on the floor, it goes before whatever is in the bag.
    local wantFloor = obj and VFPVDrone.want and obj:getItem():getModData().fpvId == VFPVDrone.want
    if item and not wantFloor then
        if noPack(p, item) then return end
        become(item)
        VFPVDroneJ.carry(VFPVPack.stateOf(item))
        hangFrom(item)
        if how and how.kind == "place5" and VFPVDroneJ.launchOn then
            -- Ahead along the facing, and to the side of the hand that put it down: right of the
            -- facing is (-sin, cos) on a map whose y runs south.
            local rad = math.rad(yaw or 0)
            local side = how.side == "L" and -PLACE_SIDE or PLACE_SIDE
            VFPVDroneJ.launchOn(p:getX() + math.cos(rad) * PLACE_AHEAD - math.sin(rad) * side,
                               p:getY() + math.sin(rad) * PLACE_AHEAD + math.cos(rad) * side, p:getZ(), yaw)
        else
            VFPVDroneJ.launch(p:getX(), p:getY(), p:getZ(), yaw)
        end
        if not VFPVDroneJ.flying() then return end
        lastId, VFPVDrone.want = idOf(item), nil
        takeOut(p, item)
        air, lying = item, nil
        remember()
        print("[FPVDrone] out of the bag and into the air: " .. lastId)
        return
    end
    if obj then
        item = obj:getItem()
        if noPack(p, item) then return end
        become(item)
        VFPVDrone.want = nil
        attach(obj, sq)
        hangFrom(item)
        VFPVDroneJ.resume()
        return
    end
    print("[FPVDrone] no drone: none in the bag and none within " .. REACH .. " squares")
    local why = VFPVDrone.foreignNear(p) and "UI_VFPV_FlashFirst" or "UI_VFPV_NoDrone"
    pcall(function() p:setHaloNote(getText(why), 255, 200, 120, 300) end)
end

--- The drone in the hand goes, and the one connected to now stays lying where it is, let go of.
function VFPVDrone.flyThis(item)
    if not item or VFPVDroneJ.flying() then return end
    VFPVDrone.want = idOf(item)
    -- Java may hold one connected that this side has no note of (lifted far off, a session
    -- ago): asked only about `lying`, that one stayed and went up instead (DVD 04.12.2026).
    local parked = ((VFPVDroneJ.parkedAt and VFPVDroneJ.parkedAt()) or "") ~= ""
    if (lying and lying.id ~= VFPVDrone.want) or (parked and not lying) then
        VFPVDroneJ.forget()
        lying, placedAt, seen = nil, nil, false
        remember()
    end
    VFPVDrone.goOut()
end

--- The drone in a hand, if there is one: that is the one meant when the drone is sent up.
function VFPVDrone.inHand(p)
    local a, b = p:getPrimaryHandItem(), p:getSecondaryHandItem()
    if ours(a) then return a end
    if ours(b) then return b end
    return nil
end

--- How long the pilot fiddles with the transmitter to connect or let go (DVD 04.12.2026: 3 s).
VFPVDrone.PAIR_TIME = 180

--- From the transmitter's menu: let go of the drone it is connected to, lying wherever it is
--- (DVD 04.12.2026: one stuck far off, and a new one meant to go up). It stays there as a thing.
function VFPVDrone.letGo()
    if VFPVDroneJ.flying() then return end
    VFPVDroneJ.forget()
    lying, placedAt, seen, lastId, VFPVDrone.want = nil, nil, false, nil, nil
    remember()
end

--- From a drone's menu: pair the transmitter with this one and fly nothing yet (DVD 04.12.2026).
--- X sends it up: one on a floor from where it lies, one in the bag out of it. A drone in the
--- hands still goes before it. obj and sq when it lies on a floor.
function VFPVDrone.connect(item, obj, sq)
    if not item or VFPVDroneJ.flying() then return end
    VFPVDrone.letGo()
    if obj and sq then
        attach(obj, sq)
    else
        lastId = idOf(item)
        VFPVDrone.want = lastId
        remember()
    end
    pcall(function() getPlayer():setHaloNote(getText("UI_VFPV_Connected", item:getDisplayName()), 160, 220, 255, 300) end)
end

--- The name of the drone the transmitter answers to and where it is, for its menu and its hover:
--- name, squares off (nil when it is in the bag). Nil when it answers to none.
function VFPVDrone.connectedTo(p)
    if lying then
        local sq = getCell():getGridSquare(lying.x, lying.y, lying.z)
        local obj = sq and lyingOn(sq, lying.id)
        local name = obj and obj:getItem():getDisplayName() or getText("UI_VFPV_TheDrone")
        return name, math.floor(math.sqrt((lying.x - p:getX()) ^ 2 + (lying.y - p:getY()) ^ 2) + 0.5)
    end
    if ((VFPVDroneJ.parkedAt and VFPVDroneJ.parkedAt()) or "") ~= "" then return getText("UI_VFPV_TheDrone"), nil end
    if VFPVDrone.want then
        local item = VFPVDrone.mine(p)
        if item and item:getModData().fpvId == VFPVDrone.want then return item:getDisplayName(), nil end
    end
    return nil
end

--- Whether there is a drone of somebody else's in the bag or lying near: then the pilot is told it
--- has to be re-flashed first, not that there is no drone.
function VFPVDrone.foreignNear(p)
    for kind in pairs(KINDS) do
        local list = p:getInventory():getAllTypeRecurse(kind)
        for i = 0, (list and list:size() or 0) - 1 do
            if othersOn(list:get(i)) then return true end
        end
    end
    local px, py, pz = math.floor(p:getX()), math.floor(p:getY()), math.floor(p:getZ())
    for dx = -REACH, REACH do
        for dy = -REACH, REACH do
            for _, o in ipairs(dronesOn(getCell():getGridSquare(px + dx, py + dy, pz))) do
                if othersOn(o:getItem()) then return true end
            end
        end
    end
    return false
end

--- Re-flashing somebody else's drone to one's own transmitter: ten times connecting (DVD 08.12.2026).
VFPVDrone.FLASH_TIME = VFPVDrone.PAIR_TIME * 10

--- Long fiddling with the drone's receiver; the server times it too and only then writes the pilot
--- down (VFPV_Thing_Server.lua, flash). Then it is connected to, as after ISVFPVPair.
---
--- At one on the floor the pilot goes to it and crouches over it, as the game does for anything
--- picked up off the floor (DVD 08.12.2026: "crouched, doing something there"); from the bag, standing.
local function crouchAt(a)
    if not a.sq then return end
    pcall(function() a.character:faceLocation(a.sq:getX(), a.sq:getY()) end)
    a:setActionAnim("Loot")
    a:setAnimVariable("LootPosition", "Low")
end

local function nextTo(p, sq, action)
    if sq and luautils and luautils.walkAdj and not luautils.walkAdj(p, sq, true) then return end
    ISTimedActionQueue.add(action)
end

ISVFPVFlash = ISBaseTimedAction:derive("ISVFPVFlash")
function ISVFPVFlash:new(p, item, obj, sq)
    local o = ISBaseTimedAction.new(self, p)
    o.item, o.obj, o.sq, o.maxTime = item, obj, sq, VFPVDrone.FLASH_TIME
    return o
end
function ISVFPVFlash:isValid() return not VFPVDroneJ.flying() end
function ISVFPVFlash:waitToStart() return false end
function ISVFPVFlash:start()
    crouchAt(self)
    VFPVDrone.ask("flash", self.item, { start = 1 })
end
function ISVFPVFlash:perform()
    VFPVDrone.ask("flash", self.item)
    VFPVDrone.connect(self.item, self.obj, self.sq)
    ISBaseTimedAction.perform(self)
end

--- A moment of fiddling with the transmitter, with the bar over the head, not at once.
ISVFPVPair = ISBaseTimedAction:derive("ISVFPVPair")
--- item nil: letting go.
function ISVFPVPair:new(p, item, obj, sq)
    local o = ISBaseTimedAction.new(self, p)
    o.item, o.obj, o.sq, o.maxTime = item, obj, sq, VFPVDrone.PAIR_TIME
    return o
end
function ISVFPVPair:isValid() return not VFPVDroneJ.flying() end
function ISVFPVPair:waitToStart() return false end
function ISVFPVPair:start() crouchAt(self) end
function ISVFPVPair:perform()
    if self.item then VFPVDrone.connect(self.item, self.obj, self.sq) else VFPVDrone.letGo() end
    ISBaseTimedAction.perform(self)
end

local function connectOption(context, item, obj, sq)
    if (lying and obj and lying.id == item:getModData().fpvId)
            or (not obj and VFPVDrone.want and VFPVDrone.want == item:getModData().fpvId) then return end
    if othersOn(item) then
        context:addOption(getText("UI_VFPV_Flash", item:getDisplayName(), item:getModData().fpvPilot), item,
                function(it) nextTo(getPlayer(), sq, ISVFPVFlash:new(getPlayer(), it, obj, sq)) end)
        return
    end
    context:addOption(getText("UI_VFPV_Connect", item:getDisplayName()), item,
            function(it) nextTo(getPlayer(), sq, ISVFPVPair:new(getPlayer(), it, obj, sq)) end)
end

--- Right click on a square with a drone on it, and on one in the inventory.
function VFPVDrone.worldMenu(playerNum, context, worldobjects, test)
    if test or not worldobjects or not worldobjects[1] or VFPVDroneJ.flying() then return end
    local sq = worldobjects[1].getSquare and worldobjects[1]:getSquare()
    for _, o in ipairs(dronesOn(sq)) do connectOption(context, o:getItem(), o, sq) end
end

local RADIOS = { ["Base.VFPVController"] = true, ["Base.VFPVControllerHeld"] = true }

function VFPVDrone.inventoryMenu(playerNum, context, items)
    if VFPVDroneJ.flying() then return end
    for _, v in ipairs(items or {}) do
        -- The game hands over either items or stacks of them.
        local item = type(v) == "table" and v.items and v.items[1] or v
        if ours(item) then connectOption(context, item) return end
        if item and item.getFullType and RADIOS[item:getFullType()] then
            -- Its own screen, the same one F10 opens (DVD 16.12.2026).
            context:addOption(getText("UI_VFPV_OpenScreen"), nil,
                    function() if not VFPVSetup.instance then VFPVSetup.toggle() end end)
            local name = VFPVDrone.connectedTo(getPlayer())
            if name then
                context:addOption(getText("UI_VFPV_LetGo", name), getPlayer(),
                        function(p) ISTimedActionQueue.add(ISVFPVPair:new(p)) end)
            end
            return
        end
    end
end

--- The transmitter says on its hover what it answers to, and how far off that is. Kept fresh by
--- the OSD's slow tick. No percent sign: the game runs a tooltip through getText again.
function VFPVDrone.radioTip(p)
    local name, far = VFPVDrone.connectedTo(p)
    local text = not name and getText("UI_VFPV_RadioNone")
            or far and getText("UI_VFPV_RadioTo", name, far) or getText("UI_VFPV_RadioCarried", name)
    -- What it is and how it is used first, from the item's own tooltip; this replaces it.
    text = (getTextOrNull("Tooltip_VFPVController") or "") .. " " .. text
    for kind in pairs(RADIOS) do
        local list = p:getInventory():getAllTypeRecurse(kind)
        for i = 0, (list and list:size() or 0) - 1 do
            local r = list:get(i)
            if r.setTooltip then r:setTooltip(text) end
        end
    end
end

--- On a server: ask it to do this to the drone, in the bag or on a floor (pack, tape, repair).
--- It does it to its own copy and says how the drone is now: VFPVDrone.told.
function VFPVDrone.ask(command, drone, args)
    args = args or {}
    local wi = drone.getWorldItem and drone:getWorldItem()
    local sq = wi and wi:getSquare()
    if sq then
        args.id, args.type, args.x, args.y, args.z = idOf(drone), drone:getFullType(), sq:getX(), sq:getY(), sq:getZ()
    else
        args.iid = drone:getID()
    end
    sendClientCommand(MODULE, command, args)
end

--- The server says how a drone is now: this side's copy is made the same, named for what hangs
--- under it, dressed, and Java told if it is the one lying connected.
function VFPVDrone.told(args)
    local item
    if type(args.iid) == "number" then
        item = getPlayer():getInventory():getItemWithIDRecursiv(args.iid)
    elseif type(args.id) == "string" then
        local sq = getCell():getGridSquare(args.x, args.y, args.z)
        local obj = sq and lyingOn(sq, args.id)
        item = obj and obj:getItem()
    end
    if not ours(item) or type(args.md) ~= "table" then return end
    local md = item:getModData()
    for k, v in pairs(md) do
        if type(v) ~= "table" and args.md[k] == nil then md[k] = nil end
    end
    for k, v in pairs(args.md) do md[k] = v end
    if type(args.cond) == "number" then item:setCondition(args.cond) end
    VFPVDrone.rename(item, md.fpvCharge)
    VFPVDrone.dress(item)
    if VFPVPack then VFPVPack.describe(item) end
    VFPVDrone.packChanged(item)
    if lying and lying.id == md.fpvId and not VFPVDroneJ.flying() and VFPVDroneJ.hang then VFPVDroneJ.hang(md.fpvCharge or 0) end
    -- Its name is this side's words: the server's copy is told it.
    if args.iid then pcall(function() item:syncItemFields() end) end
end

VFPVHook.on("OnServerCommand", "VFPV_Thing.OnServerCommand", function(module, command, args)
    if module == MODULE and command == "drone" and type(args) == "table" then pcall(VFPVDrone.told, args) end
end)

VFPVHook.on("OnFillWorldObjectContextMenu", "VFPV_Thing.OnFillWorldObjectContextMenu", function(...) pcall(VFPVDrone.worldMenu, ...) end)
VFPVHook.on("OnFillInventoryObjectContextMenu", "VFPV_Thing.OnFillInventoryObjectContextMenu", function(...) pcall(VFPVDrone.inventoryMenu, ...) end)

--- A world has been loaded. What Java remembers is another one's.
function VFPVDrone.wake()
    local p = getPlayer()
    if not p then return end
    VFPVDroneJ.forget()
    air, lying, placedAt, seen, wasOut, stale = nil, nil, nil, false, false, nil
    local md = p:getModData()
    ghost = nil
    if isClient() then
        -- The server has it as in the air, whatever this side kept: it gives it back, newest as kept here.
        sendClientCommand(MODULE, "back", { id = md.fpvAir and md.fpvAir.fpvId, md = md.fpvAir })
        md.fpvAir = nil
    elseif md.fpvAir then
        -- The game was left in the middle of a flight, and the item was in nobody's container.
        local item = again(md.fpvAirIs, md.fpvAir)
        VFPVDrone.dress(item)
        p:getInventory():AddItem(item)
        print("[FPVDrone] the drone that was in the air is in the bag: " .. idOf(item))
        md.fpvAir, md.fpvAirIs = nil, nil
    end
    -- Closed in mid-flight, before its square was ever loaded: it is still lying there, let it lie.
    stale = md.fpvStale
    if stale and not stale.landed and not md.fpvLies then stale = nil end
    lastId = md.fpvLast or lastId
    if md.fpvLies and md.fpvLies.state then
        VFPVDroneJ.lieAt(md.fpvLies.state)
        local at = VFPVDroneJ.parkedAt() or ""
        local x, y, z = string.match(at, "^([%d%.%-]+),([%d%.%-]+),([%d%.%-]+)")
        if x then
            lying = { id = md.fpvLies.id, state = md.fpvLies.state, is = md.fpvLies.is, md = md.fpvLies.md, x = math.floor(tonumber(x)),
                      y = math.floor(tonumber(y)), z = math.floor(tonumber(z)) }
            lastId = lying.id
            print("[FPVDrone] the drone lies where it was left: " .. at)
        end
    end
end

--- The bench: every drone lying near the pilot, whoever put it there.
function VFPVDrone.sweep(radius)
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

--- The pilot killed in the middle of a flight: the motors go off and it comes down where it was,
--- and lies there like any landed drone (on a server, the server's), for whoever comes for it.
--- It used to stay in the air with nobody flying it, and on a server was gone for good.
VFPVHook.on("OnPlayerDeath", "VFPV_Thing.OnPlayerDeath", function(p)
    if p == getPlayer() and VFPVDroneJ and VFPVDroneJ.flying() then VFPVDroneJ.land() end
end)

VFPVHook.on("OnGameStart", "VFPV_Thing.OnGameStart", function()
    if VFPVDroneJ then pcall(VFPVDrone.wake) end
    -- A model set on an item is not saved with it: the charged ones in the bag are dressed again.
    pcall(function()
        for kind in pairs(LOOKS) do
            local list = getPlayer():getInventory():getAllTypeRecurse(kind)
            for i = 0, list:size() - 1 do VFPVDrone.dress(list:get(i)) end
        end
    end)
end)
