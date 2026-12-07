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

     A Tinywhoop flies on the game's own battery (DVD 04.12.2026: nothing of its own to guess at).
     The 5" and Delivery packs are tagged car batteries, so the game's own car battery charger
     charges them; the Battery Charger mod's stations take them too.
]]

require "TimedActions/ISBaseTimedAction"
require "FPV_Hook"                  -- shared/ is read A to Z: the hook may not be there yet

-- Here in shared/ (docs/multiplayer.md, stage 2): on a server the server does it, and a recipe
-- that takes a drone apart is done there too. What only a player's screen needs stays off it.

FPVPack = FPVPack or {}

--- Which pack each drone takes.
FPVPack.FOR = { ["Base.FPVBleatley"] = "Base.FPVPack5", ["Base.FPVTablas"] = "Base.Battery",
                ["Base.FPVPillBody"] = "Base.Battery", ["Base.FPVDelivery7"] = "Base.FPVPack7" }
--- Our own packs: the ones whose hover text is ours. A battery is the game's.
FPVPack.PACKS = { ["Base.FPVPack5"] = true, ["Base.FPVPack7"] = true }

local function isDrone(item) return item and FPVPack.FOR[item:getFullType()] ~= nil end
local function isPack(item) return item and FPVPack.PACKS[item:getFullType()] == true end
local function pct(soc) return math.floor((soc or 1) * 100 + 0.5) end

--- How full: a pack's charge, a drone's pack, or nil for a drone without one.
function FPVPack.soc(item)
    if isDrone(item) then
        local md = item:getModData()
        if md.fpvNoPack then return nil end
        return md.fpvSoc or 1
    end
    local ok, v = pcall(function() return item:getCurrentUsesFloat() end)
    return ok and v or 1
end

function FPVPack.setSoc(pack, soc)
    pcall(function() pack:setUsedDelta(math.max(0, math.min(1, soc))) end)
    FPVPack.describe(pack)
end

--- The hover text: what the item is, and how full, and what is taped on.
function FPVPack.describe(item)
    if isServer() or not item or not item.setTooltip then return end
    local base = getTextOrNull("Tooltip_" .. string.gsub(item:getFullType(), "^Base%.", "")) or ""
    local parts = { base }
    local soc = FPVPack.soc(item)
    if isPack(item) then
        parts[#parts + 1] = getText("UI_FPV_PackLeft", pct(soc))
    elseif isDrone(item) then
        parts[#parts + 1] = soc and getText("UI_FPV_PackOn", pct(soc)) or getText("UI_FPV_PackNone")
        -- Whose it is, on a server (FPV_Thing_Server.lua).
        local who = item:getModData().fpvPilot
        if who and isClient() then parts[#parts + 1] = getText("UI_FPV_PilotIs", who) end
        local kind = item:getModData().fpvCharge or 0
        if kind > 0 and FPVTape and FPVTape.KINDS[kind] then
            parts[#parts + 1] = getText("UI_FPV_ChargeOn", getItemNameFromFullType(FPVTape.KINDS[kind]))
        end
    else
        return
    end
    item:setTooltip(table.concat(parts, " "))
end

-- ---------------------------------------------------------------- off and on

--- Off the drone: a pack item with what was left in it. On: the drone takes the pack's charge.
function FPVPack.takeOff(p, drone)
    local soc = FPVPack.soc(drone)
    if soc == nil then return nil end
    local inv = p:getInventory()
    local pack = inv:AddItem(FPVPack.FOR[drone:getFullType()])
    if pack then
        FPVPack.setSoc(pack, soc)
        sendAddItemToContainer(inv, pack)          -- on a server, to the player; else nothing
    end
    local md = drone:getModData()
    md.fpvNoPack, md.fpvSoc, md.fpvPackDirty = true, nil, nil
    FPVPack.describe(drone)
    if FPVDrone and FPVDrone.dress then FPVDrone.dress(drone) end
    if FPVDrone and FPVDrone.packChanged then FPVDrone.packChanged(drone) end
    return pack
end

function FPVPack.putOn(p, drone, pack)
    local soc = FPVPack.soc(pack)
    local from = pack:getContainer()
    if from then
        sendRemoveItemFromContainer(from, pack)
        from:DoRemoveItem(pack)
    end
    local md = drone:getModData()
    md.fpvNoPack, md.fpvSoc, md.fpvPackDirty = nil, soc, true
    FPVPack.describe(drone)
    if FPVDrone and FPVDrone.dress then FPVDrone.dress(drone) end
    if FPVDrone and FPVDrone.packChanged then FPVDrone.packChanged(drone) end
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
    -- On a server the server does it, and says how the drone is now (FPV_Thing_Server.lua).
    if isClient() then FPVDrone.ask("pack", self.drone, { pack = self.pack and self.pack:getID() })
    elseif self.pack then FPVPack.putOn(self.character, self.drone, self.pack)
    else FPVPack.takeOff(self.character, self.drone) end
    ISBaseTimedAction.perform(self)
end

-- ---------------------------------------------------------------- charging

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

if not isServer() then
    FPVHook.on("OnFillInventoryObjectContextMenu", "FPV_Pack.inventory", function(...) pcall(FPVPack.inventoryMenu, ...) end)
    FPVHook.on("OnFillWorldObjectContextMenu", "FPV_Pack.world", function(...) pcall(FPVPack.worldMenu, ...) end)
    FPVHook.on("OnGameStart", "FPV_Pack.OnGameStart", function()
        pcall(FPVPack.describeAll, getPlayer())
        pcall(FPVPack.befriendBatteryCharger)
    end)
end
