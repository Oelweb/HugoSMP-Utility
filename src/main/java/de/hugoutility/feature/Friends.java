package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.authlib.exceptions.AuthenticationException;
import de.hugoutility.HugoUtility;
import de.hugoutility.compat.Compat;
import de.hugoutility.core.Config;
import de.hugoutility.core.Modules;
import de.hugoutility.gui.ConsentScreen;
import de.hugoutility.gui.FriendScreen;
import de.hugoutility.logic.Circle;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.TitleScreen;

/**
 * Friends and who has the mod, from our own server (see server/ in the repository).
 * Mojang confirms who we are; the access token of the game only goes to Mojang.
 */
public final class Friends {
    private static final String SERVER = "https://hugoutility.oel.best";
    private static final int SYNC = 15_000, FAST = 5_000, TALKING = 2_000, RETRY = 60_000, COOLDOWN = 1_000;
    private static final int KEEP = 100;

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
    private static boolean connected, syncing, asked;
    private static long next;
    /** Received messages the server may delete now. */
    private static final List<Long> GOT = new ArrayList<>();
    private static String lastSender;
    private static long saidAt;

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

    /** Turned on, but the player has not agreed yet. */
    public static boolean asks() {
        return Modules.FRIENDS.on && !Config.friendsAsked;
    }

    public static void answer(boolean on) {
        Modules.FRIENDS.on = on;
        Config.friendsAsked = true;
        Config.save();
    }

    /** Once per start, on the title screen: nobody should be interrupted while playing. */
    static void askOnce() {
        if (asks() ? asked : Sharing.asked()) return;
        if (!asks() && !Sharing.asks() || !(Compat.screen() instanceof TitleScreen title)) return;
        if (asks()) {
            asked = true;
            Compat.open(new ConsentScreen(title));
        } else {
            Sharing.ask(title);
        }
    }

    /** Removes everything about this account from the server and turns the friends off. */
    public static void deleteData() {
        Minecraft mc = Minecraft.getInstance();
        User user = mc.getUser();
        boolean before = Modules.FRIENDS.on, shared = Modules.MARKET_SHARE.value;
        Modules.FRIENDS.on = Modules.MARKET_SHARE.value = false; // Otherwise the next sync would sign in again.
        THREAD.execute(() -> {
            boolean done = false;
            try {
                // A new login, because the old one may have expired.
                login(user);
                post("/delete", new JsonObject());
                token = null;
                done = true;
            } catch (AuthenticationException | IOException | InterruptedException | RuntimeException e) {
                HugoUtility.LOG.warn("Friend data could not be deleted", e);
            }
            boolean deleted = done;
            mc.execute(() -> {
                if (!deleted) {
                    Modules.FRIENDS.on = before;
                    Modules.MARKET_SHARE.value = shared;
                    Toasts.warn(t("Not deleted: the friend server is not reachable"));
                    return;
                }
                Config.talks.clear();
                Config.pinned.clear();
                Config.saveTalks();
                Config.save();
                Toasts.info(t("Your friend data is deleted"));
            });
        });
    }

    /** Why there is no list right now, or null if everything works. */
    public static String problem() {
        if (!Modules.FRIENDS.on) return t("Turned off");
        if (asks()) return t("Not turned on yet");
        if (problem != null) return t(problem);
        if (connected) return null;
        return Minecraft.getInstance().player == null ? t("Join a server first") : t("Connecting…");
    }

    static void stop() {
        THREAD.shutdown();
    }

    public static void tick() {
        if (!Modules.FRIENDS.on || asks()) {
            circle = Circle.EMPTY;
            problem = null;
            connected = false;
            next = 0;
            return;
        }
        if (syncing || System.currentTimeMillis() < next) return;
        syncing = true;
        JsonObject body = new JsonObject();
        body.addProperty("mode", switch (Modules.FRIENDS_MODE.value) {
            case "Do not disturb" -> "busy";
            case "Invisible" -> "hidden";
            default -> "online";
        });
        String status = Modules.FRIENDS_STATUS.value;
        body.addProperty("status", status.substring(0, Math.min(40, status.length())));
        JsonArray got = new JsonArray();
        GOT.forEach(got::add);
        body.add("got", got);
        List<Long> sent = List.copyOf(GOT);
        send("/sync", body, null, () -> GOT.removeAll(sent));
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
        send("/friend", body, name, () -> {
            if (!action.equals("remove")) return;
            Config.pinned.remove(name.toLowerCase(Locale.ROOT));
            if (Config.talks.remove(name.toLowerCase(Locale.ROOT)) != null) Config.saveTalks();
        });
    }

    // ---- Messages ----

    public static Config.Talk talk(String name) {
        return Config.talks.computeIfAbsent(name.toLowerCase(Locale.ROOT), k -> new Config.Talk());
    }

    public static int unread(String name) {
        Config.Talk t = Config.talks.get(name.toLowerCase(Locale.ROOT));
        return t == null ? 0 : t.unread;
    }

    public static int unread() {
        return circle.friends().stream().mapToInt(f -> unread(f.name())).sum();
    }

    /** One message or wave per second. */
    public static boolean canSay() {
        return System.currentTimeMillis() - saidAt >= COOLDOWN;
    }

    /** @return false during the cooldown, nothing was sent then */
    public static boolean message(String name, String text) {
        return say(name, text, false);
    }

    public static void wave(String name) {
        say(name, "", true);
    }

    private static boolean say(String name, String text, boolean wave) {
        if (!canSay()) return false;
        saidAt = System.currentTimeMillis();
        JsonObject body = new JsonObject();
        body.addProperty("to", name);
        body.addProperty("text", text);
        body.addProperty("wave", wave);
        send("/message", body, name, () -> {
            remember(name, new Config.Line(0, true, text, wave, System.currentTimeMillis() / 1000));
            Config.saveTalks();
        });
        return true;
    }

    private static void remember(String name, Config.Line line) {
        List<Config.Line> lines = talk(name).lines;
        lines.add(line);
        if (lines.size() > KEEP) lines.removeFirst();
    }

    /** Opens the conversation with whoever wrote last. */
    public static void reply() {
        if (lastSender == null || !isFriend(lastSender)) Toasts.info(t("Nobody has written to you yet"));
        else Compat.openNextTick(new FriendScreen(lastSender));
    }

    /** Fetch new messages right away, e.g. when a conversation is opened. */
    public static void hurry() {
        next = Math.min(next, System.currentTimeMillis() + 300);
    }

    private static void receive(List<Circle.Message> messages) {
        boolean quiet = Modules.FRIENDS_MODE.value.equals("Do not disturb"), any = false;
        for (Circle.Message m : messages) {
            if (!GOT.contains(m.id())) GOT.add(m.id());
            // The server repeats a message until we have confirmed it.
            if (talk(m.from()).lines.stream().anyMatch(l -> l.id() == m.id())) continue;
            any = true;
            lastSender = m.from();
            remember(m.from(), new Config.Line(m.id(), false, m.text(), m.wave(), m.at()));
            if (Compat.screen() instanceof FriendScreen s && s.with(m.from())) continue;
            talk(m.from()).unread++;
            if (!quiet) Toasts.alarm(m.wave() ? t("%s waves at you!", m.from()) : "✉ " + m.from() + ": " + m.text(), m.wave() ? "Bell" : "Chime");
        }
        if (any) Config.saveTalks();
    }

    private static int pause() {
        return Compat.screen() instanceof FriendScreen ? TALKING : circle.friends().stream().anyMatch(Circle.Friend::online) ? FAST : SYNC;
    }

    /**
     * @param name player the click was about, or null for the regular sync
     * @param done only runs if the server accepted it
     */
    private static void send(String path, JsonObject body, String name, Runnable done) {
        if (!Modules.FRIENDS.on || asks()) {
            Toasts.info(problem());
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        User user = mc.getUser();
        THREAD.execute(() -> {
            Circle answer = null;
            String error = null;
            int wait = 0;
            try {
                answer = Circle.parse(request(user, path, body));
            } catch (AuthenticationException e) {
                error = "Your Minecraft account could not be confirmed";
                wait = 5 * RETRY;
            } catch (Refused e) {
                error = switch (e.getMessage()) {
                    case "no_mod" -> "%s does not use HugoUtility yet";
                    case "yourself" -> "That is you";
                    case "full" -> "Too many friends or requests";
                    case "no_friend" -> "You are not friends with %s";
                    case "inbox_full" -> "%s has too many unread messages";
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
            int retry = wait;
            mc.execute(() -> {
                if (name == null) {
                    syncing = false;
                    next = System.currentTimeMillis() + (retry > 0 ? retry : pause());
                    problem = failed;
                } else if (failed != null) {
                    Toasts.info(t(failed, name));
                }
                if (c == null || !Modules.FRIENDS.on) return;
                done.run();
                accept(c);
            });
        });
    }

    /** Signs in first if needed. Only on THREAD. */
    private static String request(User user, String path, JsonObject body) throws IOException, InterruptedException, AuthenticationException {
        if (token == null || !user.getProfileId().equals(owner)) login(user);
        try {
            return post(path, body);
        } catch (Refused e) {
            if (e.status != 401) throw e;
            login(user);
            return post(path, body);
        }
    }

    /** For shared prices and builds, which use the same server and login. Both answers arrive on the game thread. */
    static <T> void call(String path, JsonObject body, Function<String, T> parse, Consumer<T> done, Runnable failed) {
        call(path, body, parse, done, code -> failed.run());
    }

    /** @param failed gets the error code of the server, or "offline" */
    static <T> void call(String path, JsonObject body, Function<String, T> parse, Consumer<T> done, Consumer<String> failed) {
        Minecraft mc = Minecraft.getInstance();
        User user = mc.getUser();
        THREAD.execute(() -> {
            try {
                T answer = parse.apply(request(user, path, body));
                mc.execute(() -> done.accept(answer));
            } catch (AuthenticationException | IOException | InterruptedException | RuntimeException e) {
                HugoUtility.LOG.debug("Friend server {}", path, e);
                String code = e instanceof Refused ? e.getMessage() : "offline";
                mc.execute(() -> failed.accept(code));
            }
        });
    }

    private static void accept(Circle answer) {
        Circle before = circle, now = answer.keep(before);
        circle = now;
        connected = true;
        problem = null;
        receive(now.messages());
        if (Modules.FRIENDS_MODE.value.equals("Do not disturb")) return;
        now.newBuilds(before).forEach(Together::invited);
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
