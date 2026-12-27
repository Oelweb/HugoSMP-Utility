package de.hugoutility.logic;

/** Comparison with a target price, for the price filter and the alerts. */
public enum PriceRule {
    BELOW("max", "≤ "), ABOVE("min", "≥ "), ABOUT("about", "≈ "),
    /** Any listing at all will do. */
    ANY("any price", "");

    public final String title, sign;

    PriceRule(String title, String sign) {
        this.title = title;
        this.sign = sign;
    }

    /** @param tolerance allowed deviation for ABOUT in percent */
    public boolean matches(double price, double target, double tolerance) {
        return price > 0 && switch (this) {
            case BELOW -> price <= target;
            case ABOVE -> price >= target;
            case ABOUT -> Math.abs(price - target) <= target * tolerance / 100;
            case ANY -> true;
        };
    }
}
