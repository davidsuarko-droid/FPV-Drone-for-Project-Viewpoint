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

FPVDebug = FPVDebug or {}

FPVDebug.hitboxes = false

--- Where a fault happened, so the next try starts there instead of after a walk.
--- Kept at the transmitter, like the calibration: a mark is about the map, not about one save.
FPVDebug.marks = {}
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
FPVDebug.builds = {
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
    { key = "UI_FPV_BuildStock",
      spec = "mass=0.65;twr=4;drag=1.0;cells=4;capacity=1300;maxAmps=85;packR=14;maxLean=55;hitRadius=0.15;" },
    { key = "UI_FPV_BuildJunk",
      spec = "mass=0.55;twr=2.6;drag=1.4;cells=3;capacity=1100;maxAmps=40;packR=42;maxLean=45;hitRadius=0.15;" },
    -- Tinywhoop on one cell, as the real 65 mm ones fly (DVD 27.11.2026): 30 g with a 300 mAh
    -- 1S pack, about 12 A on a punch and 55 mOhm in the pack and its plug, so a punch sags it to
    -- about 3.5 V. Predict: 30 km/h in angle, four and a half minutes. Drag 0.6: the rotor
    -- drag now goes with the mass (Quad.ROTOR_DRAG_MASS), so the body's is most of what is left.
    { key = "UI_FPV_BuildWhoop",
      spec = "mass=0.03;twr=4;drag=0.6;cells=1;capacity=300;maxAmps=12;packR=55;maxLean=50;hitRadius=0.08;" },
    -- Lifter: drag 2.4 and a lean of 25 degrees, not 1.3 and 40.
    --
    -- At 1.3 it did 112 km/h in a lean, which the pilot called out at once: a 1.4 kg machine on
    -- big props with a cargo frame under it is not a racer. Nothing about it is streamlined -
    -- wide arms, a plate, a load hanging in the airstream - and a heavy drone cannot be thrown
    -- onto its side the way a 650 gram one can without the whole thing wallowing. Predict now
    -- gives 53 km/h in a lean, which is what a real lifter cruises at.
    --
    -- Cinewhoop: three inches in ducts. The ducts cost drag and the mass is mostly guards, so
    -- it is slow and short of thrust - which is the point of it on the bench, because a class
    -- that cannot outrun anything has to be flown through gaps instead.
    { key = "UI_FPV_BuildRacer",
      spec = "mass=0.30;twr=3.5;drag=1.3;cells=4;capacity=850;maxAmps=35;packR=25;maxLean=45;hitRadius=0.12;" },
    { key = "UI_FPV_BuildHeavy",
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

FPVDebug.lastBuild = nil
FPVDebug.note = ""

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
function FPVDebug.draw(ui)
    if not FPVDebug.hitboxes or not FPVDroneJ or not FPVDroneJ.debugShapes then return end
    local shapes = FPVDroneJ.debugShapes()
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

function FPVDebug.setHitboxes(on)
    FPVDebug.hitboxes = on and true or false
    if FPVDroneJ and FPVDroneJ.debugOverlay then
        FPVDroneJ.debugOverlay(FPVDebug.hitboxes)
    end
end

function FPVDebug.toggleHitboxes()
    FPVDebug.setHitboxes(not FPVDebug.hitboxes)
    return FPVDebug.hitboxes
end

-- ---------------------------------------------------------------- the bench

--- Build one of the airframes above, and say what the model then makes of it.
function FPVDebug.build(i)
    local b = FPVDebug.builds[i]
    if not b or not FPVDroneJ then return end
    local clamped = FPVDroneJ.applySpec(b.spec)
    FPVDebug.lastBuild = i
    FPVDrone = FPVDrone or {}
    -- Junk is a 5" too, so a 5" after it keeps it. Heavy is the Delivery's and lets its charge go:
    -- kept as "Stock", it was never taken off, and a Kamikaze flown after a Delivery dropped its
    -- bomb instead of going off with it (DVD 06.12.2026).
    FPVDrone.flownAs = b.key == "UI_FPV_BuildJunk" and "UI_FPV_BuildStock" or b.key
    FPVDebug.setDropper(b.key == "UI_FPV_BuildHeavy")
    -- Asked rather than worked out here: the screen has no model of its own, and this is the
    -- same call the build page uses.
    local numbers = FPVDroneJ.predict("")
    FPVDebug.note = getText(b.key) .. "  " .. (numbers or "")
    if clamped and clamped ~= "" then
        FPVDebug.note = FPVDebug.note .. "  clamped=" .. clamped
    end
    return FPVDebug.note
end

--- Put a drone on the ground at the pilot's feet.
---
--- The first step of "the drone lives in the world": no crafting, no spawn rules, just the item
--- with the real model on it, on the floor, where it can be walked around and looked at. It is
--- also the cheapest possible test of the one thing nobody can answer from the files - whether
--- the game loads an FBX exported from Blender, and at what size.
function FPVDebug.park()
    local p = getPlayer()
    if not p then return end
    local item = instanceItem("Base.FPVBleatley")
    if not item then
        FPVDebug.note = getText("UI_FPV_DebugParkFailed")
        print("[FPVDrone] park: instanceItem('Base.FPVBleatley') gave nothing - is the item script loaded?")
        return
    end
    local sq = p:getCurrentSquare()
    if sq then
        sq:AddWorldInventoryItem(item, 0.5, 0.5, 0.0)
    else
        p:getInventory():AddItem(item)
    end
    FPVDebug.note = getText("UI_FPV_DebugParked")
end

--- The mod's Lua read again, while the game runs (DVD 27.11.2026: no restart for every change).
--- `build.ps1 -Hot` copies the changed files into the installed mod and swaps the Java in; this
--- reads the Lua. Not in the air, and not FPV_Thing: it keeps which item is the drone in the air
--- and which one lies connected, and read again it would forget both. FPV_Hook is what keeps the
--- game's events from being hooked in twice.
FPVDebug.RELOAD = { "FPV_Glyphs", "FPV_Net", "FPV_Sound", "FPV_Debug", "FPV_Setup", "FPV_OSD", "FPV_Boom",
                    "FPV_Wear", "FPV_Tape", "FPV_Craft", "FPV_SelfTest" }
function FPVDebug.reloadLua()
    if FPVDroneJ.flying() then FPVDebug.note = getText("UI_FPV_DebugReloadFlying") return end
    local done, bad = 0, {}
    for _, name in ipairs(FPVDebug.RELOAD) do
        local rel = "media/lua/client/" .. name .. ".lua"
        local ok, err = pcall(function() reloadLuaFile(FPVDroneJ.luaPath(rel)) end)
        if ok then done = done + 1 else bad[#bad + 1] = name .. ": " .. tostring(err) end
    end
    FPVDebug.note = getText("UI_FPV_DebugReloaded", done, #FPVDebug.RELOAD)
    print("[FPVDrone] Lua read again: " .. done .. " of " .. #FPVDebug.RELOAD
          .. (#bad > 0 and (" - " .. table.concat(bad, "; ")) or ""))
end

--- A proving ground where the character stands (DVD 27.11.2026): every drone on the floor in a
--- row, every charge and tape beside them, the gear in the bag, and a car a few squares off -
--- everything there is to try, in one press, instead of an hour of looting.
FPVDebug.GROUND = { "Base.FPVBleatley", "Base.FPVTablas", "Base.FPVPillBody", "Base.FPVDelivery7" }
function FPVDebug.provingGround()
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
    for i, t in ipairs(FPVDebug.GROUND) do lay(t, i, 0) end
    for i, t in ipairs(FPVTape and FPVTape.KINDS or {}) do lay(t, i, 1) end
    lay("Base.DuctTape", 1, 2)
    lay("Base.DuctTape", 2, 2)
    FPVWear.giveAll()
    local car = pcall(function()
        addVehicleDebug("Base.CarNormal", IsoDirections.E, nil, getCell():getGridSquare(x + 2, y - 5, z))
    end)
    FPVDebug.note = getText("UI_FPV_DebugGround", put) .. (car and "" or " (" .. getText("UI_FPV_DebugNoCar") .. ")")
end

--- Sweep up the models. The bench can put one down as often as it is pressed, and a landing puts
--- one down too, so there is no "the" model to remove - there is however many are lying there.
function FPVDebug.unpark()
    local n = FPVDrone.sweep(12)
    FPVDebug.note = getText("UI_FPV_DebugUnparked", n)
end

--- Stand and look at the drone flying, instead of looking out of it.
function FPVDebug.watchToggle()
    FPVDebug.watching = not FPVDebug.watching
    FPVDroneJ.watch(FPVDebug.watching)
end

--- Which one, going round them all.
FPVDebug.kind = 1
function FPVDebug.nextKind()
    FPVDebug.kind = FPVDebug.kind % 9 + 1
    FPVDroneJ.choosePayload(FPVDebug.kind)
end

--- A new drone with a bomb on it, as often as it is asked for. Not the pilot's own: the one in
--- the bag stays there.
function FPVDebug.bomber()
    if FPVDroneJ.flying() then
        FPVDebug.note = getText("UI_FPV_DebugBomberFlying")
        return
    end
    FPVDebug.bombing = true
    FPVDroneJ.choosePayload(FPVDebug.kind)
    FPVDroneJ.bomber()
    if FPVSetup and FPVSetup.instance and FPVDroneJ.flying() then FPVSetup.toggle() end
end

--- A pack that never runs down, for testing without landing.
--- A Lifter lets its Payload go, everything else goes off with it.
function FPVDebug.setDropper(on)
    FPVDebug.dropper = on
    FPVDroneJ.dropper(on)
end

function FPVDebug.endlessToggle()
    FPVDebug.endless = not FPVDebug.endless
    FPVDroneJ.endlessPack(FPVDebug.endless)
end

--- The game's own ghost: zombies do not see the pilot and do not bite, but they still go to a
--- sound. A cheat menu's invisibility makes them useless instead, and useless ones hear nothing.
function FPVDebug.ghost()
    local p = getPlayer()
    return p and p:isGhostMode() or false
end

function FPVDebug.ghostToggle()
    local p = getPlayer()
    if p then p:setGhostMode(not p:isGhostMode()) end
end

function FPVDebug.freshPack()
    if FPVDroneJ and FPVDroneJ.freshPack then FPVDroneJ.freshPack() end
    FPVDebug.note = getText("UI_FPV_DebugPackDone")
end

function FPVDebug.uncrash()
    if FPVDroneJ and FPVDroneJ.uncrash then FPVDroneJ.uncrash() end
    FPVDebug.note = getText("UI_FPV_DebugUncrashDone")
end

-- ---------------------------------------------------------------- marks on the map

local function marksPath() return MARKS_FILE end

function FPVDebug.loadMarks()
    local r = getFileReader(marksPath(), true)
    if not r then return end
    local line = r:readLine()
    while line do
        local n, x, y, z = string.match(line, "mark(%d)=([^,]*),([^,]*),([^,]*)")
        if n then
            FPVDebug.marks[tonumber(n)] =
                    { x = tonumber(x) or 0, y = tonumber(y) or 0, z = tonumber(z) or 0 }
        end
        line = r:readLine()
    end
    r:close()
end

function FPVDebug.saveMarks()
    local w = getFileWriter(marksPath(), true, false)
    if not w then return end
    for i = 1, 4 do
        local m = FPVDebug.marks[i]
        if m then
            w:write("mark" .. i .. "=" .. m.x .. "," .. m.y .. "," .. m.z .. "\n")
        end
    end
    w:close()
end

function FPVDebug.mark(i)
    local p = getPlayer()
    if not p then return end
    FPVDebug.marks[i] = { x = p:getX(), y = p:getY(), z = p:getZ() }
    FPVDebug.saveMarks()
    FPVDebug.note = getText("UI_FPV_DebugMarked", i)
end

--- Jump to a mark, on the ground only.
---
--- Not in the air, and the refusal is the point rather than caution: the drone's whole position
--- is kept relative to where it took off, so moving the pilot mid-flight would leave the model
--- flying around a launch point that is no longer anywhere near him. Land first.
function FPVDebug.goMark(i)
    local m = FPVDebug.marks[i]
    if not m then return end
    if FPVDroneJ and FPVDroneJ.flying and FPVDroneJ.flying() then
        FPVDebug.note = getText("UI_FPV_DebugLandFirst")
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
    FPVDebug.note = getText("UI_FPV_DebugJumped", i)
end

-- ---------------------------------------------------------------- weather on a button

--- The seasons, the snow and the storms, as the game itself keeps them.
---
--- Months are counted from zero in this game - its own erosion debug wraps at twelve - so
--- January is 0 and July is 6. Winter is December to February, and January is the deepest of it,
--- which is why that is the one the button picks. The season follows the date rather than the
--- other way round, so setting the month is what lasts; triggering a blizzard is for right now.
--- On a server none of this works: the date belongs to the server.
function FPVDebug.weather(what)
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
    FPVDebug.note = getText(ok and "UI_FPV_DebugWeatherDone" or "UI_FPV_DebugWeatherFailed")
end

FPVDebug.loadMarks()
