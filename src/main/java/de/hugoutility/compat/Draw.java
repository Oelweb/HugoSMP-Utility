package de.hugoutility.compat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
*///?}
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;

/** Thin layer over the drawing API, whose methods were renamed in 26.1. */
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

    /** Text that is shortened with "…" when space is tight. */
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

    /** Item at any size, e.g. 10 for text rows or 24 for cards. */
    public void item(ItemStack stack, float x, float y, float size) {
        push(x, y, size / 16f);
        item(stack, 0, 0, false);
        pop();
    }

    public void image(Identifier texture, int x, int y, int w, int h) {
        g.blit(texture, x, y, x + w, y + h, 0, 1, 0, 1);
    }

    private static final Map<UUID, Supplier<PlayerSkinRenderCache.RenderInfo>> SKINS = new HashMap<>();

    /** Head of a player; the default skin until the real one has been loaded. */
    public void head(UUID id, int x, int y, int size) {
        PlayerSkin skin = id == null ? DefaultPlayerSkin.getDefaultSkin() : SKINS.computeIfAbsent(id,
                i -> Minecraft.getInstance().playerSkinRenderCache().createLookup(ResolvableProfile.createUnresolved(i))).get().playerSkin();
        //? if >=26.1 {
        PlayerFaceExtractor.extractRenderState(g, skin, x, y, size);
        //?} else
        /*PlayerFaceRenderer.draw(g, skin, x, y, size);*/
    }

    public void clip(int x, int y, int w, int h) {
        g.enableScissor(x, y, x + w, y + h);
    }

    public void unclip() {
        g.disableScissor();
    }

    /** Everything after this lies above what was drawn before. */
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
