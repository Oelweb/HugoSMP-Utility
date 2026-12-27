package de.hugoutility.feature;

import de.hugoutility.core.Config;
import de.hugoutility.logic.Money;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

/** Tracks the balance through the scoreboard; independent of the wording of chat messages. */
public final class Wallet {
    private static final Pattern LABEL = Pattern.compile("geld|money|kontostand|guthaben|balance|\\bbal\\b");
    private static final long SETTLE = 3000;

    public static double balance = -1;
    public static double in, out, sold;
    private static long start = System.currentTimeMillis();
    private static long joined, sellUntil;

    private Wallet() {}

    static void selling() {
        sellUntil = System.currentTimeMillis() + SETTLE;
    }

    /** After joining, the scoreboard is still being built; jumps during that time are not income. */
    public static void reconnect() {
        joined = System.currentTimeMillis();
        balance = -1;
    }

    public static void resetSession() {
        in = out = sold = 0;
        start = System.currentTimeMillis();
    }

    public static double perHour() {
        // Below one minute the projection would be nonsense.
        double hours = Math.max(60_000, System.currentTimeMillis() - start) / 3_600_000d;
        return (in - out) / hours;
    }

    public static Config.Day today() {
        return Config.days.computeIfAbsent(LocalDate.now().toString(), d -> new Config.Day());
    }

    public static void tick() {
        OptionalDouble read = read();
        if (read.isEmpty()) return;
        double now = read.getAsDouble();
        long time = System.currentTimeMillis();
        if (balance >= 0 && now != balance && time - joined > SETTLE) {
            double diff = now - balance;
            Config.Day day = today();
            if (diff > 0) {
                in += diff;
                day.in += diff;
                if (time < sellUntil) {
                    sold += diff;
                    day.sell += diff;
                }
            } else {
                out -= diff;
                day.out -= diff;
            }
        }
        balance = now;
    }

    private static OptionalDouble read() {
        List<String> lines = sidebar();
        for (String line : lines) {
            if (LABEL.matcher(line).find()) {
                OptionalDouble v = Money.findLoose(line);
                if (v.isPresent()) return v;
            }
        }
        for (String line : lines) {
            OptionalDouble v = Money.find(line);
            if (v.isPresent()) return v;
        }
        return OptionalDouble.empty();
    }

    private static List<String> sidebar() {
        List<String> lines = new ArrayList<>();
        Scoreboard board = Minecraft.getInstance().level.getScoreboard();
        Objective objective = board.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (objective == null) return lines;
        for (PlayerScoreEntry e : board.listPlayerScores(objective)) {
            String text = PlayerTeam.formatNameForTeam(board.getPlayersTeam(e.owner()), e.ownerName()).getString();
            if (e.numberFormatOverride() != null) text += " " + e.formatValue(e.numberFormatOverride()).getString();
            lines.add(Money.clean(text).toLowerCase(Locale.ROOT));
        }
        return lines;
    }
}
