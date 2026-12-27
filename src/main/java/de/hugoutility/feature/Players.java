package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.HugoUtility;
import de.hugoutility.core.Config;
import de.hugoutility.core.Modules;
import de.hugoutility.core.PlayerTag;
import de.hugoutility.gui.Theme;
import de.hugoutility.logic.ChatRules;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/** Symbols next to player names: your own tags and notes, friends and players with the mod. Only you can see them. */
public final class Players {
    private static final FontDescription ICONS = new FontDescription.Resource(HugoUtility.id("icons"));

    private Players() {}

    /** Our logo as a character, see assets/hugoutility/font/icons.json. */
    static Component logo() {
        return Component.literal("\uE000").withStyle(s -> s.withFont(ICONS).withColor(0xFFFFFF));
    }

    public static Config.Player get(String name) {
        return name == null ? null : Config.players.get(name.toLowerCase(Locale.ROOT));
    }

    public static boolean is(String name, PlayerTag tag) {
        Config.Player p = Modules.PLAYERS.on ? get(name) : null;
        return p != null && p.tag == tag;
    }

    private static Component symbol(String symbol, int color, String hover) {
        return Component.literal(symbol + " ").withStyle(s -> s.withColor(color & 0xFFFFFF).withHoverEvent(new HoverEvent.ShowText(Component.literal(hover))));
    }

    /** ★ for real friends and your own tag, or null if there is neither. */
    private static MutableComponent symbols(String name) {
        Config.Player p = Modules.PLAYERS.on ? get(name) : null;
        boolean friend = Friends.isFriend(name);
        if (p == null && !friend) return null;
        MutableComponent out = Component.empty();
        if (friend) out.append(symbol("★", Theme.GREEN, t("Friend")));
        if (p != null) out.append(symbol(p.tag.symbol, p.tag.color, t(p.tag.title) + (p.note.isEmpty() ? "" : ": " + p.note)));
        return out;
    }

    public static Component tab(Component shown, String name) {
        Component out = nameTag(shown, name);
        Config.Player p = Modules.PLAYERS.on ? get(name) : null;
        if (p == null || !Modules.PLAYERS_NOTES.value || p.note.isEmpty()) return out;
        String note = p.note.length() > 24 ? p.note.substring(0, 23) + "…" : p.note;
        return Component.empty().append(out).append(Component.literal(" " + note).withColor(0xA0A0A0));
    }

    public static Component nameTag(Component shown, String name) {
        MutableComponent symbols = symbols(name);
        boolean mod = Modules.FRIENDS_BADGE.value && Friends.hasMod(name);
        if (symbols == null && !mod) return shown;
        MutableComponent out = symbols == null ? Component.empty() : symbols;
        out.append(shown);
        if (mod) out.append(Component.literal(" ")).append(logo());
        return out;
    }

    /** shortcut: system messages only (that is how chat plugins send theirs); add signed vanilla chat if HugoSMP uses it. */
    public static Component chat(Component message, boolean overlay) {
        if (overlay || !Modules.PLAYERS_CHAT.value) return message;
        MutableComponent symbols = symbols(ChatRules.sender(message.getString()));
        return symbols == null ? message : symbols.append(message);
    }
}
