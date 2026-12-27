package de.hugoutility.logic;

import java.util.Locale;
import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads and writes amounts of money, e.g. "$1,5K", "47.000 $" or "$1.79B". */
public final class Money {
    private static final String NUMBER = "\\d(?:[\\d.,' ]*\\d)?";
    private static final String SUFFIX = "(?:mio|mrd|tsd|[kmbt])(?![\\p{L}])";
    private static final Pattern AMOUNT = Pattern.compile(
            "\\$\\s*(" + NUMBER + ")\\s*(" + SUFFIX + ")?|(" + NUMBER + ")\\s*(" + SUFFIX + ")?\\s*\\$", Pattern.CASE_INSENSITIVE);
    private static final Pattern PLAIN = Pattern.compile("(" + NUMBER + ")\\s*(" + SUFFIX + ")?", Pattern.CASE_INSENSITIVE);
    private static final String SMALL_CAPS = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";

    /** Decides between "1,5K" and "1.5K"; both are always understood when reading. */
    public static volatile Locale locale = Locale.GERMANY;

    private Money() {}

    /** Removes color codes and turns small caps (common on servers) into normal letters. */
    public static String clean(String raw) {
        StringBuilder out = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '§') {
                i++;
                continue;
            }
            int caps = SMALL_CAPS.indexOf(c);
            if (caps >= 0) c = (char) ('a' + caps);
            else if (c == '\u00a0' || c == '\u202f') c = ' ';
            out.append(c);
        }
        return out.toString().strip();
    }

    /** First amount with a dollar sign in the line. */
    public static OptionalDouble find(String line) {
        Matcher m = AMOUNT.matcher(line);
        if (!m.find()) return OptionalDouble.empty();
        return m.group(1) != null ? value(m.group(1), m.group(2)) : value(m.group(3), m.group(4));
    }

    /** Amount with or without a dollar sign; for input and lines like "Geld: 1,5K". */
    public static OptionalDouble findLoose(String line) {
        OptionalDouble strict = find(line);
        if (strict.isPresent()) return strict;
        Matcher m = PLAIN.matcher(line);
        return m.find() ? value(m.group(1), m.group(2)) : OptionalDouble.empty();
    }

    /** The whole input must be an amount, otherwise empty. */
    public static OptionalDouble parse(String input) {
        String s = input.strip().replace("$", "");
        Matcher m = PLAIN.matcher(s.strip());
        return m.matches() ? value(m.group(1), m.group(2)) : OptionalDouble.empty();
    }

    private static OptionalDouble value(String number, String suffix) {
        String s = number.replace(" ", "").replace("'", "");
        int lastDot = s.lastIndexOf('.'), lastComma = s.lastIndexOf(',');
        int last = Math.max(lastDot, lastComma);
        if (last >= 0) {
            char sep = s.charAt(last);
            boolean both = lastDot >= 0 && lastComma >= 0;
            boolean repeated = s.indexOf(sep) != last;
            // "47.000" without a suffix is a thousands separator, "1.500K" is not.
            boolean thousands = repeated || (!both && suffix == null && s.length() - last - 1 == 3);
            String whole = s.substring(0, last).replace(".", "").replace(",", "");
            s = thousands ? whole + s.substring(last + 1) : whole + "." + s.substring(last + 1);
        }
        double factor = suffix == null ? 1 : switch (suffix.toLowerCase(Locale.ROOT)) {
            case "k", "tsd" -> 1e3;
            case "m", "mio" -> 1e6;
            case "b", "mrd" -> 1e9;
            default -> 1e12;
        };
        try {
            return OptionalDouble.of(Double.parseDouble(s) * factor);
        } catch (NumberFormatException e) {
            return OptionalDouble.empty();
        }
    }

    public static String format(double v) {
        String sign = v < 0 ? "-" : "";
        double a = Math.abs(v);
        String[] units = {"", "K", "M", "B", "T"};
        int u = 0;
        // 999.95 instead of 1000: otherwise "1000K" would appear instead of "1M".
        while (a >= (u == 0 ? 1000 : 999.995) && u < units.length - 1) {
            a /= 1000;
            u++;
        }
        String n = String.format(locale, "%.2f", a);
        n = n.replaceFirst("[.,]?0+$", "");
        return sign + "$" + (n.isEmpty() ? "0" : n) + units[u];
    }
}
