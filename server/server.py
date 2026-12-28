"""Friends, their messages, "who has the mod" and shared market prices for HugoUtility. Standard library only; HTTPS is done by the reverse proxy in front.

A player proves who they are the same way a Minecraft server checks it: the client tells Mojang that it joins
a one-time ID and we ask Mojang whether that is true. The game's access token never reaches this server.
"""
import hashlib
import hmac
import json
import math
import os
import re
import secrets
import sqlite3
import threading
import time
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ONLINE = 45  # Seconds after the last sync; clients sync every 2 to 15.
NONCE_LIFE = 60
MAX_BODY = 2048
MAX_FRIENDS = 200  # Per player, requests included.
RATE = 180  # Requests per minute and address.
MESSAGE_RATE = 20  # Messages per minute and player.
MESSAGE_LIFE = 7 * 86400  # Undelivered messages are deleted after a week.
MAX_WAITING = 50  # Undelivered messages from one player to another.
PRICE_BODY = 32768
PRICE_LIFE = 12 * 3600  # As long as the mod can use a price at most.
MAX_PRICES, MAX_OWN = 10000, 4000  # All shared prices, and those of one player.
PRICE_RATE = 3000  # Prices per minute and player.
BOT_AWAY = 30  # Seconds without a word from the bot.
WANT_RATE = 10  # Searches by the bot per minute and player.
WANT_PAUSE = 30  # The same search again is pointless before that.
MAX_WANTED = 20
WANTED = re.compile(r"minecraft:[a-z0-9_]{1,60}(\|[a-z_]{1,40}=\d{1,2}(,[a-z_]{1,40}=\d{1,2}){0,11})?")
PRICE_PAGE = 1000  # Prices in one answer.
# Item, enchantments, potion. No free text, so that nobody can send names or messages this way.
ITEM = re.compile(r"minecraft:[a-z0-9_]{1,60}(\|[a-z0-9_.:/-]{1,60}=\d{1,3}(,[a-z0-9_.:/-]{1,60}=\d{1,3}){0,40})?(\|minecraft:[a-z0-9_]{1,60})?")
NAME = re.compile(r"\w{1,16}", re.ASCII)


def mojang(name, server_id):
    """The real (uuid, name) if this player has just joined server_id, otherwise None."""
    query = urllib.parse.urlencode({"username": name, "serverId": server_id})
    with urllib.request.urlopen("https://sessionserver.mojang.com/session/minecraft/hasJoined?" + query, timeout=8) as r:
        if r.status != 200:
            return None
        profile = json.load(r)
        return profile["id"], profile["name"]


def join_id(nonce):
    # Hashed, so that nobody can pass off the login of a real Minecraft server as ours or the other way round.
    return hashlib.sha1(("hugoutility:" + nonce).encode()).hexdigest()


def clean(text, length):
    """One line without control characters and Minecraft color codes."""
    if not isinstance(text, str):
        raise Problem(400, "bad_request")
    return "".join(c for c in text if c.isprintable() and c != "\u00a7").strip()[:length]


def price(entry):
    """Checks [order?, item, amount, price, twin] and returns what identifies it and the amount of an order."""
    if not isinstance(entry, list) or len(entry) != 5:
        raise Problem(400, "bad_request")
    order, item, amount, value, twin = entry
    if type(order) is not bool or not isinstance(item, str) or not ITEM.fullmatch(item) or type(amount) is not int or type(twin) is not int \
            or type(value) not in (int, float) or not math.isfinite(value) or not 0 < value <= 1e15 or not 0 <= twin < 10 \
            or not (-1 <= amount < 2**53 if order else 1 <= amount <= 99):
        raise Problem(400, "bad_request")
    return (order, item, 0 if order else amount, value, twin), amount


def digest(token):
    return hashlib.sha256(token.encode()).hexdigest()


class Problem(Exception):
    def __init__(self, status, code):
        super().__init__(code)
        self.status, self.code = status, code


class Service:
    def __init__(self, path, verify=mojang, clock=time.time, bot_key=""):
        self.verify, self.clock, self.bot_key = verify, clock, bot_key
        self.wanted = []  # (order?, item) the bot should search next
        self.running = None  # What the bot is searching right now.
        self.searched = {}  # (order?, item) -> time
        self.asked = {}  # uuid -> (order?, item) this player asked for last
        self.bot_seen = -BOT_AWAY
        self.lock = threading.Lock()
        self.nonces = {}  # nonce -> expires
        self.online = {}  # uuid -> (last sync, "online" / "busy" / "hidden", status text)
        # What players saw in /ah and /order, oldest first: identity -> (number, time, uuid of who saw it, amount). Never saved.
        self.prices = {}
        self.number = int(clock() * 1000)  # Keeps growing after a restart, so that nobody misses anything.
        self.hits = {}  # address -> (minute, count)
        self.db = sqlite3.connect(path, check_same_thread=False, isolation_level=None)
        self.db.executescript("""
            PRAGMA journal_mode=WAL;
            PRAGMA secure_delete=ON;
            CREATE TABLE IF NOT EXISTS users(uuid TEXT PRIMARY KEY, name TEXT NOT NULL COLLATE NOCASE, token TEXT NOT NULL UNIQUE);
            CREATE INDEX IF NOT EXISTS user_names ON users(name);
            CREATE TABLE IF NOT EXISTS friends(sender TEXT NOT NULL, target TEXT NOT NULL, accepted INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(sender, target));
            CREATE INDEX IF NOT EXISTS friend_targets ON friends(target);
            CREATE TABLE IF NOT EXISTS messages(id INTEGER PRIMARY KEY AUTOINCREMENT, sender TEXT NOT NULL, target TEXT NOT NULL, text TEXT NOT NULL, wave INTEGER NOT NULL, at INTEGER NOT NULL);
            CREATE INDEX IF NOT EXISTS message_targets ON messages(target);
        """)
        for table, column in (("users", "seen"), ("friends", "since")):
            if column not in [r[1] for r in self.db.execute(f"PRAGMA table_info({table})")]:
                self.db.execute(f"ALTER TABLE {table} ADD COLUMN {column} INTEGER NOT NULL DEFAULT 0")

    def limit(self, address, rate=RATE, by=1):
        minute = int(self.clock() // 60)
        with self.lock:
            if len(self.hits) > 5000:
                self.hits = {a: h for a, h in self.hits.items() if h[0] == minute}
            last, count = self.hits.get(address, (minute, 0))
            count = count + by if last == minute else by
            self.hits[address] = (minute, count)
        if count > rate:
            raise Problem(429, "slow_down")

    def start(self):
        now = self.clock()
        with self.lock:
            self.nonces = {n: t for n, t in self.nonces.items() if t > now}
            if len(self.nonces) >= 5000:
                raise Problem(503, "busy")
            nonce = secrets.token_hex(16)
            self.nonces[nonce] = now + NONCE_LIFE
        return {"nonce": nonce}

    def login(self, name, nonce):
        if not isinstance(name, str) or not NAME.fullmatch(name) or not isinstance(nonce, str):
            raise Problem(400, "bad_request")
        with self.lock:
            if self.nonces.pop(nonce, 0) <= self.clock():
                raise Problem(403, "not_verified")
        try:
            profile = self.verify(name, join_id(nonce))
        except (OSError, ValueError, KeyError):
            raise Problem(502, "mojang_unreachable")
        if not profile:
            raise Problem(403, "not_verified")
        uuid, real = profile
        token = secrets.token_urlsafe(32)
        with self.lock:
            # Names can change hands; the newest verified owner has it.
            self.db.execute("UPDATE users SET name='' WHERE name=? AND uuid<>?", (real, uuid))
            self.db.execute("INSERT INTO users(uuid, name, token) VALUES(?,?,?) ON CONFLICT(uuid) DO UPDATE SET name=excluded.name, token=excluded.token",
                            (uuid, real, digest(token)))
        return {"token": token}

    def user(self, token):
        row = self.db.execute("SELECT uuid FROM users WHERE token=?", (digest(token),)).fetchone()
        if not row:
            raise Problem(401, "login")
        return row[0]

    def sync(self, token, mode="online", status="", got=()):
        status = clean(status, 40)
        if mode not in ("online", "busy", "hidden") or not isinstance(got, (list, tuple)) or len(got) > 50 or not all(type(i) is int and 0 < i < 2**53 for i in got):
            raise Problem(400, "bad_request")
        with self.lock:
            me, now = self.user(token), self.clock()
            self.online[me] = (now, mode, status)
            self.online = {u: o for u, o in self.online.items() if now - o[0] < ONLINE}
            if mode != "hidden":
                self.db.execute("UPDATE users SET seen=? WHERE uuid=? AND seen<?", (int(now), me, now - 60))
            self.db.executemany("DELETE FROM messages WHERE id=? AND target=?", [(i, me) for i in got])
            self.db.execute("DELETE FROM messages WHERE target=? AND at<?", (me, now - MESSAGE_LIFE))
            waiting = self.db.execute("SELECT m.id, u.name, m.text, m.wave, m.at FROM messages m JOIN users u ON u.uuid=m.sender WHERE m.target=? ORDER BY m.id LIMIT 20", (me,))
            messages = [{"id": i, "from": n, "text": t, "wave": bool(w), "at": a} for i, n, t, w, a in waiting]
            return {**self.state(me), "messages": messages}

    def share(self, token, seen=(), since=0):
        """Takes the prices this player saw and returns what others saw after the number since."""
        if not isinstance(seen, (list, tuple)) or len(seen) > 100 or type(since) is not int:
            raise Problem(400, "bad_request")
        seen = [price(e) for e in seen]
        with self.lock:
            me = self.user(token)
        if seen:
            self.limit("prices:" + me, PRICE_RATE, len(seen))
        with self.lock:
            now = self.clock()
            self.record(me, seen)
            own = [k for k, p in self.prices.items() if p[2] == me] if seen else []
            for key in own[:max(0, len(own) - MAX_OWN)]:
                del self.prices[key]
            fresh = []
            for key, p in reversed(self.prices.items()):
                if p[0] <= since:
                    break
                fresh.append((key, p))
            fresh.reverse()
            page = fresh[:PRICE_PAGE]
            return {
                "next": page[-1][1][0] if page else max(since, self.number),
                "more": len(fresh) > len(page),
                "bot": now - self.bot_seen < BOT_AWAY,
                "searching": now - self.bot_seen < BOT_AWAY and me in self.asked and self.asked[me] in [self.running, *self.wanted],
                "prices": [[order, item, p[3], value, twin, int(now - p[1])] for (order, item, _, value, twin), p in page if p[2] != me],
            }

    def record(self, who, seen):
        now = self.clock()
        for key, amount in seen:
            old = self.prices.get(key)
            if old and now - old[1] < 60 and old[3] == amount:
                continue  # Everyone knows that already.
            self.prices.pop(key, None)
            self.number += 1
            self.prices[key] = (self.number, now, who, amount)
        while self.prices:
            first = next(iter(self.prices))
            if len(self.prices) <= MAX_PRICES and now - self.prices[first][1] < PRICE_LIFE:
                break
            del self.prices[first]

    def want(self, token, item, order):
        """A player asks the bot to look something up. Only IDs of items and enchantments, because the bot types them into a command."""
        if not isinstance(item, str) or not WANTED.fullmatch(item) or type(order) is not bool:
            raise Problem(400, "bad_request")
        with self.lock:
            me = self.user(token)
        self.limit("want:" + me, WANT_RATE)
        with self.lock:
            now = self.clock()
            if now - self.bot_seen >= BOT_AWAY:
                raise Problem(503, "no_bot")
            self.searched = {w: t for w, t in self.searched.items() if now - t < WANT_PAUSE}
            self.asked = {u: w for u, w in self.asked.items() if w in self.searched or w in [self.running, *self.wanted]}
            self.asked[me] = (order, item)
            if (order, item) in self.searched:
                return {}
            if len(self.wanted) >= MAX_WANTED:
                raise Problem(503, "busy")
            self.searched[(order, item)] = now
            self.wanted.append((order, item))
        return {}

    def bot(self, key, seen=(), busy=False):
        """The bot hands in what it found and takes the next search, unless it is still busy."""
        if not self.bot_key or not hmac.compare_digest(key.encode(), self.bot_key.encode()):
            raise Problem(403, "forbidden")
        if not isinstance(seen, (list, tuple)) or len(seen) > 100:
            raise Problem(400, "bad_request")
        seen = [price(e) for e in seen]
        with self.lock:
            if self.clock() - self.bot_seen >= BOT_AWAY:
                self.wanted, self.running = [], None  # Nobody waits for these any more.
            self.bot_seen = self.clock()
            self.record("bot", seen)
            if busy:
                return {"wanted": []}
            # One at a time, so that a player sees when their own search is done.
            wanted, self.wanted = self.wanted[:1], self.wanted[1:]
            self.running = wanted[0] if wanted else None
        return {"wanted": [{"order": o, "item": i} for o, i in wanted]}

    def delete(self, token):
        """Everything about this player, also the friendships and messages others see."""
        with self.lock:
            me = self.user(token)
            self.db.execute("BEGIN")
            for table in ("friends", "messages"):
                self.db.execute(f"DELETE FROM {table} WHERE sender=? OR target=?", (me, me))
            self.db.execute("DELETE FROM users WHERE uuid=?", (me,))
            self.db.execute("COMMIT")
            self.online.pop(me, None)
            self.prices = {k: (n, at, None if who == me else who, amount) for k, (n, at, who, amount) in self.prices.items()}
        return {}

    def visible(self, uuid):
        o = self.online.get(uuid)
        return o if o and o[1] != "hidden" else None

    def message(self, token, name, text, wave):
        text = clean(text, 200)
        if not isinstance(name, str) or not NAME.fullmatch(name) or not isinstance(wave, bool) or not text and not wave:
            raise Problem(400, "bad_request")
        with self.lock:
            me = self.user(token)
            row = self.db.execute("""SELECT u.uuid FROM users u JOIN friends f ON f.accepted=1 AND ((f.sender=? AND f.target=u.uuid) OR (f.target=? AND f.sender=u.uuid))
                WHERE u.name=?""", (me, me, name)).fetchone()
        if not row:
            raise Problem(403, "no_friend")
        self.limit("message:" + me, MESSAGE_RATE)
        with self.lock:
            now = self.clock()
            self.db.execute("DELETE FROM messages WHERE at<?", (now - MESSAGE_LIFE,))
            if self.db.execute("SELECT COUNT(*) FROM messages WHERE sender=? AND target=?", (me, row[0])).fetchone()[0] >= MAX_WAITING:
                raise Problem(409, "inbox_full")
            self.db.execute("INSERT INTO messages(sender, target, text, wave, at) VALUES(?,?,?,?,?)", (me, row[0], text, wave, int(now)))
            return self.state(me)

    def state(self, me):
        rows = self.db.execute("""
            SELECT u.uuid, u.name, f.accepted, f.sender=:me, u.seen, f.since FROM friends f
            JOIN users u ON u.uuid = CASE WHEN f.sender=:me THEN f.target ELSE f.sender END
            WHERE (f.sender=:me OR f.target=:me) AND u.name<>'' ORDER BY u.name""", {"me": me}).fetchall()
        # shortcut: everyone gets the whole online list, ask per server once thousands play at the same time.
        marks = [u for u in self.online if self.visible(u)]
        names = []
        for i in range(0, len(marks), 500):
            part = marks[i:i + 500]
            names += self.db.execute(f"SELECT name, uuid FROM users WHERE name<>'' AND uuid IN ({','.join('?' * len(part))})", part).fetchall()
        return {
            "friends": [self.about(u, n, seen, since) for u, n, ok, _, seen, since in rows if ok],
            "incoming": [n for _, n, ok, mine, _, _ in rows if not ok and not mine],
            "outgoing": [n for _, n, ok, mine, _, _ in rows if not ok and mine],
            "users": sorted((n for n, _ in names), key=str.lower),
            "ids": {**dict(names), **{n: u for u, n, *_ in rows}},  # For the heads
        }

    def about(self, uuid, name, seen, since):
        o = self.visible(uuid)
        return {"name": name, "online": bool(o), "busy": bool(o) and o[1] == "busy", "status": o[2] if o else "", "seen": seen, "since": since}

    def friend(self, token, action, name):
        if action not in ("add", "remove") or not isinstance(name, str) or not NAME.fullmatch(name):
            raise Problem(400, "bad_request")
        with self.lock:
            me = self.user(token)
            row = self.db.execute("SELECT uuid FROM users WHERE name=?", (name,)).fetchone()
            if not row:
                raise Problem(404, "no_mod")
            other = row[0]
            if other == me:
                raise Problem(400, "yourself")
            if action == "remove":  # Also declines and takes back requests.
                for table in ("friends", "messages"):
                    self.db.execute(f"DELETE FROM {table} WHERE (sender=? AND target=?) OR (sender=? AND target=?)", (me, other, other, me))
            elif self.db.execute("SELECT 1 FROM friends WHERE sender=? AND target=? AND accepted=1", (other, me)).fetchone():
                pass  # Already friends
            elif not self.db.execute("UPDATE friends SET accepted=1, since=? WHERE sender=? AND target=? AND accepted=0", (int(self.clock()), other, me)).rowcount:
                for who in (me, other):
                    if self.db.execute("SELECT COUNT(*) FROM friends WHERE sender=? OR target=?", (who, who)).fetchone()[0] >= MAX_FRIENDS:
                        raise Problem(409, "full")
                self.db.execute("INSERT OR IGNORE INTO friends(sender, target) VALUES(?,?)", (me, other))
            return self.state(me)


class Handler(BaseHTTPRequestHandler):
    service = None
    timeout = 10
    server_version, sys_version = "HugoUtility", ""

    def do_GET(self):
        self.answer(200 if self.path == "/health" else 404, {"ok": self.path == "/health"})

    def do_POST(self):
        try:
            # Set by the proxy; the port is not reachable from outside.
            if self.path != "/bot":  # Has a key and reports every page.
                self.service.limit(self.headers.get("X-Real-IP") or self.client_address[0])
            self.answer(200, self.route())
        except Problem as p:
            self.answer(p.status, {"error": p.code})

    def route(self):
        try:
            length = int(self.headers.get("Content-Length") or 0)
            if not 0 <= length <= (PRICE_BODY if self.path in ("/prices", "/bot") else MAX_BODY):
                raise Problem(413, "too_large")
            body = json.loads(self.rfile.read(length) or b"{}")
        except ValueError:
            raise Problem(400, "bad_request")
        if not isinstance(body, dict):
            raise Problem(400, "bad_request")
        token = (self.headers.get("Authorization") or "").removeprefix("Bearer ")
        match self.path:
            case "/start":
                return self.service.start()
            case "/login":
                return self.service.login(body.get("name"), body.get("nonce"))
            case "/sync":
                return self.service.sync(token, body.get("mode", "online"), body.get("status", ""), body.get("got", []))
            case "/prices":
                return self.service.share(token, body.get("seen", []), body.get("since", 0))
            case "/want":
                return self.service.want(token, body.get("item"), body.get("order", False))
            case "/bot":
                return self.service.bot(token, body.get("seen", []), body.get("busy", False))
            case "/delete":
                return self.service.delete(token)
            case "/message":
                return self.service.message(token, body.get("to"), body.get("text", ""), body.get("wave", False))
            case "/friend":
                return self.service.friend(token, body.get("action"), body.get("name"))
        raise Problem(404, "not_found")

    def answer(self, status, body):
        data = json.dumps(body).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *args):
        pass  # No names or addresses in the log.


if __name__ == "__main__":
    Handler.service = Service(os.environ.get("DB", "/data/friends.db"), bot_key=os.environ.get("BOT_KEY", ""))
    ThreadingHTTPServer(("0.0.0.0", 8080), Handler).serve_forever()
