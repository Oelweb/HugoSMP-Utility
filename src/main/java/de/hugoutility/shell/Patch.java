package de.hugoutility.shell;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/** Loads the replaceable packages from a newer jar; everything else keeps coming from the running mod. */
final class Patch extends URLClassLoader {
    static {
        registerAsParallelCapable();
    }

    private static final String TRANSLATIONS = "assets/hugoutility/translations/";

    Patch(Path jar, ClassLoader game) throws MalformedURLException {
        super(new URL[] {jar.toUri().toURL()}, game);
    }

    /** Mixins, textures and the shell cannot be exchanged while the game runs. */
    private static boolean replaceable(String file) {
        return file.matches("de/hugoutility/(compat|core|feature|gui|logic)/.*") || file.startsWith(TRANSLATIONS);
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (!replaceable(name.replace('.', '/'))) return super.loadClass(name, resolve);
        synchronized (getClassLoadingLock(name)) {
            Class<?> c = findLoadedClass(name);
            return c != null ? c : findClass(name);
        }
    }

    @Override
    public URL getResource(String name) {
        return replaceable(name) ? findResource(name) : super.getResource(name);
    }

    /** Compares versions like 1.10.0 and 1.9. */
    static boolean newer(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int c = Integer.compare(i < x.length ? Integer.parseInt(x[i]) : 0, i < y.length ? Integer.parseInt(y[i]) : 0);
            if (c != 0) return c > 0;
        }
        return false;
    }

    /** @return true if both jars only differ in what can be replaced */
    static boolean fits(Path running, Path update) throws IOException {
        Map<String, byte[]> a = fixed(running), b = fixed(update);
        return a.keySet().equals(b.keySet()) && a.entrySet().stream().allMatch(e -> Arrays.equals(e.getValue(), b.get(e.getKey())));
    }

    private static Map<String, byte[]> fixed(Path jar) throws IOException {
        Map<String, byte[]> out = new HashMap<>();
        try (JarFile file = new JarFile(jar.toFile())) {
            for (JarEntry e : file.stream().toList()) {
                if (e.isDirectory() || replaceable(e.getName()) || e.getName().equals("META-INF/MANIFEST.MF")) continue;
                byte[] data = file.getInputStream(e).readAllBytes();
                if (e.getName().equals("fabric.mod.json")) {
                    JsonObject json = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
                    json.remove("version");
                    data = json.toString().getBytes(StandardCharsets.UTF_8);
                }
                out.put(e.getName(), data);
            }
        }
        return out;
    }
}
