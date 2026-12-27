package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.authlib.exceptions.AuthenticationException;
import de.hugoutility.HugoUtility;
import de.hugoutility.core.Modules;
import de.hugoutility.logic.Circle;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;

/**
 * Friends and who has the mod, from our own server (see server/ in the repository).
 * Mojang confirms who we are; the access token of the game only goes to Mojang.
 */
public final class Friends {
    private static final String SERVER = "https://hugoutility.oel.best";
    private static final int SYNC = 15_000, RETRY = 60_000;

    /** The server said no; the message is its error code. */
    private static final class Refused extends IOException {
        final int status;

        Refused(int status, String code) {
            super(code);
            this.status = status;
        }
    }

    private static final ExecutorService THREAD = Executors.newSingleThreadExecutor(r -> Thread.ofPlatform().daemon().name("HugoUtility-Friends").unstarted(r));
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    // Only used on THREAD
    private static String token;
    private static UUID owner;

    // Only used on the game thread
    private static Circle circle = Circle.EMPTY;
    private static String problem;
    private static boolean connected, syncing;
    private static long next;

    private Friends() {}

    public static Circle circle() {
        return circle;
    }

    public static boolean isFriend(String name) {
        return name != null && circle.friendNames().contains(name.toLowerCase(Locale.ROOT));
    }

    public static boolean hasMod(String name) {
        return name != null && circle.userNames().contains(name.toLowerCase(Locale.ROOT));
    }

    /** Why there is no list right now, or null if everything works. */
    public static String problem() {
        if (!Modules.FRIENDS.on) return t("Turned off");
        if (problem != null) return t(problem);
        if (connected) return null;
        return Minecraft.getInstance().player == null ? t("Join a server first") : t("Connecting…");
    }

    static void stop() {
        THREAD.shutdown();
    }

    public static void tick() {
        if (!Modules.FRIENDS.on) {
            circle = Circle.EMPTY;
            problem = null;
            connected = false;
            next = 0;
            return;
        }
        if (syncing || System.currentTimeMillis() < next) return;
        syncing = true;
        send("/sync", new JsonObject(), null);
    }

    /** Sends or accepts a request. */
    public static void add(String name) {
        change("add", name);
    }

    /** Ends a friendship, declines a request or takes one back. */
    public static void remove(String name) {
        change("remove", name);
    }

    private static void change(String action, String name) {
        if (!name.matches("\\w{1,16}")) {
            Toasts.info(t("That is not a player name"));
            return;
        }
        JsonObject body = new JsonObject();
        body.addProperty("action", action);
        body.addProperty("name", name);
        send("/friend", body, name);
    }

    /** @param name player the click was about, or null for the regular sync */
    private static void send(String path, JsonObject body, String name) {
        Minecraft mc = Minecraft.getInstance();
        User user = mc.getUser();
        THREAD.execute(() -> {
            Circle answer = null;
            String error = null;
            int wait = SYNC;
            try {
                if (token == null || !user.getProfileId().equals(owner)) login(user);
                try {
                    answer = Circle.parse(post(path, body));
                } catch (Refused e) {
                    if (e.status != 401) throw e;
                    login(user);
                    answer = Circle.parse(post(path, body));
                }
            } catch (AuthenticationException e) {
                error = "Your Minecraft account could not be confirmed";
                wait = 5 * RETRY;
            } catch (Refused e) {
                error = switch (e.getMessage()) {
                    case "no_mod" -> "%s does not use HugoUtility yet";
                    case "yourself" -> "That is you";
                    case "full" -> "Too many friends or requests";
                    case "slow_down" -> "Too fast, wait a moment";
                    case "not_verified" -> "Your Minecraft account could not be confirmed";
                    default -> "Friend server not reachable";
                };
                wait = RETRY;
            } catch (IOException | InterruptedException | RuntimeException e) {
                HugoUtility.LOG.debug("Friend server", e);
                error = "Friend server not reachable";
                wait = RETRY;
            }
            Circle c = answer;
            String failed = error;
            long at = System.currentTimeMillis() + wait;
            mc.execute(() -> {
                if (name == null) {
                    syncing = false;
                    next = at;
                    problem = failed;
                } else if (failed != null) {
                    Toasts.info(t(failed, name));
                }
                if (c != null) accept(c);
            });
        });
    }

    private static void accept(Circle now) {
        if (!Modules.FRIENDS.on) return;
        Circle before = circle;
        circle = now;
        connected = true;
        problem = null;
        now.newRequests(before).forEach(n -> Toasts.alarm(t("%s wants to be your friend", n)));
        now.newlyAccepted(before).forEach(n -> Toasts.alarm(t("%s is now your friend", n)));
        if (Modules.FRIENDS_ONLINE.value) now.cameOnline(before).forEach(n -> Toasts.alarm(t("★ %s is now online", n), "Chime"));
    }

    private static void login(User user) throws IOException, InterruptedException, AuthenticationException {
        token = null;
        String nonce = field(post("/start", new JsonObject()), "nonce");
        Minecraft.getInstance().services().sessionService().joinServer(user.getProfileId(), user.getAccessToken(), Circle.joinId(nonce));
        JsonObject body = new JsonObject();
        body.addProperty("name", user.getName());
        body.addProperty("nonce", nonce);
        token = field(post("/login", body), "token");
        owner = user.getProfileId();
    }

    private static String post(String path, JsonObject body) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(SERVER + path)).timeout(Duration.ofSeconds(15))
                .header("User-Agent", "HugoUtility").header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body.toString()));
        if (token != null) request.header("Authorization", "Bearer " + token);
        HttpResponse<String> r = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() == 200) return r.body();
        String code;
        try {
            code = field(r.body(), "error");
        } catch (IOException e) {
            code = "unknown"; // Error page of the proxy in front.
        }
        throw new Refused(r.statusCode(), code);
    }

    private static String field(String json, String name) throws IOException {
        try {
            return JsonParser.parseString(json).getAsJsonObject().get(name).getAsString();
        } catch (JsonParseException | IllegalStateException | UnsupportedOperationException | NullPointerException e) {
            throw new IOException("Unexpected answer from the friend server", e);
        }
    }
}
