package gg.llwvm.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.llwvm.LlwvmClient;
import gg.llwvm.gui.ClickGui;
import gg.llwvm.gui.Hud;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.nio.file.Files;
import java.nio.file.Path;

/** Persists Llwvm UI settings (wsa.llwvm core manages its own module configs). */
public final class ConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final Path FILE = Path.of("llwvm", "ui.json");

    private ConfigManager() {}

    public static void save() {
        JsonObject root = new JsonObject();
        for (Setting<?> setting : uiSettings()) {
            root.addProperty(setting.name, setting.serialize());
        }
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
    }

    public static void load() {
        if (!Files.exists(FILE)) return;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(FILE, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            for (Setting<?> setting : uiSettings()) {
                if (root.has(setting.name) && root.get(setting.name).isJsonPrimitive()) {
                    setting.deserialize(root.get(setting.name).getAsString());
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static List<Setting<?>> uiSettings() {
        List<Setting<?>> out = new ArrayList<>();
        out.add(LlwvmClient.GUI_KEY);
        out.add(LlwvmClient.ACCOUNT_SWITCH_KEY);
        out.add(LlwvmClient.AUTO_RECONNECT);
        out.addAll(Hud.uiSettings());
        out.addAll(ClickGui.columnSettings());
        return out;
    }
}
