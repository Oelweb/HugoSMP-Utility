package de.hugoutility.logic;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ChatRules {
    private static final Pattern LINK = Pattern.compile("https?://|www\\.|discord\\.gg|\\.gg/|\\b[\\w-]{3,}\\.(com|net|de|org|gg|io|eu)\\b");
    private static final Pattern TRADE = Pattern.compile(
            "/ah\\b|/order\\b|\\b(verkaufe?|kaufe?|vk|ankauf|verkauf|selling|buying|wts|wtb)\\b");
    // "[Rang] Name: Text", "Name » Text" usw.
    private static final Pattern PLAYER = Pattern.compile("^(?:.{0,40}[\\s\\]|])?(\\.?\\w{3,20})(?:\\s?[\\[(].{1,16}[\\])])?\\s?[:»>→]\\s*(.+)$");
    private static final Pattern IMPORTANT = Pattern.compile(
            "hat dir|überwiesen|teleport|anfrage|flüstert|whispers|\\bdir\\b.*→|→\\s*(mir|dir|me|you)\\b|du hast");

    private final Map<String, Long> recent = new HashMap<>();

    public static List<String> words(String csv) {
        return Arrays.stream(csv.toLowerCase(Locale.ROOT).split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
    }

    public static boolean containsAny(String text, List<String> words) {
        String t = text.toLowerCase(Locale.ROOT);
        return words.stream().anyMatch(t::contains);
    }

    /** Name am Anfang einer Spielernachricht oder null bei Systemmeldungen. */
    public static String sender(String line) {
        Matcher m = PLAYER.matcher(Money.clean(line));
        return m.matches() ? m.group(1) : null;
    }

    public static String body(String line) {
        Matcher m = PLAYER.matcher(Money.clean(line));
        return m.matches() ? m.group(2) : Money.clean(line);
    }

    /** Blendet nur Spielernachrichten aus; Zahlungen, TPAs und Systemmeldungen bleiben immer sichtbar. */
    public boolean hide(String raw, String self, boolean links, boolean trade, long repeatMs, List<String> blocked, long now) {
        String line = Money.clean(raw).toLowerCase(Locale.ROOT);
        String sender = sender(line);
        if (sender == null || sender.equalsIgnoreCase(self) || IMPORTANT.matcher(line).find()) return false;
        String body = body(line);
        if (containsAny(body, blocked)) return true;
        if (links && LINK.matcher(body).find()) return true;
        if (trade && TRADE.matcher(body).find()) return true;
        if (repeatMs <= 0) return false;
        recent.values().removeIf(t -> now - t > repeatMs);
        return recent.put(sender + "|" + body, now) != null;
    }
}
