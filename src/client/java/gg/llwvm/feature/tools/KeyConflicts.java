package gg.llwvm.feature.tools;

import gg.llwvm.LlwvmClient;
import gg.llwvm.bridge.WsaBridge;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.utils.input.Keys;

/** Finds module keybinds that share the same key (plus the client's own shortcuts). */
public final class KeyConflicts {
    public record Conflict(int key, List<String> names) {
        public String label() { return WsaBridge.keyName(key); }
    }

    private KeyConflicts() {}

    public static List<Conflict> find() {
        Map<Integer, List<String>> byKey = new TreeMap<>();
        for (Module m : WsaBridge.allModules()) {
            if (m.key != Keys.KEY_UNKNOWN && m.key != 0) {
                byKey.computeIfAbsent(m.key, k -> new ArrayList<>()).add(m.moduleName);
            }
        }
        int guiKey = LlwvmClient.GUI_KEY.get();
        if (guiKey != Keys.KEY_UNKNOWN && guiKey != 0)
            byKey.computeIfAbsent(guiKey, k -> new ArrayList<>()).add("ClickGUI");
        int switchKey = LlwvmClient.ACCOUNT_SWITCH_KEY.get();
        if (switchKey != Keys.KEY_UNKNOWN && switchKey != 0)
            byKey.computeIfAbsent(switchKey, k -> new ArrayList<>()).add("Quick Accounts");

        List<Conflict> out = new ArrayList<>();
        for (Map.Entry<Integer, List<String>> e : byKey.entrySet()) {
            if (e.getValue().size() > 1) out.add(new Conflict(e.getKey(), e.getValue()));
        }
        return out;
    }
}
