-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
--
-- This program is free software: you can redistribute it and/or modify it under
-- the terms of the GNU General Public License as published by the Free Software
-- Foundation, either version 3 of the License, or (at your option) any later
-- version. See <https://www.gnu.org/licenses/> for the full text.
--
-- SPDX-License-Identifier: GPL-3.0-or-later

--[[ FPV Drone: what the crafts in FPVDrone_recipes.txt do besides swapping items (DVD 28.11.2026).

     The game calls these by name when a recipe is done, with the recipe's data and the crafter.
     A drone put together has no pack yet; one taken apart hands its pack (with what was left in
     it) and the charge taped to it to the pilot, as "Снять аккумулятор" and "Отмотать" do.
]]

require "TimedActions/ISBaseTimedAction"
require "FPV_Hook"                  -- shared/ is read A to Z: the hook may not be there yet

-- Here in shared/, as the packs and the tape are: on a server a recipe is done on the server
-- (ISHandcraftAction:complete), and it calls these by name there.
FPVCraft = FPVCraft or {}

function FPVCraft.assembled(data, character)
    local made = data:getAllCreatedItems()
    for i = 0, made:size() - 1 do
        local drone = made:get(i)
        if FPVPack.FOR[drone:getFullType()] then
            drone:getModData().fpvNoPack = true
            FPVPack.describe(drone)
            if FPVDrone and FPVDrone.dress then FPVDrone.dress(drone) end
        end
    end
end

function FPVCraft.dismantled(data, character)
    local used = data:getAllConsumedItems()
    for i = 0, used:size() - 1 do
        local drone = used:get(i)
        if FPVPack.FOR[drone:getFullType()] then
            FPVPack.takeOff(character, drone)
            local md = drone:getModData()
            local charge = FPVTape.KINDS[md.fpvCharge or 0]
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
function FPVCraft.wear(item, p, points)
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
function FPVCraft.repairPoints(p)
    local level = 0
    pcall(function() level = p:getPerkLevel(Perks.Electricity) end)
    return 10 + level
end

local function notBroken(item) return not item:isBroken() end
local function screwdriver(p) return p:getInventory():getFirstTagEvalRecurse(ItemTag.SCREWDRIVER, notBroken) end
local function scrap(p) return p:getInventory():getFirstTypeRecurse("ElectronicsScrap") end

ISFPVRepair = ISBaseTimedAction:derive("ISFPVRepair")

function ISFPVRepair:new(p, drone)
    local o = ISBaseTimedAction.new(self, p)
    o.drone, o.maxTime = drone, 150
    return o
end
function ISFPVRepair:isValid()
    return not FPVDroneJ.flying() and self.drone:getCondition() < self.drone:getConditionMax()
        and screwdriver(self.character) ~= nil and scrap(self.character) ~= nil
end
function ISFPVRepair:waitToStart() return false end
function ISFPVRepair:start() pcall(function() self:setActionAnim(CharacterActionAnims.Craft) end) end
--- One piece of scrap a go, as the game's generator repair; again while there is scrap and wear.
function ISFPVRepair:perform()
    -- On a server the server mends it and says so (FPV_Thing_Server.lua): one go a click there,
    -- as what is left to mend is known only when it has said.
    if isClient() then FPVDrone.ask("repair", self.drone) else FPVCraft.repairOnce(self.character, self.drone) end
    if not isClient() and self.drone:getCondition() < self.drone:getConditionMax() and scrap(self.character) then
        ISTimedActionQueue.addAfter(self, ISFPVRepair:new(self.character, self.drone))
    end
    ISBaseTimedAction.perform(self)
end

function FPVCraft.repairOnce(p, drone)
    local piece = scrap(p)
    if not piece or not screwdriver(p) then return false end
    local from = piece:getContainer()
    if from then
        sendRemoveItemFromContainer(from, piece)
        from:DoRemoveItem(piece)
    end
    drone:setCondition(math.min(drone:getConditionMax(), drone:getCondition() + FPVCraft.repairPoints(p)))
    pcall(function() addXp(p, Perks.Electricity, 5) end)
    return true
end

function FPVCraft.droneMenu(p, context, drone)
    if drone:getCondition() >= drone:getConditionMax() then return end
    local pct = math.floor(100 * drone:getCondition() / drone:getConditionMax())
    local o = context:addOption(getText("UI_FPV_Repair", pct), p, function(who) ISTimedActionQueue.add(ISFPVRepair:new(who, drone)) end)
    if not screwdriver(p) or not scrap(p) then
        o.notAvailable = true
        local tip = ISToolTip:new()
        tip.description = getText("UI_FPV_RepairNeeds")
        o.toolTip = tip
    end
end

function FPVCraft.inventoryMenu(playerNum, context, items)
    if FPVDroneJ.flying() then return end
    local p = getSpecificPlayer(playerNum)
    for _, v in ipairs(items or {}) do
        local item = type(v) == "table" and v.items and v.items[1] or v
        if item and item.getFullType and FPVPack.FOR[item:getFullType()] then FPVCraft.droneMenu(p, context, item) return end
    end
end

if not isServer() then
    FPVHook.on("OnFillInventoryObjectContextMenu", "FPV_Craft.inventory", function(...) pcall(FPVCraft.inventoryMenu, ...) end)
end

-- ---------------------------------------------------------------- the bench: a kit for each drone

--- Everything one drone is made of, from the game's own things up, with the tools and the magazine
--- that teaches it (DVD 30.11.2026: to try the crafts without looking for it all). The level of
--- Electricity is the debug skills window's business.
FPVCraft.KITS = {
    Tablas = { "Pills", "Wire", "DuctTape", "Pager", "ElectricWire", "ElectricWire", "PenLight", "ElectronicsScrap",
               "ElectronicsScrap", "Battery", "FPVMagazine" },
    PillBody = { "PillsAntiDep", "Wire", "DuctTape", "CDplayer", "ElectricWire", "ElectricWire", "CameraDisposable",
                 "ElectronicsScrap", "ElectronicsScrap", "Battery", "FPVMagazine" },
    Bleatley = { "Bleach", "MetalPipe", "MetalPipe", "DuctTape", "DuctTape", "HairDryer", "HairDryer", "HandTorch", "Camera",
                 "ElectronicsScrap", "ElectronicsScrap", "ElectronicsScrap", "ElectricWire", "ElectricWire",
                 "Battery", "Battery", "Battery", "Battery", "RubberBand", "FPVMagazineAdvanced" },
    Delivery7 = { "MetalPipe", "MetalPipe", "MetalPipe", "Lunchbox", "DuctTape", "DuctTape", "HairDryer", "HairDryer",
                  "Speaker", "HandTorch", "Camera", "RadioTransmitter", "ElectricWire", "ElectricWire",
                  "ElectronicsScrap", "ElectronicsScrap", "ElectronicsScrap", "ElectronicsScrap",
                  "Battery", "Battery", "Battery", "Battery", "Battery", "Battery", "RubberBand", "FPVMagazineSecret" },
}
FPVCraft.TOOLS = { "Screwdriver", "Pliers" }

function FPVCraft.giveKit(p, name)
    local inv = p:getInventory()
    for _, t in ipairs(FPVCraft.KITS[name] or {}) do
        local it = inv:AddItem("Base." .. t)
        -- The 5" frame is cut from an EMPTY bottle (IsEmpty in the recipe): the kit's comes poured out.
        if t == "Bleach" and it and it.getFluidContainer and it:getFluidContainer() then it:getFluidContainer():Empty() end
    end
    for _, t in ipairs(FPVCraft.TOOLS) do
        if not inv:containsTypeRecurse(t) then inv:AddItem("Base." .. t) end
    end
    return #(FPVCraft.KITS[name] or {})
end
