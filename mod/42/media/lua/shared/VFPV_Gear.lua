-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
-- SPDX-License-Identifier: GPL-3.0-or-later
-- With the linking exception in LICENSE-EXCEPTION.md (GPL section 7).

--[[
    Where the gear goes on a body: the strap the transmitter hangs on, and three places for drones
    on a backpack - the five inch on the back of it, a Whoop on a rope either side.

    The backpacks are the game's own. Nothing of theirs is replaced: a place is an attachment
    added to the body, a location that names it and a slot in the hotbar, one of each for every
    kind of bag, because every kind puts the drone somewhere else. The numbers are the modeller's
    (VFPV_BackData.lua, made by tools/gear.py).
--]]

require "NPCs/BodyLocations"
require "NPCs/AttachedLocations"
require "VFPV_BackData"

VFPVGear = VFPVGear or {}

--- Which item goes to which place, and the word for it in the hotbar.
VFPVGear.PLACES = {
    drone        = { item = "Base.VFPVBleatley", type = "VFPVBleatley", name = "Bleatley" },
    whoop        = { item = "Base.VFPVTablas",   type = "VFPVTablas",   name = "Tablas" },
    whoop_orange = { item = "Base.VFPVPillBody", type = "VFPVPillBody", name = "PillBody" },
}

local function strap()
    local loc = ItemBodyLocation.get(ResourceLocation.of("fpvdrone:strap"))
    if not loc then
        print("[FPVDrone] gear: the strap's body location is not registered")
        return
    end
    BodyLocations.getGroup("Human"):getOrCreateLocation(loc)
end

--- The word for a place on a kind of bag, the same in all three tables.
function VFPVGear.slot(place, bag) return "VFPV_" .. place .. "_" .. bag end

local function places()
    local group = AttachedLocations.getGroup("Human")
    for bag, sexes in pairs(VFPVBackData) do
        for place, p in pairs(VFPVGear.PLACES) do
            local id = VFPVGear.slot(place, bag)
            group:getOrCreateLocation(id):setAttachmentName(id)
            for sex, body in pairs({ M = "MaleBody", F = "FemaleBody" }) do
                local script = getScriptManager():getModelScript(body)
                local where = (sexes[sex] or sexes.M)[place]
                if script and where and not script:getAttachmentById(id) then
                    local a = script:addAttachment(ModelAttachment.new(id))
                    a:setBone("Bip01_BackPack")
                    a:getOffset():set(where.at[1], where.at[2], where.at[3])
                    a:getRotate():set(where.turn[1], where.turn[2], where.turn[3])
                end
            end
        end
    end
end

--- "Base.VFPVBack_Bleatley_on_schoolbag" for a bag and a place, "" when this bag has no such place.
function VFPVGear.model(place, bag, female)
    local b = VFPVBackData[bag] or VFPVBackData.default
    local where = (b[female and "F" or "M"] or b.M)[place]
    return where and ("Base." .. where.model) or ""
end

--- The kind of a worn bag: the name of the model it is drawn with, as the modeller's table has it.
function VFPVGear.kind(path)
    local name = string.lower(string.match(string.gsub(path or "", "\\", "/"), "([^/]+)$") or "")
    name = string.gsub(name, "%s+$", "")
    name = string.gsub(string.gsub(name, "%.%w+$", ""), "^[mf]_", "")
    name = string.gsub(string.gsub(name, "^female", ""), "^male", "")
    name = string.gsub(string.gsub(name, "_female$", ""), "_male$", "")
    return VFPVBackData[name] and name or "default"
end

Events.OnGameBoot.Add(function()
    pcall(strap)
    local ok, err = pcall(places)
    if not ok then print("[FPVDrone] gear: backpack places not made: " .. tostring(err)) end
end)
