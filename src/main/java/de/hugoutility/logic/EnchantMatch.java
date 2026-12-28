package de.hugoutility.logic;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import java.util.regex.Pattern;

/** How closely the enchantments of an item have to match the wanted ones (ID → level). */
public enum EnchantMatch {
    AT_LEAST("at least", "Higher levels and more enchantments are fine"),
    ROUGHLY("roughly", "1 level lower is fine; from 3 on one may be missing"),
    EXACTLY("exactly", "Only these, nothing else");

    private static final Pattern PART = Pattern.compile("[a-z0-9_.:/-]+=\\d{1,3}(,[a-z0-9_.:/-]+=\\d{1,3})*");

    public final String title, hint;

    EnchantMatch(String title, String hint) {
        this.title = title;
        this.hint = hint;
    }

    public boolean matches(Map<String, Integer> wanted, Map<String, Integer> have) {
        if (this == EXACTLY) return wanted.equals(have);
        int lower = this == ROUGHLY ? 1 : 0;
        long missing = wanted.entrySet().stream().filter(w -> have.getOrDefault(w.getKey(), 0) < Math.max(1, w.getValue() - lower)).count();
        return missing <= (this == ROUGHLY && wanted.size() >= 3 ? 1 : 0);
    }

    /** @param total what the item could have at the highest level next to what is already on it @param open highest level of what is missing or too low */
    public record Maxed(int count, int total, Map<String, Integer> open) {
        public static final Maxed NONE = new Maxed(0, 0, Map.of());

        public boolean full() {
            return total > 0 && count == total;
        }

        public double share() {
            return total == 0 ? 0 : (double) count / total;
        }
    }

    /** @param possible highest level of everything the item can have @param together can both be on one item? */
    public static Maxed maxed(Map<String, Integer> have, Map<String, Integer> possible, BiPredicate<String, String> together) {
        int count = 0, total = 0;
        Map<String, Integer> open = new TreeMap<>();
        for (Map.Entry<String, Integer> p : possible.entrySet()) {
            boolean there = have.containsKey(p.getKey());
            // Infinity rules out Mending: a bow with either of them can be complete.
            if (!there && have.keySet().stream().anyMatch(h -> possible.containsKey(h) && !together.test(p.getKey(), h))) continue;
            total++;
            if (there && have.get(p.getKey()) >= p.getValue()) count++;
            else open.put(p.getKey(), p.getValue());
        }
        return new Maxed(count, total, open);
    }

    /** Enchantments in a price key such as "minecraft:elytra|mending=1,unbreaking=3". */
    public static Map<String, Integer> parse(String key) {
        Map<String, Integer> out = new TreeMap<>();
        String[] parts = key.split("\\|");
        if (parts.length < 2 || !PART.matcher(parts[1]).matches()) return out;
        for (String e : parts[1].split(",")) out.put(e.substring(0, e.indexOf('=')), Integer.parseInt(e.substring(e.indexOf('=') + 1)));
        return out;
    }
}
