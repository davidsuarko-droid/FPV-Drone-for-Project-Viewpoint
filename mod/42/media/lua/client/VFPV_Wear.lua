-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
-- SPDX-License-Identifier: GPL-3.0-or-later

--[[
    The pilot's side of it: goggles up and down, the transmitter on its strap and in the hands, the
    pilot's pose while the drone is up, and the drones on a backpack. All of it is for looking at.
    Nothing here decides whether a drone flies: without goggles and transmitter it flies the same.
--]]

require "Hotbar/ISHotbarAttachDefinition"
require "TimedActions/ISBaseTimedAction"
require "TimedActions/ISClothingExtraAction"
require "VFPV_Gear"

VFPVWear = VFPVWear or {}

-- ---------------------------------------------------------------- what is worn

--- The worn item of this type, or nil.
function VFPVWear.worn(p, full)
    local worn = p:getWornItems()
    for i = 0, worn:size() - 1 do
        local item = worn:get(i):getItem()
        if item and item:getFullType() == full then return item end
    end
    return nil
end

--- One worn thing for another, as the game does it when a hood goes up: same dirt, same wear.
function VFPVWear.swap(p, from, to)
    local item = VFPVWear.worn(p, from)
    if not item then return false end
    -- On a server the server swaps them (VFPV_Thing_Server.lua): one done here too would be two.
    if isClient() then
        sendClientCommand("VFPVDrone", "swap", { from = from, to = to })
        return true
    end
    local new = ISClothingExtraAction.createItemNew(ISClothingExtraAction, item, instanceItem(to))
    p:removeWornItem(item, false)
    p:getInventory():Remove(item)
    p:getInventory():AddItem(new)
    p:setWornItem(new:getBodyLocation(), new)
    triggerEvent("OnClothingUpdated", p)
    return true
end

local function goggles(p, down)
    if down then VFPVWear.swap(p, "Base.VFPVGoggles", "Base.VFPVGogglesDown")
    else VFPVWear.swap(p, "Base.VFPVGogglesDown", "Base.VFPVGoggles") end
end

--- Crouched at the radio (DVD 06.12.2026, the modeller's _sneak clips): the body leans 35 degrees
--- and the hands stay upright before the chest, so a transmitter on the strap - fixed to the
--- spine - was down at the hips and the arms went round behind to it. Crouched, the worn one is
--- taken off and the one in the hands is drawn on Bip01_Prop1, where the clips hold it.
--- { item = the worn one taken off, held = whether it is the one in the hands } while it lasts.
local low

local function radio(p, held)
    if low then low.held = held return end
    if held then VFPVWear.swap(p, "Base.VFPVController", "Base.VFPVControllerHeld")
    else VFPVWear.swap(p, "Base.VFPVControllerHeld", "Base.VFPVController") end
end


-- ---------------------------------------------------------------- the pilot's pose

ISVFPVPilot = ISBaseTimedAction:derive("ISVFPVPilot")

function ISVFPVPilot:isValid() return true end
function ISVFPVPilot:waitToStart() return false end

--- Three parts: on, flying for as long as it lasts, and off. Each is a name in AnimSets/player/actions.
---
--- Before "on", how the drone leaves the pilot (DVD 27.11.2026, the modeller's FPV_LaunchWhoop and
--- FPV_Place5): a Tinywhoop in a hand - goggles down, thrown up off the palm, the hands to the
--- radio; a 5" - crouched down with and set on the floor, then goggles and radio as always. The
--- drone goes up on the clip's own event, or at its end if the event never comes.
local outAt          -- when the drone goes up, and how: see VFPVWear.out
local LAUNCH = {
    whoop = { onGoggles = true },
    place5 = { clip = "FPV_Place5", ms = 1500 },
}

function ISVFPVPilot:start()
    local l = self.launch and LAUNCH[self.launch.kind]
    if l and l.onGoggles then
        -- Goggles and radio as always; it goes up off the palm as the goggles come down.
        self:onPart()
        return
    end
    if l and l.first then
        self.part, self.until_ = "first", getTimestampMs() + l.firstMs
        self:setActionAnim(l.first)
    elseif l then
        self:launchClip()
    else
        self:onPart()
    end
    if self.launch and self.launch.kind == "whoop" then self:handHolds() end
end

--- What is thrown or put down is drawn in the hand that has it until it is let go: the action's
--- own hands would otherwise be empty from the first frame (DVD 27.11.2026).
function ISVFPVPilot:handHolds()
    pcall(function()
        if self.launch.side == "L" then self:setOverrideHandModels(nil, self.launch.item)
        else self:setOverrideHandModels(self.launch.item, nil) end
    end)
end

function ISVFPVPilot:onPart()
    self.part, self.until_ = "on", getTimestampMs() + 2300
    self.lowHand = false
    pcall(function() self:setOverrideHandModels(nil, nil) end)
    self:setActionAnim("FPV_Start")
end

function ISVFPVPilot:launchClip()
    local l = LAUNCH[self.launch.kind]
    self.part, self.until_ = "launch", getTimestampMs() + l.ms
    self:handHolds()
    self:setActionAnim(l.clip .. self.launch.side)
end

--- The drone leaves the hand: up it goes. Once only, whichever comes first, the event or the end.
function ISVFPVPilot:letGo()
    if self.gone then return end
    self.gone = true
    self.lowHand = false
    pcall(function() self:setOverrideHandModels(nil, nil) end)
    -- Up it goes, and the picture stays the character's until the goggles come down: put it down,
    -- take the radio, goggles on, and the camera is in the drone (DVD 05.12.2026). The goggles
    -- show nothing of the drone until then - see "eyes" in VFPV_OSD.lua.
    pcall(function() VFPVDroneJ.eyes(false) end)
    if outAt then
        local go = outAt.go
        outAt = nil
        go()
    end
end

function ISVFPVPilot:animEvent(event)
    if event == "FPV_goggles_closed" then
        goggles(self.character, true)
        if self.launch and LAUNCH[self.launch.kind] and LAUNCH[self.launch.kind].onGoggles then self:letGo() end
        if not self.bare then pcall(function() VFPVDroneJ.eyes(true) end) end
    elseif event == "FPV_goggles_open" then goggles(self.character, false)
    elseif event == "FPV_radio_in_hands" then radio(self.character, true)
    elseif event == "FPV_radio_on_strap" then radio(self.character, false)
    elseif event == "FPV_whoop_released" or event == "FPV_drone_on_floor" then self:letGo() end
end

function ISVFPVPilot:update()
    local now, flying = getTimestampMs(), VFPVDroneJ.flying()
    pcall(self.crouch, self)
    if self.part == "first" and now >= self.until_ then
        goggles(self.character, true)
        self:launchClip()
    elseif self.part == "launch" and now >= self.until_ then
        self:letGo()
        self:onPart()
    elseif self.part == "on" and now >= self.until_ then
        if self.launch then self:letGo() end
        if not self.bare then pcall(function() VFPVDroneJ.eyes(true) end) end
        -- Whatever the events did or did not do, from here on it is worn down and held.
        goggles(self.character, true)
        radio(self.character, true)
        self.part = "flying"
        self:setActionAnim("FPV_PilotActive")
    elseif self.part == "flying" and not flying then
        self.part, self.until_ = "off", now + 2150
        self:setActionAnim("FPV_Stop")
    elseif self.part == "off" and now >= self.until_ then
        self:forceComplete()
    end
end

--- Up again: the worn one back on, as it now is - on the strap or in the hands.
local function standUp(p)
    if not low then return end
    local l = low
    low = nil
    p:setWornItem(l.item:getBodyLocation(), l.item)
    radio(p, l.held)
    triggerEvent("OnClothingUpdated", p)
end

--- Each tick of the action: crouched or not, and the transmitter where the hands are.
function ISVFPVPilot:crouch()
    local p = self.character
    local want = p:isSneaking() and (self.part == "on" or self.part == "flying" or self.part == "off")
    if want and not low then
        local item = VFPVWear.worn(p, "Base.VFPVControllerHeld") or VFPVWear.worn(p, "Base.VFPVController")
        if not item then return end
        low = { item = item, held = item:getFullType() == "Base.VFPVControllerHeld" }
        p:removeWornItem(item, false)
        triggerEvent("OnClothingUpdated", p)
    elseif not want and low then
        standUp(p)
        self.lowHand = false
        pcall(function() self:setOverrideHandModels(nil, nil) end)
    end
    -- Again whenever something else emptied the hands (onPart, letGo).
    if low and not self.lowHand then
        self.lowHand = true
        pcall(function() self:setOverrideHandModelsString("VFPVControllerHand", nil) end)
    end
end

local function undressed(p)
    standUp(p)
    goggles(p, false)
    radio(p, false)
end

function ISVFPVPilot:stop()
    -- Walked off in the middle of putting it down or throwing it: it does not go up after all.
    if self.launch and not self.gone then outAt = nil end
    pcall(function() VFPVDroneJ.eyes(true) end)
    pcall(function() self:setOverrideHandModels(nil, nil) end)
    undressed(self.character)
    VFPVWear.action = nil
    ISBaseTimedAction.stop(self)
end

function ISVFPVPilot:perform()
    undressed(self.character)
    VFPVWear.action = nil
    ISBaseTimedAction.perform(self)
end

function ISVFPVPilot:new(p, launch)
    local o = ISBaseTimedAction.new(self, p)
    o.launch = launch
    o.stopOnWalk, o.stopOnRun, o.stopOnAim = false, false, false
    o.maxTime = -1
    -- A flight has no end to fill a bar towards, and Viewpoint draws the bar mid-screen, under the
    -- crosshair of the goggles: an empty box in the picture (DVD 27.11.2026).
    o.useProgressBar = false
    return o
end

--- Goggles on first, if there are any: the view goes to the drone when they are down.
local GOGGLES_MS = 900

--- What is missing to fly, as a UI key, or nil: a controller on (DVD 27.11.2026). The goggles are
--- not: without them the drone flies seen from outside (DVD 08.12.2026), see VFPVWear.bare.
function VFPVWear.missing(p)
    if not (VFPVWear.worn(p, "Base.VFPVController") or VFPVWear.worn(p, "Base.VFPVControllerHeld")) then return "UI_VFPV_NeedController" end
    return nil
end

--- No goggles on: the picture stays the pilot's own, with no OSD, and their eyes follow the drone.
function VFPVWear.bare(p)
    return not (VFPVWear.worn(p, "Base.VFPVGoggles") or VFPVWear.worn(p, "Base.VFPVGogglesDown"))
end

function VFPVWear.out(go, how)
    local p = getPlayer()
    if not p then return end
    local missing = VFPVWear.missing(p)
    if missing then
        pcall(function() p:setHaloNote(getText(missing), 255, 200, 120, 300) end)
        print("[FPVDrone] not going up: " .. missing)
        return
    end
    -- Pressed again while the goggles are still going on: one launch is enough (DVD 28.11.2026:
    -- a second press went into the drone before the animation was over).
    if VFPVWear.action and outAt then return end
    -- Back in while the goggles are still coming off (DVD 08.12.2026: pressed again and again, the
    -- drone flew and the pilot stood with empty hands - the old pose ran out under the new flight):
    -- the same pose turns round and puts them on again.
    local a = VFPVWear.action
    if a and a.part == "off" then
        a.launch, a.gone = how, nil
        a:start()
    end
    if not VFPVWear.action then
        VFPVWear.action = ISVFPVPilot:new(p, how)
        ISTimedActionQueue.clear(p)
        ISTimedActionQueue.add(VFPVWear.action)
    end
    VFPVWear.action.bare = VFPVWear.bare(p)
    if VFPVWear.action.bare then pcall(function() VFPVDroneJ.eyes(false) end) end
    -- With a launch to play first, the clip says when it goes (ISVFPVPilot:letGo); a long way off,
    -- so the timer below is only the last word if the action never got to run.
    local l = how and LAUNCH[how.kind]
    local wait = l and ((l.firstMs or 0) + (l.ms or 2300) + 1500) or GOGGLES_MS
    outAt = { at = getTimestampMs() + wait, go = go }
end

-- ---------------------------------------------------------------- on the backpack

--- The hotbar's slots, one for every place on every kind of bag. Named by the bag and what goes
--- there - "Школьный рюкзак: 5\" дрон" - not "Bleatley on Bleatley" (DVD 27.11.2026). Added once:
--- the bench can read this file again.
--- Words the game has not loaded yet (a file read again mid-game, before a restart) fall back
--- to these rather than show their keys.
local SLOT_WORDS = { drone = "5\" Drone", whoop = "Tablas", whoop_orange = "PillBody" }
local function slotName(place, bagName)
    local word = getTextOrNull("UI_VFPV_Slot_" .. place) or SLOT_WORDS[place]
    return (bagName or getTextOrNull("UI_VFPV_SlotBag") or "Backpack") .. ": " .. word
end
local had = {}
for _, d in ipairs(ISHotbarAttachDefinition) do had[d.type] = d end
for bag in pairs(VFPVBackData) do
    for place, p in pairs(VFPVGear.PLACES) do
        local id = VFPVGear.slot(place, bag)
        if had[id] then had[id].name = slotName(place)
        else table.insert(ISHotbarAttachDefinition, { type = id, name = slotName(place), animset = "back", attachments = { [p.type] = id } }) end
    end
end

-- With no bag worn the game lists every slot a drone could go to by its inner name, eighty of them.
local menu = ISHotbar and ISHotbar.doMenuFromInventory
if menu then
    function ISHotbar.doMenuFromInventory(playerNum, item, context)
        local ours
        for _, p in pairs(VFPVGear.PLACES) do ours = ours or (p.type == item:getAttachmentType() and p.type) end
        local hotbar = ours and item:getAttachedSlot() == -1 and getPlayerHotbar(playerNum)
        for _, slot in pairs(hotbar and hotbar.availableSlot or {}) do
            if slot.def.attachments[ours] then hotbar = nil end
        end
        if not hotbar then return menu(playerNum, item, context) end
        context:addOption(getText("UI_VFPV_NeedsBackpack"), nil).notAvailable = true
    end
end

--- The bag on the pilot's back, what kind it is, or nil.
function VFPVWear.bag(p)
    local function kind(item)
        local path = ""
        pcall(function() path = item:getClothingItem():getModel(p:isFemale()) end)
        return VFPVGear.kind(path)
    end
    local bag = p:getClothingItem_Back()
    if bag then return bag, kind(bag) end
    -- A satchel is worn somewhere else. Only one the modeller has a place on.
    local worn = p:getWornItems()
    for i = 0, worn:size() - 1 do
        local item = worn:get(i):getItem()
        if item and instanceof(item, "InventoryContainer") and kind(item) ~= "default" then return item, kind(item) end
    end
    return nil
end

--- Three more slots on whatever bag is worn, and the right picture of the drone in each.
local dressed
function VFPVWear.backpack(p)
    local bag, kind = VFPVWear.bag(p)
    -- Dressed once the hotbar is there to show it: a bag seen before the hotbar was built kept its
    -- slots out of it until something else refreshed it (DVD 28.11.2026: no slots until X).
    if bag and dressed ~= bag and getPlayerHotbar(p:getPlayerNum()) then
        dressed = bag
        local list = ArrayList.new()
        local had = bag:getAttachmentsProvided()
        for i = 0, had and had:size() - 1 or -1 do
            if not string.find(had:get(i), "^VFPV_") then list:add(had:get(i)) end
        end
        for place in pairs(VFPVGear.PLACES) do
            if VFPVGear.model(place, kind, p:isFemale()) ~= "" then list:add(VFPVGear.slot(place, kind)) end
        end
        bag:setAttachmentsProvided(list)
        -- The slots say which bag they are on.
        for place in pairs(VFPVGear.PLACES) do
            local id = VFPVGear.slot(place, kind)
            for _, def in ipairs(ISHotbarAttachDefinition) do
                if def.type == id then def.name = slotName(place, bag:getDisplayName()) end
            end
        end
        local hotbar = getPlayerHotbar(p:getPlayerNum())
        if hotbar then hotbar:refresh() end
        print("[FPVDrone] backpack: " .. kind)
    elseif not bag then
        dressed = nil
    end
    -- Hung up it is another model: the drone with what holds it. Off the bag it is itself again.
    local items = p:getInventory():getItems()
    for i = 0, items:size() - 1 do
        local item = items:get(i)
        for place, where in pairs(VFPVGear.PLACES) do
            if item:getFullType() == where.item then
                local hung = kind and item:getAttachedSlot() ~= -1
                -- Off the bag it is what it is now: with a charge, or without its pack.
                local own = VFPVDrone.look and VFPVDrone.look(item)
                local tail = VFPVDrone.colorTail and VFPVDrone.colorTail(item) or ""
                local onBag = hung and VFPVGear.model(place, kind, p:isFemale())
                local want = (onBag and onBag ~= "" and onBag .. tail)
                        or (own and own .. "Held" .. tail) or item:getScriptItem():getStaticModel()
                if want and want ~= "" and item:getStaticModel() ~= want then
                    item:setStaticModel(want)
                    p:resetModelNextFrame()
                end
            end
        end
    end
end

local slow = 0
-- The slots on the bag the moment the character is there, not a quarter second later: the
-- hotbar is built then, and a slot that came after it was not there (DVD 28.11.2026).
VFPVHook.on("OnCreatePlayer", "VFPV_Wear.OnCreatePlayer", function(_, p) if p then pcall(VFPVWear.backpack, p) end end)
VFPVHook.on("OnGameStart", "VFPV_Wear.OnGameStart", function() local p = getPlayer() if p then pcall(VFPVWear.backpack, p) end end)

VFPVHook.on("OnTick", "VFPV_Wear.OnTick", function()
    local p = getPlayer()
    if not p then return end
    if outAt and getTimestampMs() >= outAt.at then
        local go = outAt.go
        outAt = nil
        go()
    end
    slow = slow + 1
    if slow < 15 then return end
    slow = 0
    local ok, err = pcall(VFPVWear.backpack, p)
    if not ok and VFPVWear.said ~= err then
        VFPVWear.said = err
        print("[FPVDrone] backpack: " .. tostring(err))
    end
end)

-- ---------------------------------------------------------------- the bench

--- Everything there is, into the pilot's own inventory.
VFPVWear.ALL = { "VFPVBleatley", "VFPVTablas", "VFPVPillBody", "VFPVDelivery7", "VFPVPack5", "VFPVPack7", "CarBatteryCharger", "Battery",
                "VFPVMotor5", "VFPVMotorWhoop", "VFPVCamera", "VFPVCameraWhoop", "VFPVAntenna", "VFPVAntennaWhoop", "VFPVFrameBleatley", "VFPVFrameDelivery7", "VFPVFrameTablas", "VFPVFramePillBody", "VFPVGoggles", "VFPVController",
                "VFPVModuleGreen", "VFPVModuleYellow", "VFPVModuleRed", "VFPVModuleBlue", "VFPVMagazine", "VFPVMagazineAdvanced", "VFPVMagazineSecret", "VFPVAntennaLong" }
VFPVWear.CARGO = { "Base.PipeBomb", "Base.Aerosolbomb", "Base.FlameTrap", "Base.Molotov", "Base.Firecracker",
                  "Base.SmokeBomb", "Base.NoiseTrap", "Base.AlarmClock2", "Base.DuctTape", "Base.DuctTape" }
function VFPVWear.giveAll()
    local inv = getPlayer():getInventory()
    for _, name in ipairs(VFPVWear.ALL) do inv:AddItem("Base." .. name) end
    inv:AddItem("Base.Bag_Schoolbag")             -- something to hang them on
    -- What goes on the drone, so a Drop and a Kamikaze can be tried without looting first.
    for _, name in ipairs(VFPVWear.CARGO) do inv:AddItem(name) end
    return #VFPVWear.ALL + 1 + #VFPVWear.CARGO
end
