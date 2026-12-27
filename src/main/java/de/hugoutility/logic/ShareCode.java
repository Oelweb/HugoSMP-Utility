package de.hugoutility.logic;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** Macht aus Text einen kurzen Code zum Verschicken, z. B. über Discord. */
public final class ShareCode {
    private static final String PREFIX = "HUGO1:";
    private static final int MAX = 64 * 1024;

    private ShareCode() {}

    public static String pack(String text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (DeflaterOutputStream zip = new DeflaterOutputStream(out)) {
            zip.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e); // Im Speicher unmöglich.
        }
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray());
    }

    /** @return null, wenn der Code kaputt, zu groß oder gar keiner ist */
    public static String unpack(String code) {
        String s = code.strip();
        if (!s.startsWith(PREFIX) || s.length() > MAX) return null;
        try (InflaterInputStream zip = new InflaterInputStream(new ByteArrayInputStream(Base64.getUrlDecoder().decode(s.substring(PREFIX.length()))))) {
            byte[] data = zip.readNBytes(MAX + 1);
            return data.length > MAX ? null : new String(data, StandardCharsets.UTF_8);
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }
}
