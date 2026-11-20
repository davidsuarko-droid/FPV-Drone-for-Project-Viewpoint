--[[
    The sound of drones - plural, on purpose.

    Every drone in earshot is an entry in `heard`, keyed by whose it is. Your own is fed from
    the flight model each frame; in a game with other people, theirs arrive over the network and
    land in the same table through the same function. Nothing here knows or cares which is which,
    so adding other players' drones later is adding rows, not rewriting this file.

    Where the sound is put is not where the drone is. A free emitter stops being heard once it
    sits outside the squares the game has streamed in - which is exactly where a drone goes -
    and it only wakes up when something else is played on it. So each emitter is kept on the
    line from THIS client's player to that drone, no further out than NEAR_ENOUGH squares: the
    direction is the drone's, so it still comes from the right side, and the volume below does
    the real distance. Every client works out its own line, so in multiplayer each player hears
    each drone from their own position without any of this changing.
--]]

FPVSound = FPVSound or {}

local NEAR_ENOUGH = 20          -- squares: well inside what the game keeps loaded
local FADE_OVER = 60            -- squares: silent-ish beyond this, never quite silent
local QUIET = 0.15              -- the floor, so your own drone is always just audible
local FORGET_AFTER = 2000       -- ms without word of a drone before its sound is dropped

local heard = {}                -- [owner] = { emitter, sound, revs, seen, pos }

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
    one.sound, one.emitter, one.pos = nil, nil, nil
end

--- Where to put the emitter for a drone at x,y,z, and how far it really is.
---
--- The distance is squeezed rather than cut. A hard cap meant the emitter jumped between the
--- drone's true place and the capped one every time it crossed the line, and with Viewpoint's
--- doppler on, FMOD reads such a jump as a source moving at hundreds of metres a second - which
--- is the warble - while its HRTF panning throws the jump from one ear to the other. This curve
--- is exactly the drone's position up close and bends smoothly towards NEAR_ENOUGH far away, so
--- there is no line to cross and nothing ever teleports.
local function placeFor(one, x, y, z)
    local p = getPlayer()
    if not p then return x, y, z, 0 end
    local dx, dy = x - p:getX(), y - p:getY()
    local dz = (z - p:getZ()) * 2.45                      -- floors are not squares
    local far = math.sqrt(dx * dx + dy * dy + dz * dz)

    local shown = NEAR_ENOUGH * (1 - math.exp(-far / NEAR_ENOUGH))
    local k = far > 0.001 and shown / far or 0
    local tx, ty, tz = p:getX() + dx * k, p:getY() + dy * k, p:getZ() + dz * k / 2.45

    -- And eased on top, so even a drone changing direction hard moves the emitter smoothly:
    -- what the doppler hears is then a real speed rather than a frame's worth of jitter.
    local at = one.pos
    if not at then
        at = { tx, ty, tz }
        one.pos = at
    else
        at[1] = at[1] + (tx - at[1]) * 0.25
        at[2] = at[2] + (ty - at[2]) * 0.25
        at[3] = at[3] + (tz - at[3]) * 0.25
    end
    return at[1], at[2], at[3], far
end

--- Tell the layer about one drone. Call it every frame for your own; call it whenever word
--- arrives for someone else's. owner is any stable key - a username will do.
--- @param owner string
--- @param s table { x, y, z, throttle 0..100, armed boolean, crashed boolean }
function FPVSound.seen(owner, s)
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

    local sx, sy, sz, far = placeFor(one, s.x, s.y, s.z)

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
        local ok, h = pcall(function() return one.emitter:playSoundLooped("FPVDroneMotor") end)
        if not (ok and h) then
            ok, h = pcall(function() return one.emitter:playSound("FPVDroneMotor") end)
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
    one.revs = one.revs + ((s.throttle or 0) / 100 - one.revs) * 0.12
    local near = math.max(QUIET, 1 - far / FADE_OVER)
    pcall(function()
        one.emitter:setPitch(one.sound, 0.70 + 1.25 * one.revs)
        one.emitter:setVolume(one.sound, (0.30 + 0.70 * one.revs) * near)
    end)
end

--- Stop one drone's sound at once - landed, picked up, or gone quiet.
function FPVSound.gone(owner)
    local one = heard[owner]
    if one then
        stop(one)
        heard[owner] = nil
    end
end

--- Drop anything nobody has mentioned lately: a player who left, or a drone whose owner stopped
--- sending. Cheap enough to call every frame.
function FPVSound.sweep()
    local now = getTimestampMs()
    for owner, one in pairs(heard) do
        if now - (one.seen or 0) > FORGET_AFTER then
            stop(one)
            heard[owner] = nil
        end
    end
end

--- One-shot at a drone, for the crack of one hitting something.
function FPVSound.bang(x, y, z)
    local sx, sy, sz = placeFor({}, x, y, z)
    local ok, e = pcall(function() return getWorld():getFreeEmitter(sx, sy, sz) end)
    if ok and e then pcall(function() e:playSound("FPVDroneCrash") end) end
end
