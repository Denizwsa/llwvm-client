package gg.llwvm.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.Color;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import org.nvgu.NVGU;
import wsa.llwvm.utils.render.WsaTheme;

/**
 * Material 3 (Material You) dynamic color system.
 *
 * <p>Every screen, widget and HUD element pulls its colors from the tonal palettes generated
 * from the user's seed color. Dark/light roles follow the Material 3 color token names
 * (primary, onPrimary, primaryContainer, surfaceContainerHigh, outlineVariant, ...), so the
 * whole client shares one Pixel-style tonal language.</p>
 */
public final class Theme {
    public record Preset(String name, int rgb) {}

    /** Pixel-style seed colors. */
    public static final Preset[] PRESETS = {
            new Preset("Blue", 0x4285F4),
            new Preset("Green", 0x34A853),
            new Preset("Coral", 0xEA4335),
            new Preset("Amber", 0xF9AB00),
            new Preset("Teal", 0x00A6A6)
    };

    private static final int DEFAULT_ACCENT = 0x4285F4;
    private static final String DEFAULT_PRESET = "Blue";
    private static final Map<String, String> LEGACY_PRESETS = Map.of(
            "Brass", "Amber",
            "Sage", "Green",
            "Terracotta", "Coral",
            "Cobalt", "Blue",
            "Slate", "Teal");

    private static final Path FILE = Path.of("llwvm", "theme.json");
    private static boolean light;
    private static String preset = DEFAULT_PRESET;
    private static int accent = DEFAULT_ACCENT;
    private static boolean loaded;

    private static Roles cachedRoles;
    private static int cachedAccent = -1;
    private static boolean cachedLight;
    private static Palette cachedPalette;

    private Theme() {}

    // ---------------------------------------------------------------------
    // Material 3 color roles
    // ---------------------------------------------------------------------

    private record Palette(int[] primary, int[] secondary, int[] tertiary,
                           int[] neutral, int[] neutralVariant, int[][] categorical) {}

    private record Roles(Color primary, Color onPrimary, Color primaryContainer, Color onPrimaryContainer,
                         Color secondary, Color onSecondary, Color secondaryContainer, Color onSecondaryContainer,
                         Color tertiary, Color onTertiary, Color tertiaryContainer, Color onTertiaryContainer,
                         Color error, Color onError, Color errorContainer, Color onErrorContainer,
                         Color surface, Color onSurface, Color surfaceVariant, Color onSurfaceVariant,
                         Color outline, Color outlineVariant,
                         Color surfaceDim, Color surfaceBright,
                         Color surfaceContainerLowest, Color surfaceContainerLow, Color surfaceContainer,
                         Color surfaceContainerHigh, Color surfaceContainerHighest,
                         Color inverseSurface, Color inverseOnSurface, Color inversePrimary,
                         Color scrim, Color success, Color onSuccess, Color warning, Color onWarning,
                         Color[] categorical) {}

    private static Roles roles() {
        int seed = accentRgb();
        boolean isLight = isLight();
        if (cachedRoles != null && cachedAccent == seed && cachedLight == isLight) return cachedRoles;
        Palette p = paletteFor(seed);
        cachedPalette = p;
        cachedAccent = seed;
        cachedLight = isLight;
        Roles r = isLight ? lightRoles(p) : darkRoles(p);
        cachedRoles = r;
        return r;
    }

    private static Color tone(int[] palette, int tone) {
        return new Color(palette[Math.clamp(tone, 0, 100)]);
    }

    private static Roles darkRoles(Palette p) {
        Color[] cat = new Color[p.categorical.length];
        for (int i = 0; i < cat.length; i++) cat[i] = tone(p.categorical[i], 80);
        return new Roles(
                tone(p.primary, 80), tone(p.primary, 20), tone(p.primary, 30), tone(p.primary, 90),
                tone(p.secondary, 80), tone(p.secondary, 20), tone(p.secondary, 30), tone(p.secondary, 90),
                tone(p.tertiary, 80), tone(p.tertiary, 20), tone(p.tertiary, 30), tone(p.tertiary, 90),
                new Color(0xF2, 0xB8, 0xB5), new Color(0x60, 0x14, 0x10),
                new Color(0x8C, 0x1D, 0x18), new Color(0xF9, 0xDE, 0xDC),
                tone(p.neutral, 6), tone(p.neutral, 90), tone(p.neutralVariant, 30), tone(p.neutralVariant, 80),
                tone(p.neutralVariant, 60), tone(p.neutralVariant, 30),
                tone(p.neutral, 6), tone(p.neutral, 24),
                tone(p.neutral, 4), tone(p.neutral, 10), tone(p.neutral, 12),
                tone(p.neutral, 17), tone(p.neutral, 22),
                tone(p.neutral, 90), tone(p.neutral, 20), tone(p.primary, 40),
                new Color(0x00, 0x00, 0x00),
                new Color(0x6D, 0xD5, 0x8C), new Color(0x00, 0x39, 0x1C),
                new Color(0xF6, 0xC4, 0x53), new Color(0x3F, 0x2E, 0x00),
                cat);
    }

    private static Roles lightRoles(Palette p) {
        Color[] cat = new Color[p.categorical.length];
        for (int i = 0; i < cat.length; i++) cat[i] = tone(p.categorical[i], 40);
        return new Roles(
                tone(p.primary, 40), tone(p.primary, 100), tone(p.primary, 90), tone(p.primary, 10),
                tone(p.secondary, 40), tone(p.secondary, 100), tone(p.secondary, 90), tone(p.secondary, 10),
                tone(p.tertiary, 40), tone(p.tertiary, 100), tone(p.tertiary, 90), tone(p.tertiary, 10),
                new Color(0xB3, 0x26, 0x1E), Color.WHITE,
                new Color(0xF9, 0xDE, 0xDC), new Color(0x41, 0x0E, 0x0B),
                tone(p.neutral, 98), tone(p.neutral, 10), tone(p.neutralVariant, 90), tone(p.neutralVariant, 30),
                tone(p.neutralVariant, 50), tone(p.neutralVariant, 80),
                tone(p.neutral, 87), tone(p.neutral, 98),
                tone(p.neutral, 100), tone(p.neutral, 96), tone(p.neutral, 94),
                tone(p.neutral, 92), tone(p.neutral, 90),
                tone(p.neutral, 20), tone(p.neutral, 95), tone(p.primary, 80),
                new Color(0x00, 0x00, 0x00),
                new Color(0x14, 0x6C, 0x2E), Color.WHITE,
                new Color(0x7A, 0x59, 0x00), Color.WHITE,
                cat);
    }

    private static Palette paletteFor(int seed) {
        if (cachedPalette != null && cachedAccent == seed && cachedAccent != -1 && cachedPalette != null) {
            // cachedPalette is reused by roles() for both light and dark modes
            return cachedPalette;
        }
        double[] lab = rgbToLab((seed >> 16) & 0xFF, (seed >> 8) & 0xFF, seed & 0xFF);
        double hue = Math.toDegrees(Math.atan2(lab[2], lab[1]));
        if (hue < 0) hue += 360.0;
        // Slightly reduce the chroma of very muted seeds so the generated palette stays calm.
        double seedChroma = Math.hypot(lab[1], lab[2]);
        double factor = seedChroma < 12.0 ? 0.55 : 1.0;

        int[] primary = buildPalette(hue, 40.0 * factor);
        int[] secondary = buildPalette(hue, 16.0);
        int[] tertiary = buildPalette((hue + 60.0) % 360.0, 24.0);
        int[] neutral = buildPalette(hue, 4.0);
        int[] neutralVariant = buildPalette(hue, 8.0);
        double[] offsets = { 0.0, 45.0, -55.0, 110.0, -110.0, 170.0, -80.0 };
        int[][] categorical = new int[offsets.length][];
        for (int i = 0; i < offsets.length; i++) {
            double h = (hue + offsets[i] + 360.0) % 360.0;
            categorical[i] = buildPalette(h, 30.0);
        }
        return new Palette(primary, secondary, tertiary, neutral, neutralVariant, categorical);
    }

    private static int[] buildPalette(double hueDeg, double chroma) {
        int[] out = new int[101];
        double rad = Math.toRadians(hueDeg);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        for (int t = 0; t <= 100; t++) {
            double l = t;
            double c = Math.min(chroma, maxChroma(l, cos, sin));
            out[t] = labToRgb(l, c * cos, c * sin);
        }
        return out;
    }

    private static double maxChroma(double l, double cos, double sin) {
        double lo = 0.0;
        double hi = 160.0;
        for (int i = 0; i < 22; i++) {
            double mid = (lo + hi) * 0.5;
            if (inGamut(labToLinear(l, mid * cos, mid * sin))) lo = mid;
            else hi = mid;
        }
        return lo;
    }

    private static boolean inGamut(double[] rgb) {
        return rgb[0] >= -0.002 && rgb[0] <= 1.002
                && rgb[1] >= -0.002 && rgb[1] <= 1.002
                && rgb[2] >= -0.002 && rgb[2] <= 1.002;
    }

    private static int labToRgb(double l, double a, double b) {
        double[] rgb = labToLinear(l, a, b);
        int r = Math.clamp(Math.round(linearToSrgb(rgb[0]) * 255f), 0, 255);
        int g = Math.clamp(Math.round(linearToSrgb(rgb[1]) * 255f), 0, 255);
        int bl = Math.clamp(Math.round(linearToSrgb(rgb[2]) * 255f), 0, 255);
        return (r << 16) | (g << 8) | bl;
    }

    private static double[] labToLinear(double l, double a, double b) {
        double fy = (l + 16.0) / 116.0;
        double fx = fy + a / 500.0;
        double fz = fy - b / 200.0;
        double x = 0.95047 * labInv(fx);
        double y = labInv(fy);
        double z = 1.08883 * labInv(fz);
        return new double[] {
                3.2404542 * x - 1.5371385 * y - 0.4985314 * z,
                -0.9692660 * x + 1.8760108 * y + 0.0415560 * z,
                0.0556434 * x - 0.2040259 * y + 1.0572252 * z
        };
    }

    private static double labInv(double t) {
        return t > 0.206893 ? t * t * t : (t - 16.0 / 116.0) / 7.787;
    }

    private static double linearToSrgb(double c) {
        c = Math.clamp(c, 0.0, 1.0);
        return c <= 0.0031308 ? 12.92 * c : 1.055 * Math.pow(c, 1.0 / 2.4) - 0.055;
    }

    private static double srgbToLinear(int channel) {
        double c = channel / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static double[] rgbToLab(int r, int g, int b) {
        double rr = srgbToLinear(r);
        double gg = srgbToLinear(g);
        double bb = srgbToLinear(b);
        double x = 0.4124564 * rr + 0.3575761 * gg + 0.1804375 * bb;
        double y = 0.2126729 * rr + 0.7151522 * gg + 0.0721750 * bb;
        double z = 0.0193339 * rr + 0.1191920 * gg + 0.9503041 * bb;
        double fx = labF(x / 0.95047);
        double fy = labF(y);
        double fz = labF(z / 1.08883);
        return new double[] { 116.0 * fy - 16.0, 500.0 * (fx - fy), 200.0 * (fy - fz) };
    }

    private static double labF(double t) {
        return t > 0.008856 ? Math.cbrt(t) : (7.787 * t + 16.0 / 116.0);
    }

    // Core Material 3 tokens -------------------------------------------------

    public static Color primary() { return roles().primary(); }
    public static Color primary(int alpha) { return withAlpha(primary(), alpha); }
    public static Color onPrimary() { return roles().onPrimary(); }
    public static Color onPrimary(int alpha) { return withAlpha(onPrimary(), alpha); }
    public static Color primaryContainer() { return roles().primaryContainer(); }
    public static Color primaryContainer(int alpha) { return withAlpha(primaryContainer(), alpha); }
    public static Color onPrimaryContainer() { return roles().onPrimaryContainer(); }
    public static Color onPrimaryContainer(int alpha) { return withAlpha(onPrimaryContainer(), alpha); }
    public static Color secondary() { return roles().secondary(); }
    public static Color secondary(int alpha) { return withAlpha(secondary(), alpha); }
    public static Color onSecondary() { return roles().onSecondary(); }
    public static Color secondaryContainer() { return roles().secondaryContainer(); }
    public static Color secondaryContainer(int alpha) { return withAlpha(secondaryContainer(), alpha); }
    public static Color onSecondaryContainer() { return roles().onSecondaryContainer(); }
    public static Color onSecondaryContainer(int alpha) { return withAlpha(onSecondaryContainer(), alpha); }
    public static Color tertiary() { return roles().tertiary(); }
    public static Color tertiary(int alpha) { return withAlpha(tertiary(), alpha); }
    public static Color onTertiary() { return roles().onTertiary(); }
    public static Color tertiaryContainer() { return roles().tertiaryContainer(); }
    public static Color tertiaryContainer(int alpha) { return withAlpha(tertiaryContainer(), alpha); }
    public static Color onTertiaryContainer() { return roles().onTertiaryContainer(); }
    public static Color error() { return roles().error(); }
    public static Color error(int alpha) { return withAlpha(error(), alpha); }
    public static Color onError() { return roles().onError(); }
    public static Color errorContainer() { return roles().errorContainer(); }
    public static Color errorContainer(int alpha) { return withAlpha(errorContainer(), alpha); }
    public static Color onErrorContainer() { return roles().onErrorContainer(); }

    public static Color surface() { return roles().surface(); }
    public static Color surface(int alpha) { return withAlpha(surface(), alpha); }
    public static Color onSurface() { return roles().onSurface(); }
    public static Color onSurface(int alpha) { return withAlpha(onSurface(), alpha); }
    public static Color surfaceVariant() { return roles().surfaceVariant(); }
    public static Color onSurfaceVariant() { return roles().onSurfaceVariant(); }
    public static Color onSurfaceVariant(int alpha) { return withAlpha(onSurfaceVariant(), alpha); }
    public static Color outline() { return roles().outline(); }
    public static Color outline(int alpha) { return withAlpha(outline(), alpha); }
    public static Color outlineVariant() { return roles().outlineVariant(); }
    public static Color outlineVariant(int alpha) { return withAlpha(outlineVariant(), alpha); }
    public static Color surfaceDim() { return roles().surfaceDim(); }
    public static Color surfaceBright() { return roles().surfaceBright(); }
    public static Color surfaceContainerLowest() { return roles().surfaceContainerLowest(); }
    public static Color surfaceContainerLowest(int alpha) { return withAlpha(surfaceContainerLowest(), alpha); }
    public static Color surfaceContainerLow() { return roles().surfaceContainerLow(); }
    public static Color surfaceContainerLow(int alpha) { return withAlpha(surfaceContainerLow(), alpha); }
    public static Color surfaceContainer() { return roles().surfaceContainer(); }
    public static Color surfaceContainer(int alpha) { return withAlpha(surfaceContainer(), alpha); }
    public static Color surfaceContainerHigh() { return roles().surfaceContainerHigh(); }
    public static Color surfaceContainerHigh(int alpha) { return withAlpha(surfaceContainerHigh(), alpha); }
    public static Color surfaceContainerHighest() { return roles().surfaceContainerHighest(); }
    public static Color surfaceContainerHighest(int alpha) { return withAlpha(surfaceContainerHighest(), alpha); }
    public static Color inverseSurface() { return roles().inverseSurface(); }
    public static Color inverseOnSurface() { return roles().inverseOnSurface(); }
    public static Color inversePrimary() { return roles().inversePrimary(); }
    public static Color scrim() { return roles().scrim(); }
    public static Color success() { return roles().success(); }
    public static Color success(int alpha) { return withAlpha(success(), alpha); }
    public static Color onSuccess() { return roles().onSuccess(); }
    public static Color warning() { return roles().warning(); }
    public static Color onWarning() { return roles().onWarning(); }

    /** Coherent Material tonal accent for category chips and tags. */
    public static Color categorical(int index) {
        Roles r = roles();
        if (r.categorical().length == 0) return primary();
        return r.categorical()[Math.floorMod(index, r.categorical().length)];
    }

    public static Color categorical(int index, int alpha) {
        return withAlpha(categorical(index), alpha);
    }

    // ---------------------------------------------------------------------
    // Persistence
    // ---------------------------------------------------------------------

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
            if (preset == null || preset.isBlank()) preset = DEFAULT_PRESET;
        } catch (Exception ignored) {
            light = false;
            preset = DEFAULT_PRESET;
            accent = DEFAULT_ACCENT;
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
            cachedRoles = null;
            cachedPalette = null;
            cachedAccent = -1;
            save();
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static synchronized void reset() {
        light = false;
        preset = DEFAULT_PRESET;
        accent = DEFAULT_ACCENT;
        cachedRoles = null;
        cachedPalette = null;
        cachedAccent = -1;
        save();
    }

    public static synchronized boolean isLight() { load(); return light; }
    public static synchronized String presetName() { load(); return preset; }
    public static synchronized int accentRgb() { load(); return accent; }

    public static synchronized void setLight(boolean value) {
        load();
        light = value;
        cachedRoles = null;
        save();
    }

    public static synchronized void applyPreset(Preset p) {
        if (p == null) return;
        load();
        preset = p.name();
        accent = p.rgb();
        cachedRoles = null;
        cachedPalette = null;
        cachedAccent = -1;
        save();
    }

    public static synchronized void applyPreset(String name) {
        if (name == null) return;
        String mapped = LEGACY_PRESETS.getOrDefault(name, name);
        for (Preset p : PRESETS) {
            if (p.name().equalsIgnoreCase(mapped)) {
                applyPreset(p);
                return;
            }
        }
    }

    public static synchronized void setAccent(int rgb) {
        load();
        accent = rgb & 0xFFFFFF;
        preset = "Custom";
        cachedRoles = null;
        cachedPalette = null;
        cachedAccent = -1;
        save();
    }

    private static Color argb(int rgb, int a) {
        return new Color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, Math.clamp(a, 0, 255));
    }

    public static Color withAlpha(Color color, int alpha) {
        if (color == null) return new Color(255, 255, 255, Math.clamp(alpha, 0, 255));
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), Math.clamp(alpha, 0, 255));
    }

    // Legacy accessors kept so every screen keeps working while mapping to Material roles
    public static Color accent() { return primary(); }
    public static Color accent(int alpha) { return primary(alpha); }
    public static Color accentBright() {
        return mix(primary(), onPrimary(), 0.10f);
    }
    public static Color accentSoft(int alpha) { return primaryContainer(alpha); }

    public static Color bg() { return surface(); }
    public static Color panel() { return surfaceContainer(); }
    public static Color panel(int alpha) { return surfaceContainer(alpha); }
    public static Color input() { return surfaceContainerHigh(); }
    public static Color input(int alpha) { return surfaceContainerHigh(alpha); }
    public static Color row() { return surfaceContainerHigh(); }
    public static Color row(int alpha) { return surfaceContainerHigh(alpha); }
    public static Color rowHover() { return surfaceContainerHighest(); }
    public static Color rowHover(int alpha) { return surfaceContainerHighest(alpha); }
    public static Color line() { return outlineVariant(); }
    public static Color line(int alpha) { return outlineVariant(alpha); }
    public static Color text() { return onSurface(); }
    public static Color text(int alpha) { return onSurface(alpha); }
    public static Color muted() { return onSurfaceVariant(); }
    public static Color muted(int alpha) { return onSurfaceVariant(alpha); }
    public static Color dim() { return outline(); }
    public static Color ok() { return success(); }
    public static Color ok(int alpha) { return withAlpha(success(), alpha); }
    public static Color danger() { return error(); }
    public static Color danger(int alpha) { return error(alpha); }
    public static Color warning(int alpha) { return withAlpha(roles().warning(), alpha); }
    public static Color track() { return surfaceContainerHighest(); }
    public static Color scrollbarThumb(int alpha) { return onSurfaceVariant(alpha); }

    /** Text color drawn on top of a filled primary control. */
    public static Color onAccent() { return onPrimary(); }

    public static void backdrop(NVGU vg, float w, float h, float blur, int veil) {
        boolean fx = WsaTheme.effectsEnabled();
        if (fx) {
            vg.beginEffectBatch();
            vg.blurRoundedRectangle(0f, 0f, w, h, 0f,
                    Math.clamp(Math.max(blur * 1.8f, blur + 8f), 0f, 24f), 0.94f);
            vg.flushEffectBatch();
        }
        if (fx) {
            // Light Material scrim keeps the blurred game/HUD visible through frosted surfaces.
            int scrim = Math.round(Math.clamp(veil, 0, 200) * 0.34f);
            vg.rectangle(0f, 0f, w, h, new Color(0, 0, 0, scrim));
        } else {
            // Performance mode: fully opaque surface backdrop, no blur or transparency.
            Color b = bg();
            vg.rectangle(0f, 0f, w, h, new Color(b.getRed(), b.getGreen(), b.getBlue(), 255));
        }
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
        if (name == null) return false;
        return presetName().equalsIgnoreCase(name) || presetName().equalsIgnoreCase(LEGACY_PRESETS.getOrDefault(name, ""));
    }
}
