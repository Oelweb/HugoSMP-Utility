package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.HugoUtility;
import de.hugoutility.core.Config;
import de.hugoutility.core.Modules;
import de.hugoutility.core.PlayerTag;
import de.hugoutility.logic.ChatRules;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/** Symbols next to player names: your own tags and notes, friends and players with the mod. Only you can see them. */
public final class Players {
    /** Stands for a friend without a tag of your own. */
    private static final Config.Player FRIEND = new Config.Player();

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
        return p != null && p.tag == tag || tag == PlayerTag.FRIEND && Friends.isFriend(name);
    }

    /** Your own tag comes first, then friends. */
    private static Config.Player shown(String name) {
        Config.Player p = Modules.PLAYERS.on ? get(name) : null;
        return p == null && Friends.isFriend(name) ? FRIEND : p;
    }

    private static MutableComponent symbol(Config.Player p) {
        String note = t(p.tag.title) + (p.note.isEmpty() ? "" : ": " + p.note);
        return Component.literal(p.tag.symbol + " ")
                .withStyle(s -> s.withColor(p.tag.color & 0xFFFFFF).withHoverEvent(new HoverEvent.ShowText(Component.literal(note))));
    }

    public static Component tab(Component shown, String name) {
        Component out = nameTag(shown, name);
        Config.Player p = shown(name);
        if (p == null || !Modules.PLAYERS_NOTES.value || p.note.isEmpty()) return out;
        String note = p.note.length() > 24 ? p.note.substring(0, 23) + "…" : p.note;
        return Component.empty().append(out).append(Component.literal(" " + note).withColor(0xA0A0A0));
    }

    public static Component nameTag(Component shown, String name) {
        Config.Player p = shown(name);
        boolean mod = Modules.FRIENDS_BADGE.value && Friends.hasMod(name);
        if (p == null && !mod) return shown;
        MutableComponent out = Component.empty();
        if (p != null) out.append(symbol(p));
        out.append(shown);
        if (mod) out.append(Component.literal(" ")).append(logo());
        return out;
    }

    /** shortcut: system messages only (that is how chat plugins send theirs); add signed vanilla chat if HugoSMP uses it. */
    public static Component chat(Component message, boolean overlay) {
        if (overlay || !Modules.PLAYERS_CHAT.value) return message;
        Config.Player p = shown(ChatRules.sender(message.getString()));
        return p == null ? message : Component.empty().append(symbol(p)).append(message);
    }
}
