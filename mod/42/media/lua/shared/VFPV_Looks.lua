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

--[[ FPV Drone: the Looks menu - the colour of the propellers and of the motors (DVD 28.11.2026).

     A choice on the drone, not parts in the bag: right click, Appearance, a colour. It is the
     item's modData (fpvPropColor, fpvMotorColor; nil is the factory look) and goes up with it:
     VFPV_Thing hands it to Java, which draws the propellers in it. The models on the floor, in
     the hand and on the backpack follow when the modeller's 49 atlases are in.
]]

require "VFPV_Hook"                  -- shared/ is read A to Z: the hook may not be there yet

-- Here in shared/: on a server the server paints its own copy (docs/multiplayer.md, stage 2).

VFPVLooks = VFPVLooks or {}

VFPVLooks.COLORS = { "black", "grey", "white", "blue", "green", "red", "orange" }
VFPVLooks.DRONES = { ["Base.VFPVBleatley"] = true, ["Base.VFPVTablas"] = true, ["Base.VFPVPillBody"] = true,
                    ["Base.VFPVDelivery7"] = true }

--- Paint it: what = "prop" or "motor", color one of COLORS or nil for the factory look.
function VFPVLooks.paint(drone, what, color)
    -- On a server the server paints it and says so (VFPV_Thing_Server.lua).
    if isClient() then VFPVDrone.ask("paint", drone, { what = what, color = color }) return end
    local md = drone:getModData()
    if what == "prop" then md.fpvPropColor = color
    elseif what == "body" then md.fpvBodyColor = color
    else md.fpvMotorColor = color end
    if VFPVDrone and VFPVDrone.dress then VFPVDrone.dress(drone) end
end

--- Whether that is a paint there is, for that part of that drone (nil, the factory look, always is).
function VFPVLooks.can(drone, what, color)
    if what ~= "prop" and what ~= "motor" and what ~= "body" then return false end
    if what == "body" and drone:getFullType() ~= "Base.VFPVDelivery7" then return false end
    if color == nil then return true end
    for _, c in ipairs(what == "body" and VFPVLooks.BODIES or VFPVLooks.COLORS) do
        if c == color then return true end
    end
    return false
end

local function colorName(c) return getText("UI_VFPV_Color_" .. c) end

--- The Delivery's body is a lunchbox, and the game has three (DVD 06.12.2026): green, which it is
--- made as, blue and pink. Green is nil, the factory look.
VFPVLooks.BODIES = { "blue", "pink" }

local function bodyMenu(context, parent, drone, now)
    local sub = ISContextMenu:getNew(context)
    context:addSubMenu(parent, sub)
    local green = sub:addOption(getText("UI_VFPV_Body_green"), drone, VFPVLooks.paint, "body", nil)
    if now == nil then green.notAvailable = true end
    for _, c in ipairs(VFPVLooks.BODIES) do
        local o = sub:addOption(getText("UI_VFPV_Body_" .. c), drone, VFPVLooks.paint, "body", c)
        if c == now then o.notAvailable = true end
    end
end

local function colorMenu(context, parent, drone, what, now)
    local sub = ISContextMenu:getNew(context)
    context:addSubMenu(parent, sub)
    local factory = sub:addOption(getText("UI_VFPV_LooksFactory"), drone, VFPVLooks.paint, what, nil)
    if now == nil then factory.notAvailable = true end
    for _, c in ipairs(VFPVLooks.COLORS) do
        local o = sub:addOption(colorName(c), drone, VFPVLooks.paint, what, c)
        if c == now then o.notAvailable = true end
    end
end

function VFPVLooks.droneMenu(context, drone)
    local md = drone:getModData()
    local parent = context:addOption(getText("UI_VFPV_Looks"), nil, nil)
    local sub = ISContextMenu:getNew(context)
    context:addSubMenu(parent, sub)
    local props = sub:addOption(getText("UI_VFPV_LooksProps", md.fpvPropColor and colorName(md.fpvPropColor)
            or getText("UI_VFPV_LooksFactory")), nil, nil)
    colorMenu(sub, props, drone, "prop", md.fpvPropColor)
    local motors = sub:addOption(getText("UI_VFPV_LooksMotors", md.fpvMotorColor and colorName(md.fpvMotorColor)
            or getText("UI_VFPV_LooksFactory")), nil, nil)
    colorMenu(sub, motors, drone, "motor", md.fpvMotorColor)
    if drone:getFullType() == "Base.VFPVDelivery7" then
        local body = sub:addOption(getText("UI_VFPV_LooksBody", getText("UI_VFPV_Body_" .. (md.fpvBodyColor or "green"))), nil, nil)
        bodyMenu(sub, body, drone, md.fpvBodyColor)
    end
end

function VFPVLooks.inventoryMenu(playerNum, context, items)
    if VFPVDroneJ.flying() then return end
    for _, v in ipairs(items or {}) do
        local item = type(v) == "table" and v.items and v.items[1] or v
        if item and item.getFullType and VFPVLooks.DRONES[item:getFullType()] then VFPVLooks.droneMenu(context, item) return end
    end
end

function VFPVLooks.worldMenu(playerNum, context, worldobjects, test)
    if test or not worldobjects or not worldobjects[1] or VFPVDroneJ.flying() then return end
    local sq = worldobjects[1].getSquare and worldobjects[1]:getSquare()
    local objs = sq and sq:getWorldObjects()
    for i = 0, (objs and objs:size() or 0) - 1 do
        local it = objs:get(i).getItem and objs:get(i):getItem()
        if it and VFPVLooks.DRONES[it:getFullType()] then VFPVLooks.droneMenu(context, it) end
    end
end

if not isServer() then
    VFPVHook.on("OnFillInventoryObjectContextMenu", "VFPV_Looks.inventory", function(...) pcall(VFPVLooks.inventoryMenu, ...) end)
    VFPVHook.on("OnFillWorldObjectContextMenu", "VFPV_Looks.world", function(...) pcall(VFPVLooks.worldMenu, ...) end)
end
