-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
--
-- This program is free software: you can redistribute it and/or modify it under
-- the terms of the GNU General Public License as published by the Free Software
-- Foundation, either version 3 of the License, or (at your option) any later
-- version. See <https://www.gnu.org/licenses/> for the full text.
--
-- SPDX-License-Identifier: GPL-3.0-or-later

-- Enough of Project Zomboid for our own Lua to load and run, and nothing more.
--
-- The point is not to simulate the game. It is to let the mod's files be executed outside it,
-- so that a function which has stopped existing, a name misspelled, or a call that arrives
-- before its own definition is found by the build rather than by the pilot. Every one of those
-- has happened, and each cost a restart and a flight to notice.
--
-- Everything here answers plausibly and remembers nothing. Where the mod asks the world a
-- question, the answer is the dullest true-ish one: a square with no window and no furniture,
-- weather at twenty degrees, a player standing at the origin.

-- Every pcall the mod makes, watched.
--
-- The mod wraps its calls into the game in pcall on purpose: the game throws from its getters,
-- and one throw must not take a frame down. The cost is that a real mistake of ours - a
-- function that no longer exists, a call made before its definition - is swallowed in exactly
-- the same way, and shows up only as something quietly not happening. That is how an evening
-- went on a drone falling through floors.
--
-- Here, where there is no pilot to protect, the failures are collected instead of forgotten.
__pcallFails = {}
local realPcall = pcall
pcall = function(f, ...)
    local ok, err = realPcall(f, ...)
    if not ok then
        __pcallFails[#__pcallFails + 1] = tostring(err)
    end
    return ok, err
end

local function nothing() end
local function zero() return 0 end
local function no() return false end

-- ---------------------------------------------------------------- the interface base class
local Element = {}
Element.__index = Element

function Element:derive(name)
    local o = setmetatable({}, { __index = self })
    o.Type = name
    return o
end

function Element.new(self, x, y, w, h)
    local o = setmetatable({}, { __index = self })
    o.x, o.y, o.width, o.height = x or 0, y or 0, w or 100, h or 100
    return o
end

function Element:initialise() end
function Element:instantiate() end
function Element:addToUIManager() end
function Element:removeFromUIManager() end
function Element:setVisible() end
function Element:isVisible() return true end
function Element:getX() return self.x or 0 end
function Element:getY() return self.y or 0 end
function Element:getWidth() return self.width or 100 end
function Element:getHeight() return self.height or 100 end
function Element:drawRect() end
function Element:drawRectBorder() end
function Element:drawPolygon() end
function Element:drawText() end
function Element:drawTextRight() end
function Element:drawTextureScaled() end
function Element:drawTexture() end
function Element:setAlwaysOnTop() end
function Element:setCapture() end
function Element:bringToTop() end

ISPanel = Element
ISButtonPrompt = { prerender = nothing }

UIManager = { AddUI = nothing, RemoveUI = nothing, getUI = function() return { size = zero } end }
-- Handlers are kept, not dropped. The faults that get through are not in loading a file, they
-- are in the first frame: something reached for before it exists, a name that went away. The
-- test calls these afterwards, which is the only way to meet them.
__handlers = {}
Events = setmetatable({}, { __index = function(t, name)
    local slot = rawget(t, name)
    if not slot then
        slot = {
            -- Called as Events.OnTick.Add(f), with a dot, so the handler is the first and
            -- only argument. Written for a colon call it quietly stored nil.
            Add = function(a, b)
                local f = b or a
                if type(f) == "function" then
                    __handlers[#__handlers + 1] = { name = name, fn = f }
                end
            end,
            Remove = nothing,
        }
        rawset(t, name, slot)
    end
    return slot
end })

UIFont = { Small = 1, Medium = 2, Large = 3 }

Keyboard = setmetatable({}, { __index = function(_, k) return #tostring(k) end })

-- ---------------------------------------------------------------- the world
local square = {}
square.__index = square
function square:getX() return 0 end
function square:getY() return 0 end
function square:getZ() return 0 end
function square:HasTree() return false end
function square:HasStairs() return false end
function square:hasSlopedSurface() return false end
--- Where a thing set down at this point inside the square would rest, in storeys. Flat here.
function square:getApparentZ() return 0 end
function square:getStairsHeightMin() return 0 end
function square:getStairsHeightMax() return 0 end
function square:getSlopedSurfaceHeightMin() return 0 end
function square:getSlopedSurfaceHeightMax() return 0 end
function square:isSolid() return false end
function square:isSolidTrans() return false end
function square:isOutside() return true end
function square:hasFloor() return true end
function square:getWindow() return nil end
function square:getWindowTo() return nil end
function square:getWindowFrameTo() return nil end
function square:getDoorTo() return nil end
function square:isBlockedTo() return false end
function square:isHoppableTo() return false end
function square:getObjects() return { size = zero, get = function() return nil end } end

local theSquare = setmetatable({}, square)

local player = {
    getX = zero, getY = zero, getZ = zero,
    getUsername = function() return "tester" end,
    getForwardDirection = function() return { getX = zero, getY = function() return 1 end } end,
}

getPlayer = function() return player end
getCell = function() return { getGridSquare = function() return theSquare end } end
getWorld = function() return { getFreeEmitter = function() return nil end } end
getCore = function()
    return { getScreenWidth = function() return 1600 end,
             getScreenHeight = function() return 900 end }
end
getClimateManager = function()
    return { getWindspeedKph = function() return 8 end,
             getWindAngleDegrees = function() return 90 end,
             getWindIntensity = function() return 0.3 end,
             getMaxWindspeedKph = function() return 30 end,
             getWindAngleIntensity = function() return 0.25 end,
             getAirTemperatureForCharacter = function() return 14 end,
             getTemperature = function() return 14 end,
             getPrecipitationIntensity = zero }
end

getTexture = function() return nil end
getText = function(key) return key end
getTimestampMs = function() return 1000 end
isClient = no
isKeyDown = no
sendClientCommand = nothing
addSound = nothing
getFileWriter = function() return nil end
getFileReader = function() return nil end
