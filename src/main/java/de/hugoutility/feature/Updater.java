package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import de.hugoutility.HugoUtility;
import de.hugoutility.compat.Compat;
import de.hugoutility.compat.Draw;
import de.hugoutility.core.Modules;
import de.hugoutility.gui.Theme;
import de.hugoutility.gui.UpdateScreen;
import de.hugoutility.logic.Release;
import de.hugoutility.shell.Shell;
import java.io.IOException;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;

/**
 * Looks for a new version on GitHub. It is installed when the game closes, or on request right away
 * in the running game (see {@link Shell}).
 */
public final class Updater {
    private enum State { IDLE, SEARCHING, CURRENT, AVAILABLE, LOADING, READY, INSTALLING, FAILED }

    private static final int W = 176, H = 22;
    private static volatile State state = State.IDLE;
    private static volatile Release release;
    private static volatile double progress;
    private static volatile long changedAt;
    private static boolean startSearched;
    /** Set if the running game cannot take this update. */
    private static volatile boolean needsRestart;

    private Updater() {}

    private static void set(State s) {
        changedAt = System.currentTimeMillis();
        state = s;
    }

    private static boolean busy() {
        return state == State.SEARCHING || state == State.LOADING || state == State.INSTALLING;
    }

    public static void search() {
        if (busy() || state == State.READY) return;
        needsRestart = false;
        run(State.SEARCHING, () -> {
            Release r = Release.latest(Shell.minecraft());
            if (r == null || !Shell.newer(r.version(), Shell.version())) {
                set(State.CURRENT);
                return;
            }
            release = r;
            if (Modules.UPDATES.value.equals("Automatic")) load(r);
            else finish(State.AVAILABLE);
        });
    }

    private static void load(Release r) throws IOException, InterruptedException {
        if (Shell.jar() == null) throw new IOException("Not running from a jar");
        progress = 0;
        set(State.LOADING);
        Shell.stage(r.download(Shell.staging(), p -> progress = p));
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
            case IDLE -> "Version " + Shell.version();
            case SEARCHING -> t("Searching for updates…");
            case CURRENT -> t("Version %s is up to date", Shell.version());
            case AVAILABLE -> t("Version %s is available", release.version());
            case LOADING -> t("Loading %s… %s %%", release.version(), Math.round(progress * 100));
            case READY -> t("%s ready after restart", release.version());
            case INSTALLING -> t("Installing %s…", release.version());
            case FAILED -> t("Update did not work");
        };
    }

    /** Button label, or null if there is nothing to do right now. */
    public static String action() {
        return state == State.AVAILABLE || state == State.READY ? t("Update") : busy() ? null : t("Search");
    }

    public static void act() {
        if (state == State.AVAILABLE || state == State.READY) Compat.open(new UpdateScreen());
        else search();
    }

    public static boolean ready() {
        return state == State.READY;
    }

    public static boolean working() {
        return busy();
    }

    public static boolean needsRestart() {
        return needsRestart;
    }

    public static String next() {
        return release == null ? "" : release.version();
    }

    /** Download only; the update is installed when the game closes. */
    public static void download() {
        Release r = release;
        if (state == State.AVAILABLE) run(State.LOADING, () -> load(r));
    }

    /** Early access: replaces the running version without a restart. */
    public static void installNow() {
        Release r = release;
        boolean loaded = state == State.READY;
        if (!loaded && state != State.AVAILABLE) return;
        run(loaded ? State.INSTALLING : State.LOADING, () -> {
            if (!loaded) {
                progress = 0;
                Shell.stage(r.download(Shell.staging(), p -> progress = p));
                set(State.INSTALLING);
            }
            if (!Shell.fits()) {
                needsRestart = true;
                set(State.READY);
                return;
            }
            Minecraft.getInstance().execute(() -> {
                try {
                    Shell.install(r.version());
                } catch (IOException | ReflectiveOperationException e) {
                    HugoUtility.LOG.error("Could not install the update in the running game", e);
                    needsRestart = true;
                    set(State.READY);
                }
            });
        });
    }

    /** Progress bar; while searching a piece moves back and forth. */
    public static void bar(Draw d, int x, int y, int w) {
        if (!busy() && state != State.READY) return;
        d.fill(x, y, w, 3, Theme.BLACK);
        if (state == State.SEARCHING || state == State.INSTALLING) {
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
            download();
            return false;
        });
    }

    private static boolean inside(double mx, double my) {
        return mx >= 4 && my >= 4 && mx < 4 + W && my < 4 + H;
    }
}
