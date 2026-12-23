-- FPV Drone for Project Viewpoint
-- SPDX-License-Identifier: GPL-3.0-or-later
-- With the linking exception in LICENSE-EXCEPTION.md (GPL section 7).
-- The strap the transmitter hangs on is a place of its own to wear something: every place the game
-- has round the neck is hidden under a jacket. The game runs this file before it reads the item
-- scripts, which name it. Registering twice throws.
local ID = "fpvdrone:strap"
if not (ResourceLocation and ItemBodyLocation.get(ResourceLocation.of(ID))) then
    ItemBodyLocation.register(ID)
end

-- The drone pilot's profession (DVD 06.12.2026): VFPVDrone_profession.txt describes it, VFPV_Start.lua
-- gives the kit.
local PILOT = "fpvdrone:dronepilot"
if CharacterProfession and not CharacterProfession.get(ResourceLocation.of(PILOT)) then
    CharacterProfession.register(PILOT)
end
