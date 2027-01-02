package de.hugoutility.core;

import static de.hugoutility.core.Module.Category.*;

import de.hugoutility.logic.Servers;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** All modules with their settings. Only the essentials are on by default. */
public final class Modules {
    public static final List<Module> ALL = new ArrayList<>();

    private Modules() {}

    /** Everywhere but on HugoSMP and HugoPvP the whole mod is off; what the player has turned on stays remembered. */
    public static boolean locked() {
        ServerData server = Minecraft.getInstance().getCurrentServer();
        return server == null || !Servers.ours(server.ip);
    }

    private static Module module(Module.Category c, String id, String name, Item icon, boolean on, String brief, String description) {
        Module m = new Module(c, id, name, icon, on, brief, description);
        ALL.add(m);
        return m;
    }

    // Search
    public static final Module COPY = module(SEARCH, "copy", "Copy name", Items.NAME_TAG, true, "Copy a block or item",
            "Look at a block or hold the mouse over an item and press the key: its name is in the clipboard. With Shift the whole item description is copied.");
    public static final Setting.Key COPY_KEY = COPY.key("key", "Key", "ctrl+key.keyboard.c");
    public static final Setting.Choice COPY_LANG = COPY.choice("language", "Language", "Game language", "German", "English");

    public static final Module QUICK_SEARCH = module(SEARCH, "quick_search", "Quick Search", Items.SPYGLASS, true, "Search the AH directly",
            "Searches the block you look at or the item under the mouse in the auction house or at the orders.");
    public static final Setting.Key SEARCH_AH = QUICK_SEARCH.key("ah", "Search the AH", "ctrl+key.keyboard.f");
    public static final Setting.Key SEARCH_ORDER = QUICK_SEARCH.key("order", "Search orders", "ctrl+key.keyboard.g");

    // Trade
    public static final Module MARKET = module(TRADE, "market", "Market window", Items.EMERALD, true, "AH, orders, flips, alerts",
            "All prices in one window. The mod records them as soon as you open /ah or /order and browse. With sharing on, what other players with the mod see arrives by itself.");
    public static final Setting.Key MARKET_KEY = MARKET.key("key", "Open window", "key.keyboard.k");
    public static final Setting.Num MARKET_AGE = MARKET.num("age", "Prices stay valid", 60, 10, 720, 10, " Min");
    public static final Setting.Num MARKET_ABOUT = MARKET.num("about", "\"about\" means ±", 10, 5, 50, 5, " %");
    public static final Setting.Bool MARKET_ALERTS = MARKET.bool("alerts", "Report price alerts", true);
    public static final Setting.Bool MARKET_CHAT = MARKET.bool("chat", "Clickable alerts in chat", true);
    /** Only counts once the player has agreed, see Sharing. */
    public static final Setting.Bool MARKET_SHARE = MARKET.bool("share", "Share prices with other players", true);
    public static final Setting.Bool ORDERS_OWNED = MARKET.bool("owned", "Orders: only what I carry", false);

    public static final Module TOOLTIP = module(TRADE, "tooltip", "Price tooltip", Items.PAPER, true, "Prices right on the item",
            "Shows AH price, stack value, best order and /sell price on the item. In the AH you also see whether a listing is a good deal.");
    public static final Setting.Bool TOOLTIP_AH = TOOLTIP.bool("ah", "Show AH price", true);
    public static final Setting.Bool TOOLTIP_STACK = TOOLTIP.bool("stack", "Show stack value", true);
    public static final Setting.Bool TOOLTIP_ORDER = TOOLTIP.bool("order", "Show best order", true);
    public static final Setting.Bool TOOLTIP_SELL = TOOLTIP.bool("sell", "Show /sell price", true);

    public static final Module GUARD = module(TRADE, "guard", "AH Guard", Items.SHIELD, false, "Prevents bad trades",
            "Stops the first click if you buy far too expensive or sell too cheap. A second click confirms.");
    public static final Setting.Num GUARD_HIGH = GUARD.num("high", "Buying from … of the median", 150, 110, 500, 10, " %");
    public static final Setting.Num GUARD_LOW = GUARD.num("low", "Selling below … of the median", 60, 10, 95, 5, " %");

    public static final Module HIGHLIGHT = module(TRADE, "highlight", "AH highlight", Items.GLOW_INK_SAC, true, "Good listings glow",
            "Outlines in the AH and at the orders: green matches your alert, purple is on your shopping list, gold is a good deal.");
    public static final Setting.Bool HIGHLIGHT_DEALS = HIGHLIGHT.bool("deals", "Highlight deals", true);

    public static final Module SELL_HELP = module(TRADE, "sell_help", "Sell helper", Items.GOLD_NUGGET, false, "Suggests the price",
            "Shows a selling price just below the cheapest listing on the item. The key writes the command for the item in your hand into the chat, you have to send it yourself.");
    public static final Setting.Key SELL_KEY = SELL_HELP.key("key", "Key", "key.keyboard.h");
    public static final Setting.Num SELL_UNDERCUT = SELL_HELP.num("undercut", "Undercut by", 1, 0, 20, 1, " %");
    public static final Setting.Text SELL_COMMAND = SELL_HELP.text("command", "Command (price is added)", "/ah sell");

    public static final Module INV_VALUE = module(TRADE, "inventory_value", "Inventory value", Items.BUNDLE, false, "Value of your items",
            "Shows below inventories and chests what the contents are worth. Shulkers count with their contents. The best of the chosen prices counts.");
    public static final Setting.Bool VALUE_AH = INV_VALUE.bool("ah", "Count AH prices", true);
    public static final Setting.Bool VALUE_ORDER = INV_VALUE.bool("order", "Count /order prices", true);
    public static final Setting.Bool VALUE_SELL = INV_VALUE.bool("sell", "Count /sell prices", true);
    public static final Setting.Choice VALUE_BASIS = INV_VALUE.choice("basis", "AH calculation", "AH median", "AH lowest price");

    // Money
    public static final Module WALLET = module(MONEY, "wallet", "Money Tracker", Items.GOLD_INGOT, false, "Income and money per hour",
            "Income, expenses, money per hour and what /sell earned. Reads the balance from the scoreboard.");
    public static final Setting.Bool WALLET_TODAY = WALLET.bool("today", "Show today", true);
    public static final Setting.Bool WALLET_SELL = WALLET.bool("sell", "Show /sell income", true);

    public static final Module LOOKUP = module(MONEY, "lookup", "Player lookup", Items.PLAYER_HEAD, false, "Player stats",
            "Look at a player and press the key: sends the command with their name right away, without opening the chat.");
    public static final Setting.Key LOOKUP_KEY = LOOKUP.key("key", "Key", "key.keyboard.j");
    public static final Setting.Text LOOKUP_COMMAND = LOOKUP.text("command", "Command", "/stats");

    // HUD
    public static final Module INFO = module(HUD, "info", "Info-HUD", Items.COMPASS, false, "FPS, ping, coords, money",
            "The most important values on your screen. Change position and size in the HUD editor.");
    public static final Setting.Bool INFO_FPS = INFO.bool("fps", "FPS", true);
    public static final Setting.Bool INFO_PING = INFO.bool("ping", "Ping", true);
    public static final Setting.Bool INFO_COORDS = INFO.bool("coords", "Coordinates", true);
    public static final Setting.Bool INFO_BALANCE = INFO.bool("balance", "Balance", true);

    public static final Module ARMOR = module(HUD, "armor", "Armor", Items.DIAMOND_CHESTPLATE, false, "Durability with warning",
            "Shows armor and tools with durability and warns before something breaks.");
    public static final Setting.Num ARMOR_WARN = ARMOR.num("warn", "Warn below", 10, 0, 50, 1, " %");

    public static final Module EFFECTS = module(HUD, "effects", "Potion timer", Items.BREWING_STAND, false, "Time left on your effects",
            "Time left on all active effects. The row turns red shortly before the end.");

    public static final Module TOTEMS = module(HUD, "totems", "Totem counter", Items.TOTEM_OF_UNDYING, false, "How many you carry",
            "How many totems you carry.");

    public static final Module FRIENDS_HUD = module(HUD, "friends_hud", "Friends online", Items.PLAYER_HEAD, false, "Who is online right now",
            "Your friends who are online, with head and status.");

    // Chat
    public static final Module FILTER = module(CHAT, "filter", "Chat filter", Items.HOPPER, false, "Hides spam",
            "Hides spam from players. Payments, TPAs and server messages always stay visible.");
    public static final Setting.Bool FILTER_LINKS = FILTER.bool("links", "Links & Discord ads", true);
    public static final Setting.Bool FILTER_TRADE = FILTER.bool("trade", "Trade ads", false);
    public static final Setting.Num FILTER_REPEAT = FILTER.num("repeat", "Block repeats", 30, 0, 300, 5, " s");
    public static final Setting.Text FILTER_WORDS = FILTER.text("words", "Own words (comma)", "");

    public static final Module CHAT_ALERT = module(CHAT, "chat_alert", "Chat alert", Items.BELL, false, "Sound on your name",
            "Sound and toast for your name and for important words.");
    public static final Setting.Bool ALERT_NAME = CHAT_ALERT.bool("name", "On my name", true);
    public static final Setting.Text ALERT_WORDS = CHAT_ALERT.text("words", "Words (comma)", "teleportationsanfrage, tpa-anfrage, wurde verkauft, hat dir");

    public static final Module PAY_GUARD = module(CHAT, "pay_guard", "Pay & TPA guard", Items.IRON_DOOR, false, "Better ask twice",
            "Asks before large payments and TPAs from strangers. Sending the command again confirms.");
    public static final Setting.Text PAY_LIMIT = PAY_GUARD.text("limit", "Ask from", "100k");
    public static final Setting.Bool TPA_ASK = PAY_GUARD.bool("tpa", "TPAs from strangers", true);
    public static final Setting.Text TRUSTED = PAY_GUARD.text("trusted", "Trusted players (comma)", "");

    public static final Module FRIENDS = module(CHAT, "friends", "Friends", Items.CAKE, true, "Requests, who has the mod",
            "★ marks friends and our logo marks players with the mod, in the tab list and above the head. Your name goes to the HugoUtility server for this. Off = no connection.");
    public static final Setting.Bool FRIENDS_BADGE = FRIENDS.bool("badge", "Show the logo next to players with the mod", true);
    public static final Setting.Bool FRIENDS_ONLINE = FRIENDS.bool("online", "Report when friends come online", true);
    public static final Setting.Choice FRIENDS_MODE = FRIENDS.choice("mode", "I am", "Online", "Do not disturb", "Invisible");
    public static final Setting.Text FRIENDS_STATUS = FRIENDS.text("status", "My status (only friends see it)", "");
    public static final Setting.Key FRIENDS_REPLY = FRIENDS.key("reply", "Answer the last message", Setting.Key.NONE);

    public static final Module PLAYERS = module(CHAT, "players", "Player notes", Items.WRITABLE_BOOK, true, "Trader, scammer, notes",
            "Tag players and write notes. The symbol appears before the name in the tab list and chat, only you can see it. /pay always asks for scammers.");
    public static final Setting.Bool PLAYERS_CHAT = PLAYERS.bool("chat", "Show in chat", true);
    public static final Setting.Bool PLAYERS_NOTES = PLAYERS.bool("notes", "Note in the tab list", true);

    // Comfort
    public static final Module COMMANDS = module(COMFORT, "commands", "Command wheel", Items.COMMAND_BLOCK, false, "Commands in one click",
            "Commands as a wheel around the mouse. The first 12 are shown. For each one you choose below whether it is sent right away or opens the chat so you can keep typing. Click the logo in the middle for emotes.");
    public static final Setting.Key COMMANDS_KEY = COMMANDS.key("key", "Key", "key.keyboard.r");
    public static final Setting.Text COMMANDS_LIST = COMMANDS.text("list", "Commands (comma)",
            "/ah, /order, /home, /rtp, /tpa ?, /tpaccept, /sell, /shop, /worth, /spawn, /clan home, /settings");

    public static final Module BLUEPRINT = module(COMFORT, "blueprint", "Build helper", Items.FILLED_MAP, false, "Build from schematics",
            "Shows a schematic as a ghost in the world: what is missing, what is wrong, layer by layer, and how to get the materials. You place every block yourself. Drop .litematic, .schem or .schematic files onto the window or put them into the schematics folder.");
    public static final Setting.Key BLUEPRINT_KEY = BLUEPRINT.key("key", "Open window", "key.keyboard.b");
    public static final Setting.Key BLUEPRINT_UP = BLUEPRINT.key("up", "One layer up", "key.keyboard.page.up");
    public static final Setting.Key BLUEPRINT_DOWN = BLUEPRINT.key("down", "One layer down", "key.keyboard.page.down");
    public static final Setting.Key BLUEPRINT_PICK = BLUEPRINT.key("pick", "Take the block shown", "key.keyboard.v");
    public static final Setting.Key BLUEPRINT_SWAP = BLUEPRINT.key("swap", "Accept the block that is there", "key.keyboard.n");
    public static final Setting.Num BLUEPRINT_ALPHA = BLUEPRINT.num("alpha", "How solid ghosts look", 65, 20, 100, 5, " %");
    public static final Setting.Num BLUEPRINT_RANGE = BLUEPRINT.num("range", "Show up to", 32, 8, 64, 4, " m");
    public static final Setting.Bool BLUEPRINT_LINES = BLUEPRINT.bool("lines", "Outline missing blocks", true);
    public static final Setting.Bool BLUEPRINT_HAND = BLUEPRINT.bool("hand", "Highlight the block in your hand", true);
    public static final Setting.Bool BLUEPRINT_ARROWS = BLUEPRINT.bool("arrows", "Arrows for the direction", true);
    public static final Setting.Bool BLUEPRINT_EXTRA = BLUEPRINT.bool("extra", "Mark blocks in the way", true);
    public static final Setting.Bool BLUEPRINT_HUD = BLUEPRINT.bool("hud", "Show progress and materials", true);

    public static final Module STREAMER = module(COMFORT, "streamer", "Streamer mode", Items.ENDER_EYE, false, "Hides coords & money",
            "Hides coordinates (also in F3), your balance and optionally the scoreboard.");
    public static final Setting.Bool STREAMER_BOARD = STREAMER.bool("scoreboard", "Hide scoreboard", true);

    public static final Module SHULKER = module(COMFORT, "shulker", "Shulker preview", Items.SHULKER_BOX, true, "See inside, no opening",
            "Shows the contents of shulkers on hover.");

    public static final Module ZOOM = module(COMFORT, "zoom", "Zoom", Items.ENDER_PEARL, false, "Hold a key to zoom", "Hold a key to zoom.");
    public static final Setting.Key ZOOM_KEY = ZOOM.key("key", "Key", "key.keyboard.x");
    public static final Setting.Num ZOOM_FACTOR = ZOOM.num("factor", "Strength", 4, 2, 10, 0.5, "x");

    public static final Module FULLBRIGHT = module(COMFORT, "fullbright", "Fullbright", Items.GLOWSTONE, false, "Bright, even in caves",
            "Full brightness, even in caves.");

    /** General settings; not in ALL because they cannot be turned off. */
    public static final Module GENERAL = new Module(COMFORT, "general", "General", Items.COMPARATOR, true, "", "Menu key, language, updates, color, animations and profiles.");
    public static final Setting.Key MENU_KEY = GENERAL.key("menu", "Open menu", "key.keyboard.right.shift");
    public static final Setting.Bool ANIMATIONS = GENERAL.bool("animations", "Animations", true);
    public static final Setting.Choice LANGUAGE = GENERAL.choice("language", "Language", "Game language", "English", "Deutsch");
    public static final Setting.Choice UPDATES = GENERAL.choice("updates", "Updates", "Automatic", "Notify only", "Off");
    public static final Setting.Choice DESIGN = GENERAL.choice("design", "Design", "New", "Classic");
    public static final Setting.Choice COLOR = GENERAL.choice("color", "Color", "Red", "Purple", "Blue", "Green", "Custom");
    public static final Setting.Num HUE = GENERAL.num("hue", "Hue", 320, 0, 360, 1, "°");

    public record Profile(String name, Item icon, List<Module> modules) {
        public boolean active() {
            return ALL.stream().allMatch(m -> m.on == modules.contains(m));
        }

        public void apply() {
            for (Module m : ALL) m.on = modules.contains(m);
        }
    }

    public static final List<Profile> PROFILES = List.of(
            new Profile("Minimal", Items.FEATHER, ALL.stream().filter(m -> m.onByDefault).toList()),
            new Profile("Trader", Items.EMERALD, List.of(COPY, QUICK_SEARCH, MARKET, TOOLTIP, GUARD, HIGHLIGHT, SELL_HELP, INV_VALUE, WALLET, FRIENDS, PLAYERS, COMMANDS, SHULKER)),
            new Profile("PvP", Items.DIAMOND_SWORD, List.of(COPY, INFO, ARMOR, EFFECTS, TOTEMS, FRIENDS, PLAYERS, ZOOM, SHULKER)),
            new Profile("Streamer", Items.ENDER_EYE, List.of(COPY, QUICK_SEARCH, MARKET, TOOLTIP, HIGHLIGHT, SHULKER, FRIENDS, PLAYERS, STREAMER, FILTER, CHAT_ALERT, PAY_GUARD)));
}
