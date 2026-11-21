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
