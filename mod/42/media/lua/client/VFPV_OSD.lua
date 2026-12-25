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

--[[ FPV Drone: the goggles.

     The flight model, the transmitter and the camera live in Java (VFPVDroneJ, exposed by
     ZombieBuddy). This file is only what the pilot sees and presses: the OSD, the keys, the
     calibration bars, and the prop noise - which is pushed from here because the game thread
     owns the world and this is the thread Lua runs on.

     Keys are the three at the top of this file; change them and restart.
]]

--- Every key the mod uses, in the game's own key bindings screen.
---
--- They used to be constants at the top of this file with "change them and restart" written
--- beside them, which is not a setting, it is a note to whoever can edit Lua. Now they go into
--- the game's Options, Key Bindings, under FPV Drone, and a pilot rebinds them like any other
--- key in the game - including onto something his left hand can actually reach while his right
--- is holding a stick.
---
--- The defaults are the keys that were hard-coded here before, so nothing moves under anyone
--- who has got used to them. Names carry the FPV prefix because this table is the game's, not
--- ours: a binding called "Arm" would sit next to the game's own and mean something else.
---
--- Drone Out is the one that matters. It was on the transmitter, taking a switch that an
--- aircraft would spend on something you need in flight - and this one you press twice a
--- flight, at the start and at the end, with your hands free and nothing chasing you. The
--- switches are the scarce thing: the smaller radios have four.
local BINDS = {
    -- X: it is what a quad looks like from above. The game racks a gun with it, so with one in
    -- the hands it is the gun's: see handsWanted. F8 was too far from WASD (28.11.2026).
    { id = "FPV Drone Out",    key = Keyboard.KEY_X },
    { id = "FPV Arm",          key = Keyboard.KEY_F9 },
    { id = "FPV Flight Mode",  key = Keyboard.KEY_F7 },
    -- The readings off and on, to just fly (09.12.2026). Between Mode and Arm, and the game
    -- has nothing on it.
    { id = "FPV HUD",          key = Keyboard.KEY_F8 },
    -- On nothing. F6 is the game's fastest speed and other mods' menus, and a charge hung by
    -- somebody reaching for either is not worth a default.
    { id = "FPV Payload",      key = 0 },
    -- They were F5, F4 and F3, which are the game's own time speeds: a load let go with F5 also
    -- ran the world twenty times faster (23.12.2026). These two the game has nothing on.
    { id = "FPV Drop",         key = Keyboard.KEY_PERIOD },
    { id = "FPV Target",       key = Keyboard.KEY_COMMA },
    -- On nothing: a debug view, and the bench has a tile for it.
    { id = "FPV Collisions",   key = 0 },
    { id = "FPV Beeper",       key = 0 },
    { id = "FPV Setup",        key = Keyboard.KEY_F10 },
    -- Flying on the keyboard, the way a shooter is played: the character hears none of these
    -- while it flies (fpvaddon.Hands). The left mouse button fires as well as this key.
    { id = "FPV Forward",      key = Keyboard.KEY_W },
    { id = "FPV Back",         key = Keyboard.KEY_S },
    { id = "FPV Left",         key = Keyboard.KEY_A },
    { id = "FPV Right",        key = Keyboard.KEY_D },
    { id = "FPV Up",           key = Keyboard.KEY_SPACE },
    { id = "FPV Down",         key = Keyboard.KEY_LCONTROL },
    -- On nothing: the mouse buttons do it, and F is Interact for Viewpoint Advanced Movement
    -- (Literally Shotai's log, 19.12.2026: "Interact: E -> F (shared with FPV Fire)").
    { id = "FPV Fire",         key = 0 },
}

-- The keys page of the setup window lists them from here.
VFPVBinds = BINDS

--- Declare them. The game reads this table when the options screen is built, and the label for
--- each one comes from UI_optionscreen_binding_<id> - which is why those keys exist in UI.json
--- with spaces in them, matching how the game writes its own.
local declared = false
local function declareKeys()
    if type(keyBinding) ~= "table" then return end
    declared = true
    table.insert(keyBinding, { value = "[FPV Drone]" })
    for _, b in ipairs(BINDS) do
        table.insert(keyBinding, { value = b.id, key = b.key })
    end
end
VFPVHook.on("OnGameBoot", "VFPV_OSD.OnGameBoot", declareKeys)

--- What a binding is set to right now, or its default if the game has not got it yet.
---
--- Asked each time rather than cached: a pilot who rebinds a key mid-game expects it to work
--- at once, and a key press is a rare enough event that one lookup costs nothing.
local function keyFor(id, fallback)
    local k = nil
    pcall(function() k = getCore():getKey(id) end)
    -- Nought is an answer: the pilot took the key off it. Only while the game has not been told
    -- of our bindings does it mean "never heard of it".
    if type(k) == "number" and (k > 0 or declared) then return k end
    return fallback
end


local osd
local noiseTimer = 0

--- Whether the last frame was already going through this pane.
---
--- The model holds its "through glass" flag for ten frames, so that Lua gets a chance to break
--- the pane before the model charges for it again. Read without an edge, that is the same
--- smash three times over: three cracks for one window.
-- The square the drone was over on the last tick: see the witness in pushSolidMap.
local lastSquare

--- What is left of the last pane, one down to zero. Set where the glass breaks, read where the
--- picture is drawn - and kept here, next to the other thing the render loop owns, because a
--- variable declared far from its use is how three of them got deleted by patches.
local smashFlash = 0
--- When the picture became the drone's, for the static it comes in through; nil while it is not.
local feedFrom
--- When the drone went up with the picture not yet its own; nil once it is.
local blindFrom

-- ---------------------------------------------------------------- telemetry

local T = {}          -- parsed telemetry, by name
--- The telemetry as last read, for the checks that need to set what the drone says.
VFPVDrone = VFPVDrone or {}
function VFPVDrone.T() return T end
local FIELDS = {
    "flying", "armed", "crashed", "angle", "alt", "vspd", "kph", "roll", "pitch", "yaw",
    "thr", "volts", "mah", "soc", "amps", "tempC", "packC", "windDir", "wet", "restV",
    "cells", "leftMah",
    "sig", "time", "dist", "wind", "wx", "wy", "wlevel",
    "clear", "hit", "hitX", "hitY", "hitKph", "m1", "m2", "m3", "m4", "motorC",
    "sRoll", "sPitch", "sYaw", "homeDeg", "smashed", "radio", "windDeg",
    "payload", "armWait", "armNear", "kind", "fuse", "lit", "eyes",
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
    if not VFPVDroneJ then return false end
    local line = VFPVDroneJ.telemetry()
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
--- How long the pack will last at the rate it is being used.
---
--- Remaining charge over current draw - the same sum the goggles do, and the reason it is worth
--- having is that it answers the question a pilot actually asks, which is not "how full is it"
--- but "how long have I got". The draw is averaged over about ten seconds, because the honest
--- instantaneous figure swings from two minutes to twenty and back every time the throttle
--- moves, and a number like that is worse than none.
--- Seconds since this was last asked, for smoothing that means the same at any frame rate.
---
--- Every easing here used to be a fraction of the gap per frame, which makes the time constant
--- whatever the frame rate happens to be: the same number settles in a third of a second at
--- 144 fps and a second and a half at 30. Against a clock it is one speed on every machine.
local lastTick = nil
local function sinceLast()
    local now = getTimestampMs()
    local dt = lastTick and (now - lastTick) / 1000 or 1 / 60
    lastTick = now
    return math.max(0.001, math.min(0.5, dt))
end

local pull = nil
local lastLeft = nil
local function minutesLeft(leftMah, amps, dt, usedMah, seconds, flyingNow)
    -- How long is left, at the rate this flight has actually been flown.
    --
    -- It used to be the draw of the last ten seconds, and that is a figure you can play games
    -- with: hover still, the draw falls to nothing, and the estimate climbs for ever - which
    -- looks exactly like free flight time and is not. The pack does not care how you spread
    -- the amps, only how many have gone, so once the flight has lasted long enough to mean
    -- anything the answer comes from its own whole history: charge used against time flown.
    --
    -- The first twenty seconds have no history to speak of, so there the short average still
    -- answers - it is the only thing there is - and it is capped, because "ninety minutes" on
    -- a pack that holds four is not a reading, it is a joke at the pilot's expense.
    -- Once there is an answer it stays on screen. It used to drop out whenever a branch below
    -- had nothing to say, and a reading that comes and goes reads as broken. An empty pack is
    -- an answer too: no time left, in red.
    if (leftMah or 0) <= 0 then return lastLeft and 0 or nil end
    -- Standing still is not flying, and time spent standing still must not make the estimate
    -- grow. Sat on the ground with the motors stopped the pack really would last for days,
    -- which is true and useless: the reading answers "how long can I keep flying", so it is
    -- only worked out while the drone is flying, and otherwise the last answer stands.
    if not flyingNow then return lastLeft end
    local minutes
    if (seconds or 0) > 20 and (usedMah or 0) > 20 then
        minutes = leftMah / (usedMah / (seconds / 60))
    else
        local k = math.min(1, dt / 10.0)
        pull = pull and (pull + ((amps or 0) - pull) * k) or (amps or 0)
        if pull < 0.8 then return lastLeft end
        minutes = leftMah / (pull * 1000) * 60
    end
    lastLeft = math.min(minutes, 30)
    return lastLeft
end

local eased = nil
local function easedCell(volts, cells, dt)
    local now = volts / math.max(1, cells)
    local k = math.min(1, dt / 3.0)                  -- three seconds, so a punch does not move it
    eased = eased and (eased + (now - eased) * k) or now
    return eased
end

--- Forget what the last flight ended on.
---
--- All three readings above are module locals and lived across landings. Land on a flat pack,
--- launch a fresh one, and for the first second the screen read the old one: red battery,
--- BATTERY LOW and LAND NOW flashing over a full charge, and a time remaining that was
--- nonsense until the average caught up.
---
--- It lives here, next to the three things it clears, and not further down the file. Three
--- separate patches have now replaced a span of this file and taken it out with them, because
--- further down it sat in the middle of whatever else was being rewritten.
local flightClock = math.huge
local startMah = 0
local function forgetLastFlight(mah)
    pull, eased, lastLeft = nil, nil, nil
    -- A pack can come back half used, and the counter it brings counts every flight it has
    -- done. Set against this flight's seconds alone, that made the rate several times what it
    -- was and the time left a fraction of what it is; this flight's share is the count since now.
    startMah = mah or 0
end

-- ---------------------------------------------------------------- the OSD

VFPVOsd = ISPanel:derive("VFPVOsd")

function VFPVOsd:new()
    local o = ISPanel.new(self, 0, 0, getCore():getScreenWidth(), getCore():getScreenHeight())
    o.backgroundColor = { r = 0, g = 0, b = 0, a = 0 }
    o.borderColor = { r = 0, g = 0, b = 0, a = 0 }
    o.moveWithMouse = false
    return o
end

function VFPVOsd:isMouseOver() return false end
function VFPVOsd:onMouseDown() return false end
-- Every button the game offers a window under the mouse, refused. The game asks the window first
-- and takes anything but false - nil included - as "mine": the vanilla right-button handlers are
-- empty, and empty is nil, so this full-screen window ate every right click in the game, flying
-- or not (08.12.2026: no right click on the ground or a window, all mods, single player).
function VFPVOsd:onMouseUp() return false end
function VFPVOsd:onRightMouseDown() return false end
function VFPVOsd:onRightMouseUp() return false end
function VFPVOsd:onMouseWheel() return false end
-- And it stays under every other window. The game counts the mouse as over a window only when no
-- window above it covers the point, and a left click raises the window it reaches first (onFocus,
-- vanilla: bringToTop). Raised, this one covers the whole screen, and the inventory under it never
-- had the mouse over it again: its left clicks did nothing (08.12.2026).
function VFPVOsd:onFocus() end

-- Betaflight green, and red when something is wrong.
--- White, with red kept for things that are wrong.
---
--- Green is the colour of a cheap display, not of a good one. Every flight controller draws
--- white because white is the only colour that holds against everything a camera points at -
--- sky, snow, sunlit concrete, grass - and because a screen with one colour on it lets red
--- mean something. Green on grass is a word you have to look for twice.
local function tint(bad) if bad then return 1, 0.33, 0.27 else return 1, 1, 1 end end

--- How wide a word is in the bitmap font, or a fair guess when the font has not loaded.
local function textWidth(text, size)
    return (VFPVGlyph and VFPVGlyph.ready() and VFPVGlyph.width(text, size))
            or #text * size * 0.5
end

function VFPVOsd:text(s, x, y, bad, font)
    local r, g, b = tint(bad)
    self:drawText(s, x, y, r, g, b, 0.95, font or UIFont.Small)
end

function VFPVOsd:textRight(s, x, y, bad, font)
    local r, g, b = tint(bad)
    self:drawTextRight(s, x, y, r, g, b, 0.95, font or UIFont.Small)
end

--- A battery that works, rather than a picture of one.
---
--- The level inside is what is left in the pack with the motors off - the honest figure, and
--- the one that only ever goes down. The line across is where the throttle drags it right now,
--- so a punch pulls the line down and lets it spring back: a heavy hand becomes visible without
--- the gauge ever lying about how much is left.
--- @param level number 0..1 what is left, @param pulled number 0..1 where the load takes it
--- @param sagging boolean the throttle is pulling the pack down hard right now
function VFPVOsd:battery(x, y, w, h, level, pulled, bad, sagging)
    local r, g, b = tint(bad)
    local nub = math.max(3, math.floor(h * 0.05))
    local wall = math.max(2, math.floor(w * 0.09))

    self:drawRect(x + w * 0.32, y, w * 0.36, nub, 0.9, r, g, b)          -- the terminal on top
    local top = y + nub
    local body = h - nub
    self:drawRect(x, top, w, body, 0.3, 0, 0, 0)                          -- the dark inside
    -- the case, drawn as four bars so it stays crisp at any size
    self:drawRect(x, top, w, wall, 0.9, r, g, b)
    self:drawRect(x, top + body - wall, w, wall, 0.9, r, g, b)
    self:drawRect(x, top, wall, body, 0.9, r, g, b)
    self:drawRect(x + w - wall, top, wall, body, 0.9, r, g, b)

    local inner = body - wall * 2
    local fill = math.max(0, math.min(1, level))
    self:drawRect(x + wall, top + wall + inner * (1 - fill), w - wall * 2, inner * fill,
            0.75, r, g, b)
    -- The line the throttle drags the pack down to, red while it is dragging it hard: that is
    -- the feedback a heavy hand needs, and it says nothing untrue about how much is left.
    local mark = math.max(0, math.min(1, pulled))
    local mr, mg, mb = 1, 1, 1
    if sagging then mr, mg, mb = tint(true) end
    self:drawRect(x - wall, top + wall + inner * (1 - mark) - 1, w + wall * 2, 3, 0.95, mr, mg, mb)
end

function VFPVOsd:bar(x, y, w, h, fill, bad)
    local r, g, b = tint(bad)
    self:drawRect(x, y, w, h, 0.25, 0, 0, 0)
    self:drawRect(x, y, math.max(0, math.min(1, fill)) * w, h, 0.8, r, g, b)
    self:drawRectBorder(x, y, w, h, 0.5, r, g, b)
end

--- The artificial horizon: a tilted line, so it is drawn as a row of short pieces.
function VFPVOsd:horizon(cx, cy, roll, pitch, pxPerDeg)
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

--- The link, as bars that actually count.
---
--- The glyph was one picture of four bars and it never moved, so the only thing that changed
--- was a number - and a number is read, while a shape is seen. Five bars, lit from the left,
--- the lit ones standing taller: at a glance you know whether to turn back without reading
--- anything at all.
function VFPVOsd:signalBars(x, y, size, quality, bad)
    local r, g, b = tint(bad)
    local bars = 5
    local w = math.max(2, size * 0.13)
    local gap = math.max(1, size * 0.07)
    local lit = math.floor(quality * bars + 0.001)
    for i = 0, bars - 1 do
        local tall = size * (0.28 + 0.18 * i)
        local on = i < lit
        self:drawRect(x + i * (w + gap), y + size - tall, w, tall, on and 0.9 or 0.18, r, g, b)
    end
end

--- The four motors, laid out the way they sit on the airframe.
---
--- Front pair on top, rear pair below, each bar filling with what that motor is being asked
--- for. Arranged like the quad rather than listed, because then you do not read it - you see
--- which corner is working, which is what tells you the drone is fighting something, hanging
--- off one motor, or about to run out of travel on a punch.
--- One motor, as a dial: a ring that fills with how hard it is working, and the figure inside.
---
--- Four bars told you which motor was loudest and nothing else. What a pilot wants off this is
--- the shape of the four together - three low and one pinned is a bent arm or a prop coming
--- off, all four pinned is a quad asking for more than it has - and a ring reads as a quantity
--- at a glance in a way a bar of unlabelled pixels does not.
---
--- Drawn from little squares around a circle, because the game's interface has rectangles and
--- nothing else. Thirty-two of them is enough that the eye stops seeing squares, and the ring
--- fills clockwise from the top, which is the direction everyone already reads a dial in.
--- One motor, as a dial: a ring that fills with how hard it is working, the figure inside.
---
--- Drawn with drawPolygon, which takes four free corners, so each step of the ring is a real
--- wedge between an inner and an outer radius rather than a little square laid on a circle.
--- Squares cannot make a curve - they step, and at this size the steps are what you see first.
--- Forty wedges is past the point where the eye finds the corners.
local DIAL_STEPS = 40
function VFPVOsd:dial(cx, cy, radius, fill, bad, put, label)
    local r, g, b = tint(bad)
    local inner = radius * 0.80
    local lit = math.max(0, math.min(1, fill)) * DIAL_STEPS
    for i = 0, DIAL_STEPS - 1 do
        local a0 = (i / DIAL_STEPS) * 2 * math.pi - math.pi / 2       -- from the top, clockwise
        local a1 = ((i + 1) / DIAL_STEPS) * 2 * math.pi - math.pi / 2
        local c0, s0 = math.cos(a0), math.sin(a0)
        local c1, s1 = math.cos(a1), math.sin(a1)
        self:drawPolygon(nil,
                cx + c0 * inner, cy + s0 * inner,
                cx + c0 * radius, cy + s0 * radius,
                cx + c1 * radius, cy + s1 * radius,
                cx + c1 * inner, cy + s1 * inner,
                r, g, b, i < lit and 0.95 or 0.15)
    end
    if put and label then
        -- Shrunk until it fits the hole, rather than guessed. The reading inside a ring is
        -- three digits and a W at a punch and one digit and a W at idle, and a size chosen for
        -- one of those is wrong for the other.
        local room = radius * 1.55
        local size = radius * 0.80
        local w = textWidth(label, size)
        for _ = 1, 6 do
            if w <= room then break end
            size = size * 0.88
            w = textWidth(label, size)
        end
        put(label, cx - w / 2, cy - size / 2, size, bad)
    end
end

--- The four motors, laid out the way they sit on the airframe, in watts.
---
--- Watts rather than a percentage of nothing in particular. A percentage answers "how much of
--- the stick", which the throttle bar already says; watts answer "how hard is this motor being
--- worked", which is the question four separate numbers are there to settle, and they are the
--- units a pilot already thinks in when choosing motors. Hovering is about forty a motor and a
--- hard punch is a couple of hundred.
---
--- The pack's own draw is split between the motors by how hard each is pulling, which is as
--- honest as this gets without modelling four speed controllers.
function VFPVOsd:motors(x, y, size, shares, hot, put, watts)
    local radius = size * 0.80
    local gap = size * 0.55
    local warm = (hot or 20) > 90
    local total = 0
    for i = 1, 4 do total = total + math.max(0, shares[i] or 0) end
    for i = 1, 4 do
        local col = (i == 2 or i == 3) and 0 or 1          -- 2,3 are the left side
        local row = (i <= 2) and 1 or 0                     -- 1,2 are the back
        local share = math.max(0, math.min(100, shares[i] or 0))
        local w = total > 1 and (watts or 0) * share / total or 0
        -- The unit travels with the number, inside the ring: a column of bare figures with the
        -- word somewhere above it makes the reader carry the word to them.
        -- The share, not the watts.
        --
        -- Four numbers side by side are read against each other - which motor is working
        -- hardest - and per cent compares while watts do not: 214 against 131 needs arithmetic,
        -- 88 against 54 does not. The watts are the sum of the four and are drawn once, in the
        -- hole in the middle where the four rings meet.
        local label = string.format("%d%%", math.floor(share + 0.5))
        self:dial(x + radius + col * (radius * 2 + gap),
                  y + radius + row * (radius * 2 + gap),
                  radius, share / 100, warm, put, label)
    end
    -- And the whole aircraft's draw, in the middle of the four.
    local span = radius * 4 + gap
    local watt = (watts or 0) >= 1000 and string.format("%.1fKW", (watts or 0) / 1000)
            or string.format("%dW", math.floor((watts or 0) + 0.5))
    local size = size * 0.62
    put(watt, x + span / 2 - textWidth(watt, size) / 2, y + span / 2 - size / 2, size, warm)
end

--- Aiming a Drop: where it will land, what you are aiming at, and where it went.
---
--- This is the answer to "did I drop on the point or not", and it has to be three marks rather
--- than one. CCIP says where a Payload let go now would land - it is ahead of the drone, because
--- the load leaves with the drone's speed and keeps it. The Target is the point being aimed at,
--- and it has to be put down and stay put, or there is nothing to measure a miss against. The
--- impact is where it really landed, kept for a few seconds with the Miss Distance beside it.
---
--- Every place comes from Java already projected with the renderer's own matrices, 0..1 across
--- and down, so the marks sit on the ground they mean.
function VFPVOsd:aiming(w, h)
    if not VFPVDroneJ.dropAim then return end
    local line = VFPVDroneJ.dropAim()
    if not line or line == "" then return end

    local at = {}
    for pair in string.gmatch(line .. ";", "([^;]*);") do
        local key, value = string.match(pair, "([^=]*)=(.*)")
        if key and value then at[key] = value end
    end

    local function spot(name)
        local v = at[name]
        if not v then return nil end
        local x, y = string.match(v, "([^,]*),([^,]*)")
        if not x or not y then return nil end
        return tonumber(x) * w, tonumber(y) * h
    end

    local function label(text, x, y, r, g, b)
        if VFPVGlyph and VFPVGlyph.ready() then
            VFPVGlyph.draw(self, text, x, y, math.max(10, h * 0.022), r, g, b, 0.95)
        else
            self:drawText(text, x, y, r, g, b, 0.95, UIFont.Small)
        end
    end

    local function cross(x, y, size, r, g, b)
        self:drawLine2(x - size, y, x - size * 0.3, y, 0.9, r, g, b)
        self:drawLine2(x + size * 0.3, y, x + size, y, 0.9, r, g, b)
        self:drawLine2(x, y - size, x, y - size * 0.3, 0.9, r, g, b)
        self:drawLine2(x, y + size * 0.3, x, y + size, 0.9, r, g, b)
    end

    local function ring(x, y, size, r, g, b)
        local n = 10
        local prevX, prevY
        for i = 0, n do
            local a2 = i / n * math.pi * 2
            local px, py = x + math.cos(a2) * size, y + math.sin(a2) * size
            if prevX then self:drawLine2(prevX, prevY, px, py, 0.9, r, g, b) end
            prevX, prevY = px, py
        end
    end

    local size = math.max(6, h * 0.018)

    -- The Target first, so the mark that moves is drawn over the one that does not.
    local tx, ty = spot("target")
    if tx then
        ring(tx, ty, size * 1.4, 1, 0.85, 0.3)
        cross(tx, ty, size * 0.7, 1, 0.85, 0.3)
    end

    local ax, ay = spot("aim")
    if ax then
        cross(ax, ay, size, 1, 1, 1)
        ring(ax, ay, size * 0.45, 1, 1, 1)
        -- How far ahead it will land and how long it falls: the two numbers that turn a mark
        -- into a decision. Without them the pilot cannot tell a mark eight metres ahead from
        -- one eighty metres ahead.
        local ahead, fall = tonumber(at["ahead"] or ""), tonumber(at["fall"] or "")
        if ahead and fall then
            label(string.format("%.0fM %.1fS", ahead, fall), ax + size * 1.6, ay - size, 1, 1, 1)
        end
    end

    local lx, ly = spot("load")
    if lx then ring(lx, ly, size * 0.3, 1, 1, 1) end

    local ix, iy = spot("impact")
    if ix then
        cross(ix, iy, size * 1.2, 1, 0.33, 0.27)
        ring(ix, iy, size * 0.8, 1, 0.33, 0.27)
        local miss = tonumber(at["miss"] or "")
        if miss then
            label(string.format("MISS %.1fM", miss), ix + size * 1.6, iy - size, 1, 0.33, 0.27)
        end
    end
end

--- The arrow home.
---
--- A distance on its own answers half the question. Out past the second street a pilot knows
--- the pack is going and has no idea which way to turn, and that is the moment a drone is lost
--- - not when it runs out, but when it runs out pointing the wrong way. Every set that flies
--- any distance carries this for that reason.
---
--- Drawn from small squares along a rotated line, because the game's UI cannot rotate a
--- texture. The angle is the bearing home minus the way the nose is pointing, so straight up
--- means "it is ahead of you" however the drone is turned.
function VFPVOsd:homeArrow(cx, cy, size, relativeDeg, bad)
    local r, g, b = tint(bad)
    local a = math.rad(relativeDeg - 90)          -- screen up is zero
    local dx, dy = math.cos(a), math.sin(a)
    local px, py = -dy, dx                        -- across the shaft

    -- Fine dots and plenty of them: built from eight fat squares the arrow pointed roughly
    -- the right way and read as roughly, which is no use for the one thing it is for.
    local dot = math.max(2, size * 0.07)
    for t = -size * 0.5, size * 0.42, dot * 0.5 do
        self:drawRect(cx + dx * t - dot / 2, cy + dy * t - dot / 2, dot, dot, 0.9, r, g, b)
    end
    -- the head: two short strokes back from the tip
    local tipX, tipY = cx + dx * size * 0.5, cy + dy * size * 0.5
    for side = -1, 1, 2 do
        for k = 0, size * 0.34, dot * 0.5 do
            local bx = tipX - dx * k + px * side * k * 0.75
            local by = tipY - dy * k + py * side * k * 0.75
            self:drawRect(bx - dot / 2, by - dot / 2, dot, dot, 0.9, r, g, b)
        end
    end
end

--- The two stick boxes a simulator shows: left is throttle and yaw, right is pitch and roll.
function VFPVOsd:sticks(cx, y)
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

function VFPVOsd:calibration()
    local line = VFPVDroneJ.channels()
    if not line or line == "" then return end
    local parts = splitCommas(line, 40)
    local name, count, stage, left = parts[1] or "?", tonumber(parts[2]) or 0,
                                     tonumber(parts[3]) or 0, tonumber(parts[4]) or 0
    if count > 16 then count = 16 end
    local x, y = 40, 90
    self:drawRect(x - 12, y - 12, 420, 60 + count * 18, 0.6, 0, 0, 0)
    self:text("TRANSMITTER: " .. tostring(name), x, y, not VFPVDroneJ.ready())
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

function VFPVOsd:render()
    if not VFPVDroneJ then return end
    local flying = readTelemetry()
    -- The channel panel used to open by itself in the corner whenever the mod was on. Setting
    -- the radio up lives in its own window now (F10), so it has no business on the flying
    -- screen - and the corner it took is the corner the game keeps its own things in.
    if not flying then return end
    local w, h = self.width, self.height
    -- Over the drone's picture and nothing else. Flying is not enough: the drone is up a moment
    -- before the camera is its own, and in that moment the readings sat over the pilot seen from
    -- behind, then a hitch, then the drone (05.12.2026: "no need for this camera play"). So once
    -- the goggles are down and until the view has gone over, static and nothing else - for three
    -- seconds at most, so a camera that never comes cannot leave the screen covered.
    -- Goggles still going on (eyes 0): the pilot's own picture, the animation, nothing drawn.
    local now = getTimestampMs()
    if (T.eyes or 0) ~= 1 then
        feedFrom = nil
        if (T.eyes or 0) ~= 2 then
            blindFrom = nil
            return
        end
        blindFrom = blindFrom or now
        if now - blindFrom < 3000 then self:static(w, h, 1) end
        return
    end
    blindFrom = nil
    feedFrom = feedFrom or now

    local cx, cy = w / 2, h / 2
    local lowBattery = T.soc < 25
    local noSignal = T.sig < 25

    -- The collision view goes under the instruments.
    --
    -- Under, because it belongs to the picture rather than to the goggles: it is what the game
    -- believes about the world, and the instruments are what we believe about the drone. Drawn
    -- over the readings it would hide the very numbers a test is being run to read.
    VFPVDebug.draw(self)

    -- Aiming marks belong to the picture as well: they stand on the ground, not on the glass.
    if not VFPVDrone.hudOff then
        self:aiming(w, h)
        self:horizon(cx, cy, T.roll, T.pitch, h / 110)
    end

    -- Everything inside a four by three frame in the middle of the screen.
    --
    -- Two things at once. A pilot cannot look away, so nothing is pinned to the corners of a
    -- wide monitor - the eye would have to travel. But crowding it all around the crosshair is
    -- the other mistake: the middle is where the flying happens and it has to stay clear. So
    -- the readings sit at the corners of the frame a camera would actually fill, which is what
    -- every analogue set does, and the middle is left alone.
    local boxH = h * 0.78
    local boxW = math.min(w * 0.92, boxH * 4 / 3)
    local x0, x1 = cx - boxW / 2, cx + boxW / 2
    local y0, y1 = cy - boxH / 2, cy + boxH / 2

    -- Two sizes, no more. Three looked like a form; the readings are all equally worth reading,
    -- and only the one number you fly by is bigger than the rest.
    local r = math.max(19, math.floor(h / 26))
    local big = math.floor(r * 1.7)
    local step = math.floor(r * 1.45)
    local glyphs = VFPVGlyph and VFPVGlyph.ready()
    local frameSeconds = sinceLast()
    -- A new flight is the flight clock starting again. Not flying-after-not-flying: this is
    -- only drawn while flying, so it never saw the gap between two flights, and everything here
    -- carried over from the first flight of the session to all the rest.
    if (T.time or 0) < flightClock then forgetLastFlight(T.mah) end
    flightClock = T.time or 0

    -- Glass, just now.
    --
    -- Taking a window at fifty is the most violent thing this drone can do and it was the
    -- quietest to watch: the pane vanished, the speed dropped a third, and nothing told the
    -- pilot that any of it had happened. The flight model shakes the camera; this is the feed
    -- tearing along with it, the way an analogue picture does when the airframe rings. It
    -- lasts a third of a second and it is drawn under the readings, because the glass is in
    -- front of the lens and the instruments are not.
    -- Fire under the camera. The whole picture, and it beats faster the less time there is.
    if (T.lit or 0) == 1 and (T.fuse or -1) >= 0 then
        local left = math.max(0.1, T.fuse)
        local beat = 0.5 + 0.5 * math.sin(getTimestampMs() / 1000 * (4 + 40 / (left + 1.5)))
        self:drawRect(0, 0, w, h, 0.06 + 0.12 * beat, 1.0, 0.16, 0.02)
    end

    if (T.smashed or 0) == 1 then smashFlash = 1 end
    if smashFlash > 0 then
        smashFlash = math.max(0, smashFlash - frameSeconds * 3)
        local a = smashFlash * smashFlash
        -- The whole screen, not the four-by-three box the readings live in. The box is where
        -- the numbers go so that the eye never has to travel; the picture is everything the
        -- goggles show, and glass breaking happens to the picture.
        self:drawRect(0, 0, w, h, a * 0.20, 1, 1, 1)
        local bar = math.max(2, h * 0.014)
        for i = 1, 7 do
            local ty = (i * 131 + math.floor(smashFlash * 190)) % math.max(1, h - bar)
            self:drawRect(0, ty, w, bar, a * 0.55, 1, 1, 1)
        end
    end

    -- No readings at all, the picture alone (09.12.2026: "sometimes I want to fly
    -- without the HUD"). What is in front of the lens stays: the glass, the fire, the picture coming in.
    if VFPVDrone.hudOff then self:feedIn(w, h) return end

    local function put(text, x, y, size, bad)
        if glyphs then
            local tr, tg, tb = tint(bad)
            VFPVGlyph.draw(self, text, x, y, size, tr, tg, tb, 0.95)
        else
            self:text(text, x, y, bad)
        end
    end
    local function putRight(text, x, y, size, bad)
        if glyphs then
            local tr, tg, tb = tint(bad)
            VFPVGlyph.drawRight(self, text, x, y, size, tr, tg, tb, 0.95)
        else
            self:textRight(text, x, y, bad)
        end
    end

    local cells = math.max(1, T.cells or 4)
    local cell = easedCell(T.restV or T.volts, cells, frameSeconds)
    local tired = cell <= 3.5
    local spent = cell <= 3.3

    -- top left: where it is
    put(string.format("%.0fM", T.alt), x0, y0, r)
    -- The way home, and how far. The angle comes from the flight model, which has the camera's
    -- own right and up to project onto: straight up on the screen is where the player really is,
    -- banked or climbing or not. Worked out here from the heading alone it pointed beside them.
    local homeRel = (T.dist or 0) > 2 and T.homeDeg or nil
    if homeRel then
        self:homeArrow(x0 + r * 0.9, y0 + step + r * 0.5, r * 1.9, homeRel, (T.dist or 0) > 250)
        put(string.format("%.0fM", T.dist), x0 + r * 2.1, y0 + step, r)
    else
        put(string.format("HOME %.0fM", T.dist), x0, y0 + step, r)
    end

    -- top right: whether it is still listening. The mode used to be here and has moved to the
    -- bottom left, over the pack - see there.
    putRight(string.format("%d%%", math.floor(T.sig)), x1 - r * 1.3, y0, r, noSignal)
    self:signalBars(x1 - r * 1.1, y0, r, (T.sig or 0) / 100, noSignal)

    -- bottom left: the pack, drawn as a battery that actually reads
    -- What the gauge is filled with.
    --
    -- Charge used against charge available, not voltage. A lithium cell holds four volts for
    -- most of a flight and then falls off a cliff, so a gauge driven by voltage sits full,
    -- sits full, and then empties in the last minute - and worse, it dives towards empty every
    -- time the throttle goes past half, which is what made this one look wrong. Counting
    -- milliamp hours is what the pack is actually doing, and it empties evenly, the way a fuel
    -- gauge should. Voltage still decides the warnings: that is what voltage is good for.
    local function level(v)
        return math.max(0, math.min(1, (v / cells - 3.3) / (4.2 - 3.3)))
    end
    local charge = math.max(0, math.min(1, (T.soc or 0) / 100))
    -- The dip under load, shown as a line but never allowed to read as the level itself: it
    -- says "you are pulling hard", not "you are nearly out".
    local dip = math.max(charge - 0.35, math.min(charge, level(T.volts)))
    -- About two lines of text tall: big enough for the level to be seen moving, small enough
    -- that it is a reading and not a poster.
    local bh = r * 2.0
    local bw = r * 0.95
    local by = y1 - step * 2 - bh + r
    -- Filled to what is left, marked where the throttle takes it. The other way round read as
    -- an empty battery every time the throttle went in, which is alarming and untrue: the pack
    -- is not empty, it is being asked for everything at once.
    -- Blinking once the pack is spent. A gauge that only changes colour is a gauge you stop
    -- seeing; movement is what the eye catches without being asked to look.
    local sagging = T.volts / cells < 3.4
    -- From low, not from spent: by spent the thrust had already gone, and nothing had blinked.
    if not tired or (getTimestampMs() % 700) < 450 then
        self:battery(x0, by, bw, bh, charge, dip, tired, sagging)
    end
    -- And the same thing as a figure, over the gauge.
    --
    -- The gauge is filled by charge, which empties evenly over a flight - a fifth of it a
    -- minute - so over a few seconds it does not visibly move, and the only thing seen moving
    -- is the sag line, which is a different quantity entirely. A number settles that: it is
    -- the same reading, and it ticks.
    put(string.format("%d%%", math.floor(charge * 100 + 0.5)), x0, by - step, r, tired)

    -- The voltage beside it, and blinking once the pack is spent: a number that changes is
    -- read; a number that flashes is noticed without being read.
    -- The number is the rested voltage, so it does not jump about under the throttle; it turns
    -- red while the pack is being dragged down, which is the honest way to show a hard pull.
    if not tired or (getTimestampMs() % 700) < 450 then
        put(string.format("%.2fV", cell), x0 + bw + r * 0.5, by + bh * 0.1, r, tired or sagging)
    end
    -- The pack's own voltage is not drawn, on purpose. It is real and it is useful - four
    -- times 3.9 is 15.6, and a pack reading 11.7 has lost a cell - but it was the ninth line in
    -- this corner, and a corner with nine lines in it is not read, it is skimmed. It goes back
    -- when the pilot can place things themselves; see ROADMAP, "An OSD you assemble yourself".
    put(string.format("%.0fA", T.amps), x0 + bw + r * 0.5, by + bh * 0.1 + step, r)
    put(string.format("%.0fMAH", T.mah), x0 + bw + r * 0.5, by + bh * 0.1 + step * 2, r)
    local mins = minutesLeft(T.leftMah, T.amps, frameSeconds, (T.mah or 0) - startMah, T.time,
            T.armed == 1 and (T.thr or 0) > 8)
    if mins then
        put(string.format("%d:%02d LEFT", math.floor(mins), math.floor(mins * 60) % 60),
                x0 + bw + r * 0.5, by + bh * 0.1 + step * 3, r, mins < 1.0)
    end

    -- Speed and the clock in the bottom right, where they were. The speed spent a version
    -- big in the middle over the sticks and the clock above the motors, and together with
    -- everything else that moved it added up to a screen the pilot called overloaded. One
    -- change at a time, and this corner was not the one that needed changing.
    putRight(string.format("%d", math.floor(T.kph + 0.5)), x1, y1 - step * 2 - big + r, big)
    putRight("KM/H", x1, y1 - step, r)
    putRight(string.format("%01d:%02d", math.floor(T.time / 60), math.floor(T.time) % 60),
            x1, y1, r)
    -- No throttle figure here. The stick box shows where the throttle is, and one more number
    -- in a corner that already has three was one too many. It is on the list of things the
    -- pilot will be able to switch on themselves.

    -- the four motors, and how hot the hardest-worked one is getting
    -- Bigger than they were: the figure inside now carries its unit, and four characters need
    -- a hole worth putting them in.
    local mSize = r * 1.70
    local mW = mSize * 0.80 * 4 + mSize * 0.55
    self:motors(x1 - mW, y1 - step * 3 - mW, mSize,
            { T.m1, T.m2, T.m3, T.m4 }, T.motorC, put, (T.volts or 0) * (T.amps or 0))
    if (T.motorC or 20) > 70 then
        putRight(string.format("%.0fC", T.motorC), x1 - mW - r * 0.4,
                y1 - step * 3 - mW * 0.5, r, (T.motorC or 20) > 90)
    end

    -- The camera, under the way home, in the goggles rather than in the corner of the screen.
    --
    -- This lived at the very bottom left in the game's own small font, outside the frame the
    -- pilot is actually looking at, and before that in the bottom right where the game prints
    -- its build number on top of it. Both are places you have to go and find. The angle and
    -- the field of view are adjusted in flight, with the arrows, so the reading belongs where
    -- the eye already is - and in the same font as everything else, so it reads at speed.
    local cam = VFPVDroneJ.camera()
    if cam and cam ~= "" then
        local c = splitCommas(cam, 2)
        -- The mode, the lens, and then the pack: one column over the gauge, biggest first.
        --
        -- The mode was in the top right corner, away from everything it relates to, and in the
        -- same size as a temperature. It is the one word that changes how the drone answers the
        -- sticks, so it is the big one now, and the lens sits under it because the two are what
        -- the pilot changes in flight. The angle carries the degree mark instead of the word
        -- CAM: a number with a degree sign after it is not a riddle.
        -- The mode over the pack, big: it is the one word that changes how the drone answers
        -- the sticks, and it reads at a glance from the corner of the eye.
        put(T.crashed == 1 and "CRASHED" or (T.armed == 1 and
                (T.angle == 2 and "3D" or (T.angle == 1 and "ANGLE" or "ACRO")) or "DISARMED"),
                x0, by - step * 2 - r * 0.4, big, T.crashed == 1 or T.armed == 0)

        -- And over the mode, the same size: what is hanging underneath.
        --
        -- Only when something is. An empty line there every flight would be a word the eye
        -- learns to skip, and this is the one word it must never skip - so it is absent while
        -- the drone carries nothing, white while the charge is hung and safe, and red the
        -- moment its fuse is live. Red is kept for exactly this kind of thing on this screen:
        -- one colour, so that red can mean something.
        local carrying = T.payload or 0
        if carrying >= 1 then
            -- A row of its own over the mode: white it hangs there, red it is live, and no more
            -- said about it than that. The maintainer: no seconds under it.
            local row = by - step * 2 - r * 0.4 - big * 1.1
            put(VFPVDroneJ.payloadName(T.kind or 1), x0, row, big, carrying >= 2)
            -- The one clock there is: a wick, and it takes the drone with it.
            if (T.lit or 0) == 1 and (T.fuse or -1) >= 0 then
                put(string.format("BURNS %.1fS", T.fuse), x0, row - big * 1.1, big, true)
            end
        end

        -- The lens back on one line at the top, where it was and where there is room.
        --
        -- It spent a version in the left column under the mode, on two lines with a word each,
        -- and that is how the left column came to be nine lines deep - which is the whole of
        -- what "overloaded" meant. The top left had just been emptied by moving the mode
        -- out of it; the lens fits there without crowding anything, and the degree mark does
        -- the work the word CAM used to do.
        -- Whole degrees and a whole field of view.
        --
        -- The two come across as text from the Java side, and that text started arriving with
        -- three decimal places - "25.000 FOV 100.000" - because the formatter it goes through
        -- is a formatter for diagnostics, where the decimals are the point. A screen read at
        -- speed has no use for a thousandth of a degree, and nothing here should depend on how
        -- someone else's formatter is set: the numbers are read back and printed whole.
        local function whole(text)
            local v = tonumber(text)
            return v and string.format("%d", math.floor(v + 0.5)) or tostring(text or "?")
        end

        if glyphs then
            -- An angle sign, not a ring. A ring reads as degrees and degrees are an angle or a
            -- temperature; the sign says which, and it says it before the number, the way an
            -- angle is written. The temperature column keeps the ring, and a C after it.
            local tilt = whole(c[1])
            local after = VFPVGlyph.icon(self, "angle", x0, y0 + step * 2, r, 1, 1, 1, 0.95)
            put(tilt, after, y0 + step * 2, r)
            put(string.format("FOV %s", whole(c[2])),
                    after + VFPVGlyph.width(tilt, r) + r * 0.45, y0 + step * 2, r)
        else
            put(string.format("CAM %s  FOV %s", whole(c[1]), whole(c[2])),
                    x0, y0 + step * 2, r)
        end
    end

    -- and the few that only appear when they have something to say
    local ry = y0 + step * 2
    local function note(text, bad)
        putRight(text, x1, ry, r, bad)
        ry = ry + step
    end
    --- The same, ending in degrees Celsius - the ring and the C, both of them.
    ---
    --- A bare "+3C" made the pilot stop and ask what it meant, and the ring on its own only
    --- half answered: a ring is degrees, and degrees are an angle as readily as a temperature.
    --- With the C after it there is nothing left to guess, which is why every forecast writes
    --- it that way ("+8 °C"). The angle of the camera gets its own mark instead - see the
    --- lens, which now carries an angle sign and not a ring.
    local function degreeNote(text, bad)
        local ring = textWidth("0", r)
        local tail = textWidth("C", r)
        if glyphs then
            local at = x1 - tail - ring
            putRight(text, at, ry, r, bad)
            local tr, tg, tb = tint(bad)
            VFPVGlyph.icon(self, "degrees", at, ry, r, tr, tg, tb, 0.95)
            put("C", at + ring, ry, r, bad)
        else
            putRight(text .. "C", x1, ry, r, bad)
        end
        ry = ry + step
    end
    -- Every number says what it is. A bare "+4C" in a column of other numbers is a riddle,
    -- and the whole column was riddles: the one that matters in winter looked like the one
    -- that matters in a gale.
    if math.abs(T.vspd or 0) > 1.5 then
        note(string.format("CLIMB %+.1f M/S", T.vspd))
    end
    -- The wind, in metres a second and with an arrow, the way wind is read everywhere.
    --
    -- A number alone says how hard and not which way, and which way is the half you fly by:
    -- the same five metres a second is a push out of a window or into it. The arrow points
    -- where the wind is going - where it will take the drone - and it is drawn on the screen
    -- the pilot has, through the same projection as the way home, so straight up on the
    -- picture is straight up in the world whatever the drone is doing at the time.
    --
    -- Metres a second because that is what wind is given in, and because at these speeds the
    -- numbers are small and legible: 3.4 reads, 12 km/h needs dividing in your head.
    local windMs = (T.wind or 0) / 3.6
    if windMs >= 0.3 then
        local hard = windMs > 7
        -- The arrow is the icon. That is how a forecast writes wind - an arrow and a number,
        -- no word and no picture of a gust ("↓ 13 km/h"), while the temperature beside it
        -- carries °C - and a drawn gust turned out to read as three smudges at this size. The
        -- arrow goes to the left of the number, where the forecast puts it, so every line in
        -- the column still ends flush at the right edge.
        local arrow = r * 1.7
        local label = string.format("%.1f M/S", windMs)
        if glyphs then
            putRight(label, x1, ry, r, hard)
            self:homeArrow(x1 - VFPVGlyph.width(label, r) - arrow * 0.55,
                    ry + r * 0.45, arrow, T.windDeg or 0, hard)
        else
            self:textRight("> " .. label, x1, ry, hard)
        end
        ry = ry + step
    end
    if (T.tempC or 20) < 6 or (T.tempC or 20) > 32 then
        degreeNote(string.format("AIR %+.0f", T.tempC or 20), (T.tempC or 20) < 2)
    end
    -- The pack's own temperature, which is not the air's and matters more: a pack at four
    -- degrees gives a fraction of its punch. Shown only when it has drifted from the air.
    if math.abs((T.packC or 0) - (T.tempC or 0)) > 3 then
        degreeNote(string.format("PACK %+.0f", T.packC), (T.packC or 20) < 5)
    end
    if (T.wet or 0) > 20 then note(string.format("WET %.0f%%", T.wet), (T.wet or 0) > 55) end

    -- the middle is for things that must not be missed, and nothing else
    local function middle(text, y, size, bad)
        put(text, cx - (glyphs and VFPVGlyph.width(text, size) / 2 or #text * 4), y, size, bad)
    end
    if noSignal then
        middle(T.sig <= 0 and "NO SIGNAL" or "SIGNAL WEAK", cy - boxH * 0.22, r, true)
    end
    if (T.wet or 0) > 55 and (getTimestampMs() % 1100) < 650 then
        middle("WATER IN MOTORS", cy + boxH * 0.10, r, true)
    end
    -- The sag, which is a different warning from a flat pack and was missing.
    --
    -- BATTERY LOW reads the eased voltage on purpose: a pack that dips under a punch and comes
    -- straight back is not flat, and a warning that followed every punch would mean nothing.
    -- But the dip itself is worth seeing - it is the pack telling you it cannot give what the
    -- throttle is asking for, and it is the first sign of a tired pack long before the flight
    -- is over. So the live reading gets a warning of its own, and it is allowed to flicker,
    -- because that flicker is the information.
    local liveCell = (T.volts or 0) / math.max(1, T.cells or 4)
    if liveCell > 0 and liveCell < 3.35 and not spent then
        middle("LOW VOLTAGE", cy - boxH * 0.13, r, true)
    end

    if tired then
        local period = spent and 420 or 900
        if (getTimestampMs() % period) < period * 0.62 then
            -- Above the stick boxes, not on them: the warning has to be legible, and the
            -- boxes are exactly where the eye drops to when something is wrong.
            middle("BATTERY LOW", cy + boxH * 0.16, r, true)
            if spent then middle("LAND NOW", cy + boxH * 0.16 + step, r, true) end
        end
    end


    -- bottom middle: the sticks, the throttle, the clock and whatever just happened
    -- Raised clear of the game's own bottom edge, and bigger: these are watched out of the
    -- corner of the eye while the middle of the screen is doing something else.
    -- The sticks sit just inside the bottom of the frame, where they can be caught out of the
    -- corner of the eye without taking any of the middle.
    local stickTop = y1 - 150
    self:sticks(cx, stickTop)
    local thrY = stickTop + 124
    local label = string.format("THR %d%%", T.thr)
    local labelW = glyphs and VFPVGlyph.width(label, r) or 70
    put(label, cx - 170, thrY, r)
    self:bar(cx - 170 + labelW + 12, thrY + r * 0.3, 340 - labelW, math.max(6, r * 0.35),
            T.thr / 100, false)
    if T.crashed == 1 or (T.status and T.status:find("bumped")) then
        put(T.status, cx - 120, stickTop + 124 + step, r, true)
    end
    if T.armed == 0 and T.crashed == 0 then
        local hint = T.thr > 5 and "THROTTLE DOWN TO ARM" or "ARMING - HOLD THROTTLE DOWN"
        middle(hint, cy + boxH * 0.24, r, true)
    end
    -- The way back out, always on screen: F8 is the only key that puts the drone away.
    local modeName = T.angle == 2 and "3D" or (T.angle == 1 and "ANGLE" or "ACRO")
    local line = h - 38
    if VFPVDroneJ.keyboardMode() then
        -- The keys as they are bound now, not as they were when this was written.
        local function k(id, fallback)
            local n = fallback
            pcall(function() n = Keyboard.getKeyName(keyFor(id, fallback)) end)
            return tostring(n)
        end
        local move = k("FPV Forward", Keyboard.KEY_W) .. k("FPV Left", Keyboard.KEY_A)
                .. k("FPV Back", Keyboard.KEY_S) .. k("FPV Right", Keyboard.KEY_D)
        self:text(k("FPV Drone Out", Keyboard.KEY_X) .. " land and leave", 40, h - 20)
        self:text(move .. " move   " .. k("FPV Up", Keyboard.KEY_SPACE) .. "/" .. k("FPV Down", Keyboard.KEY_LCONTROL)
                .. " up/down   mouse turns   LMB arm/drop   RMB safety", 40, line)
        line = line - 18
    else
        local out = "X"
        pcall(function() out = Keyboard.getKeyName(keyFor("FPV Drone Out", Keyboard.KEY_X)) end)
        self:text(tostring(out) .. " land and leave   F7 mode (" .. modeName .. ")", 40, h - 20)
    end
    -- Which build this is, on the screen rather than in a log.
    --
    -- Half an evening has gone to "that is still the old build": a fix gets made, installed and
    -- flown, and the flight is of the previous jar because the game was never restarted. The
    -- number changes with every commit, so one glance settles it.
    self:text("v" .. tostring(VFPVDroneJ.version()), 40, line)
    self:feedIn(w, h)
end

--- The picture coming in through static, gone in under half a second.
function VFPVOsd:feedIn(w, h)
    local t = (getTimestampMs() - (feedFrom or 0)) / VFPVOsd.FEED_MS
    if t >= 0 and t < 1 then self:static(w, h, (1 - t) * (1 - t)) end
end

--- The readings off, or back on. Off stays off for the session: it is how this pilot flies.
function VFPVDrone.toggleHud()
    VFPVDrone.hudOff = not VFPVDrone.hudOff
    return VFPVDrone.hudOff
end

--- Static over everything, the way analogue goggles show a feed that has not locked yet: full while
--- the picture is not the drone's, then fading out in under half a second, so it reads as "on" and
--- not as a fault (05.12.2026).
--- Not random: the bars move with the clock, as the glass flash does, so a replay is the same.
VFPVOsd.FEED_MS = 450
function VFPVOsd:static(w, h, a)
    -- At full strength it covers the picture entirely: there is nothing behind it worth seeing.
    self:drawRect(0, 0, w, h, a, 0.06, 0.06, 0.06)
    local bar = math.max(2, math.floor(h / 160))
    local k = math.floor(getTimestampMs() / 16)
    for i = 1, 60 do
        local y = (i * 131 + k * 977) % math.max(1, h - bar)
        local g = 0.35 + ((i * 37 + k * 53) % 60) / 100
        self:drawRect(0, y, w, bar, a * 0.8, g, g, g)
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

VFPVDrone = VFPVDrone or {}

--- Into the goggles, from the key or from the transmitter's switch.
---
--- Which drone that is, is VFPV_Thing.lua's to say.
function VFPVDrone.goOut()
    local p = getPlayer()
    -- Without the addon nothing can fly: say once, calmly, what to switch on (Literally Shotai,
    -- 19.12.2026, got a red line on every drone key and could not tell why).
    if not VFPVDroneJ.ready() then
        print("[FPVDrone] take-off asked, the addon is not connected")
        if p then pcall(function() p:setHaloNote(getText("UI_VFPV_NoAddon"), 255, 200, 120, 600) end) end
        return
    end
    -- A drone in the hands is the one meant (27.11.2026: with one lying connected, F8 sent
    -- that one up instead). flyThis lets go of the lying one and comes back here.
    -- A stale pick from a menu does not outrank the hand; once picked, the same one is not again.
    local parked = ((VFPVDroneJ.parkedAt and VFPVDroneJ.parkedAt()) or "") ~= ""
    local h = parked and p and VFPVDrone.inHand and VFPVDrone.inHand(p)
    if h and (h:getModData().fpvId or "?") ~= VFPVDrone.want and VFPVDrone.flyThis then
        VFPVDrone.flyThis(h)
        return
    end
    local ok, how = pcall(function() return p and VFPVDrone.nextLaunch and VFPVDrone.nextLaunch(p) end)
    if not ok then how = nil end
    local function go()
        local me = getPlayer()
        if not me or VFPVDroneJ.flying() then return end
        VFPVDrone.sendUp(me, playerYawDegrees(me), how)
    end
    if VFPVWear and VFPVWear.out then VFPVWear.out(go, how) else go() end
end

--- What the key makes of the Payload. On the ground it is hung and taken off, and is never live; in
--- the air it goes live and back to safe, and comes off only by being dropped. One round of
--- three - off, hung, live, off - made a hung charge vanish in flight and come alive in the hand.
function VFPVDrone.nextPayload(now, inTheAir)
    if now == 0 then return inTheAir and 0 or 1 end
    if inTheAir then return now == 1 and 2 or 1 end
    return 0
end

--- Whether the take-off key means something else right now, so that the drone stays down.
---
--- X racks a gun, trots a horse (HorseMod) and calls off a throw (Advanced Throwables). A pilot
--- who wanted a round in the chamber and got goggles over their eyes is a dead pilot
--- (23.12.2026). Only while the key really is shared: moved elsewhere, it takes off gun or no gun.
local gunTold = false
local function handsWanted(p, key)
    if not p then return false end
    if p:isAiming() or p:getVariableBoolean("HorseRiding") then return true end
    local gun = p:getPrimaryHandItem()
    if not (gun and instanceof(gun, "HandWeapon") and gun:isRanged()) then return false end
    local rack = 0
    pcall(function() rack = getCore():getKey("Rack Firearm") end)
    if rack ~= key then return false end
    -- Once a session, and only to somebody dressed to fly: otherwise it is a line on every shot.
    if not gunTold and VFPVWear and not VFPVWear.missing(p) then
        gunTold = true
        pcall(function() p:setHaloNote(getText("UI_VFPV_GunInHands"), 255, 200, 120, 400) end)
    end
    return true
end

--- And the other way about: X in the air lands, and must not leave a rack waiting for the hands
--- to come free - it threw a good round out as the goggles came off.
if ISReloadWeaponAction and ISReloadWeaponAction.canRack and not VFPVDrone.canRackWas then
    VFPVDrone.canRackWas = ISReloadWeaponAction.canRack
    function ISReloadWeaponAction.canRack(gun)
        if VFPVDroneJ and VFPVDroneJ.ready() and VFPVDroneJ.flying() then return false end
        return VFPVDrone.canRackWas(gun)
    end
end

local function onKey(key)
    if not VFPVDroneJ then return end

    -- The setup window first, and before the check below.
    --
    -- Setting a transmitter up happens before any of the flying: in a plain game, with Viewpoint
    -- not started and no drone anywhere. This used to sit behind "is the addon attached", so in
    -- that game F10 did nothing at all - no window, no message, nothing to tell the pilot why.
    -- Everything else here commands a drone and does need the addon.
    if key == keyFor("FPV Setup", Keyboard.KEY_F10) then
        if VFPVSetup and VFPVSetup.toggle then
            VFPVSetup.toggle()
        else
            print("[FPVDrone] F10: the setup window is not loaded (VFPV_Setup.lua), doing nothing")
        end
        return
    end

    -- With the game's own menu up the keys are the menu's.
    if MainScreen and MainScreen.instance and MainScreen.instance:getIsVisible() then return end

    -- Nothing below this line works without the addon, and until now the key simply did
    -- nothing - which is how a whole evening went on the pilot pressing F8 at a drone that was
    -- never there. Viewpoint keeps an addon switched off after its jar changes until it is
    -- accepted again, so after every build of ours this is exactly the state the game is in,
    -- and silence is the worst possible answer to it.
    -- Without the addon the keys stay quiet: they are W, A, Space and friends, and a red line on
    -- every one of them while walking about was the tester's first complaint (Literally Shotai,
    -- 19.12.2026). Only taking off says what is missing - goOut does.
    if not VFPVDroneJ.ready() then
        if key == keyFor("FPV Drone Out", Keyboard.KEY_X) and not handsWanted(getPlayer(), key) then VFPVDrone.goOut() end
        return
    end
    if key == keyFor("FPV Drone Out", Keyboard.KEY_X) then
        if VFPVDroneJ.flying() then
            VFPVDroneJ.land()
        elseif not handsWanted(getPlayer(), key) then
            VFPVDrone.goOut()
        end
    elseif key == keyFor("FPV Arm", Keyboard.KEY_F9) then
        VFPVDroneJ.arm(T.armed ~= 1)
    elseif key == keyFor("FPV Collisions", 0) then
        print("[FPVDrone] collision view: " .. tostring(VFPVDebug.toggleHitboxes()))
    elseif key == keyFor("FPV Target", Keyboard.KEY_COMMA) then
        VFPVDroneJ.target()
    elseif key == keyFor("FPV Fire", 0) and VFPVDroneJ.keyboardMode() then
        VFPVDroneJ.fire()
    elseif key == keyFor("FPV Drop", Keyboard.KEY_PERIOD) then
        VFPVDroneJ.drop()
    elseif key == keyFor("FPV Beeper", 0) then
        VFPVDroneJ.beep()
    elseif key == keyFor("FPV Payload", 0) then
        VFPVDroneJ.payload(VFPVDrone.nextPayload(T.payload or 0, VFPVDroneJ.flying()))
    elseif key == keyFor("FPV Flight Mode", Keyboard.KEY_F7) then
        VFPVDroneJ.mode(T.angle ~= 1)
    elseif key == keyFor("FPV HUD", Keyboard.KEY_F8) then
        VFPVDrone.toggleHud()
    end
end

--- A key held, asked of the keyboard itself as well as of the game (04.12.2026: Space never
--- climbed - Advanced Movement hides its jump key, Space, from the game's KeyboardState while it
--- moves the character, and the game's isKeyDown said no).
local function held(k)
    if isKeyDown(k) then return true end
    local ok, raw = pcall(function() return Keyboard.isKeyDown(k) end)
    return ok and raw == true
end

local function keyAxis(negative, positive)
    local v = 0
    if held(negative) then v = v - 1 end
    if held(positive) then v = v + 1 end
    return v
end

-- The mouse turns the drone on the keyboard: how far it moved since the last tick, and back to the
-- middle so that it never runs into the edge of the screen. The first look only finds the middle.
local MOUSE_YAW = 1 / 30                  -- of full yaw stick, per pixel a tick
local mouseSeen = false
local function mouseYaw()
    local cx = math.floor(getCore():getScreenWidth() / 2)
    local cy = math.floor(getCore():getScreenHeight() / 2)
    local dx = getMouseX() - cx
    setMouseXY(cx, cy)
    if not mouseSeen then mouseSeen = true return 0 end
    return math.max(-1, math.min(1, dx * MOUSE_YAW))
end

--- Keys for the easy flight: W S ahead and back, A D aside, Space up, C down; the mouse or the
--- arrows turn. The character hears none of them while it flies (fpvaddon.Hands).
local clickWas, rightWas = false, false
function VFPVDrone.keyboardSticks()
    -- The mouse turns it too, read in Java (Drone.mouseDX): Viewpoint holds the cursor in first person.
    local yaw = keyAxis(Keyboard.KEY_LEFT, Keyboard.KEY_RIGHT)
    VFPVDroneJ.keys(keyAxis(keyFor("FPV Down", Keyboard.KEY_LCONTROL), keyFor("FPV Up", Keyboard.KEY_SPACE)),
                   keyAxis(keyFor("FPV Left", Keyboard.KEY_A), keyFor("FPV Right", Keyboard.KEY_D)),
                   keyAxis(keyFor("FPV Back", Keyboard.KEY_S), keyFor("FPV Forward", Keyboard.KEY_W)), yaw)
    -- The left button fires, on the press. Not with the setup window open: that click is for it.
    local click = false
    pcall(function() click = isMouseButtonDown(0) end)
    if click and not clickWas and not (VFPVSetup and VFPVSetup.instance) then VFPVDroneJ.fire() end
    clickWas = click
    -- The right button is the safety: on and off, under the same ten seconds and three metres as
    -- the switch on a radio (28.11.2026). Left still drops or primes.
    local right = false
    pcall(function() right = isMouseButtonDown(1) end)
    if right and not rightWas and not (VFPVSetup and VFPVSetup.instance) and (T.payload or 0) > 0 then
        VFPVDroneJ.payload(T.payload == 2 and 1 or 2)
    end
    rightWas = right
end

-- ---------------------------------------------------------------- sound

local wasCrashed = false


--- Hand this client's own drone to the sound layer, and to the other players if there are any.
--- Everything about how it is actually heard lives in VFPV_Sound.lua, which knows nothing about
--- whose drone it is - that is what makes other people's drones a matter of adding rows.
local function soundTick(flying)
    local me = getPlayer()
    local owner = me and me:getUsername() or "me"
    if not flying then
        VFPVSound.gone(owner)
        VFPVNet.mine(nil)
        VFPVSound.sweep()
        wasCrashed = false
        return
    end

    local s = {
        x = T.wx or 0, y = T.wy or 0, z = T.wlevel or 0,
        throttle = T.thr or 0, armed = T.armed == 1,
        kind = VFPVDrone.flyingType or "VFPVBleatley",   -- its own motors: a whoop sounds like one
    }
    VFPVSound.seen(owner, s)
    VFPVNet.mine(s)

    if T.crashed == 1 and not wasCrashed then
        wasCrashed = true
        VFPVSound.bang(s.x, s.y, s.z)
        if isClient() then
            sendClientCommand("VFPVDrone", "bang", { x = s.x, y = s.y, z = s.z })
        end
    elseif T.crashed == 0 then
        wasCrashed = false
    end
    VFPVSound.sweep()
end

local function tryNum(f, fallback)
    local ok, v = pcall(f)
    if ok and type(v) == "number" then return v end
    return fallback
end

--- The weather's wind, pushed to the flight model: it is what makes hovering a job of work.
--- Said once a session: what the game's own weather can actually do.
---
--- The scale of the wind the drone feels is a setting, and setting it blind is guesswork - a
--- coefficient means nothing without knowing what it multiplies. So the game is asked for its
--- own ceiling and the answer goes in the log, where it can be read against the flight.
local saidMaxWind = false

--- The server's say (sandbox, 09.12.2026: "realistic by default, can be turned off"):
--- how much of the wind, how fast a pack runs down, how often a wet motor misses, by number.
local SERVER_WIND, SERVER_DRAIN, SERVER_RAIN = { 1, 0.5, 0 }, { 1, 0.5, 1.5 }, { 1, 0.5, 0 }
function VFPVDrone.serverRules()
    local s = SandboxVars and SandboxVars.VFPVDrone or {}
    return SERVER_WIND[s.Wind] or 1, SERVER_DRAIN[s.Battery] or 1, SERVER_RAIN[s.Rain] or 1
end

local function pushWind()
    VFPVDroneJ.rules(VFPVDrone.serverRules())
    local cm = getClimateManager()
    if not cm then return end
    if not saidMaxWind then
        saidMaxWind = true
        local most = tryNum(function() return cm:getMaxWindspeedKph() end, nil)
        if most then
            print(string.format("[FPVDrone] weather: the game's wind tops out at %.0f km/h", most))
        end
    end
    local kph = tryNum(function() return cm:getWindspeedKph() end, nil)
    if not kph then
        kph = tryNum(function() return cm:getWindIntensity() * cm:getMaxWindspeedKph() end, 0)
    end
    local deg = tryNum(function() return cm:getWindAngleDegrees() end, nil)
    if not deg then
        deg = tryNum(function() return cm:getWindAngleIntensity() * 360 end, 0)
    end
    VFPVDroneJ.wind(kph, deg)

    -- And the rest of the weather, which the pack and the airframe care about more than the
    -- pilot does: a cold pack is a small pack, and water in the motors ends the afternoon.
    local p = getPlayer()
    local temp = tryNum(function() return cm:getAirTemperatureForCharacter(p) end, nil)
    if not temp then temp = tryNum(function() return cm:getTemperature() end, 20) end
    local wet = tryNum(function() return cm:getPrecipitationIntensity() end, 0)
    -- Snow is dry until something melts it: it bounces off a cold frame, and only what lands on a
    -- motor is water. Taken for rain, two minutes of winter had the drone soaked through.
    if tryNum(function() return cm:getPrecipitationIsSnow() and 1 or 0 end, 0) == 1 then wet = wet * 0.2 end
    VFPVDroneJ.weather(temp, wet)
end

--- Does this square stop a drone flying at `high` metres above its floor?
---
--- Asking the square "are you solid" was too blunt, and the pilot found it at once: a table
--- is knee high and a square holding one answers yes, so there was an invisible wall standing
--- over every table, right up to the ceiling. A wall is a wall at any height; furniture is
--- only in the way of something flying at furniture height.
---
--- And a window that is broken or open is not in the way at all. That is not a special case
--- bolted on - it falls straight out of asking the square what is actually there - and it is
--- the thing that makes a house worth flying into.
--- How tall the things standing on this square are, in metres. Zero when it is bare floor.
---
--- The game stores a surface height for anything you can put a mug on, in sprite pixels over
--- ninety six of a storey - which is how it knows where to draw the mug. That is exactly the
--- number a drone needs, and it is the difference between a table being knee high and being
--- a column up to the ceiling.
--- How fast a drone has to be going to take a pane with it is the flight model's business now
--- (fpv.Drone.breaksGlass): it is the one that knows the speed into the glass rather than the
--- speed over the ground, and it has to decide in the same breath whether to stop the drone.
local STOREY = 2.4494895935058594          -- metres in one floor, as the flight model counts
--- Where a window opening starts and stops, over the floor it is in: waist height to a little
--- over head height. Under the sill and over the lintel there is wall, glass or no glass.
local SILL = 0.85
local LINTEL = 2.05
local function furnitureTop(sq)
    local top = 0
    pcall(function()
        local objects = sq:getObjects()
        for i = 0, objects:size() - 1 do
            local o = objects:get(i)
            local off = o:getSurfaceOffsetNoTable()
            if off and off > 0 then
                local metres = off / 96.0 * STOREY
                if metres > top then top = metres end
            end
        end
    end)
    return top
end

--- Does what stands here stand on legs, with air under its top? Only a table does. A bed is
--- as low as one and the game calls it see-through and solid the same way, and it is a block
--- down to the floor (08.12.2026: "from the side I fly through it").
function VFPVDrone.onLegs(sq)
    local legs = false
    pcall(function()
        local objects = sq:getObjects()
        for i = 0, objects:size() - 1 do
            if objects:get(i):isTableSurface() then legs = true end
        end
    end)
    return legs
end


--- How high what stands here is, for WorldRules.squareBlocks: below nought when it stands on
--- the floor rather than on legs, so there is nothing to fly under.
function VFPVDrone.squareTop(sq)
    local top = furnitureTop(sq)
    if top > 0 and not VFPVDrone.onLegs(sq) then top = -top end
    return top
end

--- Is the way from one square to the next shut to a drone flying `high` over the floor?
---
--- The game keeps this properly and we were not asking. A wall is not a square that is solid,
--- it is a line between two squares - and `isBlockedTo` is exactly the question "can anything
--- get from here to there". Walls, closed windows and shut doors all answer yes to it, which
--- is why every wall in town used to be thin air to us.
---
--- Then three things have to be taken back off that answer, because it is a person's answer
--- and a drone is not a person. A smashed or open window still stops them, since a person
--- climbs through a window rather than walking through it. A frame with no glass left is a
--- hole. And a fence is something they climb over, which a drone flies over.
---
--- The order below is not arbitrary. Glass is asked about before climbing, because the game
--- groups windows with the things you can climb, and a pane that only stopped the drone below
--- waist height would be flown straight over at speed instead of being smashed.
---
--- Returns two things: whether the way is shut, and whether what shuts it is glass. The flight
--- model wants the second one, because a pane is the one wall it is allowed to go through.
--- What is on a square, as six yes-or-no answers and a height.
---
--- This file no longer decides anything about the world. It stands on the game thread, which
--- is the only thread allowed to ask, and reports what it saw; fpv.WorldRules says what that
--- means for a drone. The split is not tidiness - it is that rules living here could not be
--- tested, because a test cannot start Project Zomboid, and over one evening five of them
--- quietly stopped working. Facts are cheap to gather and impossible to get subtly wrong.
---
--- The bits are WorldRules.TREE, SOLID, TRANS and SQUARE_WINDOW, in that order.
--- Is there a window on the line between these two squares? Asked of both, because a window
--- belongs to one of them and which one is not ours to guess.
local function hasWindowBetween(a, b)
    if not a or not b then return false end
    return tryNum(function() return a:getWindowTo(b) and 1 or 0 end, 0) == 1
            or tryNum(function() return b:getWindowTo(a) and 1 or 0 end, 0) == 1
end

--- Where the drone is, in metres over the world. The level it reports is fractional.
local function droneHeightM()
    return (T.wlevel or 0) * STOREY
end

--- The surface of a staircase or a ramp in this square, in metres over the world, or nil.
---
--- ax, ay say where inside the square to measure, 0 to 1: on a staircase the height is
--- different at the two ends, and that difference is the whole point of a staircase.
---
--- Asked in three ways on purpose, because two of them can fail for reasons that have nothing
--- to do with there being a staircase. The two questions used to be one `or` expression inside
--- one pcall, so either method missing lost both answers; and the height used to come only
--- from getApparentZ, which takes two floats, so if the bridge would not hand it two floats
--- there was no staircase as far as this mod was concerned.
---
--- All of these are real methods of IsoGridSquare in this build - read out of the class file,
--- not remembered. getApparentZ(fx, fy) is the exact one: it lerps between 0.01, 0.33, 0.66
--- and 1 by which of stairsB*/stairsM*/stairsT* the square holds, and returns the level plus
--- that fraction, so it is already a height over the world. getStairsHeightMin/Max give the
--- same fractions for the square as a whole, without the level and without arguments, which is
--- why they make an honest fallback.
local function rampSurface(sq, ax, ay)
    if not sq then return nil end
    local stairs = tryNum(function() return sq:HasStairs() and 1 or 0 end, 0) == 1
    if not stairs then
        stairs = tryNum(function() return sq:hasSlopedSurface() and 1 or 0 end, 0) == 1
    end
    if not stairs then return nil end
    local z = tryNum(function() return sq:getApparentZ(ax or 0.5, ay or 0.5) end, nil)
    if not z then
        local lvl = tryNum(function() return sq:getZ() end, 0)
        local lo = tryNum(function() return sq:getStairsHeightMin() end, nil)
                or tryNum(function() return sq:getSlopedSurfaceHeightMin() end, nil)
        local hi = tryNum(function() return sq:getStairsHeightMax() end, nil)
                or tryNum(function() return sq:getSlopedSurfaceHeightMax() end, nil)
        if not lo or not hi then return nil end
        z = lvl + (lo + hi) * 0.5
    end
    return z * STOREY
end

--- How far over the drone a surface may be and still count as something to stand on. Above
--- this it is the side of the staircase, which is a wall.
local STEP_UP = 0.35

--- What stands in a square, and how tall it is.
---
--- ax, ay are where inside the square to measure, from 0 to 1 - the point nearest the drone.
--- It only matters on a staircase, where the height is different at the two ends of the square.
--- A chair on this square, and which way somebody sitting on it looks: 0 north, 1 east, 2 south,
--- 3 west. Nil when there is none. By the name the game gives the sprite, which is what its own
--- menus go by; a chair with no facing is one with its back to the north.
local FACES = { N = 0, E = 1, S = 2, W = 3 }
local function chairOn(sq)
    local found = nil
    pcall(function()
        local objects = sq:getObjects()
        for i = 0, objects:size() - 1 do
            local props = objects:get(i):getProperties()
            local name = props and props:get("CustomName")
            if name and (string.find(name, "Chair") or string.find(name, "Stool")) then
                found = FACES[props:get("Facing") or "S"] or 2
            end
        end
    end)
    return found
end

--- What stands on a square to be landed on or flown under: how high, and whether there is room
--- beneath. Nil when there is nothing. Metres over the storey; ax, ay where in the square.
---
--- A table's top is floor from above and a low ceiling from under, and only its edge is a wall.
--- All of it used to be wall, for a hand over the top and a hand under it, so coming down on a
--- table was being pushed off it.
function VFPVDrone.furnitureAt(sq, ax, ay)
    if not sq or tryNum(function() return sq:isSolidTrans() and 1 or 0 end, 0) ~= 1 then return nil end
    if chairOn(sq) then
        if ax > 0.2 and ax < 0.8 and ay > 0.2 and ay < 0.8 then return 0.45, true end
        return nil
    end
    local top = furnitureTop(sq)
    if top <= 0 then top = 0.95 end
    return top, top <= 0.85
end

local function squareFacts(sq, hasWindow, ax, ay)
    if not sq then return 0, 0 end
    local f = 0
    if tryNum(function() return sq:HasTree() and 1 or 0 end, 0) == 1 then f = f + 1 end
    if tryNum(function() return sq:isSolid() and 1 or 0 end, 0) == 1 then f = f + 2 end
    if tryNum(function() return sq:isSolidTrans() and 1 or 0 end, 0) == 1 then f = f + 4 end
    if f >= 4 then
        local faces = chairOn(sq)
        if faces then f = f + 32 + 64 * faces end
    end
    -- Whether a window stands on this square is asked of its neighbours, not of it.
    --
    -- sq:getWindow() with no argument answers nothing in this build: two thousand squares went
    -- past without it finding one, while getWindowTo on the very same squares finds them. A
    -- window is an edge, so the edge is what has to be asked, and the caller - which already
    -- has the neighbours in hand - passes the answer in.
    if hasWindow then f = f + 8 end

    -- A staircase, and how high its step is right here.
    --
    -- getApparentZ is where the game would set an object down at that spot inside the square,
    -- in storeys: on a staircase that is the step, so it rises across the square and across
    -- the flight. Reported as its own thing rather than as furniture, because a square may
    -- have both a staircase and a window beside it, and furniture is ignored on a window
    -- square on purpose - a window frame reads as see-through-and-solid across the whole
    -- square and would otherwise brick up the opening.
    -- A staircase in the way - which is the same staircase that is floor from above.
    --
    -- One sloped surface read two ways, which is what "count the diagonal" means. Where the
    -- step is at or below the drone, it is floor, and pushLevels sends it as the floor under
    -- the drone. Where it is above the drone by more than a stride, the drone is looking at
    -- the side of a staircase, and the side of a staircase is a wall.
    --
    -- Nothing here is a height, so nothing can be measured from the wrong storey. That was
    -- the fault twice over: the step came as "so much above my storey" and was turned back
    -- into a height from whichever storey the drone happened to be in, so crossing a storey
    -- line while over the steps moved the floor two and a half metres and threw the drone
    -- after it.
    --
    -- And only the riser the drone would actually hit, not the whole flight above it. A step
    -- over your head by more than a metre is the underside of the staircase, and under a
    -- staircase there is room: in the recording the drone sat at 4.97 metres with the step at
    -- 6.92 - two metres over its head - and the square was still a wall, so it hung there
    -- scraping. "I get stuck again" is that. Between a stride and a metre and a third is a riser
    -- you are about to fly into; above that is a ceiling you fly under.
    local rampM = rampSurface(sq, ax, ay)
    local overhead = rampM and (rampM - droneHeightM()) or 0
    if rampM and overhead > STEP_UP and overhead < 1.3 then
        -- Unless there is a flight under the drone in this same column. Then this is the next
        -- flight up, a storey over the steps being climbed, and not a riser in front of it. It
        -- stopped the climb on every storey but the last, which has no next flight.
        local lower = tryNum(function()
            local b = getCell():getGridSquare(sq:getX(), sq:getY(), sq:getZ() - 1)
            return rampSurface(b, ax, ay)
        end, nil)
        if not (lower and lower <= droneHeightM() + STEP_UP) then f = f + 16 end
    end

    -- Only worth measuring when something see-through and solid is standing there - and on a
    -- staircase square, the height reported is the staircase's own surface over the world
    -- rather than furniture over the storey. Nothing decides anything by it there (a ramp
    -- square is settled before furniture is looked at), but the black box writes this column
    -- out, and a staircase whose height never arrives is exactly the fault worth seeing.
    local top = 0
    if rampM then top = rampM
    elseif f % 8 >= 4 then top = VFPVDrone.squareTop(sq) end
    return f, top
end

--- Is the wall between two squares only a gable - the triangle under the end of a pitched roof?
---
--- The game calls it a wall like any other, floor to ceiling, so over a garage there stood one
--- straight up into the sky (11.12.2026: "I run into an invisible wall", over a roof; the
--- recording stopped dead at 4.5 metres, two over the garage, on the line of its
--- walls_exterior_roofs_05). ponytail: flown through whole, because its slope is not known here;
--- give it a height when the roof's shape is. A real wall on the same line keeps the line a wall.
function VFPVDrone.gableOnly(a, b)
    if not a or not b then return false end
    local gable, real = false, false
    pcall(function()
        -- A wall on the north side belongs to the square south of the line, on the west side to
        -- the one east of it.
        local own, side = a, "WallN"
        if a:getX() ~= b:getX() then
            side = "WallW"
            if b:getX() > a:getX() then own = b end
        elseif b:getY() > a:getY() then own = b end
        local objects = own:getObjects()
        for i = 0, objects:size() - 1 do
            local spr = objects:get(i):getSprite()
            local p = spr and spr:getProperties()
            if p and (p:has(IsoFlagType[side]) or p:has(IsoFlagType.WallNW)) then
                local name = spr:getName() or ""
                if name:sub(1, 21) == "walls_exterior_roofs_" then gable = true else real = true end
            end
        end
    end)
    return gable and not real
end

--- What is on the line between two squares, as six yes-or-no answers.
---
--- The bits are WorldRules.WINDOW, GONE, FRAME, BLOCKED, DOOR_OPEN and HOPPABLE.
---
--- A window belongs to one of the two squares and which one is not ours to guess, so both are
--- asked. IsOpen, with the capital, is the name on IsoWindow - isOpen does not exist there,
--- and calling it threw inside the very pcall meant to be reading it, so every open window
--- counted as whole glass for weeks.
local function edgeFacts(a, b)
    if not a or not b then return 0 end
    local f = 0
    local window = nil
    pcall(function() window = a:getWindowTo(b) end)
    if not window then pcall(function() window = b:getWindowTo(a) end) end
    if window then
        f = f + 1
        if tryNum(function()
                    return (window:isDestroyed() or window:isSmashed() or window:IsOpen())
                            and 1 or 0
                end, 0) == 1 then f = f + 2 end
    elseif tryNum(function() return a:getWindowFrameTo(b) and 1 or 0 end, 0) == 1
            or tryNum(function() return b:getWindowFrameTo(a) and 1 or 0 end, 0) == 1 then
        f = f + 4
    end
    -- Not isBlockedTo. That is these three and isStairBlockedTo, and the fourth is a rule about
    -- legs: from the top step of a flight a person goes up and not straight on, so the game shuts
    -- that side of the square, from floor to ceiling. Read as a wall it stood across every
    -- landing, and the next flight up, whose top step is in the same column, stood over it.
    if tryNum(function()
                return ((a:isWallTo(b) and not VFPVDrone.gableOnly(a, b)) or a:isWindowBlockedTo(b) or a:isDoorBlockedTo(b)) and 1 or 0
            end, 0) == 1 then f = f + 8 end
    local door = nil
    pcall(function() door = a:getDoorTo(b) end)
    if not door then pcall(function() door = b:getDoorTo(a) end) end
    if door and tryNum(function() return door:IsOpen() and 1 or 0 end, 0) == 1 then f = f + 16 end
    if tryNum(function() return a:isHoppableTo(b) and 1 or 0 end, 0) == 1 then f = f + 32 end
    return f
end

--- The model pack's shapes in place of the tiles (08.12.2026: "fly under tables, between
--- the bars of a railing; if you hit it, you hit it"). This side says what stands on a square and what each
--- thing blocks; fpv.Drone.meshFacts decides, and only once fpv.Meshes has read the pack.
---
--- What a thing blocks belongs to its sprite and never changes, so it is asked once a sprite. The
--- bits are Drone.MESH_SQUARE, MESH_NORTH, MESH_WEST, MESH_KEEP and MESH_BOUND. A wall, a door, a
--- window, a staircase and a tree keep the tiles' rules whatever the pack draws for them: glass
--- has to break, and a staircase made of boxes is a trap (WorldRules, on RAMP).
local MESH_SQUARE, MESH_NORTH, MESH_WEST, MESH_KEEP, MESH_BOUND = 1, 2, 4, 8, 16
local MESH_FLAGS = {
    [MESH_SQUARE] = { "solid", "solidtrans" },
    [MESH_NORTH] = { "collideN", "HoppableN", "TallHoppableN", "WallN", "WallNW", "WallNTrans",
                     "DoorWallN", "doorN", "windowN", "WindowN" },
    [MESH_WEST] = { "collideW", "HoppableW", "TallHoppableW", "WallW", "WallNW", "WallWTrans",
                    "DoorWallW", "doorW", "windowW", "WindowW" },
    [MESH_KEEP] = { "WallN", "WallW", "WallNW", "WallNTrans", "WallWTrans", "WallSE", "DoorWallN",
                    "DoorWallW", "doorN", "doorW", "windowN", "windowW", "WindowN", "WindowW" },
}
local MESH_KEEP_TYPES = { "wall", "doorFrN", "doorFrW", "doorN", "doorW", "windowFN", "windowFW",
                          "stairsBN", "stairsMN", "stairsTN", "stairsBW", "stairsMW", "stairsTW", "tree" }
local meshRoles = {}

--- Drawn by the pack and blocking nothing in the game: still in the way, by its shape
--- (09.12.2026: a basketball hoop, poles and the builders' railings flown straight through). Not
--- what lies flat or is only paint - nothing to hit there - and not bushes and plants, which
--- would catch the drone in every hedge.
local MESH_SOFT = { "floors_", "floor_", "rugs_", "blends_", "overlay_", "object_snow_overlay",
                    "d_floorleaves", "brokenglass", "papernotices", "f_bushes", "vegetation_" }
function VFPVDrone.meshSolidByShape(name)
    for _, p in ipairs(MESH_SOFT) do
        if name:sub(1, #p) == p then return false end
    end
    return true
end
function VFPVDrone.meshRolesOf(spr)
    local name = spr:getName()
    if not name then return 0, nil end
    if meshRoles[name] then return meshRoles[name], name end
    local r = MESH_KEEP             -- whatever cannot be read keeps the tiles' rules
    pcall(function()
        local p, got = spr:getProperties(), 0
        for bit, flags in pairs(MESH_FLAGS) do
            for _, flag in ipairs(flags) do
                if p:has(IsoFlagType[flag]) then got = got + bit break end
            end
        end
        local t = spr:getType()
        for _, kind in ipairs(MESH_KEEP_TYPES) do
            if got % 16 < MESH_KEEP and t == IsoObjectType[kind] then got = got + MESH_KEEP end
        end
        if VFPVDroneJ.meshed(name) == true then
            got = got + MESH_BOUND
            if got % 16 == 0 and VFPVDrone.meshSolidByShape(name) then got = got + MESH_SQUARE end
        elseif (got == MESH_NORTH or got == MESH_WEST or got == MESH_NORTH + MESH_WEST)
                and VFPVDroneJ.trace(spr, name, got ~= MESH_WEST, got ~= MESH_NORTH) == true then
            -- No model, only a line it stands on: its own picture is its shape (Meshes.trace).
            got = got + MESH_BOUND
        end
        r = got
    end)
    meshRoles[name] = r
    -- Once a sprite: what the drone will fly straight through and why - no model in the pack and
    -- nothing in the game's own rules - so the next "right through" comes with its name.
    if r == 0 and VFPVDrone.meshSolidByShape(name) then print("[FPVDrone] no shape, flown through: " .. name) end
    return r, name
end

--- One square as Drone.meshFacts reads it: "roles,lift cm,sprite;" for everything on it that
--- blocks something or keeps the tiles' rules, or nothing at all when the pack draws none of
--- what blocks there - then the tiles rule it and there is nothing to send.
function VFPVDrone.meshSquare(sq)
    local out, n, drawn = {}, 0, false
    local objects = sq:getObjects()
    for i = 0, objects:size() - 1 do
        local o = objects:get(i)
        local spr = o and o:getSprite()
        local r, name = 0, nil
        if spr then r, name = VFPVDrone.meshRolesOf(spr) end
        if r % 16 > 0 then
            local lift = 0
            if r >= MESH_BOUND and r % 16 < MESH_KEEP and r % MESH_KEEP > 0 then
                drawn = true
                -- Set on something, as Viewpoint lifts it (WorldMesher.rise).
                lift = tryNum(function() return o:getRenderYOffset() end, 0) / 96 * STOREY
            end
            n = n + 1
            out[n] = string.format("%d,%d,%s;", r, math.floor(lift * 100 + 0.5), name)
        end
    end
    return drawn and table.concat(out) or ""
end

local PACK = "PZVoxelStudioViewpoint"

--- Is the pack there and read? Asked of the game once, of Java until it says yes.
local meshWanted, meshReady = nil, false
function VFPVDrone.meshesOn()
    if meshWanted == nil then
        meshWanted = false
        -- Installed is enough. Viewpoint reads every model pack at the start of the game, for
        -- every save, and draws it: the maintainer's save listed five mods, the pack not among them, and the
        -- log had all five of its packages loaded and drawn (09.12.2026).
        -- ponytail: a pack installed but switched off in the main menu is read here and not drawn
        -- by Viewpoint; ask Viewpoint which packs it loaded if that ever matters.
        local info = getModInfoByID(PACK)
        if info then meshWanted = VFPVDroneJ.meshPack(info:getDir()) == true end
        print("[FPVDrone] model pack: " .. (info and ("at " .. tostring(info:getDir())) or "not installed")
              .. ", " .. (meshWanted and "read" or "not used"))
    end
    if meshWanted and not meshReady then meshReady = VFPVDroneJ.meshesReady() == true end
    return meshReady
end

--- A square's piece, remembered: what stands on a square changes about never, and asking costs
--- three calls an object. Asked again when the count of things changes, and every second anyway.
local meshCache, meshCached, meshFrame = {}, 0, 0
local function meshPiece(sq, x, y, z)
    local key = x + y * 65536 + (z + 64) * 4294967296
    local n = tryNum(function() return sq:getObjects():size() end, -1)
    local c = meshCache[key]
    if c and c.n == n and meshFrame - c.at < 60 then return c.s end
    local ok, s = pcall(VFPVDrone.meshSquare, sq)
    if not c then
        meshCached = meshCached + 1
        if meshCached > 400 then meshCache, meshCached = {}, 0 end
    end
    meshCache[key] = { n = n, s = ok and s or "", at = meshFrame }
    return ok and s or ""
end

--- What stands between the pilot and the drone, gathered square by square.
---
--- Distance alone is the wrong model for a 5.8 GHz link. A drone two streets away with a clear
--- line is fine; the same drone a hundred metres away behind a brick wall is not. Walking the
--- line and reporting what it crosses is how this is really decided, and it is what makes
--- slipping behind a building feel like slipping behind a building.
---
--- It used to sample every two metres, which gets both halves wrong: most boundaries on the
--- line were never looked at, and the ones that were got asked about between squares that are
--- not neighbours, which is not a question the game can answer. A wall is a line between two
--- squares that touch, so the walk visits squares that touch. That costs more, which is why it
--- runs on the slow tick - three times a second against sixty, for a figure the flight model
--- eases over a second anyway.
local LINK_STEPS = 64
local function pushLinkPath()
    local cell = getCell()
    local me = getPlayer()
    if not cell or not me or not T.wx then return end
    local px, py, pz = me:getX(), me:getY(), me:getZ()
    local dx, dy, dz = (T.wx or px) - px, (T.wy or py) - py, (T.wlevel or pz) - pz
    local far = math.sqrt(dx * dx + dy * dy)
    if far < 1 then VFPVDroneJ.linkFacts("") return end

    local steps = math.min(LINK_STEPS, math.max(1, math.ceil(far)))
    local out, n = {}, 0
    local was = cell:getGridSquare(math.floor(px), math.floor(py), math.floor(pz))
    for i = 1, steps do
        local t = i / steps
        local sq = cell:getGridSquare(math.floor(px + dx * t), math.floor(py + dy * t),
                math.floor(pz + dz * t + 0.5))
        if sq and sq ~= was then
            n = n + 1
            -- The window bit does not matter at chest height on a radio line, so it is not
            -- worth four more questions a step to work it out.
            out[n] = string.format("%02x%x", edgeFacts(was, sq), squareFacts(sq, false))
            was = sq
        end
    end
    VFPVDroneJ.linkFacts(table.concat(out))
end

--- Walls, windows and trees around the drone. The game thread is the one allowed to ask the
--- world, so it reads the 3x3 of squares under and beside the drone and hands the patch over;
--- the flight model turns that into a hit when the airframe's own width reaches one.
--- The floor under the drone and the ceiling over it, pushed on their own.
---
--- This used to be the tail of pushSolidMap, and that is how the drone spent an evening flying
--- through floors and ceilings. Something earlier in that function threw, the single pcall
--- around the whole of it swallowed the throw, and everything after the throw simply never
--- ran. Nothing said so from the cockpit: the walls still worked, because they are pushed
--- earlier, so it read as a fresh bug in the floors.
---
--- Each thing the game thread reports now stands on its own, with its own pcall at the call
--- site. One of them failing costs that one thing, instead of quietly taking the others.
--- Flown off the top of a flight, is the slab just over the drone the landing it came up to?
---
--- The steps end at the slab and not above it, so the last of them leaves the drone a hand
--- under the landing's floor, on the storey below, with the landing for a ceiling.
local offStairs, stairsTop = -9999, nil

--- A roof tile on this square. Over a carport or a porch the game calls the square under it
--- outside, so neither a floor over it nor the covered-to-open line said "ceiling", and full
--- throttle went up through the roof and the wall beside it (09.12.2026, the recording:
--- the ceiling 2.45 then none in the same square, at 90 per cent).
function VFPVDrone.roofTile(sq)
    if not sq then return false end
    local found = false
    pcall(function()
        local objects = sq:getObjects()
        for i = 0, objects:size() - 1 do
            local spr = objects:get(i):getSprite()
            local name = spr and spr:getName()
            -- Or the ceiling B42 lays under a roof, on the storey over the top floor. Over a stairwell
            -- it is the only thing there: the hole is not a room, so it is "outside" like the roof
            -- storey over it, there is no covered-to-open line, and the drone flew up the stairs and
            -- on through the ceiling (11.12.2026; the map: ceilings_01_0 over 2149,6088).
            if name and (name:sub(1, 6) == "roofs_" or name:sub(1, 9) == "ceilings_") then found = true return end
        end
    end)
    return found
end

--- And only the slab that flight leads to: a Tinywhoop off the bottom of a flight climbs a storey
--- in under half a second, and the ceiling over the next storey up was let go as a "landing"
--- (09.12.2026: "now I fly through the ceiling even better"; the recording: the ceiling at 4.90 gone over
--- steps at 1.6 m).
function VFPVDrone.isLanding(me, slab, msSinceStairs, top)
    return msSinceStairs < 500 and me < slab and slab - me <= 0.45
            and top ~= nil and math.abs(slab - top) < 0.1
end

local lastRoofLvl
function VFPVDrone.pushLevels()
    -- The ceiling, which is the floor of the storey above, and the floor of this one. Given as
    -- heights over the world's zero, not over the floor: the flight model measures clearance
    -- from the ground under the drone, and on the third storey that is two floors down. A
    -- storey number is the one thing both sides agree on.
    --
    -- Stairs are an exception overhead and NOT underfoot. A staircase is a hole in the ceiling
    -- with a ramp standing under it: the square it stands on has a floor like any other, and
    -- what is missing is the floor above. Excusing both dropped the drone through the world.
    local cell = getCell()
    if not cell or not T.wx then return end
    local ix, iy, lvl = math.floor(T.wx), math.floor(T.wy), math.floor(T.wlevel)

    --
    -- And a roof is not a floor. Over a one-storey house the storey above holds roof tiles,
    -- hasFloor says no, and so there was no ceiling at all: at a hair over one storey the
    -- drone slipped into the roof and flew the length of the building inside it, leaving
    -- through the next window it came to. What the game does say, and says for exactly this
    -- reason, is that a square with something over it is not outside. That is the ceiling.
    local over = cell:getGridSquare(ix, iy, lvl + 1)
    local under = cell:getGridSquare(ix, iy, lvl)
    local below = cell:getGridSquare(ix, iy, lvl - 1)

    --- Is the sky over this square? No square at all counts as open sky.
    local function outside(sq)
        return sq == nil or tryNum(function() return sq:isOutside() and 1 or 0 end, 1) == 1
    end

    -- A roof is the line between covered and open, and nothing else is.
    --
    -- First try was "the square below is not outside, so something is over it, so that
    -- something is our floor". It closed the roof of the one-storey house and broke every
    -- building with a hole in it: on a balcony over a two-storey room the drone sat on thin
    -- air at exactly two storeys - 259 rows of "idling on the ground" at 4.94 metres in the
    -- recording - because the square below was indoors, and indoors it always is. What is
    -- over it there is the roof two floors up, not a floor at our level.
    --
    -- The line is what matters. A square that is covered with open sky over it has a roof
    -- between the two, and that is a surface. Inside the hole of a building both squares are
    -- covered, so there is no line and nothing to stand on - which is the truth, and it is
    -- also how the drone gets down into an atrium.
    local hole = over ~= nil and tryNum(function() return over:HasStairs() and 1 or 0 end, 0) == 1
    local roofed = not hole and (
            (over ~= nil and tryNum(function() return over:hasFloor() and 1 or 0 end, 0) == 1)
            or (not outside(under) and outside(over))
            or VFPVDrone.roofTile(over))
    local me = droneHeightM()
    local slab = (lvl + 1) * STOREY
    local landing = roofed and VFPVDrone.isLanding(me, slab, getTimestampMs() - offStairs, stairsTop)
    -- Furniture under the drone or over it. A frame with a window in it is see-through and solid
    -- too, and is nothing to land on. Where the pack's shapes have the square, they are its floor
    -- and its ceiling instead (Drone.meshLevels).
    local tx, ty = math.max(0, math.min(0.999, T.wx - ix)), math.max(0, math.min(0.999, T.wy - iy))
    local top, room
    if VFPVDroneJ.meshedHere() ~= true and not (hasWindowBetween(under, cell:getGridSquare(ix, iy - 1, lvl))
            or hasWindowBetween(under, cell:getGridSquare(ix, iy + 1, lvl))
            or hasWindowBetween(under, cell:getGridSquare(ix - 1, iy, lvl))
            or hasWindowBetween(under, cell:getGridSquare(ix + 1, iy, lvl))) then
        top, room = VFPVDrone.furnitureAt(under, tx, ty)
    end
    local ceilingM = roofed and not landing and slab or 9999
    -- What the ceiling was decided from, once a storey: a roof over the hospital's hall let the
    -- drone up through it from inside and held it from above (18.12.2026), and the recording
    -- cannot say which of these it was.
    if lvl ~= lastRoofLvl then
        lastRoofLvl = lvl
        print(string.format("[FPVDrone] roof %d,%d,%d over=%s floor=%d tile=%s outUnder=%s outOver=%s hole=%s landing=%s ceil=%.2f",
                ix, iy, lvl, tostring(over ~= nil),
                over and tryNum(function() return over:hasFloor() and 1 or 0 end, -1) or -1,
                tostring(VFPVDrone.roofTile(over) == true), tostring(outside(under)), tostring(outside(over)),
                tostring(hole), tostring(landing == true), ceilingM))
    end
    if top and room and me < lvl * STOREY + top - 0.12 then
        ceilingM = math.min(ceilingM, lvl * STOREY + top - 0.06)
    end
    VFPVDroneJ.ceiling(ceilingM)

    local floored = under ~= nil
            and tryNum(function() return under:hasFloor() and 1 or 0 end, 0) == 1
    -- Standing on a roof is the same line, one storey lower: open where we are, covered below.
    if not floored then floored = (outside(under) and not outside(below)) or VFPVDrone.roofTile(under) end
    local floorM = landing and slab or floored and lvl * STOREY or -9999
    if top and me >= lvl * STOREY + top - 0.12 then floorM = math.max(floorM, lvl * STOREY + top) end

    -- A staircase is a sloped floor, so its surface belongs here, with the rest of the floor.
    --
    -- Both storeys are asked, and the answer taken is the highest step that is not above the
    -- drone. A staircase is a storey tall and the drone's own level says nothing about which
    -- flight it is standing on: climbing the steps it crosses a storey line in mid-flight, and
    -- asking only its own level handed back the next flight up, whose surface is a whole
    -- storey higher. That is the push: in the recording, the floor went 5.17 to 8.21 metres in
    -- one frame with the step itself barely moving, and the drone was shoved up after it at
    -- four metres a second for half a second. Asked across both, the two flights meet at the
    -- storey line - one ends there, the next begins there - and the surface is continuous.
    local ax = math.max(0, math.min(0.999, (T.wx or 0) - ix))
    local ay = math.max(0, math.min(0.999, (T.wy or 0) - iy))
    local step = nil
    for _, l in ipairs({ lvl - 1, lvl }) do
        local sq = (l == lvl) and under or cell:getGridSquare(ix, iy, l)
        local m = rampSurface(sq, ax, ay)
        -- Near the drone, above and below.
        --
        -- "Not above me" was not enough. In a stairwell the flights of several storeys all
        -- answer, and the moment the drone climbed past one of their surfaces that surface
        -- became the highest one "not above me" and the floor leapt up to meet it: in the
        -- recording the floor went 11.74 to 14.05 metres in one frame, which is a storey, and
        -- after that the drone could not go back down - it was standing on the thing it had
        -- just flown past. A floor is what you are standing on, not the nearest surface in the
        -- shaft, so a step more than a stride below is not floor either: in a shaft nothing is
        -- claimed, and the drone flies up and down it freely, which is the whole point of a
        -- stairwell.
        -- A storey below is still a step to land on - going down a flight, the next square's
        -- surface is most of a metre lower, and refusing it dropped the drone a step at a time
        -- all the way to the bottom. What a floor must never do is leap up at the drone, and
        -- that is held where it belongs now, in Drone.floorUnder, as a rate rather than as a
        -- distance.
        if m and m <= me + STEP_UP and m >= me - STOREY and (step == nil or m > step) then
            step = m
        end
    end
    if step then
        floorM = math.max(floorM, step)
        if me - step < 1.2 then
            offStairs = getTimestampMs()
            stairsTop = (math.floor(step / STOREY + 1e-6) + 1) * STOREY   -- the slab this flight reaches
        end
    end
    VFPVDroneJ.floorAt(floorM)
end

--- How deep the snow lies on a square, in metres, as it is drawn.
---
--- Deep Snow knows, when it is there: it stretches what Viewpoint draws and remembers where it has
--- been trodden. Without it the game says how much has fallen and Viewpoint draws half a metre of
--- it at the most, by this same curve (DS_Math.lua, which has it from Viewpoint).
function VFPVDrone.snowAt(sq, x, y)
    if not sq or sq:getZ() ~= 0 or not sq:isOutside() then return 0 end
    if DeepSnowJ and DeepSnowJ.groundDepth then
        local share = DeepSnowJ.trailMult and DeepSnowJ.trailMult(x, y) or 1
        return (DeepSnowJ.groundDepth() or 0) * share
    end
    local s = math.max(0, math.min(10, getClimateManager():getSnowStrength() or 0))
    if s <= 0.5 then return 0.02 * s end
    if s <= 7.5 then return 0.01 + 0.29 * (s - 0.5) / 7 end
    return 0.3 + 0.2 * (s - 7.5) / 2.5
end

--- How near a fire a drone is, 0 to 1: two squares off and a storey over it there is nothing to feel.
function VFPVDrone.fireAt(cell, x, y, level)
    local l = math.floor(level)
    local near = 0
    for dx = -2, 2 do
        for dy = -2, 2 do
            local sq = cell:getGridSquare(math.floor(x) + dx, math.floor(y) + dy, l)
            if sq and sq:haveFire() then
                local ex, ey, ez = sq:getX() + 0.5 - x, sq:getY() + 0.5 - y, (level - l) * 2
                near = math.max(near, 1 - math.sqrt(ex * ex + ey * ey + ez * ez) / 2)
            end
        end
    end
    return near
end

local function pushFire()
    VFPVDroneJ.fire(tryNum(function() return VFPVDrone.fireAt(getCell(), T.wx, T.wy, T.wlevel) end, 0))
end

local function pushSnow()
    local x, y = math.floor(T.wx), math.floor(T.wy)
    local sq = getCell():getGridSquare(x, y, math.floor(T.wlevel))
    VFPVDroneJ.snow(tryNum(function() return VFPVDrone.snowAt(sq, x, y) end, 0))
    -- And what it leaves behind: the mark of something that fell there, in Deep Snow's own paths.
    for tx, ty in string.gmatch(VFPVDroneJ.snowTracks() or "", "(-?%d+),(-?%d+);") do
        if DeepSnowTrails and DeepSnowTrails.pack then
            DeepSnowTrails.pack(tonumber(tx), tonumber(ty), 1)
        end
    end
end

--- One car as fpv.Drone.cars reads it: centre and heading in squares, half width and half
--- length, base and roof in metres, velocity in m/s. The game keeps the size in metres already
--- (the model's scale is in it), and a car's own +z is its nose - so is the speed's sign.
---
--- The box is the one the car really collides with, its physics chassis, round its centre of
--- mass; a script without one has its extents. Both are in every vehicle script, a mod's as
--- much as the game's, so a car from any mod is a box here too (27.11.2026).
local carAt, carAhead
function VFPVDrone.carFacts(v)
    carAt = carAt or Vector3f.new()
    carAhead = carAhead or Vector3f.new()
    local s = v:getScript()
    local com = s:getCenterOfMassOffset()
    local ext, cx0, cz0
    local ok, chassis = pcall(function() return s:hasPhysicsChassisShape() end)
    if ok and chassis then
        ext, cx0, cz0 = s:getPhysicsChassisShape(), com:x(), com:z()
    else
        local off = s:getExtentsOffset()
        ext, cx0, cz0 = s:getExtents(), off:x(), off:y()
    end
    v:getWorldPos(cx0, 0, cz0, carAt)
    v:getWorldPos(cx0, 0, cz0 + 1, carAhead)
    local cx, cy = carAt:x(), carAt:y()
    local fx, fy = carAhead:x() - cx, carAhead:y() - cy
    local n = math.sqrt(fx * fx + fy * fy)
    if n < 1e-6 then return nil end
    fx, fy = fx / n, fy / n
    local base = v:getZ() * STOREY
    local ms = v:getCurrentSpeedKmHour() / 3.6
    return string.format("%.3f,%.3f,%.4f,%.4f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f", cx, cy, fx, fy,
            ext:x() / 2, ext:z() / 2, base, base + com:y() + ext:y() / 2, fx * ms, fy * ms)
end

--- Every car with a part of it within three squares of the drone, every tick: a car moves.
local function pushCars()
    local cell = getCell()
    local x0, y0, z = math.floor(T.wx), math.floor(T.wy), math.floor(T.wlevel)
    local seen, out = {}, {}
    for dx = -3, 3 do
        for dy = -3, 3 do
            local sq = cell:getGridSquare(x0 + dx, y0 + dy, z)
            local v = sq and sq:getVehicleContainer()
            if v and not seen[v] then
                seen[v] = true
                local ok, line = pcall(VFPVDrone.carFacts, v)
                if ok and line then out[#out + 1] = line end
            end
        end
    end
    VFPVDroneJ.cars(table.concat(out, ";"))
end

--- How much world is left ahead of the drone, away from the pilot: 1, or the first of 16, 36 and
--- 64 squares out where the game has no square, over 64 (04.12.2026: Viewpoint's terrain knew
--- nothing 16 squares out and the link sat at 25 % next to the pilot). The link fades to it.
function VFPVDrone.worldAhead(cell, p, wx, wy)
    if not (cell and p and wx) then return 1 end
    local dx, dy = wx - p:getX(), wy - p:getY()
    local len = math.sqrt(dx * dx + dy * dy)
    if len < 0.001 then return 1 end
    for _, a in ipairs({ 16, 36, 64 }) do
        if not cell:getGridSquare(math.floor(wx + dx / len * a), math.floor(wy + dy / len * a), 0) then return a / 64 end
    end
    return 1
end

local function pushSolidMap()
    local cell = getCell()
    if not cell or not T.wx then return end
    local ix, iy, lvl = math.floor(T.wx), math.floor(T.wy), math.floor(T.wlevel)

    -- Squares are asked for once and remembered: the 3x3 of squares and the 4x4 of edges
    -- overlap heavily, and each lookup used to be made twice.
    local near = {}
    local function at(dx, dy)
        local key = dx * 100 + dy
        local sq = near[key]
        if sq == nil then
            sq = cell:getGridSquare(ix + dx, iy + dy, lvl) or false
            near[key] = sq
        end
        return sq or nil
    end

    -- Twenty-five squares, in reading order from (dx -2, dy -2): what stands in each, and how
    -- tall. Five across rather than three so there are two squares of warning on every side;
    -- see the note on BLOCK in Drone.java for which lines that really adds.
    local squares, tops, n = {}, {}, 1
    for dy = -2, 2 do
        for dx = -2, 2 do
            local here = at(dx, dy)
            local windowed = here ~= nil and (
                    hasWindowBetween(here, at(dx, dy - 1))
                    or hasWindowBetween(here, at(dx, dy + 1))
                    or hasWindowBetween(here, at(dx - 1, dy))
                    or hasWindowBetween(here, at(dx + 1, dy)))
            -- Measured at the corner of that square nearest the drone, which is the only
            -- place a staircase's height can honestly be asked about.
            local ax = math.max(0, math.min(0.999, T.wx - (ix + dx)))
            local ay = math.max(0, math.min(0.999, T.wy - (iy + dy)))
            local f, top = squareFacts(here, windowed, ax, ay)
            squares[n] = string.format("%02x", f)
            tops[n] = string.format("%d", math.floor(top * 100 + 0.5))
            n = n + 1
        end
    end

    -- And the lines between squares. Two bits a square - the line along its north side and the
    -- line along its west side - name every edge in the grid exactly once, with none asked
    -- about twice. Which lines that covers is written on BLOCK in Drone.java.
    local edges, e = {}, 1
    for dy = -2, 2 do
        for dx = -2, 2 do
            local sq = at(dx, dy)
            edges[e] = string.format("%02x", edgeFacts(sq, at(dx, dy - 1)))
            edges[e + 1] = string.format("%02x", edgeFacts(sq, at(dx - 1, dy)))
            e = e + 2
        end
    end
    VFPVDroneJ.worldFacts(ix, iy, table.concat(squares), table.concat(tops, ","),
            table.concat(edges))

    -- What the model pack drew on them, on every square: a pole or the builders' scaffolding
    -- blocks nothing in the game, so asking only where the tiles said solid never saw them
    -- (09.12.2026: "right through the posts"). meshPiece remembers a square, so this is not 25 reads a
    -- frame. After worldFacts, which forgets the last frame's. Without the pack too, for the
    -- fences traced off their pictures; only not while the pack is still being read, or what
    -- it draws would be remembered as undrawn.
    if VFPVDrone.meshesOn() or not meshWanted then
        meshFrame = meshFrame + 1
        local pieces = {}
        for k = 1, 25 do
            local dx, dy = (k - 1) % 5 - 2, math.floor((k - 1) / 5) - 2
            local sq = at(dx, dy)
            pieces[k] = sq and meshPiece(sq, ix + dx, iy + dy, lvl) or ""
        end
        VFPVDroneJ.meshFacts(ix, iy, lvl, table.concat(pieces, "/"))
    end
    VFPVDroneJ.worldAhead(VFPVDrone.worldAhead(cell, getPlayer(), T.wx, T.wy))

    -- Glass gives way to something arriving fast enough. The flight model has decided that, and
    -- names the pane: a square, which of its sides, and the storey. Nothing to search for. The
    -- storey below is tried because a drone a few centimetres over the floor line is on the
    -- storey above the window it is going through.
    for px, py, side, pl in string.gmatch(VFPVDroneJ.smashedPanes() or "",
            "(-?%d+),(-?%d+),(%d),(-?%d+);") do
        px, py, side, pl = tonumber(px), tonumber(py), tonumber(side), tonumber(pl)
        VFPVSound.glass(T.wx or 0, T.wy or 0, T.wlevel or 0)
        local ox, oy = px, py
        if side == 0 then oy = py - 1 else ox = px - 1 end
        local window, pane
        for _, l in ipairs({ pl, pl - 1 }) do
            local a = cell:getGridSquare(px, py, l)
            local b = cell:getGridSquare(ox, oy, l)
            if not window and a and b then
                local got
                pcall(function() got = a:getWindowTo(b) end)
                if not got then pcall(function() got = b:getWindowTo(a) end) end
                if got then window, pane = got, l end
            end
        end
        if window then
            if tryNum(function()
                return (window:isDestroyed() or window:isSmashed() or window:IsOpen()) and 0 or 1
            end, 1) == 1 then
                pcall(function() window:smashWindow() end)
                print(string.format("[FPVDrone] glass: smashed the pane between %d,%d and %d,%d on %d",
                        px, py, ox, oy, pane))
                -- The noise, which is for the zombies rather than for the ears.
                pcall(function() addSound(getPlayer(), px, py, pane, 18, 18) end)
            end
        else
            print(string.format("[FPVDrone] glass: no pane found between %d,%d and %d,%d on %d",
                    px, py, ox, oy, pl))
        end
    end

    -- The witness. If the drone is now on the far side of something the game calls a wall, that
    -- is a hole in the model, and this line says where and which way it was flown through.
    local here = at(0, 0)
    if here and lastSquare and here ~= lastSquare and (T.flying or 0) == 1
            and here:getZ() == lastSquare:getZ()
            and math.abs(here:getX() - lastSquare:getX()) + math.abs(here:getY() - lastSquare:getY()) == 1 then
        local f = edgeFacts(lastSquare, here)
        local function has(bit) return math.floor(f / bit) % 2 == 1 end
        if has(8) and not has(1) and not has(4) and not has(16) and not has(32) then
            print(string.format("[FPVDrone] WALL PASSED from %d,%d to %d,%d on %d facts %d at %.2f,%.2f,%.2f nose %.0f %.0f km/h",
                    lastSquare:getX(), lastSquare:getY(), here:getX(), here:getY(), here:getZ(), f,
                    T.wx, T.wy, T.wlevel, T.yaw or 0, T.kph or 0))
        end
    end
    lastSquare = here


    -- Under a roof there is no weather wind, so the flight model is told where it is.
    local here = cell:getGridSquare(ix, iy, lvl)
    local outside = here == nil or tryNum(function() return here:isOutside() and 1 or 0 end, 1) == 1
    VFPVDroneJ.indoors(not outside)
end

local function saveCalibrationIfFresh()
    local text = VFPVDroneJ.takeCalibration()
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
    if text ~= "" then VFPVDroneJ.loadCalibration(text) end
end

local slowTick = 0
local radioTick = 0         -- frames: the transmitter's hover is told what it answers to once a second

--- Arrow keys while flying with a transmitter: up and down tilt the camera on the frame, left
--- and right open and close the lens. With no transmitter the arrows fly the drone instead.
local camTick = 0
local function cameraKeys()
    camTick = camTick + 1
    if camTick < 4 then return end                      -- about 15 steps a second held down
    camTick = 0
    local tilt = keyAxis(Keyboard.KEY_DOWN, Keyboard.KEY_UP)
    local fov = keyAxis(Keyboard.KEY_LEFT, Keyboard.KEY_RIGHT)
    if tilt ~= 0 or fov ~= 0 then VFPVDroneJ.tweakCamera(tilt, fov) end
end

--- Flying on the keyboard, WASD is the drone's and not the character's (27.11.2026: the
--- character walked off while the drone was flown). fpvaddon.Hands meant to do this and is not
--- reached in this build of the game; the game's own "do not move" is. Space, Ctrl and the left
--- button are the drone's as well, and are the game's shove, aim and shot.
local function holdStill(p, hold)
    if p and hold ~= (VFPVDrone.heldStill or false) then
        pcall(function() p:setBlockMovement(hold) p:setIgnoreMovement(hold) end)
        pcall(function() p:setIgnoreAimingInput(hold) p:setAuthorizeMeleeAction(not hold) end)
        VFPVDrone.heldStill = hold
        -- And the way it faced: the mouse is the drone's now, and turned the character as well
        -- (28.11.2026: it leaned off at an angle while the drone was steered).
        VFPVDrone.facing = nil
        if hold then pcall(function() local f = p:getForwardDirection() VFPVDrone.facing = { f:getX(), f:getY() } end) end
    end
    if p and hold and VFPVDrone.facing then
        pcall(function() p:setForwardDirection(VFPVDrone.facing[1], VFPVDrone.facing[2]) end)
    end
end

local function onTick()
    if not VFPVDroneJ then return end
    if not VFPVDroneJ.ready() then
        -- The addon switched off in mid-flight: the character is let go, or it never walks again.
        holdStill(getPlayer(), false)
        return
    end

    saveCalibrationIfFresh()
    pcall(soundTick, VFPVDroneJ.flying())   -- a sound that will not play must not stop the OSD

    -- Always: the drone can be sent up by a switch on the radio, and that needs to know where
    -- the pilot is standing before it happens.
    local p = getPlayer()
    if p then VFPVDroneJ.pilot(p:getX(), p:getY(), p:getZ(), playerYawDegrees(p)) end

    if VFPVDroneJ.unhooked and VFPVDroneJ.unhooked() == true then VFPVDroneJ.seen(getCell():getZombieList()) end

    if VFPVDroneJ.takeAsked() == true and not VFPVDroneJ.flying() then VFPVDrone.goOut() end
    if p and VFPVDroneJ.blind and VFPVDroneJ.blind() == true then
        pcall(function() p:setHaloNote(getText("UI_VFPV_NoView"), 255, 200, 120, 600) end)
    end

    -- The drone lying on the floor, whoever put it there - a key, a switch on the transmitter,
    -- or the bench. One place, so the two paths cannot drift apart again.
    pcall(VFPVDrone.syncParked)
    pcall(VFPVDrone.dressNear, getTimestampMs())

    holdStill(p, VFPVDroneJ.flying() and VFPVDroneJ.keyboardMode())

    radioTick = radioTick + 1
    if p and radioTick >= 60 and VFPVDrone.radioTip then
        radioTick = 0
        pcall(VFPVDrone.radioTip, p)
    end

    if not VFPVDroneJ.flying() then return end

    slowTick = slowTick + 1
    if slowTick >= 20 then
        slowTick = 0
        pcall(VFPVDrone.keepCamera, p)
        pcall(pushWind)
        pcall(pushLinkPath)
        pcall(function()
            local sq = getCell():getGridSquare(math.floor(T.wx), math.floor(T.wy), math.floor(T.wlevel))
                    or p:getCurrentSquare()
            VFPVDroneJ.modelLight(sq:getLightLevel(0))
        end)
    end
    pcall(pushSolidMap)
    pcall(VFPVDrone.pushLevels)
    if T.wx then pcall(pushFire) end
    if T.wx then pcall(pushSnow) end
    if T.wx then pcall(pushCars) end

    if VFPVDroneJ.keyboardMode() then
        VFPVDrone.keyboardSticks()
    else
        mouseSeen = false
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
        VFPVDrone.motorNoise(T.wx or 0, T.wy or 0, T.wlevel or 0, T.thr)
    end
end

--- Five motors' worth of noise, as far as the throttle says: zombies come to it, animals run from it.
--- The plain addSound is heard by zombies only. The game's longest one has "it stresses animals" as
--- its last word; the rest of it is what addSound itself passes. Wild ones hear it three times as far.
--- A whoop is the lure (08.12.2026): forty squares at a hover, sixty flat out - enough to walk a
--- crowd off the house, not enough to call the town. A 5" is still six to forty six.
function VFPVDrone.motorNoise(x, y, level, thr)
    local whoop = VFPVDrone.flownAs == "UI_VFPV_BuildWhoop"
    local radius = math.floor((whoop and 20 or 6) + 40 * thr / 100)
    x, y, level = math.floor(x), math.floor(y), math.floor(level)
    local ok = pcall(function()
        -- From nobody: the sound is the drone's, not the pilot's. Put on the pilot it went with
        -- him into the game's Ghost, and the bench's "they hear the drone, not me" heard nothing.
        getWorldSoundManager():addSound(nil, x, y, level, radius, radius,
                                        false, 0, 1, false, true, false, false, true)
    end)
    if not ok then pcall(addSound, nil, x, y, level, radius, radius) end
end

local function onStart()
    if not VFPVDroneJ then
        print("[FPVDrone] the Java side is missing: is ZombieBuddy on and the mod approved?")
        return
    end
    osd = VFPVOsd:new()
    osd:initialise()
    osd:instantiate()
    osd:addToUIManager()
    osd:backMost()
    -- The OSD covers the whole screen, and a window that covers the whole screen takes every
    -- click on it. The Lua isMouseOver and onMouseDown above are not enough: the hit test that
    -- decides who gets a click is on the Java side, and it reads this flag. Without it the
    -- pilot cannot hit a zombie, shove one, or right click anything, anywhere, ever - which is
    -- what he had been living with and putting down to some other mod.
    if osd.javaObject and osd.javaObject.setConsumeMouseEvents then
        osd.javaObject:setConsumeMouseEvents(false)
    end
    osd:setVisible(true)
    pcall(loadCalibration)
    print("[FPVDrone] OSD ready, build " .. tostring(VFPVDroneJ.version()))
end

-- The game draws gamepad hints ("Y Inventory", "X Interact") because the radio looks like a
-- gamepad to it. While you are in the goggles they are not yours to press, so they are hidden.
if ISButtonPrompt then
    local originalPrerender = ISButtonPrompt.prerender
    function ISButtonPrompt:prerender()
        if VFPVDroneJ and VFPVDroneJ.ready() and VFPVDroneJ.flying() then return end
        return originalPrerender(self)
    end
end

VFPVHook.on("OnGameStart", "VFPV_OSD.OnGameStart", onStart)
VFPVHook.on("OnKeyPressed", "VFPV_OSD.OnKeyPressed", onKey)
VFPVHook.on("OnTick", "VFPV_OSD.OnTick", onTick)
