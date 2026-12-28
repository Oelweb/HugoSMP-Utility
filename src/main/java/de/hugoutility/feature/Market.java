package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.compat.Compat;
import de.hugoutility.core.Config;
import de.hugoutility.core.Modules;
import de.hugoutility.gui.LiveScreen;
import de.hugoutility.gui.Theme;
import de.hugoutility.logic.EnchantMatch;
import de.hugoutility.logic.LoreParser;
import de.hugoutility.logic.Money;
import de.hugoutility.logic.PriceBook;
import de.hugoutility.logic.PriceRule;
import de.hugoutility.logic.SharedPrice;
import de.hugoutility.logic.Worth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;

/** Recognizes /ah, /order and /sell, records prices and warns about misclicks. */
public final class Market {
    public enum Context { NONE, AH, ORDER, SELL }

    private static final Pattern AH_TITLE = Pattern.compile("auktion|auction|\\bah\\b");
    private static final Pattern ORDER_TITLE = Pattern.compile("\\borders?\\b|kaufauftr|auftrag|aufträge");
    private static final Pattern SELL_TITLE = Pattern.compile("^(verkauf|sell)");
    private static final Pattern NOT_A_LIST = Pattern.compile(
            "dein|eigene|\\byour|\\bmy\\b|bestätig|confirm|erstell|create|verkauf|sell|abgelaufen|expired|gekauft|abhol|liefer|histor|verlauf");
    private static final Pattern SELLING = Pattern.compile("erstell|create|verkauf|\\bsell|einstell|\\blist\\b");
    private static final Pattern CONFIRM = Pattern.compile("bestätig|confirm|erstell|einstell|akzept|accept");

    /** Matching listings on one page, so that they become a single ping. */
    private record Found(String name, double unit, int count) {}

    private static final long ANY_PAUSE = 5 * 60_000, CHAT_PAUSE = 10_000, FRESH = 2 * 60_000;
    private static final Set<ItemStack> SCANNED = Collections.newSetFromMap(new IdentityHashMap<>());
    private static Context context = Context.NONE;
    private static Context commandContext = Context.NONE;
    private static boolean list;
    private static boolean ender, enderCommand;
    private static Screen current;
    private static String title = "";
    private static long commandAt, closedAt;
    private static String warned = "";
    private static long warnedAt;

    private Market() {}

    /** Remembers the command in case the screen title gives nothing away. */
    static void onCommand(String command) {
        String name = command.strip().split("\\s+")[0].toLowerCase(Locale.ROOT);
        commandContext = switch (name) {
            case "ah", "auction", "auctionhouse", "auktion", "auktionshaus" -> Context.AH;
            case "order", "orders" -> Context.ORDER;
            case "sell" -> Context.SELL;
            default -> Context.NONE;
        };
        enderCommand = Set.of("ec", "echest", "enderchest", "endertruhe").contains(name);
        commandAt = System.currentTimeMillis();
    }

    /** The open window is the ender chest. */
    static boolean enderChest() {
        return ender;
    }

    /** The title may give nothing away, so the block in front of the player counts as well. */
    private static boolean atEnderChest() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.hitResult instanceof BlockHitResult hit && mc.level.getBlockState(hit.getBlockPos()).is(Blocks.ENDER_CHEST);
    }

    public static Context context() {
        return context;
    }

    public static void onScreen(Screen screen) {
        // Only the window size changed, or our window shows the page that is still open.
        if (screen == current || screen instanceof LiveScreen) return;
        if (!(screen instanceof AbstractContainerScreen<?> container) || screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen) {
            context = Context.NONE;
            ender = false;
            current = screen;
            return;
        }
        long now = System.currentTimeMillis();
        title = Money.clean(screen.getTitle().getString()).toLowerCase(Locale.ROOT);
        boolean subPage = now - closedAt <= 1000, asked = now - commandAt < 3000;
        // The second check covers every other game language.
        boolean named = LoreParser.enderChest(title) || title.equalsIgnoreCase(Component.translatable("container.enderchest").getString());
        if (AH_TITLE.matcher(title).find()) context = Context.AH;
        else if (ORDER_TITLE.matcher(title).find()) context = Context.ORDER;
        else if (SELL_TITLE.matcher(title).find() && !(subPage && context == Context.AH)) context = Context.SELL;
        else if (asked && commandContext != Context.NONE) context = commandContext;
        else if (!subPage || named || asked && enderCommand) context = Context.NONE;
        ender = context == Context.NONE && (named || asked && enderCommand || subPage && ender || !asked && atEnderChest());
        commandAt = 0; // Only for the first window, the next one may be something else.
        list = (context == Context.AH || context == Context.ORDER) && !NOT_A_LIST.matcher(title).find();
        current = screen;
        SCANNED.clear();
        Live.take(container, list);
        ScreenEvents.remove(screen).register(s -> closedAt = System.currentTimeMillis());
    }

    public static void tick() {
        Screen shown = Compat.screen();
        if (shown == null || shown != current && !(shown instanceof LiveScreen && Live.open())) return;
        if (context == Context.SELL) Wallet.selling();
        if (!list || !(current instanceof AbstractContainerScreen<?> screen)) return;
        long now = System.currentTimeMillis();
        boolean scanned = false;
        Map<Config.Alert, Found> found = new LinkedHashMap<>();
        List<Runnable> checks = new ArrayList<>(); // Only the whole page shows what is a joke offer.
        for (Slot slot : screen.getMenu().slots) {
            ItemStack stack = slot.getItem();
            if (stack.isEmpty() || slot.container == Minecraft.getInstance().player.getInventory() || !SCANNED.add(stack)) continue;
            scanned = true;
            List<String> lore = ItemPrices.lore(stack);
            if (context == Context.AH) {
                LoreParser.Listing p = LoreParser.listing(lore, stack.getCount());
                if (p == null) continue;
                String key = ItemPrices.key(stack), name = ItemPrices.name(stack);
                if (Config.prices.addListing(key, ItemPrices.id(stack), name, p, stack.getCount(), now)) checks.add(() -> checkAlerts(key, name, p, found));
                Sharing.saw(new SharedPrice(false, key, stack.getCount(), p.total(), Config.prices.twin(key, p, stack.getCount(), now), 0));
            } else {
                LoreParser.Order p = LoreParser.order(lore);
                if (p == null) continue;
                Config.prices.addOrder(ItemPrices.key(stack), ItemPrices.id(stack), ItemPrices.name(stack), p, now);
                Sharing.saw(new SharedPrice(true, ItemPrices.key(stack), p.remaining(), p.unit(), 0, 0));
            }
        }
        report(checks, found, now);
        if (scanned) checkRisen(now);
    }

    /** Prices other players saw. Alerts only ring for what was there a moment ago. */
    static void shared(List<SharedPrice> prices) {
        long now = System.currentTimeMillis();
        Map<Config.Alert, Found> found = new LinkedHashMap<>();
        List<Runnable> checks = new ArrayList<>();
        for (SharedPrice p : prices) {
            String item = p.key().split("\\|")[0];
            if (ItemPrices.icon(item).isEmpty()) continue; // From a newer Minecraft version.
            PriceBook.Entry known = Config.prices.items.get(p.key());
            String name = known != null ? known.name : ItemPrices.nameOf(p.key());
            if (Config.prices.addShared(p, item, name, now) && !p.order() && p.age() * 1000 < FRESH) {
                checks.add(() -> checkAlerts(p.key(), name, new LoreParser.Listing(p.price() / p.amount(), p.price(), ""), found));
            }
        }
        report(checks, found, now);
        if (!prices.isEmpty()) checkRisen(now);
    }

    private static void report(List<Runnable> checks, Map<Config.Alert, Found> found, long now) {
        checks.forEach(Runnable::run);
        found.forEach((a, f) -> {
            if (a.rule == PriceRule.ANY && now - a.pinged < ANY_PAUSE) return;
            a.pinged = now;
            ping(a, f.name, f.unit, f.count, "ah", now);
        });
    }

    private static void checkAlerts(String key, String name, LoreParser.Listing p, Map<Config.Alert, Found> found) {
        if (!Modules.MARKET.on || !Modules.MARKET_ALERTS.value) return;
        for (Config.Alert a : Config.alerts) {
            if (!fits(a, key, p.unit())) continue;
            found.merge(a, new Found(name, p.unit(), 1), (x, y) -> new Found(x.unit <= y.unit ? x.name : y.name, Math.min(x.unit, y.unit), x.count + 1));
        }
    }

    private static boolean fits(Config.Alert a, String key, double unit) {
        return a.rule != PriceRule.ABOVE && a.is(key) && a.rule.matches(unit, a.max, Modules.MARKET_ABOUT.value)
                && (a.jokes || unit <= Config.prices.jokeLimit(key, System.currentTimeMillis(), ItemPrices.window()));
    }

    /** All prices an alert looks at; null if nothing is known. */
    public static PriceBook.Entry known(Config.Alert a) {
        return a.jokes ? Config.prices.find(a::is) : Config.prices.findSerious(a::is, System.currentTimeMillis(), ItemPrices.window());
    }

    /** The alert in words, e.g. "$1.5K or less · Sharpness 5". */
    public static String label(Config.Alert a) {
        String price = t(a.rule.words, Money.format(a.max)), ench = a.match == null ? "" : enchantments(a.match, a.enchantments);
        return price + (ench.isEmpty() ? "" : " · " + ench) + (a.jokes ? "" : " · " + t("no joke offers"));
    }

    /** Empty if any enchantment will do. */
    public static String enchantments(EnchantMatch match, Map<String, Integer> wanted) {
        if (wanted.isEmpty()) return match == EnchantMatch.EXACTLY ? t("unenchanted") : "";
        String names = wanted.entrySet().stream().map(e -> ItemPrices.enchantmentName(e.getKey()) + (e.getValue() > 1 ? " " + e.getValue() : "")).collect(Collectors.joining(", "));
        return match == EnchantMatch.AT_LEAST ? names : t(match.title) + " " + names;
    }

    /** Toast with sound plus a chat line: clicking it searches for the item. */
    private static void ping(Config.Alert a, String name, double unit, int count, String command, long now) {
        ItemStack icon = ItemPrices.icon(a.key.split("\\|")[0]);
        String title = t(a.rule.news, name), price = t("%s each", Money.format(unit)) + (count > 1 ? " · " + t("%s listings", count) : "");
        Toasts.alarm(icon, title, price + (a.rule == PriceRule.ANY ? "" : " · " + t("wanted: %s", label(a))), a.sound);
        if (!Modules.MARKET_CHAT.value || now - a.chatted < CHAT_PAUSE) return;
        a.chatted = now;
        String search = "/" + Copy.searchCommand(command, icon);
        Compat.chat(Component.empty().append(Players.logo()).append(Component.literal(" " + title + " ").withStyle(ChatFormatting.WHITE))
                .append(Component.literal(price + " ").withStyle(ChatFormatting.GREEN))
                .append(Component.literal(t("[Open]")).withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD))
                .withStyle(s -> s.withClickEvent(new ClickEvent.RunCommand(search)).withHoverEvent(new HoverEvent.ShowText(Component.literal(t("Click: %s", search))))));
    }

    /** Check "above" only after the whole page has been read, otherwise the cheapest listing might be missing. */
    private static void checkRisen(long now) {
        if (!Modules.MARKET.on || !Modules.MARKET_ALERTS.value) return;
        for (Config.Alert a : Config.alerts) {
            PriceBook.Entry e = a.rule == PriceRule.ABOVE ? known(a) : null;
            if (a.rule != PriceRule.ABOVE || e == null) continue;
            double price = PriceBook.reached(e, a.rule, a.max, 0, now, ItemPrices.window());
            if (price > 0 && !a.reported) {
                PriceBook.Order o = PriceBook.bestOrder(e, now, ItemPrices.window());
                ping(a, a.name, price, 1, o != null && o.unit == price ? "order" : "ah", now);
            }
            a.reported = price > 0;
        }
    }

    /** Outline color for a listing or 0. */
    static int highlight(AbstractContainerScreen<?> screen, ItemStack stack, List<Config.Want> open) {
        if (!list || screen != current || stack.isEmpty()) return 0;
        List<String> lore = ItemPrices.lore(stack);
        if (context == Context.ORDER) {
            LoreParser.Order o = LoreParser.order(lore);
            if (o == null) return 0;
            String key = ItemPrices.key(stack);
            return Config.alerts.stream().anyMatch(a -> a.rule == PriceRule.ABOVE && a.is(key) && o.unit() >= a.max) ? Theme.GREEN : 0;
        }
        LoreParser.Listing p = LoreParser.listing(lore, stack.getCount());
        if (p == null) return 0;
        String key = ItemPrices.key(stack);
        if (Config.alerts.stream().anyMatch(a -> fits(a, key, p.unit()))) return Theme.GREEN;
        if (open.stream().anyMatch(w -> w.is(key) && (w.max <= 0 || p.unit() <= w.max))) return Theme.PURPLE;
        return Modules.HIGHLIGHT_DEALS.value && PriceBook.isDeal(p.unit(), trustedMedian(stack)) ? Theme.YELLOW : 0;
    }

    static void tooltip(ItemStack stack, List<Component> lines) {
        // The creative search index requests tooltips from another thread.
        if (!Modules.TOOLTIP.on && !Modules.SELL_HELP.on || stack.isEmpty() || !Minecraft.getInstance().isSameThread()) return;
        long now = System.currentTimeMillis(), window = ItemPrices.window();
        PriceBook.Entry e = ItemPrices.entry(stack);
        LoreParser.Listing here = context == Context.AH && list && Compat.screen() == current
                ? LoreParser.listing(ItemPrices.lore(stack), stack.getCount()) : null;
        double median = e == null ? -1 : PriceBook.median(e, now, window);
        List<Component> add = new ArrayList<>();
        if (Modules.TOOLTIP.on) {
            if (here != null && stack.getCount() > 1) add.add(line(t("Unit price: "), Money.format(here.unit()), ChatFormatting.GREEN));
            if (here != null && median > 0 && PriceBook.samples(e, now, window) >= 3) {
                long percent = Math.round((here.unit() / median - 1) * 100);
                add.add(line(t("vs. median: "), (percent > 0 ? "+" : "") + percent + " %", percent > 0 ? ChatFormatting.RED : ChatFormatting.GREEN));
                if (PriceBook.isDeal(here.unit(), median)) add.add(Component.literal(t("★ Good deal")).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
            }
            if (e != null) {
                double low = PriceBook.low(e, now, window);
                if (low > 0 && Modules.TOOLTIP_AH.value) {
                    add.add(line("AH: ", t("%s each", Money.format(low)) + " · " + age(now - PriceBook.lastSeen(e)), ChatFormatting.GREEN));
                    if (Modules.TOOLTIP_STACK.value && stack.getCount() > 1 && here == null) {
                        add.add(line("Stack: ", Money.format(low * stack.getCount()), ChatFormatting.GREEN));
                    }
                }
                PriceBook.Order o = PriceBook.bestOrder(e, now, window);
                if (o != null && Modules.TOOLTIP_ORDER.value) add.add(line("Order: ", t("%s each", Money.format(o.unit)) + stackValue(stack, o.unit), ChatFormatting.LIGHT_PURPLE));
            }
            double worth = Worth.of(ItemPrices.id(stack));
            if (worth > 0 && here == null && Modules.TOOLTIP_SELL.value) add.add(line("/sell: ", t("%s each", Money.format(worth)) + stackValue(stack, worth), ChatFormatting.AQUA));
        }
        if (here == null && Modules.SELL_HELP.on) {
            double total = SellHelp.total(stack);
            if (total >= 1) add.add(line(t("Sell for: "), Money.format(total) + (stack.getCount() > 1 ? " (" + stack.getCount() + "x)" : ""), ChatFormatting.YELLOW));
        }
        lines.addAll(add);
    }

    private static String stackValue(ItemStack stack, double unit) {
        return Modules.TOOLTIP_STACK.value && stack.getCount() > 1 ? " · " + stack.getCount() + "x " + Money.format(unit * stack.getCount()) : "";
    }

    private static Component line(String label, String value, ChatFormatting color) {
        return Component.literal(label).withStyle(ChatFormatting.GRAY).append(Component.literal(value).withStyle(color));
    }

    public static String age(long ms) {
        long min = ms / 60_000;
        return min < 1 ? t("just now") : min < 60 ? t("%s min ago", min) : min < 48 * 60 ? t("%s h ago", min / 60) : t("%s days ago", min / 1440);
    }

    /** @return false stops the click */
    public static boolean allowClick(AbstractContainerScreen<?> screen, Slot slot) {
        if (!Modules.GUARD.on || context != Context.AH || slot == null || !slot.hasItem()
                || slot.container == Minecraft.getInstance().player.getInventory()) return true;
        ItemStack stack = slot.getItem();
        if (list) {
            LoreParser.Listing p = LoreParser.listing(ItemPrices.lore(stack), stack.getCount());
            double median = trustedMedian(stack);
            if (p == null || median <= 0 || p.unit() <= median * Modules.GUARD_HIGH.value / 100) return true;
            return confirmed("buy" + slot.index + p.total(),
                    t("Expensive! %s each, usually %s. Click again to buy.", Money.format(p.unit()), Money.format(median)));
        }
        String button = Money.clean(stack.getHoverName().getString()).toLowerCase(Locale.ROOT);
        if (!CONFIRM.matcher(button).find() || !SELLING.matcher(title + " " + button).find()) return true;
        for (Slot other : screen.getMenu().slots) {
            ItemStack sold = other.getItem();
            if (sold.isEmpty() || other == slot || other.container == Minecraft.getInstance().player.getInventory()) continue;
            double median = trustedMedian(sold);
            if (median <= 0) continue;
            List<String> lore = new ArrayList<>(ItemPrices.lore(sold));
            lore.addAll(ItemPrices.lore(stack));
            LoreParser.Listing p = LoreParser.listing(lore, sold.getCount());
            if (p != null && !allowSale(p.unit(), median)) return false;
        }
        return true;
    }

    /** /ah sell <price> with the item in hand. */
    static boolean allowSellCommand(String[] args) {
        if (!Modules.GUARD.on || args.length < 3 || !args[1].equalsIgnoreCase("sell")) return true;
        OptionalDouble total = Money.parse(args[2]);
        ItemStack hand = Minecraft.getInstance().player.getMainHandItem();
        double median = hand.isEmpty() ? -1 : trustedMedian(hand);
        return total.isEmpty() || median <= 0 || allowSale(total.getAsDouble() / hand.getCount(), median);
    }

    private static boolean allowSale(double unit, double median) {
        if (unit >= median * Modules.GUARD_LOW.value / 100) return true;
        return confirmed("sell" + unit, t("Too cheap? %s each, usually %s. Again to confirm.", Money.format(unit), Money.format(median)));
    }

    /** The median is only meaningful enough for a warning with three or more listings. */
    private static double trustedMedian(ItemStack stack) {
        PriceBook.Entry e = ItemPrices.entry(stack);
        long now = System.currentTimeMillis(), window = ItemPrices.window();
        return e == null || PriceBook.samples(e, now, window) < 3 ? -1 : PriceBook.median(e, now, window);
    }

    /** Warn the first time; again within 6 seconds = confirmed. */
    public static boolean confirmed(String action, String message) {
        long now = System.currentTimeMillis();
        if (action.equals(warned) && now - warnedAt < 6000) {
            warned = "";
            return true;
        }
        warned = action;
        warnedAt = now;
        Toasts.warn(message);
        return false;
    }
}
