package de.hugoutility.feature;

import de.hugoutility.core.Config;
import de.hugoutility.core.Modules;
import de.hugoutility.core.PlayerTag;
import de.hugoutility.logic.ChatRules;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/** Eigene Markierungen und Notizen neben Spielernamen. Sieht nur man selbst. */
public final class Players {
    private Players() {}

    public static Config.Player get(String name) {
        return name == null ? null : Config.players.get(name.toLowerCase(Locale.ROOT));
    }

    public static boolean is(String name, PlayerTag tag) {
        Config.Player p = Modules.PLAYERS.on ? get(name) : null;
        return p != null && p.tag == tag;
    }

    private static MutableComponent symbol(Config.Player p) {
        String note = p.tag.title + (p.note.isEmpty() ? "" : ": " + p.note);
        return Component.literal(p.tag.symbol + " ")
                .withStyle(s -> s.withColor(p.tag.color & 0xFFFFFF).withHoverEvent(new HoverEvent.ShowText(Component.literal(note))));
    }

    public static Component tab(Component shown, String name) {
        Config.Player p = Modules.PLAYERS.on ? get(name) : null;
        if (p == null) return shown;
        MutableComponent out = Component.empty().append(symbol(p)).append(shown);
        if (!Modules.PLAYERS_NOTES.value || p.note.isEmpty()) return out;
        String note = p.note.length() > 24 ? p.note.substring(0, 23) + "…" : p.note;
        return out.append(Component.literal(" " + note).withColor(0xA0A0A0));
    }

    /** shortcut: nur Servermeldungen (so schicken Chat-Plugins ihre Nachrichten); signierten Vanilla-Chat ergänzen, falls HugoSMP den nutzt. */
    public static Component chat(Component message, boolean overlay) {
        if (overlay || !Modules.PLAYERS.on || !Modules.PLAYERS_CHAT.value || Config.players.isEmpty()) return message;
        Config.Player p = get(ChatRules.sender(message.getString()));
        return p == null ? message : Component.empty().append(symbol(p)).append(message);
    }
}
