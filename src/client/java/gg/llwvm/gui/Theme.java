package gg.llwvm.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.Color;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.nvgu.NVGU;
import wsa.llwvm.utils.render.WsaTheme;

/** User-selectable visual theme: accent presets, dark/light surfaces and shareable JSON. */
public final class Theme {
    public record Preset(String name, int rgb) {}

    public static final Preset[] PRESETS = {
            new Preset("Brass", 0xA98A56),
            new Preset("Sage", 0x7E9B76),
            new Preset("Terracotta", 0xB56A5E),
            new Preset("Cobalt", 0x5E7FB5),
            new Preset("Slate", 0x8A8F9C)
    };

    private static final Path FILE = Path.of("llwvm", "theme.json");
    private static boolean light;
    private static String preset = "Brass";
    private static int accent = 0xA98A56;
    private static boolean loaded;

    private Theme() {}

    public static synchronized void load() {
        if (loaded) return;
        loaded = true;
        if (!Files.isRegularFile(FILE)) return;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(FILE, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("mode")) light = "light".equalsIgnoreCase(root.get("mode").getAsString());
            if (root.has("preset")) preset = root.get("preset").getAsString();
            if (root.has("accent")) {
                String raw = root.get("accent").getAsString().trim();
                if (raw.startsWith("#")) raw = raw.substring(1);
                accent = Integer.parseInt(raw, 16) & 0xFFFFFF;
            }
        } catch (Exception ignored) {
            light = false;
            preset = "Brass";
            accent = 0xA98A56;
        }
    }

    public static synchronized void save() {
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, exportJson(), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
    }

    public static synchronized String exportJson() {
        JsonObject root = new JsonObject();
        root.addProperty("mode", light ? "light" : "dark");
        root.addProperty("preset", preset);
        root.addProperty("accent", String.format(Locale.ROOT, "#%06X", accent & 0xFFFFFF));
        return root.toString();
    }

    public static synchronized boolean importJson(String raw) {
        if (raw == null || raw.isBlank()) return false;
        try {
            JsonObject root = JsonParser.parseString(raw.trim()).getAsJsonObject();
            boolean newLight = root.has("mode") && "light".equalsIgnoreCase(root.get("mode").getAsString());
            String newPreset = root.has("preset") ? root.get("preset").getAsString() : "Custom";
            int newAccent = accent;
            if (root.has("accent")) {
                String hex = root.get("accent").getAsString().trim();
                if (hex.startsWith("#")) hex = hex.substring(1);
                newAccent = Integer.parseInt(hex, 16) & 0xFFFFFF;
            } else {
                return false;
            }
            light = newLight;
            preset = newPreset;
            accent = newAccent;
            save();
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static synchronized void reset() {
        light = false;
        preset = "Brass";
        accent = 0xA98A56;
        save();
    }

    public static synchronized boolean isLight() { load(); return light; }
    public static synchronized String presetName() { load(); return preset; }
    public static synchronized int accentRgb() { load(); return accent; }

    public static synchronized void setLight(boolean value) {
        load();
        light = value;
        save();
    }

    public static synchronized void applyPreset(Preset p) {
        if (p == null) return;
        load();
        preset = p.name();
        accent = p.rgb();
        save();
    }

    public static synchronized void applyPreset(String name) {
        for (Preset p : PRESETS) if (p.name().equalsIgnoreCase(name)) { applyPreset(p); return; }
    }

    public static synchronized void setAccent(int rgb) {
        load();
        accent = rgb & 0xFFFFFF;
        preset = "Custom";
        save();
    }

    private static Color argb(int rgb, int a) {
        return new Color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, Math.clamp(a, 0, 255));
    }

    private static Color c(int rgb, int alpha) {
        return argb(rgb, alpha);
    }

    public static Color accent() { return argb(accentRgb(), 255); }
    public static Color accent(int alpha) { return argb(accentRgb(), alpha); }
    public static Color accentBright() {
        return mix(accent(), isLight() ? new Color(0x1A, 0x18, 0x14) : new Color(0xFF, 0xFF, 0xFF), 0.18f);
    }
    public static Color accentSoft(int alpha) { return argb(accentRgb(), alpha); }

    public static Color bg() { return isLight() ? new Color(0xF7, 0xF5, 0xF1) : new Color(0x0F, 0x10, 0x11); }
    public static Color panel() { return isLight() ? new Color(0xF0, 0xED, 0xE7) : new Color(0x19, 0x1A, 0x1C); }
    public static Color panel(int alpha) { Color p = panel(); return new Color(p.getRed(), p.getGreen(), p.getBlue(), Math.clamp(alpha, 0, 255)); }
    public static Color input() { return isLight() ? new Color(0xE4, 0xE0, 0xD8) : new Color(0x14, 0x15, 0x17); }
    public static Color input(int alpha) { Color p = input(); return new Color(p.getRed(), p.getGreen(), p.getBlue(), Math.clamp(alpha, 0, 255)); }
    public static Color row() { return isLight() ? new Color(0xE8, 0xE4, 0xDD) : new Color(0x1E, 0x1F, 0x21); }
    public static Color row(int alpha) { Color p = row(); return new Color(p.getRed(), p.getGreen(), p.getBlue(), Math.clamp(alpha, 0, 255)); }
    public static Color rowHover() { return isLight() ? new Color(0xF3, 0xF0, 0xEA) : new Color(0x25, 0x26, 0x28); }
    public static Color rowHover(int alpha) { Color p = rowHover(); return new Color(p.getRed(), p.getGreen(), p.getBlue(), Math.clamp(alpha, 0, 255)); }
    public static Color line() { return isLight() ? new Color(0xD0, 0xCB, 0xC1) : new Color(0x2E, 0x2E, 0x30); }
    public static Color line(int alpha) { Color p = line(); return new Color(p.getRed(), p.getGreen(), p.getBlue(), Math.clamp(alpha, 0, 255)); }
    public static Color text() { return isLight() ? new Color(0x25, 0x24, 0x20) : new Color(0xEB, 0xEB, 0xE8); }
    public static Color text(int alpha) { Color p = text(); return new Color(p.getRed(), p.getGreen(), p.getBlue(), Math.clamp(alpha, 0, 255)); }
    public static Color muted() { return isLight() ? new Color(0x6F, 0x6C, 0x65) : new Color(0x9A, 0x9A, 0x96); }
    public static Color muted(int alpha) { Color p = muted(); return new Color(p.getRed(), p.getGreen(), p.getBlue(), Math.clamp(alpha, 0, 255)); }
    public static Color dim() { return isLight() ? new Color(0x9C, 0x97, 0x8D) : new Color(0x6B, 0x6C, 0x6E); }
    public static Color ok() { return isLight() ? new Color(0x55, 0x74, 0x4C) : new Color(0x7E, 0x9B, 0x76); }
    public static Color danger() { return isLight() ? new Color(0x9C, 0x50, 0x43) : new Color(0xB5, 0x6A, 0x5E); }
    public static Color track() { return isLight() ? new Color(0xDD, 0xD8, 0xCE) : new Color(0x2A, 0x2B, 0x2D); }

    /** Text color drawn on top of a filled accent control. */
    public static Color onAccent() {
        int rgb = accentRgb();
        double luminance = (0.2126 * ((rgb >> 16) & 0xFF) + 0.7152 * ((rgb >> 8) & 0xFF) + 0.0722 * (rgb & 0xFF)) / 255.0;
        return luminance > 0.52 ? new Color(0x18, 0x16, 0x13) : new Color(0xFB, 0xF9, 0xF5);
    }

    public static void backdrop(NVGU vg, float w, float h, float blur, int veil) {
        boolean fx = WsaTheme.effectsEnabled();
        if (fx) {
            vg.beginEffectBatch();
            vg.blurRoundedRectangle(0f, 0f, w, h, 0f, blur, 0.65f);
            vg.flushEffectBatch();
        }
        Color b = bg();
        int alpha = fx ? Math.clamp(veil, 0, 255) : 255;
        vg.rectangle(0f, 0f, w, h, new Color(b.getRed(), b.getGreen(), b.getBlue(), alpha));
    }

    public static Color mix(Color from, Color to, float t) {
        float k = Math.clamp(t, 0f, 1f);
        return new Color(
                Math.round(from.getRed() + (to.getRed() - from.getRed()) * k),
                Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * k),
                Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * k),
                Math.round(from.getAlpha() + (to.getAlpha() - from.getAlpha()) * k));
    }

    public static boolean matchesPreset(String name) {
        return presetName().equalsIgnoreCase(name);
    }
}
