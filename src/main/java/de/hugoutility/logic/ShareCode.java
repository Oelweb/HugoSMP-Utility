package de.hugoutility.logic;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** Turns text into a short code for sharing, e.g. on Discord. */
public final class ShareCode {
    private static final String PREFIX = "HUGO1:";
    private static final int MAX = 64 * 1024;

    private ShareCode() {}

    public static String pack(String text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (DeflaterOutputStream zip = new DeflaterOutputStream(out)) {
            zip.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e); // Impossible in memory.
        }
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray());
    }

    /** @return null if the code is broken, too large or not one at all */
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
