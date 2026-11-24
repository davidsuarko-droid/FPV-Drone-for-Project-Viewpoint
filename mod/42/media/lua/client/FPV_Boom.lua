-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
-- SPDX-License-Identifier: GPL-3.0-or-later

--[[
    What an explosion does to the world. The flight model says where one happened - a Payload let
    go has landed, or a drone carrying a live one has flown into something - and this is the game
    thread, which is the only one allowed to act on it.

    The blast itself is the game's: its own pipe bomb, set down as a trap and set off, so the
    damage, the noise and what it does to a crowd are exactly what the game says they are. The two
    things the game's does not do are done here: holes in walls, and Viewpoint's picture of it.
--]]

FPVBoom = FPVBoom or {}

--- What is on the drone until there is a choice of it.
FPVBoom.ITEM = "Base.PipeBomb"

--- How far a blast opens a wall, and how far it takes doors and glass, in squares.
FPVBoom.WALLS = 1.3
FPVBoom.DOORS = 2.5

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
function FPVBoom.breach(cell, x, y, z)
    local opened = 0
    local reach = math.ceil(FPVBoom.DOORS)
    local bx, by = math.floor(x), math.floor(y)
    for dx = -reach, reach + 1 do
        for dy = -reach, reach + 1 do
            local sq = cell:getGridSquare(bx + dx, by + dy, z)
            if sq then
                for _, north in ipairs({ true, false }) do
                    local away = lineAway(bx + dx, by + dy, north, x, y)
                    if away <= FPVBoom.DOORS then
                        local other = cell:getGridSquare(bx + dx - (north and 0 or 1),
                                by + dy - (north and 1 or 0), z)
                        if other then
                            pcall(function()
                                local window = sq:getWindowTo(other)
                                if window and away <= FPVBoom.WALLS then remove(window:getSquare(), window)
                                elseif window and not window:isSmashed() then window:smashWindow() end
                            end)
                            pcall(function()
                                local door = sq:getDoorTo(other)
                                if door then remove(door:getSquare(), door) end
                            end)
                        end
                    end
                    if away <= FPVBoom.WALLS then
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

--- An explosion, at squares, squares, storeys.
function FPVBoom.at(x, y, z)
    local cell = getCell()
    if not cell then return end
    local l = math.floor(z + 0.02)
    local sq = cell:getGridSquare(math.floor(x), math.floor(y), l)
    while not sq and l > 0 do
        l = l - 1
        sq = cell:getGridSquare(math.floor(x), math.floor(y), l)
    end
    FPVDroneJ.blast(x, y, z)
    if not sq then
        print("[FPVDrone] boom: no square at " .. x .. "," .. y .. "," .. z)
        return
    end
    local ok, err = pcall(function()
        local trap = IsoTrap.new(getPlayer(), instanceItem(FPVBoom.ITEM), cell, sq)
        trap:place()
        trap:triggerExplosion()
    end)
    -- A flash the game's own lighting knows about. Short: it is counted in ticks.
    pcall(function()
        cell:addLamppost(IsoLightSource.new(sq:getX(), sq:getY(), l, 1.0, 0.65, 0.3, 14, 25))
    end)
    -- Walls are the server's on a server, and it would put back what a client took.
    local opened = isClient() and 0 or FPVBoom.breach(cell, x, y, l)
    print(string.format("[FPVDrone] boom at %.2f,%.2f on %d: %s, %d walls opened", x, y, l,
            ok and "exploded" or ("the game refused: " .. tostring(err)), opened))
end

--- Whatever has gone off since the last tick.
function FPVBoom.tick()
    for x, y, z in string.gmatch(FPVDroneJ.booms() or "", "([%d%.%-]+),([%d%.%-]+),([%d%.%-]+);") do
        FPVBoom.at(tonumber(x), tonumber(y), tonumber(z))
    end
end

Events.OnTick.Add(function()
    if FPVDroneJ and FPVDroneJ.ready and FPVDroneJ.ready() then FPVBoom.tick() end
end)
