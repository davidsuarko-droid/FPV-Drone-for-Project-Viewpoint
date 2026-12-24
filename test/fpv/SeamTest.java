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

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The seam between Lua and Java, checked instead of trusted.
 *
 * Nothing here tests behaviour. It tests the two agreements that the two languages have to keep
 * and that neither compiler can see, both of which have now been broken in play:
 *
 *  - every method Lua calls on VFPVDroneJ exists on Main. Add one to Drone and forget the wrapper
 *    and Lua says "tried to call nil" sixty times a second - which is three thousand lines in a
 *    console log and a mod that silently stops seeing walls;
 *  - the telemetry line has exactly as many values as VFPV_OSD.lua has names for. The line is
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
        everyLuaNameIsDefinedSomewhere(lua);
        theBitsMeanTheSameOnBothSides(lua);
        gameScripts = args.length > 0 ? Path.of(args[0]) : null;
        everyFileNamedIsThere();
        if (args.length > 0) theGameHasWhatTheBoomsName(Path.of(args[0]), lua);
        if (args.length > 0) theCraftsAndTheLootNameWhatThereIs(Path.of(args[0]), lua);
        everyDefaultMatchesTheCode();
        everyHookTargetIsDeclared();
        sharedFilesAskForWhatTheyUse(lua);
        System.out.println("SeamTest: " + checks + " checks passed");
    }

    /**
     * A hook on a class that addon.properties does not list in hooks.targets is not a hook that
     * fails: Viewpoint refuses the addon whole, and the pilot has no drone at all (0.5.204).
     */
    private static void everyHookTargetIsDeclared() throws Exception {
        String props = Files.readString(Path.of("mod", "42", "media", "viewpoint", "addons", "fpv-drone", "addon.properties"));
        java.util.regex.Matcher t = java.util.regex.Pattern.compile("(?m)^hooks\\.targets=(.*)$").matcher(props);
        java.util.Set<String> listed = new java.util.HashSet<>();
        if (t.find()) for (String c : t.group(1).split(",")) listed.add(c.trim());
        int hooks = 0;
        try (java.util.stream.Stream<Path> all = Files.list(Path.of("src", "fpvaddon"))) {
            for (Path p : all.toList()) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("@Hook\\.\\w+\\(\\s*target\\s*=\\s*\"([^\"]+)\"")
                        .matcher(Files.readString(p));
                while (m.find()) {
                    hooks++;
                    check("hooks.targets in addon.properties lists " + m.group(1), listed.contains(m.group(1)));
                }
            }
        }
        check("and the hooks were found to be checked: " + hooks, hooks > 0);
        check("and hooks is among the permissions", props.matches("(?s).*\\npermissions=[^\\n]*\\bhooks\\b.*"));
    }

    /**
     * The number in the settings file is the number in the code.
     *
     * Every setting is read as `field = clamp(s.number("key"), lo, hi, field)` - and the last
     * argument, the fallback, is the field's own value. So when a key cannot be read at all -
     * an older Viewpoint, a settings page that failed to build, the catch in readSettings - the
     * pilot does not fly the file's default. He flies the code's, and nothing says so.
     *
     * Four of them had drifted apart before anyone looked: thrust to weight said 4 in the file
     * and 9 in the code, the pack 1300 against 2600, the wind 0.8 against 0.3, the link 400 m
     * against 150. The thrust one cost an evening of "the throttle behaves oddly" that no
     * amount of reading the flight model could have explained, because the flight model was
     * right and was simply being handed a different drone.
     *
     * Both halves are read rather than listed: the pairs come out of readSettings itself and
     * the values out of the fields by reflection, so adding a setting puts it under this check
     * without anyone remembering to.
     *
     * Not covered: the handful read without clamp (`expo`, `camAngle`), the toggles, and the
     * channel numbers, which mean "as calibrated" at zero rather than a default at all.
     */
    private static void everyDefaultMatchesTheCode() throws Exception {
        String src = Files.readString(Path.of("src", "fpv", "Drone.java"));
        String body = src.substring(src.indexOf("private static void readSettings"));
        body = body.substring(0, body.indexOf("\n    }\n"));

        Properties file = new Properties();
        try (var in = Files.newInputStream(Path.of("mod", "42", "media", "viewpoint",
                "addons", "fpv-drone", "settings.properties"))) {
            file.load(in);
        }

        Matcher m = Pattern.compile(
                "(\\w+(?:\\.\\w+)?)\\s*=\\s*(?:\\(int\\)\\s*)?clamp\\(s\\.number\\(\"(\\w+)\"\\),"
                + "\\s*([-\\d.]+),\\s*([-\\d.]+)").matcher(body);
        List<String> wrong = new ArrayList<>();
        int seen = 0;
        while (m.find()) {
            String path = m.group(1), key = m.group(2);
            String want = file.getProperty(key + ".default");
            if (want == null) { wrong.add(key + ": no default in the file"); continue; }
            double code = fieldValue(path);
            // Milliohms on the page, ohms in the model - readSettings divides by a thousand.
            if (key.equals("packR")) code *= 1000;
            seen++;
            if (Math.abs(code - Double.parseDouble(want)) > 1e-6) {
                wrong.add(key + ": file " + want + ", code " + code + " (" + path + ")");
            }
            // And the limits, which are the same limit written in two places. Where they
            // differed, a file edited by hand could hold a value the page would never let
            // anyone pick, and nothing would ever say so.
            checkLimit(wrong, key, "min", m.group(3), file, key.equals("packR"));
            checkLimit(wrong, key, "max", m.group(4), file, key.equals("packR"));
        }
        check(seen + " settings read with a fallback, every default the same on both sides"
                + (wrong.isEmpty() ? "" : " - WRONG: " + wrong), wrong.isEmpty() && seen > 15);
    }

    private static void checkLimit(List<String> wrong, String key, String which,
                                   String inCode, Properties file, boolean milli) {
        String want = file.getProperty(key + "." + which);
        if (want == null) return;                       // not every setting states one
        double code = Double.parseDouble(inCode);
        if (milli) code = code;                         // packR is in milliohms on both sides
        if (Math.abs(code - Double.parseDouble(want)) > 1e-6) {
            wrong.add(key + "." + which + ": file " + want + ", code " + inCode);
        }
    }

    /** `quad.twr`, `radio.deadband` or a static of Drone, as a number. */
    private static double fieldValue(String path) throws Exception {
        String[] bit = path.split("\\.");
        Object owner;
        String name;
        if (bit.length == 2) {
            owner = bit[0].equals("quad") ? new Quad() : new Radio();
            name = bit[1];
        } else {
            owner = null;                       // a static of Drone
            name = bit[0];
        }
        java.lang.reflect.Field f = (owner == null ? Drone.class : owner.getClass())
                .getDeclaredField(name);
        f.setAccessible(true);
        return ((Number) f.get(owner)).doubleValue();
    }

    /**
     * A bit set in Lua is the bit WorldRules reads.
     *
     * Lua writes these as bare numbers - `f = f + 8` - because that is all it can write: it
     * cannot see a Java constant. WorldRules reads them as names. Nothing joined the two, and
     * the whole collision system rests on them meaning the same thing. Renumber WINDOW and
     * GONE in WorldRules, which is a one line change that compiles, and Lua goes on setting the
     * old numbers: every window in the world quietly becomes a smashed one, or a brick wall,
     * and the suite stays green.
     *
     * This was found by an audit of the project, not by anything failing - which is the point.
     * It reads the numbers out of the two functions in VFPV_OSD.lua that build these bytes and
     * compares them with the constants, so neither side can be renumbered alone.
     */
    private static void theBitsMeanTheSameOnBothSides(Path lua) throws IOException {
        String src = Files.readString(lua.resolve(Path.of("client", "VFPV_OSD.lua")));

        check("the edge bits Lua sets are the ones WorldRules reads",
                addendsOf(src, "edgeFacts").equals(Set.of(
                        WorldRules.WINDOW, WorldRules.GONE, WorldRules.FRAME,
                        WorldRules.BLOCKED, WorldRules.DOOR_OPEN, WorldRules.HOPPABLE)));

        check("and the square bits as well",
                addendsOf(src, "squareFacts").equals(Set.of(
                        WorldRules.TREE, WorldRules.SOLID, WorldRules.TRANS,
                        WorldRules.SQUARE_WINDOW, WorldRules.RAMP, WorldRules.CHAIR)));
    }

    /**
     * Every model, texture and worn thing the scripts name is there. The game says nothing when one
     * is not: the item is simply not drawn, and it is found by whoever wears it.
     */
    /**
     * The crafts and the loot (DVD 28.11.2026). The game says nothing of a recipe that names an
     * item there is not, or of a loot list there is not: the recipe is never offered, the drone
     * never found. Nor of a recipe with no name in the menu, or a magazine that teaches nothing.
     */
    private static void theCraftsAndTheLootNameWhatThereIs(Path game, Path lua) throws Exception {
        Path media = Path.of("mod", "42", "media");
        Set<String> items = new LinkedHashSet<>(), tags = new LinkedHashSet<>();
        String ours = "";
        try (var all = Files.list(media.resolve("scripts"))) {
            for (Path p : all.toList()) ours += Files.readString(p);
        }
        add(items, ours, "(?m)^\\s*item (\\w+)\\s*$");
        try (var all = Files.walk(game)) {
            for (Path p : all.filter(f -> f.toString().endsWith(".txt")).toList()) {
                String s = new String(Files.readAllBytes(p), java.nio.charset.StandardCharsets.ISO_8859_1);
                add(items, s, "(?m)^\\s*item (\\w+)\\s*$");
                add(tags, s, "tags\\[([\\w:]+)\\]");
            }
        }
        String recipes = Files.readString(media.resolve(Path.of("scripts", "VFPVDrone_recipes.txt")));
        String loot = Files.readString(lua.resolve(Path.of("server", "Items", "VFPV_Distributions.lua")));
        Set<String> named = new LinkedHashSet<>(), wanted = new LinkedHashSet<>(), crafts = new LinkedHashSet<>();
        add(named, recipes, "Base\\.(\\w+)");
        add(named, loot, "\\b(VFPV\\w+) = [\\d.]+");
        add(wanted, recipes, "tags\\[([\\w:]+)\\]");
        add(crafts, recipes, "craftRecipe (\\w+)");
        List<String> gone = new ArrayList<>();
        for (String n : named) if (!items.contains(n)) gone.add(n);
        for (String t : wanted) if (!tags.contains(t)) gone.add("tag " + t);
        check(crafts.size() + " crafts and the loot name " + named.size() + " things the game has" + (gone.isEmpty() ? "" : " - GONE " + gone),
                gone.isEmpty() && crafts.size() >= 20 && named.size() >= 30);
        // Each list the loot goes into is one of the game's.
        String lists = Files.readString(game.resolveSibling("lua").resolve(Path.of("server", "Items", "ProceduralDistributions.lua")));
        Set<String> into = new LinkedHashSet<>(), there = new LinkedHashSet<>();
        add(into, loot, "(?m)^    (\\w+) = \\{");
        add(there, lists, "(?m)^\\t(\\w+) = \\{");
        Set<String> noList = new LinkedHashSet<>(into);
        noList.removeAll(there);
        check(into.size() + " loot lists are the game's own" + (noList.isEmpty() ? "" : " - NO LIST " + noList), noList.isEmpty() && into.size() >= 8);
        // Every craft has a name in the menu, in English and Russian.
        List<String> nameless = new ArrayList<>();
        for (String lang : new String[] { "EN", "RU" }) {
            String t = Files.readString(lua.resolve(Path.of("shared", "Translate", lang, "Recipes.json")));
            for (String c : crafts) if (!t.contains("\"" + c + "\":")) nameless.add(lang + " " + c);
        }
        check("every craft has a name in the menu" + (nameless.isEmpty() ? "" : " - NAMELESS " + nameless), nameless.isEmpty());
        // What the magazine teaches and a drone gives to research are crafts there are, the magazine
        // teaches every craft that has to be learned, and what a craft calls when done is in the mod.
        Set<String> taught = new LinkedHashSet<>(), learned = new LinkedHashSet<>(), locked = new LinkedHashSet<>(), called = new LinkedHashSet<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(LearnedRecipes|Researchablerecipes) = ([\\w;]+),").matcher(ours);
        while (m.find()) {
            taught.addAll(List.of(m.group(2).split(";")));
            if (m.group(1).equals("LearnedRecipes")) learned.addAll(List.of(m.group(2).split(";")));
        }
        add(locked, recipes, "craftRecipe (\\w+)\\s*\\{[^}]*?NeedToBeLearn = true");
        add(called, recipes, "OnCreate = ([\\w.]+),");
        String code = read(lua);
        List<String> wrong = new ArrayList<>();
        for (String c : taught) if (!crafts.contains(c)) wrong.add("taught " + c);
        for (String c : locked) if (!learned.contains(c)) wrong.add("not in the magazine " + c);
        for (String f : called) if (!code.contains("function " + f + "(")) wrong.add("called " + f);
        check("the magazine teaches all " + locked.size() + " crafts to learn, a drone its own, and what a craft calls is there" + (wrong.isEmpty() ? "" : " - " + wrong),
                wrong.isEmpty() && locked.size() >= 15 && called.size() == 2);
        // Things the game uses up a bit at a time go in whole: without ItemCount "4 batteries" was
        // four goes of one battery (DVD 30.11.2026).
        List<String> partly = new ArrayList<>();
        java.util.regex.Matcher in = java.util.regex.Pattern.compile("(?m)^\\s*item \\d+ \\[([^\\]]+)\\](.*)$").matcher(recipes);
        while (in.find()) {
            for (String whole : new String[] { "Base.Battery", "Base.Pills", "Base.PillsAntiDep", "Base.HandTorch", "Base.PenLight", "Base.Bleach" })
                if (List.of(in.group(1).split(";")).contains(whole) && !(in.group(2).contains("ItemCount") && in.group(2).contains("mode:destroy")))
                    partly.add(whole);
        }
        check("batteries, pills, torches and the bleach bottle go in whole" + (partly.isEmpty() ? "" : " - PARTLY " + partly), partly.isEmpty());
        // The Delivery's body is a lunchbox (DVD 05.12.2026): it goes in only emptied, or what is in it is lost.
        java.util.regex.Matcher box = java.util.regex.Pattern.compile("(?m)^\\s*item \\d+ \\[([^\\]]*Lunchbox[^\\]]*)\\](.*)$").matcher(recipes);
        int boxes = 0; boolean empty = true;
        while (box.find()) { boxes++; empty &= box.group(2).contains("IsEmpty"); }
        check("the Delivery's frame takes a lunchbox, and only an empty one", boxes == 1 && empty);
        // The drone pilot (DVD 06.12.2026): knows the whoops, the 5", radio and goggles without a
        // magazine, not the Delivery; registered under the name its script gives it.
        String prof = Files.readString(Path.of("mod", "42", "media", "scripts", "VFPVDrone_profession.txt"));
        java.util.regex.Matcher g = java.util.regex.Pattern.compile("GrantedRecipes = ([^,]+),").matcher(prof);
        List<String> granted = g.find() ? List.of(g.group(1).split(";")) : List.of();
        String reg = Files.readString(Path.of("mod", "42", "media", "registries.lua"));
        check("the drone pilot knows the whoops, the 5\", radio and goggles, not the Delivery, and is registered",
                !granted.isEmpty() && crafts.containsAll(granted)
                && granted.containsAll(List.of("MakeVFPVController", "MakeVFPVGoggles", "AssembleVFPVBleatley", "AssembleVFPVTablas"))
                && !granted.contains("AssembleVFPVDelivery7")
                && reg.contains("\"fpvdrone:dronepilot\"") && prof.contains("CharacterProfession = fpvdrone:dronepilot,"));
        // And has the Electricity to make all of it from the start (DVD 06.12.2026: 3, for the 5").
        java.util.regex.Matcher el = java.util.regex.Pattern.compile("XPBoosts = Electricity=(\\d+),").matcher(prof);
        int has = el.find() ? Integer.parseInt(el.group(1)) : 0, needs = 0;
        for (String r : granted) {
            java.util.regex.Matcher b = java.util.regex.Pattern.compile("(?s)craftRecipe " + r + "\\s*\\{(.*?)\\n    \\}").matcher(recipes);
            java.util.regex.Matcher k = b.find() ? java.util.regex.Pattern.compile("SkillRequired = Electricity:(\\d+)").matcher(b.group(1)) : null;
            if (k != null && k.find()) needs = Math.max(needs, Integer.parseInt(k.group(1)));
        }
        check("the drone pilot's Electricity " + has + " makes all it knows, up to " + needs, has >= needs && needs >= 3 && has < 5);
        // Its own icon, the modeller's (DVD 06.12.2026: "That fits"), named by its path in the mod.
        java.util.regex.Matcher icon = java.util.regex.Pattern.compile("IconPathName = media/([^,]+),").matcher(prof);
        check("the drone pilot has its own icon, and it is there",
                icon.find() && Files.isRegularFile(Path.of("mod", "42", "media").resolve(icon.group(1))));
        // Three steps of Electricity (DVD 30.11.2026): each craft to learn asks a level and comes on
        // its own higher up, and a magazine teaches no craft above its own step.
        Map<String, Integer> asks = new HashMap<>();
        List<String> steps = new ArrayList<>();
        java.util.regex.Matcher r = java.util.regex.Pattern.compile("(?s)craftRecipe (\\w+)\\s*\\{(.*?)\\n    \\}").matcher(recipes);
        while (r.find()) {
            String body = r.group(2);
            if (!body.contains("NeedToBeLearn = true")) continue;
            java.util.regex.Matcher need = java.util.regex.Pattern.compile("SkillRequired = Electricity:(\\d+)").matcher(body);
            java.util.regex.Matcher self = java.util.regex.Pattern.compile("AutoLearnAny = Electricity:(\\d+)").matcher(body);
            if (!need.find() || !self.find() || Integer.parseInt(self.group(1)) <= Integer.parseInt(need.group(1))) { steps.add("levels " + r.group(1)); continue; }
            asks.put(r.group(1), Integer.parseInt(need.group(1)));
        }
        Map<String, Integer> top = Map.of("VFPVMagazine", 1, "VFPVMagazineAdvanced", 3, "VFPVMagazineSecret", 5);
        for (Map.Entry<String, Integer> mag : top.entrySet()) {
            java.util.regex.Matcher t = java.util.regex.Pattern.compile("(?s)item " + mag.getKey() + "\\s*\\{[^}]*?LearnedRecipes = ([\\w;]+),").matcher(ours);
            if (!t.find()) { steps.add("no magazine " + mag.getKey()); continue; }
            for (String c : t.group(1).split(";")) if (asks.getOrDefault(c, 99) > mag.getValue()) steps.add(mag.getKey() + " teaches " + c);
        }
        check(asks.size() + " crafts ask a level and come on their own higher up, no magazine above its step" + (steps.isEmpty() ? "" : " - " + steps),
                steps.isEmpty() && asks.size() >= 15);
        // The bench's kits hand out things there are.
        String craft = Files.readString(lua.resolve(Path.of("shared", "VFPV_Craft.lua")));
        Set<String> kit = new LinkedHashSet<>();
        add(kit, craft.substring(craft.indexOf("VFPVCraft.KITS = {"), craft.indexOf("function VFPVCraft.giveKit")), "\"(\\w+)\"");
        List<String> noSuch = new ArrayList<>();
        for (String k : kit) if (!items.contains(k)) noSuch.add(k);
        check(kit.size() + " things the crafting kits hand out are there" + (noSuch.isEmpty() ? "" : " - NO SUCH " + noSuch), noSuch.isEmpty() && kit.size() >= 20);
    }

    /** An alarm rang for nobody: there is no sound by that name, and the game does not say so. */
    private static void theGameHasWhatTheBoomsName(Path scripts, Path lua) throws Exception {
        String boom = Files.readString(lua.resolve(Path.of("shared", "VFPV_Boom.lua")));
        Set<String> items = new LinkedHashSet<>(), rings = new LinkedHashSet<>(), has = new LinkedHashSet<>();
        add(items, boom, "item = \"Base\\.(\\w+)\"");
        add(items, boom, "thing = \"Base\\.(\\w+)\"");
        add(rings, boom, "ring = \"(\\w+)\"");
        try (var all = Files.walk(scripts)) {
            for (Path p : all.filter(f -> f.toString().endsWith(".txt")).toList()) {
                String s = new String(Files.readAllBytes(p), java.nio.charset.StandardCharsets.ISO_8859_1);
                add(has, s, "(?m)^\\s*item (\\w+)\\s*$");
                add(has, s, "(?m)^\\s*sound (\\w+)\\s*$");
            }
        }
        Set<String> gone = new LinkedHashSet<>(items);
        gone.addAll(rings);
        gone.removeAll(has);
        check(items.size() + " things and " + rings.size() + " alarms are the game's own" + (gone.isEmpty() ? "" : " - GONE " + gone),
                gone.isEmpty() && items.size() >= 7 && rings.size() >= 2);
    }

    /** The game's own scripts, when the build hands them over: a model of the game's may be named. */
    private static Path gameScripts;

    private static void everyFileNamedIsThere() throws IOException {
        Path media = Path.of("mod", "42", "media");
        Set<String> have = new LinkedHashSet<>();
        try (var all = Files.walk(media)) {
            all.forEach(p -> have.add(media.relativize(p).toString().replace('\\', '/').toLowerCase()));
        }
        String scripts = "";
        try (var all = Files.list(media.resolve("scripts"))) {
            for (Path p : all.toList()) scripts += Files.readString(p);
        }
        Set<String> models = new LinkedHashSet<>(), items = new LinkedHashSet<>();
        add(models, scripts, "\\bmodel (\\w+)");
        add(items, scripts, "\\bitem (\\w+)");
        // A model of the game's own, named rather than shipped (none now: the charger got its own; kept for
        // the next stand-in).
        Path theirs = gameScripts == null ? null : gameScripts.resolve(Path.of("generated", "models_items.txt"));
        if (theirs != null && Files.exists(theirs)) add(models, Files.readString(theirs), "\\bmodel (\\w+)");
        List<String> missing = new ArrayList<>();
        int seen = 0;
        for (String[] kind : new String[][] { { "mesh = ([^,\s]+),", "models_x/", ".fbx" }, { "texture = ([^,\s]+),", "textures/", ".png" } }) {
            Set<String> named = new LinkedHashSet<>();
            add(named, scripts, kind[0]);
            for (String n : named) { seen++; if (!have.contains((kind[1] + n + kind[2]).toLowerCase())) missing.add(n); }
        }
        Set<String> used = new LinkedHashSet<>();
        add(used, scripts, "StaticModel = (\\w+)");
        add(used, Files.readString(media.resolve(Path.of("lua", "shared", "VFPV_BackData.lua"))), "model = \"(\\w+)\"");
        for (String n : used) { seen++; if (!models.contains(n)) missing.add("model " + n); }
        Set<String> worn = new LinkedHashSet<>();
        add(worn, scripts, "ClothingItem = (\\w+)");
        for (String n : worn) {
            String file = "clothing/clothingItems/" + n + ".xml";
            seen++;
            if (!have.contains(file.toLowerCase())) { missing.add(file); continue; }
            Set<String> drawn = new LinkedHashSet<>();
            add(drawn, Files.readString(media.resolve(file)), "Model>media.([^<]+)<");
            for (String d : drawn) { seen++; if (!have.contains(d.replace('\\', '/').toLowerCase())) missing.add(d); }
        }
        Set<String> lua = new LinkedHashSet<>();
        add(lua, read(Path.of("mod", "42", "media", "lua")), "Base\\.(VFPV\\w+)");
        for (String n : lua) { seen++; if (!items.contains(n) && !n.startsWith("VFPVBack") ) missing.add("item " + n); }
        Set<String> sounds = new LinkedHashSet<>(), clips = new LinkedHashSet<>(), played = new LinkedHashSet<>();
        add(sounds, scripts, "\\bsound (\\w+)");
        add(clips, scripts, "file = media/([^,\\s]+),");
        for (String n : clips) { seen++; if (!have.contains(n.toLowerCase())) missing.add(n); }
        add(played, Files.readString(media.resolve(Path.of("lua", "client", "VFPV_Sound.lua"))), "\"(VFPVDrone\\w+)\"");
        for (String n : played) { seen++; if (!sounds.contains(n)) missing.add("sound " + n); }
        // The game loads no animation without a mesh, a material and bones: tools/anim_mesh.py.
        List<String> bare = new ArrayList<>();
        int anims = 0;
        try (var all = Files.list(media.resolve(Path.of("anims_X", "Bob", "FPV")))) {
            for (Path p : all.toList()) {
                String x = Files.readString(p);
                anims++;
                if (!x.contains("Material ") || !x.contains("SkinWeights {")) bare.add(p.getFileName().toString());
            }
        }
        check(anims + " animations have the mesh the game asks for" + (bare.isEmpty() ? "" : " - BARE " + bare), bare.isEmpty() && anims >= 32);   // 32 since lying down went (DVD 27.11.2026)
        // The Looks menu's colours (DVD 28.11.2026): VFPVDrone.dress and VFPV_Wear ask for <model>_p<prop>_m<motor>,
        // tools/looks.py writes them; every drone model and every one on a bag, in all 49.
        String thing = Files.readString(media.resolve(Path.of("lua", "client", "VFPV_Thing.lua")));
        Set<String> drones = new LinkedHashSet<>(), painted = new LinkedHashSet<>();
        add(drones, thing.substring(thing.indexOf("local LOOKS"), thing.indexOf("function VFPVDrone.look")), "= \"(VFPV\\w+)\"");
        for (String d : drones) { painted.add(d + "Parked"); painted.add(d + "Held"); }
        add(painted, Files.readString(media.resolve(Path.of("lua", "shared", "VFPV_BackData.lua"))), "model = \"(\\w+)\"");
        String[] colours = { "black", "grey", "white", "blue", "green", "red", "orange" };
        int tails = 0;
        for (String n : painted)
            for (String p : colours)
                for (String m : colours) { tails++; if (!models.contains(n + "_p" + p + "_m" + m)) missing.add("model " + n + "_p" + p + "_m" + m); }
        seen += tails;
        check(drones.size() + " drones and " + (painted.size() - 2 * drones.size()) + " on bags in all 49 colours", drones.size() >= 9 && tails > 1000);
        // A Delivery in a blue or pink lunchbox (DVD 06.12.2026): <model>_b<body>, then the 49 again.
        int boxes = 0;
        for (String d : drones) {
            if (!d.startsWith("VFPVDelivery7")) continue;
            for (String where : new String[] { "Parked", "Held" })
                for (String b : new String[] { "_bblue", "_bpink" }) {
                    String n = d + where + b;
                    boxes++;
                    if (!models.contains(n)) missing.add("model " + n);
                    for (String p : colours)
                        for (String m : colours) if (!models.contains(n + "_p" + p + "_m" + m)) missing.add("model " + n + "_p" + p + "_m" + m);
                }
        }
        seen += boxes;
        check(boxes + " Delivery models in a blue and a pink lunchbox, and in all 49 colours each", boxes == 12);
        check(seen + " models, textures, worn things and items are named and all there"
                + (missing.isEmpty() ? "" : " - MISSING " + missing), missing.isEmpty() && seen > 60);
    }

    /** Every `f = f + N` inside one Lua function, as numbers. */
    private static Set<Integer> addendsOf(String src, String function) {
        int from = src.indexOf("function " + function + "(");
        check("VFPV_OSD.lua still has " + function, from >= 0);
        if (from < 0) return Set.of();
        // To the next top level `end` of that function: it is the first line that is exactly
        // "end", because everything inside it is indented.
        int to = src.indexOf("\nend", from);
        if (to < 0) to = src.length();
        Set<Integer> out = new LinkedHashSet<>();
        Matcher m = Pattern.compile("f = f \\+ (\\d+)").matcher(src.substring(from, to));
        while (m.find()) out.add(Integer.parseInt(m.group(1)));
        return out;
    }

    private static void everyCallHasAWrapper(Path lua) throws IOException {
        Set<String> wanted = new LinkedHashSet<>();
        Matcher m = Pattern.compile("VFPVDroneJ\\.(\\w+)\\s*\\(").matcher(read(lua));
        while (m.find()) wanted.add(m.group(1));
        check("Lua calls something on VFPVDroneJ at all", !wanted.isEmpty());

        Set<String> have = new LinkedHashSet<>();
        for (Method method : Main.class.getDeclaredMethods()) have.add(method.getName());
        List<String> missing = new ArrayList<>();
        for (String name : wanted) if (!have.contains(name)) missing.add(name);
        check(wanted.size() + " calls on VFPVDroneJ, all of them wrappers on Main"
                + (missing.isEmpty() ? "" : " - MISSING " + missing), missing.isEmpty());
    }

    private static void telemetryMatchesTheFieldList(Path lua) throws IOException {
        String src = Files.readString(lua.resolve("client").resolve("VFPV_OSD.lua"));
        Matcher m = Pattern.compile("local FIELDS = \\{(.*?)\\}", Pattern.DOTALL).matcher(src);
        check("VFPV_OSD.lua has a FIELDS list", m.find());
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

    /** The game's own globals and Lua's, as the mod uses them. Add to it when a new one is used. */
    private static final java.util.Set<String> GLOBALS = java.util.Set.of(
            "addSound", "getWorldSoundManager", "getCell", "getClimateManager", "getCore", "getFileReader",
            "getFileWriter", "getOnlinePlayers", "getPlayer", "getTexture", "getText", "getTimestampMs",
            "triggerEvent", "instanceof", "getPlayerHotbar", "getScriptManager",
            "getModInfoByID", "getActivatedMods",
            "getGameTime", "getWorld", "instanceItem", "getRandomUUID", "sendRemoveItemFromContainer", "sendAddItemToContainer", "sendClothing", "syncVisuals", "isClient", "getDebug", "isServer", "isKeyDown", "getMouseX", "setMouseXY", "isMouseButtonDown", "getItemNameFromFullType", "reloadLuaFile", "addXp", "getSpecificPlayer", "getTextOrNull", "addVehicleDebug", "ipairs",
            "getTextManager", "table", "math", "string", "HaloTextHelper",
            "pairs",
            "pcall", "print",
            "sendClientCommand", "sendServerCommand", "tonumber", "tostring", "type",
            // what a crude reader mistakes for a call
            "function", "and", "not", "or", "return", "then", "else", "elseif", "while",
            "for", "if", "do", "end", "local", "true", "false", "nil", "in", "repeat",
            "until", "break");

    /**
     * Every name a Lua file calls is either defined in that file or a global we know.
     *
     * Lua has no compiler to run before the game does, so a function that stops existing is
     * found by flying into it. That has now happened three times, every time from the same
     * cause: a patch replaced a span of the file and took something else out with it. The last
     * one deleted the two lines that reset the battery readings between flights, and the whole
     * on-screen display stopped drawing - the render threw on its first call to a nil, every
     * frame, with nothing on the screen to say why.
     *
     * This is not a Lua parser and does not pretend to be. It finds what is called and what is
     * defined, and insists the two agree. That is enough for the thing that keeps happening.
     */
    private static void everyLuaNameIsDefinedSomewhere(Path dir) throws IOException {
        int files = 0;
        List<String> orphans = new ArrayList<>();
        try (var walk = Files.walk(dir)) {
            for (Path p : walk.filter(f -> f.toString().endsWith(".lua")).toList()) {
                files++;
                String code = withoutCommentsAndText(Files.readString(p));
                Set<String> defined = new LinkedHashSet<>();
                add(defined, code, "local" + SP + "+function" + SP + "+(" + W + "+)");
                add(defined, code, "function" + SP + "+(" + W + "+)" + SP + "*[(]");
                add(defined, code, "function" + SP + "+" + W + "+[.:](" + W + "+)" + SP + "*[(]");
                Matcher locals = Pattern.compile("local" + SP + "+([A-Za-z0-9_ \t,]+)")
                                        .matcher(code);
                while (locals.find()) {
                    for (String one : locals.group(1).split(",")) defined.add(one.trim());
                }
                Matcher calls = Pattern.compile("(?<![A-Za-z0-9_.:])([a-z]" + W + "{2,})"
                                                + SP + "*[(]").matcher(code);
                while (calls.find()) {
                    String name = calls.group(1);
                    if (!defined.contains(name) && !GLOBALS.contains(name)) {
                        orphans.add(p.getFileName() + ": " + name);
                    }
                }
            }
        }
        check(files + " Lua files, every name they call is defined or a known global"
                + (orphans.isEmpty() ? "" : " - ORPHANS " + orphans), orphans.isEmpty());
    }

    private static void add(Set<String> into, String code, String regex) {
        Matcher m = Pattern.compile(regex).matcher(code);
        while (m.find()) into.add(m.group(1));
    }

    /** Comments and quoted text out of the way, so neither can look like code. */
    private static final String W = "[A-Za-z0-9_]";
    private static final String SP = "[ \t\r\n]";

    private static String withoutCommentsAndText(String s) {
        s = s.replaceAll("(?s)--\\[\\[.*?\\]\\]", " ");
        s = s.replaceAll("--[^\n]*", " ");
        s = s.replaceAll("\"[^\"\n]*\"", "\"\"");
        s = s.replaceAll("'[^'\n]*'", "''");
        return s;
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

    /**
     * The game reads shared/ A to Z, and a file that hooks in as it is read needs VFPV_Hook there
     * first: VFPV_Craft comes before VFPV_Hook and found nothing, so it asks (0.5.366, stage 2).
     */
    private static void sharedFilesAskForWhatTheyUse(Path lua) throws Exception {
        java.util.List<String> bad = new java.util.ArrayList<>();
        try (var files = Files.list(lua.resolve("shared"))) {
            for (Path f : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".lua"))::iterator) {
                String name = f.getFileName().toString();
                String text = Files.readString(f);
                if (!name.equals("VFPV_Hook.lua") && text.contains("VFPVHook.on(") && !text.contains("require \"VFPV_Hook\"")) bad.add(name);
            }
        }
        check("every file in shared/ that hooks in asks for VFPV_Hook first " + bad, bad.isEmpty());
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what);
        System.out.println("  ok: " + what);
    }

    private SeamTest() {}
}
