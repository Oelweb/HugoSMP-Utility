package de.hugoutility.core;

import de.hugoutility.gui.Theme;

/** Eigene Markierung für einen Spieler. */
public enum PlayerTag {
    FRIEND("Freund", "★", Theme.GREEN), TRADER("Händler", "◆", Theme.YELLOW), SCAMMER("Scammer", "⚠", Theme.RED), NOTE("Notiz", "✎", Theme.PURPLE);

    public final String title, symbol;
    public final int color;

    PlayerTag(String title, String symbol, int color) {
        this.title = title;
        this.symbol = symbol;
        this.color = color;
    }
}
