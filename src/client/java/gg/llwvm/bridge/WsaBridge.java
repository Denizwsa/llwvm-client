package gg.llwvm.bridge;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.ColorValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.IntValue;
import wsa.llwvm.utils.value.KeyBindValue;
import wsa.llwvm.utils.value.ListValue;
import wsa.llwvm.utils.value.SettingValue;
import wsa.llwvm.utils.value.TextValue;

/** Reflection bridge from the full wsa.llwvm core to our NanoVG UI. */
public final class WsaBridge {
    private WsaBridge() {}

    public static List<Module> allModules() {
        return ModuleManager.allModules;
    }

    public static List<Module> byCategory(ModuleCategory category) {
        List<Module> out = new ArrayList<>();
        for (Module m : allModules()) {
            if (m.moduleCategory == category) out.add(m);
        }
        return out;
    }

    public static Module get(String name) {
        return ModuleManager.getModuleByName(name);
    }

    public static List<SettingValue<?>> settings(Module module) {
        List<SettingValue<?>> out = new ArrayList<>();
        for (Field field : ModuleManager.getSettings(module)) {
            try {
                field.setAccessible(true);
                Object value = field.get(module);
                if (value instanceof SettingValue<?> setting) {
                    if (setting.canDisplay != null && !setting.canDisplay.canDisplay()) continue;
                    out.add(setting);
                }
            } catch (IllegalAccessException ignored) {
            }
        }
        return out;
    }

    public static String display(SettingValue<?> setting) {
        if (setting instanceof BooleanValue b) return b.get() ? "ON" : "OFF";
        if (setting instanceof IntValue i) return i.get() + (i.suffix == null ? "" : i.suffix);
        if (setting instanceof FloatValue f) return f.format();
        if (setting instanceof ListValue l) return l.get();
        if (setting instanceof TextValue t) return t.get();
        if (setting instanceof KeyBindValue k) return "Key " + k.get();
        if (setting instanceof ColorValue c) return c.toHex();
        return String.valueOf(setting.get());
    }

    public static boolean isBoolean(SettingValue<?> setting) {
        return setting instanceof BooleanValue;
    }

    public static boolean boolOn(SettingValue<?> setting) {
        return setting instanceof BooleanValue b && Boolean.TRUE.equals(b.get());
    }

    public static boolean isNumber(SettingValue<?> setting) {
        return setting instanceof IntValue || setting instanceof FloatValue;
    }

    public static double ratio(SettingValue<?> setting) {
        if (setting instanceof IntValue i) {
            return i.maximum == i.minimum ? 0 : (i.get() - i.minimum) / (double) (i.maximum - i.minimum);
        }
        if (setting instanceof FloatValue f) {
            return f.maximum == f.minimum ? 0 : (f.get() - f.minimum) / (double) (f.maximum - f.minimum);
        }
        return 0;
    }

    public static double step(SettingValue<?> setting) {
        return setting instanceof IntValue ? 1.0 : 0.1;
    }

    public static void setClamped(SettingValue<?> setting, double value) {
        if (setting instanceof IntValue i) {
            i.set((int) Math.max(i.minimum, Math.min(i.maximum, value)));
        } else if (setting instanceof FloatValue f) {
            f.set((float) Math.max(f.minimum, Math.min(f.maximum, value)));
        }
    }

    /** Sets a numeric setting from a 0..1 position along its range (for direct slider dragging). */
    public static void setByRatio(SettingValue<?> setting, double ratio) {
        double r = Math.clamp(ratio, 0.0, 1.0);
        if (setting instanceof IntValue i) {
            i.set(i.minimum + (int) Math.round(r * (i.maximum - i.minimum)));
        } else if (setting instanceof FloatValue f) {
            f.set(f.minimum + (float) (r * (f.maximum - f.minimum)));
        }
    }

    public static double currentNumber(SettingValue<?> setting) {
        if (setting instanceof IntValue i) return i.get();
        if (setting instanceof FloatValue f) return f.get();
        return 0;
    }

    public static void click(SettingValue<?> setting, boolean right) {
        if (setting instanceof BooleanValue b) b.set(!b.get());
        else if (setting instanceof ListValue l) { if (right) l.previousValue(); else l.nextValue(); }
        else if (setting instanceof IntValue i) {
            if (right) i.set(i.minimum);
            else i.set(Math.min(i.maximum, i.get() + 1));
        } else if (setting instanceof FloatValue f) {
            if (right) f.set(f.minimum);
            else f.set((float) Math.min(f.maximum, f.get() + step(setting)));
        } else if (setting instanceof ColorValue c && right) {
            c.fromHex("#FFFFFF");
        }
    }

    public static boolean isKey(SettingValue<?> s) { return s instanceof KeyBindValue; }
    public static boolean isText(SettingValue<?> s) { return s instanceof TextValue; }
    public static boolean isColor(SettingValue<?> s) { return s instanceof ColorValue; }

    public static String keyName(int key) {
        if (key == wsa.llwvm.utils.input.Keys.KEY_UNKNOWN) return "None";
        if (wsa.llwvm.utils.input.Keys.isMouseKey(key)) return wsa.llwvm.utils.input.Keys.mouseKeyName(key);
        String printable = wsa.llwvm.utils.input.Keys.printableKeyName(key);
        if (printable != null) return printable.toUpperCase(Locale.ROOT);
        return switch (key) {
            case wsa.llwvm.utils.input.Keys.KEY_SPACE -> "Space";
            case wsa.llwvm.utils.input.Keys.KEY_ESCAPE -> "Esc";
            case wsa.llwvm.utils.input.Keys.KEY_ENTER -> "Enter";
            case wsa.llwvm.utils.input.Keys.KEY_TAB -> "Tab";
            case wsa.llwvm.utils.input.Keys.KEY_BACKSPACE -> "Backspace";
            case wsa.llwvm.utils.input.Keys.KEY_INSERT -> "Insert";
            case wsa.llwvm.utils.input.Keys.KEY_DELETE -> "Delete";
            case wsa.llwvm.utils.input.Keys.KEY_RIGHT -> "Right";
            case wsa.llwvm.utils.input.Keys.KEY_LEFT -> "Left";
            case wsa.llwvm.utils.input.Keys.KEY_DOWN -> "Down";
            case wsa.llwvm.utils.input.Keys.KEY_UP -> "Up";
            case wsa.llwvm.utils.input.Keys.KEY_PAGE_UP -> "Page Up";
            case wsa.llwvm.utils.input.Keys.KEY_PAGE_DOWN -> "Page Down";
            case wsa.llwvm.utils.input.Keys.KEY_HOME -> "Home";
            case wsa.llwvm.utils.input.Keys.KEY_END -> "End";
            case wsa.llwvm.utils.input.Keys.KEY_LEFT_SHIFT -> "LShift";
            case wsa.llwvm.utils.input.Keys.KEY_LEFT_CONTROL -> "LCtrl";
            case wsa.llwvm.utils.input.Keys.KEY_LEFT_ALT -> "LAlt";
            case wsa.llwvm.utils.input.Keys.KEY_RIGHT_SHIFT -> "RShift";
            case wsa.llwvm.utils.input.Keys.KEY_RIGHT_CONTROL -> "RCtrl";
            case wsa.llwvm.utils.input.Keys.KEY_RIGHT_ALT -> "RAlt";
            case wsa.llwvm.utils.input.Keys.KEY_F1 -> "F1";
            case wsa.llwvm.utils.input.Keys.KEY_F2 -> "F2";
            case wsa.llwvm.utils.input.Keys.KEY_F3 -> "F3";
            case wsa.llwvm.utils.input.Keys.KEY_F4 -> "F4";
            case wsa.llwvm.utils.input.Keys.KEY_F5 -> "F5";
            case wsa.llwvm.utils.input.Keys.KEY_F6 -> "F6";
            case wsa.llwvm.utils.input.Keys.KEY_F7 -> "F7";
            case wsa.llwvm.utils.input.Keys.KEY_F8 -> "F8";
            case wsa.llwvm.utils.input.Keys.KEY_F9 -> "F9";
            case wsa.llwvm.utils.input.Keys.KEY_F10 -> "F10";
            case wsa.llwvm.utils.input.Keys.KEY_F11 -> "F11";
            case wsa.llwvm.utils.input.Keys.KEY_F12 -> "F12";
            default -> "Key " + key;
        };
    }

    public static void setKey(SettingValue<?> setting, int key) {
        if (setting instanceof KeyBindValue k) {
            k.set(key == wsa.llwvm.utils.input.Keys.KEY_ESCAPE
                    || key == wsa.llwvm.utils.input.Keys.KEY_BACKSPACE
                    || key == wsa.llwvm.utils.input.Keys.KEY_DELETE
                    ? wsa.llwvm.utils.input.Keys.KEY_UNKNOWN : key);
        }
    }

    public static void setText(SettingValue<?> setting, String text) {
        if (setting instanceof TextValue t) t.set(text);
    }

    public static void setColorComponent(SettingValue<?> setting, int component, float value) {
        if (!(setting instanceof ColorValue c)) return;
        int argb = c.get().getRGB();
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        int v = (int) Math.clamp(value * 255f, 0f, 255f);
        if (component == 0) r = v;
        else if (component == 1) g = v;
        else b = v;
        c.set(new java.awt.Color(r, g, b));
    }

    public static float colorComponent(SettingValue<?> setting, int component) {
        if (!(setting instanceof ColorValue c)) return 1f;
        int argb = c.get().getRGB();
        int v = component == 0 ? (argb >> 16) & 0xFF : component == 1 ? (argb >> 8) & 0xFF : argb & 0xFF;
        return v / 255f;
    }
}
