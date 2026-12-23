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

--[[ FPV Drone: a charge taped to the drone, and taken off again (DVD 27.11.2026).

     Right click on a charge: "attach to <the 5" drone>". Right click on the drone: "attach a
     charge", and which one. It takes tape - a roll goes four times, a heavy charge takes two of
     them, a light one one - and a little while with the drone in the hands. The Delivery 7"
     needs no tape: it holds its load in its jaws.

     The drone stays the same item; what is on it is its modData.fpvCharge, a Payload.KINDS
     number, which VFPV_Thing hands to Java before it goes up and writes back when it comes down.
]]

require "TimedActions/ISBaseTimedAction"
require "VFPV_Hook"                  -- shared/ is read A to Z: the hook may not be there yet

-- Here in shared/: on a server the server does it (docs/multiplayer.md, stage 2).

VFPVTape = VFPVTape or {}

--- The game's items that can go on a drone, by Payload.KINDS number. The siren is a craft of its own.
VFPVTape.KINDS = { "Base.PipeBomb", "Base.Aerosolbomb", "Base.FlameTrap", "Base.Molotov", "Base.Firecracker",
                  "Base.SmokeBomb", "Base.NoiseTrap", "Base.AlarmClock2" }
local KIND_OF = {}
for k, t in ipairs(VFPVTape.KINDS) do KIND_OF[t] = k end

--- What it sticks with. Four goes in a roll (UseDelta 0.25).
VFPVTape.TAPES = { "Base.DuctTape", "Base.FiberglassTape" }

--- The drones that take a charge, and how: taped under a 5", held in the jaws of a Delivery.
VFPVTape.DRONES = { ["Base.VFPVBleatley"] = "tape", ["Base.VFPVDelivery7"] = "jaws" }

--- Tape for a charge: two goes for the heavy ones, one for a firecracker.
function VFPVTape.tapeFor(kind)
    return kind == 5 and 1 or 2
end

local function each(list, f)
    for i = 0, (list and list:size() or 0) - 1 do f(list:get(i)) end
end

--- How many goes of tape the character has on them.
function VFPVTape.tapeHas(p)
    local n = 0
    for _, t in ipairs(VFPVTape.TAPES) do
        each(p:getInventory():getAllTypeRecurse(t), function(it) n = n + math.max(0, it:getCurrentUses()) end)
    end
    return n
end

local function useTape(p, goes)
    for _, t in ipairs(VFPVTape.TAPES) do
        each(p:getInventory():getAllTypeRecurse(t), function(it)
            while goes > 0 and it:getCurrentUses() > 0 do
                if it.UseAndSync then it:UseAndSync() else it:Use() end
                goes = goes - 1
            end
        end)
    end
end

local function chargeOn(drone) return drone:getModData().fpvCharge or 0 end

--- What is in the character's things that could go on a drone: one of each kind.
function VFPVTape.chargesOn(p)
    local out = {}
    for k, t in ipairs(VFPVTape.KINDS) do
        local it = p:getInventory():getFirstTypeRecurse(t)
        if it then out[#out + 1] = { kind = k, item = it } end
    end
    return out
end

-- ---------------------------------------------------------------- the action

ISVFPVTape = ISBaseTimedAction:derive("ISVFPVTape")

--- charge nil: taking it off.
function ISVFPVTape:new(p, drone, charge, kind)
    local o = ISBaseTimedAction.new(self, p)
    o.drone, o.charge, o.kind = drone, charge, kind
    o.how = VFPVTape.DRONES[drone:getFullType()]
    o.goes = (charge and o.how == "tape") and VFPVTape.tapeFor(kind) or 0
    o.maxTime = charge and (o.how == "tape" and 300 or 120) or 150
    return o
end

function ISVFPVTape:isValid()
    if VFPVDroneJ.flying() then return false end
    if self.charge and not self.charge:getContainer() then return false end
    return VFPVTape.tapeHas(self.character) >= self.goes
end

function ISVFPVTape:waitToStart() return false end

function ISVFPVTape:start()
    pcall(function() self:setActionAnim(CharacterActionAnims.Craft) end)
    if self.goes > 0 then pcall(function() self.sound = self.character:playSound("FixWithTape") end) end
end

function ISVFPVTape:stop()
    pcall(function() if self.sound then self.character:stopOrTriggerSound(self.sound) end end)
    ISBaseTimedAction.stop(self)
end

function ISVFPVTape:perform()
    pcall(function() if self.sound then self.character:stopOrTriggerSound(self.sound) end end)
    if isClient() then
        VFPVDrone.ask("tape", self.drone, { charge = self.charge and self.charge:getID(), kind = self.kind })
    else
        VFPVTape.done(self.character, self.drone, self.charge, self.kind, self.goes)
    end
    ISBaseTimedAction.perform(self)
end

--- The work itself, apart from the waiting, so it can be checked without a game.
--- What is on it now. The name and the model are the player's side's (VFPV_Thing); the server
--- only writes it down, and each player's side names and dresses it when told.
local function charged(drone, kind)
    drone:getModData().fpvCharge = kind
    if VFPVDrone and VFPVDrone.charged then VFPVDrone.charged(drone, kind) end
end

function VFPVTape.done(p, drone, charge, kind, goes)
    if charge then
        local from = charge:getContainer()
        if from then
            sendRemoveItemFromContainer(from, charge)
            from:DoRemoveItem(charge)
        end
        useTape(p, goes)
        charged(drone, kind)
    else
        local had = chargeOn(drone)
        if had > 0 and VFPVTape.KINDS[had] then
            local inv = p:getInventory()
            local back = inv:AddItem(VFPVTape.KINDS[had])
            if back then sendAddItemToContainer(inv, back) end
        end
        charged(drone, 0)
    end
end

-- ---------------------------------------------------------------- the menus

local function queue(p, drone, charge, kind)
    local wi = drone.getWorldItem and drone:getWorldItem()
    local sq = wi and wi:getSquare()
    if sq and luautils and luautils.walkAdj then
        if not luautils.walkAdj(p, sq, true) then return end
    end
    ISTimedActionQueue.add(ISVFPVTape:new(p, drone, charge, kind))
end

local function cannot(option, text)
    option.notAvailable = true
    local tip = ISWorldObjectContextMenu.addToolTip()
    tip.description = text
    option.toolTip = tip
end

--- One line to put this charge on this drone, or why not.
local function attachOption(menu, p, drone, charge, kind, label)
    local how = VFPVTape.DRONES[drone:getFullType()]
    local opt = menu:addOption(label, p, queue, drone, charge, kind)
    if chargeOn(drone) > 0 then
        cannot(opt, getText("UI_VFPV_TapeAlready"))
    elseif how == "tape" and VFPVTape.tapeHas(p) < VFPVTape.tapeFor(kind) then
        cannot(opt, getText("UI_VFPV_TapeNeed", VFPVTape.tapeFor(kind)))
    end
    return opt
end

--- The drones it could go on: in the character's things, and on the floor where they stand.
function VFPVTape.dronesNear(p)
    local out = {}
    for t in pairs(VFPVTape.DRONES) do
        each(p:getInventory():getAllTypeRecurse(t), function(it) out[#out + 1] = it end)
    end
    local here = p:getCurrentSquare()
    for dx = -1, 1 do
        for dy = -1, 1 do
            local sq = here and getCell():getGridSquare(here:getX() + dx, here:getY() + dy, here:getZ())
            each(sq and sq:getWorldObjects(), function(o)
                local it = o.getItem and o:getItem()
                if it and VFPVTape.DRONES[it:getFullType()] then out[#out + 1] = it end
            end)
        end
    end
    return out
end

local function verb(drone)
    return getText(VFPVTape.DRONES[drone:getFullType()] == "jaws" and "UI_VFPV_PutInJaws" or "UI_VFPV_TapeTo",
                   drone:getDisplayName())
end

--- On the drone: what can go on it, or what to take off.
function VFPVTape.droneMenu(p, context, drone)
    local had = chargeOn(drone)
    if had > 0 then
        context:addOption(getText("UI_VFPV_Untape", getItemNameFromFullType(VFPVTape.KINDS[had] or "")), p, queue, drone, nil, 0)
        return
    end
    local charges = VFPVTape.chargesOn(p)
    local parent = context:addOption(getText("UI_VFPV_TapeCharge"), nil, nil)
    if #charges == 0 then
        cannot(parent, getText("UI_VFPV_TapeNoCharge"))
        return
    end
    local sub = ISContextMenu:getNew(context)
    context:addSubMenu(parent, sub)
    for _, c in ipairs(charges) do attachOption(sub, p, drone, c.item, c.kind, c.item:getDisplayName()) end
end

--- On a charge: which drone to put it on.
function VFPVTape.chargeMenu(p, context, charge, kind)
    for _, d in ipairs(VFPVTape.dronesNear(p)) do attachOption(context, p, d, charge, kind, verb(d)) end
end

function VFPVTape.inventoryMenu(playerNum, context, items)
    if VFPVDroneJ.flying() then return end
    local p = getPlayer()
    for _, v in ipairs(items or {}) do
        local item = type(v) == "table" and v.items and v.items[1] or v
        local t = item and item.getFullType and item:getFullType()
        if t and VFPVTape.DRONES[t] then VFPVTape.droneMenu(p, context, item) return end
        if t and KIND_OF[t] then VFPVTape.chargeMenu(p, context, item, KIND_OF[t]) return end
    end
end

function VFPVTape.worldMenu(playerNum, context, worldobjects, test)
    if test or not worldobjects or not worldobjects[1] or VFPVDroneJ.flying() then return end
    local sq = worldobjects[1].getSquare and worldobjects[1]:getSquare()
    local p = getPlayer()
    each(sq and sq:getWorldObjects(), function(o)
        local it = o.getItem and o:getItem()
        if it and VFPVTape.DRONES[it:getFullType()] then VFPVTape.droneMenu(p, context, it) end
    end)
end

if not isServer() then
    VFPVHook.on("OnFillInventoryObjectContextMenu", "VFPV_Tape.OnFillInventoryObjectContextMenu", function(...) pcall(VFPVTape.inventoryMenu, ...) end)
    VFPVHook.on("OnFillWorldObjectContextMenu", "VFPV_Tape.OnFillWorldObjectContextMenu", function(...) pcall(VFPVTape.worldMenu, ...) end)
end
