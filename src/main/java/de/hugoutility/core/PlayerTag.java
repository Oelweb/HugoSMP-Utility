package de.hugoutility.core;

import de.hugoutility.gui.Theme;

/** Your own tag for a player. */
public enum PlayerTag {
    FRIEND("Friend", "★", Theme.GREEN), TRADER("Trader", "◆", Theme.YELLOW), SCAMMER("Scammer", "⚠", Theme.RED), NOTE("Note", "✎", Theme.PURPLE);

    public final String title, symbol;
    public final int color;

    PlayerTag(String title, String symbol, int color) {
        this.title = title;
        this.symbol = symbol;
        this.color = color;
    }
}
