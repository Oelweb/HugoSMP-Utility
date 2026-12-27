package de.hugoutility.shell;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.TimeUnit;

/**
 * Small program that runs after the game has closed: puts the update into the mods folder and deletes the old jar,
 * which Windows keeps locked while the game runs. Must not use any other class of the mod.
 */
final class Swap {
    /** Process ID of the game, update, its place in the mods folder, old jar. */
    public static void main(String[] args) throws Exception {
        ProcessHandle game = ProcessHandle.of(Long.parseLong(args[0])).orElse(null);
        if (game != null) game.onExit().get(5, TimeUnit.MINUTES);
        Path update = Path.of(args[1]), target = Path.of(args[2]), old = Path.of(args[3]);
        for (int i = 0; ; i++) {
            try {
                if (Files.exists(update)) Files.move(update, target, StandardCopyOption.REPLACE_EXISTING);
                if (Files.exists(target) && !old.equals(target)) Files.deleteIfExists(old);
                return;
            } catch (IOException e) {
                // A virus scanner may hold the file for a moment. If it never works, the next start does it.
                if (i == 40) return;
                Thread.sleep(250);
            }
        }
    }
}
