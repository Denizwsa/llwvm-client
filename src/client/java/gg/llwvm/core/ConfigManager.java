package gg.llwvm.core;

import gg.llwvm.LlwvmClient;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Persists module toggles and setting values to run/llwvm/config.json. */
public final class ConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final Path FILE = Path.of("run", "llwvm", "config.json");

    private ConfigManager() {}

    public static void save() {
        JsonObject root = new JsonObject();
        JsonObject modules = new JsonObject();
        for (Module module : ModuleManager.all()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("enabled", module.isEnabled());
            for (Setting<?> setting : module.settings) {
                entry.addProperty(setting.name, setting.serialize());
            }
            modules.add(module.name, entry);
        }
        root.add("modules", modules);
        root.addProperty("guiKey", LlwvmClient.GUI_KEY.serialize());
        root.addProperty("hud", LlwvmClient.HUD_ENABLED.serialize());
        root.addProperty("watermark", gg.llwvm.gui.Hud.WATERMARK.serialize());
        root.addProperty("arrayX", gg.llwvm.gui.Hud.ARRAY_X.serialize());
        root.addProperty("arrayY", gg.llwvm.gui.Hud.ARRAY_Y.serialize());
        root.addProperty("rotationMode", RotationManager.MODE.serialize());
        root.addProperty("rotationSpeed", RotationManager.SPEED.serialize());
        root.addProperty("sensitivityFix", RotationManager.SENSITIVITY_FIX.serialize());
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // Config is optional; keep running with in-memory values.
        }
    }

    public static void load() {
        if (!Files.exists(FILE)) return;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(FILE, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            if (root.has("guiKey")) LlwvmClient.GUI_KEY.deserialize(root.get("guiKey").getAsString());
            if (root.has("hud")) LlwvmClient.HUD_ENABLED.deserialize(root.get("hud").getAsString());
            if (root.has("watermark")) gg.llwvm.gui.Hud.WATERMARK.deserialize(root.get("watermark").getAsString());
            if (root.has("arrayX")) gg.llwvm.gui.Hud.ARRAY_X.deserialize(root.get("arrayX").getAsString());
            if (root.has("arrayY")) gg.llwvm.gui.Hud.ARRAY_Y.deserialize(root.get("arrayY").getAsString());
            if (root.has("rotationMode")) RotationManager.MODE.deserialize(root.get("rotationMode").getAsString());
            if (root.has("rotationSpeed")) RotationManager.SPEED.deserialize(root.get("rotationSpeed").getAsString());
            if (root.has("sensitivityFix")) RotationManager.SENSITIVITY_FIX.deserialize(root.get("sensitivityFix").getAsString());
            JsonObject modules = root.getAsJsonObject("modules");
            if (modules == null) return;
            for (Module module : ModuleManager.all()) {
                JsonObject entry = modules.getAsJsonObject(module.name);
                if (entry == null) continue;
                for (Setting<?> setting : module.settings) {
                    if (entry.has(setting.name) && entry.get(setting.name).isJsonPrimitive()) {
                        setting.deserialize(entry.get(setting.name).getAsString());
                    }
                }
                if (entry.has("enabled")) {
                    module.setEnabled(entry.get("enabled").getAsBoolean());
                }
            }
        } catch (Exception ignored) {
            // Ignore a corrupted config and start with defaults.
        }
    }
}
