-- FPV Drone for Project Viewpoint
-- Copyright (C) 2026 ViewpointFPVDrone authors
--
-- This program is free software: you can redistribute it and/or modify it under
-- the terms of the GNU General Public License as published by the Free Software
-- Foundation, either version 3 of the License, or (at your option) any later
-- version. See <https://www.gnu.org/licenses/> for the full text.
--
-- SPDX-License-Identifier: GPL-3.0-or-later

--[[ FPVCTL: the transmitter screen (F10 for now, the radio in the inventory later).

     The look is the one docs/radio-screen-prototype.html sets out: a program the character wrote
     himself in 1993, so it obeys what a text mode could do that year. One monospace font. Two
     intensities and no third, because a monochrome card had one intensity bit - a warning is
     bright with a marker, never a different colour. Inverse video for selection. Frames with the
     title cut into the top rule. Dot leaders between a name and its value, which is how every
     printed list of the period stayed readable.

     The leaders are not decoration. The first build of this screen put each column at a guessed
     offset, and "Drone Out, выставить и убрать" ran straight over the channel beside it - a name
     written in two languages has no width you can guess in advance. A leader measures what is
     actually there and fills what is left, so the thing cannot come apart again.

     There are no ISButtons here. Every target is a rectangle this file drew and remembers, which
     is what lets a row be the button: press the function, then move the stick that should do it.
     That is how key bindings work everywhere, and it is one gesture instead of hunting for a
     small button at the end of a row.

     Every number on the screen is live and every one of them comes from the Java side (the
     FPVDroneJ table): diagnostics() once a frame, checks() once a second, and nothing is computed
     here. A setup screen that calculates anything of its own is a screen that can disagree with
     the drone.

     Every word comes from media/lua/shared/Translate - the game does not read Lua files as UTF-8,
     so Russian written here directly would come out as rubbish.
]]

local PAGE_CONTROL, PAGE_RATES, PAGE_CHECKS, PAGE_STATE, PAGE_DEBUG, PAGE_WIZARD = 1, 2, 3, 4, 5, 6

--- The sections, in two groups. The group is the rule: lose the drone and only the lower group
--- goes with it.
---
--- Each has one of the mod's own item icons beside its name (DVD 05.12.2026, after Cheat Menu).
local SECTIONS = {
    { page = PAGE_CONTROL, key = "UI_FPV_PageControl", group = "UI_FPV_GroupRadio", icon = "FPVController" },
    { page = PAGE_WIZARD,  key = "UI_FPV_PageWizard",  icon = "FPVMagazine" },
    { page = PAGE_RATES,   key = "UI_FPV_PageRates",   icon = "FPVMotor5" },
    { page = PAGE_CHECKS,  key = "UI_FPV_PageChecks",  icon = "FPVAntenna" },
    { page = PAGE_STATE,   key = "UI_FPV_PageState",   group = "UI_FPV_GroupDrone", icon = "FPVBatteryBleatley" },
    { page = PAGE_DEBUG,   key = "UI_FPV_PageDebug",   group = "UI_FPV_GroupBench", icon = "FPVBleatley" },
}

--- The control page in three tabs. All ten roles on one page ran off the bottom of the window,
--- Drop over the key bar (DVD 05.12.2026).
local TABS = { "UI_FPV_SecAxes", "UI_FPV_SecFlight", "UI_FPV_TabCamera" }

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
    { id = 0, key = "UI_FPV_Throttle", axis = "thr",   note = "UI_FPV_ThrottleNote", tab = 1 },
    { id = 1, key = "UI_FPV_Roll",     axis = "roll",  note = "UI_FPV_RollNote",     tab = 1 },
    { id = 2, key = "UI_FPV_Pitch",    axis = "pitch", note = "UI_FPV_PitchNote",    tab = 1 },
    { id = 3, key = "UI_FPV_Yaw",      axis = "yaw",   note = "UI_FPV_YawNote",      tab = 1 },
    { id = 7, key = "UI_FPV_Arm",      src = "arm",    note = "UI_FPV_ArmHint",      tab = 2 },
    { id = 4, key = "UI_FPV_Mode",     src = "mode",   note = "UI_FPV_ModeHint",     tab = 2 },
    { id = 5, key = "UI_FPV_Goggles",  src = "toggle", note = "UI_FPV_GogglesHint",  tab = 2 },
    { id = 6, key = "UI_FPV_Tilt",     src = "tilt",   note = "UI_FPV_TiltHint",     tab = 3, sec = "UI_FPV_SecCamera" },
    { id = 9, key = "UI_FPV_Payload",  src = "payload", note = "UI_FPV_PayloadHint", tab = 3, sec = "UI_FPV_SecPayload" },
    { id = 8, key = "UI_FPV_Drop",     src = "drop",   note = "UI_FPV_DropHint",     tab = 3 },
}

-- ---------------------------------------------------------------- the phosphor
--
-- Two intensities, as a monochrome card had: normal and bright. There is deliberately no third
-- colour anywhere in this file - when something is wrong it goes bright and gets a marker, which
-- is what the hardware of the period left you.

local INK  = { 0.282, 0.831, 0.439 }
local HI   = { 0.631, 1.000, 0.741 }
local BG   = { 0.024, 0.039, 0.027 }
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

FPVSetup = ISPanel:derive("FPVSetup")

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

function FPVSetup:new()
    local o = ISPanel.new(self, (getCore():getScreenWidth() - W) / 2,
                                (getCore():getScreenHeight() - H) / 2, W, H)
    o.backgroundColor = { r = BG[1], g = BG[2], b = BG[3], a = 0.96 }
    o.borderColor = { r = INK[1], g = INK[2], b = INK[3], a = 1 }
    o.moveWithMouse = true
    o.page = PAGE_CONTROL
    o.tab = 1
    o.note = getText("UI_FPV_Hint")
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
    for _, pair in ipairs((splitOn(FPVDroneJ.diagnostics(), ";"))) do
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

-- ---------------------------------------------------------------- what a text mode could draw

--- Text in one of the two intensities.
function FPVSetup:say(text, x, y, bright, alpha)
    local c = bright and HI or INK
    self:drawText(tostring(text), x, y, c[1], c[2], c[3], alpha or 1, font())
end

function FPVSetup:sayRight(text, x, y, bright, alpha)
    local c = bright and HI or INK
    self:drawTextRight(tostring(text), x, y, c[1], c[2], c[3], alpha or 1, font())
end

--- A bar of the full width, written in the background colour on the ink: inverse video, which is
--- the only emphasis a monochrome card had.
function FPVSetup:inverse(x, y, w, h, left, right)
    self:drawRect(x, y, w, h, 1, INK[1], INK[2], INK[3])
    if left then self:drawText(left, x + 8, y + 1, BG[1], BG[2], BG[3], 1, font()) end
    if right then self:drawTextRight(right, x + w - 8, y + 1, BG[1], BG[2], BG[3], 1, font()) end
end

--- A frame, with its title cut into the top rule the way Turbo Vision cut it in.
function FPVSetup:frame(x, y, w, h, title, double)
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
function FPVSetup:field(x, w, y, key, value, bright)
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
function FPVSetup:rule(x, w, y, title)
    local t = "- " .. title .. " -"
    self:say(t, x, y, false, 0.8)
    local from = x + measure(t) + 8
    if x + w > from then
        self:drawRect(from, y + 8, x + w - from, 1, DIM, INK[1], INK[2], INK[3])
    end
end

--- A meter built out of blocks, because that is what a character cell could hold.
function FPVSetup:meter(x, y, w, h, fill, bright)
    local c = bright and HI or INK
    self:drawRectBorder(x, y, w, h, DIM, c[1], c[2], c[3])
    local f = math.max(0, math.min(1, fill or 0))
    if f > 0 then self:drawRect(x + 1, y + 1, (w - 2) * f, h - 2, 0.85, c[1], c[2], c[3]) end
end

--- A switch, drawn as its positions with the one it is in picked out in inverse video.
function FPVSetup:positions(x, y, labels, at)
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
function FPVSetup:switch(x, y, on)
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
function FPVSetup:icon(name, x, y, size, c)
    if icons[name] == nil then
        icons[name] = getTexture and (getTexture("Item_" .. name)
                or getTexture("media/textures/Item_" .. name .. ".png")) or false
    end
    if icons[name] then
        self:drawTextureScaled(icons[name], x, y, size, size, 1, c[1], c[2], c[3])
    end
end

--- A stick, as a box with the gate drawn in it and the stick itself a block.
function FPVSetup:stickBox(x, y, size, title, hx, hy)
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
function FPVSetup:target(id, x, y, w, h, fn, arg)
    self.hits[#self.hits + 1] = { id = id, x = x, y = y, w = w, h = h, fn = fn, arg = arg }
end

--- Is the pointer over that rectangle right now?
function FPVSetup:over(x, y, w, h)
    if not self.getMouseX then return false end
    local mx, my = self:getMouseX(), self:getMouseY()
    return mx >= x and mx < x + w and my >= y and my < y + h
end

function FPVSetup:onMouseDown(x, y)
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
function FPVSetup:press(id)
    for _, r in ipairs(self.hits) do
        if r.id == id then
            r.fn(self, r.arg)
            return true
        end
    end
    return false
end

-- ---------------------------------------------------------------- what the targets do

function FPVSetup:onSection(page)
    self.page = page
    FPVDroneJ.bindCancel()
    FPVDroneJ.surveyEnd()
end

function FPVSetup:onTab(i)
    self.tab = i
    FPVDroneJ.bindCancel()
end

function FPVSetup:onSurvey() FPVDroneJ.surveyStart() end
function FPVSetup:onSurveyEnd() FPVDroneJ.surveyEnd() end
function FPVSetup:onSurveyApply()
    FPVDroneJ.surveyApply()
    self.note = getText("UI_FPV_WizardDone")
    self:onSection(PAGE_CONTROL)
end

function FPVSetup:onBind(id)
    if id == 7 and not self.armOk then
        self.note = getText("UI_FPV_ArmNoBind")
        return
    end
    -- The row that is already waiting: pressing it again is "never mind".
    if (tonumber(FPVDroneJ.binding()) or -1) == id then
        FPVDroneJ.bindCancel()
        return
    end
    FPVDroneJ.bind(id)
end

function FPVSetup:onFlip(id)
    if id == 7 and not self.armOk then
        self.note = getText("UI_FPV_ArmNoBind")
        return
    end
    FPVDroneJ.flip(id)
end

function FPVSetup:onCentre()
    FPVDroneJ.calibrateCentre()
    self.note = getText("UI_FPV_CentreDone")
end

function FPVSetup:onEnds()
    FPVDroneJ.calibrateEnds()
    self.note = getText("UI_FPV_EndsHint")
end

function FPVSetup:onCheckAgain() self.checksAt = 0 end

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
    FPVDroneJ.bindCancel()
    FPVDroneJ.surveyEnd()
    self:setVisible(false)
    self:removeFromUIManager()
    FPVSetup.instance = nil
end

function FPVSetup:onHitboxes() FPVDebug.toggleHitboxes() end
function FPVSetup:onBuild(i) FPVDebug.build(i) end
function FPVSetup:onMark(i) FPVDebug.mark(i) end
function FPVSetup:onGoMark(i) FPVDebug.goMark(i) end
function FPVSetup:onWeather(w) FPVDebug.weather(w) end
function FPVSetup:onFreshPack() FPVDebug.freshPack() end
function FPVSetup:onUncrash() FPVDebug.uncrash() end
function FPVSetup:onEndless() FPVDebug.endlessToggle() end
function FPVSetup:onGhost() FPVDebug.ghostToggle() end

--- The next device to fly on: whatever is found, then each one plugged in, then the keyboard,
--- and round again. One that was chosen and then unplugged starts the round over.
function FPVSetup.nextDevice(pick, list)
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

function FPVSetup:onDevice()
    FPVDroneJ.pickDevice(FPVSetup.nextDevice(FPVDroneJ.pickedDevice() or "", FPVDroneJ.devices() or ""))
end
function FPVSetup:onGive()
    FPVDebug.note = getText("UI_FPV_DebugGiven", FPVWear.giveAll())
end
function FPVSetup:onKit(name)
    FPVDebug.note = getText("UI_FPV_DebugGiven", FPVCraft.giveKit(getPlayer(), name))
end
function FPVSetup:onSelfTest()
    FPVDebug.note = getText(FPVSelfTest.start(getPlayer()) and "UI_FPV_SelfTestStarted" or "UI_FPV_SelfTestBusy")
end
function FPVSetup:onKind() FPVDebug.nextKind() end
function FPVSetup:onGround() FPVDebug.provingGround() end
function FPVSetup:onReload() FPVDebug.reloadLua() end
function FPVSetup:onBomber() FPVDebug.bomber() end
function FPVSetup:onDropper() FPVDebug.setDropper(not FPVDebug.dropper) end
function FPVSetup:onWatch() FPVDebug.watchToggle() end
function FPVSetup:onEcho() FPVNet.echoToggle() end
function FPVSetup:onPark() FPVDebug.park() end
function FPVSetup:onUnpark() FPVDebug.unpark() end

-- ---------------------------------------------------------------- the chrome

--- An action: a word in brackets that lights up under the pointer, pressed like everything else.
function FPVSetup:action(id, x, y, label, fn, arg, lit)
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

function FPVSetup:titleBar()
    local clock = ""
    if getGameTime then
        local t = getGameTime()
        local hour = t and t.getTimeOfDay and t:getTimeOfDay() or nil
        if hour then
            clock = string.format("%02d:%02d", math.floor(hour) % 24, math.floor(hour % 1 * 60))
        end
    end
    local page = ""
    for _, s in ipairs(SECTIONS) do
        if s.page == self.page then page = getText(s.key) end
    end
    self:inverse(0, 0, W, BAR, "FPVCTL " .. FPVDroneJ.version(), page .. "   " .. clock)
end

function FPVSetup:keyBar()
    local y = H - BAR
    self:drawRect(0, y, W, BAR, 1, INK[1], INK[2], INK[3])
    local x = 8
    local keys = {
        { "UI_FPV_KeyChecks", function(s) s:onSection(PAGE_CHECKS) end },
        { "UI_FPV_KeyCal",    FPVSetup.onCentre },
        { "UI_FPV_KeySave",   FPVSetup.onSave },
        { "UI_FPV_KeyBench",  function(s) s:onSection(PAGE_DEBUG) end },
        { "UI_FPV_Close",     FPVSetup.onClose },
    }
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

function FPVSetup:nav(diag)
    self:frame(NAV_X, TOP, NAV_W, BOT - TOP, getText("UI_FPV_NavTitle"))
    local y = TOP + 14
    for _, s in ipairs(SECTIONS) do
        if s.group then
            y = y + 8
            self:say(getText(s.group), NAV_X + 8, y, false, 0.8)
            y = y + LINE
        end
        local label = getText(s.key)
        local w, h = NAV_W - 12, LINE + 7
        local x = NAV_X + 6
        local tx = x + 30
        -- The page you are on is solid inverse video; the one under the pointer is only half
        -- lit. Drawing both the same way made it look as though two sections were open at once.
        -- No line under the name saying what is inside: DVD did not like them (05.12.2026).
        if self.page == s.page then
            self:drawRect(x, y, w, h, 1, INK[1], INK[2], INK[3])
            self:icon(s.icon, x + 4, y + 3, 20, BG)
            self:drawText(label, tx, y + 3, BG[1], BG[2], BG[3], 1, font())
        else
            local lit = self:over(x, y, w, h)
            if lit then self:drawRect(x, y, w, h, 0.35, INK[1], INK[2], INK[3]) end
            self:icon(s.icon, x + 4, y + 3, 20, lit and HI or INK)
            self:say(label, tx, y + 3, lit)
        end
        self:target("page" .. s.page, x, y, w, h, FPVSetup.onSection, s.page)
        y = y + h + 2
    end

    -- The transmitter itself, down the empty half of this column. It used to be written along
    -- the top of the frame beside its title, where the two ran into each other.
    y = y + 14
    self:rule(NAV_X + 6, NAV_W - 12, y, getText("UI_FPV_GroupRadio"))
    y = y + LINE + 4
    local pick = tostring(FPVDroneJ.pickedDevice() or "")
    local dev = diag and diag["dev"] or ""
    local found = not (dev == "" or dev == "none")
    if pick == "keyboard" then dev = getText("UI_FPV_PickKeyboard")
    elseif not found then dev = getText(pick == "" and "UI_FPV_NoRadio" or "UI_FPV_PickGone") end
    self:say(fit(dev, NAV_W - 16), NAV_X + 8, y, found or pick == "keyboard")
    y = y + LINE
    self:say(getText("UI_FPV_Axes", math.floor(num(diag or {}, "axes", 0))), NAV_X + 8, y, false, 0.9)
    y = y + LINE
    self:say(getText("UI_FPV_Buttons", math.floor(num(diag or {}, "btns", 0))), NAV_X + 8, y, false, 0.9)
    -- What to fly on, pressed round: any, each one plugged in, the keyboard.
    y = y + LINE + 4
    local label = pick == "" and getText("UI_FPV_PickAuto")
            or pick == "keyboard" and getText("UI_FPV_PickKeyboard") or pick
    self:action("device", NAV_X + 6, y, fit(label, NAV_W - 40), FPVSetup.onDevice)

    -- Said once, where it cannot be missed, rather than left to be guessed from empty pages.
    if not self.ready then
        self:say("!", NAV_X + 8, BOT - 96, true)
        self:say(getText("UI_FPV_NoAddon"), NAV_X + 8, BOT - 76, true, 0.9)
    end
end

-- ---------------------------------------------------------------- the pages

--- Which of a role's source the pilot is looking at, in words.
function FPVSetup:sourceText(role, diag, hot)
    if hot then return getText("UI_FPV_Waiting") end
    if role.axis then
        local ch = diag[role.axis .. ".ch"]
        if not ch or ch == "none" then return getText("UI_FPV_None") end
        return getText("UI_FPV_Axis", tonumber(ch) or 0)
    end
    local src = diag["src." .. role.src] or "none"
    local unseen = string.find(src, "/unseen", 1, true) ~= nil
    if unseen then src = string.sub(src, 1, string.find(src, "/unseen", 1, true) - 1) end
    local what
    if src == "none" or src == "" then
        what = getText("UI_FPV_None")
    elseif string.sub(src, 1, 3) == "btn" then
        what = getText("UI_FPV_Button", tonumber(string.sub(src, 4)) or 0)
    else
        what = getText("UI_FPV_Axis", tonumber(string.sub(src, 3)) or 0)
    end
    if unseen then return getText("UI_FPV_Unseen", what) end
    return what
end

--- Tabs along the top of a page, drawn like the sections: inverse for the open one. Labels are
--- words already; each is the target prefix .. its number, pressed into fn with that number.
function FPVSetup:tabs(x, y, labels, at, prefix, fn)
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
function FPVSetup:widgetWidth(role, diag)
    if role.src == "mode" then
        local w = 0
        for _, l in ipairs({ "1", "2", "3" }) do w = w + measure(l) + 20 end
        return w
    elseif role.src == "arm" then
        return measure(getText(diag["armOn"] == "1" and "UI_FPV_StateArmed" or "UI_FPV_StateDisarmed"))
    elseif role.src == "toggle" then
        return measure(getText(diag["flying"] == "1" and "UI_FPV_StateFlying" or "UI_FPV_StateLanded"))
    end
    return 0
end

function FPVSetup:controlPage(diag)
    local waitingFor = tonumber(FPVDroneJ.binding()) or -1
    local y = TOP + 16

    local labels = {}
    for i, key in ipairs(TABS) do labels[i] = getText(key) end
    self:tabs(CX, y, labels, self.tab, "tab", FPVSetup.onTab)
    y = y + LINE + 14
    self:say(getText("UI_FPV_BindHow"), CX, y, false, 0.9)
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
        self:target("bind" .. role.id, CX - 6, y - 2, CW + 12, rowH, FPVSetup.onBind, role.id)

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
            local word = getText("UI_FPV_Reverse")
            local bw = measure(word) + 6 + 26
            local bx = CX + CW - bw
            self:say(word, bx, line2, on, on and 1 or 0.8)
            self:switch(bx + bw - 26, line2 + 4, on)
            table.insert(self.hits, 1, { id = "flip" .. role.id, x = bx - 4, y = line2 - 2,
                    w = bw + 8, h = LINE, fn = FPVSetup.onFlip, arg = role.id })
        else
            self:say(note, CX + 10, line2, false, 0.85)
            -- Beside the note when both fit, under it when they do not.
            local wy = down and line2 + LINE or line2
            if role.src == "mode" then
                self:positions(CX + CW - ww, wy, { "1", "2", "3" },
                        tonumber(diag["modePos"] or "") or -1)
            elseif role.src == "arm" then
                local on = diag["armOn"] == "1"
                self:sayRight(getText(on and "UI_FPV_StateArmed" or "UI_FPV_StateDisarmed"),
                        CX + CW, wy, on)
            elseif role.src == "toggle" then
                self:sayRight(getText(diag["flying"] == "1" and "UI_FPV_StateFlying"
                        or "UI_FPV_StateLanded"), CX + CW, wy)
            end
        end
        y = y + rowH + 3
    end

    -- Calibration, and what it is saying right now: at the foot of every tab, in the same place.
    y = BOT - LINE * 3 - 26
    self:rule(CX, CW, y, getText("UI_FPV_SecCal"))
    y = y + LINE + 4
    local w = self:action("centre", CX, y, getText("UI_FPV_ActCentre"), FPVSetup.onCentre, nil, true)
    w = w + self:action("ends", CX + w + 10, y, getText("UI_FPV_ActEnds"), FPVSetup.onEnds, nil, true) + 10
    self:action("save", CX + w + 10, y, getText("UI_FPV_Save"), FPVSetup.onSave, nil, true)
    y = y + LINE + 8

    local hint = self.note
    local parts = (splitOn(FPVDroneJ.channels(), ","))
    local stage, left = tonumber(parts[3]) or 0, tonumber(parts[4]) or 0
    if stage == 1 then hint = getText("UI_FPV_StageCentre", left)
    elseif stage == 2 then hint = getText("UI_FPV_StageEnds", left) end
    self:say(hint, CX, y, true)

    self:sticks(diag, parts)
end

--- What the wizard can hand out, by what matters, and what does it when the radio has nothing left.
local WIZARD = {
    { id = 7, key = "UI_FPV_Arm",     without = "UI_FPV_WizardArm" },
    { id = 9, key = "UI_FPV_Payload", without = "UI_FPV_WizardKey" },
    { id = 4, key = "UI_FPV_Mode",    without = "UI_FPV_WizardKey" },
    { id = 5, key = "UI_FPV_Goggles", without = "UI_FPV_WizardKey" },
    { id = 8, key = "UI_FPV_Drop",    without = "UI_FPV_WizardDrop" },
}

--- Everything on the radio flicked once, and what each of them is for proposed. For any radio: it
--- goes by what arrives and by nothing else.
function FPVSetup:wizardPage()
    local y = TOP + 16
    local function line(key, bright)
        self:say(getText(key), CX, y, bright, 0.9)
        y = y + LINE
    end
    local rows = splitOn(FPVDroneJ.survey(), ";")
    if rows[1] ~= "on" then
        line("UI_FPV_Wizard1")
        line("UI_FPV_Wizard2")
        line("UI_FPV_Wizard3")
        y = y + 8
        self:action("survey", CX, y, getText("UI_FPV_WizardStart"), FPVSetup.onSurvey, nil, true)
        return
    end
    line("UI_FPV_Wizard4", true)
    line("UI_FPV_Wizard5", true)
    y = y + 8
    self:rule(CX, CW, y, getText("UI_FPV_WizardFound"))
    y = y + LINE + 4
    local has, count = {}, 0
    for i = 2, #rows do
        local f = splitOn(rows[i], ",")
        if f[5] then
            count = count + 1
            local name = getText(f[1] == "b" and "UI_FPV_Button" or "UI_FPV_Axis", tonumber(f[2]) or 0)
                    .. ", " .. getText("UI_FPV_WizardKind" .. f[3])
            local role = "-"
            for _, w in ipairs(WIZARD) do
                if w.id == tonumber(f[5]) then role = getText(w.key) has[w.id] = true end
            end
            self:field(CX, CW, y, name, role, f[4] == "1")
            y = y + LINE
        end
    end
    if count == 0 then line("UI_FPV_WizardNothing") end
    y = y + 8
    self:rule(CX, CW, y, getText("UI_FPV_WizardRest"))
    y = y + LINE + 4
    for _, w in ipairs(WIZARD) do
        if not has[w.id] then
            local key = w.without
            -- With no Payload on the radio either there is no switch for it to share.
            if w.id == 8 and not has[9] then key = "UI_FPV_WizardKey" end
            self:field(CX, CW, y, getText(w.key), getText(key))
            y = y + LINE
        end
    end
    y = y + 8
    line("UI_FPV_Wizard6")
    line("UI_FPV_Wizard7")
    y = y + 8
    local x = CX
    if count > 0 then
        x = x + self:action("surveyApply", x, y, getText("UI_FPV_WizardApply"), FPVSetup.onSurveyApply, nil, true) + 8
    end
    x = x + self:action("survey", x, y, getText("UI_FPV_WizardAgain"), FPVSetup.onSurvey) + 8
    self:action("surveyEnd", x, y, getText("UI_FPV_WizardCancel"), FPVSetup.onSurveyEnd)
end

--- The right panel: the transmitter itself, as it arrives, before anything of ours touches it.
function FPVSetup:sticks(diag, parts)
    local size = math.min(RW, 150)
    local y = TOP + 16

    -- Left stick is throttle and yaw, right is pitch and roll: mode 2, which is what a
    -- RadioMaster leaves the factory as.
    self:stickBox(RX, y, size, getText("UI_FPV_StickLeft"),
            num(diag, "yaw.out", 0), num(diag, "thr.out", 0) * 2 - 1)
    y = y + size + 14
    self:stickBox(RX, y, size, getText("UI_FPV_StickRight"),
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
    self:say(getText("UI_FPV_RawButtons"), RX, y, false, 0.8)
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
        self:say(getText("UI_FPV_NoButtonsYet"), RX, y, true, 0.9)
    end
end

--- The rates curve: stick across, degrees a second up, one line per axis.
---
--- The points come from Java, from the same function the drone flies on - see Main.rateCurve.
--- Drawing is all that happens here.
function FPVSetup:curve(x, y, w, h, diag)
    self:frame(x, y, w, h, getText("UI_FPV_NameCurve"))

    local pts = (splitOn(FPVDroneJ.rateCurve and FPVDroneJ.rateCurve() or "", ";"))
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
        self:say(getText("UI_FPV_RatesIdle"), x + 12, y + h / 2, false, 0.8)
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
function FPVSetup.readRates(line)
    local parts, n = splitOn(line or "", ";")
    if n < 6 then return nil end
    local out = { active = (tonumber(parts[1]) or 0) + 1, kind = RATE_KIND_OF[parts[2]] or 2,
                  names = (splitOn(parts[3], "|")), axes = {}, dirty = parts[7] == "1" }
    for a = 1, 3 do
        local f = splitOn(parts[3 + a], ",")
        out.axes[a] = { tonumber(f[1]) or 0, tonumber(f[2]) or 0, tonumber(f[3]) or 0, tonumber(f[4]) or 0 }
    end
    return out
end

--- Ask yes or no with the game's own box, the one it asks everything else with.
function FPVSetup:confirm(text, yes)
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
function FPVSetup:typedName()
    if self.rateEntry then return self.rateEntry:getText() end
    return self.rateName or ""
end

function FPVSetup:setTypedName(name)
    self.rateName = name
    if self.rateEntry then self.rateEntry:setText(name) end
end

function FPVSetup:rateSay(key, arg)
    self.rateNote, self.rateNoteAt = getText(key, arg), getTimestampMs()
end

function FPVSetup:onRateSave()
    local name = self:typedName()
    if not string.find(name, "%S") then self:rateSay("UI_FPV_RatesNoName") return end
    local function save()
        if FPVDroneJ.rateSave(name) == true then self:rateSay("UI_FPV_RatesSaved", name)
        else self:rateSay("UI_FPV_RatesFull") end
    end
    -- Saving over a profile that is there asks first (DVD 05.12.2026: "Спросить сначала").
    if FPVDroneJ.rateExists(name) == true then
        self:confirm(getText("UI_FPV_RatesReplace", name), save)
    else
        save()
    end
end

--- The load cell opens and closes its list; picking a row loads that profile.
function FPVSetup:onRateList() self.rateOpen = not self.rateOpen end
function FPVSetup:onRateClose() self.rateOpen = false end
function FPVSetup:onRatePick(i)
    self.rateOpen = false
    FPVDroneJ.rateSelect(i - 1)
    local r = FPVSetup.readRates(FPVDroneJ.rates())
    if r then self:setTypedName(r.names[r.active] or "") end
end
function FPVSetup:onRateKind(k) FPVDroneJ.rateType(k - 1) end
function FPVSetup:onRateStep(arg) FPVDroneJ.rateStep(arg[1], arg[2], arg[3]) end
function FPVSetup:onRateDelete()
    if FPVDroneJ.rateRemove() ~= true then self:rateSay("UI_FPV_RatesLast") return end
    local r = FPVSetup.readRates(FPVDroneJ.rates())
    if r then self:setTypedName(r.names[r.active] or "") end
end

--- Rates, set here (DVD 05.12.2026: kinds like Actual and Betaflight, and profiles to keep, name
--- and pick). The numbers fly as they are pressed; a name typed and Save keep them, and the load
--- cell opens a list of what is kept, the way a dropdown does anywhere in the game.
function FPVSetup:ratesPage(diag)
    local y = TOP + 16
    local r = FPVSetup.readRates(FPVDroneJ.rates and FPVDroneJ.rates() or "")
    if not r then
        self:say(getText("UI_FPV_RatesIdle"), CX, y, false, 0.85)
        return
    end
    local current = r.names[r.active] or ""
    local LABEL_W = math.max(measure(getText("UI_FPV_RatesName")), measure(getText("UI_FPV_RatesLoad"))) + 12
    local FIELD_W = 220

    -- The name: the game's own text field, so typing works as it does everywhere else.
    self:say(getText("UI_FPV_RatesName"), CX, y, false, 0.85)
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
    self:action("rsave", CX + LABEL_W + FIELD_W + 10, y - 1, getText("UI_FPV_RatesSave"), FPVSetup.onRateSave, nil, true)
    y = y + LINE + 10

    -- Load: a cell with the profile in it and an arrow; pressed, the list drops under it.
    self:say(getText("UI_FPV_RatesLoad"), CX, y, false, 0.85)
    local cellX, cellY, cellH = CX + LABEL_W, y - 1, LINE + 2
    local lit = self:over(cellX, cellY, FIELD_W, cellH) or self.rateOpen
    self:drawRectBorder(cellX, cellY, FIELD_W, cellH, lit and 1 or DIM, INK[1], INK[2], INK[3])
    self:say(fit(current .. (r.dirty and " *" or ""), FIELD_W - 30), cellX + 6, y, true)
    self:say(self.rateOpen and "^" or "v", cellX + FIELD_W - 16, y, lit)
    self:target("rload", cellX, cellY, FIELD_W, cellH, FPVSetup.onRateList)
    self:action("rdel", cellX + FIELD_W + 10, y - 1, getText("UI_FPV_RatesDelete"), FPVSetup.onRateDelete)
    local listY = cellY + cellH
    y = y + LINE + 12

    -- The kind of curve.
    local labels = {}
    for i, k in ipairs(RATE_KINDS) do labels[i] = k.label end
    self:tabs(CX, y, labels, r.kind, "rkind", FPVSetup.onRateKind)
    y = y + LINE + 12

    -- The numbers: an axis a row, each number between its minus and plus, and what full stick
    -- comes to at the end of the row - the figure a pilot actually remembers.
    local NAME_W, CELL_W = 70, 112
    local cols = RATE_KINDS[r.kind].cols
    for c = 1, 3 do
        self:say(cols[c], CX + NAME_W + (c - 1) * CELL_W + 22, y, false, 0.75)
    end
    self:sayRight(getText("UI_FPV_RatesMax"), CX + CW, y, false, 0.75)
    y = y + LINE + 2
    local AXES = { "UI_FPV_Roll", "UI_FPV_Pitch", "UI_FPV_Yaw" }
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
    y = y + 4
    -- What just happened, for three seconds; otherwise whether the numbers are kept yet.
    local note = self.rateNote and getTimestampMs() - (self.rateNoteAt or 0) < 3000 and self.rateNote
    self:say(note or getText(r.dirty and "UI_FPV_RatesUnsaved" or "UI_FPV_RatesWhere"), CX, y,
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
            rows[i] = { id = "rpick" .. i, x = cellX, y = ry, w = FIELD_W, h = rowH, fn = FPVSetup.onRatePick, arg = i }
        end
        rows[#rows + 1] = { id = "rclose", x = 0, y = 0, w = self.width, h = self.height, fn = FPVSetup.onRateClose }
        for i, t in ipairs(rows) do table.insert(self.hits, i, t) end
    end
end

--- A number with a minus before it and a plus after it, each its own target.
function FPVSetup:stepper(id, x, y, w, text, arg)
    local bw = LINE
    local function button(bid, bx, label, dir)
        local lit = self:over(bx, y, bw, bw)
        self:drawRectBorder(bx, y, bw, bw, lit and 1 or DIM, INK[1], INK[2], INK[3])
        if lit then self:drawRect(bx, y, bw, bw, 0.35, INK[1], INK[2], INK[3]) end
        self:say(label, bx + (bw - measure(label)) / 2, y, lit)
        self:target(bid, bx, y, bw, bw, FPVSetup.onRateStep, { arg[1], arg[2], dir })
    end
    button(id .. "m", x, "-", -1)
    self:say(text, x + (w - measure(text)) / 2, y, true)
    button(id .. "p", x + w - bw, "+", 1)
end

function FPVSetup:checksPage()
    -- Once a second, as the contract asks: checks() walks the whole chain, and nothing on it
    -- changes faster than a pilot can read.
    local now = getTimestampMs()
    if now - self.checksAt > 1000 then
        self.checksAt = now
        self.checkLines = (splitOn(FPVDroneJ.checks(), "\n"))
    end

    -- On its own line. Drawn beside the first check it landed on top of that check's value:
    -- two things written at the same place, which is the fault this screen keeps having and
    -- the reason every column here is measured.
    local y = TOP + 16
    self:action("again", CX, y, getText("UI_FPV_ChecksAgain"), FPVSetup.onCheckAgain)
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
        self:say(getText("UI_FPV_ChecksClean"), CX, y + LINE + 6, true)
    end
end

function FPVSetup:statePage(diag)
    local y = TOP + 16
    local function row(key, value, bright)
        self:field(CX, CW, y, key, value, bright)
        y = y + LINE + 2
    end

    local flying = diag["flying"] == "1"
    row(getText("UI_FPV_PageState"),
            getText(flying and "UI_FPV_StateFlying" or "UI_FPV_StateLanded"), flying)
    row(getText("UI_FPV_Arm"),
            getText(diag["armed"] == "1" and "UI_FPV_StateArmed" or "UI_FPV_StateDisarmed"))
    row(getText("UI_FPV_Mode"), diag["mode"] or "-")
    row(getText("UI_FPV_NameInput"),
            getText(diag["input"] == "keyboard" and "UI_FPV_Keyboard" or "UI_FPV_Radio"))
    y = y + 6
    row(getText("UI_FPV_NameLink"), string.format("%.0f%%", num(diag, "linkQ", 0) * 100))
    row(getText("UI_FPV_NamePack"), string.format("%.0f%%", num(diag, "socPct", 0)))
    row(getText("UI_FPV_NameTime"), string.format("%.0f", num(diag, "flightS", 0)))
    y = y + 6
    row(getText("UI_FPV_NamePoll"), string.format("%.0f Hz  %.0f ms",
            num(diag, "pollHz", 0), num(diag, "sampleAgeMs", 0)))
    y = y + 10

    -- The airframe, straight from the settings. A thrust to weight of four where the physics
    -- was tuned at nine flies like a different aircraft, and there was nowhere to see it.
    -- Shown, not judged. The first version of this lit up whenever thrust to weight was far
    -- from nine, on the belief that nine was the tuned figure - and the figure actually flown
    -- and tuned for a month turned out to be four. A screen that scolds the pilot for his own
    -- settings on the strength of our wrong belief is worse than one that just prints them.
    local twr = num(diag, "twr", 0)
    self:rule(CX, CW, y, getText("UI_FPV_NameFrame"))
    y = y + LINE + 4
    row(getText("UI_FPV_NameTwr"), string.format("%.1f", twr), false)
    row(getText("UI_FPV_NameMass"), string.format("%.0f %s", num(diag, "massKg", 0) * 1000,
            getText("UI_FPV_Grams")))
    row(getText("UI_FPV_NamePackSize"), string.format("%.0fS %.0f mAh",
            num(diag, "cells", 0), num(diag, "capacity", 0)))


    local block = diag["block"] or ""
    if block == "" then
        self:say(getText("UI_FPV_StateOk"), CX, y)
    else
        self:say("!! " .. getText("UI_FPV_StateBlock", block), CX, y, true)
    end
    local status = diag["status"] or ""
    if status ~= "" then self:say(status, CX, y + LINE + 4, false, 0.85) end
end

--- The bench on four tabs, a category each, so a page holds one kind of thing and the eye does
--- not hunt across all of them (DVD 05.12.2026: "вкладыши категории ... более конкретное").
--- Inside a tab, two columns, every switch saying whether it is on.
local DEBUG_TABS = { "UI_FPV_DebugTabFlight", "UI_FPV_DebugTabLoad", "UI_FPV_DebugTabWorld", "UI_FPV_DebugTabTools" }

function FPVSetup:onDebugTab(i) self.debugTab = i end

function FPVSetup:debugPage()
    local GAP = LINE + 4
    -- The left is wider: an airframe's name is the longest thing on the page.
    local L, R = CX, CX + 380
    local LW, RW = 370, BOX_X + BOX_W - 10 - R

    local function head(x, y, key)
        self:rule(x, x == L and LW or RW, y, getText(key))
        return y + GAP
    end
    -- A row of actions, each after the last, starting at x.
    local function row(x, y, items)
        for _, it in ipairs(items) do
            x = x + self:action(it[1], x, y, it[2], it[3], it[4], it[5]) + 8
        end
        return y + GAP
    end

    local tab = self.debugTab or 1
    local labels = {}
    for i, key in ipairs(DEBUG_TABS) do labels[i] = getText(key) end
    self:tabs(L, TOP + 14, labels, tab, "dbg", FPVSetup.onDebugTab)
    local top = TOP + 14 + LINE + 16
    local left, y = top, top

    if tab == 1 then
        left = head(L, top, "UI_FPV_BenchFlight")
        left = row(L, left, { { "pack", getText("UI_FPV_DebugPack"), FPVSetup.onFreshPack },
                              { "uncrash", getText("UI_FPV_DebugUncrash"), FPVSetup.onUncrash } })
        left = row(L, left, { { "endless", getText(FPVDebug.endless and "UI_FPV_DebugEndlessOn" or "UI_FPV_DebugEndlessOff"),
                                FPVSetup.onEndless, nil, FPVDebug.endless } })
        left = row(L, left, { { "watch", getText(FPVDebug.watching and "UI_FPV_DebugInside" or "UI_FPV_DebugWatch"),
                                FPVSetup.onWatch } })
        left = row(L, left, { { "hit", getText("UI_FPV_DebugHitboxes", getText(FPVDebug.hitboxes and "UI_FPV_DebugOn" or "UI_FPV_DebugOff")),
                                FPVSetup.onHitboxes, nil, FPVDebug.hitboxes } })
        left = row(L, left, { { "echo", getText(FPVNet.echo and "UI_FPV_DebugEchoOn" or "UI_FPV_DebugEchoOff"),
                                FPVSetup.onEcho, nil, FPVNet.echo } })
        y = head(R, top, "UI_FPV_DebugBuilds")
        for i, b in ipairs(FPVDebug.builds) do
            y = row(R, y, { { "build" .. i, getText(b.key), FPVSetup.onBuild, i } })
        end
    elseif tab == 2 then
        left = head(L, top, "UI_FPV_BenchLoad")
        left = row(L, left, { { "bomber", getText("UI_FPV_DebugBomber"), FPVSetup.onBomber } })
        left = row(L, left, { { "kind", FPVDroneJ.payloadName(FPVDebug.kind), FPVSetup.onKind },
                              { "dropper", getText(FPVDebug.dropper and "UI_FPV_DebugDropper" or "UI_FPV_DebugKamikaze"),
                                FPVSetup.onDropper, nil, FPVDebug.dropper } })
        left = row(L, left, { { "give", getText("UI_FPV_DebugGive"), FPVSetup.onGive } })
        left = row(L, left, { { "selftest", getText("UI_FPV_DebugSelfTest"), FPVSetup.onSelfTest } })
        y = head(R, top, "UI_FPV_DebugKits")
        y = row(R, y, { { "kitT", getText("UI_FPV_DebugKit", "Tablas"), FPVSetup.onKit, "Tablas" } })
        y = row(R, y, { { "kitP", getText("UI_FPV_DebugKit", "PillBody"), FPVSetup.onKit, "PillBody" } })
        y = row(R, y, { { "kit5", getText("UI_FPV_DebugKit", "5\""), FPVSetup.onKit, "Bleatley" } })
        y = row(R, y, { { "kit7", getText("UI_FPV_DebugKit", "7\""), FPVSetup.onKit, "Delivery7" } })
    elseif tab == 3 then
        left = head(L, top, "UI_FPV_BenchZombies")
        left = row(L, left, { { "ghost", getText(FPVDebug.ghost() and "UI_FPV_DebugGhostOn" or "UI_FPV_DebugGhostOff"),
                                FPVSetup.onGhost, nil, FPVDebug.ghost() } })
        left = left + 10
        left = head(L, left, "UI_FPV_DebugWeather")
        left = row(L, left, { { "wx1", getText("UI_FPV_DebugWinter"), FPVSetup.onWeather, "winter" },
                              { "wx2", getText("UI_FPV_DebugSummer"), FPVSetup.onWeather, "summer" } })
        left = row(L, left, { { "wx3", getText("UI_FPV_DebugSnow"), FPVSetup.onWeather, "snow" },
                              { "wx4", getText("UI_FPV_DebugStorm"), FPVSetup.onWeather, "storm" } })
        self:say(getText("UI_FPV_DebugServerNote"), L, left, false, 0.7)
        left = left + GAP
        y = head(R, top, "UI_FPV_DebugMarks")
        for i = 1, 4 do
            local w = self:action("mark" .. i, R, y, getText("UI_FPV_DebugMark", i), FPVSetup.onMark, i)
            self:action("go" .. i, R + w + 8, y, getText("UI_FPV_DebugGo", i), FPVSetup.onGoMark, i, FPVDebug.marks[i] ~= nil)
            y = y + GAP
        end
    else
        left = head(L, top, "UI_FPV_BenchModel")
        left = row(L, left, { { "park", getText("UI_FPV_DebugPark"), FPVSetup.onPark } })
        left = row(L, left, { { "unpark", getText("UI_FPV_DebugUnpark"), FPVSetup.onUnpark } })
        y = head(R, top, "UI_FPV_DebugTools")
        y = row(R, y, { { "ground", getText("UI_FPV_DebugGroundKey"), FPVSetup.onGround } })
        y = row(R, y, { { "reload", getText("UI_FPV_DebugReload"), FPVSetup.onReload } })
    end

    -- ---- under both: what the bench last did, and what the collision colours mean
    y = math.max(left, y) + 8
    local note = FPVDebug.note or ""
    if note ~= "" then self:say(note, L, y, true) end
    if FPVDebug.hitboxes then self:say(getText("UI_FPV_DebugLegend"), L, BOT - LINE - 8, false, 0.8) end
end

-- ---------------------------------------------------------------- the frame of it

function FPVSetup:render()
    ISPanel.render(self)
    if not FPVDroneJ then return end

    self.hits = {}

    -- With no addon attached nothing is calling the transmitter, so the screen does it itself.
    -- See Main.pollRadio: while the addon IS attached, the drone's own frame polls, and polling
    -- twice would make every flick of a switch arrive twice.
    self.ready = FPVDroneJ.ready and FPVDroneJ.ready() or false
    -- Always, not only without the addon: pollRadio decides for itself whether a poll is due,
    -- by how old the last sample is. See Main.pollRadio for why that had to change.
    if FPVDroneJ.pollRadio then FPVDroneJ.pollRadio() end

    local diag = snapshot()

    -- The arm row only offers to bind when the engine really has that function. bindings() grew
    -- an eighth triple when it was added; before that, pressing the row did nothing at all,
    -- which is the one kind of lie a setup screen must not tell.
    local _, triples = splitOn(FPVDroneJ.bindings(), ";")
    self.armOk = triples >= 8

    self:titleBar()
    self:nav(diag)

    self:frame(BOX_X, TOP, BOX_W, BOT - TOP, getText("UI_FPV_Setup"), true)

    if self.rateEntry then self.rateEntry:setVisible(self.page == PAGE_RATES) end
    if self.page ~= PAGE_RATES then self.rateOpen = false end
    if self.page == PAGE_CONTROL then
        self:controlPage(diag)
    elseif self.page == PAGE_RATES then
        self:ratesPage(diag)
    elseif self.page == PAGE_WIZARD then
        self:wizardPage()
        self:sticks(diag, (splitOn(FPVDroneJ.channels(), ",")))
    elseif self.page == PAGE_CHECKS then
        self:checksPage()
    elseif self.page == PAGE_DEBUG then
        self:debugPage()
    else
        self:statePage(diag)
    end

    self:keyBar()
end

--- Without setWantKeyEvents below the game never asks either of these.
function FPVSetup:isKeyConsumed(key)
    return key == Keyboard.KEY_ESCAPE or key == Keyboard.KEY_DELETE
end

function FPVSetup:onKeyRelease(key)
    local waiting = tonumber(FPVDroneJ.binding()) or -1
    if key == Keyboard.KEY_DELETE then
        if waiting >= 0 then FPVDroneJ.unbind(waiting) end
    elseif key == Keyboard.KEY_ESCAPE then
        if waiting >= 0 then FPVDroneJ.bindCancel() else self:onClose() end
    end
end

function FPVSetup.toggle()
    if FPVSetup.instance then
        FPVSetup.instance:onClose()
        return
    end
    -- Opened with or without the addon attached. Without it there is no drone and no picture,
    -- but the transmitter is still there to be calibrated and bound, and that is work a pilot
    -- does before taking anything off. The only thing that can stop the window is the Java side
    -- being absent altogether.
    if not FPVDroneJ then
        print("[FPVDrone] setup: the Java side is not loaded at all")
        return
    end
    local w = FPVSetup:new()
    w:initialise()
    w:instantiate()
    w:setWantKeyEvents(true)
    w:addToUIManager()
    w:setVisible(true)
    FPVSetup.instance = w
end
