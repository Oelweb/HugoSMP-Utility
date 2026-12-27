package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.core.Modules;
import de.hugoutility.core.PlayerTag;
import de.hugoutility.logic.ChatRules;
import de.hugoutility.logic.Money;
import java.util.Locale;
import java.util.OptionalDouble;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Chat filter, chat alerts and protection against wrong payments. */
public final class Chat {
    private static final ChatRules RULES = new ChatRules();
    private static String lastAlert = "";
    private static long lastAlertAt;

    private Chat() {}

    public static void init() {
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> receive(message, overlay));
        ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, type, time) -> receive(message, false));
        ClientReceiveMessageEvents.MODIFY_GAME.register(Players::chat);
        ClientSendMessageEvents.ALLOW_COMMAND.register(Chat::allowCommand);
    }

    private static boolean receive(Component message, boolean overlay) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return true;
        String text = message.getString();
        String self = mc.player.getGameProfile().name();
        long now = System.currentTimeMillis();
        if (!overlay && Modules.FILTER.on && RULES.hide(text, self, Modules.FILTER_LINKS.value, Modules.FILTER_TRADE.value,
                Math.round(Modules.FILTER_REPEAT.value * 1000), ChatRules.words(Modules.FILTER_WORDS.value), now)) return false;
        if (Modules.CHAT_ALERT.on) alert(Money.clean(text), self, now);
        return true;
    }

    private static void alert(String text, String self, long now) {
        if (self.equalsIgnoreCase(ChatRules.sender(text))) return;
        boolean named = Modules.ALERT_NAME.value && ChatRules.body(text).toLowerCase(Locale.ROOT).contains(self.toLowerCase(Locale.ROOT));
        if (!named && !ChatRules.containsAny(text, ChatRules.words(Modules.ALERT_WORDS.value))) return;
        // The server sends action bar texts several times per second.
        if (text.equals(lastAlert) && now - lastAlertAt < 5000) return;
        lastAlert = text;
        lastAlertAt = now;
        Toasts.alarm(text);
    }

    private static boolean allowCommand(String command) {
        if (Minecraft.getInstance().player == null) return true;
        String[] args = command.strip().split("\\s+");
        String name = args[0].toLowerCase(Locale.ROOT);
        if (name.equals("ah") && !Market.allowSellCommand(args)) return false;
        if (args.length >= 2 && Players.is(args[1], PlayerTag.SCAMMER) && (name.equals("pay") || name.equals("tpaccept") || name.equals("tpa"))) {
            return Market.confirmed(command, t("You marked %s as a scammer! Send again to confirm.", args[1]));
        }
        if (!Modules.PAY_GUARD.on) return true;
        if (name.equals("pay") && args.length >= 3) {
            OptionalDouble amount = Money.parse(args[2]);
            // Unreadable limit: better to ask once too often.
            double limit = Money.parse(Modules.PAY_LIMIT.value).orElse(0);
            if (amount.isPresent() && amount.getAsDouble() >= limit && !trusted(args[1])) {
                return Market.confirmed(command, t("%s to %s? Send again to confirm.", Money.format(amount.getAsDouble()), args[1]));
            }
        }
        if (name.equals("tpaccept") && Modules.TPA_ASK.value && (args.length < 2 || !trusted(args[1]))) {
            return Market.confirmed(command, t("Accept TPA from %s? Send again to confirm.", args.length < 2 ? t("someone") : args[1]));
        }
        return true;
    }

    private static boolean trusted(String player) {
        return Players.is(player, PlayerTag.FRIEND) || ChatRules.words(Modules.TRUSTED.value).contains(player.toLowerCase(Locale.ROOT));
    }
}
