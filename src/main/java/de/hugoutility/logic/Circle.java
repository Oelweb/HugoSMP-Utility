package de.hugoutility.logic;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What the friend server knows for us: friends, open requests and everyone who is online with the mod. */
public record Circle(List<Friend> friends, List<String> incoming, List<String> outgoing, List<String> users, Set<String> friendNames, Set<String> userNames, Map<String, UUID> ids,
        List<Message> messages, List<Invite> builds) {
    /** @param seen last time online and since when we are friends, in seconds; 0 = unknown */
    public record Friend(String name, boolean online, boolean busy, String status, long seen, long since) {}

    /** @param at seconds; wave has no text */
    public record Message(long id, String from, String text, boolean wave, long at) {}

    /** A friend wants to build something with us. */
    public record Invite(String id, String name, String from) {}

    private record Answer(List<Friend> friends, List<String> incoming, List<String> outgoing, List<String> users, Map<String, String> ids, List<Message> messages, List<Invite> builds) {}

    public static final Circle EMPTY = new Circle(List.of(), List.of(), List.of(), List.of(), Set.of(), Set.of(), Map.of(), List.of(), List.of());

    public static Circle parse(String json) throws IOException {
        try {
            Answer a = new Gson().fromJson(json, Answer.class);
            Set<String> friendNames = new HashSet<>(), userNames = new HashSet<>();
            a.friends.forEach(f -> friendNames.add(f.name.toLowerCase(Locale.ROOT)));
            a.users.forEach(u -> userNames.add(u.toLowerCase(Locale.ROOT)));
            Map<String, UUID> ids = new HashMap<>();
            if (a.ids != null) a.ids.forEach((name, id) -> ids.put(name, UUID.fromString(id.replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5"))));
            return new Circle(List.copyOf(a.friends), List.copyOf(a.incoming), List.copyOf(a.outgoing), List.copyOf(a.users), friendNames, userNames, ids,
                    a.messages == null ? List.of() : List.copyOf(a.messages), a.builds == null ? null : List.copyOf(a.builds));
        } catch (JsonParseException | NullPointerException | IllegalArgumentException e) {
            throw new IOException("Unexpected answer from the friend server", e);
        }
    }

    /** @return null if this player is not a friend */
    public Friend friend(String name) {
        return friends.stream().filter(f -> f.name.equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    /** Only the regular sync knows the invitations; after other answers the old ones stay. */
    public Circle keep(Circle before) {
        return builds != null ? this : new Circle(friends, incoming, outgoing, users, friendNames, userNames, ids, messages, before.builds);
    }

    public List<Invite> newBuilds(Circle before) {
        return builds.stream().filter(b -> !before.builds.contains(b)).toList();
    }

    public List<String> newRequests(Circle before) {
        return incoming.stream().filter(n -> !before.incoming.contains(n)).toList();
    }

    public List<String> newlyAccepted(Circle before) {
        return friends.stream().map(Friend::name).filter(before.outgoing::contains).toList();
    }

    /** Friends who were offline before; new friends do not count. */
    public List<String> cameOnline(Circle before) {
        return friends.stream().filter(f -> f.online).map(Friend::name).filter(n -> before.friend(n) != null && !before.friend(n).online).toList();
    }

    /** Hashed, so that the friend server can never pass on the login of a real Minecraft server. */
    public static String joinId(String nonce) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(("hugoutility:" + nonce).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // Every Java has SHA-1.
        }
    }
}
