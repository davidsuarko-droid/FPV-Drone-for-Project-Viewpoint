-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
-- SPDX-License-Identifier: GPL-3.0-or-later

--[[ FPV Drone: what the drone pilot starts with (DVD 06.12.2026).

     The profession is in registries.lua and scripts/FPVDrone_profession.txt. A new character of
     it has the 5" they flew, a spare pack, the goggles and the radio, and the screwdriver they
     mended it with: the rest have to find all of it, and the magazines to make it.
]]

require "FPV_Hook"

FPVStart = FPVStart or {}

FPVStart.PROFESSION = "fpvdrone:dronepilot"
FPVStart.KIT = { "Base.FPVBleatley", "Base.FPVPack5", "Base.FPVGoggles", "Base.FPVController", "Base.Screwdriver" }

--- Into the inventory of a new drone pilot; how many things went in.
function FPVStart.kit(p)
    -- On a server the server gives it, as the game's own SpawnItems does: a client's would be its alone.
    if isClient() or not (p and CharacterProfession and ResourceLocation) then return 0 end
    local pilot = CharacterProfession.get(ResourceLocation.of(FPVStart.PROFESSION))
    if not (pilot and p:getDescriptor():isCharacterProfession(pilot)) then return 0 end
    for _, t in ipairs(FPVStart.KIT) do p:getInventory():AddItem(t) end
    return #FPVStart.KIT
end

FPVHook.on("OnNewGame", "FPV_Start.OnNewGame", function(p) pcall(FPVStart.kit, p) end)
