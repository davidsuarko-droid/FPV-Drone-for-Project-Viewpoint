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

--[[ FPV Drone: the pack comes off the drone, is charged on its own and goes back on (DVD 28.11.2026).

     A drone item says how full its pack is (modData.fpvSoc, 0..1, written when it lands) or that
     it has none (fpvNoPack). A pack is a drainable item, like the game's own battery, and its
     charge is the game's own bar. Putting one on marks the drone fpvPackDirty, and VFPV_Thing
     hands the charge to Java before it next goes up.

     A Tinywhoop flies on the game's own battery (DVD 04.12.2026: nothing of its own to guess at).
     The 5" and Delivery packs are tagged car batteries, so the game's own car battery charger
     charges them; the Battery Charger mod's stations take them too.
]]

require "TimedActions/ISBaseTimedAction"
require "TimedActions/ISConnectCarBatteryToChargerAction"
require "VFPV_Hook"                  -- shared/ is read A to Z: the hook may not be there yet

-- Here in shared/ (docs/multiplayer.md, stage 2): on a server the server does it, and a recipe
-- that takes a drone apart is done there too. What only a player's screen needs stays off it.

VFPVPack = VFPVPack or {}

--- Which pack each drone takes.
VFPVPack.FOR = { ["Base.VFPVBleatley"] = "Base.VFPVPack5", ["Base.VFPVTablas"] = "Base.Battery",
                ["Base.VFPVPillBody"] = "Base.Battery", ["Base.VFPVDelivery7"] = "Base.VFPVPack7" }
--- Our own packs: the ones whose hover text is ours. A battery is the game's.
VFPVPack.PACKS = { ["Base.VFPVPack5"] = true, ["Base.VFPVPack7"] = true }

local function isDrone(item) return item and VFPVPack.FOR[item:getFullType()] ~= nil end
local function isPack(item) return item and VFPVPack.PACKS[item:getFullType()] == true end
local function pct(soc) return math.floor((soc or 1) * 100 + 0.5) end

--- A pack had a hundred steps of charge, and the car battery charger adds what the time since the
--- last frame gives, cut down to whole steps: a frame is never worth a step, so it charged only by
--- luck, on a long frame (DVD 08.12.2026: "they take a long time to charge"; IsoCarBatteryCharger.update). It has
--- the car battery's 100000 now (scripts/VFPVDrone_items.txt), and a save keeps steps, not the share:
--- one from before is scaled up once. ponytail: a new one found at 0.1% or less goes up to its
--- share times a thousand too - a pack that empty off the shelf is not worth a pass of its own.
local function rescaled(item)
    local md = item:getModData()
    -- Not before the game has read the new script: this file can be in before a restart.
    if md.fpvSteps or item:getMaxUses() < 100000 then return end
    md.fpvSteps = true
    local n = item:getCurrentUses()
    if n <= 100 then item:setCurrentUses(n * 1000) end
end

--- How full: a pack's charge, a drone's pack, or nil for a drone without one.
function VFPVPack.soc(item)
    if isPack(item) then pcall(rescaled, item) end
    if isDrone(item) then
        local md = item:getModData()
        if md.fpvNoPack then return nil end
        return md.fpvSoc or 1
    end
    local ok, v = pcall(function() return item:getCurrentUsesFloat() end)
    return ok and v or 1
end

function VFPVPack.setSoc(pack, soc)
    -- Its steps are now set as a share of the new count: not to be scaled up after.
    pcall(function() pack:getModData().fpvSteps = true end)
    pcall(function() pack:setUsedDelta(math.max(0, math.min(1, soc))) end)
    VFPVPack.describe(pack)
end

--- The hover text: what the item is, and how full, and what is taped on.
--- How wet it is, 0..1: as it landed (Drone.state's fourth number), and dry again in two hours.
function VFPVPack.wet(item)
    local md = item:getModData()
    local w = tonumber(string.match(md.fpvState or "", "^[^;]*;[^;]*;[^;]*;([^;]*)") or "") or 0
    if w > 0 and md.fpvWetAt then w = w - (getGameTime():getWorldAgeHours() - md.fpvWetAt) / 2 end
    return math.max(0, w)
end

--- The state it goes up with: what it landed with, as dry as it is by now.
function VFPVPack.stateOf(item)
    local state = item:getModData().fpvState or ""
    local a, b = string.match(state, "^([^;]*;[^;]*;[^;]*;)[^;]*(.*)$")
    return a and a .. string.format("%.3f", VFPVPack.wet(item)) .. b or state
end

function VFPVPack.describe(item)
    if isServer() or not item or not item.setTooltip then return end
    local base = getTextOrNull("Tooltip_" .. string.gsub(item:getFullType(), "^Base%.", "")) or ""
    local parts = { base }
    local soc = VFPVPack.soc(item)
    if isPack(item) then
        parts[#parts + 1] = getText("UI_VFPV_PackLeft", pct(soc))
    elseif isDrone(item) then
        parts[#parts + 1] = soc and getText("UI_VFPV_PackOn", pct(soc)) or getText("UI_VFPV_PackNone")
        local wet = VFPVPack.wet(item)
        if wet > 0.02 then parts[#parts + 1] = getText("UI_VFPV_WetNow", pct(wet)) end
        -- Whose it is, on a server (VFPV_Thing_Server.lua).
        local who = item:getModData().fpvPilot
        if who and isClient() then parts[#parts + 1] = getText("UI_VFPV_PilotIs", who) end
        local kind = item:getModData().fpvCharge or 0
        if kind > 0 and VFPVTape and VFPVTape.KINDS[kind] then
            parts[#parts + 1] = getText("UI_VFPV_ChargeOn", getItemNameFromFullType(VFPVTape.KINDS[kind]))
        end
    else
        return
    end
    item:setTooltip(table.concat(parts, " "))
end

-- ---------------------------------------------------------------- off and on

--- Off the drone: a pack item with what was left in it. On: the drone takes the pack's charge.
function VFPVPack.takeOff(p, drone)
    local soc = VFPVPack.soc(drone)
    if soc == nil then return nil end
    local inv = p:getInventory()
    local pack = inv:AddItem(VFPVPack.FOR[drone:getFullType()])
    if pack then
        VFPVPack.setSoc(pack, soc)
        sendAddItemToContainer(inv, pack)          -- on a server, to the player; else nothing
    end
    local md = drone:getModData()
    md.fpvNoPack, md.fpvSoc, md.fpvPackDirty = true, nil, nil
    VFPVPack.describe(drone)
    if VFPVDrone and VFPVDrone.dress then VFPVDrone.dress(drone) end
    if VFPVDrone and VFPVDrone.packChanged then VFPVDrone.packChanged(drone) end
    return pack
end

function VFPVPack.putOn(p, drone, pack)
    local soc = VFPVPack.soc(pack)
    local from = pack:getContainer()
    if from then
        sendRemoveItemFromContainer(from, pack)
        from:DoRemoveItem(pack)
    end
    local md = drone:getModData()
    md.fpvNoPack, md.fpvSoc, md.fpvPackDirty = nil, soc, true
    VFPVPack.describe(drone)
    if VFPVDrone and VFPVDrone.dress then VFPVDrone.dress(drone) end
    if VFPVDrone and VFPVDrone.packChanged then VFPVDrone.packChanged(drone) end
end

ISVFPVPack = ISBaseTimedAction:derive("ISVFPVPack")

--- pack nil: taking it off.
function ISVFPVPack:new(p, drone, pack)
    local o = ISBaseTimedAction.new(self, p)
    o.drone, o.pack, o.maxTime = drone, pack, 120
    return o
end
function ISVFPVPack:isValid()
    if VFPVDroneJ.flying() then return false end
    if self.pack then return self.pack:getContainer() ~= nil and VFPVPack.soc(self.drone) == nil end
    return VFPVPack.soc(self.drone) ~= nil
end
function ISVFPVPack:waitToStart() return false end
function ISVFPVPack:start() pcall(function() self:setActionAnim(CharacterActionAnims.Craft) end) end
function ISVFPVPack:perform()
    -- On a server the server does it, and says how the drone is now (VFPV_Thing_Server.lua).
    if isClient() then VFPVDrone.ask("pack", self.drone, { pack = self.pack and self.pack:getID() })
    elseif self.pack then VFPVPack.putOn(self.character, self.drone, self.pack)
    else VFPVPack.takeOff(self.character, self.drone) end
    ISBaseTimedAction.perform(self)
end

-- ---------------------------------------------------------------- charging

--- The Battery Charger mod (Fingolfin) charges what BC.isBattery says is a battery, as a drainable
--- item - which our packs are. Asked to, it takes them in and fills them in its own eight hours.
function VFPVPack.befriendBatteryCharger()
    if type(BC) ~= "table" or type(BC.isBattery) ~= "function" or BC.fpvPacks then return false end
    local theirs = BC.isBattery
    BC.isBattery = function(item) return theirs(item) or isPack(item) end
    BC.fpvPacks = true
    print("[FPVDrone] Battery Charger found: its stations charge FPV packs too")
    return true
end

--- Full in a game hour on the car battery charger, not its six (DVD 08.12.2026: "no fun waiting
--- 8 hours"), which is what a LiPo takes at 1C anyway. The charger keeps its rate in the save,
--- so it is set as a battery goes in: ours fast, anything else back to the game's own.
VFPVPack.FAST, VFPVPack.GAME_RATE = 1.0, 1 / 6

function VFPVPack.chargeRateFor(charger)
    local b = charger and charger:getBattery()
    charger:setChargeRate(isPack(b) and VFPVPack.FAST or VFPVPack.GAME_RATE)
end

-- Wrapped once: a file read again on the bench must not wrap the wrapper.
if ISConnectCarBatteryToChargerAction and not VFPVPack.connectWas then
    VFPVPack.connectWas = ISConnectCarBatteryToChargerAction.complete
    function ISConnectCarBatteryToChargerAction:complete()
        local r = VFPVPack.connectWas(self)
        pcall(VFPVPack.chargeRateFor, self.charger)
        return r
    end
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
    local list = p:getInventory():getAllTypeRecurse(VFPVPack.FOR[drone:getFullType()])
    for i = 0, (list and list:size() or 0) - 1 do out[#out + 1] = list:get(i) end
    table.sort(out, function(a, b) return VFPVPack.soc(a) > VFPVPack.soc(b) end)
    return out
end

function VFPVPack.droneMenu(p, context, drone)
    VFPVPack.describe(drone)
    if VFPVPack.soc(drone) ~= nil then
        context:addOption(getText("UI_VFPV_PackTakeOff", pct(VFPVPack.soc(drone))), p,
            function(pl) walkThen(pl, drone, ISVFPVPack:new(pl, drone, nil)) end)
        return
    end
    local packs = packsFor(p, drone)
    local parent = context:addOption(getText("UI_VFPV_PackPutOn"), nil, nil)
    if #packs == 0 then cannot(parent, getText("UI_VFPV_PackNoneToPut")) return end
    local sub = ISContextMenu:getNew(context)
    context:addSubMenu(parent, sub)
    for _, pk in ipairs(packs) do
        sub:addOption(pk:getDisplayName() .. " - " .. pct(VFPVPack.soc(pk)) .. "%", p,
            function(pl) walkThen(pl, drone, ISVFPVPack:new(pl, drone, pk)) end)
    end
end

function VFPVPack.packMenu(p, context, pack)
    VFPVPack.describe(pack)
end

function VFPVPack.inventoryMenu(playerNum, context, items)
    if VFPVDroneJ.flying() then return end
    local p = getPlayer()
    for _, v in ipairs(items or {}) do
        local item = type(v) == "table" and v.items and v.items[1] or v
        if isDrone(item) then VFPVPack.droneMenu(p, context, item) return end
        if isPack(item) then VFPVPack.packMenu(p, context, item) return end
    end
end

function VFPVPack.worldMenu(playerNum, context, worldobjects, test)
    if test or not worldobjects or not worldobjects[1] or VFPVDroneJ.flying() then return end
    local sq = worldobjects[1].getSquare and worldobjects[1]:getSquare()
    local objs = sq and sq:getWorldObjects()
    for i = 0, (objs and objs:size() or 0) - 1 do
        local o = objs:get(i)
        local it = o.getItem and o:getItem()
        if isDrone(it) then VFPVPack.droneMenu(getPlayer(), context, it) end
    end
end

--- Every drone and pack the pilot carries says how full it is, from the start.
function VFPVPack.describeAll(p)
    if not p then return end
    local items = p:getInventory():getItems()
    for i = 0, items:size() - 1 do
        local it = items:get(i)
        if isDrone(it) or isPack(it) then VFPVPack.describe(it) end
    end
end

if not isServer() then
    VFPVHook.on("OnFillInventoryObjectContextMenu", "VFPV_Pack.inventory", function(...) pcall(VFPVPack.inventoryMenu, ...) end)
    VFPVHook.on("OnFillWorldObjectContextMenu", "VFPV_Pack.world", function(...) pcall(VFPVPack.worldMenu, ...) end)
    VFPVHook.on("OnGameStart", "VFPV_Pack.OnGameStart", function()
        pcall(VFPVPack.describeAll, getPlayer())
        pcall(VFPVPack.befriendBatteryCharger)
    end)
    VFPVHook.on("EveryTenMinutes", "VFPV_Pack.EveryTenMinutes", function() pcall(VFPVPack.describeAll, getPlayer()) end)
end
