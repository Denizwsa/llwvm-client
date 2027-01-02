package gg.llwvm.core;

import java.util.Arrays;
import java.util.Locale;

/** Typed module settings with JSON-friendly string serialization. */
public abstract class Setting<T> {
    public final String name;
    public final T defaultValue;
    protected T value;
    public boolean visible = true;

    protected Setting(String name, T defaultValue) {
        this.name = name;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
    }

    public T get() { return value; }
    public void set(T value) { this.value = value; }
    public void reset() { value = defaultValue; }

    public abstract String serialize();
    public abstract void deserialize(String raw);

    public static final class Bool extends Setting<Boolean> {
        public Bool(String name, boolean defaultValue) { super(name, defaultValue); }
        @Override public String serialize() { return Boolean.toString(value); }
        @Override public void deserialize(String raw) { value = Boolean.parseBoolean(raw); }
        public void toggle() { value = !value; }
    }

    public static final class Choice extends Setting<String> {
        public final String[] options;

        public Choice(String name, String defaultValue, String... options) {
            super(name, defaultValue);
            this.options = options;
        }

        @Override public String serialize() { return value; }

        @Override public void deserialize(String raw) {
            value = raw;
        }

        public void cycle(int direction) {
            for (int i = 0; i < options.length; i++) {
                if (options[i].equals(value)) {
                    value = options[(i + direction + options.length) % options.length];
                    return;
                }
            }
            value = options.length == 0 ? defaultValue : options[0];
        }
    }

    public static final class Text extends Setting<String> {
        public Text(String name, String defaultValue) { super(name, defaultValue); }
        @Override public String serialize() { return value; }
        @Override public void deserialize(String raw) { value = raw; }
    }

    public static final class Number extends Setting<Double> {
        public final double min;
        public final double max;
        public final double step;

        public Number(String name, double defaultValue, double min, double max, double step) {
            super(name, defaultValue);
            this.min = min;
            this.max = max;
            this.step = step;
        }

        public float getFloat() { return value.floatValue(); }
        public int getInt() { return value.intValue(); }

        @Override public String serialize() { return Double.toString(value); }

        @Override public void deserialize(String raw) {
            try {
                value = clamp(Double.parseDouble(raw));
            } catch (NumberFormatException ignored) {
                reset();
            }
        }

        public void setClamped(double v) { value = clamp(v); }

        private double clamp(double v) { return Math.max(min, Math.min(max, v)); }

        public String display() {
            return step >= 1.0 ? String.format(Locale.US, "%.0f", value)
                    : String.format(Locale.US, "%.2f", value);
        }
    }

    public static final class Mode extends Setting<String> {
        public final String[] options;

        public Mode(String name, String defaultValue, String... options) {
            super(name, defaultValue);
            this.options = options;
            if (Arrays.stream(options).noneMatch(defaultValue::equals) && options.length > 0) {
                this.value = options[0];
            }
        }

        @Override public String serialize() { return value; }
        @Override public void deserialize(String raw) {
            if (Arrays.asList(options).contains(raw)) value = raw;
        }

        public void cycle(int dir) {
            if (options.length == 0) return;
            int idx = Arrays.asList(options).indexOf(value);
            value = options[(idx + dir + options.length) % options.length];
        }
    }

    public static final class Color extends Setting<Integer> {
        public Color(String name, int argb) { super(name, argb); }
        public int rgb() { return value & 0x00FFFFFF; }
        @Override public String serialize() { return Integer.toHexString(value); }
        @Override public void deserialize(String raw) {
            try {
                value = (int) Long.parseLong(raw, 16);
            } catch (NumberFormatException ignored) {
                reset();
            }
        }
    }

    public static final class Key extends Setting<Integer> {
        public Key(String name, int glfwKey) { super(name, glfwKey); }
        @Override public String serialize() { return Integer.toString(value); }
        @Override public void deserialize(String raw) {
            try {
                value = Integer.parseInt(raw);
            } catch (NumberFormatException ignored) {
                reset();
            }
        }
        public boolean isDown() {
            return value > 0 && com.mojang.blaze3d.platform.InputConstants.isKeyDown(value);
        }
    }
}
