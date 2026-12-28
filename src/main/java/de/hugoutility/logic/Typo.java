package de.hugoutility.logic;

import java.util.Collection;
import java.util.Locale;

/** Finds the name somebody probably meant. */
public final class Typo {
    private Typo() {}

    /** @return the closest name within one mistake (two in long words), or null */
    public static String closest(String typed, Collection<String> names) {
        String a = typed.toLowerCase(Locale.ROOT);
        int limit = a.length() < 4 ? 0 : a.length() < 8 ? 1 : 2, best = limit + 1;
        String found = null;
        for (String name : names) {
            if (Math.abs(name.length() - a.length()) >= best) continue;
            int d = distance(a, name.toLowerCase(Locale.ROOT));
            if (d >= best) continue;
            best = d;
            found = name;
        }
        return found;
    }

    /** Missing, extra, wrong and swapped letters count as one mistake each. */
    private static int distance(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) {
            for (int j = 0; j <= b.length(); j++) {
                if (i == 0 || j == 0) {
                    d[i][j] = i + j;
                    continue;
                }
                int wrong = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                d[i][j] = Math.min(Math.min(d[i - 1][j], d[i][j - 1]) + 1, d[i - 1][j - 1] + wrong);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
            }
        }
        return d[a.length()][b.length()];
    }
}
