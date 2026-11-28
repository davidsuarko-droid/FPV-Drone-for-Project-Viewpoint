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
     it has none (fpvNoPack). A pack is an item of its own with its fpvSoc. Putting one on marks
     the drone fpvPackDirty, and FPV_Thing hands the charge to Java before it next goes up.

     Charging wants electricity where the pilot stands: a generator, or the grid indoors - the
     same test the game makes for its car battery charger. And the hover text of a drone or a
     pack says how full it is, so the bag shows the state of everything in it.
]]

FPVPack = FPVPack or {}

--- Which pack each drone takes.
FPVPack.FOR = { ["Base.FPVBleatley"] = "Base.FPVPack5", ["Base.FPVTablas"] = "Base.FPVPackWhoop",
                ["Base.FPVPillBody"] = "Base.FPVPackWhoop", ["Base.FPVDelivery7"] = "Base.FPVPack7" }
FPVPack.PACKS = { ["Base.FPVPack5"] = true, ["Base.FPVPackWhoop"] = true, ["Base.FPVPack7"] = true }

--- Game ticks to charge a flat pack full; a part-charged one takes its share.
FPVPack.CHARGE_TICKS = 1800

local function isDrone(item) return item and FPVPack.FOR[item:getFullType()] ~= nil end
local function isPack(item) return item and FPVPack.PACKS[item:getFullType()] == true end
local function pct(soc) return math.floor((soc or 1) * 100 + 0.5) end

--- How full: a pack's charge, a drone's pack, or nil for a drone without one.
function FPVPack.soc(item)
    local md = item:getModData()
    if not isPack(item) and md.fpvNoPack then return nil end
    return md.fpvSoc or 1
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
    if pack then
        pack:getModData().fpvSoc = soc
        FPVPack.describe(pack)
    end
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

ISFPVCharge = ISBaseTimedAction:derive("ISFPVCharge")

function ISFPVCharge:new(p, pack)
    local o = ISBaseTimedAction.new(self, p)
    o.pack = pack
    o.from = FPVPack.soc(pack)
    o.maxTime = math.max(60, FPVPack.CHARGE_TICKS * (1 - o.from))
    o.stopOnWalk = true
    return o
end
function ISFPVCharge:isValid()
    return self.pack:getContainer() ~= nil and FPVPack.powered(self.character:getCurrentSquare())
end
function ISFPVCharge:waitToStart() return false end
function ISFPVCharge:start() pcall(function() self:setActionAnim("Loot") end) end

--- As far as it got: a charge cut short keeps what went in.
function ISFPVCharge:keep(share)
    self.pack:getModData().fpvSoc = math.min(1, self.from + (1 - self.from) * share)
    FPVPack.describe(self.pack)
end
function ISFPVCharge:stop()
    pcall(function() self:keep(self:getJobDelta()) end)
    ISBaseTimedAction.stop(self)
end
function ISFPVCharge:perform()
    self:keep(1)
    ISBaseTimedAction.perform(self)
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
    local opt = context:addOption(getText("UI_FPV_PackCharge"), p, function(pl) ISTimedActionQueue.add(ISFPVCharge:new(pl, pack)) end)
    if FPVPack.soc(pack) >= 1 then cannot(opt, getText("UI_FPV_PackFull"))
    elseif not FPVPack.powered(p:getCurrentSquare()) then cannot(opt, getText("UI_FPV_PackNoPower")) end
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
        local it = objs:get(i).getItem and objs:get(i):getItem()
        if isDrone(it) then FPVPack.droneMenu(getPlayer(), context, it) end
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
FPVHook.on("OnGameStart", "FPV_Pack.OnGameStart", function() pcall(FPVPack.describeAll, getPlayer()) end)
