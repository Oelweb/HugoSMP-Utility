package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.compat.Compat;
import de.hugoutility.core.Config;
import de.hugoutility.core.Modules;
import de.hugoutility.logic.EnchantMatch;
import de.hugoutility.logic.Money;
import de.hugoutility.logic.PriceBook;
import de.hugoutility.logic.Wish;
import de.hugoutility.logic.Worth;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** Matches items with their price. */
public final class ItemPrices {
    /** @param id as in the price key, without "minecraft:" */
    public record Enchantment(String id, String name, int max) {}

    /** Equal items in a shulker. @param value usual AH price of all of them, 0 if unknown */
    public record Content(String key, String name, int count, double value) {}

    private static final String FILLED = "|gefüllt"; // Stays German so that saved prices remain valid.
    /** Usual AH prices, because a page full of shulkers asks for hundreds of them again and again. */
    private static final Map<String, Double> USUAL = new HashMap<>();
    private static long usualAt;

    private ItemPrices() {}

    /** Enchantments this item can have; empty outside a world. */
    public static List<Enchantment> enchantmentsFor(String itemId) {
        ItemStack stack = icon(itemId);
        var level = Minecraft.getInstance().level;
        if (level == null || stack.isEmpty()) return List.of();
        return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements()
                .filter(e -> stack.is(Items.ENCHANTED_BOOK) || e.value().canEnchant(stack))
                .map(e -> new Enchantment(shortId(e.getRegisteredName()), e.value().description().getString(), e.value().getMaxLevel()))
                .sorted(Comparator.comparing(Enchantment::name)).toList();
    }

    /** How close an enchanted item is to having everything at the highest level; curses do not count. */
    public static EnchantMatch.Maxed maxed(ItemStack stack) {
        return maxed(stack, key(stack));
    }

    /** For an item that is only known by its key. */
    public static EnchantMatch.Maxed maxed(ItemStack stack, String key) {
        var level = Minecraft.getInstance().level;
        Map<String, Integer> have = EnchantMatch.parse(key);
        if (level == null || have.isEmpty() || stack.is(Items.ENCHANTED_BOOK)) return EnchantMatch.Maxed.NONE;
        Map<String, Holder<net.minecraft.world.item.enchantment.Enchantment>> all = new HashMap<>();
        Map<String, Integer> possible = new HashMap<>();
        level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements().filter(e -> !e.is(EnchantmentTags.CURSE) && e.value().canEnchant(stack)).forEach(e -> {
            all.put(shortId(e.getRegisteredName()), e);
            possible.put(shortId(e.getRegisteredName()), e.value().getMaxLevel());
        });
        return EnchantMatch.maxed(have, possible, (a, b) -> net.minecraft.world.item.enchantment.Enchantment.areCompatible(all.get(a), all.get(b)));
    }

    public static String enchantmentName(String id) {
        return Language.getInstance().getOrDefault("enchantment." + (id.contains(":") ? id.replace(':', '.') : "minecraft." + id), id);
    }

    /** What to type into the search of the server for exactly this variant. It finds enchantments by the words of their ID. */
    public static String searchTerm(String key) {
        StringBuilder term = new StringBuilder(Copy.searchName(icon(key.split("\\|")[0])));
        EnchantMatch.parse(key).forEach((id, level) -> term.append(' ').append(id.replace('_', ' ')).append(level > 0 ? " " + level : ""));
        return term.toString();
    }

    /** "mace wind burst 3" in the game language or English; null if it is something else. */
    static Wish wish(String text) {
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        Map<String, String> items = new HashMap<>(), enchantments = new HashMap<>();
        BuiltInRegistries.ITEM.forEach(i -> {
            String id = BuiltInRegistries.ITEM.getKey(i).toString();
            for (String name : List.of(Language.getInstance().getOrDefault(i.getDescriptionId()), Copy.translate(i.getDescriptionId()), shortId(id))) items.put(Wish.plain(name), id);
        });
        level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements().map(e -> shortId(e.getRegisteredName())).filter(id -> !id.contains(":")).forEach(id -> {
            for (String name : List.of(enchantmentName(id), Copy.translate("enchantment.minecraft." + id), id)) enchantments.put(Wish.plain(name), id);
        });
        return Wish.parse(text, items, enchantments);
    }

    private static String shortId(String registered) {
        return registered.replaceFirst("^minecraft:", "");
    }

    public static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    /** Enchantments, potion type and shulker contents change the price, so they belong to the key. */
    public static String key(ItemStack stack) {
        StringBuilder key = new StringBuilder(id(stack));
        String ench = enchantments(stack).map(s -> s.replace(' ', '=')).collect(Collectors.joining(","));
        if (!ench.isEmpty()) key.append('|').append(ench);
        var potion = stack.get(DataComponents.POTION_CONTENTS);
        if (potion != null && potion.potion().isPresent()) key.append('|').append(potion.potion().get().getRegisteredName());
        if (contents(stack).findAny().isPresent()) key.append(FILLED);
        if (stack.is(Items.SPAWNER) || stack.is(Items.PLAYER_HEAD)) key.append('|').append(Money.clean(stack.getHoverName().getString()));
        return key.toString();
    }

    private static Stream<String> enchantments(ItemStack stack) {
        return Stream.of(DataComponents.ENCHANTMENTS, DataComponents.STORED_ENCHANTMENTS)
                .map(type -> stack.getOrDefault(type, ItemEnchantments.EMPTY))
                .flatMap(e -> e.entrySet().stream())
                .map(e -> shortId(e.getKey().getRegisteredName()) + " " + e.getIntValue())
                .sorted();
    }

    public static String name(ItemStack stack) {
        String name = stack.is(Items.SPAWNER) || stack.is(Items.PLAYER_HEAD) || stack.has(DataComponents.POTION_CONTENTS)
                ? Money.clean(stack.getHoverName().getString()) : stack.getItemName().getString();
        String ench = enchantments(stack).collect(Collectors.joining(", "));
        if (contents(stack).findAny().isPresent()) name += t(" (filled)");
        return ench.isEmpty() ? name : name + " [" + ench + "]";
    }

    /** Name for a key without the item itself, in the same form as name(). */
    static String nameOf(String key) {
        ItemStack stack = icon(key.split("\\|")[0]);
        String name = stack.getItemName().getString(), ench = EnchantMatch.parse(key).entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining(", "));
        int last = key.lastIndexOf('|');
        if (ench.isEmpty() && last > 0) {
            // As the game names it: the longer and stronger ones have no name of their own.
            String potion = shortId(key.substring(last + 1)).replaceFirst("^(long|strong)_", "");
            name = Language.getInstance().getOrDefault(stack.getItem().getDescriptionId() + ".effect." + potion, name);
        }
        return ench.isEmpty() ? name : name + " [" + ench + "]";
    }

    /** All Minecraft items: ID → name in the game language. */
    public static Map<String, String> catalog() {
        Map<String, String> out = new LinkedHashMap<>();
        BuiltInRegistries.ITEM.forEach(i -> out.put(BuiltInRegistries.ITEM.getKey(i).toString(), Language.getInstance().getOrDefault(i.getDescriptionId())));
        out.remove("minecraft:air");
        return out;
    }

    public static ItemStack icon(String itemId) {
        Identifier id = Identifier.tryParse(itemId);
        return id == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.getValue(id));
    }

    public static List<String> lore(ItemStack stack) {
        var lore = stack.get(DataComponents.LORE);
        return lore == null ? List.of() : lore.lines().stream().map(Component::getString).toList();
    }

    public static Stream<ItemStack> contents(ItemStack stack) {
        ItemContainerContents c = stack.get(DataComponents.CONTAINER);
        return c == null ? Stream.empty() : Compat.contents(c).filter(s -> !s.isEmpty());
    }

    /** All filled boxes share one key, so their prices say nothing about each other. */
    public static boolean filled(String key) {
        return key.endsWith(FILLED);
    }

    /** What is inside, the most valuable first. */
    public static List<Content> inside(ItemStack stack) {
        Map<String, Content> all = new LinkedHashMap<>();
        contents(stack).forEach(s -> all.merge(key(s), new Content(key(s), name(s), s.getCount(), market(s) * s.getCount()),
                (a, b) -> new Content(a.key, a.name, a.count + b.count, a.value + b.value)));
        return all.values().stream().sorted(Comparator.comparingDouble(Content::value).reversed()).toList();
    }

    /** What one of them usually costs in the AH: with something inside the contents count. -1 if there is too little to compare. */
    public static double usual(ItemStack stack) {
        String key = key(stack);
        if (filled(key)) {
            double sum = contents(stack).mapToDouble(s -> market(s) * s.getCount()).sum();
            return sum > 0 ? sum : -1;
        }
        PriceBook.Entry e = Config.prices.items.get(key);
        long now = System.currentTimeMillis();
        return e == null || PriceBook.samples(e, now, window()) < 3 ? -1 : PriceBook.median(e, now, window());
    }

    /** Whether the price of everything inside is known. */
    static boolean known(ItemStack stack) {
        return contents(stack).allMatch(s -> market(s) > 0);
    }

    private static double market(ItemStack stack) {
        long now = System.currentTimeMillis();
        if (now - usualAt > 2000) {
            usualAt = now;
            USUAL.clear();
        }
        double exact = USUAL.computeIfAbsent(key(stack), k -> Config.prices.usual(k, now, window()));
        return exact > 0 ? exact : USUAL.computeIfAbsent(id(stack), k -> Config.prices.usual(k, now, window()));
    }

    public static PriceBook.Entry entry(ItemStack stack) {
        return Config.prices.items.get(key(stack));
    }

    public static long window() {
        return Math.round(Modules.MARKET_AGE.value) * 60_000L;
    }

    /** Value of the whole stack including contents; unknown items count as 0. */
    public static double value(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        List<ItemStack> inside = contents(stack).toList();
        return inside.stream().mapToDouble(ItemPrices::value).sum() * stack.getCount() + unit(stack, !inside.isEmpty()) * stack.getCount();
    }

    /** @param box price without the contents */
    private static double unit(ItemStack stack, boolean box) {
        double exact = box ? 0 : unit(key(stack));
        // An enchanted item is worth at least as much as the plain one.
        double price = exact > 0 ? exact : unit(id(stack));
        return Modules.VALUE_SELL.value ? Math.max(price, Worth.of(id(stack))) : price;
    }

    private static double unit(String key) {
        PriceBook.Entry e = Config.prices.items.get(key);
        if (e == null) return 0;
        long now = System.currentTimeMillis();
        double ah = 0, ordered = 0;
        if (Modules.VALUE_AH.value) {
            double low = PriceBook.low(e, now, window());
            ah = Config.prices.usual(key, now, window());
            if (Modules.VALUE_BASIS.value.equals("AH lowest price") && low > 0) ah = Math.min(low, ah);
        }
        if (Modules.VALUE_ORDER.value) {
            PriceBook.Order order = PriceBook.bestOrder(e, now, window());
            ordered = order != null ? order.unit : e.orders.stream().mapToDouble(o -> o.unit).max().orElse(0);
        }
        return Math.max(ah, ordered);
    }

    /** Items without any price, also inside shulkers; an empty box does not matter. */
    public static Stream<ItemStack> unpriced(ItemStack stack) {
        List<ItemStack> inside = contents(stack).toList();
        if (!inside.isEmpty()) return inside.stream().flatMap(ItemPrices::unpriced);
        return stack.isEmpty() || unit(stack, false) > 0 ? Stream.empty() : Stream.of(stack);
    }
}
