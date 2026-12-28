package de.hugoutility.logic;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * An item with certain enchantments, as somebody types it: "mace wind burst 3". An enchantment alone means the book.
 *
 * @param enchantments ID → level, 0 for any level
 */
public record Wish(String item, Map<String, Integer> enchantments) {
    private static final String BOOK = "minecraft:enchanted_book";

    /** Form in which names are compared, so that "Windburst" finds "Wind Burst". */
    public static String plain(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[\\s_-]+", "");
    }

    /**
     * @param items        plain name → ID
     * @param enchantments plain name → ID
     * @return null if a word is unknown or no enchantment is mentioned
     */
    public static Wish parse(String text, Map<String, String> items, Map<String, String> enchantments) {
        String[] words = text.strip().toLowerCase(Locale.ROOT).split("[\\s,]+");
        String item = null;
        Map<String, Integer> found = new TreeMap<>();
        for (int i = 0; i < words.length;) {
            int end = words.length;
            String enchantment = null, name = null;
            for (; end > i; end--) {
                String part = plain(String.join("", Arrays.copyOfRange(words, i, end)));
                enchantment = enchantments.get(part);
                name = items.get(part);
                if (enchantment != null || name != null) break;
            }
            if (end == i || enchantment == null && item != null) return null;
            i = end;
            if (enchantment == null) {
                item = name;
                continue;
            }
            int level = i < words.length ? level(words[i]) : 0;
            if (level > 0) i++;
            found.put(enchantment, level);
        }
        if (found.isEmpty()) return null;
        return new Wish(item == null || item.equals("minecraft:book") ? BOOK : item, found);
    }

    private static int level(String word) {
        int roman = List.of("i", "ii", "iii", "iv", "v").indexOf(word) + 1;
        return roman > 0 ? roman : word.matches("[1-9]\\d?") ? Integer.parseInt(word) : 0;
    }

    public boolean matches(String key) {
        return PriceBook.same(item, true, key) && EnchantMatch.AT_LEAST.matches(enchantments, EnchantMatch.parse(key));
    }

    /** Same form as the price keys. */
    public String key() {
        return item + "|" + enchantments.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining(","));
    }
}
