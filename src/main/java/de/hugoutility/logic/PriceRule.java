package de.hugoutility.logic;

/** Vergleich mit einem Wunschpreis, für die Preissuche und die Alarme. */
public enum PriceRule {
    BELOW("unter", "≤ "), ABOVE("über", "≥ "), ABOUT("ca.", "≈ "),
    /** Hauptsache, es ist überhaupt eins da. */
    ANY("jeder Preis", "");

    public final String title, sign;

    PriceRule(String title, String sign) {
        this.title = title;
        this.sign = sign;
    }

    /** @param tolerance erlaubte Abweichung bei ABOUT in Prozent */
    public boolean matches(double price, double target, double tolerance) {
        return price > 0 && switch (this) {
            case BELOW -> price <= target;
            case ABOVE -> price >= target;
            case ABOUT -> Math.abs(price - target) <= target * tolerance / 100;
            case ANY -> true;
        };
    }
}
