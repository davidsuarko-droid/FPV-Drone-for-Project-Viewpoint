-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
--
-- This program is free software: you can redistribute it and/or modify it under
-- the terms of the GNU General Public License as published by the Free Software
-- Foundation, either version 3 of the License, or (at your option) any later
-- version. See <https://www.gnu.org/licenses/> for the full text.
--
-- SPDX-License-Identifier: GPL-3.0-or-later

--[[
    Passing drone positions between players.

    The server does not simulate anything here - the drone is flown on its owner's machine - it
    only stamps who a message came from and passes it on, so a client cannot claim to be someone
    else's drone. Everything is relayed to everyone: the clients work out for themselves what is
    close enough to hear, and a position ten times a second is far cheaper than the vehicles the
    game already syncs.
--]]

local MODULE = "FPVDrone"

Events.OnClientCommand.Add(function(module, command, player, args)
    if module ~= MODULE or not player then return end
    if command ~= "state" and command ~= "gone" and command ~= "bang" then return end
    args = args or {}
    args.owner = player:getUsername()           -- stamped here, never taken from the client
    sendServerCommand(MODULE, command, args)
end)
