package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.compat.BaseScreen;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Config;
import de.hugoutility.core.Module;
import de.hugoutility.core.Modules;
import de.hugoutility.gui.Anim;
import de.hugoutility.gui.HudEditorScreen;
import de.hugoutility.gui.Theme;
import de.hugoutility.logic.Circle;
import de.hugoutility.logic.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;

/** Movable in-game displays. */
public final class Hud {
    /** @param big large icons for equipment, small ones for text rows */
    public record Row(ItemStack icon, String text, int color, boolean big) {
        static Row of(Item icon, String text) {
            return of(icon, text, Theme.TEXT);
        }

        static Row of(Item icon, String text, int color) {
            return new Row(new ItemStack(icon), text, color, false);
        }

        int height() {
            return big ? 17 : 12;
        }

        int iconSize() {
            return big ? 16 : 10;
        }

        int width() {
            return iconSize() + 4 + Draw.font().width(text);
        }
    }

    public static final class Widget {
        public final String id, name;
        final Module module;
        final Supplier<List<Row>> rows;
        final Supplier<List<Row>> sample;
        private final double[] fallback;
        /** Last drawn area in screen pixels: x, y, width, height. */
        public final int[] bounds = new int[4];

        Widget(String id, String name, Module module, double x, double y, Supplier<List<Row>> sample, Supplier<List<Row>> rows) {
            this.id = id;
            this.name = name;
            this.module = module;
            this.rows = rows;
            this.sample = sample;
            this.fallback = new double[] {x, y, 1};
        }

        public double[] position() {
            double[] p = Config.hud.get(id);
            return p != null && p.length == 3 ? p : fallback.clone();
        }

        public void move(double x, double y, double scale) {
            Config.hud.put(id, new double[] {Math.clamp(x, 0, 1), Math.clamp(y, 0, 1), Math.clamp(scale, 0.5, 3)});
        }

        public void reset() {
            Config.hud.remove(id);
        }

        public boolean active() {
            return module.on && (module != Modules.BLUEPRINT || Modules.BLUEPRINT_HUD.value || Builds.placing() || Capture.marking());
        }
    }

    private static final Set<EquipmentSlot> WARNED = new HashSet<>();

    private static final Anim ANIM = new Anim();

    // Sample rows are created on display because finished items do not exist before joining a world.
    public static final List<Widget> WIDGETS = List.of(
            new Widget("info", "Info", Modules.INFO, 0.005, 0.01, () -> List.of(Row.of(Items.CLOCK, "144 FPS"), Row.of(Items.COMPASS, "100 64 -200")), Hud::info),
            new Widget("wallet", "Money Tracker", Modules.WALLET, 0.005, 0.32,
                    () -> List.of(Row.of(Items.EMERALD, "+$500K", Theme.GREEN), Row.of(Items.REDSTONE, "-$120K", Theme.RED_LIGHT), Row.of(Items.CLOCK, "$380K" + t(" / h"))), Hud::wallet),
            new Widget("armor", "Armor", Modules.ARMOR, 0.995, 0.6,
                    () -> List.of(new Row(new ItemStack(Items.DIAMOND_HELMET), "100 %", Theme.GREEN, true), new Row(new ItemStack(Items.DIAMOND_CHESTPLATE), "80 %", Theme.GREEN, true)), Hud::armor),
            new Widget("effects", "Potion timer", Modules.EFFECTS, 0.995, 0.15,
                    () -> List.of(Row.of(Items.POTION, t("Strength") + " 2  1:30"), Row.of(Items.POTION, t("Speed") + "  0:45")), Hud::effects),
            new Widget("totems", "Totems", Modules.TOTEMS, 0.62, 0.99, () -> List.of(new Row(new ItemStack(Items.TOTEM_OF_UNDYING), "3", Theme.TEXT, true)), Hud::totems),
            new Widget("friends", "Friends online", Modules.FRIENDS_HUD, 0.005, 0.6, () -> List.of(Row.of(Items.PLAYER_HEAD, "Alex", Theme.TEXT), Row.of(Items.PLAYER_HEAD, "Steve", Theme.TEXT)), Hud::friends),
            new Widget("blueprint", "Build helper", Modules.BLUEPRINT, 0.995, 0.35,
                    () -> List.of(Row.of(Items.FILLED_MAP, "Farm  42 %"), Row.of(Items.LADDER, t("Layer %s of %s", 3, 7)), Row.of(Items.OAK_PLANKS, "12/64")), Builds::rows));

    private Hud() {}

    static void draw(Draw d) {
        if (Minecraft.getInstance().player == null || Compat.screen() instanceof HudEditorScreen) return;
        ANIM.frame();
        Theme.update();
        for (Widget w : WIDGETS) if (w.active()) draw(d, w, w.rows.get());
        // Containers and our own screens draw the toasts themselves so that they lie on top.
        if (!(Compat.screen() instanceof AbstractContainerScreen<?>) && !(Compat.screen() instanceof BaseScreen)) Toasts.draw(d);
    }

    /** Shows sample values in the editor if there is nothing to display right now. */
    public static void drawForEditor(Draw d, Widget w) {
        List<Row> rows = Minecraft.getInstance().player == null ? List.of() : w.rows.get();
        draw(d, w, rows.isEmpty() ? w.sample.get() : rows);
    }

    private static void draw(Draw d, Widget widget, List<Row> rows) {
        if (rows.isEmpty()) return;
        double[] p = widget.position();
        float scale = (float) p[2];
        int w = rows.stream().mapToInt(Row::width).max().orElse(0) + 9, h = rows.stream().mapToInt(Row::height).sum() + 5;
        int sw = Math.round(w * scale), sh = Math.round(h * scale);
        int x = (int) Math.round(p[0] * Math.max(0, d.screenWidth() - sw)), y = (int) Math.round(p[1] * Math.max(0, d.screenHeight() - sh));
        widget.bounds[0] = x;
        widget.bounds[1] = y;
        widget.bounds[2] = sw;
        widget.bounds[3] = sh;
        d.push(x, y, scale);
        d.fill(0, 0, w, h, Theme.BLACK);
        d.fill(1, 1, w - 2, h - 2, 0xD8160F1A);
        d.fill(1, 1, w - 2, 1, Theme.accent);
        int ry = 4;
        for (Row r : rows) {
            d.item(r.icon, 4, ry, r.iconSize());
            d.text(r.text, 8 + r.iconSize(), ry + (r.iconSize() - 8) / 2, r.color);
            ry += r.height();
        }
        d.pop();
    }

    /** Amount of money that counts up to the new value. */
    private static String money(String key, double value) {
        return Money.format(ANIM.to(key, value, Math.max(1, Math.abs(value) * 0.001)));
    }

    private static LocalPlayer player() {
        return Minecraft.getInstance().player;
    }

    private static List<Row> info() {
        List<Row> rows = new ArrayList<>();
        if (Modules.INFO_FPS.value) rows.add(Row.of(Items.CLOCK, Minecraft.getInstance().getFps() + " FPS"));
        PlayerInfo info = player().connection.getPlayerInfo(player().getUUID());
        if (Modules.INFO_PING.value && info != null) rows.add(Row.of(Items.ENDER_PEARL, info.getLatency() + " ms"));
        if (Modules.INFO_COORDS.value && !Modules.STREAMER.on) {
            rows.add(Row.of(Items.COMPASS, player().getBlockX() + " " + player().getBlockY() + " " + player().getBlockZ()));
        }
        if (Modules.INFO_BALANCE.value && Wallet.balance >= 0 && !Modules.STREAMER.on) rows.add(Row.of(Items.GOLD_INGOT, money("balance", Wallet.balance)));
        return rows;
    }

    private static List<Row> wallet() {
        if (Wallet.balance < 0 || Modules.STREAMER.on) return List.of();
        List<Row> rows = new ArrayList<>();
        rows.add(Row.of(Items.EMERALD, "+" + money("in", Wallet.in), Theme.GREEN));
        rows.add(Row.of(Items.REDSTONE, "-" + money("out", Wallet.out), Theme.RED_LIGHT));
        rows.add(Row.of(Items.CLOCK, money("hour", Wallet.perHour()) + t(" / h")));
        if (Modules.WALLET_TODAY.value) rows.add(Row.of(Items.GOLD_INGOT, t("Today %s", money("today", Wallet.today().in - Wallet.today().out))));
        if (Modules.WALLET_SELL.value && Wallet.today().sell > 0) {
            rows.add(Row.of(Items.HOPPER, t("Sell %s · today %s", money("sold", Wallet.sold), money("soldToday", Wallet.today().sell))));
        }
        return rows;
    }

    private static final List<EquipmentSlot> SLOTS = List.of(
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND);

    private static int percent(ItemStack s) {
        return Math.round(100f * (s.getMaxDamage() - s.getDamageValue()) / s.getMaxDamage());
    }

    private static List<Row> armor() {
        List<Row> rows = new ArrayList<>();
        for (EquipmentSlot slot : SLOTS) {
            ItemStack s = player().getItemBySlot(slot);
            if (s.isEmpty() || !s.isDamageableItem()) continue;
            int p = percent(s);
            rows.add(new Row(s, p + " %", p > 50 ? Theme.GREEN : p > 20 ? Theme.YELLOW : Theme.RED_LIGHT, true));
        }
        return rows;
    }

    public static void checkDurability() {
        if (!Modules.ARMOR.on) return;
        for (EquipmentSlot slot : SLOTS) {
            ItemStack s = player().getItemBySlot(slot);
            boolean low = !s.isEmpty() && s.isDamageableItem() && percent(s) < Modules.ARMOR_WARN.value;
            if (!low) WARNED.remove(slot);
            else if (WARNED.add(slot)) Toasts.warn(t("%s has only %s %% durability left", s.getHoverName().getString(), percent(s)));
        }
    }

    private static List<Row> effects() {
        List<Row> rows = new ArrayList<>();
        for (MobEffectInstance e : player().getActiveEffects()) {
            String level = e.getAmplifier() > 0 ? " " + (e.getAmplifier() + 1) : "";
            int seconds = e.getDuration() / 20;
            String time = e.isInfiniteDuration() ? "∞" : String.format("%d:%02d", seconds / 60, seconds % 60);
            rows.add(Row.of(Items.POTION, e.getEffect().value().getDisplayName().getString() + level + "  " + time,
                    !e.isInfiniteDuration() && seconds < 10 ? Theme.RED_LIGHT : Theme.TEXT));
        }
        return rows;
    }

    /** Heads as items; created once because this runs every frame. */
    private static final Map<UUID, ItemStack> HEADS = new HashMap<>();

    private static List<Row> friends() {
        Circle c = Friends.circle();
        return c.friends().stream().filter(Circle.Friend::online).limit(8).map(f -> {
            UUID id = c.ids().get(f.name());
            ItemStack head = id == null ? new ItemStack(Items.PLAYER_HEAD) : HEADS.computeIfAbsent(id, i -> {
                ItemStack s = new ItemStack(Items.PLAYER_HEAD);
                s.set(DataComponents.PROFILE, ResolvableProfile.createUnresolved(i));
                return s;
            });
            return new Row(head, f.name() + (f.status().isEmpty() ? "" : " · " + f.status()), f.busy() ? Theme.YELLOW : Theme.TEXT, false);
        }).toList();
    }

    private static List<Row> totems() {
        int count = 0;
        for (int i = 0; i < player().getInventory().getContainerSize(); i++) {
            ItemStack s = player().getInventory().getItem(i);
            if (s.is(Items.TOTEM_OF_UNDYING)) count += s.getCount();
        }
        return count == 0 ? List.of() : List.of(new Row(new ItemStack(Items.TOTEM_OF_UNDYING), String.valueOf(count), Theme.TEXT, true));
    }
}
