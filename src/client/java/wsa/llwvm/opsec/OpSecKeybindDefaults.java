package wsa.llwvm.opsec;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Caches vanilla keybind defaults so keybind probes resolve to the stock binding. */
public final class OpSecKeybindDefaults {
    private OpSecKeybindDefaults() {}

    private static final Map<String, InputConstants.Key> DEFAULT_KEYS = new ConcurrentHashMap<>();
    private static volatile boolean initialized;

    public static void initialize() {
        if (initialized) return;
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.options == null) return;
            KeyMapping[] mappings = mc.options.keyMappings;
            if (mappings == null) return;
            for (KeyMapping mapping : mappings) {
                if (mapping == null) continue;
                String name = mapping.getName();
                if (OpSecRegistry.isVanillaTranslationKey(name)) {
                    InputConstants.Key defaultKey = mapping.getDefaultKey();
                    if (defaultKey != null) DEFAULT_KEYS.put(name, defaultKey);
                }
            }
            initialized = true;
        } catch (RuntimeException ignored) {
        }
    }

    public static String getDefault(String key) {
        if (!initialized) initialize();
        InputConstants.Key defaultKey = DEFAULT_KEYS.get(key);
        return defaultKey == null ? null : defaultKey.getDisplayName().getString();
    }

    public static boolean hasDefault(String key) {
        if (!initialized) initialize();
        return DEFAULT_KEYS.containsKey(key);
    }

    public static synchronized void reset() {
        DEFAULT_KEYS.clear();
        initialized = false;
    }
}
