package de.hugoutility.logic;

/** Comparison with a target price, for the price filter and the alerts. */
public enum PriceRule {
    BELOW("max", "cheaper", "%s or less", "Cheap: %s"), ABOVE("min", "pricier", "%s or more", "Price is up: %s"), ABOUT("about", "around", "around %s", "Price fits: %s"),
    /** Any listing at all will do. */
    ANY("", "in the AH", "any price", "In the AH: %s");

    /** Short name in the filter, choice for an alert, the alert in words, headline of its ping. */
    public final String title, choice, words, news;

    PriceRule(String title, String choice, String words, String news) {
        this.title = title;
        this.choice = choice;
        this.words = words;
        this.news = news;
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
