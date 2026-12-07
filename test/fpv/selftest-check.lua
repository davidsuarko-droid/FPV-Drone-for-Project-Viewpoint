-- The crafts self-test (VFPV_SelfTest.lua) driven through a pretend game: every craft does what
-- its recipe says the moment it is queued and takes two ticks. Run by LuaSmokeTest after the mod.

local now = 0
getTimestampMs = function() return now end
Perks = Perks or {}
Perks.Electricity, Perks.Maintenance = Perks.Electricity or "E", Perks.Maintenance or "M"

local makes, takes = {}, {}
for _, d in ipairs(VFPVSelfTest.DRONES) do
    for _, c in ipairs(d.crafts) do makes[c[1]] = c[2] end
    makes[d.apart[1]], takes[d.apart[1]] = d.apart[2], d.drone
end

local function world(blocked)
    local count, known, level, busy = {}, {}, 0, 0
    local items = {}
    local function thing(t)
        local md, cond = {}, 100
        return { getType = function() return t end, getModData = function() return md end,
                 getCondition = function() return cond end, setCondition = function(_, c) cond = c end,
                 getConditionMax = function() return 100 end }
    end
    local inv = {}
    function inv:AddItem(full)
        local t = string.gsub(full, "^Base%.", "")
        count[t] = (count[t] or 0) + 1
        items[t] = items[t] or thing(t)
        return items[t]
    end
    function inv:getCountTypeRecurse(t) return count[t] or 0 end
    function inv:containsTypeRecurse(t) return (count[t] or 0) > 0 end
    function inv:getFirstTypeRecurse(t) return (count[t] or 0) > 0 and items[t] or nil end
    local p = { getInventory = function() return inv end,
                getCurrentSquare = function() return { getWorldObjects = function() return { size = function() return 0 end } end } end,
                getPerkLevel = function(_, k) return k == Perks.Electricity and level or 0 end,
                setPerkLevelDebug = function(_, k, n) if k == Perks.Electricity then level = n end end,
                getKnownRecipes = function() return { contains = function(_, r) return known[r] == true end } end,
                isRecipeKnown = function() return true end }
    getScriptManager = function()
        return { getCraftRecipe = function(_, n) return { name = n, needToBeLearn = function() return false end } end }
    end
    ISInventoryPaneContextMenu = { getContainers = function() return {} end }
    HandcraftLogic = { new = function()
        local l = {}
        function l:setContainers() end
        function l:setRecipe(r) self.r = r end
        function l:canPerformCurrentRecipe() return not blocked[self.r.name] end
        return l
    end }
    ISHandcraftAction = { FromLogic = function(l) return { recipe = l.r.name } end }
    ISReadABook = { new = function() return { read = true } end }
    ISTimedActionQueue = {
        add = function(a)
            busy = 2
            if a.recipe then
                count[makes[a.recipe]] = (count[makes[a.recipe]] or 0) + 1
                items[makes[a.recipe]] = items[makes[a.recipe]] or thing(makes[a.recipe])
                if takes[a.recipe] then count[takes[a.recipe]] = count[takes[a.recipe]] - 1 end
                if string.find(a.recipe, "^Assemble") then items[makes[a.recipe]]:getModData().fpvNoPack = true end
            elseif a.read then
                for r in pairs(makes) do known[r] = true end
            elseif a.drone then
                a.drone:setCondition(100)
            end
        end,
        isPlayerDoingAction = function() busy = busy - 1 return busy >= 0 end,
        clear = function() busy = 0 end,
    }
    return p
end

local function run(p, slowAt)
    VFPVSelfTest.start(p)
    for _ = 1, 2000 do
        if not VFPVSelfTest.running then break end
        local s = VFPVSelfTest.steps[VFPVSelfTest.at]
        now = now + ((s and s.name == slowAt) and 150 or 16)
        VFPVHook.fn["VFPV_SelfTest.OnTick"]()
    end
    return table.concat(VFPVSelfTest.lines, "\n")
end

local good = run(world({}), "AssembleVFPVTablas")
local clean = VFPVSelfTest.failed == 0 and not VFPVSelfTest.running
    and string.find(good, "ok AssembleVFPVDelivery7", 1, true) ~= nil
    and string.find(good, "ok repair VFPVBleatley", 1, true) ~= nil
    and string.find(good, "ok DismantleVFPVDelivery7", 1, true) ~= nil
    and string.find(good, "AssembleVFPVTablas: %d+ ms, longest frame 150 ms LAG") ~= nil
    and string.find(good, "done: 44 of 44", 1, true) ~= nil

local bad = run(world({ MakeVFPVCamera = true }))
local stops = string.find(bad, "FAIL MakeVFPVCamera", 1, true) ~= nil
    and string.find(bad, "skipped AssembleVFPVBleatley", 1, true) ~= nil
    and string.find(bad, "ok DismantleVFPVPillBody", 1, true) ~= nil
    and string.find(bad, "ok MakeVFPVFrameDelivery7", 1, true) ~= nil
    and VFPVSelfTest.failed == 14

__selftest = (clean and stops) and 1 or 0
if __selftest == 0 then print("selftest:", clean, stops, VFPVSelfTest.failed) print(good) print(bad) end
