-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
--
-- This program is free software: you can redistribute it and/or modify it under
-- the terms of the GNU General Public License as published by the Free Software
-- Foundation, either version 3 of the License, or (at your option) any later
-- version. See <https://www.gnu.org/licenses/> for the full text.
--
-- SPDX-License-Identifier: GPL-3.0-or-later

--[[ FPV Drone: what the crafts in FPVDrone_recipes.txt do besides swapping items (DVD 28.11.2026).

     The game calls these by name when a recipe is done, with the recipe's data and the crafter.
     A drone put together has no pack yet; one taken apart hands its pack (with what was left in
     it) and the charge taped to it to the pilot, as "Снять аккумулятор" and "Отмотать" do.
]]

FPVCraft = FPVCraft or {}

-- ponytail: here in client/, as the packs and the tape are; a dedicated server would need them in shared/.
function FPVCraft.assembled(data, character)
    local made = data:getAllCreatedItems()
    for i = 0, made:size() - 1 do
        local drone = made:get(i)
        if FPVPack.FOR[drone:getFullType()] then
            drone:getModData().fpvNoPack = true
            FPVPack.describe(drone)
            if FPVDrone.dress then FPVDrone.dress(drone) end
        end
    end
end

function FPVCraft.dismantled(data, character)
    local used = data:getAllConsumedItems()
    for i = 0, used:size() - 1 do
        local drone = used:get(i)
        if FPVPack.FOR[drone:getFullType()] then
            FPVPack.takeOff(character, drone)
            local md = drone:getModData()
            local charge = FPVTape.KINDS[md.fpvCharge or 0]
            if charge then character:getInventory():AddItem(charge) end
            md.fpvCharge = 0
        end
    end
end
