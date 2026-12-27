package de.hugoutility.logic;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.function.DoubleConsumer;

/** Neueste Version auf GitHub für eine Minecraft-Version. */
public record Release(String version, String fileName, String url, long size, String sha256) {
    private static final String REPO = "Oelweb/HugoSMP-Utility";
    private static final String DOWNLOADS = "https://github.com/" + REPO + "/releases/download/";
    private static final long MAX_SIZE = 50_000_000;
    private static final String TEMP = "hugoutility-update.tmp";

    /** @return null, wenn es für diese Minecraft-Version kein passendes Jar gibt */
    public static Release latest(String minecraft) throws IOException, InterruptedException {
        try (HttpClient http = client()) {
            HttpResponse<String> r = http.send(request("https://api.github.com/repos/" + REPO + "/releases/latest"), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() == 404) return null; // Noch nichts veröffentlicht.
            if (r.statusCode() != 200) throw new IOException("GitHub antwortet mit " + r.statusCode());
            return parse(r.body(), minecraft);
        }
    }

    static Release parse(String json, String minecraft) throws IOException {
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            String version = o.get("tag_name").getAsString().replaceFirst("^v", "");
            // Die Version landet im Dateinamen, also nichts anderes als Zahlen und Punkte erlauben.
            if (!version.matches("\\d{1,5}(\\.\\d{1,5}){1,3}")) return null;
            for (JsonElement e : o.getAsJsonArray("assets")) {
                JsonObject a = e.getAsJsonObject();
                if (!a.get("name").getAsString().endsWith("+" + minecraft + ".jar")) continue;
                String url = a.get("browser_download_url").getAsString(), digest = a.get("digest").getAsString();
                long size = a.get("size").getAsLong();
                if (!url.startsWith(DOWNLOADS) || !digest.matches("sha256:[0-9a-f]{64}") || size <= 0 || size > MAX_SIZE) return null;
                return new Release(version, "hugoutility-" + version + "+" + minecraft + ".jar", url, size, digest.substring(7));
            }
            return null;
        } catch (JsonParseException | IllegalStateException | UnsupportedOperationException | NullPointerException | NumberFormatException e) {
            throw new IOException("Unerwartete Antwort von GitHub", e);
        }
    }

    public static boolean newer(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int c = Integer.compare(i < x.length ? Integer.parseInt(x[i]) : 0, i < y.length ? Integer.parseInt(y[i]) : 0);
            if (c != 0) return c > 0;
        }
        return false;
    }

    /** Lädt erst in eine Zwischendatei; nur ein vollständiges Jar mit richtiger Prüfsumme bekommt den echten Namen. */
    public void download(Path folder, DoubleConsumer progress) throws IOException, InterruptedException {
        Path tmp = folder.resolve(TEMP);
        try (HttpClient http = client()) {
            HttpResponse<InputStream> r = http.send(request(url), HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = r.body()) {
                if (r.statusCode() != 200) throw new IOException("GitHub antwortet mit " + r.statusCode());
                MessageDigest sha = MessageDigest.getInstance("SHA-256");
                try (OutputStream out = Files.newOutputStream(tmp)) {
                    byte[] buffer = new byte[16_384];
                    long done = 0;
                    for (int n; (n = in.read(buffer)) >= 0; ) {
                        done += n;
                        if (done > size) throw new IOException("Datei ist größer als angekündigt");
                        out.write(buffer, 0, n);
                        sha.update(buffer, 0, n);
                        progress.accept((double) done / size);
                    }
                }
                if (!HexFormat.of().formatHex(sha.digest()).equals(sha256)) throw new IOException("Prüfsumme stimmt nicht");
            }
            Files.move(tmp, folder.resolve(fileName), StandardCopyOption.REPLACE_EXISTING);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // SHA-256 hat jedes Java.
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static HttpClient client() {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();
    }

    private static HttpRequest request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).header("User-Agent", "HugoUtility-Updater").build();
    }
}
