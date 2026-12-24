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

--[[ VFPVCTL: the transmitter screen (F10 for now, the radio in the inventory later).

     The look is the one docs/radio-screen-prototype.html sets out: a program the character wrote
     himself in 1993, so it obeys what a text mode could do that year. One monospace font. Two
     intensities and no third, because a monochrome card had one intensity bit - a warning is
     bright with a marker, never a different colour. Inverse video for selection. Frames with the
     title cut into the top rule. Dot leaders between a name and its value, which is how every
     printed list of the period stayed readable.

     The leaders are not decoration. The first build of this screen put each column at a guessed
     offset, and "Drone Out, put out and away" (in Russian) ran straight over the channel beside it - a name
     written in two languages has no width you can guess in advance. A leader measures what is
     actually there and fills what is left, so the thing cannot come apart again.

     There are no ISButtons here. Every target is a rectangle this file drew and remembers, which
     is what lets a row be the button: press the function, then move the stick that should do it.
     That is how key bindings work everywhere, and it is one gesture instead of hunting for a
     small button at the end of a row.

     Every number on the screen is live and every one of them comes from the Java side (the
     VFPVDroneJ table): diagnostics() once a frame, checks() once a second, and nothing is computed
     here. A setup screen that calculates anything of its own is a screen that can disagree with
     the drone.

     Every word comes from media/lua/shared/Translate - the game does not read Lua files as UTF-8,
     so Russian written here directly would come out as rubbish.
]]

local PAGE_CONTROL, PAGE_RATES, PAGE_CHECKS, PAGE_STATE, PAGE_DEBUG, PAGE_WIZARD = 1, 2, 3, 4, 5, 6
local PAGE_GUIDE, PAGE_KEYS, PAGE_NEWS, PAGE_ROAD = 7, 8, 9, 10

--- The sections. Five at the top, each with one of the mod's own item icons (DVD 05.12.2026,
--- after Cheat Menu); the transmitter's six pages fold under CONTROL and are only listed while
--- one of them is open (DVD 16.12.2026, after Press F: "overloaded").
local SECTIONS = {
    { page = PAGE_GUIDE,   key = "UI_VFPV_PageGuide",   icon = "VFPVGoggles" },
    { page = PAGE_CONTROL, key = "UI_VFPV_PageControl", icon = "VFPVController", head = "radio" },
    { page = PAGE_CONTROL, key = "UI_VFPV_PageRadio",   sub = "radio" },
    { page = PAGE_WIZARD,  key = "UI_VFPV_PageWizard",  sub = "radio" },
    { page = PAGE_KEYS,    key = "UI_VFPV_PageKeys",    sub = "radio" },
    { page = PAGE_RATES,   key = "UI_VFPV_PageRates",   sub = "radio" },
    { page = PAGE_CHECKS,  key = "UI_VFPV_PageChecks",  sub = "radio" },
    { page = PAGE_STATE,   key = "UI_VFPV_PageState",   sub = "radio" },
    { page = PAGE_NEWS,    key = "UI_VFPV_PageNews",    icon = "VFPVMagazine" },
    { page = PAGE_ROAD,    key = "UI_VFPV_PageRoad",    icon = "VFPVModuleGreen" },
    { page = PAGE_DEBUG,   key = "UI_VFPV_PageDebug",   icon = "VFPVBleatley", head = "bench" },
    { page = PAGE_DEBUG,   key = "UI_VFPV_DebugTabGive",   sub = "bench", tab = 1 },
    { page = PAGE_DEBUG,   key = "UI_VFPV_DebugTabFlight", sub = "bench", tab = 2 },
    { page = PAGE_DEBUG,   key = "UI_VFPV_DebugTabLoad",   sub = "bench", tab = 3 },
    { page = PAGE_DEBUG,   key = "UI_VFPV_DebugTabWorld",  sub = "bench", tab = 4 },
    { page = PAGE_DEBUG,   key = "UI_VFPV_DebugTabTools",  sub = "bench", tab = 5 },
}

--- The guide: topics along the top, a few slides each. A slide is a clip recorded in the game
--- (media/ui/VFPV/Guide/<clip>/1.png, 2.png ... played round, the way Press F shows its
--- examples), one line of text and the keys it needs, read off the game's own bindings so a
--- pilot who moved one sees where he moved it. A clip not recorded yet is an empty frame.
local GUIDE = {
    { key = "UI_VFPV_GuideStart", slides = {
        { clip = "connect", text = "UI_VFPV_GuideConnect" },
        { clip = "takeoff", text = "UI_VFPV_GuideTakeoff", keys = { "FPV Drone Out" } },
        { clip = "arm",     text = "UI_VFPV_GuideArm",     keys = { "FPV Arm" } },
    } },
    { key = "UI_VFPV_GuideFly", slides = {
        { clip = "keyboard", text = "UI_VFPV_GuideKeyboard",
          keys = { "FPV Forward", "FPV Left", "FPV Back", "FPV Right", "FPV Up", "FPV Down" } },
        { clip = "radio",    text = "UI_VFPV_GuideRadio",  keys = { "FPV Setup" } },
        { clip = "modes",    text = "UI_VFPV_GuideModes",  keys = { "FPV Flight Mode", "FPV HUD" } },
    } },
    { key = "UI_VFPV_GuideLoad", slides = {
        { clip = "payload", text = "UI_VFPV_GuidePayload", keys = { "FPV Payload", "FPV Fire" } },
        { clip = "drop",    text = "UI_VFPV_GuideDrop",    keys = { "FPV Target", "FPV Drop" } },
    } },
    { key = "UI_VFPV_GuidePower", slides = {
        { clip = "battery", text = "UI_VFPV_GuideBattery" },
    } },
    { key = "UI_VFPV_GuideBuild", slides = {
        { clip = "craft", text = "UI_VFPV_GuideCraft" },
    } },
}

--- What changed, newest first. The window opens on it once after an update: see toggle().
local NEWS = { { ver = "0.6", key = "UI_VFPV_News06" } }

--- The road so far and ahead. `at`: 1 done, 2 now, 3 later. A picture at
--- media/ui/VFPV/Road/<n>.png is drawn in the ink when there is one.
local ROAD = {
    { ver = "0.1", key = "UI_VFPV_Road1", at = 1 },
    { ver = "0.2", key = "UI_VFPV_Road2", at = 1 },
    { ver = "0.3", key = "UI_VFPV_Road3", at = 1 },
    { ver = "0.4", key = "UI_VFPV_Road4", at = 1 },
    { ver = "0.5", key = "UI_VFPV_Road5", at = 1 },
    { ver = "0.6", key = "UI_VFPV_Road6", at = 2 },
    { ver = "1.0", key = "UI_VFPV_Road7", at = 3 },
    { ver = "1.x", key = "UI_VFPV_Road8", at = 3 },
}

--- The control page in three tabs. All ten roles on one page ran off the bottom of the window,
--- Drop over the key bar (DVD 05.12.2026).
local TABS = { "UI_VFPV_SecAxes", "UI_VFPV_SecFlight", "UI_VFPV_TabCamera" }

--- The roles, in the order a pilot sets them up. `id` is what bind() and flip() take, `sec`
--- starts a new section above the row.
---
--- The name is the English term and nothing else - that is the glossary rule - and the Russian
--- that says what it does lives on the line below it, where its width costs nothing.
---
--- Arm is id 7 and is the newest of them: for a long time the engine commanded arming from a
--- channel nobody could reassign, which is exactly the hole this screen exists to close. If the
--- Java side turns out not to offer it yet, the row says so instead of pretending - see armOk.
local ROLES = {
    { id = 0, key = "UI_VFPV_Throttle", axis = "thr",   note = "UI_VFPV_ThrottleNote", tab = 1 },
    { id = 1, key = "UI_VFPV_Roll",     axis = "roll",  note = "UI_VFPV_RollNote",     tab = 1 },
    { id = 2, key = "UI_VFPV_Pitch",    axis = "pitch", note = "UI_VFPV_PitchNote",    tab = 1 },
    { id = 3, key = "UI_VFPV_Yaw",      axis = "yaw",   note = "UI_VFPV_YawNote",      tab = 1 },
    { id = 7, key = "UI_VFPV_Arm",      src = "arm",    note = "UI_VFPV_ArmHint",      tab = 2 },
    { id = 4, key = "UI_VFPV_Mode",     src = "mode",   note = "UI_VFPV_ModeHint",     tab = 2 },
    { id = 5, key = "UI_VFPV_Goggles",  src = "toggle", note = "UI_VFPV_GogglesHint",  tab = 2 },
    { id = 6, key = "UI_VFPV_Tilt",     src = "tilt",   note = "UI_VFPV_TiltHint",     tab = 3, sec = "UI_VFPV_SecCamera" },
    { id = 9, key = "UI_VFPV_Payload",  src = "payload", note = "UI_VFPV_PayloadHint", tab = 3, sec = "UI_VFPV_SecPayload" },
    { id = 8, key = "UI_VFPV_Drop",     src = "drop",   note = "UI_VFPV_DropHint",     tab = 3 },
}

-- ---------------------------------------------------------------- the phosphor
--
-- Two intensities, as a monochrome card had: normal and bright. There is deliberately no third
-- colour anywhere in this file - when something is wrong it goes bright and gets a marker, which
-- is what the hardware of the period left you.

-- The colours of the Workshop cover (DVD 18.12.2026): its orange sky for the ink, the sun for the
-- bright, the silhouettes for the ground. Was phosphor green until then.
local INK  = { 0.922, 0.471, 0.157 }
local HI   = { 1.000, 0.839, 0.627 }
local BG   = { 0.110, 0.055, 0.031 }
local DIM  = 0.5                      -- the leaders and the rules: same ink, less of it

local BAR  = 18                       -- the title bar and the key bar
local LINE = 19                       -- one text line, the height of UIFont.Small
local W, H = 900, 648

local NAV_X, NAV_W = 10, 176
local BOX_X = 194
local BOX_W = W - BOX_X - 10
local CX    = BOX_X + 12              -- where a page's text starts
local CW    = 470                     -- how wide a page's rows are
local RX    = BOX_X + 496             -- the right panel, inside the same frame
local RW    = BOX_W - 506
local TOP   = BAR + 14                -- the top of the frames
local BOT   = H - BAR - 12            -- the bottom of them

VFPVSetup = ISPanel:derive("VFPVSetup")

local function font()
    -- Small, not Code, and this is a change the prototype would not have made.
    --
    -- The 1993 look wants one monospace face, and the game has one: UIFont.Code is Courier New
    -- at fourteen pixels with a line height of sixteen. On a screen it is thin, light, and the
    -- pilot could not read it. UIFont.Small is Noto Sans SemiBold at nineteen - half again as
    -- tall and far heavier in the stroke.
    --
    -- Nothing else about the look depends on the typeface: the frames, the two intensities, the
    -- inverse video and the dot leaders carry it, and every column here is measured rather than
    -- counted in characters, so a proportional face costs nothing. Readable beats period.
    return UIFont.Small or UIFont.Code
end

local function measure(s)
    local tm = getTextManager and getTextManager()
    if not tm or not tm.MeasureStringX then return #tostring(s or "") * 8 end
    return tm:MeasureStringX(font(), tostring(s or ""))
end

function VFPVSetup:new()
    local o = ISPanel.new(self, (getCore():getScreenWidth() - W) / 2,
                                (getCore():getScreenHeight() - H) / 2, W, H)
    o.backgroundColor = { r = BG[1], g = BG[2], b = BG[3], a = 0.96 }
    o.borderColor = { r = INK[1], g = INK[2], b = INK[3], a = 1 }
    o.moveWithMouse = true
    o.page = PAGE_GUIDE
    o.tab = 1
    o.topic, o.slide = 1, 1
    o.note = getText("UI_VFPV_Hint")
    o.checkLines = {}
    -- Every rectangle that can be pressed, rebuilt every frame. Rebuilding rather than keeping
    -- means a target can never outlive the thing it was drawn for.
    o.hits = {}
    -- Far enough back that the first frame fetches them: a screen that opens on an empty CHECKS
    -- page and fills it a second later looks broken for exactly that second.
    o.checksAt = -1e9
    return o
end

--- Split on a one-character separator.
---
--- The pattern always eats that separator, so the scan always moves forward. A Lua pattern that
--- can match the empty string never finishes in this game's Lua, and build.ps1 refuses one.
local function splitOn(line, sep)
    local parts, n = {}, 0
    for part in string.gmatch((line or "") .. sep, "([^" .. sep .. "]*)" .. sep) do
        n = n + 1
        parts[n] = part
    end
    return parts, n
end

--- The snapshot as a table. Keys hold dots (`roll.out`), so they are read, never guessed.
local function snapshot()
    local out = {}
    for _, pair in ipairs((splitOn(VFPVDroneJ.diagnostics(), ";"))) do
        local eq = string.find(pair, "=", 1, true)
        if eq and eq > 1 then
            out[string.sub(pair, 1, eq - 1)] = string.sub(pair, eq + 1)
        end
    end
    return out
end

--- Cut to fit a width, with an ellipsis: a device name is whatever its maker typed.
local function fit(s, w)
    s = tostring(s or "")
    if measure(s) <= w then return s end
    while #s > 1 and measure(s .. "...") > w do s = string.sub(s, 1, -2) end
    return s .. "..."
end

local function num(diag, key, fallback)
    return tonumber(diag[key] or "") or fallback
end

--- Words into lines no wider than w. The pattern cannot match nothing, so the scan moves on.
local function wrap(s, w)
    local lines, cur = {}, ""
    for word in string.gmatch(tostring(s or ""), "%S+") do
        local try = cur == "" and word or cur .. " " .. word
        if cur ~= "" and measure(try) > w then
            lines[#lines + 1] = cur
            cur = word
        else
            cur = try
        end
    end
    if cur ~= "" then lines[#lines + 1] = cur end
    return lines
end

--- A binding's key as the keyboard names it, or a dash for none.
local function keyName(id)
    local name
    pcall(function()
        local k = getCore():getKey(id) or 0
        if k > 0 then name = Keyboard.getKeyName(k) end
    end)
    return name and tostring(name) or "-"
end

--- A binding's label, the short part: "Drone Out" of "Drone Out · ...", "forward" of
--- "keyboard: forward".
local function keyLabel(id)
    local s = getText("UI_optionscreen_binding_" .. id)
    local dot = string.find(s, " · ", 1, true)
    if dot then return string.sub(s, 1, dot - 1) end
    local colon = string.find(s, ": ", 1, true)
    if colon then return string.sub(s, colon + 2) end
    return s
end

--- The frames of a clip, counted once. Missing ones are not looked for again.
local clips = {}
local function clipFrames(name)
    if clips[name] then return clips[name] end
    local out = {}
    for i = 1, 120 do
        local t = getTexture and getTexture("media/ui/VFPV/Guide/" .. name .. "/" .. i .. ".png")
        if not t then break end
        out[i] = t
    end
    clips[name] = out
    return out
end

-- ---------------------------------------------------------------- what a text mode could draw

--- Text in one of the two intensities.
function VFPVSetup:say(text, x, y, bright, alpha)
    local c = bright and HI or INK
    self:drawText(tostring(text), x, y, c[1], c[2], c[3], alpha or 1, font())
end

function VFPVSetup:sayRight(text, x, y, bright, alpha)
    local c = bright and HI or INK
    self:drawTextRight(tostring(text), x, y, c[1], c[2], c[3], alpha or 1, font())
end

--- A bar of the full width, written in the background colour on the ink: inverse video, which is
--- the only emphasis a monochrome card had.
function VFPVSetup:inverse(x, y, w, h, left, right)
    self:drawRect(x, y, w, h, 1, INK[1], INK[2], INK[3])
    if left then self:drawText(left, x + 8, y + 1, BG[1], BG[2], BG[3], 1, font()) end
    if right then self:drawTextRight(right, x + w - 8, y + 1, BG[1], BG[2], BG[3], 1, font()) end
end

--- A frame, with its title cut into the top rule the way Turbo Vision cut it in.
function VFPVSetup:frame(x, y, w, h, title, double)
    self:drawRectBorder(x, y, w, h, 1, INK[1], INK[2], INK[3])
    if double then
        self:drawRectBorder(x + 3, y + 3, w - 6, h - 6, DIM, INK[1], INK[2], INK[3])
    end
    if title then
        local tw = measure(title) + 16
        self:drawRect(x + 18, y - 7, tw, 15, 1, BG[1], BG[2], BG[3])
        self:say(title, x + 26, y - 8, true)
    end
end

--- A name, a dot leader, and a value: the field, and the whole reason this screen holds together.
function VFPVSetup:field(x, w, y, key, value, bright)
    self:say(key, x, y)
    local kw = measure(key)
    local vw = value and measure(value) or 0
    local from, to = x + kw + 7, x + w - vw - 7
    if to > from then
        local dot = " ."
        local dw = measure(dot)
        if dw > 0 then
            local n = math.floor((to - from) / dw)
            if n > 0 then
                self:drawText(string.rep(dot, n), from, y, INK[1], INK[2], INK[3], DIM, font())
            end
        end
    end
    if value then self:sayRight(value, x + w, y, bright) end
end

--- A section rule: a word, then a line to the edge, the way a listing marked its parts.
function VFPVSetup:rule(x, w, y, title)
    local t = "- " .. title .. " -"
    self:say(t, x, y, false, 0.8)
    local from = x + measure(t) + 8
    if x + w > from then
        self:drawRect(from, y + 8, x + w - from, 1, DIM, INK[1], INK[2], INK[3])
    end
end

--- A meter built out of blocks, because that is what a character cell could hold.
function VFPVSetup:meter(x, y, w, h, fill, bright)
    local c = bright and HI or INK
    self:drawRectBorder(x, y, w, h, DIM, c[1], c[2], c[3])
    local f = math.max(0, math.min(1, fill or 0))
    if f > 0 then self:drawRect(x + 1, y + 1, (w - 2) * f, h - 2, 0.85, c[1], c[2], c[3]) end
end

--- A switch, drawn as its positions with the one it is in picked out in inverse video.
function VFPVSetup:positions(x, y, labels, at)
    for i, label in ipairs(labels) do
        local w = measure(label) + 14
        if i - 1 == at then
            self:inverse(x, y, w, LINE - 1, label)
        else
            self:drawRectBorder(x, y, w, LINE - 1, DIM, INK[1], INK[2], INK[3])
            self:say(label, x + 7, y - 1)
        end
        x = x + w + 6
    end
end

--- An on/off switch: a slot with the knob at one end. "[X]" at the end of a row said nothing
--- about what it switched (DVD 05.12.2026), so it goes with its word in front of it.
function VFPVSetup:switch(x, y, on)
    local w, h = 26, LINE - 7
    local c = on and HI or INK
    self:drawRectBorder(x, y, w, h, on and 1 or DIM, c[1], c[2], c[3])
    if on then self:drawRect(x + 1, y + 1, w - 2, h - 2, 0.3, c[1], c[2], c[3]) end
    self:drawRect(on and x + w - 10 or x + 2, y + 2, 8, h - 4, 1, c[1], c[2], c[3])
    return w
end

--- One of the mod's item icons, in the ink: a coloured picture would be the one thing on the
--- screen not in the phosphor.
local icons = {}
function VFPVSetup:icon(name, x, y, size, c)
    if not name then return end
    if icons[name] == nil then
        icons[name] = getTexture and (getTexture("Item_" .. name)
                or getTexture("media/textures/Item_" .. name .. ".png")) or false
    end
    if icons[name] then
        self:drawTextureScaled(icons[name], x, y, size, size, 1, c[1], c[2], c[3])
    end
end

--- A stick, as a box with the gate drawn in it and the stick itself a block.
function VFPVSetup:stickBox(x, y, size, title, hx, hy)
    self:frame(x, y, size, size, title)
    local cx, cy = x + size / 2, y + size / 2
    self:drawRect(x + 6, cy, size - 12, 1, DIM, INK[1], INK[2], INK[3])
    self:drawRect(cx, y + 6, 1, size - 12, DIM, INK[1], INK[2], INK[3])
    local px = cx + math.max(-1, math.min(1, hx)) * (size / 2 - 10)
    local py = cy - math.max(-1, math.min(1, hy)) * (size / 2 - 10)
    self:drawRect(px - 4, py - 4, 8, 8, 1, HI[1], HI[2], HI[3])
end

-- ---------------------------------------------------------------- targets

--- Remember a rectangle that can be pressed. `id` is what a test presses it by.
function VFPVSetup:target(id, x, y, w, h, fn, arg)
    self.hits[#self.hits + 1] = { id = id, x = x, y = y, w = w, h = h, fn = fn, arg = arg }
end

--- Is the pointer over that rectangle right now?
function VFPVSetup:over(x, y, w, h)
    if not self.getMouseX then return false end
    local mx, my = self:getMouseX(), self:getMouseY()
    return mx >= x and mx < x + w and my >= y and my < y + h
end

function VFPVSetup:onMouseDown(x, y)
    self.numEdit = nil                  -- a number open for typing lets go of a press elsewhere
    for _, r in ipairs(self.hits) do
        if x >= r.x and x < r.x + r.w and y >= r.y and y < r.y + r.h then
            r.fn(self, r.arg)
            return true
        end
    end
    return ISPanel.onMouseDown(self, x, y)
end

--- Press a target by name. The key bar and the tests both go through this, so neither of them
--- needs to know where anything was drawn.
function VFPVSetup:press(id)
    for _, r in ipairs(self.hits) do
        if r.id == id then
            r.fn(self, r.arg)
            return true
        end
    end
    return false
end

-- ---------------------------------------------------------------- what the targets do

function VFPVSetup:onSection(page)
    if page == PAGE_DEBUG and not VFPVDebug.allowed() then return end
    self.page = page
    VFPVDroneJ.bindCancel()
    VFPVDroneJ.surveyEnd()
end

function VFPVSetup:onTab(i)
    self.tab = i
    VFPVDroneJ.bindCancel()
end

function VFPVSetup:onTopic(i) self.topic, self.slide = i, 1 end

--- One slide on or back, round the topic. Plus n before the remainder: the game's Lua keeps
--- the sign of a negative one, so back from the first slide came out as slide nought.
function VFPVSetup:onSlide(step)
    local n = #GUIDE[self.topic].slides
    self.slide = (self.slide - 1 + step + n) % n + 1
end

function VFPVSetup:onSurvey() VFPVDroneJ.surveyStart() end
function VFPVSetup:onSurveyEnd() VFPVDroneJ.surveyEnd() end
function VFPVSetup:onSurveyApply()
    VFPVDroneJ.surveyApply()
    self.note = getText("UI_VFPV_WizardDone")
    self:onSection(PAGE_CONTROL)
end

function VFPVSetup:onBind(id)
    if id == 7 and not self.armOk then
        self.note = getText("UI_VFPV_ArmNoBind")
        return
    end
    -- The row that is already waiting: pressing it again is "never mind".
    if (tonumber(VFPVDroneJ.binding()) or -1) == id then
        VFPVDroneJ.bindCancel()
        return
    end
    VFPVDroneJ.bind(id)
end

function VFPVSetup:onFlip(id)
    if id == 7 and not self.armOk then
        self.note = getText("UI_VFPV_ArmNoBind")
        return
    end
    VFPVDroneJ.flip(id)
end

function VFPVSetup:onCentre()
    VFPVDroneJ.calibrateCentre()
    self.note = getText("UI_VFPV_CentreDone")
end

function VFPVSetup:onEnds()
    VFPVDroneJ.calibrateEnds()
    self.note = getText("UI_VFPV_EndsHint")
end

function VFPVSetup:onCheckAgain() self.checksAt = 0 end

function VFPVSetup:onSave()
    local text = VFPVDroneJ.calibrationText()
    if not text or text == "" then return end
    local w = getFileWriter("fpv-radio.cfg", true, false)
    if not w then return end
    w:write(text)
    w:close()
    self.note = getText("UI_VFPV_Saved")
end

function VFPVSetup:onClose()
    VFPVDroneJ.bindCancel()
    VFPVDroneJ.surveyEnd()
    self:setVisible(false)
    self:removeFromUIManager()
    VFPVSetup.instance = nil
end

function VFPVSetup:onHitboxes() VFPVDebug.toggleHitboxes() end
function VFPVSetup:onBuild(i) VFPVDebug.build(i) end
function VFPVSetup:onMark(i) VFPVDebug.mark(i) end
function VFPVSetup:onGoMark(i) VFPVDebug.goMark(i) end
function VFPVSetup:onWeather(w) VFPVDebug.weather(w) end
function VFPVSetup:onFreshPack() VFPVDebug.freshPack() end
function VFPVSetup:onUncrash() VFPVDebug.uncrash() end
function VFPVSetup:onEndless() VFPVDebug.endlessToggle() end
function VFPVSetup:onGhost() VFPVDebug.ghostToggle() end

--- The next device to fly on: whatever is found, then each one plugged in, then the keyboard,
--- and round again. One that was chosen and then unplugged starts the round over.
function VFPVSetup.nextDevice(pick, list)
    local order = { "" }
    for _, n in ipairs((splitOn(list or "", "|"))) do
        if n ~= "" then order[#order + 1] = n end
    end
    order[#order + 1] = "keyboard"
    for i, v in ipairs(order) do
        if v == pick then return order[i % #order + 1] end
    end
    return ""
end

function VFPVSetup:onDevice()
    VFPVDroneJ.pickDevice(VFPVSetup.nextDevice(VFPVDroneJ.pickedDevice() or "", VFPVDroneJ.devices() or ""))
end
function VFPVSetup:onGive()
    VFPVDebug.note = getText("UI_VFPV_DebugGiven", VFPVWear.giveAll())
end
function VFPVSetup:onDrone(arg) VFPVDebug.giveDrone(arg[1], arg[2]) end
function VFPVSetup:onSkill(step) VFPVDebug.skill(step) end
function VFPVSetup:onKit(name)
    VFPVDebug.note = getText("UI_VFPV_DebugGiven", VFPVCraft.giveKit(getPlayer(), name))
end
function VFPVSetup:onSelfTest()
    VFPVDebug.note = getText(VFPVSelfTest.start(getPlayer()) and "UI_VFPV_SelfTestStarted" or "UI_VFPV_SelfTestBusy")
end
function VFPVSetup:onKind() VFPVDebug.nextKind() end
function VFPVSetup:onGround() VFPVDebug.provingGround() end
function VFPVSetup:onReload() VFPVDebug.reloadLua() end
function VFPVSetup:onBomber() VFPVDebug.bomber() end
function VFPVSetup:onDropper() VFPVDebug.setDropper(not VFPVDebug.dropper) end
function VFPVSetup:onWatch() VFPVDebug.watchToggle() end
function VFPVSetup:onEcho() VFPVNet.echoToggle() end
function VFPVSetup:onPark() VFPVDebug.park() end
function VFPVSetup:onUnpark() VFPVDebug.unpark() end

-- ---------------------------------------------------------------- the chrome

--- An action: a word in brackets that lights up under the pointer, pressed like everything else.
function VFPVSetup:action(id, x, y, label, fn, arg, lit)
    local text = "[ " .. label .. " ]"
    local w, h = measure(text) + 4, LINE + 2
    if self:over(x, y, w, h) then
        self:inverse(x, y, w, h, text)
    else
        -- `lit` is for the handful of actions the page exists for - the calibration - which
        -- have to be findable without hunting along a row of identical brackets.
        self:say(text, x + 2, y, lit)
    end
    self:target(id, x, y, w, h, fn, arg)
    return w
end

--- The open page's name: the last section that has it, so a page under a heading is called by
--- its own name and not the heading's.
function VFPVSetup:pageName()
    local page = ""
    for _, s in ipairs(SECTIONS) do
        if s.page == self.page and (not s.tab or s.tab == (self.debugTab or 1)) then page = getText(s.key) end
    end
    return page
end

function VFPVSetup:titleBar()
    local clock = ""
    if getGameTime then
        local t = getGameTime()
        local hour = t and t.getTimeOfDay and t:getTimeOfDay() or nil
        if hour then
            clock = string.format("%02d:%02d", math.floor(hour) % 24, math.floor(hour % 1 * 60))
        end
    end
    self:inverse(0, 0, W, BAR, "VFPVCTL " .. VFPVDroneJ.version(), self:pageName() .. "   " .. clock)
end

function VFPVSetup:keyBar()
    local y = H - BAR
    self:drawRect(0, y, W, BAR, 1, INK[1], INK[2], INK[3])
    local x = 8
    local keys = {
        { "UI_VFPV_KeyChecks", function(s) s:onSection(PAGE_CHECKS) end },
        { "UI_VFPV_KeyCal",    VFPVSetup.onCentre },
        { "UI_VFPV_KeySave",   VFPVSetup.onSave },
        { "UI_VFPV_KeyBench",  function(s) s:onSection(PAGE_DEBUG) end },
        { "UI_VFPV_Close",     VFPVSetup.onClose },
    }
    for i = #keys, 1, -1 do
        if keys[i][1] == "UI_VFPV_KeyBench" and not VFPVDebug.allowed() then table.remove(keys, i) end
    end
    for i, k in ipairs(keys) do
        local label = getText(k[1])
        local w = measure(label) + 20
        if self:over(x, y, w, BAR) then
            self:drawRect(x, y, w, BAR, 1, BG[1], BG[2], BG[3])
            self:say(label, x + 10, y + 1, true)
        else
            self:drawText(label, x + 10, y + 1, BG[1], BG[2], BG[3], 1, font())
        end
        self:target("key" .. i, x, y, w, BAR, k[2])
        x = x + w
    end
end

--- The sections this player gets: the bench only where VFPVDebug.allowed() says so.
local function shown()
    if VFPVDebug.allowed() then return SECTIONS end
    local out = {}
    for _, s in ipairs(SECTIONS) do if s.page ~= PAGE_DEBUG then out[#out + 1] = s end end
    return out
end

function VFPVSetup:nav(diag)
    self:frame(NAV_X, TOP, NAV_W, BOT - TOP, getText("UI_VFPV_NavTitle"))
    local open
    for _, s in ipairs(SECTIONS) do if s.sub and s.page == self.page then open = s.sub end end
    local y = TOP + 14
    for _, s in ipairs(shown()) do
        if not s.sub or s.sub == open then
            local label = getText(s.key)
            local indent = s.sub and 16 or 0
            local w, h = NAV_W - 12 - indent, s.sub and LINE + 3 or LINE + 7
            local x = NAV_X + 6 + indent
            local tx = x + (s.icon and 30 or 8)
            -- The page you are on is solid inverse video; the one under the pointer is only half
            -- lit. Drawing both the same way made it look as though two sections were open at
            -- once. A heading whose group is open is only bright: its page is lit below it.
            -- No line under the name saying what is inside: DVD did not like them (05.12.2026).
            if self.page == s.page and not s.head and (not s.tab or s.tab == (self.debugTab or 1)) then
                self:drawRect(x, y, w, h, 1, INK[1], INK[2], INK[3])
                self:icon(s.icon, x + 4, y + 3, 20, BG)
                self:drawText(label, tx, y + (s.sub and 1 or 3), BG[1], BG[2], BG[3], 1, font())
            else
                local lit = self:over(x, y, w, h) or (s.head and s.head == open)
                if self:over(x, y, w, h) then self:drawRect(x, y, w, h, 0.35, INK[1], INK[2], INK[3]) end
                self:icon(s.icon, x + 4, y + 3, 20, lit and HI or INK)
                self:say(label, tx, y + (s.sub and 1 or 3), lit)
            end
            if s.tab then
                self:target("dbg" .. s.tab, x, y, w, h, VFPVSetup.onDebugTab, s.tab)
            else
                self:target(s.head and ("head" .. s.head) or ("page" .. s.page), x, y, w, h, VFPVSetup.onSection, s.page)
            end
            y = y + h + 2
        end
    end

    -- Said once, where it cannot be missed, rather than left to be guessed from empty pages.
    if not self.ready then
        self:say("!", NAV_X + 8, BOT - 96, true)
        self:say(getText("UI_VFPV_NoAddon"), NAV_X + 8, BOT - 76, true, 0.9)
    end

    -- The transmitter itself, under its own pages and only with them open: everywhere else it
    -- was one more thing to read (DVD 16.12.2026).
    if open ~= "radio" then return end
    y = y + 14
    self:rule(NAV_X + 6, NAV_W - 12, y, getText("UI_VFPV_GroupRadio"))
    y = y + LINE + 4
    local pick = tostring(VFPVDroneJ.pickedDevice() or "")
    local dev = diag and diag["dev"] or ""
    local found = not (dev == "" or dev == "none")
    if pick == "keyboard" then dev = getText("UI_VFPV_PickKeyboard")
    elseif not found then dev = getText(pick == "" and "UI_VFPV_NoRadio" or "UI_VFPV_PickGone") end
    self:say(fit(dev, NAV_W - 16), NAV_X + 8, y, found or pick == "keyboard")
    y = y + LINE
    self:say(getText("UI_VFPV_Axes", math.floor(num(diag or {}, "axes", 0))), NAV_X + 8, y, false, 0.9)
    y = y + LINE
    self:say(getText("UI_VFPV_Buttons", math.floor(num(diag or {}, "btns", 0))), NAV_X + 8, y, false, 0.9)
    -- What to fly on, pressed round: any, each one plugged in, the keyboard.
    y = y + LINE + 4
    local label = pick == "" and getText("UI_VFPV_PickAuto")
            or pick == "keyboard" and getText("UI_VFPV_PickKeyboard") or pick
    self:action("device", NAV_X + 6, y, fit(label, NAV_W - 40), VFPVSetup.onDevice)
end

-- ---------------------------------------------------------------- the pages

--- Which of a role's source the pilot is looking at, in words.
function VFPVSetup:sourceText(role, diag, hot)
    if hot then return getText("UI_VFPV_Waiting") end
    if role.axis then
        local ch = diag[role.axis .. ".ch"]
        if not ch or ch == "none" then return getText("UI_VFPV_None") end
        return getText("UI_VFPV_Axis", tonumber(ch) or 0)
    end
    local src = diag["src." .. role.src] or "none"
    local unseen = string.find(src, "/unseen", 1, true) ~= nil
    if unseen then src = string.sub(src, 1, string.find(src, "/unseen", 1, true) - 1) end
    local what
    if src == "none" or src == "" then
        what = getText("UI_VFPV_None")
    elseif string.sub(src, 1, 3) == "btn" then
        what = getText("UI_VFPV_Button", tonumber(string.sub(src, 4)) or 0)
    else
        what = getText("UI_VFPV_Axis", tonumber(string.sub(src, 3)) or 0)
    end
    if unseen then return getText("UI_VFPV_Unseen", what) end
    return what
end

--- Tabs along the top of a page, drawn like the sections: inverse for the open one. Labels are
--- words already; each is the target prefix .. its number, pressed into fn with that number.
function VFPVSetup:tabs(x, y, labels, at, prefix, fn)
    for i, label in ipairs(labels) do
        local w, h = measure(label) + 20, LINE + 2
        if i == at then
            self:inverse(x, y, w, h, label)
        else
            local lit = self:over(x, y, w, h)
            self:drawRectBorder(x, y, w, h, DIM, INK[1], INK[2], INK[3])
            if lit then self:drawRect(x, y, w, h, 0.35, INK[1], INK[2], INK[3]) end
            self:say(label, x + 10, y + 1, lit)
        end
        self:target(prefix .. i, x, y, w, h, fn, i)
        x = x + w + 6
    end
    self:drawRect(CX, y + LINE + 2, CW, 1, DIM, INK[1], INK[2], INK[3])
end

--- How wide the thing at the right end of a role's second line is, so the note beside it can
--- move down a line instead of running under it (Mode's "1 2 3" sat on its own note).
function VFPVSetup:widgetWidth(role, diag)
    if role.src == "mode" then
        local w = 0
        for _, l in ipairs({ "1", "2", "3" }) do w = w + measure(l) + 20 end
        return w
    elseif role.src == "arm" then
        return measure(getText(diag["armOn"] == "1" and "UI_VFPV_StateArmed" or "UI_VFPV_StateDisarmed"))
    elseif role.src == "toggle" then
        return measure(getText(diag["flying"] == "1" and "UI_VFPV_StateFlying" or "UI_VFPV_StateLanded"))
    end
    return 0
end

function VFPVSetup:controlPage(diag)
    local waitingFor = tonumber(VFPVDroneJ.binding()) or -1
    local y = TOP + 16

    local labels = {}
    for i, key in ipairs(TABS) do labels[i] = getText(key) end
    self:tabs(CX, y, labels, self.tab, "tab", VFPVSetup.onTab)
    y = y + LINE + 14
    self:say(getText("UI_VFPV_BindHow"), CX, y, false, 0.9)
    y = y + LINE + 6

    local shown = {}
    for _, role in ipairs(ROLES) do
        if role.tab == self.tab then shown[#shown + 1] = role end
    end
    for i, role in ipairs(shown) do
        if role.sec then
            if i > 1 then y = y + 6 end
            self:rule(CX, CW, y, getText(role.sec))
            y = y + LINE + 4
        end

        local hot = waitingFor == role.id
        local note = role.axis and "" or getText(role.note)
        local ww = role.axis and 0 or self:widgetWidth(role, diag)
        local down = ww > 0 and measure(note) + ww + 30 > CW
        local rowH = LINE * (down and 3 or 2) + 4
        -- The row is the button. Pressing it asks the engine to watch for the next thing that
        -- moves, which is the gesture every key binding in every game already taught the pilot.
        if hot or self:over(CX - 6, y - 2, CW + 12, rowH) then
            self:drawRect(CX - 6, y - 2, CW + 12, rowH, hot and 0.35 or 0.16, INK[1], INK[2], INK[3])
        end
        self:target("bind" .. role.id, CX - 6, y - 2, CW + 12, rowH, VFPVSetup.onBind, role.id)

        self:field(CX, CW, y, getText(role.key), self:sourceText(role, diag, hot), hot)
        local line2 = y + LINE

        if role.axis then
            local out = num(diag, role.axis .. ".out", 0)
            local fill = role.axis == "thr" and out or (out + 1) / 2
            self:meter(CX + 10, line2 + 2, 140, LINE - 5, fill, hot)
            self:say(string.format("%+0.2f", out), CX + 158, line2, hot)
            self:say(string.format("%+0.2f %+0.2f %+0.2f",
                    num(diag, role.axis .. ".min", 0), num(diag, role.axis .. ".mid", 0),
                    num(diag, role.axis .. ".max", 0)), CX + 218, line2, false, 0.8)
            -- The reverse switch is its own target, inside the row. It goes to the front of the
            -- list because the search takes the first rectangle that contains the point, and
            -- this one sits on top of the row that was registered a moment ago.
            local inv = diag[role.axis .. ".inv"] or "00"
            local on = inv == "10" or inv == "01"
            local word = getText("UI_VFPV_Reverse")
            local bw = measure(word) + 6 + 26
            local bx = CX + CW - bw
            self:say(word, bx, line2, on, on and 1 or 0.8)
            self:switch(bx + bw - 26, line2 + 4, on)
            table.insert(self.hits, 1, { id = "flip" .. role.id, x = bx - 4, y = line2 - 2,
                    w = bw + 8, h = LINE, fn = VFPVSetup.onFlip, arg = role.id })
        else
            self:say(note, CX + 10, line2, false, 0.85)
            -- Beside the note when both fit, under it when they do not.
            local wy = down and line2 + LINE or line2
            if role.src == "mode" then
                self:positions(CX + CW - ww, wy, { "1", "2", "3" },
                        tonumber(diag["modePos"] or "") or -1)
            elseif role.src == "arm" then
                local on = diag["armOn"] == "1"
                self:sayRight(getText(on and "UI_VFPV_StateArmed" or "UI_VFPV_StateDisarmed"),
                        CX + CW, wy, on)
            elseif role.src == "toggle" then
                self:sayRight(getText(diag["flying"] == "1" and "UI_VFPV_StateFlying"
                        or "UI_VFPV_StateLanded"), CX + CW, wy)
            end
        end
        y = y + rowH + 3
    end

    -- Calibration, and what it is saying right now: at the foot of every tab, in the same place.
    y = BOT - LINE * 3 - 26
    self:rule(CX, CW, y, getText("UI_VFPV_SecCal"))
    y = y + LINE + 4
    local w = self:action("centre", CX, y, getText("UI_VFPV_ActCentre"), VFPVSetup.onCentre, nil, true)
    w = w + self:action("ends", CX + w + 10, y, getText("UI_VFPV_ActEnds"), VFPVSetup.onEnds, nil, true) + 10
    self:action("save", CX + w + 10, y, getText("UI_VFPV_Save"), VFPVSetup.onSave, nil, true)
    y = y + LINE + 8

    local hint = self.note
    local parts = (splitOn(VFPVDroneJ.channels(), ","))
    local stage, left = tonumber(parts[3]) or 0, tonumber(parts[4]) or 0
    if stage == 1 then hint = getText("UI_VFPV_StageCentre", left)
    elseif stage == 2 then hint = getText("UI_VFPV_StageEnds", left) end
    self:say(hint, CX, y, true)

    self:sticks(diag, parts)
end

--- What the wizard can hand out, by what matters, and what does it when the radio has nothing left.
local WIZARD = {
    { id = 7, key = "UI_VFPV_Arm",     without = "UI_VFPV_WizardArm" },
    { id = 9, key = "UI_VFPV_Payload", without = "UI_VFPV_WizardKey" },
    { id = 4, key = "UI_VFPV_Mode",    without = "UI_VFPV_WizardKey" },
    { id = 5, key = "UI_VFPV_Goggles", without = "UI_VFPV_WizardKey" },
    { id = 8, key = "UI_VFPV_Drop",    without = "UI_VFPV_WizardDrop" },
}

--- Everything on the radio flicked once, and what each of them is for proposed. For any radio: it
--- goes by what arrives and by nothing else.
function VFPVSetup:wizardPage()
    local y = TOP + 16
    local function line(key, bright)
        self:say(getText(key), CX, y, bright, 0.9)
        y = y + LINE
    end
    local rows = splitOn(VFPVDroneJ.survey(), ";")
    if rows[1] ~= "on" then
        line("UI_VFPV_Wizard1")
        line("UI_VFPV_Wizard2")
        line("UI_VFPV_Wizard3")
        y = y + 8
        self:action("survey", CX, y, getText("UI_VFPV_WizardStart"), VFPVSetup.onSurvey, nil, true)
        return
    end
    line("UI_VFPV_Wizard4", true)
    line("UI_VFPV_Wizard5", true)
    y = y + 8
    self:rule(CX, CW, y, getText("UI_VFPV_WizardFound"))
    y = y + LINE + 4
    local has, count = {}, 0
    for i = 2, #rows do
        local f = splitOn(rows[i], ",")
        if f[5] then
            count = count + 1
            local name = getText(f[1] == "b" and "UI_VFPV_Button" or "UI_VFPV_Axis", tonumber(f[2]) or 0)
                    .. ", " .. getText("UI_VFPV_WizardKind" .. f[3])
            local role = "-"
            for _, w in ipairs(WIZARD) do
                if w.id == tonumber(f[5]) then role = getText(w.key) has[w.id] = true end
            end
            self:field(CX, CW, y, name, role, f[4] == "1")
            y = y + LINE
        end
    end
    if count == 0 then line("UI_VFPV_WizardNothing") end
    y = y + 8
    self:rule(CX, CW, y, getText("UI_VFPV_WizardRest"))
    y = y + LINE + 4
    for _, w in ipairs(WIZARD) do
        if not has[w.id] then
            local key = w.without
            -- With no Payload on the radio either there is no switch for it to share.
            if w.id == 8 and not has[9] then key = "UI_VFPV_WizardKey" end
            self:field(CX, CW, y, getText(w.key), getText(key))
            y = y + LINE
        end
    end
    y = y + 8
    line("UI_VFPV_Wizard6")
    line("UI_VFPV_Wizard7")
    y = y + 8
    local x = CX
    if count > 0 then
        x = x + self:action("surveyApply", x, y, getText("UI_VFPV_WizardApply"), VFPVSetup.onSurveyApply, nil, true) + 8
    end
    x = x + self:action("survey", x, y, getText("UI_VFPV_WizardAgain"), VFPVSetup.onSurvey) + 8
    self:action("surveyEnd", x, y, getText("UI_VFPV_WizardCancel"), VFPVSetup.onSurveyEnd)
end

--- The right panel: the transmitter itself, as it arrives, before anything of ours touches it.
function VFPVSetup:sticks(diag, parts)
    local size = math.min(RW, 150)
    local y = TOP + 16

    -- Left stick is throttle and yaw, right is pitch and roll: mode 2, which is what a
    -- RadioMaster leaves the factory as.
    self:stickBox(RX, y, size, getText("UI_VFPV_StickLeft"),
            num(diag, "yaw.out", 0), num(diag, "thr.out", 0) * 2 - 1)
    y = y + size + 14
    self:stickBox(RX, y, size, getText("UI_VFPV_StickRight"),
            num(diag, "roll.out", 0), num(diag, "pitch.out", 0))
    y = y + size + 14

    local count = tonumber(parts[2]) or 0
    -- Every channel as it arrives. On a radio that sends its switches as channels this is the
    -- only place to see which one a switch is.
    for i = 0, count - 1 do
        local cx, cy = RX + (i % 2) * 94, y + math.floor(i / 2) * LINE
        self:say("CH" .. (i + 1), cx, cy, false, 0.9)
        self:meter(cx + 40, cy + 4, 46, LINE - 8, ((tonumber(parts[5 + i]) or 0) + 1) / 2)
    end
    y = y + math.ceil(count / 2) * LINE + 8
    self:say(getText("UI_VFPV_RawButtons"), RX, y, false, 0.8)
    y = y + LINE
    local bits = parts[5 + count]
    if bits and bits ~= "" then
        for i = 1, #bits do
            local col = (i - 1) % 6
            local row = math.floor((i - 1) / 6)
            local on = string.sub(bits, i, i) == "1"
            self:say(on and "X" or ".", RX + col * 30, y + row * LINE, on)
            self:say(tostring(i), RX + col * 30 + 11, y + row * LINE, false, 0.6)
        end
    else
        self:say(getText("UI_VFPV_NoButtonsYet"), RX, y, true, 0.9)
    end
end

--- The rates curve: stick across, degrees a second up, one line per axis.
---
--- The points come from Java, from the same function the drone flies on - see Main.rateCurve.
--- Drawing is all that happens here.
function VFPVSetup:curve(x, y, w, h, diag)
    self:frame(x, y, w, h, getText("UI_VFPV_NameCurve"))

    local pts = (splitOn(VFPVDroneJ.rateCurve and VFPVDroneJ.rateCurve() or "", ";"))
    local top = 0
    local rows = {}
    for _, p in ipairs(pts) do
        if p ~= "" then
            local f = splitOn(p, ",")
            local st = tonumber(f[1])
            if st then
                local r, pi, yw = tonumber(f[2]) or 0, tonumber(f[3]) or 0, tonumber(f[4]) or 0
                rows[#rows + 1] = { st, r, pi, yw }
                top = math.max(top, math.abs(r), math.abs(pi), math.abs(yw))
            end
        end
    end
    if top < 1 then
        self:say(getText("UI_VFPV_RatesIdle"), x + 12, y + h / 2, false, 0.8)
        return
    end

    local x0, y0 = x + 10, y + 10
    -- drawLine2 alone takes screen coordinates: every other draw call adds the window's corner.
    local ax, ay = self:getAbsoluteX(), self:getAbsoluteY()
    local pw, ph = w - 20, h - 20
    local function px(st) return x0 + (st + 1) / 2 * pw end
    local function py(dps) return y0 + ph / 2 - dps / top * (ph / 2) end

    -- The axes of the plot: centre stick and zero rate.
    self:drawRect(x0, y0 + ph / 2, pw, 1, DIM, INK[1], INK[2], INK[3])
    self:drawRect(x0 + pw / 2, y0, 1, ph, DIM, INK[1], INK[2], INK[3])
    self:sayRight(string.format("%+.0f", top), x + w - 12, y + 6, false, 0.75)
    self:sayRight(string.format("%+.0f", -top), x + w - 12, y + h - LINE - 6, false, 0.75)

    -- Three lines. Roll and pitch usually lie on top of each other, which is itself worth
    -- seeing: when they part, somebody set them apart on purpose.
    local lines = { { 2, false }, { 3, false }, { 4, true } }
    for _, which in ipairs(lines) do
        local col, bright = which[1], which[2]
        local c = bright and HI or INK
        for i = 2, #rows do
            local a1, b1 = rows[i - 1], rows[i]
            if self.drawLine2 then
                self:drawLine2(ax + px(a1[1]), ay + py(a1[col]), ax + px(b1[1]), ay + py(b1[col]),
                        bright and 1 or 0.85, c[1], c[2], c[3])
            else
                self:drawRect(px(a1[1]), py(b1[col]), math.max(1, px(b1[1]) - px(a1[1])), 2,
                        bright and 1 or 0.85, c[1], c[2], c[3])
            end
        end
    end

    -- Where the sticks are this instant, on the curve they are riding.
    local live = { { "roll.out", 2 }, { "pitch.out", 3 }, { "yaw.out", 4 } }
    for _, l in ipairs(live) do
        local st = num(diag, l[1], 0)
        local i = math.max(2, math.min(#rows, math.floor((st + 1) / 2 * (#rows - 1)) + 1))
        self:drawRect(px(st) - 3, py(rows[i][l[2]]) - 3, 6, 6, 1, HI[1], HI[2], HI[3])
    end
end

--- The four kinds of curve, as Betaflight names them, and what each one's three numbers are
--- called there - English, by the glossary rule: a pilot reads them off the configurator.
local RATE_KINDS = {
    { label = "Betaflight", cols = { "RC Rate", "Super Rate", "RC Expo" } },
    { label = "Actual",     cols = { "Center", "Max Rate", "Expo" } },
    { label = "KISS",       cols = { "RC Rate", "Rate", "RC Curve" } },
    { label = "Quick",      cols = { "RC Rate", "Max Rate", "Expo" } },
}
local RATE_KIND_OF = { betaflight = 1, actual = 2, kiss = 3, quick = 4 }

--- Java's rates() as a table: which profile, which kind, the names, and per axis the three
--- numbers and the deg/s at full stick.
function VFPVSetup.readRates(line)
    local parts, n = splitOn(line or "", ";")
    if n < 6 then return nil end
    local out = { active = (tonumber(parts[1]) or 0) + 1, kind = RATE_KIND_OF[parts[2]] or 2,
                  names = (splitOn(parts[3], "|")), axes = {}, dirty = parts[7] == "1" }
    for a = 1, 3 do
        local f = splitOn(parts[3 + a], ",")
        out.axes[a] = { tonumber(f[1]) or 0, tonumber(f[2]) or 0, tonumber(f[3]) or 0, tonumber(f[4]) or 0 }
    end
    local t = splitOn(parts[8] or "", ",")
    out.thr = { tonumber(t[1]) or 0.5, tonumber(t[2]) or 0, tonumber(t[3]) or 100 }
    return out
end

--- Ask yes or no with the game's own box, the one it asks everything else with.
function VFPVSetup:confirm(text, yes)
    if not ISModalDialog then return end
    local after = yes
    local box = ISModalDialog:new(self:getAbsoluteX() + 160, self:getAbsoluteY() + 140, 320, 120, text, true,
            nil, function(_, button) if button.internal == "YES" then after() end end)
    box:initialise()
    box:addToUIManager()
    if box.setAlwaysOnTop then box:setAlwaysOnTop(true) end
end

--- What is typed in the name field. The field is the game's own text box; where there is none
--- (the tests) the name is kept as a plain string.
function VFPVSetup:typedName()
    if self.rateEntry then return self.rateEntry:getText() end
    return self.rateName or ""
end

function VFPVSetup:setTypedName(name)
    self.rateName = name
    if self.rateEntry then self.rateEntry:setText(name) end
end

--- The one text box numbers are typed into, made once and moved to whichever number is open.
function VFPVSetup:numberBox()
    if self.numEntry or not ISTextEntryBox then return end
    local e = ISTextEntryBox:new("", 0, 0, 60, LINE)
    e.font = font()
    e:initialise()
    e:instantiate()
    e.backgroundColor = { r = BG[1], g = BG[2], b = BG[3], a = 1 }
    e.borderColor = { r = INK[1], g = INK[2], b = INK[3], a = 0.9 }
    if e.setTextRGBA then e:setTextRGBA(HI[1], HI[2], HI[3], 1) end
    if e.setMaxTextLength then e:setMaxTextLength(8) end
    local owner = self
    e.onCommandEntered = function(box) owner:commitNumber(box:getText()) end
    e:setVisible(false)
    self:addChild(e)
    self.numEntry = e
end

function VFPVSetup:rateSay(key, arg)
    self.rateNote, self.rateNoteAt = getText(key, arg), getTimestampMs()
end

function VFPVSetup:onRateSave()
    local name = self:typedName()
    if not string.find(name, "%S") then self:rateSay("UI_VFPV_RatesNoName") return end
    local function save()
        if VFPVDroneJ.rateSave(name) == true then self:rateSay("UI_VFPV_RatesSaved", name)
        else self:rateSay("UI_VFPV_RatesFull") end
    end
    -- Saving over a profile that is there asks first (DVD 05.12.2026: "Ask first").
    if VFPVDroneJ.rateExists(name) == true then
        self:confirm(getText("UI_VFPV_RatesReplace", name), save)
    else
        save()
    end
end

--- The load cell opens and closes its list; picking a row loads that profile.
function VFPVSetup:onRateList() self.rateOpen = not self.rateOpen end
function VFPVSetup:onRateClose() self.rateOpen = false end
function VFPVSetup:onRatePick(i)
    self.rateOpen = false
    VFPVDroneJ.rateSelect(i - 1)
    local r = VFPVSetup.readRates(VFPVDroneJ.rates())
    if r then self:setTypedName(r.names[r.active] or "") end
end
function VFPVSetup:onRateKind(k) VFPVDroneJ.rateType(k - 1) end
function VFPVSetup:onRateStep(arg) self.numEdit = nil VFPVDroneJ.rateStep(arg[1], arg[2], arg[3]) end

--- A number pressed: it opens for typing where it stands (DVD 08.12.2026: "you select the number and
--- type"). Enter keeps it, a press anywhere else lets it go unchanged.
function VFPVSetup:onNumberEdit(arg)
    self.numEdit = { id = arg[4], axis = arg[1], col = arg[2] }
    self.numTyped = arg[3]
    if self.numEntry then
        self.numEntry:setText(arg[3])
        self.numEntry:setVisible(true)
        pcall(function() self.numEntry:focus() end)
    end
end

--- What was typed, as Java's rates take it: a comma is a decimal point too, a per cent sign and
--- spaces go, and anything that is still not a number changes nothing.
function VFPVSetup:commitNumber(text)
    local e = self.numEdit
    self.numEdit = nil
    if self.numEntry then self.numEntry:setVisible(false) end
    if not e then return end
    local v = tonumber((tostring(text or ""):gsub(",", "."):gsub("[%%%s]", "")))
    if v then VFPVDroneJ.rateSet(e.axis, e.col, v) end
end
function VFPVSetup:onRateDelete()
    if VFPVDroneJ.rateRemove() ~= true then self:rateSay("UI_VFPV_RatesLast") return end
    local r = VFPVSetup.readRates(VFPVDroneJ.rates())
    if r then self:setTypedName(r.names[r.active] or "") end
end

--- Rates, set here (DVD 05.12.2026: kinds like Actual and Betaflight, and profiles to keep, name
--- and pick). The numbers fly as they are pressed; a name typed and Save keep them, and the load
--- cell opens a list of what is kept, the way a dropdown does anywhere in the game.
function VFPVSetup:ratesPage(diag)
    local y = TOP + 16
    local r = VFPVSetup.readRates(VFPVDroneJ.rates and VFPVDroneJ.rates() or "")
    if not r then
        self:say(getText("UI_VFPV_RatesIdle"), CX, y, false, 0.85)
        return
    end
    local current = r.names[r.active] or ""
    local LABEL_W = math.max(measure(getText("UI_VFPV_RatesName")), measure(getText("UI_VFPV_RatesLoad"))) + 12
    local FIELD_W = 220

    -- The name: the game's own text field, so typing works as it does everywhere else.
    self:say(getText("UI_VFPV_RatesName"), CX, y, false, 0.85)
    if not self.rateEntry and not self.rateName then
        self.rateName = current
        if ISTextEntryBox then
            local e = ISTextEntryBox:new(current, CX + LABEL_W, y - 1, FIELD_W, LINE + 2)
            e.font = font()
            e:initialise()
            e:instantiate()
            e.backgroundColor = { r = BG[1], g = BG[2], b = BG[3], a = 1 }
            -- Not a = 1: the game draws a fully opaque border grey whatever colour it is given.
            e.borderColor = { r = INK[1], g = INK[2], b = INK[3], a = 0.9 }
            if e.setTextRGBA then e:setTextRGBA(HI[1], HI[2], HI[3], 1) end
            if e.setMaxTextLength then e:setMaxTextLength(24) end
            self:addChild(e)
            self.rateEntry = e
        end
    end
    if self.rateEntry then
        self.rateEntry:setVisible(true)
        self.rateEntry:setX(CX + LABEL_W)
        self.rateEntry:setY(y - 1)
    else
        self:drawRectBorder(CX + LABEL_W, y - 1, FIELD_W, LINE + 2, 1, INK[1], INK[2], INK[3])
        self:say(self.rateName, CX + LABEL_W + 6, y, true)
    end
    self:action("rsave", CX + LABEL_W + FIELD_W + 10, y - 1, getText("UI_VFPV_RatesSave"), VFPVSetup.onRateSave, nil, true)
    y = y + LINE + 10

    -- Load: a cell with the profile in it and an arrow; pressed, the list drops under it.
    self:say(getText("UI_VFPV_RatesLoad"), CX, y, false, 0.85)
    local cellX, cellY, cellH = CX + LABEL_W, y - 1, LINE + 2
    local lit = self:over(cellX, cellY, FIELD_W, cellH) or self.rateOpen
    self:drawRectBorder(cellX, cellY, FIELD_W, cellH, lit and 1 or DIM, INK[1], INK[2], INK[3])
    self:say(fit(current .. (r.dirty and " *" or ""), FIELD_W - 30), cellX + 6, y, true)
    self:say(self.rateOpen and "^" or "v", cellX + FIELD_W - 16, y, lit)
    self:target("rload", cellX, cellY, FIELD_W, cellH, VFPVSetup.onRateList)
    self:action("rdel", cellX + FIELD_W + 10, y - 1, getText("UI_VFPV_RatesDelete"), VFPVSetup.onRateDelete)
    local listY = cellY + cellH
    y = y + LINE + 12

    -- The kind of curve.
    local labels = {}
    for i, k in ipairs(RATE_KINDS) do labels[i] = k.label end
    self:tabs(CX, y, labels, r.kind, "rkind", VFPVSetup.onRateKind)
    y = y + LINE + 12

    -- The numbers: an axis a row, each number between its minus and plus, and what full stick
    -- comes to at the end of the row - the figure a pilot actually remembers.
    local NAME_W, CELL_W = 70, 112
    local cols = RATE_KINDS[r.kind].cols
    for c = 1, 3 do
        self:say(cols[c], CX + NAME_W + (c - 1) * CELL_W + 22, y, false, 0.75)
    end
    self:sayRight(getText("UI_VFPV_RatesMax"), CX + CW, y, false, 0.75)
    y = y + LINE + 2
    local AXES = { "UI_VFPV_Roll", "UI_VFPV_Pitch", "UI_VFPV_Yaw" }
    for a = 1, 3 do
        self:say(getText(AXES[a]), CX, y)
        for c = 1, 3 do
            local cx = CX + NAME_W + (c - 1) * CELL_W
            local v = r.axes[a][c]
            local text = (r.kind == 2 or r.kind == 4) and c < 3 and string.format("%d", v) or string.format("%.2f", v)
            self:stepper("r" .. a .. c, cx, y, CELL_W - 10, text, { a - 1, c - 1 })
        end
        self:sayRight(string.format("%d", r.axes[a][4]), CX + CW, y, true)
        y = y + LINE + 6
    end
    -- The throttle curve under them, in Betaflight's own words (DVD 08.12.2026).
    local THR_COLS = { "Thr Mid", "Thr Expo", "Thr Limit" }
    for c = 1, 3 do
        self:say(THR_COLS[c], CX + NAME_W + (c - 1) * CELL_W + 22, y, false, 0.75)
    end
    y = y + LINE + 2
    self:say(getText("UI_VFPV_Throttle"), CX, y)
    for c = 1, 3 do
        local text = c == 3 and string.format("%d%%", r.thr[3]) or string.format("%.2f", r.thr[c])
        self:stepper("t" .. c, CX + NAME_W + (c - 1) * CELL_W, y, CELL_W - 10, text, { 3, c - 1 })
    end
    y = y + LINE + 6
    y = y + 4
    -- What just happened, for three seconds; otherwise whether the numbers are kept yet.
    local note = self.rateNote and getTimestampMs() - (self.rateNoteAt or 0) < 3000 and self.rateNote
    self:say(note or getText(r.dirty and "UI_VFPV_RatesUnsaved" or "UI_VFPV_RatesWhere"), CX, y,
            (note or r.dirty) and true or false, 0.85)
    y = y + LINE + 8

    self:curve(CX, y, CW, math.min(220, BOT - y - 16), diag)

    -- The open list goes last, over everything under it, and its rows go first among the
    -- targets so they take the press; a press anywhere else only closes it, as a dropdown does.
    if self.rateOpen then
        local rowH = LINE + 4
        local h = rowH * #r.names
        self:drawRect(cellX, listY, FIELD_W, h, 1, BG[1], BG[2], BG[3])
        self:drawRectBorder(cellX, listY, FIELD_W, h, 1, INK[1], INK[2], INK[3])
        local rows = {}
        for i, name in ipairs(r.names) do
            local ry = listY + (i - 1) * rowH
            if self:over(cellX, ry, FIELD_W, rowH) then
                self:inverse(cellX + 1, ry, FIELD_W - 2, rowH, fit(name, FIELD_W - 20))
            else
                self:say(fit(name, FIELD_W - 20), cellX + 8, ry + 1, i == r.active)
            end
            rows[i] = { id = "rpick" .. i, x = cellX, y = ry, w = FIELD_W, h = rowH, fn = VFPVSetup.onRatePick, arg = i }
        end
        rows[#rows + 1] = { id = "rclose", x = 0, y = 0, w = self.width, h = self.height, fn = VFPVSetup.onRateClose }
        for i, t in ipairs(rows) do table.insert(self.hits, i, t) end
    end
end

--- A number with a minus before it and a plus after it, each its own target.
function VFPVSetup:stepper(id, x, y, w, text, arg)
    local bw = LINE
    local function button(bid, bx, label, dir)
        local lit = self:over(bx, y, bw, bw)
        self:drawRectBorder(bx, y, bw, bw, lit and 1 or DIM, INK[1], INK[2], INK[3])
        if lit then self:drawRect(bx, y, bw, bw, 0.35, INK[1], INK[2], INK[3]) end
        self:say(label, bx + (bw - measure(label)) / 2, y, lit)
        self:target(bid, bx, y, bw, bw, VFPVSetup.onRateStep, { arg[1], arg[2], dir })
    end
    button(id .. "m", x, "-", -1)
    local editing = self.numEdit and self.numEdit.id == id
    if editing and self.numEntry then
        self.numEntry:setX(x + bw + 2)
        self.numEntry:setY(y)
        self.numEntry:setWidth(w - 2 * bw - 4)
    elseif editing then
        self:drawRectBorder(x + bw + 2, y, w - 2 * bw - 4, bw, 1, INK[1], INK[2], INK[3])
        self:say(self.numTyped or "", x + bw + 6, y, true)
    else
        self:say(text, x + (w - measure(text)) / 2, y, true)
    end
    -- The number itself is a target too: pressed, it opens for typing.
    self:target(id .. "n", x + bw, y, w - 2 * bw, bw, VFPVSetup.onNumberEdit,
            { arg[1], arg[2], (text:gsub("%%", "")), id })
    button(id .. "p", x + w - bw, "+", 1)
end

function VFPVSetup:checksPage()
    -- Once a second, as the contract asks: checks() walks the whole chain, and nothing on it
    -- changes faster than a pilot can read.
    local now = getTimestampMs()
    if now - self.checksAt > 1000 then
        self.checksAt = now
        self.checkLines = (splitOn(VFPVDroneJ.checks(), "\n"))
    end

    -- On its own line. Drawn beside the first check it landed on top of that check's value:
    -- two things written at the same place, which is the fault this screen keeps having and
    -- the reason every column here is measured.
    local y = TOP + 16
    self:action("again", CX, y, getText("UI_VFPV_ChecksAgain"), VFPVSetup.onCheckAgain)
    y = y + LINE + 10

    local any = false
    for _, line in ipairs(self.checkLines) do
        if line ~= "" then
            any = true
            local f = splitOn(line, "|")
            local code, how, where, why, fix = f[1] or "", f[2] or "", f[3] or "", f[4] or "", f[5] or ""
            -- No red: the marker says how bad it is and the intensity says it is worth reading,
            -- which is all a monochrome card ever had.
            local mark = how == "error" and "!!" or (how == "warn" and " !" or "  ")
            self:say(mark, CX, y, how ~= "")
            self:field(CX + 26, CW - 26, y, code, where, how ~= "")
            y = y + LINE
            self:say(why, CX + 26, y, false, 0.85)
            y = y + LINE
            if fix ~= "" then
                self:say("> " .. fix, CX + 26, y, false, 0.7)
                y = y + LINE
            end
            y = y + 6
            if y > BOT - 40 then return end
        end
    end
    if not any then
        self:say(getText("UI_VFPV_ChecksClean"), CX, y + LINE + 6, true)
    end
end

function VFPVSetup:statePage(diag)
    local y = TOP + 16
    local function row(key, value, bright)
        self:field(CX, CW, y, key, value, bright)
        y = y + LINE + 2
    end

    local flying = diag["flying"] == "1"
    row(getText("UI_VFPV_PageState"),
            getText(flying and "UI_VFPV_StateFlying" or "UI_VFPV_StateLanded"), flying)
    row(getText("UI_VFPV_Arm"),
            getText(diag["armed"] == "1" and "UI_VFPV_StateArmed" or "UI_VFPV_StateDisarmed"))
    row(getText("UI_VFPV_Mode"), diag["mode"] or "-")
    row(getText("UI_VFPV_NameInput"),
            getText(diag["input"] == "keyboard" and "UI_VFPV_Keyboard" or "UI_VFPV_Radio"))
    y = y + 6
    row(getText("UI_VFPV_NameLink"), string.format("%.0f%%", num(diag, "linkQ", 0) * 100))
    row(getText("UI_VFPV_NamePack"), string.format("%.0f%%", num(diag, "socPct", 0)))
    row(getText("UI_VFPV_NameTime"), string.format("%.0f", num(diag, "flightS", 0)))
    y = y + 6
    row(getText("UI_VFPV_NamePoll"), string.format("%.0f Hz  %.0f ms",
            num(diag, "pollHz", 0), num(diag, "sampleAgeMs", 0)))
    y = y + 10

    -- The airframe, straight from the settings. A thrust to weight of four where the physics
    -- was tuned at nine flies like a different aircraft, and there was nowhere to see it.
    -- Shown, not judged. The first version of this lit up whenever thrust to weight was far
    -- from nine, on the belief that nine was the tuned figure - and the figure actually flown
    -- and tuned for a month turned out to be four. A screen that scolds the pilot for his own
    -- settings on the strength of our wrong belief is worse than one that just prints them.
    local twr = num(diag, "twr", 0)
    self:rule(CX, CW, y, getText("UI_VFPV_NameFrame"))
    y = y + LINE + 4
    row(getText("UI_VFPV_NameTwr"), string.format("%.1f", twr), false)
    row(getText("UI_VFPV_NameMass"), string.format("%.0f %s", num(diag, "massKg", 0) * 1000,
            getText("UI_VFPV_Grams")))
    row(getText("UI_VFPV_NamePackSize"), string.format("%.0fS %.0f mAh",
            num(diag, "cells", 0), num(diag, "capacity", 0)))


    local block = diag["block"] or ""
    if block == "" then
        self:say(getText("UI_VFPV_StateOk"), CX, y)
    else
        self:say("!! " .. getText("UI_VFPV_StateBlock", block), CX, y, true)
    end
    local status = diag["status"] or ""
    if status ~= "" then self:say(status, CX, y + LINE + 4, false, 0.85) end
end

--- The bench in five parts, each its own entry under it in the menu on the left (DVD 05.12.2026:
--- "category tabs", and 18.12.2026: like CONTROLS, with pictures).
local FW_DEBUG = BOX_W - 24

-- What the give tab hands out, as pictures (DVD 18.12.2026: "with the drones, with icons, which one
-- to give, where to give it", and then "not all the items at once ... in parts, in order"). A drone is
-- picked on its card, and under the cards its build is laid out as it goes: what is looted, then
-- what is made of it, each part a click. The drones in VFPVDebug.GROUND's order.
local GIVE_DRONES = {
    { kit = "Bleatley", skill = 3, parts = { { "VFPVFrameBleatley", 1 }, { "VFPVMotor5", 4 }, { "VFPVCamera", 1 },
                                             { "VFPVAntenna", 1 }, { "VFPVPack5", 1 } } },
    { kit = "Tablas", skill = 1, parts = { { "VFPVFrameTablas", 1 }, { "VFPVMotorWhoop", 4 }, { "VFPVCameraWhoop", 1 },
                                           { "VFPVAntennaWhoop", 1 } } },
    { kit = "PillBody", skill = 1, parts = { { "VFPVFramePillBody", 1 }, { "VFPVMotorWhoop", 4 }, { "VFPVCameraWhoop", 1 },
                                             { "VFPVAntennaWhoop", 1 } } },
    { kit = "Delivery7", skill = 5, parts = { { "VFPVFrameDelivery7", 1 }, { "VFPVMotor5", 4 }, { "VFPVCamera", 1 },
                                              { "VFPVAntennaLong", 1 }, { "VFPVPack7", 1 } } },
}
local GIVE_GEAR = { "Base.VFPVGoggles", "Base.VFPVController", "Base.VFPVPack5", "Base.VFPVPack7",
                    "Base.CarBatteryCharger", "Base.VFPVAntennaLong", "Base.VFPVModuleGreen",
                    "Base.VFPVModuleYellow", "Base.VFPVModuleRed", "Base.VFPVModuleBlue",
                    "Base.VFPVMagazine", "Base.VFPVMagazineAdvanced", "Base.VFPVMagazineSecret" }

local itemTexes = {}
local function itemTex(t)
    if itemTexes[t] == nil then
        local it = instanceItem and instanceItem(t)
        itemTexes[t] = it and it.getTex and it:getTex() or false
    end
    return itemTexes[t] or nil
end
local function itemName(t)
    return getItemNameFromFullType and getItemNameFromFullType(t) or t
end

--- A kit as its parts in the order they first appear, each with how many: { { "Base.Wire", 1 }, ... }.
local function kitParts(kit)
    local out, at = {}, {}
    local list = {}
    for _, t in ipairs(VFPVCraft and VFPVCraft.KITS[kit] or {}) do list[#list + 1] = t end
    for _, t in ipairs(VFPVCraft and VFPVCraft.TOOLS or {}) do list[#list + 1] = t end
    for _, t in ipairs(list) do
        if at[t] then out[at[t]][2] = out[at[t]][2] + 1
        else out[#out + 1] = { t, 1 } at[t] = #out end
    end
    return out
end

function VFPVSetup:onGiveOne(arg) VFPVDebug.give(arg[1], false, arg[2]) end
function VFPVSetup:onPickDrone(i) self.giveFor = i end

--- One item as its own picture, in its own colours, clicked to take it (as many as `n`).
function VFPVSetup:itemButton(id, t, x, y, size, n)
    local over = self:over(x - 2, y - 2, size + 4, size + 4)
    self:drawRectBorder(x - 2, y - 2, size + 4, size + 4, over and 1 or DIM * 0.6, INK[1], INK[2], INK[3])
    local tex = itemTex(t)
    if tex then self:drawTextureScaled(tex, x, y, size, size, 1, 1, 1, 1) end
    if n and n > 1 then self:sayRight("x" .. n, x + size + 1, y + size - LINE + 4, true) end
    self:target(id, x - 2, y - 2, size + 4, size + 4, VFPVSetup.onGiveOne, { t, n or 1 })
    if over then self.hover = itemName(t) .. (n and n > 1 and (" x" .. n) or "") end
end

--- The give tab: a card for each drone, the picked one's build part by part, Electricity, the
--- gear and the charges.
function VFPVSetup:givePage(top)
    local W4 = math.floor((FW_DEBUG - 30) / 4)
    local pick = self.giveFor or 1
    local y = top
    self:rule(CX, FW_DEBUG, y, getText("UI_VFPV_GiveDrones"))
    y = y + LINE + 4
    local CH = 8 + 40 + 6 + 2 * LINE + 4 + 2 * (LINE + 4) + 4
    for i, d in ipairs(GIVE_DRONES) do
        local t = VFPVDebug.GROUND[i]
        local x = CX + (i - 1) * (W4 + 10)
        -- The buttons are targets before the card is, so a press on one is not also a pick.
        local by = y + 58 + 2 * LINE
        self:action("droneB" .. i, x + 8, by, fit(getText("UI_VFPV_GiveDroneBag"), W4 - 16 - measure("[  ]") - 4), VFPVSetup.onDrone, { i, false })
        self:action("droneF" .. i, x + 8, by + LINE + 4, fit(getText("UI_VFPV_GiveDroneFloor"), W4 - 16 - measure("[  ]") - 4), VFPVSetup.onDrone, { i, true })
        local picked = i == pick
        self:drawRectBorder(x, y, W4, CH, (picked or self:over(x, y, W4, CH)) and 1 or DIM, INK[1], INK[2], INK[3])
        if picked then self:drawRectBorder(x + 2, y + 2, W4 - 4, CH - 4, DIM, INK[1], INK[2], INK[3]) end
        self:target("pick" .. i, x, y, W4, CH, VFPVSetup.onPickDrone, i)
        local tex = itemTex(t)
        if tex then self:drawTextureScaled(tex, x + (W4 - 40) / 2, y + 8, 40, 40, 1, 1, 1, 1) end
        local name = fit(itemName(t), W4 - 12)
        self:say(name, x + (W4 - measure(name)) / 2, y + 52, picked)
        local need = getText("UI_VFPV_GiveNeeds", d.skill)
        self:say(need, x + (W4 - measure(need)) / 2, y + 52 + LINE, false, 0.75)
    end
    y = y + CH + 12

    -- ---- the picked drone's build: what is looted, then what is made of it
    local d = GIVE_DRONES[pick]
    self:rule(CX, FW_DEBUG - 130, y, getText("UI_VFPV_GiveBuild", itemName(VFPVDebug.GROUND[pick])))
    self:action("kit", CX + FW_DEBUG - 120, y - 1, getText("UI_VFPV_GiveKit"), VFPVSetup.onKit, d.kit)
    y = y + LINE + 6
    local IX, STEP, S = CX + 70, 40, 32
    self:say(getText("UI_VFPV_GiveRaw"), CX, y + 7, false, 0.75)
    for i, p in ipairs(kitParts(d.kit)) do self:itemButton("raw" .. i, "Base." .. p[1], IX + (i - 1) * STEP, y, S, p[2]) end
    y = y + S + 10
    self:say(getText("UI_VFPV_GiveMade"), CX, y + 7, false, 0.75)
    for i, p in ipairs(d.parts) do self:itemButton("made" .. i, "Base." .. p[1], IX + (i - 1) * STEP, y, S, p[2]) end
    y = y + S + 14

    -- ---- Electricity, which every craft asks for
    local pl = getPlayer()
    local lvl = (Perks and pl and pl.getPerkLevel) and pl:getPerkLevel(Perks.Electricity) or 0
    self:rule(CX, FW_DEBUG, y, getText("UI_VFPV_GiveSkill"))
    y = y + LINE + 4
    local x = CX + self:action("skillDown", CX, y, "-", VFPVSetup.onSkill, -1) + 10
    local level = getText("UI_VFPV_GiveLevel", lvl)
    self:say(level, x, y + 1, true)
    x = x + measure(level) + 10
    x = x + self:action("skillUp", x, y, "+", VFPVSetup.onSkill, 1) + 20
    self:say(getText("UI_VFPV_GiveSkillHint"), x, y + 1, false, 0.75)
    y = y + LINE + 14

    self:rule(CX, FW_DEBUG - 130, y, getText("UI_VFPV_GiveGear"))
    self:action("give", CX + FW_DEBUG - 120, y - 1, getText("UI_VFPV_GiveAllShort"), VFPVSetup.onGive)
    y = y + LINE + 6
    for i, t in ipairs(GIVE_GEAR) do self:itemButton("gear" .. i, t, CX + 2 + (i - 1) * STEP, y, S) end
    y = y + S + 14

    self:rule(CX, FW_DEBUG, y, getText("UI_VFPV_GiveCargo"))
    y = y + LINE + 6
    local cargo = VFPVTape and VFPVTape.KINDS or {}
    for i, t in ipairs(cargo) do self:itemButton("cargo" .. i, t, CX + 2 + (i - 1) * STEP, y, S) end
    self:itemButton("tape", "Base.DuctTape", CX + 2 + #cargo * STEP + 14, y, S)
    return y + S + 6
end



function VFPVSetup:onDebugTab(i)
    if not VFPVDebug.allowed() then return end
    self.page, self.debugTab = PAGE_DEBUG, i
end

-- The four other parts of the bench as tiles (DVD 18.12.2026: "properly designed ... not a wall of
-- text"): a picture, what it does, a line on what for, and a switch where it is one. A head
-- starts a new row under its own rule.
local BUILD_ICON = { UI_VFPV_BuildStock = "Base.VFPVBleatley", UI_VFPV_BuildWhoop = "Base.VFPVTablas",
                     UI_VFPV_BuildHeavy = "Base.VFPVDelivery7" }
local function benchTiles(tab)
    if tab == 2 then
        local t = {
            { head = "UI_VFPV_BenchFlight" },
            { id = "pack", icon = "Base.VFPVPack5", t = "UI_VFPV_TPack", d = "UI_VFPV_TPackD", fn = VFPVSetup.onFreshPack },
            { id = "uncrash", icon = "Base.Screwdriver", t = "UI_VFPV_TUncrash", d = "UI_VFPV_TUncrashD", fn = VFPVSetup.onUncrash },
            { id = "endless", icon = "Base.CarBatteryCharger", t = "UI_VFPV_TEndless", d = "UI_VFPV_TEndlessD",
              fn = VFPVSetup.onEndless, on = VFPVDebug.endless },
            { id = "watch", icon = "Base.VFPVGoggles", t = "UI_VFPV_TWatch", d = "UI_VFPV_TWatchD",
              fn = VFPVSetup.onWatch, on = VFPVDebug.watching },
            { id = "hit", icon = "Base.VFPVModuleRed", t = "UI_VFPV_THit", d = "UI_VFPV_THitD",
              fn = VFPVSetup.onHitboxes, on = VFPVDebug.hitboxes },
            { id = "echo", icon = "Base.VFPVAntennaLong", t = "UI_VFPV_TEcho", d = "UI_VFPV_TEchoD",
              fn = VFPVSetup.onEcho, on = VFPVNet.echo },
            { head = "UI_VFPV_DebugBuilds" },
        }
        for i, b in ipairs(VFPVDebug.builds) do
            t[#t + 1] = { id = "build" .. i, icon = BUILD_ICON[b.key], t = b.key, d = "UI_VFPV_TBuildD",
                          fn = VFPVSetup.onBuild, arg = i }
        end
        return t
    elseif tab == 3 then
        return {
            { head = "UI_VFPV_BenchLoad" },
            { id = "bomber", icon = "Base.PipeBomb", t = "UI_VFPV_TBomber", d = "UI_VFPV_TBomberD", fn = VFPVSetup.onBomber },
            { id = "kind", icon = VFPVTape and VFPVTape.KINDS[VFPVDebug.kind], text = VFPVDroneJ.payloadName(VFPVDebug.kind),
              d = "UI_VFPV_TKindD", fn = VFPVSetup.onKind },
            { id = "dropper", icon = VFPVDebug.dropper and "Base.VFPVDelivery7" or "Base.VFPVBleatley",
              t = VFPVDebug.dropper and "UI_VFPV_DebugDropper" or "UI_VFPV_DebugKamikaze", d = "UI_VFPV_TDropperD",
              fn = VFPVSetup.onDropper, on = VFPVDebug.dropper },
            { id = "selftest", icon = "Base.VFPVMagazine", t = "UI_VFPV_TSelfTest", d = "UI_VFPV_TSelfTestD", fn = VFPVSetup.onSelfTest },
        }
    elseif tab == 4 then
        local t = {
            { head = "UI_VFPV_BenchZombies" },
            { id = "ghost", t = "UI_VFPV_TGhost", d = "UI_VFPV_TGhostD", fn = VFPVSetup.onGhost, on = VFPVDebug.ghost() },
            { head = "UI_VFPV_DebugWeather", note = "UI_VFPV_DebugServerNote" },
            { id = "wx1", t = "UI_VFPV_DebugWinter", d = "UI_VFPV_TWinterD", fn = VFPVSetup.onWeather, arg = "winter" },
            { id = "wx2", t = "UI_VFPV_DebugSummer", d = "UI_VFPV_TSummerD", fn = VFPVSetup.onWeather, arg = "summer" },
            { id = "wx3", t = "UI_VFPV_DebugSnow", d = "UI_VFPV_TSnowD", fn = VFPVSetup.onWeather, arg = "snow" },
            { id = "wx4", t = "UI_VFPV_DebugStorm", d = "UI_VFPV_TStormD", fn = VFPVSetup.onWeather, arg = "storm" },
            { head = "UI_VFPV_DebugMarks" },
        }
        for i = 1, 4 do t[#t + 1] = { mark = i } end
        return t
    end
    return {
        { head = "UI_VFPV_BenchModel" },
        { id = "park", icon = "Base.VFPVBleatley", t = "UI_VFPV_TPark", d = "UI_VFPV_TParkD", fn = VFPVSetup.onPark },
        { id = "unpark", t = "UI_VFPV_TUnpark", d = "UI_VFPV_TUnparkD", fn = VFPVSetup.onUnpark },
        { head = "UI_VFPV_DebugTools" },
        { id = "ground", icon = "Base.CarBatteryCharger", t = "UI_VFPV_TGround", d = "UI_VFPV_TGroundD", fn = VFPVSetup.onGround },
        { id = "reload", t = "UI_VFPV_TReload", d = "UI_VFPV_TReloadD", fn = VFPVSetup.onReload },
    }
end

--- One tile: the whole of it is the button, except a mark's, which holds two.
function VFPVSetup:tile(it, x, y, w, h)
    local over = self:over(x, y, w, h)
    if over then self:drawRect(x, y, w, h, 0.15, INK[1], INK[2], INK[3]) end
    self:drawRectBorder(x, y, w, h, (over or it.on) and 1 or DIM, INK[1], INK[2], INK[3])
    local tx = x + 10
    if it.mark then
        self:say(getText("UI_VFPV_TMark", it.mark), tx, y + 6, VFPVDebug.marks[it.mark] ~= nil)
        local bw = self:action("mark" .. it.mark, tx, y + 8 + LINE, getText("UI_VFPV_TMarkSet"), VFPVSetup.onMark, it.mark)
        self:action("go" .. it.mark, tx + bw + 6, y + 8 + LINE, getText("UI_VFPV_TMarkGo"), VFPVSetup.onGoMark, it.mark,
                    VFPVDebug.marks[it.mark] ~= nil)
        return
    end
    local tex = it.icon and itemTex(it.icon)
    if tex then
        self:drawTextureScaled(tex, x + 8, y + (h - 36) / 2, 36, 36, 1, 1, 1, 1)
        tx = x + 52
    end
    local right = it.on ~= nil and 36 or 8
    self:say(fit(it.text or getText(it.t), x + w - right - tx), tx, y + 8, true)
    self:say(fit(getText(it.d), x + w - 8 - tx), tx, y + 10 + LINE, false, 0.75)
    if it.on ~= nil then self:switch(x + w - 32, y + 10, it.on) end
    self:target(it.id, x, y, w, h, it.fn, it.arg)
end

--- The bench: what its part in the menu on the left has picked. The give tab is its own page;
--- the others are tiles, three to a row.
function VFPVSetup:debugPage()
    local tab = self.debugTab or 1
    local y = TOP + 14
    self.hover = nil
    if tab == 1 then
        y = self:givePage(y)
    else
        local TW, TH, GAP = math.floor((FW_DEBUG - 20) / 3), 58, 10
        local col = 0
        for _, it in ipairs(benchTiles(tab)) do
            if it.head then
                if col > 0 then y = y + TH + GAP end
                if y > TOP + 14 then y = y + 6 end
                self:rule(CX, FW_DEBUG, y, getText(it.head))
                if it.note then self:sayRight(getText(it.note), CX + FW_DEBUG, y, false, 0.6) end
                y = y + LINE + 6
                col = 0
            else
                self:tile(it, CX + col * (TW + GAP), y, TW, TH)
                col = col + 1
                if col == 3 then col = 0 y = y + TH + GAP end
            end
        end
        if col > 0 then y = y + TH + GAP end
    end

    -- ---- under it all: what is under the pointer or what the bench last did, and the colours
    y = y + 8
    local note = self.hover or VFPVDebug.note or ""
    if note ~= "" then self:say(note, CX, y, true) end
    if VFPVDebug.hitboxes then self:say(getText("UI_VFPV_DebugLegend"), CX, BOT - LINE - 8, false, 0.8) end
end

-- ---------------------------------------------------------------- guide, keys, news, road

local FW = BOX_W - 24                 -- these four pages have the whole frame, no right panel

--- A topic at a time: its clip played round, what to do, the keys, and the way through.
function VFPVSetup:guidePage()
    local labels = {}
    for i, t in ipairs(GUIDE) do labels[i] = getText(t.key) end
    local y = TOP + 16
    self:tabs(CX, y, labels, self.topic, "gtab", VFPVSetup.onTopic)
    y = y + LINE + 14

    local topic = GUIDE[self.topic]
    local slide = topic.slides[self.slide] or topic.slides[1]
    local cw, ch = 576, 324           -- the clips are 16:9
    self:frame(CX, y, cw, ch)
    local frames = clipFrames(slide.clip)
    if #frames > 0 then
        -- Ten frames a second, in the game's own colours: a picture tinted green would not
        -- show which thing is which, and showing that is all a clip is for.
        local f = frames[math.floor(getTimestampMs() / 100) % #frames + 1]
        self:drawTextureScaled(f, CX + 1, y + 1, cw - 2, ch - 2, 1, 1, 1, 1)
    else
        local t = getText("UI_VFPV_GuideNoClip")
        self:say(t, CX + (cw - measure(t)) / 2, y + (ch - LINE) / 2, false, 0.6)
    end
    y = y + ch + 10

    for _, line in ipairs(wrap(getText(slide.text), FW)) do
        self:say(line, CX, y, true)
        y = y + LINE
    end
    y = y + 8
    local x = CX
    for _, id in ipairs(slide.keys or {}) do
        local k, l = keyName(id), keyLabel(id)
        local kw = measure(k) + 12
        if x > CX and x + kw + measure(l) + 6 > CX + FW then x, y = CX, y + LINE + 6 end
        self:drawRectBorder(x, y, kw, LINE + 1, 1, INK[1], INK[2], INK[3])
        self:say(k, x + 6, y, true)
        self:say(l, x + kw + 6, y)
        x = x + kw + measure(l) + 22
    end

    local ny = BOT - LINE - 14
    local count = self.slide .. " / " .. #topic.slides
    local w = self:action("gprev", CX, ny, "<", VFPVSetup.onSlide, -1)
    self:say(count, CX + w + 8, ny)
    self:action("gnext", CX + w + 16 + measure(count), ny, ">", VFPVSetup.onSlide, 1)
end

--- Every key of the mod and what it is on now. Moved in the game's own options, not here: two
--- places to set one key is one too many.
function VFPVSetup:keysPage()
    local y = TOP + 16
    for _, b in ipairs(VFPVBinds or {}) do
        self:field(CX, FW, y, getText("UI_optionscreen_binding_" .. b.id), keyName(b.id), true)
        y = y + LINE + 2
    end
    y = y + 8
    for _, line in ipairs(wrap(getText("UI_VFPV_KeysWhere"), FW)) do
        self:say(line, CX, y, false, 0.8)
        y = y + LINE
    end
end

function VFPVSetup:newsPage()
    local y = TOP + 16
    for _, n in ipairs(NEWS) do
        self:rule(CX, FW, y, n.ver)
        y = y + LINE + 6
        for _, item in ipairs((splitOn(getText(n.key), "|"))) do
            for i, line in ipairs(wrap(item, FW - 20)) do
                if i == 1 then self:say(">", CX, y, true) end
                self:say(line, CX + 20, y)
                y = y + LINE
            end
            y = y + 4
        end
    end
    self:action("toRoad", CX, BOT - LINE - 14, getText("UI_VFPV_PageRoad"), VFPVSetup.onSection, PAGE_ROAD)
end

local roadPics = {}
local function roadPic(i)
    if roadPics[i] == nil then
        roadPics[i] = getTexture and getTexture("media/ui/VFPV/Road/" .. i .. ".png") or false
    end
    return roadPics[i]
end

--- The versions down one line, a picture each: done, now (inverse), and later (dim).
function VFPVSetup:roadPage()
    local size, step = 48, 64
    local y = TOP + 14
    self:drawRect(CX + size / 2, y + size / 2, 1, (#ROAD - 1) * step, DIM, INK[1], INK[2], INK[3])
    for i, r in ipairs(ROAD) do
        local now, later = r.at == 2, r.at == 3
        self:drawRect(CX, y, size, size, 1, BG[1], BG[2], BG[3])
        self:drawRectBorder(CX, y, size, size, now and 1 or DIM, INK[1], INK[2], INK[3])
        local pic = roadPic(i)
        if pic then
            self:drawTextureScaled(pic, CX + 1, y + 1, size - 2, size - 2, later and 0.5 or 1, INK[1], INK[2], INK[3])
        else
            self:say(r.ver, CX + (size - measure(r.ver)) / 2, y + (size - LINE) / 2, now)
        end
        local parts = splitOn(getText(r.key), "|")
        local tx, tw = CX + size + 14, FW - size - 14
        local head = (r.at == 1 and "[x] " or now and "[>] " or "[ ] ") .. r.ver .. "  " .. (parts[1] or "")
        if now then self:inverse(tx, y + 2, tw, LINE, head) else self:say(head, tx, y + 2, false, later and 0.6 or 1) end
        self:say(fit(parts[2] or "", tw), tx, y + LINE + 8, false, later and 0.5 or 0.8)
        y = y + step
    end
end

-- ---------------------------------------------------------------- the frame of it

function VFPVSetup:render()
    ISPanel.render(self)
    if not VFPVDroneJ then return end

    self.hits = {}

    -- With no addon attached nothing is calling the transmitter, so the screen does it itself.
    -- See Main.pollRadio: while the addon IS attached, the drone's own frame polls, and polling
    -- twice would make every flick of a switch arrive twice.
    self.ready = VFPVDroneJ.ready and VFPVDroneJ.ready() or false
    -- Always, not only without the addon: pollRadio decides for itself whether a poll is due,
    -- by how old the last sample is. See Main.pollRadio for why that had to change.
    if VFPVDroneJ.pollRadio then VFPVDroneJ.pollRadio() end

    local diag = snapshot()

    -- The arm row only offers to bind when the engine really has that function. bindings() grew
    -- an eighth triple when it was added; before that, pressing the row did nothing at all,
    -- which is the one kind of lie a setup screen must not tell.
    local _, triples = splitOn(VFPVDroneJ.bindings(), ";")
    self.armOk = triples >= 8

    self:titleBar()
    self:nav(diag)

    self:frame(BOX_X, TOP, BOX_W, BOT - TOP, self:pageName(), true)

    if self.rateEntry then self.rateEntry:setVisible(self.page == PAGE_RATES) end
    if self.page ~= PAGE_RATES then self.numEdit = nil end
    self:numberBox()
    if self.numEntry then self.numEntry:setVisible(self.numEdit ~= nil) end
    if self.page ~= PAGE_RATES then self.rateOpen = false end
    if self.page == PAGE_CONTROL then
        self:controlPage(diag)
    elseif self.page == PAGE_RATES then
        self:ratesPage(diag)
    elseif self.page == PAGE_WIZARD then
        self:wizardPage()
        self:sticks(diag, (splitOn(VFPVDroneJ.channels(), ",")))
    elseif self.page == PAGE_CHECKS then
        self:checksPage()
    elseif self.page == PAGE_DEBUG then
        self:debugPage()
    elseif self.page == PAGE_GUIDE then
        self:guidePage()
    elseif self.page == PAGE_KEYS then
        self:keysPage()
    elseif self.page == PAGE_NEWS then
        self:newsPage()
    elseif self.page == PAGE_ROAD then
        self:roadPage()
    else
        self:statePage(diag)
    end

    self:keyBar()
end

--- Without setWantKeyEvents below the game never asks either of these.
function VFPVSetup:isKeyConsumed(key)
    return key == Keyboard.KEY_ESCAPE or key == Keyboard.KEY_DELETE
end

function VFPVSetup:onKeyRelease(key)
    local waiting = tonumber(VFPVDroneJ.binding()) or -1
    if key == Keyboard.KEY_DELETE then
        if waiting >= 0 then VFPVDroneJ.unbind(waiting) end
    elseif key == Keyboard.KEY_ESCAPE then
        if waiting >= 0 then VFPVDroneJ.bindCancel() else self:onClose() end
    end
end

function VFPVSetup.toggle()
    if VFPVSetup.instance then
        VFPVSetup.instance:onClose()
        return
    end
    -- Opened with or without the addon attached. Without it there is no drone and no picture,
    -- but the transmitter is still there to be calibrated and bound, and that is work a pilot
    -- does before taking anything off. The only thing that can stop the window is the Java side
    -- being absent altogether.
    if not VFPVDroneJ then
        print("[FPVDrone] setup: the Java side is not loaded at all")
        return
    end
    local w = VFPVSetup:new()
    -- After an update the window opens on what is new, once; the very first time, on the guide.
    local seen
    pcall(function()
        local r = getFileReader("fpv-news.txt", false)
        if r then seen = r:readLine() r:close() end
    end)
    if seen ~= NEWS[1].ver then
        if seen then w.page = PAGE_NEWS end
        pcall(function()
            local f = getFileWriter("fpv-news.txt", true, false)
            if f then f:write(NEWS[1].ver) f:close() end
        end)
    end
    w:initialise()
    w:instantiate()
    w:setWantKeyEvents(true)
    w:addToUIManager()
    w:setVisible(true)
    VFPVSetup.instance = w
end
