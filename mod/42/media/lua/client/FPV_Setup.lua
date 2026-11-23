-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
--
-- This program is free software: you can redistribute it and/or modify it under
-- the terms of the GNU General Public License as published by the Free Software
-- Foundation, either version 3 of the License, or (at your option) any later
-- version. See <https://www.gnu.org/licenses/> for the full text.
--
-- SPDX-License-Identifier: GPL-3.0-or-later

--[[ FPV Drone: transmitter setup inside the game (F10).

     Binding works the way key bindings do: press the row, move the stick or flick the switch you
     want, and it is bound, direction included. Below that: centres and ends by hand, a reverse
     button per row, and every axis and button shown live.

     All the state lives in Java (the FPVDroneJ table); this file is only the screen. Every word
     on it comes from media/lua/shared/Translate - the game does not read Lua files as UTF-8, so
     text written here directly would come out as rubbish.
]]

local FUNCS = {
    { id = 0, key = "UI_FPV_Throttle" },
    { id = 1, key = "UI_FPV_Roll" },
    { id = 2, key = "UI_FPV_Pitch" },
    { id = 3, key = "UI_FPV_Yaw" },
    { id = 4, key = "UI_FPV_Mode" },
    { id = 5, key = "UI_FPV_Goggles" },
    { id = 6, key = "UI_FPV_Tilt" },
}

FPVSetup = ISPanel:derive("FPVSetup")

function FPVSetup:new()
    local w, h = 800, 560
    local o = ISPanel.new(self, (getCore():getScreenWidth() - w) / 2,
                                (getCore():getScreenHeight() - h) / 2, w, h)
    o.backgroundColor = { r = 0, g = 0, b = 0, a = 0.88 }
    o.borderColor = { r = 0.45, g = 1, b = 0.5, a = 0.7 }
    o.moveWithMouse = true
    o.rows = {}
    o.note = getText("UI_FPV_Hint")
    return o
end

--- Split on a one-character separator. The pattern always eats that character, so the scan
--- always moves forward: a pattern that can match nothing never ends in this game's Lua.
local function splitOn(line, sep)
    local parts, n = {}, 0
    for part in string.gmatch((line or "") .. sep, "([^" .. sep .. "]*)" .. sep) do
        n = n + 1
        parts[n] = part
    end
    return parts, n
end

function FPVSetup:createChildren()
    ISPanel.createChildren(self)
    local y = 48
    for i, f in ipairs(FUNCS) do
        local row = {}
        row.bind = ISButton:new(14, y, 120, 24, getText("UI_FPV_Bind"), self, FPVSetup.onBind)
        row.bind.internal = f.id
        row.bind:initialise()
        self:addChild(row.bind)

        row.flip = ISButton:new(142, y, 110, 24, getText("UI_FPV_Flip"), self, FPVSetup.onFlip)
        row.flip.internal = f.id
        row.flip:initialise()
        self:addChild(row.flip)

        self.rows[i] = row
        y = y + 30
    end

    y = y + 8
    self.centreButton = ISButton:new(14, y, 300, 24, getText("UI_FPV_Centre"), self, FPVSetup.onCentre)
    self.centreButton:initialise()
    self:addChild(self.centreButton)

    self.endsButton = ISButton:new(324, y, 300, 24, getText("UI_FPV_Ends"), self, FPVSetup.onEnds)
    self.endsButton:initialise()
    self:addChild(self.endsButton)

    y = y + 32
    self.saveButton = ISButton:new(14, y, 120, 24, getText("UI_FPV_Save"), self, FPVSetup.onSave)
    self.saveButton:initialise()
    self:addChild(self.saveButton)

    self.closeButton = ISButton:new(142, y, 110, 24, getText("UI_FPV_Close"), self, FPVSetup.onClose)
    self.closeButton:initialise()
    self:addChild(self.closeButton)
    self.listY = y + 36
end

function FPVSetup:onBind(button) FPVDroneJ.bind(button.internal) end
function FPVSetup:onFlip(button) FPVDroneJ.flip(button.internal) end

function FPVSetup:onCentre()
    FPVDroneJ.calibrateCentre()
    self.note = getText("UI_FPV_CentreDone")
end

function FPVSetup:onEnds()
    FPVDroneJ.calibrateEnds()
    self.note = getText("UI_FPV_EndsHint")
end

function FPVSetup:onSave()
    local text = FPVDroneJ.calibrationText()
    if not text or text == "" then return end
    local w = getFileWriter("fpv-radio.cfg", true, false)
    if not w then return end
    w:write(text)
    w:close()
    self.note = getText("UI_FPV_Saved")
end

function FPVSetup:onClose()
    print("[FPVDrone] setup: closing the window")
    FPVDroneJ.bindCancel()
    self:setVisible(false)
    self:removeFromUIManager()
    FPVSetup.instance = nil
end

local function tint(hot)
    if hot then return 1, 0.85, 0.3 else return 0.45, 1, 0.5 end
end

function FPVSetup:bar(x, y, w, h, fill, hot)
    local r, g, b = tint(hot)
    self:drawRect(x, y, w, h, 0.3, 0, 0, 0)
    self:drawRect(x, y, math.max(0, math.min(1, fill)) * w, h, 0.75, r, g, b)
    self:drawRectBorder(x, y, w, h, 0.5, r, g, b)
end

--- How long a frame of this window took, when it took too long.
---
--- The pilot reports that pressing F10 freezes the game hard and does not let go. Nothing in
--- this file can hang - every loop here is bounded by the number of channels, and the whole
--- window is about twenty draw calls - and the console shows no error of any kind, so the
--- cause is somewhere this file cannot see from the inside. Rather than guess at it a third
--- time, the window now times itself and says so. One press of F10 then answers the question:
--- a line here means the stall is ours, silence means it is not, and either way the next fix
--- is aimed instead of hopeful.
local slowest = 0

function FPVSetup:render()
    local began = getTimestampMs()
    ISPanel.render(self)
    if not FPVDroneJ then return end

    local parts, n = splitOn(FPVDroneJ.channels(), ",")
    local name = (n > 0 and parts[1] ~= "") and parts[1] or getText("UI_FPV_NoRadio")
    local count = tonumber(parts[2]) or 0
    local stage, left = tonumber(parts[3]) or 0, tonumber(parts[4]) or 0

    self:drawText(getText("UI_FPV_Device", name), 14, 12, 0.45, 1, 0.5, 1, UIFont.Medium)
    self:drawTextRight(getText("UI_FPV_Axes", count), self.width - 14, 14, 0.45, 1, 0.5, 1, UIFont.Small)

    local waitingFor = tonumber(FPVDroneJ.binding()) or -1
    local bindings = splitOn(FPVDroneJ.bindings(), ";")

    local y = 48
    for i, f in ipairs(FUNCS) do
        local b = splitOn(bindings[i] or "-1,0,0", ",")
        local ch, btn, inv = tonumber(b[1]) or -1, tonumber(b[2]) or 0, (tonumber(b[3]) or 0) == 1
        local hot = waitingFor == f.id
        local r, g, bl = tint(hot)

        local what
        if hot then what = getText("UI_FPV_Waiting")
        elseif btn > 0 then what = getText("UI_FPV_Button", btn)
        elseif ch >= 0 then what = inv and getText("UI_FPV_AxisInv", ch + 1) or getText("UI_FPV_Axis", ch + 1)
        else what = getText("UI_FPV_None") end

        self:drawText(getText(f.key), 262, y + 4, r, g, bl, 1, UIFont.Small)
        self:drawTextRight(what, self.width - 170, y + 4, r, g, bl, 1, UIFont.Small)
        if ch >= 0 and ch < count then
            self:bar(self.width - 158, y + 5, 144, 14, ((tonumber(parts[5 + ch]) or 0) + 1) / 2, hot)
        end
        y = y + 30
    end

    local hint = self.note
    if stage == 1 then hint = getText("UI_FPV_StageCentre", left)
    elseif stage == 2 then hint = getText("UI_FPV_StageEnds", left) end
    self:drawText(hint, 14, self.listY, 1, 0.85, 0.3, 1, UIFont.Small)

    local top = self.listY + 24
    self:drawText(getText("UI_FPV_RawAxes"), 14, top, 0.45, 1, 0.5, 1, UIFont.Small)
    local bx, by = 14, top + 20
    for i = 0, count - 1 do
        self:drawText(getText("UI_FPV_Axis", i + 1), bx, by, 0.45, 1, 0.5, 1, UIFont.Small)
        self:bar(bx + 60, by + 3, 120, 12, ((tonumber(parts[5 + i]) or 0) + 1) / 2, false)
        by = by + 20
        if by > self.height - 26 then by = top + 20; bx = bx + 200 end
    end

    local tookSoFar = getTimestampMs() - began
    if tookSoFar > 40 and tookSoFar > slowest then
        slowest = tookSoFar
        print("[FPVDrone] setup window: " .. tookSoFar .. " ms before the raw buttons, "
                .. count .. " axes")
    end

    local bits = parts[5 + count]
    if bits and bits ~= "" then
        self:drawText(getText("UI_FPV_RawButtons"), 430, top, 0.45, 1, 0.5, 1, UIFont.Small)
        for i = 1, #bits do
            local on = string.sub(bits, i, i) == "1"
            self:bar(430 + (i - 1) * 28, top + 20, 24, 14, on and 1 or 0, false)
            self:drawText(tostring(i), 430 + (i - 1) * 28 + 7, top + 36, 0.45, 1, 0.5, 1, UIFont.Small)
        end
    end
end

function FPVSetup.toggle()
    if FPVSetup.instance then
        FPVSetup.instance:onClose()
        return
    end
    if not FPVDroneJ or not FPVDroneJ.ready() then
        print("[FPVDrone] setup: the Java side is not ready")
        return
    end
    print("[FPVDrone] setup: opening the window")
    local w = FPVSetup:new()
    w:initialise()
    w:instantiate()
    w:addToUIManager()
    w:setVisible(true)
    FPVSetup.instance = w
    print("[FPVDrone] setup: window open")
end
