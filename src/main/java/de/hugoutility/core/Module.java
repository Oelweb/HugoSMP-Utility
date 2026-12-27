package de.hugoutility.core;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

public final class Module {
    public enum Category {
        SEARCH("Suchen", Items.SPYGLASS), TRADE("Handel", Items.EMERALD), MONEY("Geld", Items.GOLD_INGOT),
        HUD("HUD", Items.PAINTING), CHAT("Chat", Items.WRITABLE_BOOK), COMFORT("Komfort", Items.FEATHER);

        public final String title;
        public final Item icon;

        Category(String title, Item icon) {
            this.title = title;
            this.icon = icon;
        }
    }

    public final String id, name, brief, description;
    public final Category category;
    public final Item icon;
    public final List<Setting<?>> settings = new ArrayList<>();
    public final boolean onByDefault;
    public boolean on, favorite;

    Module(Category category, String id, String name, Item icon, boolean on, String brief, String description) {
        this.category = category;
        this.id = id;
        this.name = name;
        this.icon = icon;
        this.on = on;
        this.onByDefault = on;
        this.brief = brief;
        this.description = description;
    }

    /** Erste Taste des Moduls für die Anzeige auf der Karte oder null. */
    public Setting.Key hotkey() {
        for (Setting<?> s : settings) if (s instanceof Setting.Key k) return k;
        return null;
    }

    private <S extends Setting<?>> S add(S s) {
        settings.add(s);
        return s;
    }

    Setting.Bool bool(String id, String name, boolean value) {
        return add(new Setting.Bool(id, name, value));
    }

    Setting.Num num(String id, String name, double value, double min, double max, double step, String unit) {
        return add(new Setting.Num(id, name, value, min, max, step, unit));
    }

    Setting.Choice choice(String id, String name, String... options) {
        return add(new Setting.Choice(id, name, options));
    }

    Setting.Text text(String id, String name, String value) {
        return add(new Setting.Text(id, name, value));
    }

    Setting.Key key(String id, String name, String value) {
        return add(new Setting.Key(id, name, value));
    }
}
