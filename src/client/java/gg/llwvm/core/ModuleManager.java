package gg.llwvm.core;

import gg.llwvm.module.Esp;
import gg.llwvm.module.KillAura;
import gg.llwvm.module.MovementFix;
import gg.llwvm.module.Sprint;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Registry of all client modules. */
public final class ModuleManager {
    private static final List<Module> MODULES = new ArrayList<>();
    private static boolean initialized;

    private ModuleManager() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        register(new KillAura());
        register(new Sprint());
        register(new MovementFix());
        register(new Esp());
    }

    private static void register(Module module) {
        MODULES.add(module);
    }

    public static List<Module> all() {
        return Collections.unmodifiableList(MODULES);
    }

    public static List<Module> byCategory(Module.Category category) {
        return MODULES.stream().filter(m -> m.category == category).toList();
    }

    public static Module get(String name) {
        return MODULES.stream()
                .filter(m -> m.name.equalsIgnoreCase(name))
                .findFirst().orElse(null);
    }
}
