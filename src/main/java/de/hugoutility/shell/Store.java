package de.hugoutility.shell;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** The jars of the mod: the one in the mods folder and updates waiting in our own folder. */
final class Store {
    private Store() {}

    /**
     * OneClient tracks every file in the mods folder and lists each replaced jar as a switched off mod forever.
     * There the jar stays as it is, and updates that fit are loaded from our own folder at every start.
     */
    static boolean keeps(Path own, Path update) throws IOException {
        return Files.exists(own.getParent().resolveSibling(".oneclient-mods.json")) && Patch.fits(own, update);
    }

    /**
     * Finishes what {@link Swap} could not do, e.g. after a crash, and deletes older jars for the same Minecraft version.
     *
     * @return the update to load instead of our own jar, or null
     */
    static Path cleanUp(Path own, Path staging, String version, String minecraft) throws IOException {
        Path load = null;
        if (Files.isDirectory(staging)) {
            for (Path p : jars(staging, minecraft)) {
                if (!Patch.newer(versionOf(p), version) || load != null && !Patch.newer(versionOf(p), versionOf(load))) {
                    Files.delete(p);
                } else if (keeps(own, p)) {
                    if (load != null) Files.delete(load);
                    load = p;
                } else {
                    Files.move(p, own.resolveSibling(p.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        for (Path p : jars(own.getParent(), minecraft)) {
            if (Patch.newer(version, versionOf(p)) && !Files.isSameFile(p, own)) Files.delete(p);
        }
        return load;
    }

    private static List<Path> jars(Path folder, String minecraft) throws IOException {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "hugoutility-*+" + minecraft + ".jar")) {
            List<Path> out = new ArrayList<>();
            for (Path p : files) if (versionOf(p).matches("\\d{1,5}(\\.\\d{1,5}){1,3}")) out.add(p);
            return out;
        }
    }

    static String versionOf(Path jar) {
        return jar.getFileName().toString().replaceFirst("^hugoutility-", "").split("\\+")[0];
    }
}
