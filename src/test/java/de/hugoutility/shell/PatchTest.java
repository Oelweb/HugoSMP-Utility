package de.hugoutility.shell;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PatchTest {
    @TempDir
    Path dir;

    private Path jar(String name, Map<String, byte[]> files) throws IOException {
        Path p = dir.resolve(name);
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(p))) {
            for (var e : files.entrySet()) {
                out.putNextEntry(new JarEntry(e.getKey()));
                out.write(e.getValue());
            }
        }
        return p;
    }

    private static byte[] bytes(String file) throws IOException {
        try (InputStream in = PatchTest.class.getResourceAsStream("/" + file)) {
            return in.readAllBytes();
        }
    }

    @Test
    void comparesVersions() {
        assertTrue(Patch.newer("1.10.0", "1.9.9"));
        assertTrue(Patch.newer("1.4.1", "1.4"));
        assertFalse(Patch.newer("1.4.0", "1.4"));
        assertFalse(Patch.newer("1.3.9", "1.4.0"));
    }

    @Test
    void onlyReplaceablePartsMayDiffer() throws IOException {
        Map<String, byte[]> files = new TreeMap<>(Map.of("fabric.mod.json", "{\"id\":\"x\",\"version\":\"1\"}".getBytes(), "META-INF/MANIFEST.MF", "a".getBytes(),
                "de/hugoutility/gui/A.class", new byte[] {1}, "de/hugoutility/mixin/B.class", new byte[] {1}, "assets/hugoutility/logo.png", new byte[] {1}));
        Path old = jar("old.jar", files);
        files.put("fabric.mod.json", "{\"id\":\"x\",\"version\":\"2\"}".getBytes());
        files.put("META-INF/MANIFEST.MF", "b".getBytes());
        files.put("de/hugoutility/gui/A.class", new byte[] {2});
        files.put("de/hugoutility/feature/New.class", new byte[] {2});
        files.put("assets/hugoutility/translations/de.json", new byte[] {2});
        assertTrue(Patch.fits(old, jar("new.jar", files)));
        for (String fixed : new String[] {"de/hugoutility/mixin/B.class", "de/hugoutility/shell/C.class", "assets/hugoutility/logo.png", "fabric.mod.json"}) {
            Map<String, byte[]> changed = new TreeMap<>(files);
            changed.put(fixed, "{\"id\":\"y\"}".getBytes());
            assertFalse(Patch.fits(old, jar("changed.jar", changed)), fixed);
        }
    }

    @Test
    void loadsNewClassesNextToTheOldOnes() throws Exception {
        String money = "de/hugoutility/logic/Money.class", text = "assets/hugoutility/translations/de.json";
        Path p = jar("new.jar", Map.of(money, bytes(money), text, "{}".getBytes()));
        try (Patch loader = new Patch(p, PatchTest.class.getClassLoader())) {
            Class<?> fresh = loader.loadClass("de.hugoutility.logic.Money");
            assertNotSame(de.hugoutility.logic.Money.class, fresh);
            assertSame(loader, fresh.getClassLoader());
            assertSame(Patch.class, loader.loadClass("de.hugoutility.shell.Patch"));
            assertEquals("{}", new String(fresh.getResourceAsStream("/" + text).readAllBytes()));
            assertThrows(ClassNotFoundException.class, () -> loader.loadClass("de.hugoutility.logic.PriceBook"));
        }
    }

    @Test
    void leavesTheModsFolderAloneOnlyInOneClient() throws IOException {
        Path mods = Files.createDirectories(dir.resolve("mods")), staging = Files.createDirectories(dir.resolve("staging"));
        String end = "+26.3.jar", gui = "de/hugoutility/gui/A.class", mixin = "de/hugoutility/mixin/B.class";
        Path own = jar("mods/hugoutility-1.2.0" + end, Map.of(gui, new byte[] {1}, mixin, new byte[] {1}));
        Path older = jar("mods/hugoutility-1.1.0" + end, Map.of()), other = jar("mods/hugoutility-1.1.0+26.4.jar", Map.of());
        Path stale = jar("staging/hugoutility-1.2.0" + end, Map.of()), waiting = jar("staging/hugoutility-1.9.0" + end, Map.of(gui, new byte[] {2}, mixin, new byte[] {1}));
        Path newest = jar("staging/hugoutility-1.10.0" + end, Map.of(gui, new byte[] {3}, mixin, new byte[] {1}));
        Files.createFile(dir.resolve(".oneclient-mods.json"));
        assertEquals(newest, Store.cleanUp(own, staging, "1.2.0", "26.3"));
        assertTrue(Files.exists(own) && Files.exists(other) && Files.exists(newest));
        assertFalse(Files.exists(older) || Files.exists(stale) || Files.exists(waiting));
        // Needs a restart: the jar has to be exchanged even there.
        Path big = jar("staging/hugoutility-1.11.0" + end, Map.of(mixin, new byte[] {2}));
        Store.cleanUp(own, staging, "1.2.0", "26.3");
        assertTrue(Files.exists(mods.resolve(big.getFileName())) && !Files.exists(big));
        // Every other launcher: the update moves to the mods folder.
        Files.delete(dir.resolve(".oneclient-mods.json"));
        Path next = jar("staging/hugoutility-1.12.0" + end, Map.of(gui, new byte[] {4}, mixin, new byte[] {1}));
        assertNull(Store.cleanUp(own, staging, "1.2.0", "26.3"));
        assertTrue(Files.exists(mods.resolve(next.getFileName())) && !Files.exists(next));
    }

    /** Otherwise the game would keep calling the old version after an update in the running game. */
    @Test
    void fixedPartsNeverUseReplaceableOnes() throws IOException {
        Path root = Path.of(Patch.class.getProtectionDomain().getCodeSource().getLocation().getPath().replaceFirst("^/(?=[A-Za-z]:)", "")).resolve("de/hugoutility");
        int seen = 0;
        try (var files = Files.walk(root)) {
            for (Path f : files.filter(f -> f.toString().endsWith(".class")).toList()) {
                String name = root.relativize(f).toString().replace('\\', '/');
                if (name.matches("(compat|core|feature|gui|logic)/.*")) continue;
                seen++;
                String code = new String(Files.readAllBytes(f), java.nio.charset.StandardCharsets.ISO_8859_1);
                assertFalse(code.matches("(?s).*de/hugoutility/(compat|core|feature|gui|logic)/\\w.*"), name);
            }
        }
        assertTrue(seen > 10);
    }
}
