-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
--
-- This program is free software: you can redistribute it and/or modify it under
-- the terms of the GNU General Public License as published by the Free Software
-- Foundation, either version 3 of the License, or (at your option) any later
-- version. See <https://www.gnu.org/licenses/> for the full text.
--
-- SPDX-License-Identifier: GPL-3.0-or-later

--[[ FPV Drone: the crafts tried in the game by the game itself (DVD 02.12.2026: "a full round of
     crafting with no errors and no lag in the animations", while nobody is at the computer).

     One press on the bench and the character goes through every drone from the kit up: the kit,
     the magazine read, each part made, the drone put together, worn, repaired and taken apart.
     Every craft goes through the game's own HandcraftLogic and ISHandcraftAction, the same way the
     crafting window starts one, so the animation, the sound and OnCreate all run. For each step
     the log gets a line: passed or why not, how long it took, and the longest frame while it ran.
     Lines start with [FPVTest], so console.txt can be read for them afterwards.

     It sets Electricity to what each drone needs and leaves it there: a test character's business.
]]

FPVSelfTest = FPVSelfTest or {}
local T = FPVSelfTest

--- The longest frame, in milliseconds, that still counts as smooth: a frame of 100 ms is 10 fps.
T.LAG_MS = 100
T.TIMEOUT_MS = 180000
T.READ_TIMEOUT_MS = 600000

--- Each drone from its kit: Electricity it needs, its magazine, the crafts in the order a player
--- makes them with what each one makes, and the craft that takes it apart again.
T.DRONES = {
    { kit = "Tablas", level = 1, magazine = "FPVMagazine", drone = "FPVTablas",
      crafts = { { "MakeFPVFrameTablas", "FPVFrameTablas" }, { "DismantleForFPVMotorWhoop", "FPVMotorWhoop" },
                 { "MakeFPVCameraTablas", "FPVCameraTablas" }, { "MakeFPVAntennaTablas", "FPVAntennaTablas" },
                 { "MakeFPVPackWhoop", "FPVPackWhoop" }, { "AssembleFPVTablas", "FPVTablas" } },
      apart = { "DismantleFPVTablas", "FPVFrameTablas" } },
    { kit = "PillBody", level = 1, magazine = "FPVMagazine", drone = "FPVPillBody",
      crafts = { { "MakeFPVFramePillBody", "FPVFramePillBody" }, { "DismantleForFPVMotorWhoop", "FPVMotorWhoop" },
                 { "MakeFPVCameraPillBody", "FPVCameraPillBody" }, { "MakeFPVAntennaPillBody", "FPVAntennaPillBody" },
                 { "MakeFPVPackWhoop", "FPVPackWhoop" }, { "AssembleFPVPillBody", "FPVPillBody" } },
      apart = { "DismantleFPVPillBody", "FPVFramePillBody" } },
    { kit = "Bleatley", level = 3, magazine = "FPVMagazineAdvanced", drone = "FPVBleatley",
      crafts = { { "MakeFPVFrameBleatley", "FPVFrameBleatley" }, { "DismantleForFPVMotor", "FPVMotor5" },
                 { "DismantleForFPVMotor", "FPVMotor5" }, { "MakeFPVCamera", "FPVCamera" },
                 { "MakeFPVAntenna", "FPVAntenna" }, { "MakeFPVPack5", "FPVPack5" },
                 { "AssembleFPVBleatley", "FPVBleatley" } },
      apart = { "DismantleFPVBleatley", "FPVFrameBleatley" } },
    { kit = "Delivery7", level = 5, magazine = "FPVMagazineSecret", drone = "FPVDelivery7",
      crafts = { { "MakeFPVFrameDelivery7", "FPVFrameDelivery7" }, { "DismantleForFPVMotor", "FPVMotor5" },
                 { "DismantleForFPVMotor", "FPVMotor5" }, { "MakeFPVCamera", "FPVCamera" },
                 { "MakeFPVAntennaLong", "FPVAntennaLong" }, { "MakeFPVPack7", "FPVPack7" },
                 { "AssembleFPVDelivery7", "FPVDelivery7" } },
      apart = { "DismantleFPVDelivery7", "FPVFrameDelivery7" } },
}

--- The whole round as one list of steps.
function T.plan()
    local steps = {}
    local function add(s) steps[#steps + 1] = s end
    for _, d in ipairs(T.DRONES) do
        add({ kind = "kit", d = d, name = "kit " .. d.kit })
        add({ kind = "read", d = d, name = "read " .. d.magazine })
        for _, c in ipairs(d.crafts) do add({ kind = "craft", d = d, recipe = c[1], makes = c[2], name = c[1] }) end
        add({ kind = "wear", d = d, name = "wear " .. d.drone })
        add({ kind = "repair", d = d, name = "repair " .. d.drone })
        add({ kind = "craft", d = d, recipe = d.apart[1], makes = d.apart[2], gone = d.drone, name = d.apart[1] })
    end
    return steps
end

local function say(line)
    T.lines[#T.lines + 1] = line
    print("[FPVTest] " .. line)
end

--- How many of a thing the character has, in the bags and on the floor under him: a craft drops
--- what does not fit, and that is still made.
function T.count(p, t)
    local n = 0
    pcall(function() n = p:getInventory():getCountTypeRecurse(t) end)
    pcall(function()
        local objs = p:getCurrentSquare():getWorldObjects()
        for i = 0, objs:size() - 1 do
            local it = objs:get(i):getItem()
            if it and it:getType() == t then n = n + 1 end
        end
    end)
    return n
end

--- Start a craft the way the crafting window does. Nothing, or why it cannot be done.
function T.craft(p, name)
    local r = getScriptManager():getCraftRecipe(name)
    if not r then return "no such recipe" end
    local logic = HandcraftLogic.new(p, nil, nil)
    logic:setContainers(ISInventoryPaneContextMenu.getContainers(p))
    logic:setRecipe(r)
    if not logic:canPerformCurrentRecipe() then
        local known = true
        pcall(function() known = (not r:needToBeLearn()) or p:isRecipeKnown(r, true) end)
        return known and "cannot be done: something missing or Electricity too low" or "recipe not known"
    end
    ISTimedActionQueue.add(ISHandcraftAction.FromLogic(logic))
end

--- What a step does when it begins. Nothing, or why it failed there and then.
function T.begin(p, s)
    local d = s.d
    if s.kind == "kit" then
        FPVCraft.giveKit(p, d.kit)
        if p:getPerkLevel(Perks.Electricity) < d.level then p:setPerkLevelDebug(Perks.Electricity, d.level) end
        return
    elseif s.kind == "read" then
        local mag = p:getInventory():getFirstTypeRecurse(d.magazine)
        if not mag then return "no magazine in the kit" end
        ISTimedActionQueue.add(ISReadABook:new(p, mag))
        return
    elseif s.kind == "wear" then
        local drone = p:getInventory():getFirstTypeRecurse(d.drone)
        if not drone then return "no drone to wear" end
        s.drone, s.before = drone, drone:getCondition()
        FPVCraft.wear(drone, p, 40)
        return
    elseif s.kind == "repair" then
        local drone = p:getInventory():getFirstTypeRecurse(d.drone)
        if not drone then return "no drone to repair" end
        for _ = 1, 4 do p:getInventory():AddItem("Base.ElectronicsScrap") end
        s.drone, s.before = drone, drone:getCondition()
        ISTimedActionQueue.add(ISFPVRepair:new(p, drone))
        return
    end
    s.had = T.count(p, s.makes)
    if s.gone then s.hadGone = T.count(p, s.gone) end
    return T.craft(p, s.recipe)
end

--- Whether a step that has finished did what it should. Nothing, or what is wrong.
function T.check(p, s)
    local d = s.d
    if s.kind == "kit" then return end
    if s.kind == "read" then
        local last = d.crafts[#d.crafts][1]
        local known = false
        pcall(function() known = p:getKnownRecipes():contains(last) end)
        if not known then return "magazine read and " .. last .. " still not known" end
        return
    elseif s.kind == "wear" then
        if s.drone:getCondition() >= s.before then return "condition stayed at " .. s.before end
        return
    elseif s.kind == "repair" then
        if s.drone:getCondition() <= s.before then return "condition stayed at " .. s.before end
        return
    end
    if T.count(p, s.makes) <= s.had then return "nothing made: no " .. s.makes end
    if s.gone and T.count(p, s.gone) >= s.hadGone then return s.gone .. " still there" end
    if s.makes == d.drone then
        local drone = p:getInventory():getFirstTypeRecurse(d.drone)
        if not (drone and drone:getModData().fpvNoPack) then return "the drone came with a pack" end
    end
end

function T.start(p)
    if T.running then return false end
    if FPVDroneJ.flying() then return false end
    T.p, T.steps, T.at, T.lines, T.failed = p, T.plan(), 0, {}, 0
    T.worst, T.running = 0, true
    say("start: " .. #T.steps .. " steps")
    T.next(getTimestampMs())
    return true
end

function T.next(now)
    T.at = T.at + 1
    local s = T.steps[T.at]
    if not s then
        T.running = false
        local line = string.format("done: %d of %d steps passed, longest frame %d ms", #T.steps - T.failed, #T.steps, T.worst)
        say(line)
        if FPVDebug then FPVDebug.note = getText("UI_FPV_SelfTestDone", #T.steps - T.failed, #T.steps, T.worst) end
        return
    end
    s.t0, s.last, s.gap, s.ticks = now, now, 0, 0
    local why = T.begin(T.p, s)
    if why then T.finish(s, now, why) end
end

--- One step over: its line in the log, and on a failure the rest of that drone is skipped, since
--- every step after it needs what this one should have made.
function T.finish(s, now, why)
    if not why then why = T.check(T.p, s) end
    if why then T.failed = T.failed + 1 end
    local lag = s.gap > T.LAG_MS and " LAG" or ""
    say(string.format("%s %s: %d ms, longest frame %d ms%s%s", why and "FAIL" or "ok", s.name, now - s.t0, s.gap,
            lag, why and (" - " .. why) or ""))
    T.worst = math.max(T.worst, s.gap)
    if why then
        while T.steps[T.at + 1] and T.steps[T.at + 1].d == s.d do
            T.at = T.at + 1
            T.failed = T.failed + 1
            say("skipped " .. T.steps[T.at].name)
        end
    end
    T.next(now)
end

function T.tick(now)
    if not T.running then return end
    local s = T.steps[T.at]
    s.gap = math.max(s.gap, now - s.last)
    s.last, s.ticks = now, s.ticks + 1
    -- An action put in the queue starts on a later tick: wait a few before calling it done.
    if s.ticks < 3 then return end
    local limit = s.kind == "read" and T.READ_TIMEOUT_MS or T.TIMEOUT_MS
    if now - s.t0 > limit then
        ISTimedActionQueue.clear(T.p)
        return T.finish(s, now, "did not finish in " .. math.floor(limit / 1000) .. " s")
    end
    if ISTimedActionQueue.isPlayerDoingAction(T.p) then return end
    T.finish(s, now)
end

FPVHook.on("OnTick", "FPV_SelfTest.OnTick", function()
    if not T.running then return end
    local ok, err = pcall(T.tick, getTimestampMs())
    if not ok then
        T.running = false
        say("FAIL error: " .. tostring(err))
        if FPVDebug then FPVDebug.note = getText("UI_FPV_SelfTestStopped") end
    end
end)
