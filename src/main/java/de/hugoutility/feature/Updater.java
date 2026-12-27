package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.HugoUtility;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Modules;
import de.hugoutility.gui.Theme;
import de.hugoutility.logic.Release;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;

/**
 * Looks for a new version on GitHub and puts it next to the running jar, which Windows locks.
 * Fabric picks the newer one on the next start, then {@link #cleanUp} removes the old one.
 */
public final class Updater {
    private enum State { IDLE, SEARCHING, CURRENT, AVAILABLE, LOADING, READY, FAILED }

    private static final int W = 176, H = 22;
    private static final ModContainer MOD = FabricLoader.getInstance().getModContainer("hugoutility").orElseThrow();
    /** e.g. "1.4.0" and "26.4.1" from "1.4.0+26.4.1". */
    private static final String[] VERSION = MOD.getMetadata().getVersion().getFriendlyString().split("\\+", 2);

    private static volatile State state = State.IDLE;
    private static volatile Release release;
    private static volatile double progress;
    private static volatile long changedAt;
    private static boolean startSearched;

    private Updater() {}

    public static String version() {
        return VERSION[0];
    }

    /** Our own jar, or null in the development environment. */
    private static Path jar() {
        if (MOD.getOrigin().getKind() != ModOrigin.Kind.PATH) return null;
        Path p = MOD.getOrigin().getPaths().getFirst();
        return p.toString().endsWith(".jar") ? p : null;
    }

    /** Deletes older HugoUtility jars for the same Minecraft version next to the running one. */
    public static void cleanUp() {
        Path own = jar();
        if (own == null) return;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(own.toAbsolutePath().getParent(), "hugoutility-*+" + VERSION[1] + ".jar")) {
            for (Path p : files) {
                String v = p.getFileName().toString().replaceFirst("^hugoutility-", "").split("\\+")[0];
                if (v.matches("\\d{1,5}(\\.\\d{1,5}){1,3}") && Release.newer(version(), v) && !Files.isSameFile(p, own)) Files.delete(p);
            }
        } catch (IOException e) {
            HugoUtility.LOG.warn("Could not delete the old version", e);
        }
    }

    private static void set(State s) {
        changedAt = System.currentTimeMillis();
        state = s;
    }

    private static boolean busy() {
        return state == State.SEARCHING || state == State.LOADING;
    }

    public static void search() {
        if (busy() || state == State.READY) return;
        run(State.SEARCHING, () -> {
            Release r = Release.latest(VERSION[1]);
            if (r == null || !Release.newer(r.version(), version())) {
                set(State.CURRENT);
                return;
            }
            release = r;
            if (Modules.UPDATES.value.equals("Automatic")) load(r);
            else finish(State.AVAILABLE);
        });
    }

    private static void load(Release r) throws IOException, InterruptedException {
        Path own = jar();
        if (own == null) throw new IOException("Not running from a jar");
        progress = 0;
        set(State.LOADING);
        r.download(own.toAbsolutePath().getParent(), p -> progress = p);
        finish(State.READY);
    }

    private static void finish(State s) {
        set(s);
        Minecraft.getInstance().execute(() -> {
            if (Minecraft.getInstance().player != null) Toasts.info(text());
        });
    }

    private interface Job {
        void run() throws IOException, InterruptedException;
    }

    private static void run(State first, Job job) {
        set(first);
        Thread.ofPlatform().daemon().name("HugoUtility-Updater").start(() -> {
            try {
                job.run();
            } catch (IOException | InterruptedException | RuntimeException e) {
                HugoUtility.LOG.warn("Update failed", e);
                set(State.FAILED);
            }
        });
    }

    public static String text() {
        return switch (state) {
            case IDLE -> "Version " + version();
            case SEARCHING -> t("Searching for updates…");
            case CURRENT -> t("Version %s is up to date", version());
            case AVAILABLE -> t("Version %s is available", release.version());
            case LOADING -> t("Loading %s… %s %%", release.version(), Math.round(progress * 100));
            case READY -> t("%s ready after restart", release.version());
            case FAILED -> t("Update did not work");
        };
    }

    /** Button label, or null if there is nothing to do right now. */
    public static String action() {
        return state == State.AVAILABLE ? t("Load now") : busy() || state == State.READY ? null : t("Search");
    }

    public static void act() {
        Release r = release;
        if (state == State.AVAILABLE) run(State.LOADING, () -> load(r));
        else search();
    }

    /** Progress bar; while searching a piece moves back and forth. */
    public static void bar(Draw d, int x, int y, int w) {
        if (!busy() && state != State.READY) return;
        d.fill(x, y, w, 3, Theme.BLACK);
        if (state == State.SEARCHING) {
            int part = w / 4;
            double swing = (1 - Math.cos((System.currentTimeMillis() - changedAt) / 350.0)) / 2;
            d.fill(x + (int) ((w - part) * swing), y, part, 3, Theme.accent);
        } else {
            d.fill(x, y, state == State.READY ? w : (int) (w * progress), 3, state == State.READY ? Theme.GREEN : Theme.accent);
        }
    }

    /** Small card at the top left of the title screen. */
    public static void onScreen(Screen screen) {
        if (!(screen instanceof TitleScreen)) return;
        if (!startSearched && !Modules.UPDATES.value.equals("Off")) search();
        startSearched = true;
        Compat.afterDraw(screen, (d, mx, my) -> {
            Theme.update();
            long shown = System.currentTimeMillis() - changedAt;
            if (state == State.IDLE || (state == State.CURRENT || state == State.FAILED) && shown > 5000) return;
            boolean over = state == State.AVAILABLE && inside(mx, my);
            d.fill(4, 4, W, H, Theme.BLACK);
            d.fill(5, 5, W - 2, H - 2, over ? Theme.HOVER : Theme.CARD);
            Theme.logo(d, 6, 6, 16);
            d.clipped(text() + (state == State.AVAILABLE ? t(" · load") : ""), 26, 9, W - 28, over ? Theme.accentLight : Theme.TEXT);
            bar(d, 26, 20, W - 28);
        });
        ScreenMouseEvents.allowMouseClick(screen).register((s, e) -> {
            if (state != State.AVAILABLE || e.button() != InputConstants.MOUSE_BUTTON_LEFT || !inside(e.x(), e.y())) return true;
            act();
            return false;
        });
    }

    private static boolean inside(double mx, double my) {
        return mx >= 4 && my >= 4 && mx < 4 + W && my < 4 + H;
    }
}
