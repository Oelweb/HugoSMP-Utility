package de.hugoutility.logic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * What players changed about a shared build: "minecraft:stone" → "minecraft:dirt", or "@x/y/z" → "minecraft:dirt" for one
 * place; an empty text means like in the file. Everybody passes on everything they know and the newest change wins, so in the
 * end all have the same, also from players who are offline.
 */
public final class Changes {
    /** Followed by the time. shortcut: travels among the claims to save a change of the server; at most 100 fit, the newest go first. */
    private static final String MARK = "hugoutility.swap", GAME = "minecraft:", NONE = "-";
    private static final int MAX = 100, LENGTH = 80;

    private Changes() {}

    /** A change by this player; it counts more than everything they knew before, even if a clock is wrong. */
    public static void set(Map<String, String> all, Map<String, Long> times, String key, String value, long now) {
        times.put(key, Math.max(now, time(all, times, key) + 1));
        all.put(key, value);
    }

    /** Changes from before there were times count least. */
    private static long time(Map<String, String> all, Map<String, Long> times, String key) {
        return times.getOrDefault(key, all.containsKey(key) ? 1L : 0L);
    }

    public static boolean is(String claim) {
        return claim.startsWith(MARK);
    }

    public static List<String> write(Map<String, String> all, Map<String, Long> times) {
        return all.keySet().stream().filter(k -> (k.startsWith("@") || k.startsWith(GAME)) && (all.get(k).isEmpty() || all.get(k).startsWith(GAME)))
                .sorted(Comparator.comparing((String k) -> time(all, times, k)).reversed())
                .map(k -> MARK + "." + Long.toString(time(all, times, k), 36) + ":" + k.substring(k.startsWith("@") ? 1 : GAME.length()) + "/" + (all.get(k).isEmpty() ? NONE : all.get(k).substring(GAME.length())))
                .filter(c -> c.length() - c.indexOf(':') - 1 <= LENGTH).limit(MAX).toList();
    }

    /** Takes over what is newer. @return the keys that are different now */
    public static List<String> read(Map<String, String> all, Map<String, Long> times, Iterable<String> claims) {
        List<String> changed = new ArrayList<>();
        for (String c : claims) {
            int colon = c.indexOf(':');
            if (!is(c) || colon < 0) continue;
            String[] place = c.substring(colon + 1).split("/", 4), pair = c.substring(colon + 1).split("/", 2);
            boolean at = place.length == 4 && place[0].matches("\\d+");
            if (!at && pair.length < 2) continue;
            String key = at ? "@" + place[0] + "/" + place[1] + "/" + place[2] : GAME + pair[0], to = at ? place[3] : pair[1], value = to.equals(NONE) ? "" : GAME + to;
            long time;
            try {
                // Versions before 1.33.1 send no time.
                time = colon == MARK.length() ? 1 : Long.parseLong(c.substring(MARK.length() + 1, colon), 36);
            } catch (NumberFormatException e) {
                continue;
            }
            long known = time(all, times, key);
            String before = all.getOrDefault(key, "");
            // At the same time the greater text wins, so that both sides decide the same.
            if (time < known || time == known && value.compareTo(before) <= 0) continue;
            all.put(key, value);
            times.put(key, time);
            if (!value.equals(before)) changed.add(key);
        }
        return changed;
    }
}
