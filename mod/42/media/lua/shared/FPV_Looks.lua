-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
--
-- This program is free software: you can redistribute it and/or modify it under
-- the terms of the GNU General Public License as published by the Free Software
-- Foundation, either version 3 of the License, or (at your option) any later
-- version. See <https://www.gnu.org/licenses/> for the full text.
--
-- SPDX-License-Identifier: GPL-3.0-or-later

--[[ FPV Drone: the Looks menu - the colour of the propellers and of the motors (DVD 28.11.2026).

     A choice on the drone, not parts in the bag: right click, Appearance, a colour. It is the
     item's modData (fpvPropColor, fpvMotorColor; nil is the factory look) and goes up with it:
     FPV_Thing hands it to Java, which draws the propellers in it. The models on the floor, in
     the hand and on the backpack follow when the modeller's 49 atlases are in.
]]

require "FPV_Hook"                  -- shared/ is read A to Z: the hook may not be there yet

-- Here in shared/: on a server the server paints its own copy (docs/multiplayer.md, stage 2).

FPVLooks = FPVLooks or {}

FPVLooks.COLORS = { "black", "grey", "white", "blue", "green", "red", "orange" }
FPVLooks.DRONES = { ["Base.FPVBleatley"] = true, ["Base.FPVTablas"] = true, ["Base.FPVPillBody"] = true,
                    ["Base.FPVDelivery7"] = true }

--- Paint it: what = "prop" or "motor", color one of COLORS or nil for the factory look.
function FPVLooks.paint(drone, what, color)
    -- On a server the server paints it and says so (FPV_Thing_Server.lua).
    if isClient() then FPVDrone.ask("paint", drone, { what = what, color = color }) return end
    local md = drone:getModData()
    if what == "prop" then md.fpvPropColor = color
    elseif what == "body" then md.fpvBodyColor = color
    else md.fpvMotorColor = color end
    if FPVDrone and FPVDrone.dress then FPVDrone.dress(drone) end
end

--- Whether that is a paint there is, for that part of that drone (nil, the factory look, always is).
function FPVLooks.can(drone, what, color)
    if what ~= "prop" and what ~= "motor" and what ~= "body" then return false end
    if what == "body" and drone:getFullType() ~= "Base.FPVDelivery7" then return false end
    if color == nil then return true end
    for _, c in ipairs(what == "body" and FPVLooks.BODIES or FPVLooks.COLORS) do
        if c == color then return true end
    end
    return false
end

local function colorName(c) return getText("UI_FPV_Color_" .. c) end

--- The Delivery's body is a lunchbox, and the game has three (DVD 06.12.2026): green, which it is
--- made as, blue and pink. Green is nil, the factory look.
FPVLooks.BODIES = { "blue", "pink" }

local function bodyMenu(context, parent, drone, now)
    local sub = ISContextMenu:getNew(context)
    context:addSubMenu(parent, sub)
    local green = sub:addOption(getText("UI_FPV_Body_green"), drone, FPVLooks.paint, "body", nil)
    if now == nil then green.notAvailable = true end
    for _, c in ipairs(FPVLooks.BODIES) do
        local o = sub:addOption(getText("UI_FPV_Body_" .. c), drone, FPVLooks.paint, "body", c)
        if c == now then o.notAvailable = true end
    end
end

local function colorMenu(context, parent, drone, what, now)
    local sub = ISContextMenu:getNew(context)
    context:addSubMenu(parent, sub)
    local factory = sub:addOption(getText("UI_FPV_LooksFactory"), drone, FPVLooks.paint, what, nil)
    if now == nil then factory.notAvailable = true end
    for _, c in ipairs(FPVLooks.COLORS) do
        local o = sub:addOption(colorName(c), drone, FPVLooks.paint, what, c)
        if c == now then o.notAvailable = true end
    end
end

function FPVLooks.droneMenu(context, drone)
    local md = drone:getModData()
    local parent = context:addOption(getText("UI_FPV_Looks"), nil, nil)
    local sub = ISContextMenu:getNew(context)
    context:addSubMenu(parent, sub)
    local props = sub:addOption(getText("UI_FPV_LooksProps", md.fpvPropColor and colorName(md.fpvPropColor)
            or getText("UI_FPV_LooksFactory")), nil, nil)
    colorMenu(sub, props, drone, "prop", md.fpvPropColor)
    local motors = sub:addOption(getText("UI_FPV_LooksMotors", md.fpvMotorColor and colorName(md.fpvMotorColor)
            or getText("UI_FPV_LooksFactory")), nil, nil)
    colorMenu(sub, motors, drone, "motor", md.fpvMotorColor)
    if drone:getFullType() == "Base.FPVDelivery7" then
        local body = sub:addOption(getText("UI_FPV_LooksBody", getText("UI_FPV_Body_" .. (md.fpvBodyColor or "green"))), nil, nil)
        bodyMenu(sub, body, drone, md.fpvBodyColor)
    end
end

function FPVLooks.inventoryMenu(playerNum, context, items)
    if FPVDroneJ.flying() then return end
    for _, v in ipairs(items or {}) do
        local item = type(v) == "table" and v.items and v.items[1] or v
        if item and item.getFullType and FPVLooks.DRONES[item:getFullType()] then FPVLooks.droneMenu(context, item) return end
    end
end

function FPVLooks.worldMenu(playerNum, context, worldobjects, test)
    if test or not worldobjects or not worldobjects[1] or FPVDroneJ.flying() then return end
    local sq = worldobjects[1].getSquare and worldobjects[1]:getSquare()
    local objs = sq and sq:getWorldObjects()
    for i = 0, (objs and objs:size() or 0) - 1 do
        local it = objs:get(i).getItem and objs:get(i):getItem()
        if it and FPVLooks.DRONES[it:getFullType()] then FPVLooks.droneMenu(context, it) end
    end
end

if not isServer() then
    FPVHook.on("OnFillInventoryObjectContextMenu", "FPV_Looks.inventory", function(...) pcall(FPVLooks.inventoryMenu, ...) end)
    FPVHook.on("OnFillWorldObjectContextMenu", "FPV_Looks.world", function(...) pcall(FPVLooks.worldMenu, ...) end)
end
