-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
-- SPDX-License-Identifier: GPL-3.0-or-later
-- With the linking exception in LICENSE-EXCEPTION.md (GPL section 7).

--[[
    What an explosion does to the world. The flight model says where one happened - a Payload let
    go has landed, or a drone carrying a live one has flown into something - and this is the game
    thread, which is the only one allowed to act on it.

    The blast itself is the game's: its own pipe bomb, set down as a trap and set off, so the
    damage, the noise and what it does to a crowd are exactly what the game says they are. The two
    things the game's does not do are done here: holes in walls, and Viewpoint's picture of it.

    On a server (DVD 07.12.2026: explosions for everyone, not for the pilot alone) it comes in two:
    what it does to the world (VFPVBoom.world) is the server's - a client's trap is a picture that
    hurts nobody, its holes would be put back - and what it looks and sounds like (VFPVBoom.show)
    is every client's near it. In a game of one both happen here. Shared for that: the server
    reads this file too, and has no VFPVDroneJ and no screen.
--]]

require "VFPV_Hook"

VFPVBoom = VFPVBoom or {}

--- What each kind is in the world, by the number Payload.java knows it by. The item is set down
--- as the game's own trap and set off, so what it does is what it does in the game.
---   size, look   how big it is to look at and what of it: dust 1, smoke 2, fire 4, sparks 8, flash 16
---   breach       it opens walls
---   glow         how far it lights the place up, in squares
---   ring, reach  it does not go off, it rings: the sound, and how far it is heard
---   thing        what lies there of it when it has been dropped
VFPVBoom.KINDS = {
    { item = "Base.PipeBomb",    size = 1.0,  look = 31, breach = true, glow = 14 },
    { item = "Base.Aerosolbomb", size = 0.9,  look = 31, breach = true, glow = 14 },
    { item = "Base.FlameTrap",   size = 0.8,  look = 14, glow = 12 },
    { item = "Base.Molotov",     size = 0.6,  look = 14, glow = 10 },
    { item = "Base.Firecracker", size = 0.15, look = 26, glow = 4 },
    { item = "Base.SmokeBomb",   size = 1.3,  look = 2 },
    { ring = "NoiseMakerActivate", reach = 40, thing = "Base.NoiseTrap" },
    { ring = "AlarmClockRingingLoop", reach = 60, thing = "Base.AlarmClock2" },
    -- A watch on a speaker would be heard across a room. This is a police car's, across a district.
    { ring = "VehicleSirenYelp", reach = 200, thing = "Base.Speaker" },
}

--- How far a blast opens a wall, and how far it takes doors and glass, in squares.
VFPVBoom.WALLS = 1.3
VFPVBoom.DOORS = 2.5

local function remove(sq, obj)
    if obj then pcall(function() sq:transmitRemoveItemFromSquare(obj) end) end
end

--- The line on the north or the west side of a square: how far its middle is from x, y.
local function lineAway(sx, sy, north, x, y)
    local mx = north and sx + 0.5 or sx
    local my = north and sy or sy + 0.5
    return math.sqrt((mx - x) * (mx - x) + (my - y) * (my - y))
end

--- Holes. A corner piece is two walls in one object and goes as one.
--- ponytail: what hangs on a wall stays hanging; the sledgehammer's way of taking it down is
--- ISDestroyStuffAction.complete, when somebody minds.
--- Not in somebody else's safehouse (a server's, DVD 07.12.2026: no blowing up other players'
--- bases): the walls, doors and glass of a safehouse are opened only for those it lets in, the
--- same test the game's sledgehammer makes. The game's own blast and fire are as the game has
--- them; who gets hurt it decides itself (Safety, non-PvP zones), as the pilot set it off.
local function guarded(sq, who)
    if not (who and SafeHouse and SafeHouse.getSafeHouse) then return false end
    local ok, safe = pcall(SafeHouse.getSafeHouse, sq)
    return ok and safe ~= nil and not safe:playerAllowed(who)
end

function VFPVBoom.breach(cell, x, y, z, who)
    local opened = 0
    local reach = math.ceil(VFPVBoom.DOORS)
    local bx, by = math.floor(x), math.floor(y)
    for dx = -reach, reach + 1 do
        for dy = -reach, reach + 1 do
            local sq = cell:getGridSquare(bx + dx, by + dy, z)
            if sq and not guarded(sq, who) then
                for _, north in ipairs({ true, false }) do
                    local away = lineAway(bx + dx, by + dy, north, x, y)
                    if away <= VFPVBoom.DOORS then
                        local other = cell:getGridSquare(bx + dx - (north and 0 or 1),
                                by + dy - (north and 1 or 0), z)
                        if other then
                            pcall(function()
                                local window = sq:getWindowTo(other)
                                if window and away <= VFPVBoom.WALLS then remove(window:getSquare(), window)
                                elseif window and not window:isSmashed() then window:smashWindow() end
                            end)
                            pcall(function()
                                local door = sq:getDoorTo(other)
                                if door then remove(door:getSquare(), door) end
                            end)
                        end
                    end
                    if away <= VFPVBoom.WALLS then
                        pcall(function()
                            local wall = sq:getWall(north)
                            if wall then
                                remove(sq, wall)
                                opened = opened + 1
                            end
                        end)
                    end
                end
            end
        end
    end
    return opened
end

--- A ring of an alarm, once a second for as long as it rings. The sound is a loop, so it is the
--- same one kept going from where the thing now is.
local ringer, ringerEnds, ringing, ringingKind
--- theirs: somebody else's, heard here; the zombies are told once, by whoever's it is, and
--- the game passes that on.
--- ponytail: one ringer a client, so two alarms near one player ring as one; a ringer each when it matters.
function VFPVBoom.ring(kind, x, y, z, theirs)
    if not theirs then addSound(getPlayer(), math.floor(x), math.floor(y), math.floor(z), kind.reach, kind.reach) end
    pcall(function()
        if not ringer then
            ringer = getWorld():getFreeEmitter(x, y, z)
            print(string.format("[FPVDrone] rings %s at %.1f,%.1f on %.2f", kind.ring, x, y, z))
        else
            ringer:setPos(x, y, z)
        end
        -- Some of these are loops and some are over in a few seconds.
        if ringingKind ~= kind or not ringer:isPlaying(ringing) then
            if ringing then ringer:stopSound(ringing) end
            ringing, ringingKind = ringer:playSound(kind.ring), kind
        end
        ringerEnds = getTimestampMs() + 1500
    end)
end

function VFPVBoom.quiet()
    if not ringer or getTimestampMs() < ringerEnds then return end
    pcall(function() ringer:stopAll() end)
    ringer, ringing, ringingKind = nil, nil, nil
end

--- The square something is in or falls to, and the storey of it.
local function squareAt(cell, x, y, z)
    local l = math.floor(z + 0.02)
    local sq = cell:getGridSquare(math.floor(x), math.floor(y), l)
    -- The ground is not flat: a drone lying in a dip is a hand under nought, and there is no
    -- storey down there for the game to blow up.
    if not sq and z - l > 0.8 then
        sq = cell:getGridSquare(math.floor(x), math.floor(y), l + 1)
        if sq then l = l + 1 end
    end
    while not sq and l > 0 do
        l = l - 1
        sq = cell:getGridSquare(math.floor(x), math.floor(y), l)
    end
    return sq, l
end

--- What one is, by its number, and whether it only lies there (over a hundred).
local function kindOf(number)
    local lies = (number or 1) > 100
    return VFPVBoom.KINDS[lies and number - 100 or number or 1], lies
end

--- Something went off, at squares, squares, storeys. Over a hundred it only lies there.
--- On a server the world's part goes to the server, which tells the others near.
function VFPVBoom.at(x, y, z, number)
    VFPVBoom.show(x, y, z, number)
    if isClient() then
        sendClientCommand("VFPVDrone", "boom", { x = x, y = y, z = z, kind = number })
    else
        VFPVBoom.world(x, y, z, number, getPlayer())
    end
end

--- What one looks and sounds like, here: the picture, the flash, an alarm's ringing. theirs:
--- somebody else's, told by the server.
function VFPVBoom.show(x, y, z, number, theirs)
    local cell = getCell()
    local kind, lies = kindOf(number)
    if not cell or not kind or lies then return end
    if kind.ring then VFPVBoom.ring(kind, x, y, z, theirs) return end
    if kind.size > 0 and VFPVDroneJ and VFPVDroneJ.blast then VFPVDroneJ.blast(x, y, z, kind.size, kind.look) end
    local sq, l = squareAt(cell, x, y, z)
    -- A flash the game's own lighting knows about. Short: it is counted in ticks.
    if sq and kind.glow then pcall(function()
        cell:addLamppost(IsoLightSource.new(sq:getX(), sq:getY(), l, 1.0, 0.65, 0.3, kind.glow, 25))
    end) end
end

--- What one does to the world: the game's own blast, holes, what lies there of a dropped one.
--- The server's on a server; who is whoever set it off, for the game's blast.
function VFPVBoom.world(x, y, z, number, who)
    local cell = getCell()
    local kind, lies = kindOf(number)
    if not cell or not kind or (kind.ring and not lies) then return end
    local sq, l = squareAt(cell, x, y, z)
    if lies then
        if sq and kind.thing then
            sq:AddWorldInventoryItem(instanceItem(kind.thing), x - math.floor(x), y - math.floor(y),
                    math.max(0, math.min(0.9, z - l)))
            print(string.format("[FPVDrone] dropped %s at %.2f,%.2f on %d", kind.thing, x, y, l))
        end
        return
    end
    if not sq then
        print("[FPVDrone] boom: no square at " .. x .. "," .. y .. "," .. z)
        return
    end
    local ok, err = pcall(function()
        local trap = IsoTrap.new(who, instanceItem(kind.item), cell, sq)
        trap:place()
        trap:triggerExplosion()
    end)
    local opened = kind.breach and VFPVBoom.breach(cell, x, y, l, who) or 0
    print(string.format("[FPVDrone] boom %s at %.2f,%.2f on %d: %s, %d walls opened", kind.item, x, y, l,
            ok and "exploded" or ("the game refused: " .. tostring(err)), opened))
end

--- The Beeper, for a few seconds from where the drone lies. The sound of a digital watch, which is
--- what it will be made out of; and like any noise, it is not only the pilot who hears it.
local BEEPS_FOR, BEEP = 6000, { ring = "WatchAlarmLoop", reach = 15 }
local beepAt, beepEnds, beepNext
function VFPVBoom.beeper()
    local x, y, z = string.match(VFPVDroneJ.takeBeep() or "", "([%d%.%-]+),([%d%.%-]+),([%d%.%-]+)")
    local now = getTimestampMs()
    if x then
        VFPVBoom.beepAt(tonumber(x), tonumber(y), tonumber(z))
        if isClient() then sendClientCommand("VFPVDrone", "beep", { x = tonumber(x), y = tonumber(y), z = tonumber(z) }) end
    end
    if beepAt and now >= beepEnds then beepAt = nil end
    if beepAt and now >= beepNext then
        beepNext = now + 1000
        VFPVBoom.ring(BEEP, beepAt[1], beepAt[2], beepAt[3], beepAt.theirs)
    end
end

--- A Beeper starts here: this client's own, or somebody else's (theirs) told by the server.
function VFPVBoom.beepAt(x, y, z, theirs)
    local now = getTimestampMs()
    beepAt = { x, y, z, theirs = theirs }
    beepEnds, beepNext = now + BEEPS_FOR, now
    print(string.format("[FPVDrone] beeper at %s,%s on %s", x, y, z))
end

--- Whatever has gone off since the last tick.
function VFPVBoom.tick()
    for x, y, z, kind in string.gmatch(VFPVDroneJ.booms() or "", "([%d%.%-]+),([%d%.%-]+),([%d%.%-]+),(%d+);") do
        VFPVBoom.at(tonumber(x), tonumber(y), tonumber(z), tonumber(kind))
    end
    VFPVBoom.beeper()
    VFPVBoom.quiet()
end

VFPVHook.on("OnTick", "VFPV_Boom.OnTick", function()
    if VFPVDroneJ and VFPVDroneJ.ready and VFPVDroneJ.ready() then VFPVBoom.tick() end
end)
