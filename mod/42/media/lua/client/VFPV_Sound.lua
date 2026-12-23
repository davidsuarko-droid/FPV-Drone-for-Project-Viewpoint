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

--[[
    The sound of drones - plural, on purpose.

    Every drone in earshot is an entry in `heard`, keyed by whose it is. Your own is fed from
    the flight model each frame; in a game with other people, theirs arrive over the network and
    land in the same table through the same function. Nothing here knows or cares which is which,
    so adding other players' drones later is adding rows, not rewriting this file.

    Where the sound is put is not where the drone is. A free emitter stops being heard once it
    sits outside the squares the game has streamed in - which is exactly where a drone goes -
    and it only wakes up when something else is played on it. So each emitter is kept on the
    line from THIS client's player to that drone, a couple of squares out: the direction is the
    drone's, so it still comes from the right side, and the distance is kept out of the engine's
    hands entirely - placeFor says why. Every client works out its own line, so in multiplayer
    each player hears each drone from their own position without any of this changing.
--]]

VFPVSound = VFPVSound or {}

--- The emitter is parked this far from the pilot, always: close enough that the game's own
--- distance curve and its walls never come into it, far enough to carry a direction.
local HEARD_AT = 2.5
local HALF_AT = 14              -- squares at which our own curve is half as loud
local QUIET = 0.08              -- the floor, so your own drone is always just audible
local LOUDEST = 0.55            -- how loud it gets at full throttle right next to you
local FORGET_AFTER = 2000       -- ms without word of a drone before its sound is dropped

--- The motors of each drone, by the type of its item. Anything else sounds like the five inch.
local MOTORS = { VFPVTablas = "VFPVDroneMotorWhoop", VFPVPillBody = "VFPVDroneMotorWhoop" }

local heard = {}                -- [owner] = { emitter, sound, revs, seen, pos }

--- Seconds since this drone was last heard about, so the easings below mean the same at any
--- frame rate. A fraction of the gap per frame is a different time constant on every machine:
--- the note used to chase the throttle in a sixteenth of a second at 144 fps and a third of a
--- second at 30, and the slow one is audibly late.
local function since(one)
    local now = getTimestampMs()
    local dt = one.at and (now - one.at) / 1000 or 1 / 60
    one.at = now
    return math.max(0.001, math.min(0.5, dt))
end

local said = {}
local function say(key, msg)
    if said[key] then return end
    said[key] = true
    print("[FPVDrone] sound: " .. tostring(msg))
end

local function stop(one)
    if one.emitter and one.sound then
        pcall(function() one.emitter:stopSound(one.sound) end)
    end
    one.sound, one.emitter, one.pos, one.pitch, one.volume = nil, nil, nil, nil, nil
end

--- Where to put the emitter for a drone at x,y,z, and how far it really is.
---
--- Only the direction is real. The emitter is parked a couple of squares from the pilot on the
--- line towards the drone, and never moves nearer or further - because everything the engine
--- does with distance is then constant, and out of our way.
---
--- That matters more than it sounds. Put at a made-up distance, the sound was attenuated twice:
--- once by the game over its own 55 square curve, and once by the volume below - so close in it
--- was painfully loud, and where the made-up distance stopped growing it fell off a step. Worse,
--- the game works out which walls stand between the listener and the emitter, and the emitter
--- was not where the drone was: flying behind a building muted and unmuted the sound as the
--- invented point crossed walls that had nothing to do with the real line of sight. Parked next
--- to the pilot in the open, none of that happens, and the whole fall-off is ours, one smooth
--- curve with no edges in it.
local function placeFor(one, x, y, z, dt)
    local p = getPlayer()
    if not p then return x, y, z, 0 end
    local dx, dy = x - p:getX(), y - p:getY()
    local dz = (z - p:getZ()) * 2.45                      -- floors are not squares
    local far = math.sqrt(dx * dx + dy * dy + dz * dz)

    local flat = math.sqrt(dx * dx + dy * dy)
    local tx, ty, tz = p:getX(), p:getY(), p:getZ()
    if flat > 0.001 then
        tx = tx + dx / flat * HEARD_AT
        ty = ty + dy / flat * HEARD_AT
    end

    -- Eased, so a drone changing direction hard sweeps the sound round rather than flicking it:
    -- the game's doppler and its HRTF then hear a real movement instead of a jump.
    local at = one.pos
    if not at then
        at = { tx, ty, tz }
        one.pos = at
    else
        local k = math.min(1, (dt or 1 / 60) / 0.12)
        at[1] = at[1] + (tx - at[1]) * k
        at[2] = at[2] + (ty - at[2]) * k
        at[3] = at[3] + (tz - at[3]) * k
    end
    return at[1], at[2], at[3], far
end

--- Tell the layer about one drone. Call it every frame for your own; call it whenever word
--- arrives for someone else's. owner is any stable key - a username will do.
--- @param owner string
--- @param s table { x, y, z, throttle 0..100, armed boolean, crashed boolean, kind item type }
function VFPVSound.seen(owner, s)
    local one = heard[owner]
    if not one then
        one = { revs = 0 }
        heard[owner] = one
    end
    one.seen = getTimestampMs()

    -- On the first frame of a flight the telemetry has not arrived yet and this reads 0,0,0.
    -- An emitter made there sits twelve thousand squares away, and nothing is heard.
    if (s.x == 0 and s.y == 0) or not s.armed then
        stop(one)
        return
    end

    local motor = MOTORS[s.kind] or "VFPVDroneMotor"
    if one.sound and one.motor ~= motor then stop(one) end
    one.motor = motor

    local dt = since(one)
    local sx, sy, sz, far = placeFor(one, s.x, s.y, s.z, dt)

    if not one.emitter then
        local ok, e = pcall(function() return getWorld():getFreeEmitter(sx, sy, sz) end)
        if not ok or not e then
            say("free", "getFreeEmitter said " .. tostring(e))
            return
        end
        one.emitter = e
    end
    pcall(function() one.emitter:setPos(sx, sy, sz) end)

    if not one.sound then
        local ok, h = pcall(function() return one.emitter:playSoundLooped(motor) end)
        if not (ok and h) then
            ok, h = pcall(function() return one.emitter:playSound(motor) end)
        end
        one.sound = (ok and h) or nil
        if not one.sound then
            say("play", "playSound gave ok=" .. tostring(ok) .. " handle=" .. tostring(h))
            one.emitter = nil                  -- a dead emitter never plays again; take another
            return
        end
        say("ok", "playing for " .. tostring(owner) .. ", handle=" .. tostring(one.sound))
    end

    -- The note follows the motors, not the stick: driving pitch straight off the throttle made
    -- every twitch of the gimbal, and the radio's own jitter, into an audible warble.
    one.revs = one.revs + ((s.throttle or 0) / 100 - one.revs) * math.min(1, dt / 0.09)
    -- The whole fall-off, ours alone. An inverse square has no knee anywhere in it, which a
    -- straight line into a floor does have; the floor under it keeps your own drone just audible
    -- however far out it goes, because it is the thing you are flying.
    local near = QUIET + (1 - QUIET) / (1 + (far / HALF_AT) * (far / HALF_AT))
    local pitch = 0.70 + 1.25 * one.revs
    local volume = LOUDEST * (0.35 + 0.65 * one.revs) * near

    -- Pitch only when it has actually changed; volume every single frame.
    --
    -- The two are not alike, and treating them alike is what made flying away sound like
    -- stepping down a staircase. The game writes a line to its log for every pitch it is given,
    -- so calling that sixty times a second filled console.txt with thousands of identical lines
    -- and the writing of them froze the game - hence the gate, and a hundredth of a pitch is not
    -- audible anyway. Volume is not logged at all (checked: seventeen thousand pitch lines in a
    -- session, not one for volume), so the same gate bought nothing there and cost a lot: it let
    -- the volume move only in hundredths, which over the whole range is about eighteen steps, and
    -- every step is a jump in the waveform - a click. Flying out, you heard the loudness drop in
    -- stages with a tick at each one. So volume goes every frame, as smooth as the distance is.
    if math.abs(pitch - (one.pitch or -1)) > 0.01 then
        one.pitch = pitch
        pcall(function() one.emitter:setPitch(one.sound, pitch) end)
    end
    one.volume = volume
    pcall(function() one.emitter:setVolume(one.sound, volume) end)
end

--- Stop one drone's sound at once - landed, picked up, or gone quiet.
function VFPVSound.gone(owner)
    local one = heard[owner]
    if one then
        stop(one)
        heard[owner] = nil
    end
end

--- Drop anything nobody has mentioned lately: a player who left, or a drone whose owner stopped
--- sending. Cheap enough to call every frame.
function VFPVSound.sweep()
    local now = getTimestampMs()
    for owner, one in pairs(heard) do
        if now - (one.seen or 0) > FORGET_AFTER then
            stop(one)
            heard[owner] = nil
        end
    end
end

--- One-shot at a drone, for the crack of one hitting something.
--- One shot, from the drone's direction but next to the pilot - and heard whatever happens.
---
--- The free emitters are a pool, and a pool runs out: when it did, this quietly played
--- nothing. That is the whole of "sometimes it does not sound" - and it was unpredictable from
--- the pilot's seat, because what empties the pool is everything else in the world making
--- noise, not anything the drone did. The player's own emitter is always there, so when the
--- pool has nothing left the sound comes from the pilot instead of not coming at all: slightly
--- wrong direction beats silence, and a drone is heard through goggles, not through a room.
local function oneShot(x, y, z, ...)
    local sx, sy, sz = placeFor({}, x, y, z, 1)
    local emitter
    local ok, e = pcall(function() return getWorld():getFreeEmitter(sx, sy, sz) end)
    if ok and e then emitter = e end
    if not emitter then
        pcall(function() emitter = getPlayer():getEmitter() end)
    end
    if not emitter then return end
    -- The names in order of preference, and the first one the game actually has wins.
    --
    -- playSound hands back a handle, and zero means it played nothing - which is how a name
    -- the game does not know is told apart from one it does. That is what lets the game's own
    -- recorded sound be asked for first and ours be the fallback rather than the default.
    for _, name in ipairs({ ... }) do
        local handle = 0
        pcall(function() handle = emitter:playSound(name) or 0 end)
        if handle ~= 0 then return name end
    end
end

function VFPVSound.bang(x, y, z)
    oneShot(x, y, z, "VFPVDroneCrash")
end

--- The link flinching: static, not glass.
---
--- The game plays the window itself, where the window is, and the character hears it if they
--- are near enough - that part is right and we do not duplicate it. What the goggles add is
--- the feed hissing for a tenth of a second because the drone has just been hit. A shatter of
--- our own was tried first and it read as a second, closer window, which is a lie about where
--- the pilot is standing.
function VFPVSound.glass(x, y, z)
    -- The game's own radio static first, ours only if this build has no such sound.
    --
    -- Generated noise sounds generated - the pilot heard it for exactly what it is - and the
    -- game already ships recorded static for its radios: Object/Radio/Zap and
    -- Object/Radio/Static, played through the same emitter next to the pilot. A real recording
    -- of a real knock on a real receiver is a thing no amount of white noise arithmetic gets
    -- to, and it costs the mod nothing to ship.
    oneShot(x, y, z, "RadioZap", "RadioStatic", "VFPVDroneStatic")
end
