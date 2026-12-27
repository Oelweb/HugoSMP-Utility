package de.hugoutility.core;

import static de.hugoutility.core.Lang.t;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.logic.Money;
import java.util.List;
import java.util.Locale;

public abstract class Setting<T> {
    public final String id;
    public final String name;
    public T value;

    protected Setting(String id, String name, T value) {
        this.id = id;
        this.name = name;
        this.value = value;
    }

    /** Does the stored type match? Protects against broken files and foreign profile codes. */
    boolean accepts(JsonElement json) {
        if (!json.isJsonPrimitive()) return false;
        JsonPrimitive p = json.getAsJsonPrimitive();
        return value instanceof Boolean ? p.isBoolean() : value instanceof Number ? p.isNumber() : p.isString();
    }

    abstract JsonElement save();

    abstract void load(JsonElement json);

    public static final class Bool extends Setting<Boolean> {
        public Bool(String id, String name, boolean value) {
            super(id, name, value);
        }

        @Override
        JsonElement save() {
            return new JsonPrimitive(value);
        }

        @Override
        void load(JsonElement json) {
            value = json.getAsBoolean();
        }
    }

    public static final class Num extends Setting<Double> {
        public final double min, max, step;
        public final String unit;

        public Num(String id, String name, double value, double min, double max, double step, String unit) {
            super(id, name, value);
            this.min = min;
            this.max = max;
            this.step = step;
            this.unit = unit;
        }

        public void set(double v) {
            value = Math.clamp(Math.round(v / step) * step, min, max);
        }

        public String display() {
            return (step >= 1 ? String.valueOf(Math.round(value)) : String.format(Money.locale, "%.1f", value)) + unit;
        }

        @Override
        JsonElement save() {
            return new JsonPrimitive(value);
        }

        @Override
        void load(JsonElement json) {
            set(json.getAsDouble());
        }
    }

    public static final class Choice extends Setting<String> {
        public final List<String> options;

        public Choice(String id, String name, String... options) {
            super(id, name, options[0]);
            this.options = List.of(options);
        }

        public void next() {
            value = options.get((options.indexOf(value) + 1) % options.size());
        }

        @Override
        JsonElement save() {
            return new JsonPrimitive(value);
        }

        @Override
        void load(JsonElement json) {
            String known = Lang.option(options, json.getAsString());
            if (known != null) value = known;
        }
    }

    public static final class Text extends Setting<String> {
        public Text(String id, String name, String value) {
            super(id, name, value);
        }

        @Override
        JsonElement save() {
            return new JsonPrimitive(value);
        }

        @Override
        void load(JsonElement json) {
            value = json.getAsString();
        }
    }

    /** Key as a name ("key.keyboard.c") because the numeric codes changed in 26.3. With "ctrl+" in front only together with CTRL. */
    public static final class Key extends Setting<String> {
        public static final String NONE = "key.keyboard.unknown";

        public Key(String id, String name, String value) {
            super(id, name, value);
        }

        public boolean ctrl() {
            return value.startsWith("ctrl+");
        }

        private String keyName() {
            return ctrl() ? value.substring(5) : value;
        }

        public boolean bound() {
            return !keyName().equals(NONE);
        }

        public InputConstants.Key key() {
            try {
                return InputConstants.getKey(keyName());
            } catch (IllegalArgumentException e) {
                return InputConstants.UNKNOWN;
            }
        }

        public String display() {
            if (!bound()) return t("none");
            return (ctrl() ? t("CTRL + ") : "") + key().getDisplayName().getString().toUpperCase(Locale.ROOT);
        }

        @Override
        JsonElement save() {
            return new JsonPrimitive(value);
        }

        @Override
        void load(JsonElement json) {
            value = json.getAsString();
        }
    }
}
