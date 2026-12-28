package de.hugoutility.shell;

import de.hugoutility.HugoUtility;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;

/**
 * The part of the mod that stays loaded. Mixins and events only talk to {@link #hooks}, so a newer version can take over
 * while the game runs. This package, the mixins and {@link HugoUtility} must never use classes from the other packages
 * directly: they would keep calling the old version.
 */
public final class Shell {
    private static final String CORE = "de.hugoutility.feature.Core";
    private static final ModContainer MOD = FabricLoader.getInstance().getModContainer("hugoutility").orElseThrow();
    /** e.g. "1.4.0" and "26.4.1" from "1.4.0+26.4.1". */
    private static final String[] VERSION = MOD.getMetadata().getVersion().getFriendlyString().split("\\+", 2);
    private static final Path STAGING = FabricLoader.getInstance().getGameDir().toAbsolutePath().resolve(".hugoutility");

    public static volatile Hooks hooks;
    /** Changes when an update is installed in the running game. */
    private static volatile String version = VERSION[0];
    private static volatile Path staged;

    private Shell() {}

    public static String version() {
        return version;
    }

    public static String minecraft() {
        return VERSION[1];
    }

    /** Our own jar, or null in the development environment. */
    public static Path jar() {
        if (MOD.getOrigin().getKind() != ModOrigin.Kind.PATH) return null;
        Path p = MOD.getOrigin().getPaths().getFirst();
        return p.toString().endsWith(".jar") ? p.toAbsolutePath() : null;
    }

    public static void start() {
        if (startUpdate()) return;
        try {
            hooks = create(Shell.class.getClassLoader());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        hooks.start();
    }

    /** @return true if a newer version from our own folder is running now; without one the mods folder decides */
    private static boolean startUpdate() {
        Path own = jar();
        if (own == null) return false;
        try {
            Path update = Store.cleanUp(own, STAGING, version(), minecraft());
            if (update == null) return false;
            Hooks next = create(new Patch(update, Shell.class.getClassLoader()));
            version = Store.versionOf(update);
            next.start();
            hooks = next;
            return true;
        } catch (IOException | ReflectiveOperationException | RuntimeException | LinkageError e) {
            HugoUtility.LOG.warn("Could not finish the update, starting the version in the mods folder", e);
            version = VERSION[0];
            return false;
        }
    }

    private static Hooks create(ClassLoader loader) throws ReflectiveOperationException {
        return (Hooks) Class.forName(CORE, true, loader).getDeclaredConstructor().newInstance();
    }

    public static boolean newer(String a, String b) {
        return Patch.newer(a, b);
    }

    // ---- Update in the running game ----

    /** Outside the mods folder, so that there is never a second jar next to the running one. */
    public static Path staging() throws IOException {
        return Files.createDirectories(STAGING);
    }

    /** The jar is installed as soon as the game closes. */
    public static void stage(Path jar) {
        staged = jar;
    }

    /** @return false if the staged jar changes parts that need a restart */
    public static boolean fits() throws IOException {
        return Patch.fits(jar(), staged);
    }

    /** Hands over to the staged version; on any error the current one simply keeps running. */
    public static void install(String newVersion) throws IOException, ReflectiveOperationException {
        Patch loader = new Patch(staged, Shell.class.getClassLoader());
        Hooks old = hooks;
        try {
            Hooks next = create(loader);
            old.save();
            next.start();
            next.tick();
            hooks = next;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            loader.close();
            throw new ReflectiveOperationException(e);
        }
        version = newVersion;
        old.stop();
        hooks.installed();
    }

    // ---- Files ----

    /** The old jar is locked until the game has ended, so a small program finishes the job. */
    public static void swapOnExit() {
        Path own = jar(), update = staged;
        if (own == null || update == null) return;
        try {
            if (Store.keeps(own, update)) return; // Loaded from our folder at the next start.
            Path program = STAGING.resolve(Swap.class.getName().replace('.', '/') + ".class");
            Files.createDirectories(program.getParent());
            try (InputStream in = Shell.class.getResourceAsStream("Swap.class")) {
                Files.copy(in, program, StandardCopyOption.REPLACE_EXISTING);
            }
            String java = System.getProperty("os.name").startsWith("Windows") ? "javaw.exe" : "java";
            new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", java).toString(), "-cp", STAGING.toString(), Swap.class.getName(),
                    String.valueOf(ProcessHandle.current().pid()), update.toString(), own.resolveSibling(update.getFileName()).toString(), own.toString())
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException e) {
            HugoUtility.LOG.warn("The update is installed at the next start instead", e);
        }
    }
}
