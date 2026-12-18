-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
--
-- This program is free software: you can redistribute it and/or modify it under
-- the terms of the GNU General Public License as published by the Free Software
-- Foundation, either version 3 of the License, or (at your option) any later
-- version. See <https://www.gnu.org/licenses/> for the full text.
--
-- SPDX-License-Identifier: GPL-3.0-or-later

--[[ FPV Drone: the debug bench.

     This exists because of how the stairs were fixed: a month of reading numbers out of a CSV to
     work out where the game thought a surface was, when the answer was in the facts we already
     gather and nobody could see them. One flight should be able to answer several questions, and
     the pilot should be able to say which thing is wrong rather than that something is.

     What is here: the collision view (what the game believes is in the way, drawn over the
     picture by the renderer's own matrices), a bench of airframes that can be built mid-test
     without rewriting the settings of the drone being flown, marks to jump back to the place a
     fault happens, weather and season on a button, a fresh pack, and undoing a crash.

     Nothing here is meant to ship switched on. It is a bench, it says so, and the pilot turns
     it on when he is testing rather than playing.
]]

VFPVDebug = VFPVDebug or {}

--- Whether this player may have the bench at all. Alone, always. On a server it teleports and
--- turns the weather and fills the pack, which is cheating for everyone else, and a teleport from
--- the client can get the player kicked: so only those the server lets teleport (DVD 08.12.2026,
--- before the closed beta on his server).
-- Alone, a tick in Options, Mods: on while the mod is a beta, so testers have it at once and
-- can find out how the crafts go; whoever wants a straight game turns it off (DVD 18.12.2026).
local benchTick
if PZAPI and PZAPI.ModOptions then
    local had = PZAPI.ModOptions:getOptions("ViewpointFPVDrone")     -- the bench's "read Lua again"
    benchTick = had and had:getOption("bench") or PZAPI.ModOptions:create("ViewpointFPVDrone", "FPV Drone")
            :addTickBox("bench", getText("UI_VFPV_OptBench"), true, getText("UI_VFPV_OptBenchTip"))
end

function VFPVDebug.allowed()
    if not (isClient and isClient()) then return not benchTick or benchTick:getValue() ~= false end
    local ok, yes = pcall(function()
        return getPlayer():getRole():hasCapability(Capability.TeleportToCoordinates)
    end)
    return ok and yes == true
end

VFPVDebug.hitboxes = false

--- Where a fault happened, so the next try starts there instead of after a walk.
--- Kept at the transmitter, like the calibration: a mark is about the map, not about one save.
VFPVDebug.marks = {}
local MARKS_FILE = "fpv-debug.cfg"

--- The bench of airframes: the classes from docs/glossary.md, and nothing invented.
---
--- The names are written exactly as the glossary writes them, which is the rule rather than a
--- preference: a name that exists in two forms is a name the pilot will read as two things. The
--- five classes are his, and the sixth entry is the same 5" built badly - the weak end is worth
--- testing and it is not a class of its own.
---
--- They are described in the settings page's words, so the same string that builds one here
--- describes it to Predict. Every one is inside the limits the game will accept.
---
--- The masses line up with the 3D model's parts rather than with a catalogue: 0.65 for the
--- reference with its full battery, 0.55 for the home built one with half of it. That is a
--- decision of the pilot's and it is worth writing down, because the honest version was tried
--- and refused: period-correct scrap cells weigh four times as much per watt-hour, which gives
--- a 1.2 kg drone that flies for two minutes and reaches nothing. This is a game about flying
--- into windows, not a battery museum.
---
--- hitRadius is here because the 3D model measured it. Every class used to collide at the same
--- 0.15 m, which made a Whoop exactly as wide as a 5" - and fitting through a gap a 5" cannot
--- is the entire reason a Whoop exists.
---
--- The model is honest and the hull is not, and that is the decision rather than a shortcut.
--- A 5" really reaches 0.174 m: motors 0.11 m out on a 220 mm diagonal, plus 0.064 m of blade.
--- It collides at 0.15. Three reasons, in the order they mattered:
---
---  1. This game's own scale is not honest either. A tile is called a metre, but doorways,
---     windows and furniture read smaller than that, so matching real millimetres against PZ
---     metres is false precision - it would make the drone feel fat in a world that is itself
---     drawn tight.
---  2. Nobody ever sees this number. The drone is not shot at, and the picture comes from
---     inside it, so a hull 24 mm narrower than the model is invisible by construction.
---  3. A forgiving hull is what makes flying through gaps feel good. Clipping a blade tip on a
---     door frame and being stopped dead reads as "I crashed into nothing" - and we have spent
---     a month on that complaint from the other causes, which were real and are fixed.
---
--- The ratio is the same for every class, off its real widest part - for Whoop and Cinewhoop
--- that is the duct rather than the blade, so those two are wider than their props.
---
--- What this is NOT is a reason to shrink the model: a drone that looks like a real drone is the
--- point of having one. Only the hull is a game-feel number.
---
--- Predict ignores the key - width changes nothing it reports - so Drone reads it when the
--- build is actually made.
VFPVDebug.builds = {
    -- Two five inch drones, and which one is "the" drone took until the pilot had flown both.
    --
    -- Everything was tuned for a month against thrust to weight four, because that is what his
    -- settings held - while the code's own default said nine and every document repeated it.
    -- Flying the nine he called it unflyable, and he was right twice over: the game cannot
    -- stream the world fast enough to fly through at 157 km/h, and nothing in a looted world
    -- has motors like that.
    --
    -- So four is the drone, and the reason is in the setting rather than in the apology: a
    -- quad built out of a scrapyard - salvaged motors, AA cells taped in rows, steel tube for
    -- arms - is not a modern racer and has no business lifting nine times its own weight. Nine
    -- to one is a machine from before all this, found whole, and it belongs at the far end of
    -- the progression where it can be both a prize and a handful.
    { key = "UI_VFPV_BuildStock",
      spec = "mass=0.65;twr=4;drag=1.0;cells=4;capacity=2200;maxAmps=85;packR=14;maxLean=70;hitRadius=0.15;" },
    -- Tinywhoop on one cell, as the real 65 mm ones fly (DVD 27.11.2026): 30 g with a 300 mAh
    -- 1S pack, about 12 A on a punch and 55 mOhm in the pack and its plug, so a punch sags it to
    -- about 3.5 V. Predict: 30 km/h in angle, four and a half minutes. Drag 0.6: the rotor
    -- drag now goes with the mass (Quad.ROTOR_DRAG_MASS), so the body's is most of what is left.
    --
    -- Then stronger (DVD 09.12.2026: "очень слабый... иногда ему тяги не хватает"): thrust six
    -- times its weight, as a good 1S whoop has, a lean of 60 and drag 0.45 - predict 44 km/h in
    -- angle where it was 30, which is what the small ones really do.
    { key = "UI_VFPV_BuildWhoop",
      spec = "mass=0.03;twr=6;drag=0.45;cells=1;capacity=300;maxAmps=12;packR=55;maxLean=60;hitRadius=0.045;" },
    -- Lifter: drag 2.4 and a lean of 25 degrees, not 1.3 and 40.
    --
    -- At 1.3 it did 112 km/h in a lean, which the pilot called out at once: a 1.4 kg machine on
    -- big props with a cargo frame under it is not a racer. Nothing about it is streamlined -
    -- wide arms, a plate, a load hanging in the airstream - and a heavy drone cannot be thrown
    -- onto its side the way a 650 gram one can without the whole thing wallowing. Predict now
    -- gives 53 km/h in a lean, which is what a real lifter cruises at.
    { key = "UI_VFPV_BuildHeavy",
    -- Drag 2.1 since the rotor drag goes with the mass: the same 53 km/h as at 2.4 before.
    -- It is the Delivery 7" now (DVD 27.11.2026), whose model reaches 0.238 m: 0.21, the same
    -- share of it as the 5"'s 0.15 of 0.174.
      spec = "mass=1.40;twr=4;drag=2.1;cells=6;capacity=4000;maxAmps=90;packR=10;maxLean=25;hitRadius=0.21;" },
    -- Long Range is not here on purpose. It is paused by the pilot: flying a block away from
    -- the character is where the GAME breaks, not where our model does, and until Viewpoint can
    -- carry the view that far a seven inch airframe is a class with nowhere to go. The spec is
    -- kept in ROADMAP.md, one line to bring back:
    --   mass=1.00;twr=4.5;drag=1.2;cells=6;capacity=6000;maxAmps=60;packR=9;maxLean=45;hitRadius=0.20;
}

VFPVDebug.lastBuild = nil
VFPVDebug.note = ""

-- ---------------------------------------------------------------- the collision view

--- What each kind of line means. One colour each, and the same ones the OSD uses for danger.
local KIND = {
    [1] = { 1.00, 0.30, 0.25 },     -- a wall: the game says you cannot get from here to there
    [2] = { 0.35, 0.85, 1.00 },     -- glass: blocked, and breakable if you arrive fast enough
    [3] = { 1.00, 0.85, 0.30 },     -- soft: a fence, an open door, an empty frame - passable
    [4] = { 0.95, 0.45, 1.00 },     -- a staircase surface, at the height the model believes
    [5] = { 0.40, 1.00, 0.45 },     -- the airframe itself, at the size we collide it with
}

--- Draw the frame's shapes over the picture.
---
--- The places come back 0..1 of the frame, worked out in Java with the view and projection
--- matrices Viewpoint hands out - the renderer's own, not a guess at the field of view. So they
--- are scaled by the size of this panel and drawn, and a box around a wall is on that wall.
function VFPVDebug.draw(ui)
    if not VFPVDebug.hitboxes or not VFPVDroneJ or not VFPVDroneJ.debugShapes then return end
    local shapes = VFPVDroneJ.debugShapes()
    if not shapes or shapes == "" then return end

    local w, h = ui.width, ui.height
    local drawn = 0
    for piece in string.gmatch(shapes .. ";", "([^;]*);") do
        if piece ~= "" and drawn < 400 then
            local kind, x1, y1, x2, y2 = string.match(piece,
                    "([^,]*),([^,]*),([^,]*),([^,]*),([^,]*)")
            local c = KIND[tonumber(kind or "") or 0]
            if c and x1 then
                ui:drawLine2(tonumber(x1) * w, tonumber(y1) * h,
                             tonumber(x2) * w, tonumber(y2) * h, 0.9, c[1], c[2], c[3])
                drawn = drawn + 1
            end
        end
    end
end

function VFPVDebug.setHitboxes(on)
    VFPVDebug.hitboxes = on and true or false
    if VFPVDroneJ and VFPVDroneJ.debugOverlay then
        VFPVDroneJ.debugOverlay(VFPVDebug.hitboxes)
    end
end

function VFPVDebug.toggleHitboxes()
    VFPVDebug.setHitboxes(not VFPVDebug.hitboxes)
    return VFPVDebug.hitboxes
end

-- ---------------------------------------------------------------- the bench

--- Build one of the airframes above, and say what the model then makes of it.
function VFPVDebug.build(i)
    local b = VFPVDebug.builds[i]
    if not b or not VFPVDroneJ then return end
    local clamped = VFPVDroneJ.applySpec(b.spec)
    VFPVDebug.lastBuild = i
    VFPVDrone = VFPVDrone or {}
    -- Heavy is the Delivery's and lets its charge go: kept as "Stock", it was never taken off,
    -- and a Kamikaze flown after a Delivery dropped its bomb instead of going off with it
    -- (DVD 06.12.2026). Only the drones there are: the homemade 5" and the cinewhoop had no
    -- item behind them and went (DVD 09.12.2026: "какие-то устаревшие").
    VFPVDrone.flownAs = b.key
    VFPVDebug.setDropper(b.key == "UI_VFPV_BuildHeavy")
    -- Asked rather than worked out here: the screen has no model of its own, and this is the
    -- same call the build page uses.
    local numbers = VFPVDroneJ.predict("")
    VFPVDebug.note = getText(b.key) .. "  " .. (numbers or "")
    if clamped and clamped ~= "" then
        VFPVDebug.note = VFPVDebug.note .. "  clamped=" .. clamped
    end
    return VFPVDebug.note
end

--- Put a drone on the ground at the pilot's feet.
---
--- The first step of "the drone lives in the world": no crafting, no spawn rules, just the item
--- with the real model on it, on the floor, where it can be walked around and looked at. It is
--- also the cheapest possible test of the one thing nobody can answer from the files - whether
--- the game loads an FBX exported from Blender, and at what size.
function VFPVDebug.park()
    local p = getPlayer()
    if not p then return end
    local item = instanceItem("Base.VFPVBleatley")
    if not item then
        VFPVDebug.note = getText("UI_VFPV_DebugParkFailed")
        print("[FPVDrone] park: instanceItem('Base.VFPVBleatley') gave nothing - is the item script loaded?")
        return
    end
    local sq = p:getCurrentSquare()
    if sq then
        sq:AddWorldInventoryItem(item, 0.5, 0.5, 0.0)
    else
        p:getInventory():AddItem(item)
    end
    VFPVDebug.note = getText("UI_VFPV_DebugParked")
end

--- The mod's Lua read again, while the game runs (DVD 27.11.2026: no restart for every change).
--- `build.ps1 -Hot` copies the changed files into the installed mod and swaps the Java in; this
--- reads the Lua. Not in the air, and not VFPV_Thing: it keeps which item is the drone in the air
--- and which one lies connected, and read again it would forget both. VFPV_Hook is what keeps the
--- game's events from being hooked in twice.
--- Each with its folder: Boom, Tape and Craft are shared, and asked for under client they were
--- never found - the reload said "11 of 11" short of three every time (DVD 09.12.2026, the log).
VFPVDebug.RELOAD = { "client/VFPV_Glyphs", "client/VFPV_Net", "client/VFPV_Sound", "client/VFPV_Debug",
                    "client/VFPV_Setup", "client/VFPV_OSD", "shared/VFPV_Boom", "client/VFPV_Wear",
                    "shared/VFPV_Tape", "shared/VFPV_Craft", "client/VFPV_SelfTest" }
function VFPVDebug.reloadLua()
    if VFPVDroneJ.flying() then VFPVDebug.note = getText("UI_VFPV_DebugReloadFlying") return end
    local done, bad = 0, {}
    for _, name in ipairs(VFPVDebug.RELOAD) do
        local rel = "media/lua/" .. name .. ".lua"
        local ok, err = pcall(function() reloadLuaFile(VFPVDroneJ.luaPath(rel)) end)
        if ok then done = done + 1 else bad[#bad + 1] = name .. ": " .. tostring(err) end
    end
    VFPVDebug.note = getText("UI_VFPV_DebugReloaded", done, #VFPVDebug.RELOAD)
    print("[FPVDrone] Lua read again: " .. done .. " of " .. #VFPVDebug.RELOAD
          .. (#bad > 0 and (" - " .. table.concat(bad, "; ")) or ""))
end

--- A proving ground where the character stands (DVD 27.11.2026): every drone on the floor in a
--- row, every charge and tape beside them, the gear in the bag, and a car a few squares off -
--- everything there is to try, in one press, instead of an hour of looting.
VFPVDebug.GROUND = { "Base.VFPVBleatley", "Base.VFPVTablas", "Base.VFPVPillBody", "Base.VFPVDelivery7" }

--- One drone of the pilot's choosing into the bag, ready to fly (DVD 09.12.2026: "каждого дрона
--- отдельно себе в инвентарь"), rather than the whole box "give" hands over.
function VFPVDebug.giveDrone(i, floor)
    local t = VFPVDebug.GROUND[i]
    if t then VFPVDebug.give(t, floor) end
end

--- One thing, into the bag or onto the floor at the character's feet (DVD 18.12.2026: "куда
--- выдать"). On the floor a drone is a drone lying there, to be picked up or flown from there.
function VFPVDebug.give(t, floor, n)
    local p = getPlayer()
    if not p then return end
    local sq = floor and p:getCurrentSquare()
    for _ = 1, n or 1 do
        if sq then
            local it = instanceItem(t)
            if it then sq:AddWorldInventoryItem(it, 0.5, 0.5, 0) end
        else
            p:getInventory():AddItem(t)
        end
    end
    VFPVDebug.note = getText("UI_VFPV_GiveDone", getItemNameFromFullType(t) .. ((n or 1) > 1 and (" x" .. n) or ""),
                             getText(sq and "UI_VFPV_GiveFloor" or "UI_VFPV_GiveBag"))
end

--- Electricity, up or down a level: the crafts ask for 1, 3 and 5, and the testers have no
--- debug skills window to set it with.
function VFPVDebug.skill(step)
    local p = getPlayer()
    if not p then return end
    local perk = Perks.Electricity
    if step > 0 and p:getPerkLevel(perk) < 10 then p:LevelPerk(perk)
    elseif step < 0 and p:getPerkLevel(perk) > 0 then p:LoseLevel(perk) end
    p:getXp():setXPToLevel(perk, p:getPerkLevel(perk))
    if SyncXp then SyncXp(p) end
end
function VFPVDebug.provingGround()
    local p = getPlayer()
    local here = p and p:getCurrentSquare()
    if not here then return end
    local x, y, z = here:getX(), here:getY(), here:getZ()
    local put = 0
    local function lay(t, dx, dy)
        local sq = getCell():getGridSquare(x + dx, y + dy, z)
        local it = sq and instanceItem(t)
        if it then sq:AddWorldInventoryItem(it, 0.5, 0.5, 0) put = put + 1 end
    end
    for i, t in ipairs(VFPVDebug.GROUND) do lay(t, i, 0) end
    for i, t in ipairs(VFPVTape and VFPVTape.KINDS or {}) do lay(t, i, 1) end
    lay("Base.DuctTape", 1, 2)
    lay("Base.DuctTape", 2, 2)
    VFPVWear.giveAll()
    local car = pcall(function()
        addVehicleDebug("Base.CarNormal", IsoDirections.E, nil, getCell():getGridSquare(x + 2, y - 5, z))
    end)
    VFPVDebug.note = getText("UI_VFPV_DebugGround", put) .. (car and "" or " (" .. getText("UI_VFPV_DebugNoCar") .. ")")
end

--- Sweep up the models. The bench can put one down as often as it is pressed, and a landing puts
--- one down too, so there is no "the" model to remove - there is however many are lying there.
function VFPVDebug.unpark()
    local n = VFPVDrone.sweep(12)
    VFPVDebug.note = getText("UI_VFPV_DebugUnparked", n)
end

--- Stand and look at the drone flying, instead of looking out of it.
function VFPVDebug.watchToggle()
    VFPVDebug.watching = not VFPVDebug.watching
    VFPVDroneJ.watch(VFPVDebug.watching)
end

--- Which one, going round them all.
VFPVDebug.kind = 1
function VFPVDebug.nextKind()
    VFPVDebug.kind = VFPVDebug.kind % 9 + 1
    VFPVDroneJ.choosePayload(VFPVDebug.kind)
end

--- A new drone with a bomb on it, as often as it is asked for. Not the pilot's own: the one in
--- the bag stays there.
function VFPVDebug.bomber()
    if VFPVDroneJ.flying() then
        VFPVDebug.note = getText("UI_VFPV_DebugBomberFlying")
        return
    end
    VFPVDebug.bombing = true
    VFPVDroneJ.choosePayload(VFPVDebug.kind)
    VFPVDroneJ.bomber()
    if VFPVSetup and VFPVSetup.instance and VFPVDroneJ.flying() then VFPVSetup.toggle() end
end

--- A pack that never runs down, for testing without landing.
--- A Lifter lets its Payload go, everything else goes off with it.
function VFPVDebug.setDropper(on)
    VFPVDebug.dropper = on
    VFPVDroneJ.dropper(on)
end

function VFPVDebug.endlessToggle()
    VFPVDebug.endless = not VFPVDebug.endless
    VFPVDroneJ.endlessPack(VFPVDebug.endless)
end

--- The game's own ghost: zombies do not see the pilot and do not bite, but they still go to a
--- sound. A cheat menu's invisibility makes them useless instead, and useless ones hear nothing.
function VFPVDebug.ghost()
    local p = getPlayer()
    return p and p:isGhostMode() or false
end

function VFPVDebug.ghostToggle()
    local p = getPlayer()
    if p then p:setGhostMode(not p:isGhostMode()) end
end

function VFPVDebug.freshPack()
    if VFPVDroneJ and VFPVDroneJ.freshPack then VFPVDroneJ.freshPack() end
    VFPVDebug.note = getText("UI_VFPV_DebugPackDone")
end

function VFPVDebug.uncrash()
    if VFPVDroneJ and VFPVDroneJ.uncrash then VFPVDroneJ.uncrash() end
    VFPVDebug.note = getText("UI_VFPV_DebugUncrashDone")
end

-- ---------------------------------------------------------------- marks on the map

local function marksPath() return MARKS_FILE end

function VFPVDebug.loadMarks()
    local r = getFileReader(marksPath(), true)
    if not r then return end
    local line = r:readLine()
    while line do
        local n, x, y, z = string.match(line, "mark(%d)=([^,]*),([^,]*),([^,]*)")
        if n then
            VFPVDebug.marks[tonumber(n)] =
                    { x = tonumber(x) or 0, y = tonumber(y) or 0, z = tonumber(z) or 0 }
        end
        line = r:readLine()
    end
    r:close()
end

function VFPVDebug.saveMarks()
    local w = getFileWriter(marksPath(), true, false)
    if not w then return end
    for i = 1, 4 do
        local m = VFPVDebug.marks[i]
        if m then
            w:write("mark" .. i .. "=" .. m.x .. "," .. m.y .. "," .. m.z .. "\n")
        end
    end
    w:close()
end

function VFPVDebug.mark(i)
    local p = getPlayer()
    if not p then return end
    VFPVDebug.marks[i] = { x = p:getX(), y = p:getY(), z = p:getZ() }
    VFPVDebug.saveMarks()
    VFPVDebug.note = getText("UI_VFPV_DebugMarked", i)
end

--- Jump to a mark, on the ground only.
---
--- Not in the air, and the refusal is the point rather than caution: the drone's whole position
--- is kept relative to where it took off, so moving the pilot mid-flight would leave the model
--- flying around a launch point that is no longer anywhere near him. Land first.
function VFPVDebug.goMark(i)
    local m = VFPVDebug.marks[i]
    if not m then return end
    if VFPVDroneJ and VFPVDroneJ.flying and VFPVDroneJ.flying() then
        VFPVDebug.note = getText("UI_VFPV_DebugLandFirst")
        return
    end
    local p = getPlayer()
    if not p then return end
    p:setX(m.x)
    p:setY(m.y)
    p:setZ(m.z)
    p:setLx(m.x)
    p:setLy(m.y)
    p:setLz(m.z)
    VFPVDebug.note = getText("UI_VFPV_DebugJumped", i)
end

-- ---------------------------------------------------------------- weather on a button

--- The seasons, the snow and the storms, as the game itself keeps them.
---
--- Months are counted from zero in this game - its own erosion debug wraps at twelve - so
--- January is 0 and July is 6. Winter is December to February, and January is the deepest of it,
--- which is why that is the one the button picks. The season follows the date rather than the
--- other way round, so setting the month is what lasts; triggering a blizzard is for right now.
--- On a server none of this works: the date belongs to the server.
function VFPVDebug.weather(what)
    local climate = getClimateManager()
    local time = getGameTime()
    local ok = pcall(function()
        if what == "winter" then
            if time then time:setMonth(0) end
            if climate then climate:setPrecipitationIsSnow(true) end
        elseif what == "summer" then
            if time then time:setMonth(6) end
            if climate then climate:setPrecipitationIsSnow(false) end
        elseif what == "snow" then
            if climate then
                climate:setPrecipitationIsSnow(true)
                climate:transmitTriggerBlizzard(1.0)
            end
        elseif what == "storm" then
            if climate then climate:triggerWinterIsComingStorm() end
        end
    end)
    VFPVDebug.note = getText(ok and "UI_VFPV_DebugWeatherDone" or "UI_VFPV_DebugWeatherFailed")
end

VFPVDebug.loadMarks()
