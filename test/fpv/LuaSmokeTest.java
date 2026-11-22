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
        "mod/42/media/lua/client/FPV_Glyphs.lua",
        "mod/42/media/lua/client/FPV_Net.lua",
        "mod/42/media/lua/client/FPV_Sound.lua",
        "mod/42/media/lua/client/FPV_Setup.lua",
        "mod/42/media/lua/client/FPV_OSD.lua",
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

        run(Files.readString(root.resolve("test").resolve("fpv").resolve("lua-stubs.lua")),
            "stubs");
        run(bridge(), "the Java side as Lua sees it");
        check("the stubs and the bridge load", true);

        for (String file : FILES) {
            run(Files.readString(root.resolve(file), StandardCharsets.UTF_8), file);
            check("loads and runs: " + file, true);
        }

        // The entry points the game calls. Everything that has gone wrong went wrong in one of
        // these, on the first frame, because something they reach for was not there.
        Object osd = rawget.invoke(env, "FPVOsd");
        check("the on-screen display is there after loading", osd != null);

        // And now the frame. This is where everything that got through got through: not in
        // loading a file but in the first tick, reaching for something that was not there.
        run(String.join("\n",
                "local n = 0",
                "local list = __handlers or {}",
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

        Object ran = rawget.invoke(env, "__ran");
        check("ran every handler the mod registered: " + ran,
                ran instanceof Double && ((Double) ran) >= 1);

        System.out.println("LuaSmokeTest: " + checks + " checks passed");
    }

    /**
     * The Java side, as Lua sees it.
     *
     * The telemetry is the real line from the real model, so the display runs against numbers
     * of the right shape and count rather than against nothing. Anything else answers with a
     * function returning zero, which is enough for a file to load and for its own code to run.
     */
    private static String bridge() {
        // Flying, and saying so in the line too: most of this code does nothing on the
        // ground, and the half that does nothing is not the half that breaks.
        String line = Drone.telemetry().replace("'", " ");
        if (line.startsWith("0,")) line = "1," + line.substring(2);
        return "FPVDroneJ = setmetatable({\n"
             + "  ready = function() return true end,\n"
             + "  flying = function() return true end,\n"
             + "  version = function() return '0.0.test' end,\n"
             + "  telemetry = function() return '" + line + "' end,\n"
             + "  camera = function() return '25,100,-' end,\n"
             + "  channels = function() return '' end,\n"
             + "  radioStatus = function() return 'no radio' end,\n"
             + "  keyboardMode = function() return true end,\n"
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
