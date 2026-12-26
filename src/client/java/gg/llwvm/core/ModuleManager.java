package gg.llwvm.core;

import gg.llwvm.module.AutoBypass;
import gg.llwvm.module.Backtrack;
import gg.llwvm.module.Breaker;
import gg.llwvm.module.ClientSpoofer;
import gg.llwvm.module.CustomModel;
import gg.llwvm.module.Esp;
import gg.llwvm.module.ItemPhysics;
import gg.llwvm.module.KillAura;
import gg.llwvm.module.LegacyRenderer;
import gg.llwvm.module.MovementFix;
import gg.llwvm.module.Scaffold;
import gg.llwvm.module.Sprint;
import gg.llwvm.module.WidelyPutin;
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
        register(new Backtrack());
        register(new Sprint());
        register(new MovementFix());
        register(new Scaffold());
        register(new Esp());
        register(new Breaker());
        register(new AutoBypass());
        register(new ClientSpoofer());
        register(new ItemPhysics());
        register(new CustomModel());
        register(new LegacyRenderer());
        register(new WidelyPutin());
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
