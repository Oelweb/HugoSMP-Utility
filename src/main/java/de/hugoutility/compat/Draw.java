package de.hugoutility.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/** Dünne Schicht über der Zeichen-API, die seit 26.1 andere Methodennamen hat. */
public final class Draw {
    //? if >=26.1 {
    private final GuiGraphicsExtractor g;

    public Draw(GuiGraphicsExtractor g) {
        this.g = g;
    }
    //?} else {
    /*private final GuiGraphics g;

    public Draw(GuiGraphics g) {
        this.g = g;
    }
    *///?}

    public static Font font() {
        return Minecraft.getInstance().font;
    }

    public int screenWidth() {
        return g.guiWidth();
    }

    public int screenHeight() {
        return g.guiHeight();
    }

    public void fill(int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + h, color);
    }

    public void outline(int x, int y, int w, int h, int color) {
        fill(x, y, w, 1, color);
        fill(x, y + h - 1, w, 1, color);
        fill(x, y + 1, 1, h - 2, color);
        fill(x + w - 1, y + 1, 1, h - 2, color);
    }

    public void text(String s, int x, int y, int color) {
        //? if >=26.1 {
        g.text(font(), s, x, y, color, true);
        //?} else
        /*g.drawString(font(), s, x, y, color, true);*/
    }

    public void text(FormattedCharSequence s, int x, int y, int color) {
        //? if >=26.1 {
        g.text(font(), s, x, y, color, true);
        //?} else
        /*g.drawString(font(), s, x, y, color, true);*/
    }

    public void centered(String s, int cx, int y, int color) {
        text(s, cx - font().width(s) / 2, y, color);
    }

    /** Text, der bei Platzmangel mit "…" gekürzt wird. */
    public void clipped(String s, int x, int y, int maxWidth, int color) {
        text(font().width(s) <= maxWidth ? s : font().plainSubstrByWidth(s, Math.max(0, maxWidth - font().width("…"))) + "…", x, y, color);
    }

    public void item(ItemStack stack, int x, int y, boolean decorations) {
        //? if >=26.1 {
        g.item(stack, x, y);
        if (decorations) g.itemDecorations(font(), stack, x, y);
        //?} else {
        /*g.renderItem(stack, x, y);
        if (decorations) g.renderItemDecorations(font(), stack, x, y);
        *///?}
    }

    /** Item in beliebiger Größe, z. B. 10 für Textzeilen oder 24 für Karten. */
    public void item(ItemStack stack, float x, float y, float size) {
        push(x, y, size / 16f);
        item(stack, 0, 0, false);
        pop();
    }

    public void image(Identifier texture, int x, int y, int w, int h) {
        g.blit(texture, x, y, x + w, y + h, 0, 1, 0, 1);
    }

    public void clip(int x, int y, int w, int h) {
        g.enableScissor(x, y, x + w, y + h);
    }

    public void unclip() {
        g.disableScissor();
    }

    /** Alles danach liegt über dem bisher Gezeichneten. */
    public void layer() {
        g.nextStratum();
    }

    public void push(float x, float y, float scale) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
    }

    public void pop() {
        g.pose().popMatrix();
    }
}
