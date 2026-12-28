package de.hugoutility.logic;

import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.function.IntPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads prices from the item description of /ah and /order. The format is undocumented, so this is tolerant on purpose. */
public final class LoreParser {
    private static final Pattern UNIT = Pattern.compile(
            "stückpreis|einzelpreis|pro (stück|item|stk)|je (stück|item|stk)|/ ?(stück|item|stk)|\\beach\\b|per (item|piece|unit)|unit price|\\bp/s\\b");
    private static final Pattern PRICE = Pattern.compile("preis|price|kosten|\\bcost|sofortkauf");
    private static final Pattern IGNORE = Pattern.compile(
            "\\bwert\\b|worth|verkaufswert|gebühr|steuer|\\btax\\b|\\bfee\\b|kontostand|guthaben|balance|netto|durchschnitt|average|median|ausgegeben|verdient|\\bspent\\b|\\bearned\\b");
    private static final Pattern TOTAL = Pattern.compile("gesamt|total|insgesamt|auszahl|ausgezahlt|bezahlt|\\bpaid|einzahlung|budget");
    private static final Pattern PROGRESS = Pattern.compile("(\\d[\\d.,]*\\s*[kmb]?)\\s*/\\s*(\\d[\\d.,]*\\s*[kmb]?)(?![\\p{L}])");
    private static final Pattern AMOUNT_LABEL = Pattern.compile("menge|anzahl|amount|quantity|gesucht|benötigt|verbleib|remaining|offen");
    private static final Pattern SELLER = Pattern.compile("(?:verkäufer|seller|anbieter|von|by)\\s*[:»]\\s*(\\.?\\w{2,20})");

    private static final Pattern ENDER_CHEST = Pattern.compile("ender[ -]?(chest|truhe|kiste)", Pattern.CASE_INSENSITIVE);

    private static final Pattern NEXT = Pattern.compile("\\bn(ä|ae)chste|\\bnext\\b|\\bweiter\\b|seite vor\\b");
    private static final Pattern PREVIOUS = Pattern.compile("\\bvorherige|\\bvorige|\\bletzte seite|\\bseite zurück|\\bprevious\\b|\\bprev\\b");

    private LoreParser() {}

    /** Title of an ender chest, also from plugins, e.g. "Ender-Chest (Page 1)". */
    public static boolean enderChest(String title) {
        return ENDER_CHEST.matcher(Money.clean(title)).find();
    }

    public record Listing(double unit, double total, String seller) {}

    /** @param remaining open amount, -1 if unknown */
    public record Order(double unit, long remaining) {}

    public static Listing listing(List<String> lore, int count) {
        double unit = -1, labelled = -1, any = -1;
        String seller = "";
        for (String raw : lore) {
            String line = Money.clean(raw).toLowerCase(Locale.ROOT);
            Matcher s = SELLER.matcher(line);
            if (s.find()) seller = s.group(1);
            if (IGNORE.matcher(line).find()) continue;
            boolean isUnit = UNIT.matcher(line).find();
            boolean isPrice = PRICE.matcher(line).find();
            OptionalDouble v = isUnit || isPrice ? afterLabel(line) : Money.find(line);
            if (v.isEmpty() || v.getAsDouble() <= 0) continue;
            if (isUnit) unit = v.getAsDouble();
            else if (isPrice && labelled < 0) labelled = v.getAsDouble();
            else if (any < 0) any = v.getAsDouble();
        }
        double total = labelled > 0 ? labelled : any;
        if (total > 0) return new Listing(total / Math.max(1, count), total, seller);
        return unit > 0 ? new Listing(unit, unit * Math.max(1, count), seller) : null;
    }

    public static Order order(List<String> lore) {
        double unit = -1, labelled = -1, any = -1;
        long remaining = -1;
        for (String raw : lore) {
            String line = Money.clean(raw).toLowerCase(Locale.ROOT);
            boolean isUnit = UNIT.matcher(line).find();
            if (!line.contains("$")) {
                Matcher p = PROGRESS.matcher(line);
                if (p.find()) {
                    OptionalDouble done = Money.parse(p.group(1)), all = Money.parse(p.group(2));
                    if (done.isPresent() && all.isPresent()) remaining = Math.max(0, Math.round(all.getAsDouble() - done.getAsDouble()));
                } else if (remaining < 0 && !isUnit && AMOUNT_LABEL.matcher(line).find()) {
                    OptionalDouble n = afterLabel(line);
                    if (n.isPresent()) remaining = Math.round(n.getAsDouble());
                }
            }
            if (IGNORE.matcher(line).find() || (TOTAL.matcher(line).find() && !isUnit)) continue;
            boolean isPrice = PRICE.matcher(line).find();
            OptionalDouble v = isUnit || isPrice ? afterLabel(line) : Money.find(line);
            if (v.isEmpty() || v.getAsDouble() <= 0) continue;
            if (isUnit && unit < 0) unit = v.getAsDouble();
            else if (isPrice && labelled < 0) labelled = v.getAsDouble();
            else if (any < 0) any = v.getAsDouble();
        }
        double price = unit > 0 ? unit : labelled > 0 ? labelled : any;
        return price > 0 ? new Order(price, remaining) : null;
    }

    /** @return 1 for a button to the next page, -1 for the previous one, otherwise 0 */
    public static int page(String name) {
        String s = Money.clean(name).toLowerCase(Locale.ROOT);
        return NEXT.matcher(s).find() ? 1 : PREVIOUS.matcher(s).find() ? -1 : 0;
    }

    /** The button for the next page is always there. A page has 36 places for offers, below them an empty row and the buttons. */
    public static boolean lastPage(int slots, IntPredicate empty) {
        return slots == 54 && !empty.test(0) && empty.test(35);
    }

    /** Button that changes the order of the list. @return 1 if the best price is first, 0 if another order is on, -1 for any other item */
    public static int sorted(String name, List<String> lore, boolean orders) {
        if (!Money.clean(name).equalsIgnoreCase("Filter")) return -1;
        for (String line : lore) {
            String s = Money.clean(line).toLowerCase(Locale.ROOT);
            if (s.contains(orders ? "geld pro item" : "niedrigster preis")) return s.startsWith(">") ? 1 : 0;
        }
        return -1;
    }

    private static OptionalDouble afterLabel(String line) {
        OptionalDouble strict = Money.find(line);
        if (strict.isPresent()) return strict;
        int colon = Math.max(line.indexOf(':'), line.indexOf('»'));
        return colon >= 0 ? Money.findLoose(line.substring(colon + 1)) : OptionalDouble.empty();
    }
}
