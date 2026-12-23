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

--[[ FPV Drone: what the crafts in VFPVDrone_recipes.txt do besides swapping items (DVD 28.11.2026).

     The game calls these by name when a recipe is done, with the recipe's data and the crafter.
     A drone put together has no pack yet; one taken apart hands its pack (with what was left in
     it) and the charge taped to it to the pilot, as "Снять аккумулятор" and "Отмотать" do.
]]

require "TimedActions/ISBaseTimedAction"
require "VFPV_Hook"                  -- shared/ is read A to Z: the hook may not be there yet

-- Here in shared/, as the packs and the tape are: on a server a recipe is done on the server
-- (ISHandcraftAction:complete), and it calls these by name there.
VFPVCraft = VFPVCraft or {}

function VFPVCraft.assembled(data, character)
    local made = data:getAllCreatedItems()
    for i = 0, made:size() - 1 do
        local drone = made:get(i)
        if VFPVPack.FOR[drone:getFullType()] then
            drone:getModData().fpvNoPack = true
            VFPVPack.describe(drone)
            if VFPVDrone and VFPVDrone.dress then VFPVDrone.dress(drone) end
        end
    end
end

function VFPVCraft.dismantled(data, character)
    local used = data:getAllConsumedItems()
    for i = 0, used:size() - 1 do
        local drone = used:get(i)
        if VFPVPack.FOR[drone:getFullType()] then
            VFPVPack.takeOff(character, drone)
            local md = drone:getModData()
            local charge = VFPVTape.KINDS[md.fpvCharge or 0]
            local inv = character:getInventory()
            local back = charge and inv:AddItem(charge)
            if back then sendAddItemToContainer(inv, back) end
            md.fpvCharge = 0
        end
    end
end

-- ---------------------------------------------------------------- wear and repair (DVD 30.11.2026)

--- What a flight wore off (Drone.takeWear, points of 100), off the drone's condition. Maintenance
--- makes it slower, as it does for a weapon: half at level 10. The fractions are kept for next time.
function VFPVCraft.wear(item, p, points)
    if not item or not points or points <= 0 then return end
    local level = 0
    pcall(function() level = p:getPerkLevel(Perks.Maintenance) end)
    local md = item:getModData()
    local total = (md.fpvWear or 0) + points * (1 - 0.05 * level)
    local whole = math.floor(total)
    md.fpvWear = total - whole
    if whole > 0 then item:setCondition(math.max(0, item:getCondition() - whole)) end
end

--- Points one piece of electronics scrap puts back: 10, and one more for each level of Electricity.
function VFPVCraft.repairPoints(p)
    local level = 0
    pcall(function() level = p:getPerkLevel(Perks.Electricity) end)
    return 10 + level
end

--- Out of a hundred, how often a go at it only makes it worse: the game's own mending slips too.
function VFPVCraft.slipChance(p)
    return math.max(0, 30 - 3 * (VFPVCraft.repairPoints(p) - 10))
end

local function notBroken(item) return not item:isBroken() end
local function screwdriver(p) return p:getInventory():getFirstTagEvalRecurse(ItemTag.SCREWDRIVER, notBroken) end
local function scrap(p) return p:getInventory():getFirstTypeRecurse("ElectronicsScrap") end

ISVFPVRepair = ISBaseTimedAction:derive("ISVFPVRepair")

function ISVFPVRepair:new(p, drone)
    local o = ISBaseTimedAction.new(self, p)
    o.drone, o.maxTime = drone, 150
    return o
end
function ISVFPVRepair:isValid()
    return not VFPVDroneJ.flying() and self.drone:getCondition() < self.drone:getConditionMax()
        and screwdriver(self.character) ~= nil and scrap(self.character) ~= nil
end
function ISVFPVRepair:waitToStart() return false end
function ISVFPVRepair:start() pcall(function() self:setActionAnim(CharacterActionAnims.Craft) end) end
--- One piece of scrap a go, as the game's generator repair; again while there is scrap and wear.
function ISVFPVRepair:perform()
    -- On a server the server mends it and says so (VFPV_Thing_Server.lua): one go a click there,
    -- as what is left to mend is known only when it has said.
    if isClient() then VFPVDrone.ask("repair", self.drone) else VFPVCraft.repairOnce(self.character, self.drone) end
    if not isClient() and self.drone:getCondition() < self.drone:getConditionMax() and scrap(self.character) then
        ISTimedActionQueue.addAfter(self, ISVFPVRepair:new(self.character, self.drone))
    end
    ISBaseTimedAction.perform(self)
end

function VFPVCraft.repairOnce(p, drone)
    local piece = scrap(p)
    if not piece or not screwdriver(p) then return false end
    local from = piece:getContainer()
    if from then
        sendRemoveItemFromContainer(from, piece)
        from:DoRemoveItem(piece)
    end
    if ZombRand(100) < VFPVCraft.slipChance(p) then
        drone:setCondition(math.max(0, drone:getCondition() - 5))
        pcall(function() p:setHaloNote(getText("UI_VFPV_RepairSlip"), 255, 160, 120, 300) end)
    else
        drone:setCondition(math.min(drone:getConditionMax(), drone:getCondition() + VFPVCraft.repairPoints(p)))
    end
    pcall(function() addXp(p, Perks.Electricity, 5) end)
    return true
end

function VFPVCraft.droneMenu(p, context, drone)
    if drone:getCondition() >= drone:getConditionMax() then return end
    local pct = math.floor(100 * drone:getCondition() / drone:getConditionMax())
    local o = context:addOption(getText("UI_VFPV_Repair", pct), p, function(who) ISTimedActionQueue.add(ISVFPVRepair:new(who, drone)) end)
    if not screwdriver(p) or not scrap(p) then
        o.notAvailable = true
        local tip = ISToolTip:new()
        tip.description = getText("UI_VFPV_RepairNeeds")
        o.toolTip = tip
    else
        local tip = ISToolTip:new()
        tip.description = getText("UI_VFPV_RepairOdds", VFPVCraft.repairPoints(p), VFPVCraft.slipChance(p))
        o.toolTip = tip
    end
end

function VFPVCraft.inventoryMenu(playerNum, context, items)
    if VFPVDroneJ.flying() then return end
    local p = getSpecificPlayer(playerNum)
    for _, v in ipairs(items or {}) do
        local item = type(v) == "table" and v.items and v.items[1] or v
        if item and item.getFullType and VFPVPack.FOR[item:getFullType()] then VFPVCraft.droneMenu(p, context, item) return end
    end
end

if not isServer() then
    VFPVHook.on("OnFillInventoryObjectContextMenu", "VFPV_Craft.inventory", function(...) pcall(VFPVCraft.inventoryMenu, ...) end)
end

-- ---------------------------------------------------------------- the bench: a kit for each drone

--- Everything one drone is made of, from the game's own things up, with the tools and the magazine
--- that teaches it (DVD 30.11.2026: to try the crafts without looking for it all). The level of
--- Electricity is the debug skills window's business.
VFPVCraft.KITS = {
    Tablas = { "Pills", "Wire", "DuctTape", "Pager", "ElectricWire", "ElectricWire", "PenLight", "ElectronicsScrap",
               "ElectronicsScrap", "Battery", "VFPVMagazine" },
    PillBody = { "PillsAntiDep", "Wire", "DuctTape", "CDplayer", "ElectricWire", "ElectricWire", "CameraDisposable",
                 "ElectronicsScrap", "ElectronicsScrap", "Battery", "VFPVMagazine" },
    Bleatley = { "Bleach", "MetalPipe", "MetalPipe", "DuctTape", "DuctTape", "HairDryer", "HairDryer", "HandTorch", "Camera",
                 "ElectronicsScrap", "ElectronicsScrap", "ElectronicsScrap", "ElectricWire", "ElectricWire",
                 "Battery", "Battery", "Battery", "Battery", "RubberBand", "VFPVMagazineAdvanced" },
    Delivery7 = { "MetalPipe", "MetalPipe", "MetalPipe", "Lunchbox", "DuctTape", "DuctTape", "HairDryer", "HairDryer",
                  "Speaker", "HandTorch", "Camera", "RadioTransmitter", "ElectricWire", "ElectricWire",
                  "ElectronicsScrap", "ElectronicsScrap", "ElectronicsScrap", "ElectronicsScrap",
                  "Battery", "Battery", "Battery", "Battery", "Battery", "Battery", "RubberBand", "VFPVMagazineSecret" },
}
VFPVCraft.TOOLS = { "Screwdriver", "Pliers" }

function VFPVCraft.giveKit(p, name)
    local inv = p:getInventory()
    for _, t in ipairs(VFPVCraft.KITS[name] or {}) do
        local it = inv:AddItem("Base." .. t)
        -- The 5" frame is cut from an EMPTY bottle (IsEmpty in the recipe): the kit's comes poured out.
        if t == "Bleach" and it and it.getFluidContainer and it:getFluidContainer() then it:getFluidContainer():Empty() end
    end
    for _, t in ipairs(VFPVCraft.TOOLS) do
        if not inv:containsTypeRecurse(t) then inv:AddItem("Base." .. t) end
    end
    return #(VFPVCraft.KITS[name] or {})
end
