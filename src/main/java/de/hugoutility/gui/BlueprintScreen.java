package de.hugoutility.gui;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.compat.BaseScreen;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Config;
import de.hugoutility.core.Modules;
import de.hugoutility.feature.Blueprint;
import de.hugoutility.feature.Builds;
import de.hugoutility.feature.Capture;
import de.hugoutility.feature.Friends;
import de.hugoutility.feature.Guide;
import de.hugoutility.feature.ItemPrices;
import de.hugoutility.feature.Live;
import de.hugoutility.feature.Market;
import de.hugoutility.feature.Materials;
import de.hugoutility.feature.Toasts;
import de.hugoutility.feature.Together;
import de.hugoutility.logic.Circle;
import de.hugoutility.logic.Iso;
import de.hugoutility.logic.Money;
import de.hugoutility.logic.Origins;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;

/** Everything about building from schematics: builds, files, materials and friends. A list on the left, details on the right. */
public final class BlueprintScreen extends BaseScreen {
    private static final int ROW = 26, BUILDS = 0, FILES = 1, MATERIALS = 2, FRIENDS = 3;
    private static int tab;
    private static boolean whole, raw;
    /** Materials of the file that is looked at instead of the active build. */
    private boolean ofFile;
    private static String file;

    private EditBox search, nameBox;
    private String query = "", named = "";
    private int x, y, w, h, lx, lw, rx, rw, top, bottom, scroll, scrollMax;

    private Config.Build chosen = Builds.active();
    private List<Iso.Bar> plan = List.of();
    private long planAt;

    private List<String> files;
    private long filesAt;
    private Blueprint preview;
    private String error;
    private int turn;
    private List<Iso.Bar> picture = List.of();
    private List<Map.Entry<Item, Integer>> cost = List.of();

    /** @param have carried, by friends as well @param open not placed yet @param missing nobody has it */
    private record Line(String id, ItemStack icon, String name, long have, long open, long missing, String note) {}

    /** In front of the name of an animal, because a chicken is also something to eat. */
    private static final String MOB = "mob:";

    /** @param unknown kinds of items nobody has seen a price of @param top the most expensive ones with their share */
    private record Price(double sum, int unknown, List<Map.Entry<String, Double>> top) {}

    private static final Price FREE = new Price(0, 0, List.of());
    /** Of the whole file, and of what is still missing in the list of materials. */
    private Price price = FREE, missing = FREE;

    private List<Line> lines = List.of();
    private long linesAt;
    /** Block of the build another one is chosen for, or null; and the choice. */
    private Item swap;
    private List<Item> choice = List.of();
    private String choiceFor;
    /** Items clicked through one after the other, with the amounts needed. */
    private final List<Map.Entry<String, Long>> path = new ArrayList<>();

    public BlueprintScreen() {
        super("HugoUtility builds");
        Modules.BLUEPRINT.on = true;
        if (tab == BUILDS && Config.builds.isEmpty()) tab = FILES;
        if (!Together.invites().isEmpty()) tab = FRIENDS;
        if (Builds.placing()) tab = BUILDS;
    }

    /** With the friends in front. */
    static BlueprintScreen friends() {
        tab = FRIENDS;
        return new BlueprintScreen();
    }

    /** With the files in front. */
    public static BlueprintScreen files() {
        BlueprintScreen s = new BlueprintScreen();
        tab = FILES;
        return s;
    }

    @Override
    protected void init() {
        w = Math.min(width - 16, 500);
        h = Math.min(height - 16, 290);
        x = (width - w) / 2;
        y = (height - h) / 2;
        lx = x + 10;
        lw = w * 9 / 20;
        rx = lx + lw + 15;
        rw = x + w - 10 - rx;
        top = y + 38;
        bottom = y + h - 30;
        search = input(t("Search…"));
        search.setValue(query);
        search.setResponder(s -> {
            query = s;
            scroll = 0;
        });
        nameBox = input(t("Name"));
        nameBox.setMaxLength(40);
        nameBox.setValue(named);
        nameBox.setResponder(s -> named = s);
        if (file != null && preview == null) load(file);
    }

    private void show(int index) {
        tab = index;
        scroll = 0;
        search.setValue("");
        path.clear();
        swap = null;
        ofFile = false;
        linesAt = 0;
    }

    private boolean found(String name) {
        return name.toLowerCase(Locale.ROOT).contains(query.strip().toLowerCase(Locale.ROOT));
    }

    // ---- Frame ----

    @Override
    protected void draw(Draw d, int mx, int my) {
        Together.tick();
        Theme.window(d, x, y, w, h);
        int invites = Together.invites().size();
        List<String> titles = List.of(t("My builds"), t("Files"), t("Materials"), t("Together") + (invites > 0 ? " (" + invites + ")" : ""));
        if (Theme.modern()) {
            tabs(d, x, y, w, x + w - 10, titles, tab, mx, my, this::show);
        } else {
            Theme.logo(d, lx - 1, y + 9, 20);
            int bw = (w - 20 - 24) / 4;
            for (int i = 0; i < 4; i++) {
                int index = i;
                button(d, lx + 24 + i * bw, y + 11, bw - 3, 17, titles.get(i), tab == i, mx, my, () -> show(index));
            }
        }
        d.fill(lx + lw + 7, top, 1, y + h - 8 - top, Theme.LINE);
        search.setVisible(tab != BUILDS);
        nameBox.setVisible(tab == FILES && Capture.ready());
        if (tab == FILES) files(d, mx, my);
        else if (tab == MATERIALS) materials(d, mx, my);
        else if (tab == FRIENDS) friends(d, mx, my);
        else builds(d, mx, my);
    }

    private interface Row {
        void draw(int index, int ry);
    }

    private void list(Draw d, int from, int to, int count, Row row) {
        scrollMax = Math.max(0, count * ROW - (to - from));
        scroll = Math.clamp(scroll, 0, scrollMax);
        int shown = (int) Math.round(anim.to("scroll" + tab, scroll, 0.4));
        beginClip(d, lx, from, lw, to - from);
        for (int i = Math.max(0, shown / ROW); i < count && i * ROW - shown < to - from; i++) row.draw(i, from + i * ROW - shown);
        endClip(d);
        scrollBar(d, lx + lw + 2, from, to - from, shown, scrollMax);
    }

    private void empty(Draw d, String title, String... more) {
        int cy = top + 30;
        d.centered(title, lx + lw / 2, cy, Theme.TEXT);
        for (String s : more) d.centered(s, lx + lw / 2, cy += 13, Theme.MUTED);
    }

    private void bar(Draw d, int bx, int by, int bw, int bh, double part, int color) {
        d.fill(bx, by, bw, bh, Theme.BLACK);
        d.fill(bx + 1, by + 1, bw - 2, bh - 2, Theme.CARD);
        d.fill(bx + 1, by + 1, (int) ((bw - 2) * Math.clamp(part, 0, 1)), bh - 2, color);
    }

    private void bars(Draw d, List<Iso.Bar> bars, int px, int py) {
        for (Iso.Bar b : bars) d.fill(px + b.x(), py + b.y(), b.w(), b.h(), b.color());
    }

    /** Text on the right over several lines. Returns where it ends. */
    private int wrapped(Draw d, String text, int ty, int color) {
        for (FormattedCharSequence line : font.split(Component.literal(text), rw)) {
            d.text(line, rx, ty, color);
            ty += 11;
        }
        return ty;
    }

    private void title(Draw d, String text, int tx, int ty, int tw) {
        d.push(tx, ty, 1.3f);
        d.clipped(text, 0, 0, (int) (tw / 1.3f), Theme.TEXT);
        d.pop();
    }

    // ---- My builds ----

    private void builds(Draw d, int mx, int my) {
        List<Config.Build> all = Config.builds.stream().sorted(Comparator.comparing((Config.Build b) -> b != Builds.active()).thenComparing(b -> -b.usedAt)).toList();
        if (chosen == null || !all.contains(chosen)) chosen = all.isEmpty() ? null : all.getFirst();
        list(d, top, bottom, all.size(), (i, ry) -> {
            Config.Build b = all.get(i);
            boolean active = b == Builds.active() && !Builds.placing();
            Theme.row(d, lx, ry, lw, ROW - 2, anim.to("build" + b.id, hit(lx, ry, lw, ROW - 1, mx, my, () -> chosen = b) || b == chosen));
            d.fill(lx, ry, 2, ROW - 2, active ? Theme.GREEN : b.finished ? Theme.YELLOW : Theme.LINE);
            int done = active ? Builds.done() : b.done, total = active ? Builds.blocks() : b.total;
            String percent = Builds.percent(done, total);
            d.clipped((b.shared != null ? "☺ " : "") + b.name, lx + 8, ry + 4, lw - font.width(percent) - 22, Theme.TEXT);
            d.text(percent, lx + lw - 6 - font.width(percent), ry + 4, b.finished ? Theme.GREEN : Theme.MUTED);
            bar(d, lx + 8, ry + 15, lw - 14, 5, total == 0 ? 0 : done / (double) total, b.finished ? Theme.GREEN : Theme.accent);
        });
        if (all.isEmpty()) empty(d, t("Nothing built yet"), t("Choose a schematic under Files"));
        button(d, lx, y + h - 23, lw, 16, "+ " + t("New build"), all.isEmpty(), mx, my, () -> show(FILES));
        if (Builds.placing()) putting(d, mx, my);
        else if (chosen != null) build(d, chosen, mx, my);
    }

    /** The build still follows the crosshair; here it can be put down without a click into the world. */
    private void putting(Draw d, int mx, int my) {
        Config.Build b = Builds.active();
        int cy = top, half = (rw - 3) / 2;
        title(d, b.name, rx, cy, rw);
        cy += 14;
        d.clipped(b.x + " " + b.y + " " + b.z + " · " + t("not put down yet"), rx, cy, rw, Theme.YELLOW);
        cy += 16;
        button(d, rx, cy, rw, 20, t("Put it here"), true, mx, my, () -> {
            Builds.put();
            onClose();
        });
        cy += 23;
        button(d, rx, cy, half, 16, t("Turn"), false, mx, my, () -> Builds.turn(false));
        button(d, rx + half + 3, cy, half, 16, t("Mirror"), false, mx, my, () -> Builds.turn(true));
        cy += 19;
        button(d, rx, cy, rw, 16, t("Cancel"), false, mx, my, Builds::cancel);
        wrapped(d, t("Or close this window, look where it should stand and left click. The mouse wheel moves it up and down."), cy + 24, Theme.MUTED);
    }

    private void build(Draw d, Config.Build b, int mx, int my) {
        boolean active = b == Builds.active(), here = Builds.here(b), guest = Together.guest(b);
        int cy = top;
        title(d, b.name, rx, cy, rw);
        cy += 14;
        d.clipped(b.x + " " + b.y + " " + b.z + " · " + (here ? t("in this world") : b.server.replaceFirst("^local:", "")) + (guest ? " · " + t("from %s", b.owner) : ""), rx, cy, rw, Theme.MUTED);
        cy += 12;
        int done = active ? Builds.done() : b.done, total = active ? Builds.blocks() : b.total;
        d.clipped(t("%s of %s blocks", number(done), number(total)) + (active && Builds.wrong() > 0 ? " · " + t("%s wrong", Builds.wrong()) : "") + " · " + Builds.time(b.seconds), rx, cy, rw,
                active && Builds.wrong() > 0 ? Theme.RED_LIGHT : Theme.TEXT);
        cy += 11;
        bar(d, rx, cy, rw, 7, total == 0 ? 0 : done / (double) total, done == total && total > 0 ? Theme.GREEN : Theme.accent);
        cy += 12;
        int by = y + h - 23, half = (rw - 3) / 2, third = (rw - 6) / 3;
        if (!active) {
            button(d, rx, cy, rw, 20, t("Continue building"), true, mx, my, () -> resume(b));
            delete(d, b, rx, by, rw, mx, my);
            return;
        }
        if (Builds.placing() || Builds.print() == null) return;
        button(d, rx, cy, half, 16, t("Layer by layer"), !b.all, mx, my, () -> Builds.all(false));
        button(d, rx + half + 3, cy, half, 16, t("Everything"), b.all, mx, my, () -> Builds.all(true));
        cy += 19;
        if (!b.all) {
            int open = Builds.open(b.layer);
            button(d, rx, cy, 18, 16, "‹", false, mx, my, () -> Builds.layer(-1));
            button(d, rx + rw - 18, cy, 18, 16, "›", false, mx, my, () -> Builds.layer(1));
            d.centered((rw < 180 ? b.layer + 1 + "/" + Builds.print().h() : t("Layer %s of %s", b.layer + 1, Builds.print().h())) + " · " + (open == 0 ? t("done") : t("%s left", open)), rx + rw / 2, cy + 4, open == 0 ? Theme.GREEN : Theme.TEXT);
            cy += 19;
            hit(rx, cy, rw, 13, mx, my, () -> Builds.follow(!b.follow));
            d.clipped(t("Go to the next layer by itself"), rx, cy + 2, rw - 28, Theme.MUTED);
            Theme.toggle(d, rx + rw - 22, cy, anim.to("follow", b.follow));
            cy += 15;
        }
        int space = by - 22 - (guest ? 0 : 19) - cy;
        if (!b.all && space > 24) plan(d, b, cy, space - 3);
        if (!guest) {
            String[] names = {t("West"), t("East"), t("North"), t("South"), "↑", "↓"};
            int[][] steps = {{-1, 0, 0}, {1, 0, 0}, {0, 0, -1}, {0, 0, 1}, {0, 1, 0}, {0, -1, 0}};
            int bw = (rw + 2) / 6;
            for (int i = 0; i < 6; i++) {
                int[] s = steps[i];
                button(d, rx + i * bw, by - 38, bw - 2, 16, rw < 180 ? names[i].substring(0, 1) : names[i], false, mx, my, () -> Builds.shift(s[0], s[1], s[2]));
            }
            button(d, rx, by - 19, third, 16, t("Move"), false, mx, my, () -> {
                Builds.move();
                onClose();
            });
            button(d, rx + third + 3, by - 19, third, 16, t("Turn"), false, mx, my, () -> Builds.turn(false));
            button(d, rx + 2 * (third + 3), by - 19, third, 16, t("Mirror"), false, mx, my, () -> Builds.turn(true));
        }
        button(d, rx, by, half, 16, t("Take a break"), true, mx, my, () -> {
            Builds.pause();
            Toasts.info(t("Your progress is safe. Continue any time under My builds."));
        });
        delete(d, b, rx + half + 3, by, half, mx, my);
    }

    private void delete(Draw d, Config.Build b, int bx, int by, int bw, int mx, int my) {
        button(d, bx, by, bw, 16, Together.guest(b) ? t("Leave") : t("Delete"), false, mx, my, () -> {
            if (Market.confirmed("build" + b.id, t("Remove %s from the list? Click again.", b.name))) Builds.delete(b);
        });
    }

    /** The layer from above: what is done is dark, what is missing has the color of its block. */
    private void plan(Draw d, Config.Build b, int py, int ph) {
        Blueprint p = Builds.print();
        if (System.currentTimeMillis() - planAt > 400) {
            planAt = System.currentTimeMillis();
            int offset = b.layer * p.w() * p.l();
            int[] colors = colors(p);
            plan = Iso.plan(p.w(), p.l(), i -> {
                int cell = offset + i;
                return switch (Builds.check(cell)) {
                    case DONE -> 0xFF2C4A33;
                    case WRONG -> Theme.RED;
                    case TURN -> 0xFFFFA726;
                    case EXTRA -> Theme.PURPLE;
                    default -> colors[p.cells()[cell]];
                };
            }, rw, ph);
        }
        d.fill(rx, py, rw, ph, Theme.SIDEBAR);
        bars(d, plan, rx, py);
    }

    /** One color per block of the palette, like on a map. */
    private static int[] colors(Blueprint p) {
        int[] out = new int[p.palette().size()];
        for (int i = 2; i < out.length; i++) {
            int c = p.palette().get(i).getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col;
            out[i] = 0xFF000000 | (c == 0 ? 0xBFD9E0 : c); // Glass has none.
        }
        return out;
    }

    private static String number(long n) {
        return String.format(Money.locale, "%,d", n);
    }

    // ---- Files ----

    private void load(String name) {
        file = name;
        preview = null;
        error = null;
        picture = List.of();
        cost = List.of();
        Builds.read(name, b -> {
            if (!name.equals(file)) return;
            preview = b;
            cost = Materials.cost(b).entrySet().stream().sorted(Map.Entry.<Item, Integer>comparingByValue().reversed()).toList();
            price = price(Builds.needs(b).stream().map(n -> Map.entry(n.item(), (long) n.total())).toList());
            paint();
        }, e -> {
            if (name.equals(file)) error = e;
        });
    }

    private int pictureHeight() {
        return h - 176;
    }

    private void paint() {
        Blueprint b = preview;
        int quarter = turn, pw = rw, ph = pictureHeight();
        // Big ones take a moment.
        Builds.work(() -> {
            int[] colors = colors(b);
            return Iso.draw(b.w(), b.h(), b.l(), i -> colors[b.cells()[i]], quarter, pw, ph);
        }, bars -> {
            if (preview == b && turn == quarter) picture = bars;
        }, e -> { });
    }

    private void files(Draw d, int mx, int my) {
        if (System.currentTimeMillis() - filesAt > 3000) {
            filesAt = System.currentTimeMillis();
            Builds.files(f -> files = f);
        }
        List<String> all = files == null ? List.of() : files.stream().filter(this::found).toList();
        list(d, top, bottom - 19, all.size(), (i, ry) -> {
            String f = all.get(i);
            int slash = f.lastIndexOf('/'), dot = f.lastIndexOf('.');
            Theme.row(d, lx, ry, lw, ROW - 2, anim.to("file" + f, hit(lx, ry, lw, ROW - 1, mx, my, () -> load(f)) || f.equals(file)));
            d.item(new ItemStack(Items.FILLED_MAP), lx + 5, ry + 4, 16);
            d.clipped(f.substring(slash + 1, dot), lx + 26, ry + 3, lw - 32, Theme.TEXT);
            d.clipped((slash < 0 ? "" : f.substring(0, slash) + " · ") + f.substring(dot), lx + 26, ry + 13, lw - 32, Theme.MUTED);
        });
        if (all.isEmpty() && files != null) {
            if (query.isBlank()) empty(d, t("No schematics yet"), t("Drag files onto this window"), t("or put them into the folder"));
            else empty(d, t("Nothing found"));
        }
        int by = y + h - 23, bw = font.width(t("Open folder")) + 12;
        button(d, lx, by - 19, lw, 16, "+ " + t("Save own build"), Capture.ready(), mx, my, () -> {
            Capture.begin();
            onClose();
        });
        place(d, search, lx, by, lw - bw - 3);
        button(d, lx + lw - bw, by, bw, 16, t("Open folder"), all.isEmpty(), mx, my, BlueprintScreen::folder);

        if (Capture.ready()) {
            keep(d, mx, my);
            return;
        }
        if (file == null) {
            d.clipped(t("Choose a schematic on the left"), rx, top + 4, rw, Theme.MUTED);
            return;
        }
        if (preview == null) {
            d.clipped(error == null ? t("Loading…") : error, rx, top + 4, rw, error == null ? Theme.MUTED : Theme.RED_LIGHT);
            return;
        }
        int cy = top, ph = pictureHeight();
        Config.Build begun = Config.builds.stream().filter(b -> b.file.equals(file)).max(Comparator.comparingLong(b -> b.usedAt)).orElse(null);
        title(d, preview.name(), rx, cy, rw);
        cy += 14;
        d.clipped(preview.w() + " x " + preview.l() + ", " + t("%s high", preview.h()) + " · " + t("%s blocks", number(preview.blocks())) + (preview.author().isBlank() ? "" : " · " + preview.author()), rx, cy, rw, Theme.MUTED);
        cy += 12;
        d.fill(rx, cy, rw, ph, Theme.SIDEBAR);
        bars(d, picture, rx, cy);
        button(d, rx + rw - 20, cy + ph - 18, 18, 16, "↻", false, mx, my, () -> {
            turn = turn + 1 & 3;
            paint();
        });
        cy += ph + 5;
        if (preview.unknown() > 0) {
            d.clipped(t("%s blocks do not exist in this version", number(preview.unknown())), rx, cy, rw, Theme.YELLOW);
            cy += 11;
        }
        // The biggest amounts and how much of them is in the inventory.
        if (price.sum > 0) {
            d.clipped(t("In the AH about %s", Money.format(price.sum)) + (price.unknown > 0 ? " · " + t("%s without a price", price.unknown) : ""), rx, cy, rw, Theme.GREEN);
            cy += 12;
        }
        List<Builds.Also> also = Builds.also(preview);
        int columns = 2, cw = rw / columns, slots = Math.max(0, (by - 4 - cy) / 14) * columns, count = also.size() + cost.size();
        boolean over = hit(rx, cy, rw, slots / columns * 14, mx, my, () -> {
            show(MATERIALS);
            ofFile = true;
        });
        for (int i = 0; i < Math.min(slots, count); i++) {
            int px = rx + i % columns * cw, py = cy + i / columns * 14;
            if (i == slots - 1) {
                d.clipped((count > slots ? t("%s more", count - i) : t("Show all")) + " ›", px + 15, py + 2, cw - 18, over ? Theme.accentLight : Theme.MUTED);
                break;
            }
            if (i < also.size()) {
                Builds.Also a = also.get(i);
                d.item(new ItemStack(a.icon()), px, py, 12);
                d.clipped((a.need() > 0 ? a.need() + " " : "") + name(a), px + 15, py + 2, cw - 18, Theme.YELLOW);
                continue;
            }
            Map.Entry<Item, Integer> e = cost.get(i - also.size());
            d.item(new ItemStack(e.getKey()), px, py, 12);
            d.clipped(amount(e.getValue(), new ItemStack(e.getKey()).getMaxStackSize()), px + 15, py + 2, cw - 18, Builds.own().getOrDefault(e.getKey(), 0) >= e.getValue() ? Theme.GREEN : Theme.TEXT);
        }
        int half = (rw - 3) / 2;
        if (begun != null) button(d, rx, by - 2, half, 18, t("Continue building"), true, mx, my, () -> {
            chosen = begun;
            if (begun == Builds.active()) show(BUILDS);
            else resume(begun);
        });
        button(d, begun == null ? rx : rx + half + 3, by - 2, begun == null ? rw : half, 18, begun == null ? t("Build this") : t("Build it again"), begun == null, mx, my, () -> {
            Builds.begin(file, preview);
            onClose();
        });
    }

    private void resume(Config.Build b) {
        if (!Builds.here(b)) {
            Toasts.info(t("This build stands in another world"));
            return;
        }
        Builds.resume(b);
        onClose();
    }

    /** Both corners are marked; now it needs a name. */
    private void keep(Draw d, int mx, int my) {
        int cy = top, half = (rw - 3) / 2;
        int[] s = Capture.size();
        title(d, t("Save own build"), rx, cy, rw);
        cy += 14;
        d.clipped(s[0] + " x " + s[2] + ", " + t("%s high", s[1]), rx, cy, rw, Theme.MUTED);
        cy += 15;
        place(d, nameBox, rx, cy, rw);
        cy += 20;
        button(d, rx, cy, rw, 20, t("Save"), true, mx, my, () -> {
            if (named.isBlank()) {
                Toasts.info(t("Give it a name first"));
                return;
            }
            Capture.save(named.strip(), saved -> {
                named = "";
                nameBox.setValue("");
                filesAt = 0;
                load(saved);
            });
        });
        cy += 23;
        button(d, rx, cy, half, 16, t("Mark again"), false, mx, my, () -> {
            Capture.begin();
            onClose();
        });
        button(d, rx + half + 3, cy, half, 16, t("Cancel"), false, mx, my, Capture::cancel);
        wrapped(d, t("Blocks, animals and signs are saved, what lies in chests is not. You can share it with friends under Together."), cy + 24, Theme.MUTED);
    }

    private static void folder() {
        try {
            Files.createDirectories(Builds.FOLDER);
            Compat.openFolder(Builds.FOLDER);
        } catch (IOException e) {
            Toasts.warn(t("The folder could not be created"));
        }
    }

    @Override
    public void onFilesDrop(List<Path> dropped) {
        show(FILES);
        Builds.add(dropped, count -> {
            Toasts.info(count == 0 ? t("No new schematic in there") : count == 1 ? t("1 schematic added") : t("%s schematics added", count));
            filesAt = 0;
        });
    }

    /** Like players count: stacks and the rest. */
    private static String amount(long n, int stack) {
        if (stack <= 1 || n < stack) return number(n);
        return number(n) + " (" + n / stack + "x" + stack + (n % stack == 0 ? "" : " + " + n % stack) + ")";
    }

    // ---- Materials ----

    /** Does the list show the active build and not just a file? */
    private boolean ofBuild() {
        return Builds.print() != null && !(ofFile && preview != null);
    }

    private static String name(Builds.Also a) {
        return a.mob() ? Builds.name(a.id()) : new ItemStack(a.icon()).getHoverName().getString();
    }

    /** @param b null for the file that is looked at */
    private void collect(Config.Build b) {
        if (System.currentTimeMillis() - linesAt < 400) return;
        linesAt = System.currentTimeMillis();
        boolean everything = b == null || whole || b.all;
        List<Builds.Need> needs = b == null ? Builds.needs(preview) : Builds.needs(everything ? -1 : b.layer);
        List<Line> all = new ArrayList<>();
        // One layer says nothing about animals and minecarts.
        if (everything) for (Builds.Also a : Builds.also(b == null ? preview : Builds.print())) {
            all.add(new Line((a.mob() ? MOB : "") + a.id(), new ItemStack(a.icon()), name(a), a.have(), a.need(), a.mob() ? 0 : Math.max(0, a.need() - a.have()), a.note()));
        }
        all.addAll(blocks(needs));
        missing = price(needs.stream().map(n -> Map.entry(n.item(), (long) n.missing())).toList());
        lines = all;
    }

    private static Price price(List<Map.Entry<Item, Long>> items) {
        double sum = 0;
        int unknown = 0;
        List<Map.Entry<String, Double>> all = new ArrayList<>();
        for (Map.Entry<Item, Long> i : items) {
            if (i.getValue() == 0) continue;
            ItemStack s = new ItemStack(i.getKey());
            double each = ItemPrices.usual(s);
            if (each <= 0) {
                unknown++;
                continue;
            }
            sum += each * i.getValue();
            all.add(Map.entry(s.getHoverName().getString(), each * i.getValue()));
        }
        all.sort(Map.Entry.<String, Double>comparingByValue().reversed());
        return new Price(sum, unknown, all.stream().limit(3).toList());
    }

    private List<Line> blocks(List<Builds.Need> needs) {
        if (!raw || Guide.origins() == null) {
            return needs.stream().map(n -> {
                ItemStack icon = new ItemStack(n.item());
                return new Line(BuiltInRegistries.ITEM.getKey(n.item()).toString(), icon, icon.getHoverName().getString(), n.carried() + n.stored() + n.mates(), n.open(), n.missing(), null);
            }).toList();
        }
        Map<String, Long> open = new LinkedHashMap<>(), have = new HashMap<>();
        for (Builds.Need n : needs) {
            String id = BuiltInRegistries.ITEM.getKey(n.item()).toString();
            if (n.open() > 0) open.put(id, (long) n.open());
            if (n.mates() > 0) have.put(id, (long) n.mates());
        }
        if (ofBuild()) Builds.stored().forEach((item, n) -> have.merge(BuiltInRegistries.ITEM.getKey(item).toString(), (long) n, Long::sum));
        Builds.own().forEach((item, n) -> have.merge(BuiltInRegistries.ITEM.getKey(item).toString(), (long) n, Long::sum));
        return Guide.origins().raw(open, have).entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).map(e -> {
            ItemStack icon = ItemPrices.icon(e.getKey());
            return new Line(e.getKey(), icon, icon.getHoverName().getString(), 0, e.getValue(), e.getValue(), null);
        }).toList();
    }

    private void materials(Draw d, int mx, int my) {
        Config.Build b = ofBuild() ? Builds.active() : null;
        search.setVisible(b != null || preview != null);
        if (b == null && preview == null) {
            empty(d, t("No build is active"), t("Choose a schematic under Files"));
            return;
        }
        collect(b);
        if (swap != null && b != null) {
            choose(d, mx, my);
            return;
        }
        int half = (lw - 3) / 2, by = y + h - 23;
        boolean layer = b != null && !whole && !b.all;
        button(d, lx, top, half, 15, layer ? t("Only layer %s", b.layer + 1) : t("Whole build"), layer, mx, my, () -> {
            whole = !whole;
            linesAt = 0;
        });
        button(d, lx + half + 3, top, half, 15, raw ? t("Raw materials") : t("Blocks"), raw, mx, my, () -> {
            raw = !raw;
            linesAt = 0;
        });
        List<Line> all = lines.stream().filter(l -> found(l.name)).toList();
        list(d, top + 19, bottom, all.size(), (i, ry) -> {
            Line l = all.get(i);
            boolean on = !path.isEmpty() && path.getFirst().getKey().equals(l.id);
            boolean hover = hit(lx, ry, lw, ROW - 1, mx, my, () -> {
                path.clear();
                path.add(Map.entry(l.id, Math.max(1, l.missing > 0 ? l.missing : l.open)));
            });
            Theme.row(d, lx, ry, lw, ROW - 2, anim.to("item" + l.id, hover || on));
            d.item(l.icon, lx + 5, ry + 4, 16);
            int color = l.open == 0 || l.have >= l.open ? Theme.GREEN : l.have > 0 ? Theme.YELLOW : Theme.TEXT;
            boolean unknown = l.note != null && l.open == 0;
            if (unknown) color = l.have > 0 ? Theme.GREEN : Theme.YELLOW;
            String right = unknown ? l.have > 0 ? number(l.have) : "?" : l.open == 0 ? "✔" : raw && l.note == null ? number(l.open) : number(l.have) + "/" + number(l.open);
            d.text(right, lx + lw - 6 - font.width(right), ry + 4, color);
            d.clipped(l.name, lx + 26, ry + 4, lw - 36 - font.width(right), Theme.TEXT);
            String who = getter(l.id), more = hover || on || l.missing > 0 ? t("More") + " ›" : "";
            d.text(more, lx + lw - 6 - font.width(more), ry + 14, hover || on ? Theme.accentLight : Theme.MUTED);
            d.clipped(who != null ? t("%s gets it", who) : l.note != null ? l.note : l.missing > 0 ? t("%s missing", amount(l.missing, l.icon.getMaxStackSize())) : l.open == 0 ? t("All placed") : t("Everything there, %s to place", number(l.open)), lx + 26, ry + 14,
                    lw - 36 - font.width(more), who != null ? Theme.PURPLE : Theme.MUTED);
        });
        if (all.isEmpty()) empty(d, query.isBlank() ? t("Nothing is missing here") : t("Nothing found"));
        int bw = font.width(t("Shopping list")) + 16;
        place(d, search, lx, by, lw - bw - 3);
        button(d, lx + lw - bw, by, bw, 16, "+ " + t("Shopping list"), false, mx, my, () -> {
            List<Line> missing = lines.stream().filter(l -> l.missing > 0).toList();
            missing.forEach(l -> want(l.id, l.name, l.missing));
            Config.save();
            Toasts.info(t("%s items are on your shopping list", missing.size()));
        });
        if (path.isEmpty()) {
            int cy = wrapped(d, b == null ? t("%s, not started yet. Click a material to see how to get it.", preview.name()) : t("Click a material to see how to get it"), top + 4, Theme.MUTED) + 8;
            if (missing.sum > 0) {
                cy = wrapped(d, t("What is missing costs about %s in the AH", Money.format(missing.sum)) + (missing.unknown > 0 ? " · " + t("%s without a price", missing.unknown) : ""), cy, Theme.GREEN) + 2;
                for (Map.Entry<String, Double> e : missing.top) {
                    String p = Money.format(e.getValue());
                    d.clipped(e.getKey(), rx + 6, cy, rw - 12 - font.width(p), Theme.MUTED);
                    d.text(p, rx + rw - font.width(p), cy, Theme.TEXT);
                    cy += 11;
                }
                cy += 8;
            }
            List<String> notes = (b == null ? preview : Builds.print()).extras().notes();
            if (notes.isEmpty()) return;
            d.clipped(t("Written on the signs:"), rx, cy, rw, Theme.TEXT);
            cy += 13;
            for (String s : notes) if (cy + 22 < y + h - 8) cy = wrapped(d, "• " + s, cy, Theme.YELLOW) + 2;
            return;
        }
        if (path.getLast().getKey().startsWith(MOB)) {
            mob(d, path.getLast().getKey());
            return;
        }
        item(d, b, path.getLast().getKey(), path.getLast().getValue(), mx, my);
    }

    /** Pick another block for one of the build: the similar ones, or any by name. */
    private void choose(Draw d, int mx, int my) {
        if (!query.equals(choiceFor)) {
            choiceFor = query;
            List<Item> all = query.isBlank() ? Materials.similar(swap) : BuiltInRegistries.ITEM.stream().filter(i -> i instanceof BlockItem && i != swap && found(new ItemStack(i).getHoverName().getString())).toList();
            choice = all.stream().limit(200).toList();
        }
        String old = new ItemStack(swap).getHoverName().getString();
        d.clipped(t("Instead of %s:", old), lx, top + 4, lw, Theme.TEXT);
        double now = ItemPrices.usual(new ItemStack(swap));
        list(d, top + 19, bottom, choice.size(), (i, ry) -> {
            Item item = choice.get(i);
            ItemStack icon = new ItemStack(item);
            boolean hover = hit(lx, ry, lw, ROW - 1, mx, my, () -> {
                long need = path.isEmpty() ? 1 : path.getLast().getValue();
                Builds.swap(swap, item);
                Toasts.info(t("%s now counts as right instead of %s", icon.getHoverName().getString(), old));
                stopChoosing();
                path.add(Map.entry(BuiltInRegistries.ITEM.getKey(item).toString(), need));
            });
            Theme.row(d, lx, ry, lw, ROW - 2, anim.to("swap" + i, hover));
            d.item(icon, lx + 5, ry + 4, 16);
            d.clipped(icon.getHoverName().getString(), lx + 26, ry + 4, lw - 32, Theme.TEXT);
            double price = ItemPrices.usual(icon);
            d.clipped(price > 0 ? t("%s each", Money.format(price)) : t("No price known"), lx + 26, ry + 14, lw - 32, price > 0 && now > 0 && price < now ? Theme.GREEN : Theme.MUTED);
        });
        if (choice.isEmpty()) empty(d, t("Nothing found"));
        place(d, search, lx, y + h - 23, lw);
        int cy = top;
        d.item(new ItemStack(swap), rx, cy, 22);
        d.clipped(old, rx + 28, cy + 2, rw - 30, Theme.TEXT);
        if (now > 0) d.clipped(t("%s each", Money.format(now)), rx + 28, cy + 13, rw - 30, Theme.MUTED);
        cy = wrapped(d, t("Pick the block you build instead. Ghosts, materials and prices change with it, for friends in this build as well."), cy + 30, Theme.TEXT) + 4;
        wrapped(d, t("What already stands there from the file stays right. Every other block is still marked as wrong."), cy, Theme.MUTED);
        button(d, rx, y + h - 23, rw, 16, t("Cancel"), false, mx, my, this::stopChoosing);
    }

    private void stopChoosing() {
        swap = null;
        search.setValue("");
        path.clear();
        linesAt = 0;
    }

    private void mob(Draw d, String key) {
        Line l = lines.stream().filter(i -> i.id.equals(key)).findFirst().orElse(null);
        if (l == null) return;
        int cy = top;
        d.item(l.icon, rx, cy, 22);
        d.clipped(l.name, rx + 28, cy + 2, rw - 30, Theme.TEXT);
        d.clipped(l.open > 0 ? t("%s of %s are there", number(l.have), number(l.open)) : t("The file does not say how many"), rx + 28, cy + 13, rw - 30, Theme.YELLOW);
        cy = wrapped(d, l.note, cy + 30, Theme.TEXT) + 6;
        for (String s : Guide.mob(key.substring(MOB.length()))) cy = wrapped(d, s, cy, Theme.MUTED) + 4;
    }

    /** Who said that they get this, or null. */
    private static String getter(String id) {
        Config.Build b = Builds.active();
        if (b != null && b.claims.contains(id)) return t("You");
        return Together.mates().stream().filter(m -> m.claims().contains(id)).map(Together.Mate::name).findFirst().orElse(null);
    }

    private static void want(String id, String name, long amount) {
        Config.Want w = Config.wants.stream().filter(i -> i.any && i.key.equals(id)).findFirst().orElse(null);
        if (w == null) {
            w = new Config.Want();
            w.key = id;
            w.name = name;
            w.any = true;
            Config.wants.add(w);
        }
        // The list counts everything in the inventory, so what is there already belongs to it.
        w.amount = amount + Builds.own().getOrDefault(ItemPrices.icon(id).getItem(), 0);
    }

    /** How to get an item; ingredients can be clicked in turn. */
    private void item(Draw d, Config.Build b, String id, long need, int mx, int my) {
        ItemStack icon = ItemPrices.icon(id);
        String name = icon.getHoverName().getString();
        int cy = top, by = y + h - 23, half = (rw - 3) / 2, end = by - 24;
        Item own = icon.getItem(), file = b == null ? null : Builds.swapped(own);
        if (b != null && own instanceof BlockItem && lines.stream().anyMatch(l -> l.id.equals(id)) && !raw) {
            end -= 19;
            button(d, rx, by - 38, file == null ? rw : half, 16, t("Use another block"), false, mx, my, () -> {
                search.setValue("");
                swap = own;
                choiceFor = null;
                scroll = 0;
            });
            if (file != null) button(d, rx + half + 3, by - 38, half, 16, t("Like in the file"), false, mx, my, () -> {
                Builds.swap(own, file);
                stopChoosing();
            });
        }
        if (path.size() > 1) button(d, rx + rw - 18, cy, 18, 16, "‹", false, mx, my, path::removeLast);
        d.item(icon, rx, cy, 22);
        d.clipped(name, rx + 28, cy + 2, rw - 50, Theme.TEXT);
        d.clipped(t("%s needed", amount(need, icon.getMaxStackSize())), rx + 28, cy + 13, rw - 50, Theme.YELLOW);
        cy += 28;
        int stored = b == null ? 0 : Builds.stored().getOrDefault(icon.getItem(), 0);
        if (stored > 0) {
            d.clipped(t("%s in the chests here", number(stored)), rx, cy, rw, Theme.TEXT);
            cy += 13;
        }
        if (file != null) {
            d.clipped(t("Instead of %s", new ItemStack(file).getHoverName().getString()), rx, cy, rw, Theme.PURPLE);
            cy += 13;
        }
        double price = ItemPrices.usual(icon);
        if (price > 0) {
            d.clipped(t("In the AH %s each, together about %s", Money.format(price), Money.format(price * need)), rx, cy, rw, Theme.GREEN);
            cy += 13;
        }
        Origins origins = Guide.origins();
        if (origins == null) {
            d.clipped(t("Loading…"), rx, cy, rw, Theme.MUTED);
        } else {
            List<String> sources = Guide.sources(id);
            for (Origins.Recipe r : origins.recipes(id).stream().limit(2).toList()) {
                if (cy + 12 + r.parts().size() * 17 > end) break;
                long times = (need + r.makes() - 1) / r.makes();
                d.clipped(switch (r.kind()) {
                    case "smelting" -> t("Smelt in a furnace:");
                    case "stonecutting" -> t("With the stonecutter:");
                    case "smithing_transform" -> t("On the smithing table:");
                    default -> r.makes() > 1 ? t("Craft %s times (makes %s each):", number(times), r.makes()) : t("Craft:");
                }, rx, cy, rw, Theme.MUTED);
                cy += 11;
                for (Origins.Part p : r.parts()) {
                    // With several choices the one that is in the inventory.
                    String part = p.items().stream().filter(i -> Builds.own().containsKey(ItemPrices.icon(i).getItem())).findFirst().orElse(p.items().getFirst());
                    ItemStack stack = ItemPrices.icon(part);
                    long count = times * p.count(), have = Builds.own().getOrDefault(stack.getItem(), 0);
                    boolean hover = hit(rx, cy, rw, 16, mx, my, () -> {
                        if (path.size() < 12) path.add(Map.entry(part, count));
                    });
                    Theme.row(d, rx, cy, rw, 15, anim.to("part" + path.size() + part, hover));
                    d.item(stack, rx + 4, cy + 1, 13);
                    String right = number(have) + "/" + number(count) + " ›";
                    d.text(right, rx + rw - 5 - font.width(right), cy + 4, have >= count ? Theme.GREEN : Theme.TEXT);
                    d.clipped(stack.getHoverName().getString() + (p.items().size() > 1 ? " " + t("or similar") : ""), rx + 21, cy + 4, rw - 32 - font.width(right), Theme.TEXT);
                    cy += 17;
                }
                cy += 3;
            }
            for (String s : sources) if (cy + 21 < end) cy = wrapped(d, s, cy, Theme.TEXT);
            if (sources.isEmpty() && origins.recipes(id).isEmpty()) {
                d.clipped(t("Neither crafted nor found, look in the AH"), rx, cy, rw, Theme.MUTED);
            }
        }
        button(d, rx, by - 19, half, 16, t("Search in the AH"), true, mx, my, () -> live(name, false));
        button(d, rx + half + 3, by - 19, half, 16, t("See orders"), false, mx, my, () -> live(name, true));
        boolean shared = b != null && b.shared != null, mine = shared && b.claims.contains(id);
        button(d, rx, by, shared ? half : rw, 16, "+ " + t("Shopping list"), false, mx, my, () -> {
            want(id, name, need);
            Config.save();
            Toasts.info(t("%s is on your shopping list", name));
        });
        if (shared) button(d, rx + half + 3, by, half, 16, mine ? t("You get it") : t("I'll get it"), mine, mx, my, () -> {
            if (!b.claims.remove(id)) b.claims.add(id);
            Together.hurry();
        });
    }

    private void live(String name, boolean orders) {
        if (minecraft.player == null) return;
        LiveScreen s = new LiveScreen();
        Live.query = name;
        Live.orders = orders;
        Compat.open(s);
        Live.ask();
    }

    // ---- Together ----

    private void friends(Draw d, int mx, int my) {
        Config.Build b = Builds.active();
        Circle c = Friends.circle();
        int by = y + h - 23;
        search.setVisible(Friends.problem() == null);
        if (Friends.problem() != null) {
            empty(d, Friends.problem());
            button(d, lx + 20, top + 60, lw - 40, 16, t("Friends"), true, mx, my, () -> Compat.open(MenuScreen.friends()));
        } else {
            List<Circle.Friend> all = c.friends().stream().filter(f -> found(f.name())).sorted(Comparator.comparing((Circle.Friend f) -> Together.mate(f.name()) == null).thenComparing(f -> !f.online())).toList();
            list(d, top, bottom, all.size(), (i, ry) -> friend(d, b, c, all.get(i), ry, mx, my));
            if (all.isEmpty()) empty(d, query.isBlank() ? t("No friends yet") : t("Nothing found"), t("Add them in the menu under Friends"));
            place(d, search, lx, by, lw);
        }

        int cy = top;
        for (Circle.Invite i : Together.invites()) {
            if (cy + 38 > by) break;
            Theme.row(d, rx, cy, rw, 36, 0.4f);
            d.fill(rx, cy, 2, 36, Theme.YELLOW);
            d.clipped(t("%s wants to build with you", i.from()), rx + 8, cy + 4, rw - 12, Theme.TEXT);
            int bw = 54;
            d.clipped(i.name(), rx + 8, cy + 20, rw - 22 - 2 * bw, Theme.MUTED);
            button(d, rx + rw - 2 * bw - 7, cy + 16, bw, 16, t("Accept"), true, mx, my, () -> Together.accept(i));
            button(d, rx + rw - bw - 4, cy + 16, bw, 16, t("Decline"), false, mx, my, () -> Together.decline(i));
            cy += 40;
        }
        if (b == null || Builds.placing()) {
            cy = wrapped(d, t("Start a build, then click a friend"), cy + 4, Theme.TEXT);
            wrapped(d, t("Both see the same ghosts, layers and materials."), cy, Theme.MUTED);
            return;
        }
        title(d, b.name, rx, cy, rw);
        cy += 16;
        if (b.shared == null) {
            wrapped(d, t("Click a friend on the left to build together. They get the schematic and see where it stands."), cy, Theme.MUTED);
            return;
        }
        for (Together.Mate m : Together.mates()) {
            if (cy + 34 > by - 20) break;
            Theme.row(d, rx, cy, rw, 32, 0);
            d.head(c.ids().get(m.name()), rx + 5, cy + 6, 20);
            d.clipped(m.name() + (m.owner() ? " ★" : ""), rx + 31, cy + 5, rw - 60, Theme.TEXT);
            String gets = m.claims().isEmpty() ? "" : " · " + t("gets %s", m.claims().stream().map(i -> ItemPrices.icon(i).getHoverName().getString()).sorted().reduce((p, q) -> p + ", " + q).orElse(""));
            d.clipped((!m.accepted() ? t("Invited") : !m.online() ? t("Not here right now") : m.layer() < 0 ? t("all layers") : t("Layer %s", m.layer() + 1)) + gets, rx + 31, cy + 17, rw - 36, m.online() ? Theme.GREEN : Theme.MUTED);
            if (!Together.guest(b)) button(d, rx + rw - 20, cy + 3, 16, 13, "x", false, mx, my, () -> kick(b, m.name()));
            cy += 35;
        }
        if (Together.mates().isEmpty()) d.clipped(t("Nobody else is in this build"), rx, cy, rw, Theme.MUTED);
        button(d, rx, by, rw, 16, Together.guest(b) ? t("Leave") : t("Stop sharing"), false, mx, my, () -> {
            if (Market.confirmed("shared" + b.id, Together.guest(b) ? t("Leave this build? Click again.") : t("End it for everyone? Click again."))) Together.leave(b);
        });
    }

    private void friend(Draw d, Config.Build b, Circle c, Circle.Friend f, int ry, int mx, int my) {
        Together.Mate m = Together.mate(f.name());
        Circle.Invite i = Together.invite(f.name());
        boolean hover = hit(lx, ry, lw, ROW - 1, mx, my, () -> click(b, f.name()));
        Theme.row(d, lx, ry, lw, ROW - 2, anim.to("friend" + f.name(), hover || m != null));
        d.fill(lx, ry, 2, ROW - 2, i != null ? Theme.YELLOW : m != null && m.online() ? Theme.GREEN : Theme.LINE);
        d.head(c.ids().get(f.name()), lx + 6, ry + 3, 18);
        if (!f.online()) d.fill(lx + 6, ry + 3, 18, 18, 0x90100B14);
        d.clipped(f.name(), lx + 30, ry + 3, lw - 36, Theme.TEXT);
        d.clipped(i != null ? t("Invites you, click to join") : m != null ? m.accepted() ? t("Builds with you") : t("Invited") : hover && b != null ? t("Click to build together") : f.online() ? "Online" : "Offline",
                lx + 30, ry + 13, lw - 36, i != null ? Theme.YELLOW : m != null || hover && b != null ? Theme.accentLight : Theme.MUTED);
    }

    /** One click on a friend: join, invite or let go. */
    static void click(Config.Build b, String name) {
        Circle.Invite i = Together.invite(name);
        if (i != null) Together.accept(i);
        else if (Together.mate(name) == null) Together.invite(b, name);
        else if (!Together.guest(b)) kick(b, name);
    }

    private static void kick(Config.Build b, String name) {
        if (Market.confirmed("kick" + name, t("Build without %s? Click again.", name))) Together.kick(b, name);
    }

    // ---- Input ----

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll = Math.clamp(scroll + (int) Math.round(-dy * ROW), 0, scrollMax);
        return true;
    }

    @Override
    public void removed() {
        Config.saveBuilds();
        Config.save();
    }
}
