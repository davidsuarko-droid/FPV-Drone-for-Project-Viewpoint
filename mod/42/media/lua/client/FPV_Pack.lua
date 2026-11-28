-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
--
-- This program is free software: you can redistribute it and/or modify it under
-- the terms of the GNU General Public License as published by the Free Software
-- Foundation, either version 3 of the License, or (at your option) any later
-- version. See <https://www.gnu.org/licenses/> for the full text.
--
-- SPDX-License-Identifier: GPL-3.0-or-later

--[[ FPV Drone: the pack comes off the drone, is charged on its own and goes back on (DVD 28.11.2026).

     A drone item says how full its pack is (modData.fpvSoc, 0..1, written when it lands) or that
     it has none (fpvNoPack). A pack is a drainable item, like the game's own battery, and its
     charge is the game's own bar. Putting one on marks the drone fpvPackDirty, and FPV_Thing
     hands the charge to Java before it next goes up.

     Charged in a charging station on the floor, switched on, where there is power: ours
     (Base.FPVCharger), or the Battery Charger mod's, which takes our packs as it takes the
     game's batteries (DVD 28.11.2026: a station, and compatible with the one in the mod list).
]]

FPVPack = FPVPack or {}

--- Which pack each drone takes.
FPVPack.FOR = { ["Base.FPVBleatley"] = "Base.FPVPack5", ["Base.FPVTablas"] = "Base.FPVPackWhoop",
                ["Base.FPVPillBody"] = "Base.FPVPackWhoop", ["Base.FPVDelivery7"] = "Base.FPVPack7" }
FPVPack.PACKS = { ["Base.FPVPack5"] = true, ["Base.FPVPackWhoop"] = true, ["Base.FPVPack7"] = true }

--- Game hours for a flat pack to fill in our station: a balance charger at about one C.
FPVPack.HOURS = { ["Base.FPVPackWhoop"] = 1, ["Base.FPVPack5"] = 2, ["Base.FPVPack7"] = 3 }
FPVPack.CHARGER = "Base.FPVCharger"
--- How far round the pilot stations are looked for, and how many hours away are made up.
FPVPack.RADIUS, FPVPack.CATCHUP = 30, 48

local function isDrone(item) return item and FPVPack.FOR[item:getFullType()] ~= nil end
local function isPack(item) return item and FPVPack.PACKS[item:getFullType()] == true end
local function pct(soc) return math.floor((soc or 1) * 100 + 0.5) end

--- How full: a pack's charge, a drone's pack, or nil for a drone without one.
function FPVPack.soc(item)
    if isPack(item) then
        local ok, v = pcall(function() return item:getCurrentUsesFloat() end)
        return ok and v or 1
    end
    local md = item:getModData()
    if md.fpvNoPack then return nil end
    return md.fpvSoc or 1
end

function FPVPack.setSoc(pack, soc)
    pcall(function() pack:setUsedDelta(math.max(0, math.min(1, soc))) end)
    FPVPack.describe(pack)
end

--- The hover text: what the item is, and how full, and what is taped on.
function FPVPack.describe(item)
    if not item or not item.setTooltip then return end
    local base = getTextOrNull("Tooltip_" .. string.gsub(item:getFullType(), "^Base%.", "")) or ""
    local parts = { base }
    local soc = FPVPack.soc(item)
    if isPack(item) then
        parts[#parts + 1] = getText("UI_FPV_PackLeft", pct(soc))
    elseif isDrone(item) then
        parts[#parts + 1] = soc and getText("UI_FPV_PackOn", pct(soc)) or getText("UI_FPV_PackNone")
        local kind = item:getModData().fpvCharge or 0
        if kind > 0 and FPVTape and FPVTape.KINDS[kind] then
            parts[#parts + 1] = getText("UI_FPV_ChargeOn", getItemNameFromFullType(FPVTape.KINDS[kind]))
        end
    else
        return
    end
    item:setTooltip(table.concat(parts, " "))
end

--- Power where this square is: a generator's, or the grid's inside a building.
function FPVPack.powered(sq)
    if not sq then return false end
    local ok, on = pcall(function() return sq:haveElectricity() or (sq:hasGridPower() and sq:getRoom() ~= nil) end)
    return ok and on == true
end

-- ---------------------------------------------------------------- off and on

--- Off the drone: a pack item with what was left in it. On: the drone takes the pack's charge.
function FPVPack.takeOff(p, drone)
    local soc = FPVPack.soc(drone)
    if soc == nil then return nil end
    local pack = p:getInventory():AddItem(FPVPack.FOR[drone:getFullType()])
    if pack then FPVPack.setSoc(pack, soc) end
    local md = drone:getModData()
    md.fpvNoPack, md.fpvSoc, md.fpvPackDirty = true, nil, nil
    FPVPack.describe(drone)
    if FPVDrone.dress then FPVDrone.dress(drone) end
    if FPVDrone.packChanged then FPVDrone.packChanged(drone) end
    return pack
end

function FPVPack.putOn(p, drone, pack)
    local soc = FPVPack.soc(pack)
    local from = pack:getContainer()
    if from then
        if isClient() then sendRemoveItemFromContainer(from, pack) end
        from:DoRemoveItem(pack)
    end
    local md = drone:getModData()
    md.fpvNoPack, md.fpvSoc, md.fpvPackDirty = nil, soc, true
    FPVPack.describe(drone)
    if FPVDrone.dress then FPVDrone.dress(drone) end
    if FPVDrone.packChanged then FPVDrone.packChanged(drone) end
end

ISFPVPack = ISBaseTimedAction:derive("ISFPVPack")

--- pack nil: taking it off.
function ISFPVPack:new(p, drone, pack)
    local o = ISBaseTimedAction.new(self, p)
    o.drone, o.pack, o.maxTime = drone, pack, 120
    return o
end
function ISFPVPack:isValid()
    if FPVDroneJ.flying() then return false end
    if self.pack then return self.pack:getContainer() ~= nil and FPVPack.soc(self.drone) == nil end
    return FPVPack.soc(self.drone) ~= nil
end
function ISFPVPack:waitToStart() return false end
function ISFPVPack:start() pcall(function() self:setActionAnim(CharacterActionAnims.Craft) end) end
function ISFPVPack:perform()
    if self.pack then FPVPack.putOn(self.character, self.drone, self.pack)
    else FPVPack.takeOff(self.character, self.drone) end
    ISBaseTimedAction.perform(self)
end

-- ---------------------------------------------------------------- charging

local function isCharger(item) return item and item:getFullType() == FPVPack.CHARGER end

--- What a station will take: our packs, and nothing else.
FPVPack.acceptCharger = function(container, item) return isPack(item) end

function FPVPack.isOn(item) return item:getModData().fpvOn == true end

function FPVPack.setOn(item, on)
    item:getModData().fpvOn = on and true or nil
    item:getModData().fpvLast = nil
end

--- One station on the floor: time since it was last looked at, the packs in it filled by that.
--- It switches itself off when everything in it is full, like the game's washing machine.
function FPVPack.chargeIn(wobj, now)
    local item = wobj:getItem()
    local md = item:getModData()
    if not FPVPack.isOn(item) then md.fpvLast = nil return end
    local last = md.fpvLast or now
    md.fpvLast = now
    if not FPVPack.powered(wobj:getSquare()) then return end
    local hours = math.min(FPVPack.CATCHUP, now - last)
    if hours <= 0 then return end
    local items = item:getInventory():getItems()
    local filling = false
    for i = 0, items:size() - 1 do
        local pk = items:get(i)
        if isPack(pk) then
            local v = math.min(1, FPVPack.soc(pk) + hours / (FPVPack.HOURS[pk:getFullType()] or 2))
            FPVPack.setSoc(pk, v)
            if v < 1 then filling = true end
        end
    end
    if not filling then FPVPack.setOn(item, false) end
end

--- Every station round the pilot, every ten minutes of game time.
function FPVPack.chargeTick()
    local p = getPlayer()
    if not p then return end
    local now = getGameTime():getWorldAgeHours()
    local cell = getCell()
    local px, py, pz = math.floor(p:getX()), math.floor(p:getY()), math.floor(p:getZ())
    for z = pz - 1, pz + 1 do
        for x = px - FPVPack.RADIUS, px + FPVPack.RADIUS do
            for y = py - FPVPack.RADIUS, py + FPVPack.RADIUS do
                local sq = cell:getGridSquare(x, y, z)
                local wobs = sq and sq:getWorldObjects()
                if wobs and wobs:size() > 0 then
                    for i = 0, wobs:size() - 1 do
                        local o = wobs:get(i)
                        if isCharger(o.getItem and o:getItem()) then FPVPack.chargeIn(o, now) end
                    end
                end
            end
        end
    end
end

--- The Battery Charger mod (Fingolfin) charges what BC.isBattery says is a battery, as a drainable
--- item - which our packs are. Asked to, it takes them in and fills them in its own eight hours.
function FPVPack.befriendBatteryCharger()
    if type(BC) ~= "table" or type(BC.isBattery) ~= "function" or BC.fpvPacks then return false end
    local theirs = BC.isBattery
    BC.isBattery = function(item) return theirs(item) or isPack(item) end
    BC.fpvPacks = true
    print("[FPVDrone] Battery Charger found: its stations charge FPV packs too")
    return true
end

-- ---------------------------------------------------------------- the menus

local function cannot(option, text)
    option.notAvailable = true
    local tip = ISWorldObjectContextMenu.addToolTip()
    tip.description = text
    option.toolTip = tip
end

local function walkThen(p, item, action)
    local wi = item.getWorldItem and item:getWorldItem()
    local sq = wi and wi:getSquare()
    if sq and luautils and luautils.walkAdj and not luautils.walkAdj(p, sq, true) then return end
    ISTimedActionQueue.add(action)
end

local function packsFor(p, drone)
    local out = {}
    local list = p:getInventory():getAllTypeRecurse(FPVPack.FOR[drone:getFullType()])
    for i = 0, (list and list:size() or 0) - 1 do out[#out + 1] = list:get(i) end
    table.sort(out, function(a, b) return FPVPack.soc(a) > FPVPack.soc(b) end)
    return out
end

function FPVPack.droneMenu(p, context, drone)
    FPVPack.describe(drone)
    if FPVPack.soc(drone) ~= nil then
        context:addOption(getText("UI_FPV_PackTakeOff", pct(FPVPack.soc(drone))), p,
            function(pl) walkThen(pl, drone, ISFPVPack:new(pl, drone, nil)) end)
        return
    end
    local packs = packsFor(p, drone)
    local parent = context:addOption(getText("UI_FPV_PackPutOn"), nil, nil)
    if #packs == 0 then cannot(parent, getText("UI_FPV_PackNoneToPut")) return end
    local sub = ISContextMenu:getNew(context)
    context:addSubMenu(parent, sub)
    for _, pk in ipairs(packs) do
        sub:addOption(pk:getDisplayName() .. " - " .. pct(FPVPack.soc(pk)) .. "%", p,
            function(pl) walkThen(pl, drone, ISFPVPack:new(pl, drone, pk)) end)
    end
end

function FPVPack.packMenu(p, context, pack)
    FPVPack.describe(pack)
end

--- On a station on the floor: switch it on or off, and say why it would not charge.
function FPVPack.chargerMenu(p, context, wobj)
    local item = wobj:getItem()
    local on = FPVPack.isOn(item)
    local opt = context:addOption(getText(on and "UI_FPV_ChargerOff" or "UI_FPV_ChargerOn"), item,
        function(it) FPVPack.setOn(it, not FPVPack.isOn(it)) end)
    if not on and not FPVPack.powered(wobj:getSquare()) then cannot(opt, getText("UI_FPV_PackNoPower")) end
end

function FPVPack.inventoryMenu(playerNum, context, items)
    if FPVDroneJ.flying() then return end
    local p = getPlayer()
    for _, v in ipairs(items or {}) do
        local item = type(v) == "table" and v.items and v.items[1] or v
        if isDrone(item) then FPVPack.droneMenu(p, context, item) return end
        if isPack(item) then FPVPack.packMenu(p, context, item) return end
    end
end

function FPVPack.worldMenu(playerNum, context, worldobjects, test)
    if test or not worldobjects or not worldobjects[1] or FPVDroneJ.flying() then return end
    local sq = worldobjects[1].getSquare and worldobjects[1]:getSquare()
    local objs = sq and sq:getWorldObjects()
    for i = 0, (objs and objs:size() or 0) - 1 do
        local o = objs:get(i)
        local it = o.getItem and o:getItem()
        if isDrone(it) then FPVPack.droneMenu(getPlayer(), context, it) end
        if isCharger(it) then FPVPack.chargerMenu(getPlayer(), context, o) end
    end
end

--- Every drone and pack the pilot carries says how full it is, from the start.
function FPVPack.describeAll(p)
    if not p then return end
    local items = p:getInventory():getItems()
    for i = 0, items:size() - 1 do
        local it = items:get(i)
        if isDrone(it) or isPack(it) then FPVPack.describe(it) end
    end
end

FPVHook.on("OnFillInventoryObjectContextMenu", "FPV_Pack.inventory", function(...) pcall(FPVPack.inventoryMenu, ...) end)
FPVHook.on("OnFillWorldObjectContextMenu", "FPV_Pack.world", function(...) pcall(FPVPack.worldMenu, ...) end)
FPVHook.on("OnGameStart", "FPV_Pack.OnGameStart", function()
    pcall(FPVPack.describeAll, getPlayer())
    pcall(FPVPack.befriendBatteryCharger)
end)
FPVHook.on("EveryTenMinutes", "FPV_Pack.EveryTenMinutes", function() pcall(FPVPack.chargeTick) end)
