package de.hugoutility.logic;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Properties;

/** What the server pays for an item in /sell, without the personal multiplier. */
public final class Worth {
    // shortcut: a fixed list from /worth, read it again once the server changes its prices.
    private static final Properties PRICES = load();

    private Worth() {}

    private static Properties load() {
        try (InputStream in = Worth.class.getResourceAsStream("worth.properties")) {
            Properties prices = new Properties();
            prices.load(in);
            return prices;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** @param item ID like "minecraft:elytra"; 0 if the server does not buy it */
    public static double of(String item) {
        return Double.parseDouble(PRICES.getProperty(item.replaceFirst("^minecraft:", ""), "0"));
    }
}
