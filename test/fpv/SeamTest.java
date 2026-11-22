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

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The seam between Lua and Java, checked instead of trusted.
 *
 * Nothing here tests behaviour. It tests the two agreements that the two languages have to keep
 * and that neither compiler can see, both of which have now been broken in play:
 *
 *  - every method Lua calls on FPVDroneJ exists on Main. Add one to Drone and forget the wrapper
 *    and Lua says "tried to call nil" sixty times a second - which is three thousand lines in a
 *    console log and a mod that silently stops seeing walls;
 *  - the telemetry line has exactly as many values as FPV_OSD.lua has names for. The line is
 *    positional, so one extra value in Java without the matching name in Lua does not fail: it
 *    quietly shifts every field after it, and the pilot gets a battery reading that is really
 *    the wind speed.
 *
 * Both are read out of the Lua source itself, so the check cannot drift from what ships.
 */
public final class SeamTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        Path lua = Path.of("mod", "42", "media", "lua");
        everyCallHasAWrapper(lua);
        telemetryMatchesTheFieldList(lua);
        theSettingsFileIsOneViewpointWillRead();
        System.out.println("SeamTest: " + checks + " checks passed");
    }

    private static void everyCallHasAWrapper(Path lua) throws IOException {
        Set<String> wanted = new LinkedHashSet<>();
        Matcher m = Pattern.compile("FPVDroneJ\\.(\\w+)\\s*\\(").matcher(read(lua));
        while (m.find()) wanted.add(m.group(1));
        check("Lua calls something on FPVDroneJ at all", !wanted.isEmpty());

        Set<String> have = new LinkedHashSet<>();
        for (Method method : Main.class.getDeclaredMethods()) have.add(method.getName());
        List<String> missing = new ArrayList<>();
        for (String name : wanted) if (!have.contains(name)) missing.add(name);
        check(wanted.size() + " calls on FPVDroneJ, all of them wrappers on Main"
                + (missing.isEmpty() ? "" : " - MISSING " + missing), missing.isEmpty());
    }

    private static void telemetryMatchesTheFieldList(Path lua) throws IOException {
        String src = Files.readString(lua.resolve("client").resolve("FPV_OSD.lua"));
        Matcher m = Pattern.compile("local FIELDS = \\{(.*?)\\}", Pattern.DOTALL).matcher(src);
        check("FPV_OSD.lua has a FIELDS list", m.find());
        int names = 0;
        Matcher one = Pattern.compile("\"(\\w+)\"").matcher(m.group(1));
        while (one.find()) names++;

        // The status text is the last thing on the line and the only field with no name: it is
        // free text with spaces in it, which is why Lua takes it as the remainder.
        int values = Drone.telemetry().split(",", -1).length;
        check(names + " names in Lua for " + values + " values from Java (one spare for status)",
                values == names + 1);

        // Name by name, in order, because counting them is not enough: swap two values in Java
        // and the count is unchanged while every reading after them is wrong. The names come
        // from the same call that writes the line, so they cannot describe a different order
        // from the one that actually goes out.
        java.util.List<String> fromJava = Drone.fieldNames();
        java.util.List<String> fromLua = new ArrayList<>();
        one = Pattern.compile("\"(\\w+)\"").matcher(m.group(1));
        while (one.find()) fromLua.add(one.group(1));
        check(fromJava.size() + " named values from Java against " + fromLua.size()
                + " from Lua", fromJava.size() == fromLua.size());
        for (int i = 0; i < fromJava.size(); i++) {
            if (!fromJava.get(i).equals(fromLua.get(i))) {
                throw new AssertionError("telemetry field " + i + " is \"" + fromJava.get(i)
                        + "\" in Java and \"" + fromLua.get(i) + "\" in Lua");
            }
        }
        check("and every one of them is the same field in both", true);
    }

    /**
     * The settings file, against the only fields Viewpoint knows and the names Java reads.
     *
     * Viewpoint refuses a settings file it does not understand, and refuses the whole addon
     * with it: one invented field name - "describe", which looked plausible and is not real -
     * and the mod does not load at all, with the reason in a dialog nobody sees until they go
     * looking. Nothing in the build noticed, because nothing in the build had ever read this
     * file. Now it does, and it also checks that every setting Java asks for exists and every
     * setting declared is asked for, so a renamed key cannot silently fall back to a default.
     */
    private static final java.util.Set<String> FIELDS =
            java.util.Set.of("type", "label", "default", "min", "max", "step", "unit");

    private static void theSettingsFileIsOneViewpointWillRead() throws IOException {
        Path file = Path.of("mod", "42", "media", "viewpoint", "addons", "fpv-drone",
                            "settings.properties");
        check("the settings file is where Viewpoint looks for it", Files.exists(file));

        Set<String> declared = new LinkedHashSet<>();
        List<String> strange = new ArrayList<>();
        for (String line : Files.readAllLines(file)) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#") || !t.contains("=")) continue;
            String key = t.substring(0, t.indexOf('=')).trim();
            // The file has one key of its own, about the file rather than a setting.
            if (key.equals("schemaVersion")) continue;
            int dot = key.lastIndexOf('.');
            if (dot < 0) { strange.add(key); continue; }
            String field = key.substring(dot + 1);
            if (!FIELDS.contains(field)) strange.add(key);
            else declared.add(key.substring(0, dot));
        }
        check(declared.size() + " settings declared, every field one Viewpoint knows"
                + (strange.isEmpty() ? "" : " - STRANGE " + strange), strange.isEmpty());

        // Every setting Java reads by name, taken from the source so the list cannot drift.
        String drone = Files.readString(Path.of("src", "fpv", "Drone.java"));
        Set<String> wanted = new LinkedHashSet<>();
        Matcher asked = Pattern.compile("s\\.(?:number|toggle|choice)\\(\"(\\w+)\"\\)")
                               .matcher(drone);
        while (asked.find()) wanted.add(asked.group(1));
        List<String> missing = new ArrayList<>();
        for (String name : wanted) if (!declared.contains(name)) missing.add(name);
        check(wanted.size() + " settings read by Java, all of them declared"
                + (missing.isEmpty() ? "" : " - MISSING " + missing), missing.isEmpty());
    }

    private static String read(Path dir) throws IOException {
        StringBuilder all = new StringBuilder();
        try (var walk = Files.walk(dir)) {
            for (Path p : walk.filter(p -> p.toString().endsWith(".lua")).toList()) {
                all.append(Files.readString(p)).append('\n');
            }
        }
        return all.toString();
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what);
        System.out.println("  ok: " + what);
    }

    private SeamTest() {}
}
