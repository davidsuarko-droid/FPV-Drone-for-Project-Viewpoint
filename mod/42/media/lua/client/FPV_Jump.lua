--[[
    A one-off jump to Louisville, because Rax's cheat menu will not teleport while Viewpoint is
    running and the pilot wants to fly over a city rather than a field.

    It is the game's own teleport, the same call the debug menu makes, so nothing is written by
    hand into the save. A flag in the save's ModData means it can only ever happen once: load
    the game, land in Louisville, and this file is dead weight afterwards - delete it.
--]]

local WHERE = { x = 12896, y = 1739, z = 0 }
local waited = 0

local function jumpOnce()
    -- A moment after the world is up: teleporting on the very first tick lands in a cell that
    -- has not been streamed in yet.
    waited = waited + 1
    if waited < 60 then return end
    Events.OnTick.Remove(jumpOnce)

    local md = ModData.getOrCreate("FPVDrone")
    if md.jumped then return end

    local p = getPlayer()
    if not p then return end
    md.jumped = true
    local ok, err = pcall(function() p:teleportTo(WHERE.x, WHERE.y, WHERE.z) end)
    if ok then
        print("[FPVDrone] jumped to Louisville: " .. WHERE.x .. "," .. WHERE.y)
    else
        md.jumped = nil                      -- it did not happen, so let the next load try again
        print("[FPVDrone] jump failed: " .. tostring(err))
    end
end

Events.OnTick.Add(jumpOnce)
