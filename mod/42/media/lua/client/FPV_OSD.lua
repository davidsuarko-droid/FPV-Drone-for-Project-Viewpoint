--[[ FPV Drone: the goggles.

     The flight model, the transmitter and the camera live in Java (FPVDroneJ, exposed by
     ZombieBuddy). This file is only what the pilot sees and presses: the OSD, the keys, the
     calibration bars, and the prop noise - which is pushed from here because the game thread
     owns the world and this is the thread Lua runs on.

     Keys are the three at the top of this file; change them and restart.
]]

local KEY_LAUNCH    = Keyboard.KEY_F8     -- put the drone down / pick it up
-- No arm key: the throttle held at the bottom arms it, from a radio or from the keyboard, and
-- F6 is what Rax's cheat menu opens with.
local KEY_MODE      = Keyboard.KEY_F7     -- acro / angle, for radios with no spare switch
local KEY_CALIBRATE = Keyboard.KEY_F10    -- окно настройки аппаратуры

local THROTTLE_RATE = 1.6                 -- per second, when flying on the keyboard

local osd
local kbThrottle = 0
local noiseTimer = 0

-- ---------------------------------------------------------------- telemetry

local T = {}          -- parsed telemetry, by name
local FIELDS = {
    "flying", "armed", "crashed", "angle", "alt", "vspd", "kph", "roll", "pitch", "yaw",
    "thr", "volts", "mah", "soc", "amps", "tempC", "wet", "restV", "cells", "capacity",
    "sig", "time", "dist", "wind", "wx", "wy", "wlevel",
    "drift", "sRoll", "sPitch", "sYaw", "radio",
}

--- Split on commas. The pattern always eats the comma, so every step moves forward: a pattern
--- that can match nothing ("[^,]*" on its own) spins forever in the game's Lua instead of
--- stopping at the end of the string, and a spinning render call freezes the whole game.
local function splitCommas(line, limit)
    local parts, n = {}, 0
    for part in string.gmatch(line .. ",", "([^,]*),") do
        n = n + 1
        parts[n] = part
        if limit and n >= limit then break end
    end
    return parts, n
end

local function readTelemetry()
    if not FPVDroneJ then return false end
    local line = FPVDroneJ.telemetry()
    if not line or line == "" then return false end
    local parts = splitCommas(line, #FIELDS + 1)
    for i = 1, #FIELDS do
        T[FIELDS[i]] = tonumber(parts[i]) or 0
    end
    T.status = parts[#FIELDS + 1] or ""
    return T.flying == 1
end

-- The voltage a pilot flies by, smoothed.
--
-- What a pack reads under a punch is not what it has left: with the motors pulling eighty amps
-- the same pack shows a volt a cell less than it does a moment later, and a warning that follows
-- that swing cries wolf on every climb. Real goggles ease the number for exactly this reason, so
-- this follows the live reading slowly and the warnings read the eased one. The live figure is
-- still shown, because watching it dive under throttle is how you learn a pack is tired.
local eased = nil
local function easedCell(volts, cells)
    local now = volts / math.max(1, cells)
    eased = eased and (eased + (now - eased) * 0.02) or now
    return eased
end

-- ---------------------------------------------------------------- the OSD

FPVOsd = ISPanel:derive("FPVOsd")

function FPVOsd:new()
    local o = ISPanel.new(self, 0, 0, getCore():getScreenWidth(), getCore():getScreenHeight())
    o.backgroundColor = { r = 0, g = 0, b = 0, a = 0 }
    o.borderColor = { r = 0, g = 0, b = 0, a = 0 }
    o.moveWithMouse = false
    return o
end

function FPVOsd:isMouseOver() return false end
function FPVOsd:onMouseDown() return false end

-- Betaflight green, and red when something is wrong.
--- White, with red kept for things that are wrong.
---
--- Green is the colour of a cheap display, not of a good one. Every flight controller draws
--- white because white is the only colour that holds against everything a camera points at -
--- sky, snow, sunlit concrete, grass - and because a screen with one colour on it lets red
--- mean something. Green on grass is a word you have to look for twice.
local function tint(bad) if bad then return 1, 0.33, 0.27 else return 1, 1, 1 end end

function FPVOsd:text(s, x, y, bad, font)
    local r, g, b = tint(bad)
    self:drawText(s, x, y, r, g, b, 0.95, font or UIFont.Small)
end

function FPVOsd:textRight(s, x, y, bad, font)
    local r, g, b = tint(bad)
    self:drawTextRight(s, x, y, r, g, b, 0.95, font or UIFont.Small)
end

function FPVOsd:bar(x, y, w, h, fill, bad)
    local r, g, b = tint(bad)
    self:drawRect(x, y, w, h, 0.25, 0, 0, 0)
    self:drawRect(x, y, math.max(0, math.min(1, fill)) * w, h, 0.8, r, g, b)
    self:drawRectBorder(x, y, w, h, 0.5, r, g, b)
end

--- The artificial horizon: a tilted line, so it is drawn as a row of short pieces.
function FPVOsd:horizon(cx, cy, roll, pitch, pxPerDeg)
    local rad = -math.rad(roll)
    local dx, dy = math.cos(rad), math.sin(rad)
    local drop = pitch * pxPerDeg
    local r, g, b = tint(false)
    local halfLen, gap, piece = 230, 34, 11
    for d = -halfLen, halfLen, piece + 3 do
        if math.abs(d) > gap then
            local x = cx + dx * d
            local y = cy + dy * d + drop
            self:drawRect(x, y, piece, 2, 0.85, r, g, b)
        end
    end
    -- the little aircraft in the middle, which never moves, and a crosshair through it
    self:drawRect(cx - 26, cy - 1, 16, 2, 0.95, r, g, b)
    self:drawRect(cx + 10, cy - 1, 16, 2, 0.95, r, g, b)
    self:drawRect(cx - 7, cy - 1, 14, 2, 0.7, r, g, b)
    self:drawRect(cx - 1, cy - 7, 2, 14, 0.7, r, g, b)
    self:drawRect(cx - 1, cy - 1, 2, 2, 0.95, r, g, b)
end

--- The two stick boxes a simulator shows: left is throttle and yaw, right is pitch and roll.
function FPVOsd:sticks(cx, y)
    local size, gap = 110, 34
    local r, g, b = tint(false)
    local left = cx - size - gap / 2
    local right = cx + gap / 2
    for i, box in ipairs({ left, right }) do
        self:drawRect(box, y, size, size, 0.25, 0, 0, 0)
        self:drawRectBorder(box, y, size, size, 0.6, r, g, b)
        self:drawRect(box + size / 2 - 1, y + size / 2 - 1, 2, 2, 0.4, r, g, b)
        local sx, sy
        if i == 1 then
            sx = T.sYaw or 0
            sy = 1 - 2 * ((T.thr or 0) / 100)        -- throttle up means the dot goes up
        else
            sx = T.sRoll or 0
            -- The box shows the stick itself, not what the drone does with it: pushed away from
            -- you the dot goes up, the way it looks on the radio in your hands.
            sy = -(T.sPitch or 0)
        end
        local px = box + size / 2 + math.max(-1, math.min(1, sx)) * (size / 2 - 5)
        local py = y + size / 2 + math.max(-1, math.min(1, sy)) * (size / 2 - 5)
        self:drawRect(px - 3, py - 3, 6, 6, 0.95, r, g, b)
    end
end

function FPVOsd:calibration()
    local line = FPVDroneJ.channels()
    if not line or line == "" then return end
    local parts = splitCommas(line, 40)
    local name, count, stage, left = parts[1] or "?", tonumber(parts[2]) or 0,
                                     tonumber(parts[3]) or 0, tonumber(parts[4]) or 0
    if count > 16 then count = 16 end
    local x, y = 40, 90
    self:drawRect(x - 12, y - 12, 420, 60 + count * 18, 0.6, 0, 0, 0)
    self:text("TRANSMITTER: " .. tostring(name), x, y, not FPVDroneJ.ready())
    y = y + 18
    if stage == 1 then
        self:text("centre every stick, throttle down ... " .. left .. "s", x, y, true)
    elseif stage == 2 then
        self:text("sweep every stick and switch to both ends ... " .. left .. "s", x, y, true)
    else
        self:text("channels (F10 to calibrate)", x, y)
    end
    y = y + 20
    for i = 1, count do
        local v = tonumber(parts[4 + i]) or 0
        self:text("ch" .. i, x, y)
        self:bar(x + 44, y + 3, 260, 10, (v + 1) / 2, false)
        self:textRight(string.format("%+.2f", v), x + 380, y)
        y = y + 18
    end
    -- Switches usually arrive as buttons, so they get shown too: flip one and watch which lights.
    local bits = parts[5 + count]
    if bits and bits ~= "" then
        self:text("buttons", x, y)
        for i = 1, #bits do
            local on = string.sub(bits, i, i) == "1"
            local bx = x + 44 + (i - 1) * 22
            self:bar(bx, y + 3, 18, 10, on and 1 or 0, false)
            self:textRight(tostring(i), bx + 16, y + 14)
        end
    end
end

function FPVOsd:render()
    if not FPVDroneJ then return end
    local flying = readTelemetry()
    -- The channel panel used to open by itself in the corner whenever the mod was on. Setting
    -- the radio up lives in its own window now (F10), so it has no business on the flying
    -- screen - and the corner it took is the corner the game keeps its own things in.
    if not flying then return end

    local w, h = self.width, self.height
    local cx, cy = w / 2, h / 2
    local lowBattery = T.soc < 25
    local noSignal = T.sig < 25

    self:horizon(cx, cy, T.roll, T.pitch, h / 110)

    -- Everything inside a box around the middle of the screen.
    --
    -- A pilot cannot look away: the drone keeps flying while the eyes travel to a corner and
    -- back. So nothing is pinned to the edges - the readings sit a fixed distance either side
    -- of the crosshair, well inside where the eye already is. This is why every real set is
    -- laid out tight like this, and it is the single biggest difference between a screen that
    -- can be flown by and one that merely reports.
    local inner = math.min(w, h) * 0.30
    local leftX, rightX = cx - inner, cx + inner
    -- Sized from the screen, not in fixed pixels: the same numbers that read well on a small
    -- window vanish on a large one, and a pilot is looking at this from across a room as often
    -- as from a desk. Roughly a fortieth of the height for a reading, half as much again for
    -- the ones that are glanced at rather than read.
    local small = math.max(14, math.floor(h / 40))
    local mid = math.floor(small * 1.35)
    local big = math.floor(small * 2.0)
    local glyphs = FPVGlyph and FPVGlyph.ready()

    local function put(text, x, y, size, bad)
        if glyphs then
            local r, g, b = tint(bad)
            FPVGlyph.draw(self, text, x, y, size, r, g, b, 0.95)
        else
            self:text(text, x, y, bad)
        end
    end
    local function putRight(text, x, y, size, bad)
        if glyphs then
            local r, g, b = tint(bad)
            FPVGlyph.drawRight(self, text, x, y, size, r, g, b, 0.95)
        else
            self:textRight(text, x, y, bad)
        end
    end

    -- top of the box: what mode it is in, and how the link is holding up
    local modeName = T.angle == 2 and "3D" or (T.angle == 1 and "ANGLE" or "ACRO")
    local mode = T.crashed == 1 and "CRASHED" or (T.armed == 1 and modeName or "DISARMED")
    put(mode, leftX, cy - 190, mid, T.crashed == 1 or T.armed == 0)
    putRight(string.format("RSSI %d%%", math.floor(T.sig)), rightX, cy - 190, small, noSignal)
    self:bar(rightX - 100, cy - 166, 100, 8, T.sig / 100, noSignal)
    if noSignal then
        local lost = T.sig <= 0 and "NO SIGNAL" or "SIGNAL WEAK"
        put(lost, cx - (glyphs and FPVGlyph.width(lost, mid) / 2 or 50), cy - 130, mid, true)
    end

    -- left of the crosshair: how high, how far, what the air is doing
    local ly = cy - 110
    local function line(text, bad)
        put(text, leftX, ly, small, bad)
        ly = ly + small + 6
    end
    -- Three readings, and the rest only when it has something to say.
    --
    -- A screen with everything on it is a screen nothing is read from: the eye has to search,
    -- and searching is the one thing it cannot do while flying. So height, distance home and
    -- the wind stand permanently, and climb rate, air temperature, water and drift appear when
    -- they matter and leave when they do not. A line that is always there stops being noticed;
    -- a line that turns up is noticed at once.
    line(string.format("ALT %.0fM", T.alt))
    line(string.format("HOME %.0fM", T.dist))
    line(string.format("WIND %.0f", T.wind or 0), (T.wind or 0) > 25)
    if math.abs(T.vspd or 0) > 1.5 then line(string.format("VSI %+.1f", T.vspd)) end
    if (T.tempC or 20) < 6 or (T.tempC or 20) > 32 then
        line(string.format("AIR %+.0fC", T.tempC or 20), (T.tempC or 20) < 2)
    end
    if (T.wet or 0) > 20 then line(string.format("WET %.0f%%", T.wet), (T.wet or 0) > 55) end
    if math.abs(T.drift or 0) > 15 then
        line(string.format("DRIFT %+.0f", T.drift), math.abs(T.drift) > 60)
    end

    -- right of the crosshair: speed, and the pack standing beside it
    local cells = math.max(1, T.cells or 4)
    local cell = easedCell(T.restV or T.volts, cells)
    local tired = cell <= 3.5
    local spent = cell <= 3.3

    putRight(string.format("%d", math.floor(T.kph + 0.5)), rightX, cy - 110, big)
    putRight("KM/H", rightX, cy - 110 + big + 2, small - 3)

    -- The pack, standing up the way a battery is drawn everywhere else.
    --
    -- Two readings in one: the blocks follow the pack **under load**, so a punch visibly eats
    -- one or two and they come back as the motors ease - which is what a pack really does and
    -- what makes a heavy throttle feel expensive. The line across is where the pack rests,
    -- that is, what is actually left. Nothing cuts out when the blocks dip; it is that line
    -- creeping down which ends the flight.
    local BLOCKS = 6
    local bw, bh, gap = 46, 18, 4
    local gx = rightX - bw
    local gy = cy - 20
    local tall = BLOCKS * (bh + gap) - gap

    local function level(v)
        return math.max(0, math.min(1, (v / cells - 3.3) / (4.2 - 3.3)))
    end
    local nowFill, restFill = level(T.volts), level(T.restV or T.volts)

    self:drawRect(gx + bw / 2 - 7, gy - 7, 14, 5, 0.8, 1, 1, 1)          -- the nub on top
    self:drawRect(gx - 4, gy - 4, bw + 8, tall + 8, 0.35, 0, 0, 0)
    -- Coloured by where the pack stands, not by which block it is: a gauge with red blocks
    -- painted in at the bottom of a full battery reads as a warning that is always on.
    local pr, pg, pb = tint(restFill <= 0.3)
    for i = 0, BLOCKS - 1 do
        local share = (BLOCKS - i) / BLOCKS                              -- top block is the last
        local y = gy + i * (bh + gap)
        self:drawRect(gx, y, bw, bh, nowFill >= share - 0.5 / BLOCKS and 0.85 or 0.12,
                pr, pg, pb)
    end
    self:drawRect(gx - 6, gy + (1 - restFill) * tall - 1, bw + 12, 3, 0.9, 1, 1, 1)

    putRight(string.format("%.2fV", cell), rightX, gy + tall + 10, mid, tired)
    putRight(string.format("%dMAH", math.floor(T.mah)), rightX, gy + tall + 12 + mid, small)

    -- Water in the motors says so before it ends the flight.
    if (T.wet or 0) > 55 and (getTimestampMs() % 1100) < 650 then
        local wetText = "WATER IN MOTORS"
        put(wetText, cx - (glyphs and FPVGlyph.width(wetText, mid) / 2 or 60), cy + 60, mid, true)
    end

    -- And the pack said out loud in the middle, because nobody reads a corner while threading
    -- a gap. Slowly while it is merely tired, twice as fast once it is spent: the two are told
    -- apart by their rhythm rather than by reading the words.
    if tired then
        local period = spent and 420 or 900
        if (getTimestampMs() % period) < period * 0.62 then
            local warn = "BATTERY LOW"
            put(warn, cx - (glyphs and FPVGlyph.width(warn, mid) / 2 or 46), cy + 92, mid, true)
            if spent then
                put("LAND NOW", cx - (glyphs and FPVGlyph.width("LAND NOW", small) / 2 or 32),
                        cy + 92 + mid + 4, small, true)
            end
        end
    end


    -- bottom middle: the sticks, the throttle, the clock and whatever just happened
    -- Raised clear of the game's own bottom edge, and bigger: these are watched out of the
    -- corner of the eye while the middle of the screen is doing something else.
    local stickTop = h - 300
    self:sticks(cx, stickTop)
    self:text(string.format("THR %3d%%", T.thr), cx - 120, stickTop + 124)
    self:bar(cx - 40, stickTop + 128, 150, 10, T.thr / 100, false)
    self:text(string.format("%01d:%02d", math.floor(T.time / 60), math.floor(T.time) % 60),
            cx + 130, stickTop + 124)
    -- The status line only when it is telling you something you did not already know: while
    -- everything is normal it said "acro" next to the word ACRO, which is noise wearing the
    -- clothes of information. The stick numbers went with it - they were a tool for finding a
    -- stuck transmitter, and the two boxes say the same thing without being read.
    if T.crashed == 1 or (T.status and T.status:find("bumped")) then
        put(T.status, cx - 120, stickTop + 146, small, true)
    end
    if T.armed == 0 and T.crashed == 0 then
        local hint = T.thr > 5 and "THROTTLE DOWN TO ARM" or "ARMING - HOLD THROTTLE DOWN"
        self:text(hint, cx - 150, cy + 70, true, UIFont.Medium)
    end
    -- The way back out, always on screen: F8 is the only key that puts the drone away.
    self:text("F8 land and leave   F7 mode (" .. modeName .. ")", 40, h - 20)
    local cam = FPVDroneJ.camera()
    if cam and cam ~= "" then
        local p = splitCommas(cam, 2)
        self:textRight(string.format("CAM %s deg   FOV %s   (arrows)", p[1] or "?", p[2] or "?"),
                w - 40, h - 20)
    end
    if FPVDroneJ.keyboardMode() then
        self:text("no transmitter: W/S throttle, arrows roll+pitch, A/D yaw", 40, h - 38)
    end
end

-- ---------------------------------------------------------------- input and noise

local function playerYawDegrees(p)
    local ok, dir = pcall(function() return p:getForwardDirection() end)
    if not ok or not dir then return 0 end
    local fx, fy = dir:getX(), dir:getY()
    if fx == 0 and fy == 0 then return 0 end
    local atan2 = math.atan2
    if atan2 then return math.deg(atan2(fy, fx)) end
    local a = math.deg(math.atan(fy / (fx == 0 and 1e-6 or fx)))
    if fx < 0 then a = a + 180 end
    return a
end

local function onKey(key)
    if not FPVDroneJ or not FPVDroneJ.ready() then return end
    if key == KEY_LAUNCH then
        if FPVDroneJ.flying() then
            FPVDroneJ.land()
        else
            local p = getPlayer()
            if not p then return end
            kbThrottle = 0
            FPVDroneJ.launch(p:getX(), p:getY(), p:getZ(), playerYawDegrees(p))
        end
    elseif key == KEY_MODE then
        FPVDroneJ.mode(T.angle ~= 1)
    elseif key == KEY_CALIBRATE then
        if FPVSetup then FPVSetup.toggle() else FPVDroneJ.calibrate() end
    end
end

local function keyAxis(negative, positive)
    local v = 0
    if isKeyDown(negative) then v = v - 1 end
    if isKeyDown(positive) then v = v + 1 end
    return v
end

-- ---------------------------------------------------------------- звук

local wasCrashed = false


--- Hand this client's own drone to the sound layer, and to the other players if there are any.
--- Everything about how it is actually heard lives in FPV_Sound.lua, which knows nothing about
--- whose drone it is - that is what makes other people's drones a matter of adding rows.
local function soundTick(flying)
    local me = getPlayer()
    local owner = me and me:getUsername() or "me"
    if not flying then
        FPVSound.gone(owner)
        FPVNet.mine(nil)
        FPVSound.sweep()
        wasCrashed = false
        return
    end

    local s = {
        x = T.wx or 0, y = T.wy or 0, z = T.wlevel or 0,
        throttle = T.thr or 0, armed = T.armed == 1,
    }
    FPVSound.seen(owner, s)
    FPVNet.mine(s)

    if T.crashed == 1 and not wasCrashed then
        wasCrashed = true
        FPVSound.bang(s.x, s.y, s.z)
        if isClient() then
            sendClientCommand("FPVDrone", "bang", { x = s.x, y = s.y, z = s.z })
        end
    elseif T.crashed == 0 then
        wasCrashed = false
    end
    FPVSound.sweep()
end

local function tryNum(f, fallback)
    local ok, v = pcall(f)
    if ok and type(v) == "number" then return v end
    return fallback
end

--- The weather's wind, pushed to the flight model: it is what makes hovering a job of work.
local function pushWind()
    local cm = getClimateManager()
    if not cm then return end
    local kph = tryNum(function() return cm:getWindspeedKph() end, nil)
    if not kph then
        kph = tryNum(function() return cm:getWindIntensity() * cm:getMaxWindspeedKph() end, 0)
    end
    local deg = tryNum(function() return cm:getWindAngleDegrees() end, nil)
    if not deg then
        deg = tryNum(function() return cm:getWindAngleIntensity() * 360 end, 0)
    end
    FPVDroneJ.wind(kph, deg)

    -- And the rest of the weather, which the pack and the airframe care about more than the
    -- pilot does: a cold pack is a small pack, and water in the motors ends the afternoon.
    local p = getPlayer()
    local temp = tryNum(function() return cm:getAirTemperatureForCharacter(p) end, nil)
    if not temp then temp = tryNum(function() return cm:getTemperature() end, 20) end
    local wet = tryNum(function() return cm:getPrecipitationIntensity() end, 0)
    FPVDroneJ.weather(temp, wet)
end

local function squareIsSolid(sq)
    if not sq then return false end
    return tryNum(function() return sq:isSolid() and 1 or 0 end, 0) == 1
        or tryNum(function() return sq:isSolidTrans() and 1 or 0 end, 0) == 1
        or tryNum(function() return sq:HasTree() and 1 or 0 end, 0) == 1
end

--- Walls, windows and trees around the drone. The game thread is the one allowed to ask the
--- world, so it reads the 3x3 of squares under and beside the drone and hands the patch over;
--- the flight model turns that into a hit when the airframe's own width reaches one.
local function pushSolidMap()
    local cell = getCell()
    if not cell or not T.wx then return end
    local ix, iy, lvl = math.floor(T.wx), math.floor(T.wy), math.floor(T.wlevel)
    local bits, n = {}, 1
    for dy = -1, 1 do
        for dx = -1, 1 do
            bits[n] = squareIsSolid(cell:getGridSquare(ix + dx, iy + dy, lvl)) and "1" or "0"
            n = n + 1
        end
    end
    FPVDroneJ.obstacleMap(ix, iy, table.concat(bits))

    -- Under a roof there is no weather wind, so the flight model is told where it is.
    local here = cell:getGridSquare(ix, iy, lvl)
    local outside = here == nil or tryNum(function() return here:isOutside() and 1 or 0 end, 1) == 1
    FPVDroneJ.indoors(not outside)
end

local function saveCalibrationIfFresh()
    local text = FPVDroneJ.takeCalibration()
    if not text or text == "" then return end
    local w = getFileWriter("fpv-radio.cfg", true, false)
    if not w then return end
    w:write(text)
    w:close()
    print("[FPVDrone] transmitter calibration saved to Zomboid/fpv-radio.cfg")
end

local function loadCalibration()
    local r = getFileReader("fpv-radio.cfg", false)
    if not r then return end
    local text, line = "", r:readLine()
    while line do
        text = text .. line .. "\n"
        line = r:readLine()
    end
    r:close()
    if text ~= "" then FPVDroneJ.loadCalibration(text) end
end

local slowTick = 0

--- Arrow keys while flying with a transmitter: up and down tilt the camera on the frame, left
--- and right open and close the lens. With no transmitter the arrows fly the drone instead.
local camTick = 0
local function cameraKeys()
    camTick = camTick + 1
    if camTick < 4 then return end                      -- about 15 steps a second held down
    camTick = 0
    local tilt = keyAxis(Keyboard.KEY_DOWN, Keyboard.KEY_UP)
    local fov = keyAxis(Keyboard.KEY_LEFT, Keyboard.KEY_RIGHT)
    if tilt ~= 0 or fov ~= 0 then FPVDroneJ.tweakCamera(tilt, fov) end
end

local function onTick()
    if not FPVDroneJ or not FPVDroneJ.ready() then return end

    saveCalibrationIfFresh()
    pcall(soundTick, FPVDroneJ.flying())   -- a sound that will not play must not stop the OSD

    -- Always: the drone can be sent up by a switch on the radio, and that needs to know where
    -- the pilot is standing before it happens.
    local p = getPlayer()
    if p then FPVDroneJ.pilot(p:getX(), p:getY(), p:getZ(), playerYawDegrees(p)) end

    if not FPVDroneJ.flying() then return end

    slowTick = slowTick + 1
    if slowTick >= 20 then slowTick = 0; pcall(pushWind) end
    pcall(pushSolidMap)

    if FPVDroneJ.keyboardMode() then
        local up = keyAxis(Keyboard.KEY_S, Keyboard.KEY_W)
        kbThrottle = math.max(0, math.min(1, kbThrottle + up * THROTTLE_RATE / 60))
        FPVDroneJ.keys(kbThrottle,
                keyAxis(Keyboard.KEY_LEFT, Keyboard.KEY_RIGHT),
                keyAxis(Keyboard.KEY_DOWN, Keyboard.KEY_UP),
                keyAxis(Keyboard.KEY_A, Keyboard.KEY_D))
    else
        cameraKeys()
    end

    -- Props are loud. Five motors' worth of noise every half second, as far as the throttle says.
    noiseTimer = noiseTimer + 1
    if noiseTimer >= 20 and T.armed == 1 and T.thr and T.thr > 8 then
        noiseTimer = 0
        -- A five inch quad at full throttle is ninety odd decibels a metre away and carries
        -- well past a hundred. Four to twenty eight squares was far too polite: a drone
        -- thrashing overhead has to pull a street towards it, and going quiet has to be worth
        -- something. Idling is still nearly silent, which is the whole trade.
        local radius = math.floor(6 + 40 * T.thr / 100)
        pcall(addSound, getPlayer(), math.floor(T.wx or 0), math.floor(T.wy or 0),
              math.floor(T.wlevel or 0), radius, radius)
    end
end

local function onStart()
    if not FPVDroneJ then
        print("[FPVDrone] the Java side is missing: is ZombieBuddy on and the mod approved?")
        return
    end
    osd = FPVOsd:new()
    osd:initialise()
    osd:instantiate()
    osd:addToUIManager()
    osd:setVisible(true)
    pcall(loadCalibration)
    print("[FPVDrone] OSD ready, build " .. tostring(FPVDroneJ.version()))
end

-- The game draws gamepad hints ("Y Inventory", "X Interact") because the radio looks like a
-- gamepad to it. While you are in the goggles they are not yours to press, so they are hidden.
if ISButtonPrompt then
    local originalPrerender = ISButtonPrompt.prerender
    function ISButtonPrompt:prerender()
        if FPVDroneJ and FPVDroneJ.ready() and FPVDroneJ.flying() then return end
        return originalPrerender(self)
    end
end

Events.OnGameStart.Add(onStart)
Events.OnKeyPressed.Add(onKey)
Events.OnTick.Add(onTick)
