-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
--
-- This program is free software: you can redistribute it and/or modify it under
-- the terms of the GNU General Public License as published by the Free Software
-- Foundation, either version 3 of the License, or (at your option) any later
-- version. See <https://www.gnu.org/licenses/> for the full text.
--
-- SPDX-License-Identifier: GPL-3.0-or-later

--[[ FPV Drone: where the drones, their parts and the magazine are found (DVD 28.11.2026).

     Into the game's own loot lists, by the game's own weights (a Remote is 20 in an electronics
     store, the electronics magazine 8 on its rack). Mostly electronics stores and their crates;
     the whoops with the toys; now and then a 5" and its parts in a garage, someone's hobby. The
     sandbox loot rarity applies to them as to the rest.
]]

require "Items/ProceduralDistributions"

FPVLoot = {
    ElectronicStoreMisc = {
        FPVPack5 = 4, FPVPackWhoop = 4, FPVPack7 = 2, FPVCharger = 2,
        FPVMotor5 = 3, FPVMotorWhoop = 3, FPVMotor7 = 1,
        FPVCamera = 3, FPVCameraTablas = 1, FPVCameraPillBody = 1,
        FPVAntenna = 3, FPVAntennaTablas = 1, FPVAntennaPillBody = 1,
        FPVFrameBleatley = 1, FPVFrameTablas = 0.5, FPVFramePillBody = 0.5, FPVFrameDelivery7 = 0.3,
        FPVController = 2, FPVGoggles = 2,
        FPVModuleGreen = 1, FPVModuleYellow = 1, FPVModuleRed = 1, FPVModuleBlue = 1,
        FPVTablas = 1, FPVPillBody = 1, FPVBleatley = 0.5, FPVDelivery7 = 0.2,
    },
    StoreShelfElectronics = {
        FPVTablas = 1, FPVPillBody = 1, FPVPackWhoop = 3, FPVPack5 = 2, FPVCharger = 1,
        FPVController = 1, FPVGoggles = 1,
    },
    GigamartHouseElectronics = {
        FPVTablas = 1, FPVPillBody = 1, FPVPackWhoop = 3, FPVPack5 = 2, FPVCharger = 1,
        FPVController = 1, FPVGoggles = 1,
    },
    CrateElectronics = {
        FPVMotor5 = 2, FPVMotorWhoop = 2, FPVMotor7 = 1, FPVCamera = 2, FPVAntenna = 2,
        FPVPack5 = 2, FPVPackWhoop = 2, FPVPack7 = 1, FPVCharger = 1,
    },
    GarageTools = {
        FPVBleatley = 0.3, FPVFrameBleatley = 0.5, FPVMotor5 = 0.5, FPVPack5 = 1,
        FPVController = 0.3, FPVGoggles = 0.3, FPVMagazine = 0.5,
    },
    CrateToys = { FPVTablas = 1, FPVPillBody = 1, FPVPackWhoop = 2 },
    GigamartToys = { FPVTablas = 1, FPVPillBody = 1, FPVPackWhoop = 2 },
    ElectronicStoreMagazines = { FPVMagazine = 4 },
    BookstoreHobbies = { FPVMagazine = 2 },
    MagazineRackMixed = { FPVMagazine = 0.5 },
}

function FPVLoot.add(lists)
    local put = 0
    for list, items in pairs(FPVLoot) do
        local into = type(items) == "table" and lists[list]
        if into and into.items then
            for name, weight in pairs(items) do
                table.insert(into.items, "Base." .. name)
                table.insert(into.items, weight)
                put = put + 1
            end
        end
    end
    return put
end

FPVLoot.add(ProceduralDistributions.list)
