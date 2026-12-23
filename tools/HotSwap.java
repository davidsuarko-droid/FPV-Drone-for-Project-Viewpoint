/*
 * FPV Drone for Project Viewpoint
 * Copyright (C) 2026 ViewpointFPVDrone authors
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version. See <https://www.gnu.org/licenses/> for the full text.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * With the linking exception in LICENSE-EXCEPTION.md (GPL section 7).
 */

import com.sun.jdi.Bootstrap;
import com.sun.jdi.ReferenceType;
import com.sun.jdi.VirtualMachine;
import com.sun.jdi.connect.AttachingConnector;
import com.sun.jdi.connect.Connector;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The mod's classes, swapped into the game while it runs (DVD 27.11.2026: no more closing the
 * game for every change). The game is started with a debug port open on this machine only
 * (ProjectZomboid64.json, -agentlib:jdwp ... address=127.0.0.1:5005); this attaches to it and
 * hands the JVM the new class files. Everything the drone holds stays as it was - only the code
 * of its methods changes.
 *
 * What the JVM refuses: a new or removed field or method, a changed signature. Then it says so
 * and the game has to be restarted, as before.
 *
 *     java --add-modules jdk.jdi tools/HotSwap.java 5005 out\zb out\addon
 *
 * Exit 0 swapped, 2 no game to attach to, 3 the change needs a restart.
 */
public final class HotSwap {
    public static void main(String[] args) throws Exception {
        AttachingConnector socket = Bootstrap.virtualMachineManager().attachingConnectors().stream()
                .filter(c -> c.transport().name().equals("dt_socket")).findFirst().orElseThrow();
        Map<String, Connector.Argument> at = socket.defaultArguments();
        at.get("hostname").setValue("127.0.0.1");
        at.get("port").setValue(args[0]);
        VirtualMachine vm;
        try {
            vm = socket.attach(at);
        } catch (java.io.IOException e) {
            System.out.println("hot swap: no game on port " + args[0]
                    + " - is it running, started with the debug port in ProjectZomboid64.json?");
            System.exit(2);
            return;
        }
        try {
            Map<ReferenceType, byte[]> swap = new HashMap<>();
            int files = 0;
            for (int i = 1; i < args.length; i++) {
                Path root = Path.of(args[i]);
                List<Path> found;
                try (Stream<Path> s = Files.walk(root)) {
                    found = s.filter(p -> p.toString().endsWith(".class")).toList();
                }
                for (Path p : found) {
                    files++;
                    String rel = root.relativize(p).toString().replace('\\', '/');
                    String name = rel.substring(0, rel.length() - ".class".length()).replace('/', '.');
                    for (ReferenceType t : vm.classesByName(name)) swap.put(t, Files.readAllBytes(p));
                }
            }
            if (!vm.canRedefineClasses()) {
                System.out.println("hot swap: this JVM cannot redefine classes");
                System.exit(3);
            }
            try {
                vm.redefineClasses(swap);
            } catch (UnsupportedOperationException | LinkageError e) {
                System.out.println("hot swap: RESTART NEEDED - the JVM refuses this change (" + e + ")."
                        + " New or removed fields or methods cannot be swapped in.");
                System.exit(3);
            }
            System.out.println("hot swap: " + swap.size() + " of " + files
                    + " classes swapped into the running game (the rest are not loaded yet)");
        } finally {
            vm.dispose();
        }
    }
}
