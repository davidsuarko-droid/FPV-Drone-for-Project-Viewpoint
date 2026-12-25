/*
 * FPV Drone for Project Viewpoint
 * Copyright (C) 2026 ViewpointFPVDrone authors
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version. It is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
 * PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * With the linking exception in LICENSE-EXCEPTION.md (GPL section 7).
 */

package fpv;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Runs the mod's own Lua, outside the game, before the pilot does.
 *
 * This is the answer to the thing that kept happening. Everything else is checked by the
 * build; the Lua was checked by flying. A function that stopped existing, a call made before
 * its own definition, a name spelt one way and used another - all of them reached the cockpit
 * first, and each cost a restart, a flight, and some of the pilot's confidence that anything
 * stays fixed. In one evening that happened four times, and three were not new features at
 * all: a patch replaced a span of a file and took a neighbour out with it.
 *
 * Project Zomboid runs Lua on Kahlua, and Kahlua is inside the game's own jar, so the files
 * can be loaded and run here by the very engine that will run them later. Against stubs: this
 * proves nothing about whether the drone flies nicely. It proves the files load, the entry
 * points can be called, and nothing reaches for something that is not there - which is exactly
 * the class of fault that kept getting through.
 *
 * Everything is done by reflection, and the whole thing runs under the game's own Java rather
 * than ours: the game ships classes built for a newer Java than the one that compiles this
 * project, so they cannot be named at compile time and cannot be loaded by our runtime. See
 * build.ps1, which hands it both.
 */
public final class LuaSmokeTest {
    private static int checks;

    private static final String[] FILES = {
        "mod/42/media/lua/shared/VFPV_Hook.lua",       // shared is read first, as in the game
        "mod/42/media/lua/client/VFPV_Glyphs.lua",
        "mod/42/media/lua/client/VFPV_Net.lua",
        "mod/42/media/lua/client/VFPV_Sound.lua",
        "mod/42/media/lua/client/VFPV_Debug.lua",
        "mod/42/media/lua/client/VFPV_Setup.lua",
        "mod/42/media/lua/client/VFPV_OSD.lua",
        "mod/42/media/lua/shared/VFPV_Boom.lua",
        "mod/42/media/lua/shared/VFPV_BackData.lua",
        "mod/42/media/lua/shared/VFPV_Gear.lua",
        "mod/42/media/lua/shared/VFPV_Start.lua",
        "mod/42/media/lua/client/VFPV_Thing.lua",
        "mod/42/media/lua/client/VFPV_Wear.lua",
        "mod/42/media/lua/shared/VFPV_Tape.lua",
        "mod/42/media/lua/shared/VFPV_Pack.lua",
        "mod/42/media/lua/shared/VFPV_Looks.lua",
        "mod/42/media/lua/shared/VFPV_Craft.lua",
        "mod/42/media/lua/client/VFPV_SelfTest.lua",
    };

    private static Object thread;
    private static Object env;
    private static Method call;
    private static Method loadis;
    private static Method rawget;

    /** The project root. Kahlua insists on finding stdlib.lua in the working directory, and
     *  that is the game's file, so the test runs from the build folder with a copy of it and
     *  is told where the mod actually lives. */
    private static Path root = Path.of(".");

    public static void main(String[] args) throws Exception {
        if (args.length > 0) root = Path.of(args[0]);
        Class<?> platformType = Class.forName("se.krka.kahlua.vm.Platform");
        Object platform = Class.forName("se.krka.kahlua.j2se.J2SEPlatform")
                               .getDeclaredConstructor().newInstance();
        env = platformType.getMethod("newEnvironment").invoke(platform);

        Class<?> threadType = Class.forName("se.krka.kahlua.vm.KahluaThread");
        Constructor<?> make = threadType.getConstructor(
                platformType, Class.forName("se.krka.kahlua.vm.KahluaTable"));
        thread = make.newInstance(platform, env);
        call = threadType.getMethod("call", Object.class, Object.class, Object.class,
                                    Object.class);
        // Kahlua wants to know whose thread it is before it will report an error against a
        // line of script, and the game sets this for it.
        threadType.getField("debugOwnerThread").set(thread, Thread.currentThread());
        rawget = Class.forName("se.krka.kahlua.vm.KahluaTable")
                      .getMethod("rawget", Object.class);
        loadis = Class.forName("se.krka.kahlua.luaj.compiler.LuaCompiler")
                      .getMethod("loadstring", String.class, String.class,
                                 Class.forName("se.krka.kahlua.vm.KahluaTable"));

        // The settings file, put to Viewpoint's own reader. A label three words too long and the
        // addon is refused whole: no drone, and the pilot is the one who finds out.
        String settings = Files.readString(root.resolve(Path.of("mod", "42", "media", "viewpoint",
                "addons", "fpv-drone", "settings.properties")), StandardCharsets.UTF_8);
        String refused = "";
        try {
            Class.forName("viewpoint.addons.settings.SettingsSchema")
                 .getMethod("parse", String.class).invoke(null, settings);
        } catch (java.lang.reflect.InvocationTargetException e) {
            refused = String.valueOf(e.getCause());
        }
        check("Viewpoint accepts the settings file" + (refused.isEmpty() ? "" : " - " + refused),
                refused.isEmpty());

        run(Files.readString(root.resolve("test").resolve("fpv").resolve("lua-stubs.lua")),
            "stubs");
        run(bridge(), "the Java side as Lua sees it");
        check("the stubs and the bridge load", true);

        for (String file : FILES) {
            run(Files.readString(root.resolve(file), StandardCharsets.UTF_8), file);
            check("loads and runs: " + file, true);
        }

        java.util.List<String> unread = new java.util.ArrayList<>();
        try (var all = java.nio.file.Files.list(root.resolve("mod/42/media/lua/client"))) {
            for (java.nio.file.Path p : all.toList()) if (!String.join(";", FILES).contains("/" + p.getFileName())) unread.add(p.getFileName().toString());
        }
        check("no client file is left out of this" + unread, unread.isEmpty());

        // The entry points the game calls. Everything that has gone wrong went wrong in one of
        // these, on the first frame, because something they reach for was not there.
        Object osd = rawget.invoke(env, "VFPVOsd");
        check("the on-screen display is there after loading", osd != null);

        // And now the frame. This is where everything that got through got through: not in
        // loading a file but in the first tick, reaching for something that was not there.
        run(String.join("\n",
                "local n = 0",
                "local list = __handlers or {}",
                // The display first: it is what reads the telemetry, and until it has, the tick
                // knows no place to look at and the whole gathering of the world is skipped.
                "VFPVOsd:new():render()",
                "for i = 1, 20 do",
                "  local h = list[i]",
                "  if h == nil then break end",
                "  h.fn(); h.fn(); h.fn()",
                "  n = n + 1",
                "end",
                "__ran = n"),
            "every handler the mod registered, three times");
        run(String.join("\n",
                "local out = ''",
                "local list = __pcallFails or {}",
                "for i = 1, 8 do",
                "  if list[i] == nil then break end",
                "  out = out .. list[i] .. ' | '",
                "end",
                "__fails = out",
                "__failCount = #list"),
            "what the mod's own pcalls swallowed");
        Object failed = rawget.invoke(env, "__failCount");
        Object why = rawget.invoke(env, "__fails");
        check("nothing the mod guarded with pcall actually failed"
                + (failed instanceof Double && ((Double) failed) > 0 ? " - " + why : ""),
                !(failed instanceof Double) || ((Double) failed) == 0);

        Object smashes = rawget.invoke(env, "__smashes");
        check("two panes flown through in one frame are two panes broken, " + smashes,
                smashes instanceof Double && ((Double) smashes) == 2);

        run("__open = (__edges and #__edges == 100 and not string.find(__edges, '9')) and 1 or 0 "
                + "local l = VFPVDrone.isLanding "
                + "__landing = (l(9.75, 9.80, 30, 9.80) and not l(9.75, 9.80, 900, 9.80) and not l(9.0, 9.80, 30, 9.80) "
                + "and not l(9.85, 9.80, 30, 9.80) and not l(9.75, 9.80, 30, 7.35) and not l(9.75, 9.80, 30, nil)) and 1 or 0", "stairs");
        check("the top of a flight is not a wall", is("__open", 1));
        check("and the slab it leads to is a floor, for half a second and within a step - and no other slab", is("__landing", 1));

        run("local sq = getCell():getGridSquare(0, 0, 0) "
                + "getClimateManager = function() return { getSnowStrength = function() return 7.5 end } end "
                + "__plain = VFPVDrone.snowAt(sq, 1, 2) "
                + "DeepSnowJ = { groundDepth = function() return 0.8 end, trailMult = function() return 0.5 end } "
                + "__deep = VFPVDrone.snowAt(sq, 1, 2) DeepSnowJ = nil "
                + "__rings = 0 local add = addSound addSound = function() __rings = __rings + 1 end "
                + "__beep = '10.5,20.5,1.0' VFPVBoom.beeper() VFPVBoom.beeper() addSound = add", "snow and the beeper");
        check("Deep Snow says how deep, and without it the weather does: " + rawget.invoke(env, "__deep") + " "
                + rawget.invoke(env, "__plain"), is("__deep", 0.4)
                && Math.abs((Double) rawget.invoke(env, "__plain") - 0.3) < 1e-9);
        check("one press is one beep a second and not one a tick", is("__rings", 1));

        run("local got getWorldSoundManager = function() return { addSound = function(_, ...) got = { ... } end } end "
                + "VFPVDrone.motorNoise(10.7, 20.2, 1.4, 100) getWorldSoundManager = nil "
                + "__noise = (got and #got == 14 and got[2] == 10 and got[3] == 20 and got[4] == 1 and got[5] == 46 "
                + "and got[7] == false and got[14] == true) and 1 or 0 "
                + "__plainNoise = 0 local add = addSound addSound = function() __plainNoise = __plainNoise + 1 end "
                + "VFPVDrone.motorNoise(0, 0, 0, 50) addSound = add "
                + "local was = VFPVDrone.flownAs VFPVDrone.flownAs = 'UI_VFPV_BuildWhoop' "
                + "getWorldSoundManager = function() return { addSound = function(_, ...) got = { ... } end } end "
                + "VFPVDrone.motorNoise(0, 0, 0, 50) __whoopNoise = got[5] "
                + "VFPVDrone.motorNoise(0, 0, 0, 100) __whoopFull = got[5] "
                + "getWorldSoundManager = nil VFPVDrone.flownAs = was", "motor noise");
        check("a whoop is the lure: 40 squares at a hover, 60 flat out",
                is("__whoopNoise", 40) && is("__whoopFull", 60));
        check("full throttle is heard 46 squares off, and animals are told", is("__noise", 1));
        check("without the game's sound manager zombies still hear it", is("__plainNoise", 1));
        run("local kb, isk, keys = Keyboard, isKeyDown, VFPVDroneJ.keys "
                + "Keyboard = { KEY_W = 17, KEY_S = 31, KEY_A = 30, KEY_D = 32, KEY_SPACE = 57, KEY_C = 46, "
                + "KEY_LEFT = 203, KEY_RIGHT = 205 } "
                + "local codes = { ['FPV Forward'] = 17, ['FPV Back'] = 31, ['FPV Left'] = 30, ['FPV Right'] = 32, "
                + "['FPV Up'] = 57, ['FPV Down'] = 46 } local bound = {} "
                + "for _, row in ipairs(keyBinding) do if codes[row.value] then bound[row] = row.key row.key = codes[row.value] end end "
                + "isKeyDown = function(k) return k == 17 or k == 57 end "
                + "VFPVDroneJ.keys = function(u, a, h, y) __kb = { u, a, h, y } end "
                + "VFPVDrone.keyboardSticks() __mouseX = 815 VFPVDrone.keyboardSticks() "
                + "__keyb = (__kb[1] == 1 and __kb[2] == 0 and __kb[3] == 1 and __kb[4] == 0 "
                + "and __mouseX == 815) and 1 or 0 "
                + "local fire = VFPVDroneJ.fire __shots = 0 VFPVDroneJ.fire = function() __shots = __shots + 1 end "
                + "__click = 0 VFPVDrone.keyboardSticks() VFPVDrone.keyboardSticks() __click = nil VFPVDrone.keyboardSticks() "
                + "__click = 0 VFPVDrone.keyboardSticks() __click = nil VFPVDroneJ.fire = fire "
                + "local pay, asked = VFPVDroneJ.payload, {} VFPVDroneJ.payload = function(v) asked[#asked + 1] = v end "
                + "local md, was = isMouseButtonDown, nil isMouseButtonDown = function(b) return b == 1 end "
                + "VFPVDrone.T().payload = 1 VFPVDrone.keyboardSticks() VFPVDrone.keyboardSticks() isMouseButtonDown = function() return false end VFPVDrone.keyboardSticks() "
                + "VFPVDrone.T().payload = 2 isMouseButtonDown = function(b) return b == 1 end VFPVDrone.keyboardSticks() "
                + "__safety = (#asked == 2 and asked[1] == 2 and asked[2] == 1) and 1 or 0 "
                + "isMouseButtonDown, VFPVDroneJ.payload = md, pay VFPVDrone.T().payload = nil "
                + "for row, k in pairs(bound) do row.key = k end "
                + "Keyboard, isKeyDown, VFPVDroneJ.keys = kb, isk, keys", "keyboard");
        check("W is ahead, Space is up, and the cursor is left to Viewpoint (the mouse turns in Java)", is("__keyb", 1));
        check("on the keys the right button puts the charge's safety off, and on again", is("__safety", 1));
        check("a click fires once, held is not a second shot: " + rawget.invoke(env, "__shots"), is("__shots", 2));
        // fpvaddon.Hands answers this one with NONE while the drone flies from the keyboard.
        java.lang.reflect.Method mode = Class.forName("zombie.characters.component.CharacterInputComponent")
                .getMethod("getInputMode");
        boolean none = false;
        for (Object c : mode.getReturnType().getEnumConstants()) none |= String.valueOf(c).equals("NONE");
        check("the character still asks getInputMode which keys are its own, and NONE is an answer",
                mode.getReturnType().getName().equals("zombie.characters.CharacterInputMode") && none);
        // fpvaddon.Sight: the zombie's alpha is still worked out per player here, and can be set.
        Class<?> zed = Class.forName("zombie.characters.IsoZombie");
        boolean alphaHook = false;
        for (Class<?> c = zed; c != null; c = c.getSuperclass())
            for (java.lang.reflect.Method m : c.getDeclaredMethods())
                alphaHook |= m.getName().equals("updateAlpha") && java.util.Arrays.equals(m.getParameterTypes(),
                        new Class<?>[] { int.class, float.class, float.class }) && c == zed;
        check("a zombie still works out its own alpha, updateAlpha(IFF), and can be given one",
                alphaHook && zed.getMethod("setAlphaAndTarget", int.class, float.class) != null
                        && zed.getMethod("setAlphaAndTarget", float.class) != null
                        && Class.forName("zombie.iso.IsoCell").getMethod("getZombieList") != null
                        && zed.getMethod("getX") != null && zed.getMethod("getZ") != null);
        // The report on a zombie without a body reads these by name.
        check("a zombie says whether its model is off, and why",
                zed.getMethod("isSceneCulled") != null && zed.getMethod("isOnFire") != null
                        && zed.getMethod("isFakeDead") != null && zed.getMethod("getAlpha", int.class) != null
                        && zed.getMethod("getModelInstance").getReturnType().getField("tex") != null
                        && zed.getField("legsSprite").getType().getField("def").getType().getField("alpha") != null);
        run("local was = VFPVDebug.ghost() VFPVDebug.ghostToggle() "
                + "__ghost = (VFPVDebug.ghost() ~= was and getPlayer():isGhostMode() == VFPVDebug.ghost()) and 1 or 0 "
                + "VFPVDebug.ghostToggle()", "ghost");
        check("the bench's ghost is the game's own, on and off", is("__ghost", 1));
        boolean longest = false;
        for (java.lang.reflect.Method m : Class.forName("zombie.WorldSoundManager").getMethods()) {
            Class<?>[] p = m.getParameterTypes();
            longest |= m.getName().equals("addSound") && p.length == 14 && p[6] == boolean.class
                    && p[7] == float.class && p[13] == boolean.class;
        }
        check("the game's addSound that tells animals is still the one the mod calls", longest);

        run("local function thing(name, faces, off) return { "
                + "getProperties = function() return { get = function(_, k) if k == 'CustomName' then return name end return faces end } end, "
                + "getSurfaceOffsetNoTable = function() return off end } end "
                + "local function sq(t) return { isSolidTrans = function() return true end, "
                + "getObjects = function() return { size = function() return 1 end, get = function() return t end } end } end "
                + "local a, ar = VFPVDrone.furnitureAt(sq(thing('Table', 'S', 29.4)), 0.1, 0.1) "
                + "local b, br = VFPVDrone.furnitureAt(sq(thing('Office Chair', 'W', 0)), 0.5, 0.5) "
                + "local c = VFPVDrone.furnitureAt(sq(thing('Office Chair', 'W', 0)), 0.05, 0.5) "
                + "local d, dr = VFPVDrone.furnitureAt(sq(thing('Fridge', 'S', 0)), 0.5, 0.5) "
                + "__stands = (math.abs(a - 0.75) < 0.01 and ar and b == 0.45 and br and c == nil and d == 0.95 and not dr) and 1 or 0",
                "furniture");
        check("a table, a chair, the floor beside the chair, and a fridge", is("__stands", 1));
        run("local function sq(table) return { getObjects = function() return { size = function() return 2 end, "
                + "get = function(_, i) return { isTableSurface = function() return table and i == 1 end } end } end } end "
                + "__legs = (VFPVDrone.onLegs(sq(true)) and not VFPVDrone.onLegs(sq(false))) and 1 or 0 "
                + "local function on(table, off) return { getObjects = function() return { size = function() return 1 end, "
                + "get = function() return { isTableSurface = function() return table end, "
                + "getSurfaceOffsetNoTable = function() return off end } end } end } end "
                + "__tableTop = VFPVDrone.squareTop(on(true, 27)) __bedTop = VFPVDrone.squareTop(on(false, 25))", "legs");
        check("so a table's top goes to Java as it is, a bed's below nought: " + rawget.invoke(env, "__tableTop")
                + " " + rawget.invoke(env, "__bedTop"),
                (Double) rawget.invoke(env, "__tableTop") > 0.6 && (Double) rawget.invoke(env, "__bedTop") < -0.6);
        check("a table stands on legs and a bed does not, so a bed is in the way from the side", is("__legs", 1));

        // The model pack's sensor: what stands on a square, in the words Drone.meshFacts reads
        // (MeshesTest sends it the same words). A railing and a table the pack draws, a wall that
        // keeps the tiles' rules by its flag and a tree by its type, a rug that blocks nothing, a crate
        // the pack does not draw.
        run("local calls = 0 "
                + "local function spr(name, flags, kind) local set = {} "
                + "  for _, f in ipairs(flags) do set['flag:' .. f] = true end "
                + "  return { getName = function() return name end, "
                + "    getProperties = function() calls = calls + 1 return { has = function(_, f) return set[f] == true end } end, "
                + "    getType = function() return kind and ('type:' .. kind) or 'type:normal' end } end "
                + "local function obj(s, lift) return { getSprite = function() return s end, "
                + "  getRenderYOffset = function() return lift or 0 end } end "
                + "local things = { obj(spr('fixtures_railings_01_49', { 'collideN', 'HoppableN' })), "
                + "  obj(spr('walls_exterior_house_01_1', { 'WallN', 'collideN' })), "
                + "  obj(spr('furniture_tables_high_01_14', { 'solidtrans' }), 9.6), "
                + "  obj(spr('floors_rugs_01_1', {})), { getSprite = function() return nil end }, "
                + "  obj(spr('crate_not_in_the_pack_01_1', { 'solid' })), obj(spr('trees_01_1', { 'solid' }, 'tree')), "
                + "  obj(spr('recreational_sports_01_4', {})), obj(spr('fence_drawn_by_nobody_01_1', { 'collideN' })) } "
                + "local function sq(list) return { getObjects = function() return { size = function() return #list end, "
                + "  get = function(_, i) return list[i + 1] end } end } end "
                + "VFPVDroneJ.meshed = function(n) return n == 'fixtures_railings_01_49' or n == 'furniture_tables_high_01_14' "
                + "  or n == 'floors_rugs_01_1' or n == 'recreational_sports_01_4' end "
                + "VFPVDroneJ.trace = function(s, n, north, west) return n == 'fence_drawn_by_nobody_01_1' and north and not west end "
                + "__meshed = VFPVDrone.meshSquare(sq(things)) "
                + "local before = calls "
                + "__meshedAgain = VFPVDrone.meshSquare(sq(things)) "
                + "__askedAgain = calls - before "
                + "__undrawn = VFPVDrone.meshSquare(sq({ things[2], things[6] })) "
                + "VFPVDroneJ.meshed = nil VFPVDroneJ.trace = nil", "the model pack's sensor");
        Object meshed = rawget.invoke(env, "__meshed");
        check("the sensor says what blocks and what the pack draws, or a picture: " + meshed,
                ("18,0,fixtures_railings_01_49;10,0,walls_exterior_house_01_1;"
                        + "17,24,furniture_tables_high_01_14;1,0,crate_not_in_the_pack_01_1;9,0,trees_01_1;17,0,recreational_sports_01_4;18,0,fence_drawn_by_nobody_01_1;").equals(meshed)
                && meshed.equals(rawget.invoke(env, "__meshedAgain")));
        check("a sprite is asked what it blocks once, not once a frame", is("__askedAgain", 0));
        check("nothing drawn there, nothing sent", "".equals(rawget.invoke(env, "__undrawn")));

        // The backpack: every place on every kind of bag, for both bodies, with numbers on it.
        run("local n, bad = 0, 0 "
                + "for bag, sexes in pairs(VFPVBackData) do for place in pairs(VFPVGear.PLACES) do "
                + "  for _, sex in ipairs({ 'M', 'F' }) do "
                + "    if (sexes[sex] or sexes.M)[place] then n = n + 1 "
                + "      local a = __attachments[sex .. VFPVGear.slot(place, bag)] "
                + "      if not a or a.bone ~= 'Bip01_BackPack' or not a.at.x or not a.turn.z then bad = bad + 1 end end "
                + "  end end end __hung, __unhung = n, bad "
                + "__kinds = (VFPVGear.kind('media\\\\models_X\\\\Skinned\\\\BackPacks\\\\M_SchoolBag') == 'schoolbag' "
                + "  and VFPVGear.kind('skinned/backpacks/F_Alice_Pack.fbx') == 'alice_pack' "
                + "  and VFPVGear.kind('skinned/backpacks/FemaleAlicepack') == 'alicepack' "
                + "  and VFPVGear.kind('Skinned/BackPacks/RoadsideDuffel_Male ') == 'roadsideduffel' "
                + "  and VFPVGear.kind('some/mod/Bag') == 'default' and VFPVGear.kind(nil) == 'default' "
                + "  and VFPVGear.model('drone', 'schoolbag', true) == 'Base.VFPVBack_Bleatley_on_schoolbag') and 1 or 0", "backpack");
        check("every place on every bag has an attachment on both bodies, " + rawget.invoke(env, "__hung"),
                is("__unhung", 0) && (Double) rawget.invoke(env, "__hung") > 60);
        check("a bag is known by its model, and a stranger is the default", is("__kinds", 1));

        // The menu: the game's own when there is a slot or the thing is not ours, a word when there is none.
        run("local hot, got = getPlayerHotbar, nil local bar = { availableSlot = {} } "
                + "getPlayerHotbar = function() return bar end "
                + "local ctx = { addOption = function() got = {} return got end } "
                + "local function item(t, at) return { getAttachmentType = function() return t end, getAttachedSlot = function() return at end } end "
                + "local function ask(t, at) __menus, got = 0, nil ISHotbar.doMenuFromInventory(0, item(t, at), ctx) return __menus, got end "
                + "local n, o = ask('VFPVTablas', -1) local bare = n == 0 and o and o.notAvailable "
                + "local other = ask('Knife', -1) == 1 and ask(nil, -1) == 1 "
                + "local hung = ask('VFPVTablas', 2) == 1 "
                + "bar.availableSlot = { { def = { attachments = { VFPVBleatley = 'x' } } } } "
                + "local wrong = ask('VFPVTablas', -1) == 0 local right = ask('VFPVBleatley', -1) == 1 "
                + "getPlayerHotbar = hot __menu = (bare and other and hung and wrong and right) and 1 or 0", "menu");
        check("with nowhere to hang it the menu says a backpack is needed, and only then", is("__menu", 1));

        // A charge taped on a drone in the hands shows at once: the game builds a held model once
        // and keeps it, so the hands are asked to build theirs again (05.12.2026).
        run("local gp = getPlayer local md, world, held, hands, back = { fpvCharge = 2 }, nil, nil, 0, 0 "
                + "local d = { getFullType = function() return 'Base.VFPVBleatley' end, getModData = function() return md end, "
                + "  setWorldStaticModel = function(_, m) world = m end, setStaticModel = function(_, m) held = m end, "
                + "  getAttachedSlot = function() return -1 end } "
                + "getPlayer = function() return { getPrimaryHandItem = function() return d end, getSecondaryHandItem = function() return nil end, "
                + "  resetEquippedHandsModels = function() hands = hands + 1 end, resetModelNextFrame = function() back = back + 1 end } end "
                + "VFPVDrone.dress(d) getPlayer = gp "
                + "__dressed = world .. ' ' .. held .. ' ' .. hands .. ' ' .. back", "dress");
        check("a charge taped on a drone in the hands shows on it at once: " + rawget.invoke(env, "__dressed"),
                "VFPVBleatleyKamikazeParked VFPVBleatleyKamikazeHeld 1 0".equals(rawget.invoke(env, "__dressed")));

        // One lying on the floor is redrawn: B42 keeps a square's picture until told (06.12.2026).
        run("local md, flags = { fpvPropColor = 'red' }, nil FBORenderChunk = { DIRTY_ITEM_MODIFY = 16 } "
                + "local d = { getFullType = function() return 'Base.VFPVTablas' end, getModData = function() return md end, "
                + "  setWorldStaticModel = function() end, setStaticModel = function() end, getAttachedSlot = function() return -1 end, "
                + "  getWorldItem = function() return { invalidateRenderChunkLevel = function(_, f) flags = f end } end } "
                + "VFPVDrone.dress(d) __floor = flags", "floor");
        check("a drone lying on the floor shows a new colour or charge at once", is("__floor", 16));

        // The Delivery's build lets its charge go; a 5" flown after it has to be one again (06.12.2026).
        run("local function as(k) for i, b in ipairs(VFPVDebug.builds) do if b.key == k then VFPVDebug.build(i) end end end "
                + "as('UI_VFPV_BuildHeavy') __heavy = VFPVDrone.flownAs == 'UI_VFPV_BuildHeavy' and 1 or 0 "
                + "as('UI_VFPV_BuildStock')", "heavy");
        check("a Kamikaze flown after a Delivery goes off with its charge, not drops it", is("__heavy", 1));

        // A Delivery 7" with a charge in its jaws has its own look on the floor and in the hand.
        run("local md = {} local d = { getFullType = function() return 'Base.VFPVDelivery7' end, getModData = function() return md end } "
                + "local plain = VFPVDrone.look(d) md.fpvCharge = 4 local charged = VFPVDrone.look(d) "
                + "md.fpvNoPack = true __d7 = plain .. ' ' .. charged .. ' ' .. VFPVDrone.look(d)", "delivery look");
        check("a Delivery 7\" with a charge in its jaws looks it: " + rawget.invoke(env, "__d7"),
                "VFPVDelivery7 VFPVDelivery7Charged VFPVDelivery7Bare".equals(rawget.invoke(env, "__d7")));

        // The goggles: on the pilot the drone waits for them, without them it does not.
        run("local p = { items = {} } "
                + "local function thing(full) return { getFullType = function() return full end, getBodyLocation = function() return full end } end "
                + "local worn = { thing('Base.VFPVGoggles'), thing('Base.VFPVController') } "
                + "p.getWornItems = function() return { size = function() return #worn end, "
                + "  get = function(_, i) return { getItem = function() return worn[i + 1] end } end } end "
                + "p.removeWornItem = function(_, item) local k = {} for _, w in ipairs(worn) do if w ~= item then k[#k + 1] = w end end worn = k end "
                + "p.setWornItem = function(_, _, item) worn[#worn + 1] = item end "
                + "p.getInventory = function() return { Remove = function() end, AddItem = function() end } end "
                + "local made, player = instanceItem, getPlayer instanceItem = function(full) return thing(full) end "
                + "getPlayer = function() return p end triggerEvent = function() end "
                + "local now = 1000 local clock = getTimestampMs getTimestampMs = function() return now end "
                + "__went = 0 __anims = '' __flying = false "
                + "VFPVWear.out(function() __went = __went + 1 end) __before = __went "
                + "local a = __queued a:start() a:animEvent('FPV_goggles_closed') "
                + "__down = VFPVWear.worn(p, 'Base.VFPVGogglesDown') and 1 or 0 "
                + "__flying = true now = 5000 a:update() a:update() __flying = false a:update() now = 9000 a:update() "
                + "a:perform() __up = (VFPVWear.worn(p, 'Base.VFPVGoggles') and VFPVWear.worn(p, 'Base.VFPVController')) and 1 or 0 "
                + "local eyesWas, animsA, doneA = VFPVDroneJ.eyes, __anims, __completed local seen = {} VFPVDroneJ.eyes = function(on) seen[#seen + 1] = tostring(on) end "
                + "worn = { thing('Base.VFPVController') } VFPVWear.action = nil now = 10000 VFPVWear.out(function() end) "
                + "local b = __queued b:start() b:animEvent('FPV_goggles_closed') __flying = true now = 15000 b:update() b:update() "
                + "__seeing = table.concat(seen, ' ') __flying = false now = 20000 b:update() b:perform() VFPVDroneJ.eyes, __anims, __completed = eyesWas, animsA, doneA "
                + "worn = {} __bare = 0 p.setHaloNote = function(_, t) __note = t end VFPVWear.out(function() __bare = __bare + 1 end) "
                + "instanceItem, getPlayer, getTimestampMs = made, player, clock", "goggles");
        check("with goggles on, the drone waits for them; with no controller it does not go at all, and says so",
                is("__before", 0) && is("__bare", 0) && "UI_VFPV_NeedController".equals(rawget.invoke(env, "__note")));
        check("without goggles it flies seen from outside: the drone's eyes stay shut all the way: " + rawget.invoke(env, "__seeing"),
                "false".equals(rawget.invoke(env, "__seeing")));
        check("down they go, and up again with the transmitter on its strap", is("__down", 1) && is("__up", 1));
        // How it leaves the pilot (27.11.2026): the clip first, and up on its event, once.
        run("local p = { getModData = function() return {} end, getWornItems = function() return { size = function() return 0 end } end } "
                + "local was, player = VFPVWear.missing, getPlayer VFPVWear.missing = function() return nil end local bareWas = VFPVWear.bare VFPVWear.bare = function() return false end getPlayer = function() return p end "
                + "local now = 1000 local clock = getTimestampMs getTimestampMs = function() return now end "
                + "local animsWas = __anims VFPVWear.action = nil __anims = '' local went = 0 "
                + "local eyes = true local eyesWas = VFPVDroneJ.eyes VFPVDroneJ.eyes = function(on) eyes = on end "
                + "VFPVWear.out(function() went = went + 1 end, { kind = 'place5', side = 'L' }) local a = __queued a:start() "
                + "VFPVWear.out(function() went = went + 10 end, { kind = 'place5', side = 'L' }) "
                + "local thrown = __anims == 'FPV_Place5L ' and went == 0 "
                + "a:animEvent('FPV_drone_on_floor') local once = went == 1 and eyes == false now = 3400 a:update() "
                + "local flying = went == 1 and __anims == 'FPV_Place5L FPV_Start ' eyes = nil "
                + "a:perform() VFPVWear.action = nil __anims = '' went = 0 now = 10000 "
                + "VFPVWear.out(function() went = went + 1 end, { kind = 'place5', side = 'R' }) a = __queued a:start() "
                + "now = 11600 a:update() local placed = went == 1 and __anims:find('FPV_Place5R FPV_Start') ~= nil and eyes == false VFPVDroneJ.eyes = eyesWas "
                + "a:perform() VFPVWear.action = nil went = 0 now = 20000 "
                + "VFPVWear.out(function() went = went + 1 end, { kind = 'place5', side = 'R' }) a = __queued a:start() a:stop() "
                + "now = 30000 for _, h in ipairs(__handlers) do if h.name == 'OnTick' then pcall(h.fn) end end "
                + "local stopped = went == 0 "
                + "local after = __anims VFPVWear.action = nil VFPVWear.missing, getPlayer, getTimestampMs = was, player, clock VFPVWear.bare = bareWas __anims = animsWas "
                + "__launch = (thrown and once and flying and placed and stopped) and 1 or 0 "
                + "if __launch == 0 then print('launch:', thrown, once, flying, placed, stopped, after) end", "launch");
        check("put down first, on the clip's event, with the left hand too, and a 5\" is put down first and the picture waits for the goggles, once, even pressed twice, not at all if stopped",
                is("__launch", 1));
        check("on, flying, off, and it ends: " + rawget.invoke(env, "__anims"),
                "FPV_Start FPV_PilotActive FPV_Stop ".equals(rawget.invoke(env, "__anims")) && is("__completed", 1));
        // In again while the goggles are still coming off (08.12.2026: pressed again and again, the
        // drone flew and the pilot stood with empty hands): the same pose turns round, and lasts.
        run("local p = { getModData = function() return {} end, getWornItems = function() return { size = function() return 0 end } end } "
                + "local was, player = VFPVWear.missing, getPlayer VFPVWear.missing = function() return nil end local bareWas = VFPVWear.bare VFPVWear.bare = function() return false end getPlayer = function() return p end "
                + "local now = 1000 local clock = getTimestampMs getTimestampMs = function() return now end "
                + "local animsWas, doneWas, flewWas = __anims, __completed, __flying "
                + "VFPVWear.action = nil __anims = '' __completed = 0 "
                + "VFPVWear.out(function() end) local a = __queued a:start() "
                + "now = 4000 for _, h in ipairs(__handlers) do if h.name == 'OnTick' then pcall(h.fn) end end "
                + "__flying = true a:update() __flying = false a:update() "
                + "now = 5000 __queued = nil VFPVWear.out(function() end) local same = __queued == nil and VFPVWear.action == a "
                + "now = 7500 __flying = true a:update() now = 9000 a:update() a:update() "
                + "__back = (same and a.part == 'flying' and __completed == 0) and 1 or 0 __backAnims = __anims "
                + "VFPVWear.action = nil VFPVWear.missing, getPlayer, getTimestampMs = was, player, clock VFPVWear.bare = bareWas "
                + "__anims, __completed, __flying = animsWas, doneWas, flewWas", "back in");
        check("in again while the goggles come off: the same pose puts them back on and flies, it does not run out: "
                + rawget.invoke(env, "__backAnims"),
                is("__back", 1) && "FPV_Start FPV_PilotActive FPV_Stop FPV_Start FPV_PilotActive ".equals(rawget.invoke(env, "__backAnims")));

        // The motors: a Whoop has its own, anyone else's over the wire too, and the rest are the five inch.
        run("local world, send, client = getWorld, sendClientCommand, isClient local song, off "
                + "local e = { setPos = function() end, setPitch = function() end, setVolume = function() end, "
                + "  playSoundLooped = function(_, name) song = name return 1 end, stopSound = function() off = (off or 0) + 1 end } "
                + "getWorld = function() return { getFreeEmitter = function() return e end } end "
                + "local function hear(kind) song = nil VFPVSound.seen('x', { x = 5, y = 5, z = 0, throttle = 50, armed = true, kind = kind }) return song end "
                + "local a = hear('VFPVBleatley') == 'VFPVDroneMotor' local same = hear('VFPVBleatley') == nil and not off "
                + "local b = hear('VFPVTablas') == 'VFPVDroneMotorWhoop' and off == 1 local c = hear('VFPVPillBody') == nil "
                + "local d = hear(nil) == 'VFPVDroneMotor' VFPVSound.gone('x') "
                + "local sent sendClientCommand = function(_, _, args) sent = args end isClient = function() return true end "
                + "VFPVNet.mine({ x = 1, y = 1, z = 0, throttle = 1, armed = true, kind = 'VFPVTablas' }) "
                + "song = nil local args = sent args.owner = 'other' "
                + "for _, h in ipairs(__handlers) do if h.name == 'OnServerCommand' then h.fn('VFPVDrone', 'state', args) end end "
                + "VFPVSound.gone('other') local far = song == 'VFPVDroneMotorWhoop' "
                + "getWorld, sendClientCommand, isClient = world, send, client "
                + "__motors = (a and same and b and c and d) and 1 or 0 __wire = far and 1 or 0", "motors");
        check("each drone has its own motors, and changes them when it is another drone", is("__motors", 1));
        check("and over the wire too", is("__wire", 1));

        // What goes over the wire, and how often (07.12.2026: ten in the air, not a flood).
        run("local send, client, clock, J = sendClientCommand, isClient, getTimestampMs, VFPVDroneJ "
                + "local sent, heard, left = {}, nil, nil local now = 0 "
                + "isClient = function() return true end getTimestampMs = function() return now end "
                + "sendClientCommand = function(_, cmd, args) table.insert(sent, { cmd = cmd, look = args.look, pose = args.pose }) end "
                + "VFPVDroneJ = { wire = function() return '1.000,0.000,0.000,0.000,0.50;bleatley,red,,,' end, "
                + "  other = function(o, x, y, z, pose, look) heard = { o, pose, look } end, otherGone = function(o) left = o end } "
                + "local s = { x = 1, y = 2, z = 0, throttle = 40, armed = true, kind = 'VFPVBleatley' } "
                + "VFPVNet.mine(nil) sent = {} "
                + "now = 1000 VFPVNet.mine(s) now = 1100 VFPVNet.mine(s) now = 1500 VFPVNet.mine(s) "
                + "local still = #sent == 1 and sent[1].pose == '1.000,0.000,0.000,0.000,0.50' and sent[1].look == 'bleatley,red,,,' "
                + "now = 2000 VFPVNet.mine(s) local alive = #sent == 2 and sent[2].look == nil "
                + "s.x = 1.5 now = 2100 VFPVNet.mine(s) local moving = #sent == 3 "
                + "now = 2150 s.x = 2 VFPVNet.mine(s) local paced = #sent == 3 "
                + "for _, h in ipairs(__handlers) do if h.name == 'OnServerCommand' then "
                + "  h.fn('VFPVDrone', 'state', { owner = 'other', x = 5, y = 5, z = 0, throttle = 10, armed = 0, pose = 'p', look = 'l' }) "
                + "  h.fn('VFPVDrone', 'gone', { owner = 'other' }) end end "
                + "local seen = heard and heard[1] == 'other' and heard[2] == 'p' and heard[3] == 'l' and left == 'other' "
                + "VFPVNet.mine(nil) "
                + "sendClientCommand, isClient, getTimestampMs, VFPVDroneJ = send, client, clock, J "
                + "__pace = (still and alive and moving and paced and seen) and 1 or 0 "
                + "if __pace == 0 then print('pace:', still, alive, moving, paced, seen, #sent) end", "pace");
        check("a drone standing still is told once a second, a moving one ten times, its look when it changes, "
                + "and another's reaches the Java side to be drawn", is("__pace", 1));

        // The echo (07.12.2026): no second player, so one's own drone comes back as another's.
        run("local send, client, clock, J = sendClientCommand, isClient, getTimestampMs, VFPVDroneJ "
                + "local sent, heard, left = 0, nil, nil local now = 5000 "
                + "isClient = function() return false end getTimestampMs = function() return now end "
                + "sendClientCommand = function() sent = sent + 1 end "
                + "VFPVDroneJ = { wire = function() return '1.000,0.000,0.000,0.000,0.50;bleatley,red,,,' end, "
                + "  other = function(o, x, y, z, pose, look) heard = { o, x, look } end, otherGone = function(o) left = o end } "
                + "local me = getPlayer() local name = me and me:getUsername() or 'me' "
                + "local s = { x = 10, y = 2, z = 0, throttle = 40, armed = true, kind = 'VFPVBleatley' } "
                + "VFPVNet.echo = false VFPVNet.mine(s) local quiet = heard == nil and sent == 0 "
                + "VFPVNet.heard('state', { owner = name, x = 10, y = 2, z = 0, pose = 'p' }) local ownIgnored = heard == nil "
                + "isClient = function() return true end VFPVNet.mine(s) isClient = function() return false end "   // the look gone out already
                + "VFPVNet.echoToggle() now = 6000 VFPVNet.mine(s) "
                + "local back = heard and heard[1] == VFPVNet.ECHO and heard[2] == 10 + VFPVNet.ECHO_EAST and heard[3] == 'bleatley,red,,,' and sent == 1 "
                + "VFPVNet.echoToggle() local off = left == VFPVNet.ECHO "
                + "VFPVNet.mine(nil) "
                + "sendClientCommand, isClient, getTimestampMs, VFPVDroneJ = send, client, clock, J "
                + "__echo = (quiet and ownIgnored and back and off) and 1 or 0 "
                + "if __echo == 0 then print('echo:', quiet, ownIgnored, back, off) end", "echo");
        check("the echo puts one's own drone beside it as another's, without a server too, and takes it away when off",
                is("__echo", 1));

        run("local n = VFPVDrone.nextPayload "
                + "__load = (n(0, false) == 1 and n(1, false) == 0 and n(2, false) == 0 "
                + "and n(0, true) == 0 and n(1, true) == 2 and n(2, true) == 1) and 1 or 0", "F6");
        check("F6 hangs it on the ground and makes it live in the air, and never loses it", is("__load", 1));

        run("__walls, __traps, __lights, __blasts = 0, 0, 0, 0 "
                + "__booms = '10.500,20.100,2.010,1;-3.200,-4.900,0.000,4;1.0,1.0,0.0,8;' VFPVBoom.tick() VFPVBoom.tick() "
                // Against the wall on the line y = 20, from x = 10.5: that one and the ones a step
                // along it, and not the next row of the street.
                + "__walls = 0 __opened = VFPVBoom.breach(getCell(), 10.5, 20.1, 2)", "a boom");
        run("local wallsWas, opened, trapsWas, blastsWas, lightsWas = __walls, __opened, __traps, __blasts, __lights local owner, stranger = {}, {} "
                + "SafeHouse = { getSafeHouse = function(sq) return { playerAllowed = function(_, who) return who == owner end } end } "
                + "__walls = 0 local theirs = VFPVBoom.breach(getCell(), 10.5, 20.1, 2, stranger) "
                + "__walls = 0 local own = VFPVBoom.breach(getCell(), 10.5, 20.1, 2, owner) "
                + "__walls = 0 VFPVBoom.world(10.5, 20.1, 2, 1, stranger) local blast = __walls "
                + "__traps, __blasts, __lights = trapsWas, blastsWas, lightsWas SafeHouse = nil __walls, __opened = wallsWas, opened __safe = (theirs == 0 and own == 5 and blast == 0) and 1 or 0", "safehouse");
        check("a blast opens nothing in somebody else's safehouse, a drone's too, and its own as anywhere", is("__safe", 1));
        check("two booms are two explosions, shown and lit", is("__traps", 2) && is("__blasts", 2) && is("__lights", 2));
        check("a blast against a wall opens it and the next pieces of it, " + rawget.invoke(env, "__opened"),
                is("__opened", 5) && is("__walls", 5));
        run("local cellWas, put = getCell, 0 "
                + "local real = getCell() "
                + "getCell = function() return setmetatable({ getGridSquare = function(_, x, y, l) if l < 0 then return nil end return real:getGridSquare(x, y, l) end }, { __index = function(_, k) return function(_, ...) return real[k] and real[k](real, ...) end end }) end "
                + "local trap = IsoTrap.new IsoTrap.new = function(...) put = put + 1 return trap(...) end "
                + "VFPVBoom.at(12646.79, 1602.65, -0.032, 1) "
                + "IsoTrap.new = trap getCell = cellWas __dip = put", "dip");
        check("a drone in a dip, a hand under nought, still goes off", is("__dip", 1));
        // An alarm: rings where it is, a sound that is over is started again, and dropped it lies there.
        run("local world, cell = getWorld, getCell local real = getCell() local plays, on, put, stopped = 0, true, nil, 0 "
                + "local e = { setPos = function() end, playSound = function() plays = plays + 1 return plays end, "
                + "  isPlaying = function() return on end, stopSound = function() stopped = stopped + 1 end, stopAll = function() end } "
                + "getWorld = function() return { getFreeEmitter = function() return e end } end "
                + "getCell = function() return { getGridSquare = function() return { AddWorldInventoryItem = function(_, it, x, y, z) put = it end, getX = function() return 1 end, getY = function() return 1 end } end } end "
                + "VFPVBoom.at(5, 5, 0, 7) VFPVBoom.at(5, 5, 0, 7) local loop = plays == 1 "
                + "on = false VFPVBoom.at(5, 5, 0, 7) local again = plays == 2 "
                + "on = true VFPVBoom.at(5, 5, 0, 8) local other = plays == 3 and stopped >= 1 "
                + "local nothing = put == nil VFPVBoom.at(5.5, 5.5, -0.03, 108) local lies = put ~= nil and plays == 3 "
                + "getWorld, getCell = world, cell __ring = (loop and again and other and nothing and lies) and 1 or 0", "ring");
        check("an alarm goes on ringing, and dropped it lies there", is("__ring", 1));
        // On a server (07.12.2026: explosions for everyone): the client shows it and asks the
        // server, which does it to the world; somebody else's alarm rings here, the zombies told once.
        run("__traps, __lights, __blasts = 0, 0, 0 "
                + "local send, client, add, world = sendClientCommand, isClient, addSound, getWorld local asked, noise = nil, 0 "
                + "sendClientCommand = function(_, cmd, args) asked = { cmd, args.kind } end isClient = function() return true end "
                + "VFPVBoom.at(10.5, 20.1, 2, 1) "
                + "local mine = asked and asked[1] == 'boom' and asked[2] == 1 and __traps == 0 and __blasts == 1 and __lights == 1 "
                + "local e = { setPos = function() end, playSound = function() return 1 end, isPlaying = function() return false end, stopSound = function() end, stopAll = function() end } "
                + "getWorld = function() return { getFreeEmitter = function() return e end } end "
                + "addSound = function() noise = noise + 1 end "
                + "for _, h in ipairs(__handlers) do if h.name == 'OnServerCommand' then h.fn('VFPVDrone', 'boom', { owner = 'other', x = 5, y = 5, z = 0, kind = 7 }) end end "
                + "local theirs = noise == 0 and __traps == 0 "
                + "sendClientCommand, isClient, addSound, getWorld = send, client, add, world "
                + "__mpBoom = (mine and theirs) and 1 or 0 if __mpBoom == 0 then print('mpBoom:', mine, theirs, noise, __traps, __blasts, __lights) end", "mp boom");
        check("on a server a client shows its boom and asks the server for the rest, and hears another's without telling the zombies again",
                is("__mpBoom", 1));
        run("local lit = { [3] = true } local cell = { getGridSquare = function(_, x, y, l) return { haveFire = function() return lit[x] and y == 3 and l == 0 end, "
                + "getX = function() return x end, getY = function() return y end } end } "
                + "local inIt, by, off = VFPVDrone.fireAt(cell, 3.5, 3.5, 0), VFPVDrone.fireAt(cell, 4.5, 3.5, 0), VFPVDrone.fireAt(cell, 5.6, 3.5, 0) "
                + "local over = VFPVDrone.fireAt(cell, 3.5, 3.5, 0.99) "
                + "__fire = (inIt > 0.95 and by > 0.4 and by < 0.6 and off == 0 and over < 0.05) and 1 or 0", "fire");
        check("fire is felt in it, less beside it, and not two squares or a storey away", is("__fire", 1));
        // A car at 10,20 with its nose to the east, 1.8 x 4.4 x 1.3, doing 36 km/h, as the game
        // describes one: its +z is the nose and getWorldPos turns its own axes into the map's.
        run("local function vec(x, y, z) return { x = function() return x end, y = function() return y end, z = function() return z end } end "
                + "local car = { getScript = function() return { getExtents = function() return vec(1.8, 1.3, 4.4) end, "
                + "getExtentsOffset = function() return vec(0, 0.2) end, getCenterOfMassOffset = function() return vec(0, 0.65, 0) end } end, "
                + "getWorldPos = function(_, lx, ly, lz, out) out._x, out._y, out._z = 10 + lz, 20 + lx, 0 return out end, "
                + "getZ = function() return 0 end, getCurrentSpeedKmHour = function() return 36 end } "
                + "local line = VFPVDrone.carFacts(car) "
                + "__car = (line == '10.200,20.000,1.0000,0.0000,0.900,2.200,0.000,1.300,10.000,0.000') and 1 or 0 "
                + "if __car == 0 then print('carFacts gave ' .. tostring(line)) end "
                // a mod's car whose physics box is not its extents: the physics box, round its centre of mass
                + "local script = car:getScript() script.hasPhysicsChassisShape = function() return true end "
                + "script.getPhysicsChassisShape = function() return vec(2.0, 1.5, 5.0) end "
                + "script.getCenterOfMassOffset = function() return vec(0, 0.7, -0.3) end "
                + "car.getScript = function() return script end "
                + "local modded = VFPVDrone.carFacts(car) "
                + "__car2 = (modded == '9.700,20.000,1.0000,0.0000,1.000,2.500,0.000,1.450,10.000,0.000') and 1 or 0 "
                + "if __car2 == 0 then print('carFacts gave ' .. tostring(modded)) end", "car");
        check("a car is told to the flight model as a box turned by its nose, with its speed", is("__car", 1));
        check("and a mod's car by the box it really collides with", is("__car2", 1));
        // A charge taped to the drone and taken off again (27.11.2026): "some amount of tape + the item".
        run("local function list(t) return { size = function() return #t end, get = function(_, i) return t[i + 1] end } end "
                + "local tape = { uses = 3 } tape.getCurrentUses = function() return tape.uses end tape.UseAndSync = function() tape.uses = tape.uses - 1 end "
                + "local removed, added local box = { DoRemoveItem = function(_, it) removed = it end } "
                + "local bomb = { getContainer = function() return box end, getDisplayName = function() return 'Pipe Bomb' end } "
                + "local inv = { getAllTypeRecurse = function(_, t) return list(t == 'Base.DuctTape' and { tape } or {}) end, "
                + "  getFirstTypeRecurse = function(_, t) if t == 'Base.PipeBomb' then return bomb end end, AddItem = function(_, t) added = t end } "
                + "local p = { getInventory = function() return inv end } "
                + "local md, worldModel = {} local drone = { getModData = function() return md end, getFullType = function() return 'Base.VFPVBleatley' end, getDisplayName = function() return 'Bleatley' end, "
                + "  setWorldStaticModel = function(_, m) worldModel = m end, setStaticModel = function() end } "
                // the menu on the drone: the pipe bomb is offered, and with one go of tape it cannot be done
                + "local opts = {} local function menu() return { addOption = function(_, name) local o = { name = name } opts[#opts + 1] = o return o end } end "
                + "ISContextMenu = { getNew = function() return menu() end } ISWorldObjectContextMenu = { addToolTip = function() return {} end } "
                + "local ctx = menu() ctx.addSubMenu = function() end "
                + "tape.uses = 1 VFPVTape.droneMenu(p, ctx, drone) "
                + "local offered = #opts == 2 and opts[2].name == 'Pipe Bomb' and opts[2].notAvailable == true "
                + "tape.uses = 3 opts = {} VFPVTape.droneMenu(p, ctx, drone) local can = opts[2] and not opts[2].notAvailable "
                + "local has = VFPVTape.tapeHas(p) "
                + "VFPVTape.done(p, drone, bomb, 1, VFPVTape.tapeFor(1)) "
                + "local on = md.fpvCharge == 1 and removed == bomb and tape.uses == 1 and worldModel == 'VFPVBleatleyKamikazeParked' "
                + "opts = {} VFPVTape.droneMenu(p, ctx, drone) local offOffered = #opts == 1 "
                + "VFPVTape.done(p, drone, nil, 0, 0) "
                + "local off = md.fpvCharge == 0 and added == 'Base.PipeBomb' and worldModel == 'VFPVBleatleyParked' "
                + "__tape = (offered and can and has == 3 and on and offOffered and off) and 1 or 0 "
                + "if __tape == 0 then print('tape: ', offered, can, has, on, offOffered, off) end", "tape");
        check("a pipe bomb is taped on with two goes of tape, and comes off back into the bag", is("__tape", 1));
        // The pack: off with what was left in it, on again, filled in a station where there is power,
        // and the Battery Charger mod's station takes it too (28.11.2026).
        run("local function drain(t) local it, md = { delta = 1 }, {} it.getFullType = function() return t end it.getModData = function() return md end "
                + "  it.getCurrentUsesFloat = function() return it.delta end it.setUsedDelta = function(_, v) it.delta = v end "
                + "  it.setTooltip = function(_, x) it.tip = x end it.getContainer = function() return { DoRemoveItem = function() end } end return it end "
                + "local inv = { AddItem = function(_, t) return drain(t) end } local p = { getInventory = function() return inv end } "
                + "local dmd, looks = { fpvSoc = 0.6 } local drone = { getFullType = function() return 'Base.VFPVBleatley' end, getModData = function() return dmd end, setTooltip = function(it, x) it.tip = x end, "
                + "  setWorldStaticModel = function(_, m) looks = m end, setStaticModel = function() end } "
                + "local pack = VFPVPack.takeOff(p, drone) "
                + "local off = pack and pack:getFullType() == 'Base.VFPVPack5' and math.abs(VFPVPack.soc(pack) - 0.6) < 1e-9 and dmd.fpvNoPack == true and VFPVPack.soc(drone) == nil "
                + "local said = drone.tip and drone.tip:find('UI_VFPV_PackNone') ~= nil and looks == 'VFPVBleatleyBareParked' "
                + "local wmd = { fpvSoc = 0.4 } local whoop = { getFullType = function() return 'Base.VFPVTablas' end, getModData = function() return wmd end, setTooltip = function() end, "
                + "  setWorldStaticModel = function() end, setStaticModel = function() end } "
                + "local cell = VFPVPack.takeOff(p, whoop) "
                + "local battery = cell and cell:getFullType() == 'Base.Battery' and math.abs(VFPVPack.soc(cell) - 0.4) < 1e-9 and cell.tip == nil "
                + "VFPVPack.setSoc(pack, 0.3) VFPVPack.putOn(p, drone, pack) "
                + "local on = dmd.fpvNoPack == nil and math.abs(dmd.fpvSoc - 0.3) < 1e-9 and dmd.fpvPackDirty == true and looks == 'VFPVBleatleyParked' "
                + "local bcWas = BC BC = { isBattery = function() return false end } local friends = VFPVPack.befriendBatteryCharger() and BC.isBattery(pack) and not BC.isBattery(drone) BC = bcWas "
                + "local old = drain('Base.VFPVPack5') old.n = 50 old.getCurrentUses = function() return old.n end old.setCurrentUses = function(_, n) old.n = n end old.getMaxUses = function() return old.max end old.max = 100 "
                + "VFPVPack.soc(old) local early = old.n == 50 old.max = 100000 "
                + "VFPVPack.soc(old) VFPVPack.soc(old) local fine = drain('Base.VFPVPack7') fine.n = 70000 fine.getCurrentUses = old.getCurrentUses fine.setCurrentUses = old.setCurrentUses fine.getMaxUses = old.getMaxUses "
                + "VFPVPack.soc(fine) fine.n = 60 VFPVPack.soc(fine) local off2 = drain('Base.VFPVPack5') off2.n = 40 off2.getCurrentUses = function() return off2.n end off2.setCurrentUses = function(_, n) off2.n = n end off2.getMaxUses = old.getMaxUses "
                + "VFPVPack.setSoc(off2, 0.0004) VFPVPack.soc(off2) "
                + "local steps = early and old.n == 50000 and fine.n == 60 and off2.n == 40 "
                + "local function charger() local c = {} c.getBattery = function() return c.bat end c.setChargeRate = function(_, r) c.rate = r end return c end "
                + "local c1, c2 = charger(), charger() "
                + "local done = ISConnectCarBatteryToChargerAction.complete({ charger = c1, battery = drain('Base.VFPVPack5') }) "
                + "ISConnectCarBatteryToChargerAction.complete({ charger = c2, battery = drain('Base.CarBattery1') }) "
                + "local fast = done == true and c1.rate == 1.0 and math.abs(c2.rate - 1 / 6) < 1e-9 "
                + "__pack = (off and said and battery and on and friends and steps and fast) and 1 or 0 "
                + "if __pack == 0 then print('pack:', off, said, battery, on, friends, steps, fast) end", "pack");
        check("a pack comes off with what it had, a Tinywhoop's is the game's battery, goes back on, and the Battery Charger takes it; the car charger fills ours in an hour",
                is("__pack", 1));
        // The Looks menu (28.11.2026): colours on the drone, offered from the menu, factory again.
        run("local md = {} local floor local drone = { getFullType = function() return 'Base.VFPVTablas' end, getModData = function() return md end, "
                + "  setWorldStaticModel = function(_, m) floor = m end, setStaticModel = function() end } "
                + "local names = {} local function menu() local m = {} m.addOption = function(_, name) local o = { name = name } names[#names + 1] = name return o end "
                + "  m.addSubMenu = function() end return m end ISContextMenu = { getNew = function() return menu() end } "
                + "VFPVLooks.droneMenu(menu(), drone) local offered = #names == 3 + 2 * 8 "
                + "VFPVLooks.paint(drone, 'prop', 'red') local red = floor == 'VFPVTablasParked_pred_mgrey' "
                + "VFPVLooks.paint(drone, 'motor', 'blue') local painted = md.fpvPropColor == 'red' and md.fpvMotorColor == 'blue' and floor == 'VFPVTablasParked_pred_mblue' "
                + "VFPVLooks.paint(drone, 'prop', nil) local half = md.fpvPropColor == nil and floor == 'VFPVTablasParked_pblack_mblue' "
                + "VFPVLooks.paint(drone, 'motor', nil) local factory = floor == 'VFPVTablasParked' "
                + "__looks = (offered and red and painted and half and factory) and 1 or 0 if __looks == 0 then print('looks:', #names, offered, red, painted, half, factory, floor) end", "looks");
        check("the Looks menu offers seven colours and the factory look for propellers and motors, and the drone wears them", is("__looks", 1));
        // Crouched at the radio its hands hold it upright, so the strap's comes off and one is drawn
        // in them; up again, the worn one goes back on as it now is (06.12.2026).
        run("local radio = { getFullType = function() return 'Base.VFPVControllerHeld' end, getBodyLocation = function() return 'fpvdrone:strap' end } "
                + "local worn = { radio } local low, hand, back = true, nil, nil "
                + "local p = { isSneaking = function() return low end, "
                + "  getWornItems = function() return { size = function() return #worn end, get = function(_, i) return { getItem = function() return worn[i + 1] end } end } end, "
                + "  removeWornItem = function(_, it) worn = {} end, setWornItem = function(_, loc, it) back = loc worn = { it } end } "
                + "local a = setmetatable({ character = p, part = 'flying', setOverrideHandModelsString = function(_, m) hand = m end, "
                + "  setOverrideHandModels = function() hand = nil end }, { __index = ISVFPVPilot }) "
                + "a:crouch() local down = #worn == 0 and hand == 'VFPVControllerHand' "
                + "low = false a:crouch() local up = #worn == 1 and worn[1] == radio and back == 'fpvdrone:strap' and hand == nil "
                + "__crouch = (down and up) and 1 or 0 if __crouch == 0 then print('crouch:', down, up, #worn, hand, back) end", "crouch");
        check("crouched at the radio, it is in the hands and off the strap; up again, back on", is("__crouch", 1));
        // The drone pilot starts with the 5", a pack, goggles, radio and a screwdriver; nobody else does (06.12.2026).
        run("local got, who = {}, 'fpvdrone:dronepilot' CharacterProfession = { get = function(id) return id end } "
                + "local p = { getDescriptor = function() return { isCharacterProfession = function(_, x) return x == who end } end, "
                + "  getInventory = function() return { AddItem = function(_, t) got[#got + 1] = t end } end } "
                + "local n = VFPVStart.kit(p) local kit = n == 5 and got[1] == 'Base.VFPVBleatley' and got[3] == 'Base.VFPVGoggles' and got[4] == 'Base.VFPVController' "
                + "who = 'base:electrician' got = {} local other = VFPVStart.kit(p) == 0 and #got == 0 "
                + "who = 'fpvdrone:dronepilot' local client = isClient isClient = function() return true end "
                + "local onClient = VFPVStart.kit(p) == 0 and #got == 0 isClient = client "
                + "__kit = (kit and other) and 1 or 0 __kitServer = onClient and 1 or 0", "kit");
        check("the drone pilot starts with the 5\" and the gear, an electrician without", is("__kit", 1));
        check("and on a server it is the server that gives it, not the client", is("__kitServer", 1));
        // The mod's right-click options go to the top of the menu, not under the game's (06.12.2026).
        run("local ctx = { options = { { id = 1, name = 'Grab' }, { id = 2, name = 'Walk to' } } } "
                + "ctx.addOption = function(self, n) local o = { id = #self.options + 1, name = n } self.options[#self.options + 1] = o return o end "
                + "VFPVHook.on('OnFillWorldObjectContextMenu', 'test.lift', function(_, c) c:addOption('Fly') c:addOption('Pack') end) "
                + "__handlers[#__handlers].fn(0, ctx, {}, false) local o = ctx.options "
                + "__lift = (o[1].name == 'Fly' and o[2].name == 'Pack' and o[3].name == 'Grab' and o[4].name == 'Walk to' and o[3].id == 3) and 1 or 0", "lift");
        check("the mod's options are at the top of a right-click menu, the game's under them", is("__lift", 1));
        // The Delivery's lunchbox, green, blue or pink (06.12.2026): offered on it alone, and worn.
        run("local md = {} local floor, flies local drone = { getFullType = function() return 'Base.VFPVDelivery7' end, getModData = function() return md end, "
                + "  setWorldStaticModel = function(_, m) floor = m end, setStaticModel = function() end } "
                + "local names = {} local function menu() local m = {} m.addOption = function(_, name) local o = { name = name } names[#names + 1] = name return o end "
                + "  m.addSubMenu = function() end return m end ISContextMenu = { getNew = function() return menu() end } "
                + "VFPVLooks.droneMenu(menu(), drone) local offered = #names == 3 + 2 * 8 + 1 + 3 "
                + "VFPVLooks.paint(drone, 'body', 'pink') local pink = floor == 'VFPVDelivery7Parked_bpink' "
                + "VFPVLooks.paint(drone, 'prop', 'red') local both = floor == 'VFPVDelivery7Parked_bpink_pred_mgrey' "
                + "VFPVLooks.paint(drone, 'body', nil) local green = floor == 'VFPVDelivery7Parked_pred_mgrey' "
                + "__box = (offered and pink and both and green) and 1 or 0 if __box == 0 then print('box:', #names, offered, pink, both, green, floor) end", "box");
        check("a Delivery's lunchbox is green, blue or pink from the Looks menu, and the drone wears it", is("__box", 1));
        // The crafts (28.11.2026): put together without a pack; taken apart, the pack with what
        // was left in it and the charge taped on go to the pilot. And the loot goes into the lists.
        run("local function drain(t) local it, md = { delta = 1 }, {} it.getFullType = function() return t end it.getModData = function() return md end "
                + "  it.getCurrentUsesFloat = function() return it.delta end it.setUsedDelta = function(_, v) it.delta = v end "
                + "  it.setTooltip = function() end it.setWorldStaticModel = function(_, m) it.floor = m end it.setStaticModel = function() end return it end "
                + "local function list(t) return { size = function() return #t end, get = function(_, i) return t[i + 1] end } end "
                + "local got = {} local inv = { AddItem = function(_, t) local it = drain(t) got[#got + 1] = it return it end } "
                + "local p = { getInventory = function() return inv end } "
                + "local made = drain('Base.VFPVBleatley') local junk = drain('Base.ElectronicsScrap') "
                + "VFPVCraft.assembled({ getAllCreatedItems = function() return list({ made, junk }) end }, p) "
                + "local bare = made:getModData().fpvNoPack == true and VFPVPack.soc(made) == nil and made.floor == 'VFPVBleatleyBareParked' and junk:getModData().fpvNoPack == nil "
                + "local old = drain('Base.VFPVBleatley') old:getModData().fpvSoc = 0.4 old:getModData().fpvCharge = 1 "
                + "VFPVCraft.dismantled({ getAllConsumedItems = function() return list({ old }) end }, p) "
                + "local pack, bomb = got[1], got[2] "
                + "local back = #got == 2 and pack:getFullType() == 'Base.VFPVPack5' and math.abs(VFPVPack.soc(pack) - 0.4) < 1e-9 and bomb:getFullType() == 'Base.PipeBomb' "
                + "got = {} local empty = drain('Base.VFPVTablas') empty:getModData().fpvNoPack = true "
                + "VFPVCraft.dismantled({ getAllConsumedItems = function() return list({ empty }) end }, p) local nothing = #got == 0 "
                + "__craft = (bare and back and nothing) and 1 or 0 if __craft == 0 then print('craft:', bare, back, nothing, made.floor) end", "craft");
        check("a drone put together has no pack, and one taken apart gives back its pack and its charge", is("__craft", 1));
        // Wear goes slower with Maintenance; a repair takes one piece of scrap a go, puts back more
        // with Electricity, never past whole, and teaches Electricity (30.11.2026).
        run("local lv = { M = 10, E = 4 } Perks = { Maintenance = 'M', Electricity = 'E' } local xp = 0 addXp = function(_, perk, n) if perk == 'E' then xp = xp + n end end "
                + "local p = { getPerkLevel = function(_, k) return lv[k] end } "
                + "local cond, md = 90, {} local drone = { getModData = function() return md end, getCondition = function() return cond end, getConditionMax = function() return 100 end, setCondition = function(_, c) cond = c end } "
                + "VFPVCraft.wear(drone, p, 6) local slow = cond == 87 "
                + "local pieces = 2 local piece = { getContainer = function() return { DoRemoveItem = function() pieces = pieces - 1 end } end } "
                + "local driver = nil ItemTag = { SCREWDRIVER = 'screwdriver' } "
                + "p.getInventory = function() return { getFirstTypeRecurse = function(_, t) return t == 'ElectronicsScrap' and pieces > 0 and piece or nil end, "
                + "  getFirstTagEvalRecurse = function(_, tag) return tag == 'screwdriver' and driver or nil end } end "
                + "local dice = ZombRand ZombRand = function() return 99 end cond = 70 local noDriver = not VFPVCraft.repairOnce(p, drone) and cond == 70 and pieces == 2 driver = {} "
                + "local one = VFPVCraft.repairOnce(p, drone) and cond == 84 "
                + "cond = 95 VFPVCraft.repairOnce(p, drone) local capped = cond == 100 and pieces == 0 and xp == 10 "
                + "local none = not VFPVCraft.repairOnce(p, drone) "
                + "pieces = 1 cond = 50 ZombRand = function() return 17 end VFPVCraft.repairOnce(p, drone) local slips = cond == 45 and pieces == 0 "
                + "lv.E = 10 slips = slips and VFPVCraft.slipChance(p) == 0 ZombRand = dice none = none and slips "
                + "local wet = { fpvState = '1;2;3;0.500;0;1;0;0;0;0;0;0;0;0;0', fpvWetAt = 99.5 } local it = { getModData = function() return wet end } "
                + "__wet = VFPVPack.wet(it) == 0.25 and VFPVPack.stateOf(it) == '1;2;3;0.250;0;1;0;0;0;0;0;0;0;0;0' and VFPVPack.stateOf({ getModData = function() return {} end }) == '' and 1 or 0 "
                + "__repair = (slow and noDriver and one and capped and none) and 1 or 0 if __repair == 0 then print('repair:', slow, one, capped, none, cond, pieces, xp) end "
                + "Perks, addXp, ItemTag = nil, nil, nil", "repair");
        check("a wet drone dries in the bag by the hour, and goes up as dry as it says", is("__wet", 1));
        check("Maintenance makes the wear slower, and a piece of scrap repairs more with Electricity, never past whole, and not without a screwdriver", is("__repair", 1));
        run("local was = require require = function() end ProceduralDistributions = { list = { ElectronicStoreMisc = { items = { 'Remote', 20 } }, GarageTools = { items = {} } } }", "loot stubs");
        run(Files.readString(root.resolve("mod/42/media/lua/server/Items/VFPV_Distributions.lua"), StandardCharsets.UTF_8), "VFPV_Distributions");
        run("local shop = ProceduralDistributions.list.ElectronicStoreMisc.items local found = false "
                + "for i = 1, #shop - 1, 2 do if shop[i] == 'Base.VFPVTablas' and shop[i + 1] == VFPVLoot.ElectronicStoreMisc.VFPVTablas then found = true end end "
                + "__loot = (found and shop[1] == 'Remote' and #shop % 2 == 0 and #ProceduralDistributions.list.GarageTools.items > 0) and 1 or 0", "loot");
        check("the drones and their parts go into the game's loot lists, after what is there, two by two", is("__loot", 1));

        // The server's relay (07.12.2026: ten drones at once, and nothing for those far off).
        run("local function man(name, x) return { getUsername = function() return name end, getX = function() return x end, getY = function() return 0 end } end "
                + "local A, B, C, D, E = man('A', 0), man('B', 30), man('C', 100), man('D', 500), man('E', 300) "
                + "getOnlinePlayers = function() local l = { A, B, C, D, E } return { size = function() return #l end, get = function(_, i) return l[i + 1] end } end "
                + "__got = {} sendServerCommand = function(a, b, c, d) local to = d and a:getUsername() or 'all' local args = d or c "
                + "  __got[to] = __got[to] or {} table.insert(__got[to], { cmd = d and c or b, look = args.look, owner = args.owner }) end", "relay stubs");
        run(Files.readString(root.resolve("mod/42/media/lua/server/VFPV_Net_Server.lua"), StandardCharsets.UTF_8), "VFPV_Net_Server");
        run("local S = VFPVNetServer local A = getOnlinePlayers():get(0) local E = getOnlinePlayers():get(4) "
                + "local got = __got local function n(who) return #(got[who] or {}) end "
                + "for i = 1, 10 do S.command('VFPVDrone', 'state', A, { x = 0, y = 0, z = 0, owner = 'evil', pose = '1,0,0,0,0.5', look = 'bleatley,red,,,' }, i * 100) end "
                + "local near, far, none = n('B') == 10, n('C') == 2, n('D') == 0 "
                + "local stamped = got.B[1].owner == 'A' "
                + "local once = got.B[1].look == 'bleatley,red,,,' and got.B[2].look == nil and got.C[1].look == 'bleatley,red,,,' "
                + "S.command('VFPVDrone', 'state', A, { x = 0, y = 0, z = 0 }, 1050) local fast = n('B') == 10 "
                + "S.command('VFPVDrone', 'state', A, { x = 0, y = 0, z = 0, look = 'bleatley,blue,,,' }, 1100) "
                + "local changed = got.B[11].look == 'bleatley,blue,,,' "
                + "S.command('VFPVDrone', 'state', A, { x = 'no', y = 0, z = 0 }, 1300) local junk = n('B') == 11 "
                + "S.command('VFPVDrone', 'state', A, { x = 400, y = 0, z = 0 }, 1350) local tooFar = S.seen.A.x == 0 "
                + "S.command('VFPVDrone', 'state', E, { x = 10, y = 0, z = 0 }, 1300) "
                + "S.command('VFPVDrone', 'state', A, { x = 0, y = 0, z = 0 }, 1400) local fromDrone = n('E') == 1 "
                + "local function own() local k, r = 0, nil for _, g in ipairs(got.A or {}) do if g.owner == 'A' then k, r = k + 1, g end end return k, r end "
                + "local notBack = own() == 0 "
                + "S.command('VFPVDrone', 'state', A, { x = 0, y = 0, z = 0, echo = 1 }, 1500) "
                + "local k, r = own() local echo = k == 1 and r.look == 'bleatley,blue,,,' "
                + "__relay = (near and far and none and stamped and once and fast and changed and junk and tooFar and fromDrone and notBack and echo) and 1 or 0 "
                + "if __relay == 0 then print('relay:', near, far, none, stamped, once, fast, changed, junk, tooFar, fromDrone, notBack, echo, n('B'), n('C'), n('E')) end "
                + "", "relay");
        // Booms on the server: done to the world there, shown to the others near, and only real ones.
        run("local S, A = VFPVNetServer, getOnlinePlayers():get(0) local was = VFPVBoom.world local did = {} local ts, has = VFPVThingServer, true VFPVThingServer = { spend = function() return has end } "
                + "VFPVBoom.world = function(x, y, z, k, who) did[#did + 1] = { k, who } end __got = {} "
                + "local function n(who) return #(__got[who] or {}) end "
                + "S.command('VFPVDrone', 'boom', A, { x = 25, y = 0, z = 0, kind = 1 }, 5000) "
                + "local done = #did == 1 and did[1][1] == 1 and did[1][2] == A and n('B') == 1 and n('C') == 1 and n('D') == 0 and n('A') == 0 "
                + "S.command('VFPVDrone', 'boom', A, { x = 25, y = 0, z = 0, kind = 1 }, 5100) local paced = #did == 1 "
                + "S.command('VFPVDrone', 'boom', A, { x = 25, y = 0, z = 0, kind = 55 }, 5400) local noKind = #did == 1 "
                + "S.command('VFPVDrone', 'boom', A, { x = 300, y = 0, z = 0, kind = 1 }, 5700) local farOff = #did == 1 "
                + "S.command('VFPVDrone', 'boom', A, { x = 25, y = 0, z = 0, kind = 107 }, 6000) local dropped = #did == 2 and did[2][1] == 107 "
                + "S.command('VFPVDrone', 'beep', A, { x = 25, y = 0, z = 0 }, 6300) local beep = #did == 2 and n('B') == 3 "
                + "has = false S.command('VFPVDrone', 'boom', A, { x = 25, y = 0, z = 0, kind = 1 }, 6600) done = done and #did == 2 "
                + "VFPVBoom.world, VFPVThingServer = was, ts "
                + "__srvBoom = (done and paced and noKind and farOff and dropped and beep) and 1 or 0 "
                + "if __srvBoom == 0 then print('srvBoom:', done, paced, noKind, farOff, dropped, beep, #did, n('B')) end "
                + "getOnlinePlayers, sendServerCommand = nil, nil", "server boom");
        check("a boom is done to the world on the server and shown to those near, not too often, not far from its pilot, only kinds there are",
                is("__srvBoom", 1));
        check("a drone is told every time to those near it, now and then to those further, not at all past that, "
                + "from its pilot and no one else, its look once, too fast and not numbers dropped, a pilot near by their own drone, "
                + "and back to the pilot only for the echo, and nothing from a drone further from its pilot than the world goes",
                is("__relay", 1));
        // The bench reads a file again while the game runs (27.11.2026): its hooks are not doubled,
        // and the game's event calls the code that was read last.
        run("__before = #__handlers", "count");
        run(Files.readString(root.resolve("mod/42/media/lua/shared/VFPV_Tape.lua"), StandardCharsets.UTF_8), "VFPV_Tape again");
        run("local was = VFPVTape.inventoryMenu local got VFPVTape.inventoryMenu = function() got = true end "
                + "for _, h in ipairs(__handlers) do if h.name == 'OnFillInventoryObjectContextMenu' then h.fn(0, {}, {}) end end "
                + "VFPVTape.inventoryMenu = was __reread = (#__handlers == __before and got) and 1 or 0", "reread");
        check("a file read again is not hooked in twice, and the newest code answers", is("__reread", 1));
        // Flying on the keyboard the character stays where it is, and walks again after (27.11.2026).
        run("local J, fl, kb = VFPVDroneJ, VFPVDroneJ.flying, VFPVDroneJ.keyboardMode "
                + "local function tick() for _, h in ipairs(__handlers) do if h.name == 'OnTick' then pcall(h.fn) end end end "
                + "J.flying = function() return true end J.keyboardMode = function() return true end tick() "
                + "local held = getPlayer().blocked == true and getPlayer().ignored == true and getPlayer().facing ~= nil and getPlayer().facing[2] == 1 "
                + "J.flying = function() return false end tick() local free = getPlayer().blocked == false "
                + "J.flying, J.keyboardMode = fl, kb __still = (held and free) and 1 or 0", "still");
        check("flying on the keyboard the character does not walk or turn, and walks again after", is("__still", 1));
        run("local n = 0 for _, d in ipairs(ISHotbarAttachDefinition) do if d.type:find('^VFPV_') then n = n + 1 end end __slots = n", "slots");
        run(Files.readString(root.resolve("mod/42/media/lua/client/VFPV_Wear.lua"), StandardCharsets.UTF_8), "VFPV_Wear again");
        run("local n, named = 0, true for _, d in ipairs(ISHotbarAttachDefinition) do if d.type:find('^VFPV_') then n = n + 1 "
                + "named = named and d.name:find('^UI_VFPV_SlotBag: UI_VFPV_Slot_') ~= nil end end __slots2 = (n == __slots and n > 0 and named) and 1 or 0", "slots again");
        check("the backpack's slots are named by the bag and what goes there, and not added twice", is("__slots2", 1));

        // One drone, and the same one: in the bag, in the air, on the floor, in the next session.
        run(String.join("\n",
                "local cellWas, playerWas, instWas, uuid = getCell, getPlayer, instanceItem, getRandomUUID",
                "local made, ids, squares, bag, kept = 0, 0, {}, {}, {}",
                "getRandomUUID = function() ids = ids + 1 return 'id' .. ids end",
                "local function list(t) return { size = function() return #t end, get = function(_, i) return t[i + 1] end } end",
                "local function without(t, x) for i, v in ipairs(t) do if v == x then table.remove(t, i) return end end end",
                "local function newItem(kind) made = made + 1 local it, md = {}, {}",
                "  it.getFullType = function() return kind or 'Base.VFPVBleatley' end it.getModData = function() return md end",
                "  it.getDisplayName = function() return kind or 'Bleatley' end",
                "  it.setName = function(_, n) it.name = n end it.setCustomName = function(_, c) it.custom = c end",
                "  it.setWorldXRotation = function(_, d) it.rx = d end it.setWorldYRotation = function(_, d) it.ry = d end it.setWorldZRotation = function(_, d) it.turn = d end",
                "  it.setWorldItem = function() end it.getAttachedSlot = function() return -1 end",
                "  it.getContainer = function() for _, v in ipairs(bag) do if v == it then return { DoRemoveItem = function(_, x) without(bag, x) end } end end end",
                "  return it end",
                "instanceItem = function(kind) return newItem(kind) end",
                "local function square(x, y, z) local k = x .. ',' .. y .. ',' .. z squares[k] = squares[k] or { on = {},",
                "  getX = function() return x end, getY = function() return y end, getZ = function() return z end,",
                "  getWorldObjects = function(s) return list(s.on) end, removeWorldObject = function(s, o) without(s.on, o) end, transmitRemoveItemFromSquare = function() end,",
                "  AddWorldInventoryItem = function(s, item, dx, dy) s.on[#s.on + 1] = { getItem = function() return item end, getWorldPosX = function() return x + dx end, getWorldPosY = function() return y + dy end } end }",
                "  return squares[k] end",
                "local gone = {}",
                "getCell = function() return { getGridSquare = function(_, x, y, z) if gone[x .. ',' .. y] then return nil end return square(x, y, z) end } end",
                "local p = { getModData = function() return kept end, getX = function() return 10.5 end, getY = function() return 10.5 end, getZ = function() return 0 end, getPlayerNum = function() return 0 end,",
                "  isPrimaryHandItem = function() return false end, isSecondaryHandItem = function() return false end,",
                "  getPrimaryHandItem = function() return nil end, getSecondaryHandItem = function() return nil end, removeFromHands = function() end, setHaloNote = function(_, t) __halo = t end,",
                "  getInventory = function() return { getAllTypeRecurse = function() return list(bag) end, AddItem = function(_, i) bag[#bag + 1] = i end } end }",
                "getPlayer = function() return p end",
                "local J, wasJ = setmetatable({}, { __index = VFPVDroneJ }), VFPVDroneJ",
                "local fly, at, picked, carried, where = false, '', 0, nil, nil",
                "J.flying = function() return fly end J.parkedAt = function() return at end J.state = function() return 'S' .. at end",
                "J.pickedUp = function() picked = picked + 1 at = '' end J.carry = function(s) carried = s at = '' end",
                "J.launch = function() fly = true end J.launchOn = function() fly = true end J.resume = function() fly = true at = '' end J.forget = function() fly = false at = '' end",
                "J.lieAt = function(s) at = string.sub(s, 2) end J.lieHere = function(s, x, y, z) where = x .. ',' .. y .. ',' .. z at = where .. ',0,0,0,0,0' end",
                "VFPVDroneJ = J",
                "local function tick() VFPVDrone.syncParked() VFPVDrone.syncParked() end",
                "local function onFloor() local n = 0 for _, s in pairs(squares) do n = n + #s.on end return n end",
                "local R = {} local function ok(name, v) if not v then R[#R + 1] = name end end",
                // nothing at all
                "VFPVDrone.wake() VFPVDrone.sendUp(p, 0) tick() ok('nothing to fly', not fly and __halo == 'UI_VFPV_NoDrone')",
                // the bag, the air, the floor
                "local mine, other = newItem(), newItem() bag = { mine, other } made = 0",
                "mine:getModData().fpvState = 'old'",
                "VFPVDrone.sendUp(p, 0) tick()",
                "ok('out of the bag', fly and #bag == 1 and bag[1] == other and carried == 'old' and onFloor() == 0)",
                "ok('kept for a crash', kept.fpvAir and kept.fpvAir.fpvId == 'id1')",
                "fly = false at = '12.5,13.5,0,90,10.0,20.0,30.0,0.010' tick()",
                "local s = square(12, 13, 0)",
                "ok('the same one lies there', made == 0 and #s.on == 1 and s.on[1]:getItem() == mine and mine.turn == 20 and mine.rx == 10 and mine.ry == 30)",
                "ok('with what it is', mine:getModData().fpvState == 'S' .. at and not kept.fpvAir and kept.fpvLies.id == 'id1')",
                // up again from there, and down elsewhere
                "VFPVDrone.sendUp(p, 0) tick() ok('up from the floor', fly and onFloor() == 0 and #bag == 1)",
                "fly = false at = '14.5,13.5,0,0,0,0,0,0' tick() ok('still the same', made == 0 and square(14, 13, 0).on[1]:getItem() == mine and onFloor() == 1)",
                // somebody else's drone dropped on the same square is not ours
                "square(14, 13, 0).on[2] = { getItem = function() return other end }",
                "without(square(14, 13, 0).on, square(14, 13, 0).on[1]) bag = { other, mine } tick()",
                "ok('picked up', picked == 1 and at == '' and not kept.fpvLies)",
                "square(14, 13, 0).on = {}",
                "VFPVDrone.sendUp(p, 0) tick() ok('the one flown last', #bag == 1 and bag[1] == other)",
                // the game is left in the air
                "VFPVDrone.wake() ok('it is in the bag', #bag == 2 and bag[2]:getModData().fpvId == 'id1' and not kept.fpvAir) mine = bag[2] made = 0",
                // and on the floor
                "VFPVDrone.sendUp(p, 0) tick() fly = false at = '12.5,13.5,0,90,10.0,20.0,30.0,0.010' tick()",
                "local lay = at VFPVDrone.wake() ok('it lies there after the restart', at == lay) tick() tick()",
                "ok('and once', onFloor() == 1 and made == 0)",
                "VFPVDrone.sendUp(p, 0) tick() ok('and is flown from there', fly and onFloor() == 0 and made == 0)",
                // taken while the game was closed
                "fly = false at = lay tick() square(12, 13, 0).on = {} VFPVDrone.wake() picked = 0 tick() ok('taken meanwhile', picked == 1 and onFloor() == 0 and made == 0)",
                // blown up
                "VFPVDrone.sendUp(p, 0) tick() fly = false at = '' tick() ok('blown up it is gone', not kept.fpvAir and onFloor() == 0 and #bag == 0)",
                // lying about, put there by hand
                "local found = newItem() made = 0 square(11, 12, 0):AddWorldInventoryItem(found, 0.25, 0.5) ",
                "VFPVDrone.sendUp(p, 0) tick() ok('the one lying about', fly and where == '11.25,12.5,0' and onFloor() == 0)",
                "fly = false at = '11.5,12.5,0,0,0,0,0,0' tick() ok('is the one', square(11, 12, 0).on[1]:getItem() == found and made == 0)",
                // connected to where there are no squares
                "gone['11,12'] = true VFPVDrone.sendUp(p, 0) tick() fly = false at = '20.5,20.5,0,0,0,0,0,0' tick()",
                "ok('far off it lands under its own number', #square(20, 20, 0).on == 1 and square(20, 20, 0).on[1]:getItem():getModData().fpvId == found:getModData().fpvId)",
                "gone = {} tick() ok('and is not left behind as well', onFloor() == 1)",
                // the bench
                "made = 0 fly = true at = '' VFPVDebug.bombing = true tick() ok('the bench leaves mine alone', onFloor() == 1)",
                "fly = false at = '30.5,30.5,0,0,0,0,0,0' tick() ok('and puts its own down', onFloor() == 2 and made == 1)",
                // a Tinywhoop on the floor and a 5\" in the bag, picked from the menu (27.11.2026)
                "local build, built = VFPVDebug.build, nil VFPVDebug.build = function(i) built = VFPVDebug.builds[i].key end",
                "local wear = VFPVWear.out VFPVWear.out = function(go) go() end",
                "local whoop, five = newItem('Base.VFPVTablas'), newItem() square(9, 9, 0):AddWorldInventoryItem(whoop, 0.5, 0.5) bag = { five }",
                "local opts = {} local ctx = { addOption = function(_, name, target) opts[#opts + 1] = target end }",
                "VFPVDrone.worldMenu(0, ctx, { { getSquare = function() return square(9, 9, 0) end } }, false)",
                "VFPVDrone.inventoryMenu(0, ctx, { { items = { five } } })",
                "ok('the menus offer the one on the floor and the one in the bag', #opts == 2 and opts[1] == whoop and opts[2] == five)",
                "__halo = nil VFPVDrone.connect(whoop, square(9, 9, 0).on[1], square(9, 9, 0)) tick()",
                "ok('connecting from the menu flies nothing yet, and says so', not fly and at ~= '' and __halo == 'UI_VFPV_Connected')",
                "local radio = {} radio.setTooltip = function(_, t) radio.tip = t end bag[#bag + 1] = radio VFPVDrone.radioTip(p) without(bag, radio)",
                "ok('the transmitter says on its hover what it is connected to, and how far', radio.tip == 'Tooltip_VFPVController UI_VFPV_RadioTo')",
                "VFPVDrone.goOut() tick() ok('picked on the floor, it goes before the bag', fly and where == '9.5,9.5,0' and #bag == 1)",
                "ok('and flies as a Tinywhoop', built == 'UI_VFPV_BuildWhoop')",
                "fly = false at = '9.5,9.5,0,0,0,0,0,0' tick() built = nil",
                "VFPVDrone.flownAs = 'UI_VFPV_BuildStock' VFPVDrone.flyingType = nil VFPVDrone.sendUp(p, 0) tick()",
                "ok('the whoop lying connected goes up as a whoop, and sounds like one', built == 'UI_VFPV_BuildWhoop' and VFPVDrone.flyingType == 'VFPVTablas')",
                "fly = false at = '9.5,9.5,0,0,0,0,0,0' tick() built = nil",
                "p.getPrimaryHandItem = function() return five end p.getSecondaryHandItem = function() return nil end VFPVDrone.goOut() tick() p.getPrimaryHandItem = function() return nil end",
                "ok('the 5\" in the hand goes, and the whoop lying connected stays lying', fly and #bag == 0 and square(9, 9, 0).on[1]:getItem() == whoop)",
                "ok('and is a 5\" again', built == 'UI_VFPV_BuildStock')",
                "fly = false at = '' tick() built = nil bag = { newItem() } VFPVDrone.sendUp(p, 0) tick() ok('a 5\" after a 5\" keeps its build', built == nil)",
                "fly = false at = '' tick()",
                // Java remembers one connected that this side has no note of: the hand still wins (04.12.2026)
                "VFPVDrone.letGo() bag = { five } at = '9.5,9.5,0,0,0,0,0,0' p.getPrimaryHandItem = function() return five end",
                "VFPVDrone.goOut() p.getPrimaryHandItem = function() return nil end",
                "ok('the one in the hand goes even when only Java remembers one connected', fly and #bag == 0)",
                "fly = false at = '' tick()",
                "local a2, b2 = newItem(), newItem() bag = { a2, b2 } VFPVDrone.connect(b2) VFPVDrone.goOut() tick()",
                "ok('connected to one in the bag, X takes that one', fly and #bag == 1 and bag[1] == a2)",
                "fly = false at = '' tick() bag = { a2, b2 } VFPVDrone.connect(b2)",
                "p.getPrimaryHandItem = function() return a2 end p.isPrimaryHandItem = function(_, i) return i == a2 end",
                "VFPVDrone.goOut() tick() p.getPrimaryHandItem = function() return nil end p.isPrimaryHandItem = function() return false end",
                "ok('but one in the hand goes before it', fly and #bag == 1 and bag[1] == b2)",
                "fly = false at = '' tick() bag = {}",
                // the game closed on a Tablas in the air: a Tablas in the bag, worn as it was (23.12.2026)
                "local tab = newItem('Base.VFPVTablas') tab.getCondition = function() return 40 end bag = { tab } VFPVDrone.sendUp(p, 0) tick()",
                "ok('what it is goes with it', kept.fpvAirIs and kept.fpvAirIs.type == 'Base.VFPVTablas' and kept.fpvAirIs.cond == 40)",
                "VFPVDrone.wake() ok('a Tablas comes back a Tablas', #bag == 1 and bag[1]:getFullType() == 'Base.VFPVTablas' and not kept.fpvAirIs)",
                // connected to on a square no longer loaded: it goes up, and lands, as what it is
                "bag = {} at = '' tick() local far = newItem('Base.VFPVTablas') square(51, 52, 0):AddWorldInventoryItem(far, 0.5, 0.5)",
                "VFPVDrone.connect(far, square(51, 52, 0).on[1], square(51, 52, 0)) tick() gone['51,52'] = true",
                "VFPVDrone.flownAs, built = 'UI_VFPV_BuildStock', nil local before = onFloor() VFPVDrone.sendUp(p, 0) tick()",
                "ok('far off it goes up as the whoop it is', fly and built == 'UI_VFPV_BuildWhoop')",
                "local keptMid = kept.fpvStale and not kept.fpvStale.landed fly = false at = '60.5,60.5,0,0,0,0,0,0' tick()",
                "ok('and lands as one', keptMid and square(60, 60, 0).on[1]:getItem():getFullType() == 'Base.VFPVTablas' and square(60, 60, 0).on[1]:getItem():getModData().fpvId == far:getModData().fpvId)",
                "gone = {} tick() ok('with none left where it lay', onFloor() == before)",
                "square(60, 60, 0).on = {} tick() at = '' tick() bag = {}",
                // named for what hangs under it, and plain again without (27.11.2026)
                "local named = newItem() bag = { named } VFPVDrone.sendUp(p, 0) tick() J.loadKind = function() return 4 end",
                "fly = false at = '40.5,40.5,0,0,0,0,0,0' tick() ok('landed with a Molotov it is named for it', named.name ~= nil and named.name ~= 'name of Base.VFPVBleatley' and named.custom == true)",
                "VFPVDrone.sendUp(p, 0) tick() J.loadKind = function() return 0 end",
                "fly = false at = '41.5,40.5,0,0,0,0,0,0' tick() ok('and plain again without', named.name == 'name of Base.VFPVBleatley' and named.custom == false)",
                "VFPVDrone.sendUp(p, 0) tick() fly = false at = '' tick() J.loadKind = nil",
                // a 5\" in the hand goes from the floor (27.11.2026), and a Tinywhoop too (08.12.2026)
                "local up local palm = newItem('Base.VFPVPillBody') bag = { palm } p.isPrimaryHandItem = function(_, i) return i == palm end",
                "J.launchFromHand = function(x, y, z, yaw, u) fly = true up = { x, y, u } end",
                "local whoopHow = VFPVDrone.nextLaunch(p) ok('the whoop in the hand is put down on the floor too', whoopHow and whoopHow.kind == 'place5' and whoopHow.item == palm)",
                "VFPVDrone.sendUp(p, 0) tick() ok('and not off the palm', fly and up == nil)",
                "fly = false at = '' tick() up = nil local held = newItem() bag = { held } p.isPrimaryHandItem = function(_, i) return i == held end",
                "local how = VFPVDrone.nextLaunch(p) local onWas = J.launchOn ok('a 5\" in the hand is put down with the right hand', how and how.kind == 'place5' and how.side == 'R')",
                "VFPVDrone.sendUp(p, 0) tick() ok('a 5\" in the hand goes from the floor', fly and up == nil)",
                "fly = false at = '' tick() bag = { held } local on J.launchOn = function(x, y, z, yaw) fly = true on = { x, y } end",
                "VFPVDrone.sendUp(p, 0, how) tick() ok('and goes up where it was put, ahead of the feet', on and math.abs(on[1] - 10.8) < 1e-9 and math.abs(on[2] - 10.6) < 1e-9)",
                "fly = false at = '' tick() p.isPrimaryHandItem = function() return false end J.launchFromHand = nil J.launchOn = onWas",
                "fly = false at = '' tick() local bagged = newItem('Base.VFPVTablas') bag = { bagged } p.isPrimaryHandItem = function() return false end",
                "local fromBag = VFPVDrone.nextLaunch(p) ok('a whoop in the bag is put down from the hand too', fromBag and fromBag.kind == 'place5' and fromBag.item == bagged)",
                "ok('the last one flown is kept with the save', kept.fpvLast ~= nil)",
                "fly = false at = '' tick() VFPVDrone.want = nil local bare = newItem() bare:getModData().fpvNoPack = true bag = { bare } VFPVDrone.sendUp(p, 0) tick()",
                "ok('without a pack it does not go up', not fly and #bag == 1)",
                "local fed bare:getModData().fpvNoPack = nil bare:getModData().fpvSoc = 0.4 bare:getModData().fpvPackDirty = true J.packTo = function(v) fed = v end",
                "VFPVDrone.sendUp(p, 0) tick() ok('a pack put on goes up with its own charge', fly and fed == 0.4 and not bare:getModData().fpvPackDirty)",
                "fly = false at = '' tick() J.packTo = nil",
                // worn by flying and crashing, and not up again broken (30.11.2026)
                "local broke = newItem() broke.getCondition = function() return 0 end broke.getConditionMax = function() return 100 end bag = { broke } VFPVDrone.sendUp(p, 0) tick()",
                "ok('broken it does not go up', not fly and #bag == 1)",
                "local worn, cond = newItem(), 100 worn.getCondition = function() return cond end worn.getConditionMax = function() return 100 end worn.setCondition = function(_, c) cond = c end bag = { worn }",
                "J.wear = function() return 6.3 end VFPVDrone.sendUp(p, 0) tick() fly = false at = '42.5,40.5,0,0,0,0,0,0' tick() J.wear = nil",
                "ok('a crash and a little flying come off the drone when it lands, and the rest of a point waits', cond == 94 and math.abs(worn:getModData().fpvWear - 0.3) < 1e-9)",
                "VFPVDrone.sendUp(p, 0) tick() fly = false at = '' tick()",
                "VFPVDebug.build, VFPVWear.out = build, wear",
                "__one = table.concat(R, ', ')",
                "VFPVDroneJ, getCell, getPlayer, instanceItem, getRandomUUID = wasJ, cellWas, playerWas, instWas, uuid"),
            "the one drone, from the bag to the air to the floor to the next session");
        check("one drone and the same one everywhere: " + rawget.invoke(env, "__one"), "".equals(rawget.invoke(env, "__one")));

        // The same drone on a server (docs/multiplayer.md, stage 2): the client asks, the server
        // moves the thing. Both run here; what goes between them is copied, as over the wire, and
        // the server sees only the squares it has.
        run(Files.readString(root.resolve("mod/42/media/lua/server/VFPV_Thing_Server.lua"), StandardCharsets.UTF_8), "VFPV_Thing_Server");
        run(String.join("\n",
                "local was = { getCell, getPlayer, instanceItem, getRandomUUID, isClient, sendClientCommand, VFPVDroneJ, ModData }",
                "local store, squares, bag, kept, ids, iid = {}, {}, {}, {}, 0, 0 ModData = { getOrCreate = function(k) store[k] = store[k] or {} return store[k] end }",
                "getRandomUUID = function() ids = ids + 1 return 'id' .. ids end",
                "local function list(t) return { size = function() return #t end, get = function(_, i) return t[i + 1] end } end",
                "local function without(t, x) for i, v in ipairs(t) do if v == x then table.remove(t, i) return end end end",
                "local function newItem(kind) local it, md, cond, custom = {}, {}, 100, false iid = iid + 1 local n = iid",
                "  it.getFullType = function() return kind or 'Base.VFPVBleatley' end it.getModData = function() return md end it.getID = function() return n end",
                "  it.getCondition = function() return cond end it.getConditionMax = function() return 100 end it.setCondition = function(_, c) cond = c end",
                "  it.getName = function() return it.name or 'plain' end it.setName = function(_, x) it.name = x end",
                "  it.isCustomName = function() return custom end it.setCustomName = function(_, c) custom = c end it.getDisplayName = function() return 'drone' end",
                "  it.setWorldXRotation = function(_, d) it.rx = d end it.setWorldYRotation = function(_, d) it.ry = d end it.setWorldZRotation = function(_, d) it.rz = d end",
                "  it.setWorldItem = function() end it.getAttachedSlot = function() return -1 end it.syncItemFields = function() end",
                "  it.setUsedDelta = function(_, v) it.delta = v end it.getCurrentUsesFloat = function() return it.delta or 1 end it.getCurrentUses = function() return 0 end",
                "  it.getContainer = function() for _, v in ipairs(bag) do if v == it then return { DoRemoveItem = function(_, x) without(bag, x) end } end end end",
                "  return it end",
                "instanceItem = function(k) return newItem(k) end",
                "local onServer, dark = false, {}",
                "local function square(x, y, z) local k = x .. ',' .. y .. ',' .. z squares[k] = squares[k] or { on = {},",
                "  getX = function() return x end, getY = function() return y end, getZ = function() return z end,",
                "  getWorldObjects = function(s) return list(s.on) end,",
                "  removeWorldObject = function(s, o) if not onServer then __byHand = true end without(s.on, o) end,",
                "  transmitRemoveItemFromSquare = function(s, o) if not onServer then __byHand = true end without(s.on, o) end,",
                "  AddWorldInventoryItem = function(s, item, dx, dy) if not onServer then __byHand = true end",
                "    s.on[#s.on + 1] = { getItem = function() return item end, getWorldPosX = function() return x + dx end, getWorldPosY = function() return y + dy end } end }",
                "  return squares[k] end",
                "getCell = function() return { getGridSquare = function(_, x, y, z) if onServer and dark[x .. ',' .. y] then return nil end return square(x, y, z) end } end",
                "local function ofType(t) local o = {} for _, v in ipairs(bag) do if v:getFullType() == t then o[#o + 1] = v end end return o end",
                "local inv = { getAllTypeRecurse = function(_, t) return list(ofType(t)) end, AddItem = function(_, i) if type(i) == 'string' then i = newItem(i) end bag[#bag + 1] = i return i end,",
                "  getFirstTypeRecurse = function(_, t) return ofType('Base.' .. t)[1] or ofType(t)[1] end,",
                "  getFirstTagEvalRecurse = function(_, tag) return tag == 'screwdriver' and ofType('Base.Screwdriver')[1] or nil end,",
                "  getItemWithIDRecursiv = function(_, n) for _, v in ipairs(bag) do if v:getID() == n then return v end end end }",
                "local p = { getModData = function() return kept end, getX = function() return 10.5 end, getY = function() return 10.5 end, getZ = function() return 0 end, getPlayerNum = function() return 0 end,",
                "  isPrimaryHandItem = function() return false end, isSecondaryHandItem = function() return false end, getUsername = function() return 'pilot' end,",
                "  getPrimaryHandItem = function() return nil end, getSecondaryHandItem = function() return nil end, removeFromHands = function() end, setHaloNote = function() end,",
                "  getInventory = function() return inv end }",
                "getPlayer = function() return p end",
                "local function copy(v) if type(v) ~= 'table' then return v end local o = {} for k, x in pairs(v) do",
                "  if type(x) == 'table' and x.getFullType then error('an item over the wire') end o[k] = copy(x) end return o end",
                "isClient = function() return not onServer end",
                "sendAddItemToContainer = function() end sendRemoveItemFromContainer = function() end",
                "sendClientCommand = function(m, c, a) onServer = true VFPVThingServer.command(c, p, copy(a)) onServer = false end",
                "local J = setmetatable({}, { __index = was[7] })",
                "local fly, at = false, ''",
                "J.flying = function() return fly end J.parkedAt = function() return at end J.state = function() return 'S' .. at end",
                "J.pickedUp = function() at = '' end J.carry = function() at = '' end J.launch = function() fly = true end",
                "J.resume = function() fly = true at = '' end J.forget = function() fly = false at = '' end",
                "J.lieAt = function(s) at = string.sub(s, 2) end J.lieHere = function(s, x, y, z) at = x .. ',' .. y .. ',' .. z .. ',0,0,0,0,0' end",
                "VFPVDroneJ = J",
                "local B = VFPVThingServer.book()",
                "local function tick() VFPVDrone.syncParked() VFPVDrone.syncParked() end",
                "local function onFloor() local n = 0 for _, s in pairs(squares) do n = n + #s.on end return n end",
                "local R = {} local function ok(name, v) if not v then R[#R + 1] = name end end",
                "local dressWas, dressed = VFPVDrone.dress, {} VFPVDrone.dress = function(i) dressed[i] = true dressWas(i) end",
                "VFPVDrone.wake() __byHand = false",
                "local mine = newItem() bag = { mine } VFPVDrone.sendUp(p, 0) tick()",
                "ok('out of the bag, the server has it in the air', fly and #bag == 0 and B.air.pilot and B.air.pilot.id == 'id1' and B.air.pilot.md.fpvPilot == 'pilot')",
                "mine:setCondition(90) J.packSoc = function() return 0.5 end",
                "fly = false at = '12.5,13.5,0,90,10.0,20.0,30.0,0.010' tick()",
                "local s = square(12, 13, 0) local down = s.on[1] and s.on[1]:getItem()",
                "ok('the server puts it down, its own copy, as it lay', #s.on == 1 and down ~= mine and down:getModData().fpvId == 'id1' and down.rx == 10 and down.rz == 20 and down.ry == 30)",
                "ok('and dressed here, as the model does not come with it', dressed[down])",
                "ok('as the flight left it', down:getCondition() == 90 and down:getModData().fpvSoc == 0.5 and not B.air.pilot and not B.waiting.pilot)",
                "VFPVDrone.sendUp(p, 0) tick() ok('up from the floor, taken off it by the server', fly and onFloor() == 0 and B.air.pilot.id == 'id1')",
                "dark['20,20'] = true fly = false at = '20.5,20.5,0,0,0,0,0,0' tick()",
                "ok('where the server has no square it waits', onFloor() == 0 and B.waiting.pilot ~= nil)",
                "VFPVDrone.sendUp(p, 0) tick() ok('up again before it was ever put down', fly and not B.waiting.pilot and B.air.pilot.id == 'id1')",
                "local function serverTick(now) onServer = true VFPVThingServer.tick(now) onServer = false end",
                "fly = false at = '20.5,20.5,0,0,0,0,0,0' tick() serverTick(5000) ok('still waiting', onFloor() == 0)",
                "dark = {} serverTick(9000) ok('and is put down when the square is there', #square(20, 20, 0).on == 1 and not B.waiting.pilot)",
                "local function land(a) onServer = true VFPVThingServer.command('land', p, a) onServer = false end",
                "local forged = { id = 'evil', type = 'Base.VFPVBleatley', x = 30, y = 30, z = 0, fx = 0, fy = 0, fz = 0, rx = 0, ry = 0, rz = 0, cond = 100 }",
                "land(forged) forged.id = 'id1' forged.type = 'Base.VFPVDelivery7' land(forged)",
                "ok('a drone the pilot never had, or of another kind, is not landed', #square(30, 30, 0).on == 0)",
                "VFPVDrone.sendUp(p, 0) tick() forged.type = 'Base.VFPVBleatley' forged.cond = 100 forged.md = { fpvId = 'other', big = string.rep('a', 5000), kept = 1 } land(forged)",
                "local fm = square(30, 30, 0).on[1] and square(30, 30, 0).on[1]:getItem()",
                "ok('nor mended on the way down', fm and fm:getCondition() == 90)",
                "ok('and only plain small things written on it, under its own number', fm and fm:getModData().kept == 1 and fm:getModData().big == nil and fm:getModData().fpvId == 'id1')",
                "square(30, 30, 0).on = {} fly = true at = '' B.air.pilot = { id = 'id1', type = 'Base.VFPVBleatley', md = { fpvId = 'id1' }, cond = 90 }",
                "kept.fpvAir = { fpvId = 'id1', fpvSoc = 0.25 } VFPVDrone.wake()",
                "ok('left in the air, the server gives it back into the bag, newest as kept, and whose', #bag == 1 and bag[1]:getModData().fpvSoc == 0.25 and bag[1]:getModData().fpvPilot == 'pilot' and not B.air.pilot and not kept.fpvAir)",
                "VFPVDrone.sendUp(p, 0) tick() fly = false at = '' tick() ok('blown up, the server forgets it', not B.air.pilot)",
                "ok('and the client never put or took a thing on a floor itself', not __byHand) VFPVDrone.dress = dressWas",
                // bound to its pilot: another player's lying drone is not taken by chance
                "ok('the one put down knows whose it is', down:getModData().fpvPilot == 'pilot' and fm:getModData().fpvPilot == 'pilot')",
                "local riv = newItem() riv:getModData().fpvId = 'r1' riv:getModData().fpvPilot = 'rival' onServer = true square(11, 11, 0):AddWorldInventoryItem(riv, 0.5, 0.5) onServer = false",
                "VFPVDrone.sendUp(p, 0) tick() ok('a drone of another player is not flown from the floor', not fly and not B.air.pilot and #square(11, 11, 0).on == 1)",
                "onServer = true VFPVThingServer.command('lift', p, { id = 'r1', x = 11, y = 11, z = 0 }) onServer = false",
                "ok('nor taken up by the server if asked for', not B.air.pilot and #square(11, 11, 0).on == 1)",
                "isClient = function() return false end VFPVDrone.sendUp(p, 0) isClient = function() return not onServer end",
                "ok('in single player every drone is the player own', fly) fly = false at = '' square(11, 11, 0).on = {}",
                "riv:getModData().fpvPilot = 'pilot' bag = {} onServer = true square(11, 11, 0):AddWorldInventoryItem(riv, 0.5, 0.5) onServer = false",
                "VFPVDrone.sendUp(p, 0) tick() ok('but one of the pilot is', fly and B.air.pilot and B.air.pilot.id == 'r1') fly = false at = '' tick() square(11, 11, 0).on = {}",
                // the pilot killed in flight: it comes down where it is, not left up there with nobody
                "local downed = 0 J.land = function() downed = downed + 1 end fly = true",
                "VFPVHook.fn['VFPV_Thing.OnPlayerDeath']({}) VFPVHook.fn['VFPV_Thing.OnPlayerDeath'](p) fly = false VFPVHook.fn['VFPV_Thing.OnPlayerDeath'](p)",
                "ok('the pilot killed in flight, it comes down; somebody else, or not flying, nothing', downed == 1)",
                // another player's drone, come over plain: dressed here, once, and again when it changes
                "local nd, dressWas2 = 0, VFPVDrone.dress VFPVDrone.dress = function(i) nd = nd + 1 end",
                "local their = newItem() their:getModData().fpvId = 't1' their:getModData().fpvPilot = 'rival' onServer = true square(12, 12, 0):AddWorldInventoryItem(their, 0.5, 0.5) onServer = false",
                "VFPVDrone.dressNear(100000) local first = nd == 1 their:getModData().fpvPropColor = 'red' VFPVDrone.dressNear(100500) local paced = nd == 1",
                "VFPVDrone.dressNear(101100) local again = nd == 2 VFPVDrone.dressNear(102200) VFPVDrone.dress = dressWas2 square(12, 12, 0).on = {}",
                "ok('another player drone lying near is dressed here, again when it is painted, once a second at most and not again for nothing', first and paced and again and nd == 2)",
                // the pack, a charge and a repair: the server does them to its own copies and says how the drone is now
                "local heard = {} local sendWas, onlineWas, tagWas, xpWas = sendServerCommand, getOnlinePlayers, ItemTag, addXp",
                "ItemTag = { SCREWDRIVER = 'screwdriver' } addXp = function() end p.getPerkLevel = function() return 0 end",
                "getOnlinePlayers = function() return list({ p }) end local sent = {} local sendAddWas = sendAddItemToContainer sendAddItemToContainer = function(_, i) sent[i] = true end",
                "sendServerCommand = function(a, b, c, d) local cmd, args = d and c or b, d or c if cmd == 'drone' then heard[#heard + 1] = args VFPVDrone.told(copy(args)) end end",
                "local function count(t) return #ofType(t) end",
                "local d = newItem() d:getModData().fpvSoc = 0.7 bag = { d }",
                "ISVFPVPack:new(p, d, nil):perform()",
                "local pk = ofType('Base.VFPVPack5')[1]",
                "ok('the pack off a drone in the bag, by the server: one pack, with what was left', count('Base.VFPVPack5') == 1 and sent[pk] and pk.delta == 0.7 and d:getModData().fpvNoPack == true and #heard == 1 and heard[1].iid == d:getID())",
                "VFPVDrone.ask('pack', d, { pack = d:getID() }) ok('only a pack goes on as a pack', d:getModData().fpvNoPack == true and #heard == 1)",
                "VFPVDrone.ask('pack', d) ok('and none comes off a drone that has none', count('Base.VFPVPack5') == 1 and #heard == 1)",
                "ISVFPVPack:new(p, d, pk):perform()",
                "ok('and on again', count('Base.VFPVPack5') == 0 and not d:getModData().fpvNoPack and d:getModData().fpvSoc == 0.7 and #heard == 2)",
                "local f = newItem('Base.VFPVDelivery7') onServer = true square(11, 10, 0):AddWorldInventoryItem(f, 0.5, 0.5) onServer = false",
                "local fo = square(11, 10, 0).on[1] fo.getSquare = function() return square(11, 10, 0) end f.getWorldItem = function() return fo end",
                "local bomb, bomb2 = newItem('Base.PipeBomb'), newItem('Base.PipeBomb') bag[#bag + 1] = bomb",
                "ISVFPVTape:new(p, f, bomb, 1):perform()",
                "ok('a charge into the jaws of one on the floor, by the server, and those near told', f:getModData().fpvCharge == 1 and count('Base.PipeBomb') == 0 and #heard == 3 and heard[3].id == f:getModData().fpvId)",
                "bag[#bag + 1] = bomb2 ISVFPVTape:new(p, f, bomb2, 1):perform() ok('one charge at a time', count('Base.PipeBomb') == 1 and #heard == 3)",
                "without(bag, bomb2) ISVFPVTape:new(p, f, nil, 0):perform()",
                "local back = ofType('Base.PipeBomb')[1] ok('and out again, back in the bag once', (f:getModData().fpvCharge or 0) == 0 and count('Base.PipeBomb') == 1 and sent[back])",
                "onServer = true square(30, 30, 0):AddWorldInventoryItem(newItem('Base.VFPVDelivery7'), 0.5, 0.5) onServer = false",
                "local far = square(30, 30, 0).on[#square(30, 30, 0).on] far.getSquare = function() return square(30, 30, 0) end far:getItem().getWorldItem = function() return far end",
                "ISVFPVTape:new(p, far:getItem(), ofType('Base.PipeBomb')[1], 1):perform()",
                "ok('not to one out of reach', count('Base.PipeBomb') == 1 and #heard == 4)",
                "d:setCondition(50) for _ = 1, 2 do bag[#bag + 1] = newItem('Base.ElectronicsScrap') end bag[#bag + 1] = newItem('Base.Screwdriver')",
                "local again ISTimedActionQueue.addAfter = function() again = true end",
                "ISVFPVRepair:new(p, d):perform() ISTimedActionQueue.addAfter = nil",
                "ok('a go of mending, by the server, one a click', d:getCondition() == 60 and count('Base.ElectronicsScrap') == 1 and #heard == 5 and not again)",
                "local md = d:getModData() md.fpvNoPack = true md.fpvSoc = nil",
                "VFPVDrone.told({ iid = d:getID(), md = { fpvId = md.fpvId, fpvSoc = 0.3 }, cond = 77 })",
                "ok('told how it is, this side makes its copy the same, what is gone gone', md.fpvNoPack == nil and md.fpvSoc == 0.3 and d:getCondition() == 77)",
                "local g = newItem('Base.VFPVDelivery7') onServer = true square(10, 11, 0):AddWorldInventoryItem(g, 0.5, 0.5) onServer = false",
                "onServer = true VFPVThingServer.command('tape', p, { id = 'fresh', type = 'Base.VFPVDelivery7', x = 10, y = 11, z = 0 }) onServer = false",
                "ok('one put down by hand is known by the number the player gave it', g:getModData().fpvId == 'fresh')",
                // a dedicated server reads shared/ and server/ only: no VFPVDrone, no screen
                "local droneWas, serverWas = VFPVDrone, isServer VFPVDrone, isServer = nil, function() return true end",
                "local h, tipped = newItem(), false h:getModData().fpvCharge = 1 h:getModData().fpvSoc = 0.5 h.setTooltip = function() tipped = true end bag = { h }",
                "local okRun = pcall(function() VFPVCraft.dismantled({ getAllConsumedItems = function() return list({ h }) end }, p) VFPVCraft.assembled({ getAllCreatedItems = function() return list({ h }) end }, p) end)",
                "VFPVDrone, isServer = droneWas, serverWas",
                "ok('taken apart on a server, its pack and charge come back without the player side', okRun and not tipped and count('Base.VFPVPack5') == 1 and count('Base.PipeBomb') == 1 and h:getModData().fpvNoPack == true)",
                // paint, and goggles and transmitter swapped, on a server too
                "bag[#bag + 1] = d VFPVLooks.paint(d, 'prop', 'red') ok('painted by the server', d:getModData().fpvPropColor == 'red' and #heard == 6)",
                "VFPVDrone.ask('paint', d, { what = 'prop', color = 'gold' }) VFPVDrone.ask('paint', d, { what = 'body', color = 'blue' })",
                "ok('only paints there are, and a body only on a Delivery', d:getModData().fpvPropColor == 'red' and d:getModData().fpvBodyColor == nil and #heard == 6)",
                "local worn = {} local function wear(it) worn = { { getItem = function() return it end } } end",
                "p.getWornItems = function() return list(worn) end p.removeWornItem = function() worn = {} end p.setWornItem = function(_, _, it) if not onServer then __wornHere = true end wear(it) end",
                "inv.Remove = function(_, i) without(bag, i) end local clothWas, visWas = sendClothing, syncVisuals sendClothing = function() end syncVisuals = function() end",
                "local gog = newItem('Base.VFPVGoggles') gog.getBodyLocation = function() return 'eyes' end bag[#bag + 1] = gog wear(gog)",
                "local instWas2 = instanceItem instanceItem = function(k) local it = newItem(k) it.getBodyLocation = function() return 'eyes' end return it end",
                "VFPVWear.swap(p, 'Base.VFPVGoggles', 'Base.VFPVGogglesDown')",
                "ok('goggles down by the server, once', not __wornHere and count('Base.VFPVGogglesDown') == 1 and count('Base.VFPVGoggles') == 0 and worn[1]:getItem():getFullType() == 'Base.VFPVGogglesDown')",
                "ok('and only into what they are', not VFPVThingServer.swap(p, 'Base.VFPVGogglesDown', 'Base.PipeBomb') and count('Base.VFPVGogglesDown') == 1)",
                "instanceItem, sendClothing, syncVisuals = instWas2, clothWas, visWas",
                // somebody else's in the bag: flown only once re-flashed, which is long, and timed by the server too
                "for _, sq in pairs(squares) do sq.on = {} end local fb = newItem() fb:getModData().fpvId = 'f1' fb:getModData().fpvPilot = 'rival' bag = { fb } local h0, said = #heard, nil",
                "local T, tsWas, haloWas = 0, getTimestampMs, p.setHaloNote getTimestampMs = function() return T end p.setHaloNote = function(_, t) said = t end",
                "VFPVDrone.sendUp(p, 0) tick() ok('a drone of another player in the bag is not flown, and the pilot is told to re-flash it', not fly and #bag == 1 and not B.air.pilot and said == getText('UI_VFPV_FlashFirst'))",
                "onServer = true VFPVThingServer.command('up', p, { id = 'f1', iid = fb:getID() }) onServer = false ok('nor taken up by the server if asked for', not B.air.pilot and #bag == 1)",
                "VFPVDrone.ask('flash', fb) ok('not re-flashed without the long fiddling', fb:getModData().fpvPilot == 'rival')",
                "local fl = ISVFPVFlash:new(p, fb) ok('re-flashing is ten times connecting', fl.maxTime == 10 * VFPVDrone.PAIR_TIME)",
                "__anims, __lootAt = '' ISVFPVPair:new(p, fb):start() local standing = __anims == '' and __lootAt == nil",
                "ISVFPVPair:new(p, fb, nil, square(10, 11, 0)):start()",
                "ok('connected to on the floor, the pilot crouches over it; from the bag, standing', standing and __anims == 'Loot ' and __lootAt == 'Low')",
                "fl:start() T = 10000 fl:perform() ok('nor sooner than the server allows', fb:getModData().fpvPilot == 'rival')",
                "fl:start() T = 40000 fl:perform() ok('then it is the pilot own, and they are told', fb:getModData().fpvPilot == 'pilot' and #heard > h0)",
                "VFPVDrone.sendUp(p, 0) tick() ok('and it flies', fly and B.air.pilot and B.air.pilot.id == 'f1') fly = false at = '' tick()",
                "getTimestampMs, p.setHaloNote = tsWas, haloWas",
                // a boom needs a charge the server saw taped on, and spends it (23.12.2026)
                "local roleWas = p.getRole p.getRole = function() return { hasCapability = function() return false end } end",
                "local function spend(k) onServer = true local r = VFPVThingServer.spend(p, k) onServer = false return r end",
                "for _, sq in pairs(squares) do sq.on = {} end B.air, B.landed, B.waiting, VFPVThingServer.gone = {}, {}, {}, {}",
                "local k = newItem() k:getModData().fpvId = 'k1' bag = { k } ok('no bomb, no boom', not spend(1))",
                "local function up(c) k:getModData().fpvCharge = c bag = { k } onServer = true VFPVThingServer.command('up', p, { id = 'k1', iid = k:getID() }) onServer = false end",
                "up(1) ok('the bomb it went up with goes off, once, and no other kind', not spend(2) and spend(1) and not spend(1))",
                "up(1) onServer = true VFPVThingServer.command('lost', p, {}) onServer = false ok('told of after the drone is gone, too', spend(1) and not spend(1))",
                "local function land(c) onServer = true VFPVThingServer.command('land', p, { id = 'k1', type = k:getFullType(), x = 10.5, y = 12.5, z = 0, fx = 0, fy = 0, fz = 0, rx = 0, ry = 0, rz = 0, md = { fpvCharge = c } }) onServer = false return square(10, 12, 0).on[#square(10, 12, 0).on]:getItem() end",
                "up(1) land(0) ok('let go of and landed before it fell: once', spend(1) and not spend(1))",
                "square(10, 12, 0).on = {} up(1) local lies = land(1) ok('landed with it on and set off there: once, and off the drone', spend(1) and not spend(1) and lies:getModData().fpvCharge == 0)",
                "up(0) ok('a landing does not bring a bomb it never had', land(1):getModData().fpvCharge == 0 and not spend(1))",
                "up(7) ok('an alarm rings as long as it likes and is dropped once', spend(7) and spend(7) and spend(107) and not spend(107)) p.getRole = roleWas",
                "sendAddItemToContainer = sendAddWas",
                "sendServerCommand, getOnlinePlayers, ItemTag, addXp = sendWas, onlineWas, tagWas, xpWas",
                "__mpThing = table.concat(R, ', ')",
                "getCell, getPlayer, instanceItem, getRandomUUID, isClient, sendClientCommand, VFPVDroneJ, ModData = was[1], was[2], was[3], was[4], was[5], was[6], was[7], was[8]"),
            "the drone as a thing on a server");
        check("on a server the client asks and the server takes the drone out of the bag, puts it down, takes it up and gives it back, "
                + "waits for a square it has not got, and lands only the pilot's own; puts a pack and a charge on and off, mends and paints, and says so, and swaps goggles and transmitter, and keeps each drone to its pilot until it is re-flashed, slowly, brings it down when the pilot dies, and dresses the drones of others: " + rawget.invoke(env, "__mpThing"),
                "".equals(rawget.invoke(env, "__mpThing")));

        // The setup window, opened and drawn.
        //
        // This is the screen that once froze the game on F10, and loading the file never showed
        // it: the fault is always in the first frame, reaching for something that is not there.
        // So the window is opened here, every page of it is drawn twice against a real snapshot
        // and real checks, and every button on it is pressed. None of it needs the game.
        run(String.join("\n",
                "VFPVSetup.toggle()",
                "local w = VFPVSetup.instance",
                "if not w then error('the setup window did not open') end",
                "for page = 1, 10 do",
                "  w.page = page",
                "  w:render()",
                "  w:render()",
                "end",
                // The bench, every button of it. These reach into the game - the player, the
                // calendar, the climate - which is exactly why they are pressed here, where the
                // game is a handful of stubs and a mistake costs nothing.
                // The bench, every target on it. These reach into the game - the player, the
                // calendar, the climate - which is exactly why they are pressed here, where the
                // game is a handful of stubs and a mistake costs nothing.
                //
                // Pressing by name rather than calling the handler is the point: a target only
                // exists because the page drew it this frame, so this walks the same path a
                // mouse does and fails when a button is drawn but never registered.
                "local function hit(id)",
                "  if not w:press(id) then error('no target on the screen: ' .. id) end",
                "end",
                // The guide: every topic, round its slides both ways and back where it began.
                // The transmitter's pages are listed only while one of them is open.
                "local function listed(id) for _, h in ipairs(w.hits) do if h.id == id then return true end end return false end",
                "w.page = 7 w:render() local folded = not listed('page2') and listed('headradio')",
                "hit('headradio') w:render() local unfolded = w.page == 1 and listed('page2') and listed('page8')",
                "w.page = 7 w:render() local round = 0",
                "for t = 1, 5 do hit('gtab' .. t) w:render() local n = 0 repeat hit('gnext') w:render() n = n + 1 until w.slide == 1 or n > 9",
                "  hit('gprev') local last = w.slide hit('gnext') if n <= 9 and last == n and w.slide == 1 then round = round + 1 end end",
                "__guide = tostring(folded) .. ' ' .. tostring(unfolded) .. ' ' .. w.topic .. ' ' .. round",
                "w.page = 9 w:render() hit('toRoad') __road = w.page",
                "w.page = 5",
                "w:render()",
                // The bench is on five tabs (05.12.2026, the give tab 18.12): each button is on exactly one, and
                // pressing it means opening that tab first, the way a pilot would.
                "local function onTab(id)",
                "  local found = 0",
                "  for t = 1, 5 do hit('dbg' .. t) w:render() for _, h in ipairs(w.hits) do if h.id == id then found = found + 1 end end end",
                "  if found ~= 1 then error(id .. ' is on ' .. found .. ' debug tabs, not one') end",
                "  for t = 1, 5 do hit('dbg' .. t) w:render() if w:press(id) then w:render() return end end",
                "end",
                "onTab('hit')",
                // Every airframe on the bench, however many there are: a count written out
                // here would quietly stop covering the newest one.
                "for i = 1, #VFPVDebug.builds do onTab('build' .. i) end",
                "for i = 1, 4 do onTab('mark' .. i); onTab('go' .. i) end",
                "for i = 1, 4 do onTab('wx' .. i) end",
                "for _, id in ipairs({ 'pack', 'uncrash', 'park', 'unpark', 'watch', 'watch', 'endless', 'endless', 'bomber' }) do onTab(id) end",
                "for i = 1, 9 do onTab('kind') end; onTab('give')",
                // One drone of each, by its own button, and that one only.
                "local invWas, got = getPlayer().getInventory, {}",
                "getPlayer().getInventory = function() return { AddItem = function(_, t) got[#got + 1] = t end } end",
                "for i = 1, 4 do onTab('droneB' .. i) end",
                // And a click lands on it: the first target under its middle is that button, and
                // it is inside the window (09.12.2026: the 5" never came).
                "__clicks = ''",
                "for t = 1, 5 do hit('dbg' .. t) w:render() for _, h in ipairs(w.hits) do if h.id:find('^drone') then",
                "  local cx, cy = h.x + h.w / 2, h.y + h.h / 2 local first",
                "  for _, r in ipairs(w.hits) do if cx >= r.x and cx < r.x + r.w and cy >= r.y and cy < r.y + r.h then first = r break end end",
                "  if first ~= h or h.y + h.h > w.height or h.x + h.w > w.width then __clicks = __clicks .. h.id .. '>' .. tostring(first and first.id) .. ' ' end",
                "end end end",
                "getPlayer().getInventory = invWas",
                "__drones = table.concat(got, ' ')",
                "onTab('hit')",
                "w.page = 1",
                "w:render()",
                // Escape only reaches a window that asked the game for key events.
                "if not w.wantKeyEvents then error('the window never asked for keys') end",
                // The wizard: not started, started with nothing, and with one of each.
                "w.page = 6",
                "local answer, said = '', {}",
                "local survey, apply, say = VFPVDroneJ.survey, VFPVDroneJ.surveyApply, w.sayRight",
                "VFPVDroneJ.survey = function() return answer end",
                "VFPVDroneJ.surveyApply = function() __applied = true end",
                "w.sayRight = function(self, text, ...) said[text] = true return say(self, text, ...) end",
                "w:render() hit('survey')",
                "if w:press('surveyApply') then error('nothing found and it can be used') end",
                "answer = 'on;' w:render() hit('survey') hit('surveyEnd')",
                "if w:press('surveyApply') then error('nothing found and it can be used') end",
                "answer = 'on;c,5,1,0,7;c,7,1,1,9;b,2,3,0,-1;' said = {} w:render()",
                "__rest = (said[getText('UI_VFPV_WizardDrop')] and said[getText('UI_VFPV_WizardKey')]) and 1 or 0",
                "hit('surveyApply')",
                "__wizard = (__applied and w.page == 1) and 1 or 0",
                "VFPVDroneJ.survey, VFPVDroneJ.surveyApply, w.sayRight = survey, apply, nil",
                "w:render()",
                "w:onKeyRelease(Keyboard.KEY_DELETE)",
                // Ten roles on three tabs: each tab shows its own and none of the others', so the
                // page no longer runs off the bottom of the window (05.12.2026).
                "local bound = 0",
                "for t = 1, 3 do hit('tab' .. t) w:render() for id = 0, 9 do if w:press('bind' .. id) then bound = bound + 1 end end end",
                "if bound ~= 10 then error('the tabs show ' .. bound .. ' bind rows between them, not 10') end",
                "hit('tab1') w:render()",
                "for id = 0, 3 do hit('flip' .. id) end",
                "hit('centre'); hit('ends'); hit('save')",
                "for i = 1, 4 do w:render(); hit('key' .. i) end",
                // Rates (05.12.2026): a name typed and Save, asking before it replaces one;
                // a load cell whose list drops open and takes the press; delete; four kinds; nine
                // numbers each between a minus and a plus. Every press goes to Java.
                "local calls, jw = {}, {}",
                "for _, k in ipairs({ 'rates', 'rateSelect', 'rateType', 'rateStep', 'rateSave', 'rateExists', 'rateRemove', 'rateSet' }) do jw[k] = VFPVDroneJ[k] end",
                "VFPVDroneJ.rates = function() return '1;kiss;Freestyle|Race;1.00,0.70,0.00,667;1.00,0.70,0.00,667;1.00,0.70,0.00,667;1;0.50,0.00,90' end",
                "local function log(name) return function(...) calls[#calls + 1] = name .. '(' .. table.concat({ ... }, ',') .. ')' return true end end",
                "VFPVDroneJ.rateSelect, VFPVDroneJ.rateType, VFPVDroneJ.rateStep = log('select'), log('type'), log('step')",
                "VFPVDroneJ.rateSave, VFPVDroneJ.rateRemove, VFPVDroneJ.rateSet = log('save'), log('remove'), log('set')",
                "VFPVDroneJ.rateExists = function(n) return n == 'Race' end",
                "local ask = w.confirm w.confirm = function(_, text, yes) calls[#calls + 1] = 'ask' yes() end",
                "w.page = 2 w:render()",
                "local first = w:typedName()",
                "hit('rkind2') hit('r11p') hit('r33m')",
                // A number pressed opens for typing (08.12.2026); Enter sends it, comma or % and all.
                "hit('r11n') if not (w.numEdit and w.numEdit.id == 'r11') then error('pressing a number does not open it') end",
                "w:render() w:commitNumber('1,5') hit('t3n')",
                "if w.numTyped ~= '90' then error('the throttle limit opens as ' .. tostring(w.numTyped)) end",
                "w:commitNumber(' 80 %') w:commitNumber('9') w:render()",
                "w:setTypedName('Cine') hit('rsave') w:setTypedName('Race') hit('rsave') w:setTypedName('  ') hit('rsave')",
                "local blank = w.rateNote",
                "if w:press('rpick1') then error('the list is pressable while shut') end",
                "hit('rload') w:render()",
                "if w.hits[1].id ~= 'rpick1' or w.hits[3].id ~= 'rclose' then error('the open list does not take the press first') end",
                "hit('rclose') w:render() hit('rload') w:render() hit('rpick1') hit('rdel')",
                "local r = VFPVSetup.readRates(VFPVDroneJ.rates())",
                "__ratesPage = first .. ' ' .. table.concat(calls, ' ') .. ' | ' .. blank .. ' ' .. tostring(r.dirty) .. ' ' .. tostring(w.rateOpen)",
                "w.confirm = ask for k, f in pairs(jw) do VFPVDroneJ[k] = f end",
                "w.page = 3",
                "w:render(); hit('again'); w:render()",
                // What to fly on, pressed round: any, each one plugged in, the keyboard, any.
                "local seen = {}",
                "for i = 1, 4 do w:render(); hit('device'); seen[i] = VFPVDroneJ.pickedDevice() end",
                "__devices = table.concat(seen, '>')",
                "__gone = VFPVSetup.nextDevice('Unplugged', 'EdgeTX|')",
                // On a server the bench is only for those the server lets teleport (08.12.2026,
                // the closed beta): not in the list, not by its key, not drawn when asked for.
                "local function bench()",
                "  local nav, key, drawn = false, false, false",
                "  w.page = 1 w:render()",
                "  for _, h in ipairs(w.hits) do nav = nav or h.id == 'headbench' end",
                "  local keys = 0 for _, h in ipairs(w.hits) do if h.id:sub(1, 3) == 'key' then keys = keys + 1 end end key = keys == 5",
                "  w:onSection(5) w:render()",
                "  for _, h in ipairs(w.hits) do drawn = drawn or h.id == 'dbg1' end drawn = drawn and w.page == 5",
                "  w.page = 1",
                "  return tostring(nav) .. '/' .. tostring(key) .. '/' .. tostring(drawn)",
                "end",
                "local client, role, cap, can = isClient, getPlayer().getRole, Capability, false",
                "Capability = { TeleportToCoordinates = 'tp' }",
                "isClient = function() return true end",
                "getPlayer().getRole = function() return { hasCapability = function(_, c) return can and c == 'tp' end } end",
                "local player = bench()",
                "can = true",
                "local admin = bench()",
                "isClient, getPlayer().getRole, Capability = client, role, cap",
                "local alone, sand = bench(), SandboxVars SandboxVars = { VFPVDrone = {} } local off = bench()",
                "local debug = getDebug getDebug = function() return true end local dev = bench() getDebug, SandboxVars = debug, sand",
                "__bench = alone .. ' ' .. player .. ' ' .. admin .. ' ' .. off .. ' ' .. dev",
                // The give tab lays out the picked drone's build part by part (18.12.2026):
                // every tab drawn, every drone picked, and the 7"'s parts all there to click.
                "w.page = 5",
                "for tab = 1, 5 do w.debugTab = tab for pick = 1, 4 do w.giveFor = pick w:render() end end",
                "w.debugTab = 1 w.giveFor = 4 w:render()",
                "local raw, made = 0, 0",
                "for _, h in ipairs(w.hits) do if h.id:sub(1, 3) == 'raw' then raw = raw + 1 elseif h.id:sub(1, 4) == 'made' then made = made + 1 end end",
                "hit('pick2') __give = raw .. ' ' .. made .. ' ' .. tostring(w.giveFor)",
                "w.page, w.debugTab, w.giveFor = 1, nil, nil",
                "w:onClose()",
                // And now the same window in a game with no addon attached: Viewpoint not
                // running, nothing to fly, every call answering an empty string. This is the
                // case the pilot asked about, and the one that used to do nothing at all -
                // F10 sat behind "is the addon attached", so in a plain game there was no
                // window and no message saying why.
                "local warm = VFPVDroneJ",
                "VFPVDroneJ = setmetatable({",
                "  ready = function() return false end,",
                "  version = function() return '0.0.cold' end,",
                "}, { __index = function() return function() return '' end end })",
                "VFPVSetup.toggle()",
                "local cold = VFPVSetup.instance",
                "if not cold then error('the window refused to open with no addon') end",
                "for page = 1, 10 do cold.page = page; cold:render(); cold:render() end",
                "cold.page = 1",
                "cold:render()",
                "if not cold:press('bind0') then error('no bind row with no addon') end",
                "if not cold:press('flip0') then error('no reverse box with no addon') end",
                "cold:onCentre(); cold:onEnds(); cold:onSave(); cold:render()",
                "cold:onClose()",
                "VFPVDroneJ = warm",
                "__coldOpened = true",
                "__setupPages = 10",
                "__setupClosed = VFPVSetup.instance == nil"),
            "the setup window: open, draw every page, press every target, close");
        run("local function sq(...) local names = { ... } return { getObjects = function() return { size = function() return #names end, "
                + "get = function(_, i) return { getSprite = function() return names[i + 1] and { getName = function() return names[i + 1] end } end } end } end } end "
                + "__roof = (VFPVDrone.roofTile(sq('floors_exterior_01_1', 'roofs_01_23')) and not VFPVDrone.roofTile(sq('floors_exterior_01_1')) "
                + "and VFPVDrone.roofTile(sq('ceilings_01_0')) "
                + "and not VFPVDrone.roofTile(nil) and not VFPVDrone.roofTile(sq(nil))) and 1 or 0", "roof");
        // A square at x, y holding sprites named by "name:Flag" - the flag the wall stands by.
        run("local function at(x, y, ...) local o = { ... } return { getX = function() return x end, getY = function() return y end, "
                + "getObjects = function() return { size = function() return #o end, get = function(_, i) "
                + "local name, flag = o[i + 1]:match('([^:]+):(.+)') return { getSprite = function() return { getName = function() return name end, "
                + "getProperties = function() return { has = function(_, f) return f == IsoFlagType[flag] end } end } end } end } end } end "
                + "local g, w, gw = 'walls_exterior_roofs_05_70:WallN', 'walls_exterior_01_0:WallN', 'walls_exterior_roofs_05_66:WallW' "
                + "__gable = table.concat({ tostring(VFPVDrone.gableOnly(at(5, 5, g), at(5, 4))), tostring(VFPVDrone.gableOnly(at(5, 4), at(5, 5, g))), "
                + "tostring(VFPVDrone.gableOnly(at(5, 5, w), at(5, 4))), tostring(VFPVDrone.gableOnly(at(5, 5, g, w), at(5, 4))), "
                + "tostring(VFPVDrone.gableOnly(at(5, 5, g), at(4, 5))), tostring(VFPVDrone.gableOnly(at(4, 5), at(5, 5, gw))), "
                + "tostring(VFPVDrone.gableOnly(nil, at(5, 4))) }, ' ')", "gable");
        check("a gable over a roof is not a wall, from either side; a real wall is, and so is the line it shares "
                + "with one; the west side is not the north one, and belongs to the square east of the line: " + rawget.invoke(env, "__gable"),
                "true true false false false true false".equals(rawget.invoke(env, "__gable")));
        run("local was = SandboxVars "
                + "SandboxVars = { VFPVDrone = { Wind = 3, Battery = 2, Rain = 3 } } local w1, d1, r1 = VFPVDrone.serverRules() "
                + "SandboxVars = { VFPVDrone = { Wind = 2, Battery = 3, Rain = 2 } } local w2, d2, r2 = VFPVDrone.serverRules() "
                + "SandboxVars = nil local w3, d3, r3 = VFPVDrone.serverRules() SandboxVars = was "
                + "__rules = table.concat({ w1, d1, r1, w2, d2, r2, w3, d3, r3 }, ' ')", "server rules");
        check("the server's sandbox: no wind and a weak drain, half the wind and a strong one, and with no sandbox as it is: "
                + rawget.invoke(env, "__rules"), "0 0.5 0 0.5 1.5 0.5 1 1 1".equals(rawget.invoke(env, "__rules")));
        check("a roof tile over a square the game calls outside is still a roof, and so is B42's ceiling under one", is("__roof", 1));
        // And it is the drone's ceiling: under a carport, both squares outside, a roof tile over it.
        run("local T, cellWas, ceilWas = VFPVDrone.T(), getCell, VFPVDroneJ.ceiling "
                + "local keep = { T.wx, T.wy, T.wlevel } "
                + "local function sq(outside, roof) return setmetatable({ isOutside = function() return outside end, "
                + "  getObjects = function() return { size = function() return roof and 1 or 0 end, "
                + "  get = function() return { getSprite = function() return { getName = function() return 'roofs_01_1' end } end } end } end }, "
                + "  { __index = function() return function() return false end end }) end "
                + "local function at(roof) getCell = function() return { getGridSquare = function(_, x, y, z) "
                + "  if z == 1 then return sq(true, roof) elseif z == 0 then return sq(true, false) end return nil end } end end "
                + "local got VFPVDroneJ.ceiling = function(c) got = c end "
                + "T.wx, T.wy, T.wlevel = 10.5, 10.5, 0.8 "
                + "at(true) VFPVDrone.pushLevels() local roofed = got "
                + "at(false) VFPVDrone.pushLevels() local open = got "
                + "local floorWas, floor = VFPVDroneJ.floorAt VFPVDroneJ.floorAt = function(f) floor = f end "
                + "T.wlevel = 1.3 at(true) VFPVDrone.pushLevels() local onRoof = floor VFPVDroneJ.floorAt = floorWas "
                + "getCell, VFPVDroneJ.ceiling = cellWas, ceilWas T.wx, T.wy, T.wlevel = keep[1], keep[2], keep[3] "
                + "__carport = tostring(roofed) .. ' ' .. tostring(open) .. ' ' .. tostring(onRoof)", "carport");
        check("under a carport's roof there is a ceiling, under the sky none, and on top of it a floor: " + rawget.invoke(env, "__carport"),
                String.valueOf(rawget.invoke(env, "__carport")).matches("2\\.4\\d* 9999(\\.0)? 2\\.4\\d*"));
        run("__reload = table.concat(VFPVDebug.RELOAD, ' ')", "reload list");
        java.util.List<String> lost = new java.util.ArrayList<>();
        for (String f : ((String) rawget.invoke(env, "__reload")).split(" ")) {
            if (!java.nio.file.Files.isRegularFile(root.resolve("mod/42/media/lua/" + f + ".lua"))) lost.add(f);
        }
        check("every file the bench reads again is where it says, shared ones too" + lost, lost.isEmpty());
        check("a click on each drone button reaches that button: " + rawget.invoke(env, "__clicks"), "".equals(rawget.invoke(env, "__clicks")));
        check("each drone into the bag by its own button: " + rawget.invoke(env, "__drones"),
                "Base.VFPVBleatley Base.VFPVTablas Base.VFPVPillBody Base.VFPVDelivery7".equals(rawget.invoke(env, "__drones")));
        check("the bench is there for an admin and alone when the sandbox or the debug mode says so, never otherwise: " + rawget.invoke(env, "__bench"),
                "true/true/true false/false/false true/true/true false/false/false true/true/true".equals(rawget.invoke(env, "__bench")));
        check("the device button goes round, any, the radio, the gamepad, the keyboard: " + rawget.invoke(env, "__devices"),
                "RADIOMASTER SIM>Xbox Controller>keyboard>".equals(rawget.invoke(env, "__devices")));
        check("and one chosen then unplugged starts the round over", "".equals(rawget.invoke(env, "__gone")));
        Object pages = rawget.invoke(env, "__setupPages");
        check("the setup window drew all ten of its pages twice over",
                pages instanceof Double && ((Double) pages) == 10);
        check("the transmitter's pages fold under their heading, and the guide goes round every topic's slides: " + rawget.invoke(env, "__guide"),
                "true true 5 5".equals(String.valueOf(rawget.invoke(env, "__guide"))));
        check("what is new leads to the road", is("__road", 10));
        check("the bench gives a drone's build part by part, and a card picks the drone: " + rawget.invoke(env, "__give"),
                "15 5 2".equals(rawget.invoke(env, "__give")));
        check("it opens and draws in a game with no addon attached, and closes again",
                Boolean.TRUE.equals(rawget.invoke(env, "__coldOpened")));
        check("the wizard is used only when it has found something, and says what is left without", is("__wizard", 1) && is("__rest", 1));
        check("the rates page saves under the typed name and asks before replacing, loads from a dropdown, deletes, picks the kind, steps the numbers: " + rawget.invoke(env, "__ratesPage"),
                "Race type(1) step(0,0,1) step(2,2,-1) set(0,0,1.5) set(3,2,80) save(Cine) ask save(Race) select(0) remove() | UI_VFPV_RatesNoName true false".equals(rawget.invoke(env, "__ratesPage")));
        check("and closing it let go of the instance",
                Boolean.TRUE.equals(rawget.invoke(env, "__setupClosed")));

        // The goggles, drawn.
        //
        // Loading the file and running the handlers never touched this: the display is drawn by
        // the game's UI, which these stubs do not have, so the richest code in the mod - the
        // horizon, the gauges, the collision view, the aiming marks - had never been executed
        // outside the game. It is also the code that broke before, and broke in the way that
        // leaves nothing on the screen and nothing in the log worth reading.
        run(String.join("\n",
                "local o = VFPVOsd:new()",
                "o:initialise()",
                "o:instantiate()",
                "o.width, o.height = 1920, 1080",
                "VFPVDebug.setHitboxes(true)",
                "o:render()",
                "o:render()",
                "VFPVDebug.setHitboxes(false)",
                "o:render()",
                "local function ask(f, ...) return f and tostring(f(o, ...)) or 'none' end",
                "local raised = false local jo = o.javaObject o.javaObject = { bringToTop = function() raised = true end }",
                "if o.onFocus then o:onFocus(5, 5) else raised = true end o.javaObject = jo",
                "__clicks = ask(o.onMouseDown, 5, 5) .. ' ' .. ask(o.onMouseUp, 5, 5) .. ' ' .. ask(o.onRightMouseDown, 5, 5)"
                        + " .. ' ' .. ask(o.onRightMouseUp, 5, 5) .. ' ' .. ask(o.onMouseWheel, 1) .. (raised and ' raised' or ' stays under')",
                "VFPVDrone.syncParked(); VFPVDrone.syncParked()",
                "__osdDrawn = true"),
            "the goggles: three frames, with the collision view and the aiming marks");

        // What hangs there over the mode: absent, white hung, red live, on nobody's line, and no seconds
        // but a wick's.
        run(String.join("\n",
                "local was, ready, draw = VFPVDroneJ.telemetry, VFPVGlyph.ready, VFPVGlyph.draw",
                "local names, vals = {'" + String.join("','", Drone.fieldNames()) + "'}, {}",
                "for v in string.gmatch(was(), '([^,]+)') do if #vals < #names then table.insert(vals, v) end end",
                "local seen",
                "VFPVGlyph.ready = function() return true end",
                "VFPVGlyph.draw = function(_, text, x, y, size, r, g, b) seen[text] = { y = y, size = size, g = g } end",
                "local function frame(set)",
                "  seen = {}",
                "  local l = {}",
                "  for i, n in ipairs(names) do l[i] = tostring(set[n] or vals[i]) end",
                "  VFPVDroneJ.telemetry = function() return table.concat(l, ',') .. ',ok' end",
                "  local o = VFPVOsd:new() o:initialise() o:instantiate() o.width, o.height = 1920, 1080 o:render()",
                "  return seen",
                "end",
                "local fly = { flying = 1, armed = 1, angle = 0, crashed = 0, armWait = 0, armNear = 0, fuse = -1, lit = 0, eyes = 1 }",
                "local function with(t) local c = {} for k, v in pairs(fly) do c[k] = v end for k, v in pairs(t) do c[k] = v end return frame(c) end",
                "local bare = with({ payload = 0, kind = 0 })",
                "local hung = with({ payload = 1, kind = 1, armWait = 3, armNear = 2 })",
                "local live = with({ payload = 2, kind = 8, fuse = 3 })",
                "local wick = with({ payload = 2, kind = 4, fuse = 9, lit = 1 })",
                "local function over(s, a, b) return s[a] and s[b] and s[a].y + s[a].size <= s[b].y end",
                "local it = 'PIPE BOMB'",
                "local said = 0 for text in pairs(hung) do if not bare[text] then said = said + 1 end end",
                "for text in pairs(live) do if not bare[text] then said = said + 1 end end",
                "__bomb = (bare.ACRO and not bare[it] and hung[it] and live[it] and said == 2",
                "  and hung[it].g > 0.9 and live[it].g < 0.6) and 1 or 0",
                "__rows = (over(hung, it, 'ACRO') and over(wick, 'BURNS 9.0S', it)) and 1 or 0",
                "VFPVDroneJ.telemetry, VFPVGlyph.ready, VFPVGlyph.draw = was, ready, draw"), "bomb");
        check("the Payload over the mode, white hung and red live, and no seconds", is("__bomb", 1));
        check("and none of it is written across the line below", is("__rows", 1));

        // The readings over the drone's picture only, and that picture coming in through a
        // moment of static (05.12.2026: the pilot seen from behind with the whole OSD on).
        run(String.join("\n",
                "local was, ready, draw, clock = VFPVDroneJ.telemetry, VFPVGlyph.ready, VFPVGlyph.draw, getTimestampMs",
                "local names, vals = {'" + String.join("','", Drone.fieldNames()) + "'}, {}",
                "for v in string.gmatch(was(), '([^,]+)') do if #vals < #names then table.insert(vals, v) end end",
                "local now, glyphs, snow = 1000, 0, 0",
                "getTimestampMs = function() return now end",
                "VFPVGlyph.ready = function() return true end",
                "VFPVGlyph.draw = function() glyphs = glyphs + 1 end",
                "local o = VFPVOsd:new() o:initialise() o:instantiate() o.width, o.height = 1920, 1080",
                "o.drawRect = function(_, x, y, w, h, a, r) if r == 0.06 and a > 0 then snow = snow + 1 end end",
                "local function frame(eyes)",
                "  glyphs, snow = 0, 0",
                "  local l = {}",
                "  for i, n in ipairs(names) do l[i] = tostring(n == 'eyes' and eyes or (n == 'flying' and 1) or vals[i]) end",
                "  VFPVDroneJ.telemetry = function() return table.concat(l, ',') .. ',ok' end",
                "  o:render()",
                "  return glyphs, snow",
                "end",
                "local g0, s0 = frame(0)",
                "local gb, sb = frame(2)",
                "local g1, s1 = frame(1)",
                "now = now + VFPVOsd.FEED_MS + 10",
                "local g2, s2 = frame(1)",
                "local g3, s3 = frame(2)",
                "now = now + 3100",
                "local g4, s4 = frame(2)",
                "__feed = g0 .. ' ' .. (s0 > 0 and 'covered' or 'bare') .. ' ' .. gb .. ' ' .. (sb > 0 and 'covered' or 'bare') .. ' ' .. (g1 > 0 and 'on' or 'off') .. ' ' .. (s1 > 0 and 'snow' or 'clear') .. ' ' .. s2 .. ' ' .. (s3 > 0 and 'covered' or 'bare') .. ' ' .. g4 .. ' ' .. s4",
                "VFPVDroneJ.telemetry, VFPVGlyph.ready, VFPVGlyph.draw, getTimestampMs = was, ready, draw, clock"), "feed");
        check("goggles going on: nothing drawn; down: only static until the picture is the drone's, then the readings and static gone in half a second, never covered past three seconds: " + rawget.invoke(env, "__feed"),
                "0 bare 0 covered on snow 0 covered 0 0".equals(rawget.invoke(env, "__feed")));
        // The readings off, to just fly (09.12.2026): no glyph, no line of text, no horizon; the
        // picture still comes in through its static; and the key brings them back.
        run(String.join("\n",
                "local was, ready, draw, clock = VFPVDroneJ.telemetry, VFPVGlyph.ready, VFPVGlyph.draw, getTimestampMs",
                "local names, vals = {'" + String.join("','", Drone.fieldNames()) + "'}, {}",
                "for v in string.gmatch(was(), '([^,]+)') do if #vals < #names then table.insert(vals, v) end end",
                "local now, drawn, snow = 1000, 0, 0",
                "getTimestampMs = function() return now end",
                "VFPVGlyph.ready = function() return true end",
                "VFPVGlyph.draw = function() drawn = drawn + 1 end",
                "local o = VFPVOsd:new() o:initialise() o:instantiate() o.width, o.height = 1920, 1080",
                "o.text = function() drawn = drawn + 1 end",
                "local horizonWas = o.horizon o.horizon = function() drawn = drawn + 1 end",
                "o.drawRect = function(_, x, y, w, h, a, r) if r == 0.06 and a > 0 then snow = snow + 1 end end",
                "local l = {}",
                "for i, n in ipairs(names) do l[i] = tostring((n == 'eyes' or n == 'flying') and 1 or vals[i]) end",
                "VFPVDroneJ.telemetry = function() return table.concat(l, ',') .. ',ok' end",
                "local function frame() drawn, snow = 0, 0 o:render() return drawn, snow end",
                "local off = VFPVDrone.toggleHud()",
                "local d0, s0 = frame()",
                "now = now + VFPVOsd.FEED_MS + 10",
                "local d1 = frame()",
                "local on = not VFPVDrone.toggleHud()",
                "local d2 = frame()",
                "__hud = (off and d0 == 0 and s0 > 0 and d1 == 0 and on and d2 > 0) and 1 or 0",
                "__hudSaid = tostring(off) .. ' ' .. d0 .. ' ' .. s0 .. ' ' .. d1 .. ' ' .. tostring(on) .. ' ' .. d2",
                "VFPVDrone.hudOff = nil",
                "VFPVDroneJ.telemetry, VFPVGlyph.ready, VFPVGlyph.draw, getTimestampMs = was, ready, draw, clock"), "hud");
        check("the HUD key takes every reading off the picture, which still comes in through static, and puts them back: "
                + rawget.invoke(env, "__hudSaid"),
                is("__hud", 1));
        // The time left stays on screen (08.12.2026: "LEFT" counted for ten seconds and went).
        // A pack brought back half used counts only this flight's draw; an emptied pack reads 0:00
        // in red rather than nothing; a draw that falls to almost nothing keeps the last answer.
        run(String.join("\n",
                "local was, ready, draw, clock = VFPVDroneJ.telemetry, VFPVGlyph.ready, VFPVGlyph.draw, getTimestampMs",
                "local names, vals = {'" + String.join("','", Drone.fieldNames()) + "'}, {}",
                "for v in string.gmatch(was(), '([^,]+)') do if #vals < #names then table.insert(vals, v) end end",
                "local now, left = 50000, nil",
                "getTimestampMs = function() return now end",
                "VFPVGlyph.ready = function() return true end",
                "VFPVGlyph.draw = function(_, text) if string.find(text, ' LEFT') then left = text end end",
                "local function frame(set)",
                "  left, now = nil, now + 500",
                "  local l = {}",
                "  for i, n in ipairs(names) do l[i] = tostring(set[n] or vals[i]) end",
                "  VFPVDroneJ.telemetry = function() return table.concat(l, ',') .. ',ok' end",
                "  local o = VFPVOsd:new() o:initialise() o:instantiate() o.width, o.height = 1920, 1080 o:render()",
                "  return left or 'none'",
                "end",
                "local base = { armed = 1, crashed = 0, eyes = 1, thr = 50, amps = 20, armWait = 0, fuse = -1 }",
                "local function with(t) local c = {} for k, v in pairs(base) do c[k] = v end for k, v in pairs(t) do c[k] = v end return frame(c) end",
                "with({ flying = 1, mah = 900, leftMah = 1600, time = 100 })",
                "local first = with({ flying = 1, mah = 1500, leftMah = 1000, time = 5 })",
                "local later = with({ flying = 1, mah = 1667, leftMah = 833, time = 30 })",
                "local empty = with({ flying = 1, mah = 2500, leftMah = 0, time = 40 })",
                "with({ flying = 1, mah = 2500, leftMah = 0, time = 100 })",
                "with({ flying = 1, mah = 0, leftMah = 2500, time = 2 })",
                "local faint = 'none' for i = 1, 100 do faint = with({ flying = 1, amps = 0.1, mah = 0, leftMah = 2500, time = 3 }) end",
                "__left = (first ~= 'none' and 'shown' or 'none') .. ' ' .. later .. ' ' .. empty .. ' ' .. (faint ~= 'none' and 'kept' or 'none')",
                "VFPVDroneJ.telemetry, VFPVGlyph.ready, VFPVGlyph.draw, getTimestampMs = was, ready, draw, clock"), "left");
        check("time left stays on: this flight's draw only, an empty pack is 0:00, a faint draw keeps the last: " + rawget.invoke(env, "__left"),
                "shown 2:29 LEFT 0:00 LEFT kept".equals(rawget.invoke(env, "__left")));
        // The game hands a click to the window under the mouse first and takes anything but false
        // as taken; the OSD covers the screen, so a nil here is a game with no right click.
        check("the OSD lets every click through to the game, and a click does not raise it over the inventory: " + rawget.invoke(env, "__clicks"),
                "false false false false false stays under".equals(rawget.invoke(env, "__clicks")));
        check("the goggles draw a frame outside the game",
                Boolean.TRUE.equals(rawget.invoke(env, "__osdDrawn")));

        Object ran = rawget.invoke(env, "__ran");
        check("ran every handler the mod registered: " + ran,
                ran instanceof Double && ((Double) ran) >= 1);

        // The link fades to the edge of the loaded world, felt on the game's own squares: a world
        // loaded 20 squares east is the 36-square feeler missing, 1 everywhere loaded, the 16 one
        // missing right at the edge (04.12.2026, a link stuck at 25 %).
        run("local p = { getX = function() return 100 end, getY = function() return 50 end }\n"
          + "local function cell(edge) return { getGridSquare = function(_, x) return x < edge and {} or nil end } end\n"
          + "__ahead = VFPVDrone.worldAhead(cell(120), p, 101, 50) .. ' ' .. VFPVDrone.worldAhead(cell(1e9), p, 101, 50)"
          + " .. ' ' .. VFPVDrone.worldAhead(cell(110), p, 101, 50)", "worldAhead");
        Object ahead = rawget.invoke(env, "__ahead");
        check("the link's world edge is felt on the game's squares: " + ahead, "0.5625 1 0.25".equals(String.valueOf(ahead)));

        // Each kind of drone keeps its own camera tilt and lens (04.12.2026): what the 5" was
        // flown with is kept under its kind, and a Tinywhoop going up gets back what it had.
        run("local md = { fpvCamera = { UI_VFPV_BuildWhoop = '35.0,90.0' } }\n"
          + "local p = { getModData = function() return md end }\n"
          + "VFPVDrone.cameraKind = 'UI_VFPV_BuildStock' VFPVDrone.keepCamera(p)\n"
          + "local asked VFPVDroneJ.tweakCamera = function(t, f) asked = t .. ',' .. f end\n"
          + "VFPVDrone.restoreCamera(p, 'UI_VFPV_BuildWhoop') VFPVDroneJ.tweakCamera = nil\n"
          + "__camera = md.fpvCamera.UI_VFPV_BuildStock .. ' ' .. tostring(asked) .. ' ' .. VFPVDrone.cameraKind", "camera");
        Object camera = rawget.invoke(env, "__camera");
        check("each kind of drone keeps its own camera tilt and lens: " + camera,
                "25.0,100.0 10,-10 UI_VFPV_BuildWhoop".equals(String.valueOf(camera)));

        // The transmitter's menu lets go of the drone it is connected to (04.12.2026: a new one
        // meant to go up, the old one stuck far off), and only when one is connected.
        run("local was, flew = __parked, __flying __flying = false VFPVDrone.letGo() __parked = '1,2,0' local opts, forgot = {}, 0\n"
          + "VFPVDroneJ.forget = function() forgot = forgot + 1 end\n"
          + "local ctx = { addOption = function(_, name, _, f) opts[#opts + 1] = { name, f } end }\n"
          + "local radio = { getFullType = function() return 'Base.VFPVController' end }\n"
          + "VFPVDrone.want = 'x' VFPVDrone.inventoryMenu(0, ctx, { radio })\n"
          + "__queued = nil if opts[2] then opts[2][2](getPlayer()) end local before = forgot\n"
          + "if __queued then __queued:perform() end\n"
          + "opts = {} __parked = '' VFPVDrone.inventoryMenu(0, ctx, { radio })\n"
          + "opts[1][2]() local opened = VFPVSetup.instance ~= nil if opened then VFPVSetup.instance:onClose() end\n"
          + "__letGo = #opts .. ' ' .. tostring(opts[1] and opts[1][1]) .. ' ' .. tostring(opened) .. ' ' .. before .. ' ' .. forgot .. ' ' .. tostring(VFPVDrone.want)\n"
          + "VFPVDroneJ.forget = nil __flying = flew __parked = was", "letGo");
        Object letGo = rawget.invoke(env, "__letGo");
        check("the transmitter's menu opens its screen, and lets go of the connected drone after a moment, and not with none: " + letGo,
                "1 UI_VFPV_OpenScreen true 0 1 nil".equals(String.valueOf(letGo)));

        // A key another mod hides from the game still flies the drone, read off the keyboard itself
        // (04.12.2026: Advanced Movement keeps Space, its jump, from the game, and Space never climbed).
        run("local was, up = isKeyDown, nil\n"
          + "isKeyDown = function() return false end\n"
          + "rawset(Keyboard, 'isKeyDown', function(k) return k == Keyboard.KEY_SPACE end)\n"
          + "VFPVDroneJ.keys = function(t) up = t end\n"
          + "VFPVDrone.keyboardSticks()\n"
          + "VFPVDroneJ.keys = nil rawset(Keyboard, 'isKeyDown', function() return false end) isKeyDown = was\n"
          + "__hiddenUp = up", "hiddenKey");
        check("Space flies the drone up even when another mod hides it from the game",
                is("__hiddenUp", 1));

        // X is the game's too: it racks the gun in the hands (23.12.2026).
        run("local p, wasP, core, inst = getPlayer(), getPlayer, getCore, instanceof\n"
          + "local hand, aims, horse, went, landed, rack = nil, false, false, 0, 0, Keyboard.KEY_X\n"
          + "local me = setmetatable({ getPrimaryHandItem = function() return hand end, isAiming = function() return aims end,\n"
          + "  getVariableBoolean = function(_, n) return n == 'HorseRiding' and horse end, setHaloNote = function(_, t) __gunSaid = t end }, { __index = p })\n"
          + "getPlayer = function() return me end instanceof = function(o, c) return o.class == c end\n"
          + "getCore = function() local c = core() local k = c.getKey c.getKey = function(s, id) if id == 'Rack Firearm' then return rack end return k(s, id) end return c end\n"
          + "local out, land, flew, ready, miss = VFPVDrone.goOut, VFPVDroneJ.land, __flying, VFPVDroneJ.ready, VFPVWear.missing\n"
          + "VFPVDrone.goOut = function() went = went + 1 end VFPVDroneJ.land = function() landed = landed + 1 end VFPVWear.missing = function() return nil end\n"
          + "__flying = false local x = VFPVHook.fn['VFPV_OSD.OnKeyPressed'] local r = {}\n"
          + "local function press() local n = went x(Keyboard.KEY_X) r[#r + 1] = went > n and 'up' or '-' end\n"
          + "press() hand = { class = 'HandWeapon', isRanged = function() return true end } press() rack = 0 press() rack = Keyboard.KEY_X\n"
          + "hand = { class = 'HandWeapon', isRanged = function() return false end } press() hand = nil aims = true press() aims = false horse = true press() horse = false\n"
          + "MainScreen = { instance = { getIsVisible = function() return true end } } press() MainScreen = nil press()\n"
          + "hand = { class = 'HandWeapon', isRanged = function() return true end } __flying = true press()\n"
          + "__xkey = table.concat(r, ' ') .. ' ' .. landed\n"
          + "VFPVDrone.goOut, VFPVDroneJ.land, __flying, VFPVDroneJ.ready, VFPVWear.missing = out, land, flew, ready, miss\n"
          + "getPlayer, getCore, instanceof = wasP, core, inst\n", "xKey");
        check("no key of the drone's is one of the game's time speeds, F2 to F6",
                !java.util.regex.Pattern.compile("KEY_F[2-6]\\b").matcher(Files.readString(
                        root.resolve("mod/42/media/lua/client/VFPV_OSD.lua"), StandardCharsets.UTF_8)).find());
        check("X takes off with free hands, a rebound rack or a bat; not with a gun, aiming, riding or in the menu; in the air it lands: "
                + rawget.invoke(env, "__xkey"), "up - up up - - - up - 1".equals(String.valueOf(rawget.invoke(env, "__xkey"))));
        check("a pilot dressed to fly is told once that X is the gun's", "UI_VFPV_GunInHands".equals(rawget.invoke(env, "__gunSaid")));
        // The addon switched off in mid-flight must not leave the character rooted (23.12.2026).
        run("local p, ready, flew, mode = getPlayer(), VFPVDroneJ.ready, __flying, VFPVDroneJ.keyboardMode\n"
          + "VFPVDrone.heldStill = true p.blocked = true VFPVDroneJ.ready = function() return false end\n"
          + "VFPVHook.fn['VFPV_OSD.OnTick']() __rooted = p.blocked and 1 or 0 VFPVDroneJ.ready = ready", "rooted");
        check("with the addon gone in mid-flight the character walks again", is("__rooted", 0));

        // Last, because it puts a pretend crafting game in the globals (02.12.2026).
        run(Files.readString(root.resolve("test").resolve("fpv").resolve("selftest-check.lua"), StandardCharsets.UTF_8), "selftest-check");
        check("the crafts self-test walks every drone from its kit, catches a slow frame, and on a craft that cannot be done skips the rest of that drone only",
                is("__selftest", 1));

        scripts(root.resolve("mod").resolve("42").resolve("media").resolve("scripts"));

        // 04.12.2026, 528 errors: "%1%." breaks the game's formatter (it leaves "%." alone and
        // String.format chokes on it). A percent after an argument is "%1%%", as the game's own.
        java.util.Set<String> bad = new java.util.TreeSet<>();
        for (String lang : new String[] { "EN", "RU" }) {
            Path f = root.resolve("mod/42/media/lua/shared/Translate").resolve(lang).resolve("UI.json");
            for (String l : Files.readAllLines(f, StandardCharsets.UTF_8))
                if (java.util.regex.Pattern.compile("%\\d+%(?!%)").matcher(l).find()) bad.add(lang + ": " + l.trim());
        }
        check("no translation has a bare percent after an argument: " + bad, bad.isEmpty());

        // 04.12.2026, 724 more: what goes into an item's tooltip the game runs through getText a
        // second time, as the hover is drawn, and a "%" there - even "%%", already made "%" - breaks it.
        java.util.Set<String> hover = new java.util.TreeSet<>();
        for (String lang : new String[] { "EN", "RU" }) {
            Path f = root.resolve("mod/42/media/lua/shared/Translate").resolve(lang).resolve("UI.json");
            for (String l : Files.readAllLines(f, StandardCharsets.UTF_8))
                if (l.matches("\\s*\"UI_VFPV_(PackLeft|PackOn|PackNone|ChargeOn)\".*")
                        && java.util.regex.Pattern.compile("%(?!\\d)").matcher(l).find()) hover.add(lang + ": " + l.trim());
        }
        check("no text that goes into an item's tooltip has a percent sign: " + hover, hover.isEmpty());

        // 05.12.2026: a player finds out in the game what a thing is for and what it is made
        // of. Every item but the boards (later) and the magazines (the game lists what they teach)
        // names its own tooltip, and it is there in both languages, with no percent sign.
        java.util.Set<String> untold = new java.util.TreeSet<>();
        String en = Files.readString(root.resolve("mod/42/media/lua/shared/Translate/EN/UI.json"), StandardCharsets.UTF_8);
        String ru = Files.readString(root.resolve("mod/42/media/lua/shared/Translate/RU/UI.json"), StandardCharsets.UTF_8);
        int told = 0;
        for (String f : new String[] { "items", "gear", "parts" }) {
            String text = Files.readString(root.resolve("mod/42/media/scripts/VFPVDrone_" + f + ".txt"), StandardCharsets.UTF_8);
            java.util.regex.Matcher it = java.util.regex.Pattern.compile("(?s)\\n    item (\\w+)\\s*\\{(.*?)\\n    \\}").matcher(text);
            while (it.find()) {
                String name = it.group(1);
                if (name.startsWith("VFPVModule") || name.startsWith("VFPVMagazine")) continue;
                java.util.regex.Matcher tip = java.util.regex.Pattern.compile("Tooltip = (\\w+),").matcher(it.group(2));
                if (!tip.find()) { untold.add(name + " has none"); continue; }
                String key = "\"" + tip.group(1) + "\": \"";
                for (String[] lang : new String[][] { { "EN", en }, { "RU", ru } }) {
                    int at = lang[1].indexOf(key);
                    String line = at < 0 ? "" : lang[1].substring(at, lang[1].indexOf('\n', at));
                    if (at < 0) untold.add(name + " no " + lang[0]);
                    else if (line.substring(key.length()).contains("%")) untold.add(name + " percent " + lang[0]);
                }
                told++;
            }
        }
        check(told + " items each say in the game what they are and what they are made of: " + untold, untold.isEmpty() && told >= 20);

        System.out.println("LuaSmokeTest: " + checks + " checks passed");
    }

    /**
     * The scripts as the game reads them (04.12.2026: the world would not load, "MakeVFPVAntenna
     * item not found"). A "/*" inside a comment, as in "items/*.fbx", leaves the game's comment
     * stripper with the whole header still there, so VFPVDrone_parts.txt was a block called "/* *"
     * rather than module Base and none of its items were Base ones. So: through the game's own
     * parser, every file is modules only, and every Base.FPV thing a script names is an item one
     * of them defines in module Base.
     */
    @SuppressWarnings("unchecked")
    private static void scripts(Path dir) throws Exception {
        Class<?> sp = Class.forName("zombie.scripting.ScriptParser");
        Class<?> block = Class.forName("zombie.scripting.ScriptParser$Block");
        Method strip = sp.getMethod("stripComments", String.class), tokens = sp.getMethod("parseTokens", String.class),
               parse = sp.getMethod("parse", String.class);
        java.lang.reflect.Field type = block.getField("type"), id = block.getField("id"), children = block.getField("children");
        java.util.Set<String> defined = new java.util.TreeSet<>(), notModules = new java.util.TreeSet<>(),
                missing = new java.util.TreeSet<>(), carBatteries = new java.util.TreeSet<>();
        StringBuilder all = new StringBuilder();
        try (var files = Files.list(dir)) {
            for (Path f : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".txt"))::iterator) {
                String seen = (String) strip.invoke(null, Files.readString(f, StandardCharsets.UTF_8));
                all.append(seen).append('\n');
                for (Object t : (java.util.List<Object>) tokens.invoke(null, seen)) {
                    for (Object top : (java.util.List<Object>) children.get(parse.invoke(null, t))) {
                        if (!"module".equals(type.get(top))) { notModules.add(f.getFileName() + ": " + type.get(top)); continue; }
                        if (!"Base".equals(id.get(top))) continue;
                        for (Object o : (java.util.List<Object>) children.get(top)) {
                            if (!"item".equals(type.get(o))) continue;
                            defined.add((String) id.get(o));
                            Object tags = block.getMethod("getValue", String.class).invoke(o, "Tags");
                            if (tags != null && String.valueOf(tags.getClass().getMethod("getValue").invoke(tags)).contains("base:carbattery"))
                                carBatteries.add((String) id.get(o));
                        }
                    }
                }
            }
        }
        check("every script file is modules only to the game's parser, not: " + notModules, notModules.isEmpty());
        var ref = java.util.regex.Pattern.compile("Base\\.(VFPV\\w+)").matcher(all);
        while (ref.find()) if (!defined.contains(ref.group(1))) missing.add(ref.group(1));
        check("every Base.FPV thing the scripts name is an item in module Base, missing: " + missing, missing.isEmpty());
        // 04.12.2026: the packs charge in the game's own car battery charger, which takes what
        // is tagged a car battery - and nothing else of ours is, so no car takes a drone's pack.
        check("the 5\" and Delivery packs, and only they, are car batteries to the game's charger: " + carBatteries,
                carBatteries.equals(java.util.Set.of("VFPVPack5", "VFPVPack7")));
    }

    /**
     * The Java side, as Lua sees it.
     *
     * The telemetry is the real line from the real model, so the display runs against numbers
     * of the right shape and count rather than against nothing. Anything else answers with a
     * function returning zero, which is enough for a file to load and for its own code to run.
     */
    private static boolean is(String name, double want) throws Exception {
        Object v = rawget.invoke(env, name);
        return v instanceof Double && (Double) v == want;
    }

    private static String bridge() {
        // Flying, and saying so in the line too: most of this code does nothing on the
        // ground, and the half that does nothing is not the half that breaks.
        String line = Drone.telemetry().replace("'", " ");
        if (line.startsWith("0,")) line = "1," + line.substring(2);
        // And the picture the drone's own: until it is, the goggles draw nothing at all.
        String[] f = line.split(",", -1);
        f[Drone.fieldNames().indexOf("eyes")] = "1";
        line = String.join(",", f);
        return "__flying = true __parked = '1234.500,5678.250,0,90,10.0,20.0,30.0,0.010'\n"
             + "VFPVDroneJ = setmetatable({\n"
             + "  ready = function() return true end,\n"
             + "  flying = function() return __flying end,\n"
             + "  version = function() return '0.0.test' end,\n"
             + "  telemetry = function() return '" + line + "' end,\n"
             + "  camera = function() return '25,100,-' end,\n"
             + "  channels = function() return '" + Drone.radio.report().replace("'", " ") + "' end,\n"
             // The setup screen reads these three every frame, and all three are parsers: a
             // snapshot of forty-odd keys, a checks list of five fields a line, eight binding
             // triples. Handing the screen a zero here would test nothing at all.
             + "  diagnostics = function() return '" + Diag.snapshot().replace("'", " ") + "' end,\n"
             + "  checks = function() return '" + Diag.checks().replace("'", " ") + "' end,\n"
             + "  bindings = function() return '" + Drone.radio.bindings().replace("'", " ") + "' end,\n"
             + "  binding = function() return -1 end,\n"
             // A drone lying on a floor, so the parking path is walked rather than skipped.
             + "  parkedAt = function() return __parked end,\n"
             + "  pickedUp = function() __parked = '' __picked = (__picked or 0) + 1 end,\n"
             // Two more parsers in the goggles, and both of them walk strings from here: the
             // collision view's shapes and the aiming marks. Answering 0 would have them skip
             // every line and prove nothing.
             + "  debugShapes = function() return "
             + "'1,0.10,0.10,0.20,0.20;2,0.3,0.3,0.4,0.4;5,0.50,0.50,0.60,0.50;' end,\n"
             + "  dropAim = function() return "
             + "'aim=0.512,0.644;fall=1.80;ahead=8.30;target=0.400,0.600;"
             + "load=0.450,0.620;impact=0.455,0.618;miss=2.41;' end,\n"
             // Two panes flown through in one frame: both have to be broken, not only the first.
             + "  smashedPanes = function() if __asked then return '' end __asked = true "
             + "return '10,20,0,2;-11,20,1,0;' end,\n"
             + "  booms = function() local b = __booms or '' __booms = '' return b end,\n"
             + "  payloadName = function() return 'PIPE BOMB' end,\n"
             + "  takeBeep = function() local b = __beep or '' __beep = '' return b end,\n"
             + "  snow = function(d) __snow = d end,\n"
             + "  snowTracks = function() local t = __tracks or '' __tracks = '' return t end,\n"
             + "  blast = function() __blasts = (__blasts or 0) + 1 end,\n"
             + "  takeAsked = function() local a = __asksOut == true __asksOut = false return a end,\n"
             + "  worldFacts = function(_, _, _, _, e) __edges = e end,\n"
             + "  radioStatus = function() return 'no radio' end,\n"
             + "  keyboardMode = function() return true end,\n"
             + "  devices = function() return 'RADIOMASTER SIM|Xbox Controller|' end,\n"
             + "  pickedDevice = function() return __pick or '' end,\n"
             + "  pickDevice = function(p) __pick = p end,\n"
             + "  takeCalibration = function() return '' end,\n"
             + "}, { __index = function() return function() return 0 end end })\n";
    }

    private static void run(String source, String name) throws Exception {
        try {
            Object chunk = loadis.invoke(null, source, name, env);
            call.invoke(thread, chunk, null, null, null);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw new AssertionError(name + " did not load or run: " + e.getCause(),
                                     e.getCause());
        }
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what);
        System.out.println("  ok: " + what);
    }

    private LuaSmokeTest() { }
}
