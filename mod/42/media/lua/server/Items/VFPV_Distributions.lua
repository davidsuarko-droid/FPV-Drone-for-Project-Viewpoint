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

--[[ FPV Drone: where the drones, their parts and the magazines are found (DVD 28.11.2026,
     the second go 30.11.2026).

     Into the game's own loot lists, by the game's own weights (a Remote is 20 in an electronics
     store, the electronics magazine 8 on its rack). Mostly electronics stores and their crates.
     A 5" and a Delivery are home-made, nobody sold them in 1993: only now and then in a garage.
     The whoops are toy helicopters, in the shops and with the toys. Few motors: a hair dryer is
     where they come from. The magazines: the base one as common as the game's own, the advanced
     one a third of that, the secret one rarer still and in the army's stores. The sandbox loot
     rarity applies to them as to the rest.
]]

require "Items/ProceduralDistributions"

VFPVLoot = {
    ElectronicStoreMisc = {
        VFPVPack5 = 4, VFPVPack7 = 2,
        VFPVMotor5 = 1, VFPVMotorWhoop = 1,
        VFPVCamera = 3, VFPVCameraWhoop = 2,
        VFPVAntenna = 3, VFPVAntennaWhoop = 2, VFPVAntennaLong = 0.3,
        VFPVFrameBleatley = 1, VFPVFrameTablas = 0.5, VFPVFramePillBody = 0.5, VFPVFrameDelivery7 = 0.3,
        VFPVController = 2, VFPVGoggles = 2,
        VFPVModuleGreen = 1, VFPVModuleYellow = 1, VFPVModuleRed = 1, VFPVModuleBlue = 1,
        VFPVTablas = 1, VFPVPillBody = 1,
    },
    StoreShelfElectronics = {
        VFPVTablas = 1, VFPVPillBody = 1, VFPVPack5 = 2,
        VFPVController = 1, VFPVGoggles = 1,
    },
    GigamartHouseElectronics = {
        VFPVTablas = 1, VFPVPillBody = 1, VFPVPack5 = 2,
        VFPVController = 1, VFPVGoggles = 1,
    },
    CrateElectronics = {
        VFPVMotor5 = 1, VFPVMotorWhoop = 1, VFPVCamera = 2, VFPVAntenna = 2,
        VFPVPack5 = 2, VFPVPack7 = 1,
    },
    GarageTools = {
        VFPVBleatley = 0.3, VFPVDelivery7 = 0.1, VFPVFrameBleatley = 0.5, VFPVMotor5 = 0.5, VFPVPack5 = 1,
        VFPVController = 0.3, VFPVGoggles = 0.3, VFPVMagazine = 0.5, VFPVMagazineAdvanced = 0.2,
    },
    CrateToys = { VFPVTablas = 1, VFPVPillBody = 1 },
    GigamartToys = { VFPVTablas = 1, VFPVPillBody = 1 },
    ElectronicStoreMagazines = { VFPVMagazine = 4, VFPVMagazineAdvanced = 1.5, VFPVMagazineSecret = 0.4 },
    BookstoreHobbies = { VFPVMagazine = 2, VFPVMagazineAdvanced = 0.8, VFPVMagazineSecret = 0.2 },
    MagazineRackMixed = { VFPVMagazine = 0.5, VFPVMagazineAdvanced = 0.2 },
    ArmyStorageElectronics = { VFPVMagazineSecret = 0.5 },
}

function VFPVLoot.add(lists)
    local put = 0
    for list, items in pairs(VFPVLoot) do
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

VFPVLoot.add(ProceduralDistributions.list)
