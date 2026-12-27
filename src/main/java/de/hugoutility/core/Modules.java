package de.hugoutility.core;

import static de.hugoutility.core.Module.Category.*;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Liste aller Module mit ihren Einstellungen. Standardmäßig ist nur das Nötigste an. */
public final class Modules {
    public static final List<Module> ALL = new ArrayList<>();

    private Modules() {}

    private static Module module(Module.Category c, String id, String name, Item icon, boolean on, String brief, String description) {
        Module m = new Module(c, id, name, icon, on, brief, description);
        ALL.add(m);
        return m;
    }

    // Suchen
    public static final Module COPY = module(SEARCH, "copy", "Name kopieren", Items.NAME_TAG, true, "Block oder Item kopieren",
            "Block anschauen oder Maus auf ein Item halten und Taste drücken: Der Name liegt in der Zwischenablage. Mit Umschalt wird beim Item die ganze Beschreibung kopiert.");
    public static final Setting.Key COPY_KEY = COPY.key("key", "Taste", "ctrl+key.keyboard.c");
    public static final Setting.Choice COPY_LANG = COPY.choice("language", "Sprache", "Spielsprache", "Deutsch", "Englisch");

    public static final Module QUICK_SEARCH = module(SEARCH, "quick_search", "Quick Search", Items.SPYGLASS, true, "Direkt im AH suchen",
            "Sucht den angeschauten Block oder das Item unter der Maus direkt im Auktionshaus oder bei den Orders.");
    public static final Setting.Key SEARCH_AH = QUICK_SEARCH.key("ah", "Im AH suchen", "ctrl+key.keyboard.f");
    public static final Setting.Key SEARCH_ORDER = QUICK_SEARCH.key("order", "Orders suchen", "ctrl+key.keyboard.g");

    // Handel
    public static final Module MARKET = module(TRADE, "market", "Marktfenster", Items.EMERALD, true, "AH, Orders, Flips, Alarme",
            "Alle Preise in einem Fenster. Die Mod liest sie mit, sobald du /ah oder /order öffnest und blätterst.");
    public static final Setting.Key MARKET_KEY = MARKET.key("key", "Fenster öffnen", "key.keyboard.k");
    public static final Setting.Num MARKET_AGE = MARKET.num("age", "Preise gelten", 60, 10, 720, 10, " Min");
    public static final Setting.Num MARKET_ABOUT = MARKET.num("about", "„ca.“ heißt ±", 10, 5, 50, 5, " %");
    public static final Setting.Bool MARKET_ALERTS = MARKET.bool("alerts", "Preis-Alarme melden", true);
    public static final Setting.Bool MARKET_CHAT = MARKET.bool("chat", "Alarme zum Anklicken im Chat", true);
    public static final Setting.Bool ORDERS_OWNED = MARKET.bool("owned", "Orders: nur was ich dabeihabe", false);

    public static final Module TOOLTIP = module(TRADE, "tooltip", "Preis-Tooltip", Items.PAPER, true, "Preise direkt am Item",
            "Zeigt AH-Preis, Stackwert und beste Order am Item. Im AH siehst du auch, ob ein Angebot ein guter Deal ist.");
    public static final Setting.Bool TOOLTIP_STACK = TOOLTIP.bool("stack", "Stackwert zeigen", true);
    public static final Setting.Bool TOOLTIP_ORDER = TOOLTIP.bool("order", "Beste Order zeigen", true);

    public static final Module GUARD = module(TRADE, "guard", "AH Guard", Items.SHIELD, false, "Schützt vor Fehlkäufen",
            "Hält den ersten Klick auf, wenn du viel zu teuer kaufst oder zu billig verkaufst. Zweiter Klick bestätigt.");
    public static final Setting.Num GUARD_HIGH = GUARD.num("high", "Kauf ab … vom Median", 150, 110, 500, 10, " %");
    public static final Setting.Num GUARD_LOW = GUARD.num("low", "Verkauf unter … vom Median", 60, 10, 95, 5, " %");

    public static final Module HIGHLIGHT = module(TRADE, "highlight", "AH-Markierung", Items.GLOW_INK_SAC, true, "Gute Angebote leuchten",
            "Rahmen im AH und bei den Orders: Grün passt zu deinem Alarm, Lila steht auf deiner Einkaufsliste, Gold ist ein guter Deal.");
    public static final Setting.Bool HIGHLIGHT_DEALS = HIGHLIGHT.bool("deals", "Deals markieren", true);

    public static final Module SELL_HELP = module(TRADE, "sell_help", "Verkaufshilfe", Items.GOLD_NUGGET, false, "Schlägt den Preis vor",
            "Zeigt am Item einen Verkaufspreis knapp unter dem günstigsten Angebot. Die Taste schreibt den Befehl fürs Item in deiner Hand in den Chat, abschicken musst du selbst.");
    public static final Setting.Key SELL_KEY = SELL_HELP.key("key", "Taste", "key.keyboard.h");
    public static final Setting.Num SELL_UNDERCUT = SELL_HELP.num("undercut", "Unterbieten um", 1, 0, 20, 1, " %");
    public static final Setting.Text SELL_COMMAND = SELL_HELP.text("command", "Befehl (Preis kommt dahinter)", "/ah sell");

    public static final Module INV_VALUE = module(TRADE, "inventory_value", "Inventarwert", Items.BUNDLE, false, "Wert deiner Items",
            "Zeigt unter Inventar und Kisten, was der Inhalt wert ist. Shulker zählen mit Inhalt.");
    public static final Setting.Choice VALUE_BASIS = INV_VALUE.choice("basis", "Berechnung", "AH-Median", "AH-Tiefpreis", "Beste Order");

    // Geld
    public static final Module WALLET = module(MONEY, "wallet", "Money Tracker", Items.GOLD_INGOT, false, "Einnahmen und Geld pro Stunde",
            "Einnahmen, Ausgaben, Geld pro Stunde und was /sell gebracht hat. Liest den Kontostand aus dem Scoreboard.");
    public static final Setting.Bool WALLET_TODAY = WALLET.bool("today", "Heute anzeigen", true);
    public static final Setting.Bool WALLET_SELL = WALLET.bool("sell", "/sell-Einnahmen anzeigen", true);

    public static final Module LOOKUP = module(MONEY, "lookup", "Spieler-Lookup", Items.PLAYER_HEAD, false, "Stats von Spielern",
            "Spieler anschauen, Taste drücken: öffnet die Statistik.");
    public static final Setting.Key LOOKUP_KEY = LOOKUP.key("key", "Taste", "key.keyboard.j");
    public static final Setting.Text LOOKUP_COMMAND = LOOKUP.text("command", "Befehl", "/stats");

    // HUD
    public static final Module INFO = module(HUD, "info", "Info-HUD", Items.COMPASS, false, "FPS, Ping, Koordinaten, Geld",
            "Die wichtigsten Werte auf dem Bildschirm. Position und Größe änderst du im HUD-Editor.");
    public static final Setting.Bool INFO_FPS = INFO.bool("fps", "FPS", true);
    public static final Setting.Bool INFO_PING = INFO.bool("ping", "Ping", true);
    public static final Setting.Bool INFO_COORDS = INFO.bool("coords", "Koordinaten", true);
    public static final Setting.Bool INFO_BALANCE = INFO.bool("balance", "Kontostand", true);

    public static final Module ARMOR = module(HUD, "armor", "Rüstung", Items.DIAMOND_CHESTPLATE, false, "Haltbarkeit mit Warnung",
            "Zeigt Rüstung und Werkzeug mit Haltbarkeit und warnt, bevor etwas kaputtgeht.");
    public static final Setting.Num ARMOR_WARN = ARMOR.num("warn", "Warnen unter", 10, 0, 50, 1, " %");

    public static final Module EFFECTS = module(HUD, "effects", "Trank-Timer", Items.BREWING_STAND, false, "Restzeit deiner Effekte",
            "Restzeit aller aktiven Effekte. Kurz vor Ablauf wird die Zeile rot.");

    public static final Module TOTEMS = module(HUD, "totems", "Totem-Zähler", Items.TOTEM_OF_UNDYING, false, "Wie viele du dabeihast",
            "Wie viele Totems du dabeihast.");

    // Chat
    public static final Module FILTER = module(CHAT, "filter", "Chat-Filter", Items.HOPPER, false, "Blendet Spam aus",
            "Blendet Spam von Spielern aus. Zahlungen, TPAs und Servermeldungen bleiben immer sichtbar.");
    public static final Setting.Bool FILTER_LINKS = FILTER.bool("links", "Links & Discord-Werbung", true);
    public static final Setting.Bool FILTER_TRADE = FILTER.bool("trade", "Handelswerbung", false);
    public static final Setting.Num FILTER_REPEAT = FILTER.num("repeat", "Wiederholungen sperren", 30, 0, 300, 5, " s");
    public static final Setting.Text FILTER_WORDS = FILTER.text("words", "Eigene Wörter (Komma)", "");

    public static final Module CHAT_ALERT = module(CHAT, "chat_alert", "Chat-Alarm", Items.BELL, false, "Ton bei deinem Namen",
            "Ton und Meldung bei deinem Namen und bei wichtigen Wörtern.");
    public static final Setting.Bool ALERT_NAME = CHAT_ALERT.bool("name", "Bei meinem Namen", true);
    public static final Setting.Text ALERT_WORDS = CHAT_ALERT.text("words", "Wörter (Komma)", "teleportationsanfrage, tpa-anfrage, wurde verkauft, hat dir");

    public static final Module PAY_GUARD = module(CHAT, "pay_guard", "Pay- & TPA-Schutz", Items.IRON_DOOR, false, "Fragt lieber nochmal nach",
            "Fragt bei hohen Zahlungen und TPAs von Fremden nach. Befehl nochmal senden bestätigt.");
    public static final Setting.Text PAY_LIMIT = PAY_GUARD.text("limit", "Nachfragen ab", "100k");
    public static final Setting.Bool TPA_ASK = PAY_GUARD.bool("tpa", "TPA von Fremden", true);
    public static final Setting.Text TRUSTED = PAY_GUARD.text("trusted", "Vertraute Spieler (Komma)", "");

    public static final Module PLAYERS = module(CHAT, "players", "Spieler-Notizen", Items.WRITABLE_BOOK, true, "Freund, Händler, Scammer",
            "Markiere Spieler und schreib dir Notizen. Das Zeichen steht in Tabliste und Chat vor dem Namen, nur du siehst es. Bei Scammern fragt /pay immer nach, Freunde gelten als vertraut.");
    public static final Setting.Key PLAYERS_KEY = PLAYERS.key("key", "Spielerliste öffnen", "key.keyboard.n");
    public static final Setting.Bool PLAYERS_CHAT = PLAYERS.bool("chat", "Im Chat zeigen", true);
    public static final Setting.Bool PLAYERS_NOTES = PLAYERS.bool("notes", "Notiz in der Tabliste", true);

    // Komfort
    public static final Module COMMANDS = module(COMFORT, "commands", "Command-Rad", Items.COMMAND_BLOCK, false, "Befehle mit einem Klick",
            "Befehle als Rad um die Maus. Die ersten 12 werden gezeigt. Endet ein Eintrag mit ?, öffnet sich der Chat zum Weitertippen.");
    public static final Setting.Key COMMANDS_KEY = COMMANDS.key("key", "Taste", "key.keyboard.r");
    public static final Setting.Text COMMANDS_LIST = COMMANDS.text("list", "Befehle (Komma)",
            "/ah, /order, /home, /rtp, /tpa ?, /tpaccept ?, /sell, /shop, /worth, /spawn, /clan home, /settings");

    public static final Module STREAMER = module(COMFORT, "streamer", "Streamer-Modus", Items.ENDER_EYE, false, "Versteckt Coords & Geld",
            "Versteckt Koordinaten (auch in F3), Kontostand und auf Wunsch das Scoreboard.");
    public static final Setting.Bool STREAMER_BOARD = STREAMER.bool("scoreboard", "Scoreboard verstecken", true);

    public static final Module SHULKER = module(COMFORT, "shulker", "Shulker-Vorschau", Items.SHULKER_BOX, true, "Inhalt sehen ohne Öffnen",
            "Zeigt den Inhalt von Shulkern beim Drüberfahren.");

    public static final Module ZOOM = module(COMFORT, "zoom", "Zoom", Items.ENDER_PEARL, false, "Taste halten zum Zoomen", "Taste halten zum Zoomen.");
    public static final Setting.Key ZOOM_KEY = ZOOM.key("key", "Taste", "key.keyboard.x");
    public static final Setting.Num ZOOM_FACTOR = ZOOM.num("factor", "Stärke", 4, 2, 10, 0.5, "x");

    public static final Module FULLBRIGHT = module(COMFORT, "fullbright", "Fullbright", Items.GLOWSTONE, false, "Hell, auch in Höhlen",
            "Volle Helligkeit, auch in Höhlen.");

    /** Allgemeine Einstellungen; steht nicht in ALL, weil man sie nicht ausschalten kann. */
    public static final Module GENERAL = new Module(COMFORT, "general", "Allgemein", Items.COMPARATOR, true, "", "Menü-Taste, Updates, Farbe, Animationen und Profile.");
    public static final Setting.Key MENU_KEY = GENERAL.key("menu", "Menü öffnen", "key.keyboard.right.shift");
    public static final Setting.Bool ANIMATIONS = GENERAL.bool("animations", "Animationen", true);
    public static final Setting.Choice UPDATES = GENERAL.choice("updates", "Updates", "Automatisch", "Nur melden", "Aus");
    public static final Setting.Choice COLOR = GENERAL.choice("color", "Farbe", "Rot", "Lila", "Blau", "Grün", "Eigene");
    public static final Setting.Num HUE = GENERAL.num("hue", "Farbton", 320, 0, 360, 1, "°");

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
            new Profile("Händler", Items.EMERALD, List.of(COPY, QUICK_SEARCH, MARKET, TOOLTIP, GUARD, HIGHLIGHT, SELL_HELP, INV_VALUE, WALLET, PLAYERS, COMMANDS, SHULKER)),
            new Profile("PvP", Items.DIAMOND_SWORD, List.of(COPY, INFO, ARMOR, EFFECTS, TOTEMS, PLAYERS, ZOOM, SHULKER)),
            new Profile("Streamer", Items.ENDER_EYE, List.of(COPY, QUICK_SEARCH, MARKET, TOOLTIP, HIGHLIGHT, SHULKER, PLAYERS, STREAMER, FILTER, CHAT_ALERT, PAY_GUARD)));
}
