-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
-- SPDX-License-Identifier: GPL-3.0-or-later
-- With the linking exception in LICENSE-EXCEPTION.md (GPL section 7).

--[[ FPV Drone: what the drone pilot starts with (DVD 06.12.2026).

     The profession is in registries.lua and scripts/VFPVDrone_profession.txt. A new character of
     it has the 5" they flew, a spare pack, the goggles and the radio, and the screwdriver they
     mended it with: the rest have to find all of it, and the magazines to make it.
]]

require "VFPV_Hook"

VFPVStart = VFPVStart or {}

VFPVStart.PROFESSION = "fpvdrone:dronepilot"
VFPVStart.KIT = { "Base.VFPVBleatley", "Base.VFPVPack5", "Base.VFPVGoggles", "Base.VFPVController", "Base.Screwdriver" }

--- Into the inventory of a new drone pilot; how many things went in.
function VFPVStart.kit(p)
    -- On a server the server gives it, as the game's own SpawnItems does: a client's would be its alone.
    if isClient() or not (p and CharacterProfession and ResourceLocation) then return 0 end
    local pilot = CharacterProfession.get(ResourceLocation.of(VFPVStart.PROFESSION))
    if not (pilot and p:getDescriptor():isCharacterProfession(pilot)) then return 0 end
    for _, t in ipairs(VFPVStart.KIT) do p:getInventory():AddItem(t) end
    return #VFPVStart.KIT
end

VFPVHook.on("OnNewGame", "VFPV_Start.OnNewGame", function(p) pcall(VFPVStart.kit, p) end)
