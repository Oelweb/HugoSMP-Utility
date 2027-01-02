package de.hugoutility.logic;

import java.util.List;
import java.util.Locale;

/** The servers this mod is made for. */
public final class Servers {
    private static final List<String> OURS = List.of("hugosmp.net", "hugopvp.net");

    private Servers() {}

    /** @param address as in the server list, also with a port or a subdomain */
    public static boolean ours(String address) {
        String host = address.strip().toLowerCase(Locale.ROOT);
        int port = host.indexOf(':');
        if (port >= 0) host = host.substring(0, port);
        String name = host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
        return OURS.stream().anyMatch(o -> name.equals(o) || name.endsWith("." + o));
    }
}
