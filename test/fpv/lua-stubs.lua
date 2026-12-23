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
    local got = { realPcall(f, ...) }
    if not got[1] then
        __pcallFails[#__pcallFails + 1] = tostring(got[2]) .. " " .. string.sub(tostring(got[3]), 1, 400)
    end
    return got[1], got[2], got[3], got[4]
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
-- The real one builds the window's children here, which is why nobody calls createChildren by
-- hand. A stub that skipped it left every button nil and the first frame indexing nothing.
function Element:instantiate()
    if self.createChildren then self:createChildren() end
end
function Element:addToUIManager() end
function Element:removeFromUIManager() end
function Element:backMost() end
-- As the game has them: a left click calls onFocus, and a window with no parent comes to the top.
function Element:bringToTop() if self.javaObject then self.javaObject:bringToTop() end end
function Element:onFocus() if self.parent == nil then self:bringToTop() end end
function Element:setVisible() end
function Element:isVisible() return true end
function Element:getX() return self.x or 0 end
function Element:getAbsoluteX() return self.x or 0 end
function Element:getAbsoluteY() return self.y or 0 end
function Element:getY() return self.y or 0 end
function Element:getWidth() return self.width or 100 end
function Element:getHeight() return self.height or 100 end
-- The pointer. A screen that lights a row up under it asks where it is every frame, and off
-- the window is a perfectly ordinary answer.
function Element:getMouseX() return -1 end
function Element:getMouseY() return -1 end
-- Dragging a window by its background: the real ISPanel does this, and a screen that hands it
-- the clicks it did not use calls straight into it.
function Element:onMouseDown() return false end
function Element:drawRect() end
-- Lines, for the rates curve. Without this in the stub the test walks the fallback branch and
-- the real one is never run.
function Element:drawLine2() end
function Element:drawRectBorder() end
function Element:drawPolygon() end
function Element:drawText() end
function Element:drawTextRight() end
function Element:drawTextureScaled() end
function Element:drawTexture() end
function Element:setAlwaysOnTop() end
function Element:setWantKeyEvents(on) self.wantKeyEvents = on end
function Element:setCapture() end

-- The real ISPanel draws its own background and border here, and every window on top of it
-- starts its own render with ISPanel.render(self). Without this the first frame of any window
-- calls nil, which is exactly the fault these stubs exist to catch early.
function Element:render() end
-- Every window's createChildren starts by calling its parent's, so the base one has to exist.
function Element:createChildren() end
function Element:prerender() end
function Element:update() end

function Element:addChild(child)
    self.__kids = self.__kids or {}
    self.__kids[#self.__kids + 1] = child
end
function Element:removeChild() end
function Element:setEnable() end
function Element:setFont() end
function Element:setTitle() end
function Element:setWidth(w) self.width = w end
function Element:setHeight(h) self.height = h end

ISPanel = Element
-- A button is an Element that keeps the extra arguments nobody here reads: ISButton:new takes
-- x, y, w, h, title, target and the handler, and Element.new ignores all but the first four.
ISButton = Element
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

-- Code is the game's monospace face. The screen asks for it by name and falls back to Small,
-- so the stub carries it to keep the test on the same path the game takes.
-- Floating text over the player: the game's own way of answering a key press that cannot do
-- what it was asked.
-- The game's own key bindings table: mods add their rows to it at boot and the options screen
-- reads it. getKey below answers what a binding is set to.
keyBinding = {}

HaloTextHelper = { addBadText = nothing, addText = nothing, addTextWithArrow = nothing }

UIFont = { Small = 1, Medium = 2, Large = 3, Code = 4 }

-- Measuring text is how the dot leaders know where to stop. The real one asks the font; this
-- one answers in whole characters, which is enough to walk the same code.
getTextManager = function()
    return { MeasureStringX = function(_, _, text) return #tostring(text or "") * 8 end }
end

Keyboard = setmetatable({}, { __index = function(_, k) return #tostring(k) end })
-- The keyboard itself, under the game's KeyboardState: the game's own Lua asks it for Shift.
rawset(Keyboard, "isKeyDown", function() return false end)

-- ---------------------------------------------------------------- the world
local square = {}
square.__index = square

-- A drone left on a floor: the square takes the item and hands back the object it made, which is
-- what the mod keeps hold of so it can take it away again.
function square:haveFire() return false end
function square:AddWorldInventoryItem(item, x, y, z)
    -- The game hands back a ComboItem here, NOT the world object - and removeWorldObject below
    -- refuses a ComboItem, loudly, exactly as the game did. Taking this return value and giving
    -- it back to the game threw on every F8 into the goggles and could not be seen from here,
    -- because the stub used to accept anything. Now it does not.
    __lying[#__lying + 1] = item:getWorldItem()
    return { kind = "comboItem", item = item, x = x, y = y, z = z }
end
function square:removeWorldObject(obj)
    if type(obj) ~= "table" or obj.kind ~= "worldItem" then
        error("expected argument of type IsoWorldInventoryObject, got "
                .. tostring(type(obj) == "table" and obj.kind or obj))
    end
    local left = {}
    for _, o in ipairs(__lying) do if o ~= obj then left[#left + 1] = o end end
    __lying = left
end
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
-- Every side of it is a window, and it counts how often it was told to break.
__smashes = 0
function square:getWindowTo()
    local no = function() return false end
    return { isDestroyed = no, isSmashed = no, IsOpen = no,
             smashWindow = function() __smashes = __smashes + 1 end }
end
function square:getWindowFrameTo() return nil end
function square:getDoorTo() return nil end
-- The game's "a person cannot get there", which is also true of the top of a flight of stairs.
-- A wall on the north side of every square, until it is taken away.
__walls, __traps, __lights = 0, 0, 0
local wallThere = { name = "wall" }
function square:getWall(north) return north and wallThere or nil end
function square:transmitRemoveItemFromSquare(o) if o == wallThere then __walls = __walls + 1 end end
IsoTrap = { new = function(who, item)
    if not (who and item) then error("a trap needs somebody and something") end
    return { place = function() end, triggerExplosion = function() __traps = __traps + 1 end }
end }
IsoLightSource = { new = function() return {} end }
function square:isBlockedTo() return true end
function square:isStairBlockedTo() return true end
function square:isWallTo() return false end
function square:isWindowBlockedTo() return false end
function square:isDoorBlockedTo() return false end
function square:isHoppableTo() return false end
function square:getObjects() return { size = zero, get = function() return nil end } end
function square:getVehicleContainer() return nil end
-- A vector as the game hands one over: x(), y(), z() and nothing else used.
Vector3f = { new = function()
    local v = { _x = 0, _y = 0, _z = 0 }
    v.x = function() return v._x end
    v.y = function() return v._y end
    v.z = function() return v._z end
    return v
end }

local theSquare = setmetatable({}, square)
-- What lies on it: a list, as the game hands one over.
__lying = {}
function square:getWorldObjects()
    return { size = function() return #__lying end, get = function(_, i) return __lying[i + 1] end }
end

local player = {
    getX = zero, getY = zero, getZ = zero,
    -- The debug bench jumps the player to a mark, which is six setters and no return value.
    setX = nothing, setY = nothing, setZ = nothing,
    setLx = nothing, setLy = nothing, setLz = nothing,
    getCurrentSquare = function() return nil end,
    getInventory = function()
        return { AddItem = nothing, getAllTypeRecurse = function() return { size = zero } end,
                 getItems = function() return { size = zero } end }
    end,
    getModData = function() return {} end, setHaloNote = nothing,
    removeFromHands = nothing,
    isGhostMode = function(self) return self.ghost == true end,
    getClothingItem_Back = function() return nil end,
    getWornItems = function() return { size = function() return 0 end } end,
    setBlockMovement = function(self, on) self.blocked = on end,
    setIgnoreMovement = function(self, on) self.ignored = on end,
    setIgnoreAimingInput = function(self, on) self.noAim = on end,
    setAuthorizeMeleeAction = function(self, on) self.shoves = on end,
    setGhostMode = function(self, on) self.ghost = on end,
    getEmitter = function() return nil end,
    getUsername = function() return "tester" end,
    getForwardDirection = function() return { getX = zero, getY = function() return 1 end } end,
    setForwardDirection = function(self, x, y) self.facing = { x, y } end,
}

getPlayer = function() return player end
getRandomUUID = function() return "uuid" end

-- One item, enough to be put on a square and carried. The bench creates these.
instanceItem = function(name)
    -- An item that has been put on a square knows the world object the game made for it. That
    -- is what the mod keeps hold of: what AddWorldInventoryItem returns is a ComboItem, and
    -- handing one of those to removeWorldObject throws.
    local item
    item = { getFullType = function() return name end,
             getModData = function() item.md = item.md or {} return item.md end,
             getName = function() return name end,
             setWorldXRotation = function(_, deg) item.rx = deg end,
             setWorldYRotation = function(_, deg) item.ry = deg end,
             setWorldZRotation = function(_, deg) item.turn = deg end,
    }
    local world = { kind = "worldItem", item = item, getItem = function() return item end }
    item.getWorldItem = function() return world end
    return item
end
getCell = function()
    return { getGridSquare = function() return theSquare end,
             addLamppost = function() __lights = __lights + 1 end }
end
getWorld = function() return { getFreeEmitter = function() return nil end } end
getCore = function()
    return { getScreenWidth = function() return 1600 end,
             getScreenHeight = function() return 900 end,
             -- A binding the game has never heard of comes back as zero, and the mod has to
             -- fall back to its own default rather than compare every key press against nil.
             -- One declared in keyBinding comes back as its key, as in the game.
             getKey = function(_, id)
                 for _, row in ipairs(keyBinding) do if row.value == id then return row.key or 0 end end
                 return 0
             end }
end
getClimateManager = function()
    return { getWindspeedKph = function() return 8 end,
             getWindAngleDegrees = function() return 90 end,
             getWindIntensity = function() return 0.3 end,
             getMaxWindspeedKph = function() return 30 end,
             getWindAngleIntensity = function() return 0.25 end,
             getAirTemperatureForCharacter = function() return 14 end,
             getTemperature = function() return 14 end,
             getSnowStrength = zero, getPrecipitationIsSnow = no,
        getPrecipitationIntensity = zero,
             -- What the bench asks for: snow, a blizzard now, and the storm the game keeps for
             -- the first winter. All of them answer nothing, which is all the caller wants.
             setPrecipitationIsSnow = nothing,
             transmitTriggerBlizzard = nothing,
             triggerWinterIsComingStorm = nothing,
             getSeasonNameTranslated = function() return "winter" end }
end

-- The calendar. Months are counted from zero in this game, and the bench sets one.
getGameTime = function()
    return { setMonth = nothing, getMonth = zero, setDay = nothing, getDay = zero,
             setYear = nothing, getYear = function() return 1993 end, getWorldAgeHours = function() return 100 end }
end

getTexture = function() return nil end
getText = function(key) return key end
getTextOrNull = function(key) return key end
getTimestampMs = function() return 1000 end
isClient = no
ZombRand = function(n) return n - 1 end
SandboxVars = { VFPVDrone = { Bench = true } }     -- the bench is off unless asked for
isServer = no
sendAddItemToContainer = nothing
sendRemoveItemFromContainer = sendRemoveItemFromContainer or nothing
isKeyDown = no
getMouseX = function() return __mouseX or 800 end
isMouseButtonDown = function(b) return __click == b end
getItemNameFromFullType = function(t) return "name of " .. t end
setMouseXY = function(x) __mouseX = x end
sendClientCommand = nothing
addSound = nothing
getFileWriter = function() return nil end
getFileReader = function() return nil end

-- ---------------------------------------------------------------- what is worn and hung
require = function() end
ISBaseTimedAction = {}
-- The game's own: puts the battery in the charger.
ISConnectCarBatteryToChargerAction = { complete = function(self) self.charger.bat = self.battery return true end }
function ISBaseTimedAction:derive() local c = setmetatable({}, { __index = self }) return c end
function ISBaseTimedAction.new(class, character) return setmetatable({ character = character }, { __index = class }) end
function ISBaseTimedAction:setActionAnim(name) __anims = (__anims or "") .. name .. " " end
function ISBaseTimedAction:setAnimVariable(k, v) if k == "LootPosition" then __lootAt = v end end
function ISBaseTimedAction:forceComplete() __completed = (__completed or 0) + 1 end
function ISBaseTimedAction.perform() end
function ISBaseTimedAction.stop() end
ISClothingExtraAction = { createItemNew = function(_, _, new) return new end }
ISTimedActionQueue = { clear = nothing, add = function(a) __queued = a end }
ISHotbarAttachDefinition = {}
local function list()
    local t = {}
    return { add = function(_, v) t[#t + 1] = v end, size = function() return #t end, get = function(_, i) return t[i + 1] end }
end
ArrayList = { new = list }
getPlayerHotbar = function() return { refresh = function() __refreshed = (__refreshed or 0) + 1 end } end
__attachments = {}
local function body(name)
    return { getAttachmentById = function(_, id) return __attachments[name .. id] end,
             addAttachment = function(_, a) __attachments[name .. a.id] = a return a end }
end
local bodies = { MaleBody = body("M"), FemaleBody = body("F") }
getScriptManager = function() return { getModelScript = function(_, n) return bodies[n] end } end
local function vec() return { set = function(v, x, y, z) v.x, v.y, v.z = x, y, z end } end
ModelAttachment = { new = function(id)
    local at, turn = vec(), vec()
    return { id = id, at = at, turn = turn, setBone = function(a, b) a.bone = b end,
             getOffset = function() return at end, getRotate = function() return turn end }
end }
__locations = 0
AttachedLocations = { getGroup = function()
    return { getOrCreateLocation = function()
        __locations = __locations + 1
        return { setAttachmentName = nothing }
    end }
end }
BodyLocations = { getGroup = function() return { getOrCreateLocation = nothing } end }
ItemBodyLocation = { get = function() return "strap" end, register = nothing }
ResourceLocation = { of = function(id) return id end }

__menus = 0
ISHotbar = { doMenuFromInventory = function() __menus = __menus + 1 end }

-- No model pack installed, which is the dull truth for most players: the shapes stay off.
getModInfoByID = function() return nil end
getActivatedMods = function() return { size = zero, get = function() return nil end } end
-- The game's flag and type enums, each constant standing for its own name.
IsoFlagType = setmetatable({}, { __index = function(_, k) return "flag:" .. k end })
IsoObjectType = setmetatable({}, { __index = function(_, k) return "type:" .. k end })
