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
    "thr", "volts", "mah", "soc", "amps", "sig", "time", "dist", "wind", "wx", "wy", "wlevel",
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
local function tint(bad) if bad then return 1, 0.3, 0.25 else return 0.45, 1, 0.5 end end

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
    local size, gap = 74, 26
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
    if FPVDroneJ.channels() ~= "" and (not flying or T.radio == 0) then
        -- on the ground, or with no transmitter: show the channels so they can be set up
        self:calibration()
    end
    if not flying then return end

    local w, h = self.width, self.height
    local cx, cy = w / 2, h / 2
    local lowBattery = T.soc < 25
    local noSignal = T.sig < 25

    self:horizon(cx, cy, T.roll, T.pitch, h / 110)

    -- top: mode, and how the link is holding up
    local modeName = T.angle == 2 and "3D" or (T.angle == 1 and "ANGLE" or "ACRO")
    local mode = T.crashed == 1 and "CRASHED" or (T.armed == 1 and modeName or "DISARMED")
    self:text(mode, 40, 40, T.crashed == 1 or T.armed == 0, UIFont.Medium)
    -- Under the mode: the camera as it is set right now, and what the mode switch is reading,
    -- so a switch that does nothing can be told from a switch that is not seen at all.
    local cam = FPVDroneJ.camera()
    if cam and cam ~= "" then
        local c = splitCommas(cam, 3)
        self:text(string.format("CAM %s   FOV %s   SW %s", c[1] or "?", c[2] or "?", c[3] or "-"),
                40, 64)
    end
    self:textRight(string.format("RSSI %3d%%", T.sig), w - 150, 40, noSignal)
    self:bar(w - 140, 44, 100, 10, T.sig / 100, noSignal)
    if noSignal then
        self:text(T.sig <= 0 and "*** NO SIGNAL ***" or "!! SIGNAL WEAK !!", cx - 70, cy - 90, true, UIFont.Medium)
    end

    -- left: how high and how fast
    self:text(string.format("ALT %6.1f m", T.alt), 40, h - 170)
    self:text(string.format("VSI %+6.1f m/s", T.vspd), 40, h - 150)
    self:text(string.format("SPD %6.0f km/h", T.kph), 40, h - 130)
    if math.abs(T.drift or 0) > 1 then
        self:text(string.format("DRIFT %+4.0f deg", T.drift), 40, h - 110, math.abs(T.drift) > 60)
    end
    self:text(string.format("HOME %5.0f m", T.dist), 40, h - 90)
    if T.wind >= 1 then self:text(string.format("WIND %5.0f km/h", T.wind), 40, h - 70) end

    -- right: the pack
    self:textRight(string.format("%5.2f V", T.volts), w - 40, h - 150, lowBattery)
    self:textRight(string.format("%5.0f mAh", T.mah), w - 40, h - 130, lowBattery)
    self:textRight(string.format("%5.0f A", T.amps), w - 40, h - 110)
    self:bar(w - 140, h - 86, 100, 10, T.soc / 100, lowBattery)

    -- bottom middle: the sticks, the throttle, the clock and whatever just happened
    self:sticks(cx, h - 160)
    self:text(string.format("THR %3d%%", T.thr), cx - 100, h - 72)
    self:bar(cx - 30, h - 68, 130, 10, T.thr / 100, false)
    self:text(string.format("%01d:%02d", math.floor(T.time / 60), math.floor(T.time) % 60), cx + 120, h - 72)
    -- The sticks as numbers. Hands off, all three must read 0.00: anything else is a standing
    -- command, and a standing roll is what makes a drone slide away sideways by itself.
    self:text(string.format("R %+0.2f   P %+0.2f   Y %+0.2f   T %3d%%",
            T.sRoll or 0, T.sPitch or 0, T.sYaw or 0, T.thr or 0), cx - 100, h - 34,
            math.max(math.abs(T.sRoll or 0), math.abs(T.sPitch or 0), math.abs(T.sYaw or 0)) > 0.05)
    if T.status and T.status ~= "" then
        self:text(T.status, cx - 100, h - 52, T.crashed == 1)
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

local emitter, motorSound, wasCrashed, atPlayer, fails = nil, nil, false, false, 0
local gone, lastPos, revs = 0, nil, 0
--- How far from the pilot the sound may be placed. Beyond the loaded squares it is not heard
--- at all, so it stops well inside them.
local NEAR_ENOUGH = 20

--- Says a thing to console.txt once and never again, so a sound that will not play leaves an
--- explanation behind without filling the log with it.
local said = {}
local function say(key, msg)
    if said[key] then return end
    said[key] = true
    print("[FPVDrone] sound: " .. tostring(msg))
end

--- Motors, heard from where the drone actually is. The clip is three seconds of blade pass and
--- the game stretches its pitch with the throttle, the way a quad's note climbs with the revs.
--- The emitter sits at the drone, so the game does the distance and the direction by itself -
--- fly past your own character and you hear it go by. If the world will not give out a free
--- emitter, or hands back one that plays nothing, the player's own emitter takes over: the
--- sound then comes from the pilot rather than the drone, which is worth more than silence.
local function soundTick(flying)
    if not flying then
        if emitter and motorSound then pcall(function() emitter:stopSound(motorSound) end) end
        motorSound = nil
        emitter, lastPos, gone, revs = nil, nil, 0, 0  -- next flight takes a fresh one, at rest
        wasCrashed = false
        return
    end
    local x, y, z = T.wx or 0, T.wy or 0, T.wlevel or 0
    -- On the first frame of a flight the telemetry has not arrived yet and this reads 0,0,0.
    -- A free emitter made there sits twelve thousand squares from the drone, and with a
    -- distanceMax of 55 that is silence - which is exactly why the motors could not be heard
    -- even though the sound was playing. So nothing is taken until the drone says where it is.
    if x == 0 and y == 0 then return end
    say("gate", "flying, armed=" .. tostring(T.armed) .. " thr=" .. tostring(T.thr)
            .. " at " .. tostring(x) .. "," .. tostring(y) .. "," .. tostring(z))

    -- The pilot's own emitter is the engine's own pattern for a moving sound and never culled,
    -- so it is the way out if the drone's panning will not behave.
    local wantPilot = false
    pcall(function() wantPilot = FPVDroneJ.soundAtPilot() == true end)
    if emitter and wantPilot ~= atPlayer then
        if motorSound then pcall(function() emitter:stopSound(motorSound) end) end
        emitter, motorSound = nil, nil
    end
    if not emitter then
        if fails < 3 and not wantPilot then
            local ok, e = pcall(function() return getWorld():getFreeEmitter(x, y, z) end)
            if ok and e then emitter, atPlayer = e, false
            else say("free", "getFreeEmitter said " .. tostring(e)) end
        end
        if not emitter then
            local ok, e = pcall(function() return getPlayer():getEmitter() end)
            if ok and e then
                emitter, atPlayer = e, true
                say("player", "falling back to the player's emitter")
            else
                say("none", "no emitter at all: " .. tostring(e))
                return
            end
        end
    end
    -- Where the sound is put, as opposed to where the drone is.
    --
    -- A free emitter stops being heard once it sits outside the squares the game has streamed
    -- in - which is exactly where the drone goes - and that was the long silence: it only woke
    -- when a crash sound was played on it. So the emitter is kept on the line from the pilot to
    -- the drone, but no further out than NEAR_ENOUGH squares. The direction is the drone's, so
    -- it still comes from the right side; only the distance is a polite fiction, and the
    -- volume below does the real distance anyway.
    local sx, sy, sz = x, y, z
    local p = getPlayer()
    if p then
        local dx, dy = x - p:getX(), y - p:getY()
        local d = math.sqrt(dx * dx + dy * dy)
        if d > NEAR_ENOUGH then
            sx, sy, sz = p:getX() + dx / d * NEAR_ENOUGH, p:getY() + dy / d * NEAR_ENOUGH, p:getZ()
        end
    end
    if not atPlayer then pcall(function() emitter:setPos(sx, sy, sz) end) end

    -- Armed means the props are turning, so the note is there from the moment you arm; the
    -- throttle only decides how high and how loud. A handle can stop on its own and an emitter
    -- can be taken back by the game, so both are checked and taken again when they have gone.
    if T.armed == 1 then
        if not motorSound then
            -- A loop in Project Zomboid is asked for by the call, not just by the script.
            local ok, h = pcall(function() return emitter:playSoundLooped("FPVDroneMotor") end)
            if not (ok and h) then
                ok, h = pcall(function() return emitter:playSound("FPVDroneMotor") end)
            end
            motorSound = (ok and h) or nil
            if not motorSound then
                say("play", "playSound gave ok=" .. tostring(ok) .. " handle=" .. tostring(h))
                fails = fails + 1
                emitter = nil                  -- a dead emitter never plays again, take a new one
                return
            end
            say("ok", "playing, handle=" .. tostring(motorSound)
                    .. (atPlayer and " (from the player)" or " (from the drone)"))
        end
        -- The note follows the motors, not the stick. Driving pitch straight off the throttle
        -- meant every twitch of the gimbal - and the radio's own jitter - became an audible
        -- warble; real motors have inertia and take a moment to change speed, so this does too.
        local want = (T.thr or 0) / 100
        revs = revs + (want - revs) * 0.12
        -- On the pilot's emitter the game does no distance for us, so it is done here: the
        -- drone fades as it goes away, but never to nothing - it is the thing you are flying.
        -- The emitter may be standing in for the drone, so the fall-off is ours to do: it
        -- fades as the drone goes away, but never to nothing - it is the thing you are flying.
        local near = math.max(0.15, 1 - (T.dist or 0) / 60)
        pcall(function()
            emitter:setPitch(motorSound, 0.70 + 1.25 * revs)
            emitter:setVolume(motorSound, (0.30 + 0.70 * revs) * near)
        end)
    elseif motorSound then
        pcall(function() emitter:stopSound(motorSound) end)
        motorSound = nil
    end

    if T.crashed == 1 and not wasCrashed then
        wasCrashed = true
        pcall(function() emitter:playSound("FPVDroneCrash") end)
    elseif T.crashed == 0 then
        wasCrashed = false
    end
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
    if noiseTimer >= 30 and T.armed == 1 and T.thr and T.thr > 8 then
        noiseTimer = 0
        local radius = math.floor(4 + 24 * T.thr / 100)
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
