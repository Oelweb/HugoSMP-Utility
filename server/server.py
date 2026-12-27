"""Friends and "who has the mod" for HugoUtility. Standard library only; HTTPS is done by the reverse proxy in front.

A player proves who they are the same way a Minecraft server checks it: the client tells Mojang that it joins
a one-time ID and we ask Mojang whether that is true. The game's access token never reaches this server.
"""
import hashlib
import json
import os
import re
import secrets
import sqlite3
import threading
import time
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ONLINE = 45  # Seconds after the last sync; clients sync every 15.
NONCE_LIFE = 60
MAX_BODY = 1024
MAX_FRIENDS = 200  # Per player, requests included.
RATE = 60  # Requests per minute and address.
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


def digest(token):
    return hashlib.sha256(token.encode()).hexdigest()


class Problem(Exception):
    def __init__(self, status, code):
        super().__init__(code)
        self.status, self.code = status, code


class Service:
    def __init__(self, path, verify=mojang, clock=time.time):
        self.verify, self.clock = verify, clock
        self.lock = threading.Lock()
        self.nonces = {}  # nonce -> expires
        self.online = {}  # uuid -> last sync
        self.hits = {}  # address -> (minute, count)
        self.db = sqlite3.connect(path, check_same_thread=False, isolation_level=None)
        self.db.executescript("""
            PRAGMA journal_mode=WAL;
            CREATE TABLE IF NOT EXISTS users(uuid TEXT PRIMARY KEY, name TEXT NOT NULL COLLATE NOCASE, token TEXT NOT NULL UNIQUE);
            CREATE INDEX IF NOT EXISTS user_names ON users(name);
            CREATE TABLE IF NOT EXISTS friends(sender TEXT NOT NULL, target TEXT NOT NULL, accepted INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(sender, target));
            CREATE INDEX IF NOT EXISTS friend_targets ON friends(target);
        """)

    def limit(self, address):
        minute = int(self.clock() // 60)
        with self.lock:
            if len(self.hits) > 5000:
                self.hits = {a: h for a, h in self.hits.items() if h[0] == minute}
            last, count = self.hits.get(address, (minute, 0))
            count = count + 1 if last == minute else 1
            self.hits[address] = (minute, count)
        if count > RATE:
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
            self.db.execute("INSERT INTO users VALUES(?,?,?) ON CONFLICT(uuid) DO UPDATE SET name=excluded.name, token=excluded.token",
                            (uuid, real, digest(token)))
        return {"token": token}

    def user(self, token):
        row = self.db.execute("SELECT uuid FROM users WHERE token=?", (digest(token),)).fetchone()
        if not row:
            raise Problem(401, "login")
        return row[0]

    def sync(self, token):
        with self.lock:
            me, now = self.user(token), self.clock()
            self.online[me] = now
            self.online = {u: t for u, t in self.online.items() if now - t < ONLINE}
            return self.state(me)

    def state(self, me):
        rows = self.db.execute("""
            SELECT u.uuid, u.name, f.accepted, f.sender=:me FROM friends f
            JOIN users u ON u.uuid = CASE WHEN f.sender=:me THEN f.target ELSE f.sender END
            WHERE (f.sender=:me OR f.target=:me) AND u.name<>'' ORDER BY u.name""", {"me": me}).fetchall()
        # shortcut: everyone gets the whole online list, ask per server once thousands play at the same time.
        marks = list(self.online)
        names = []
        for i in range(0, len(marks), 500):
            part = marks[i:i + 500]
            names += self.db.execute(f"SELECT name, uuid FROM users WHERE name<>'' AND uuid IN ({','.join('?' * len(part))})", part).fetchall()
        return {
            "friends": [{"name": n, "online": u in self.online} for u, n, ok, _ in rows if ok],
            "incoming": [n for _, n, ok, mine in rows if not ok and not mine],
            "outgoing": [n for _, n, ok, mine in rows if not ok and mine],
            "users": sorted((n for n, _ in names), key=str.lower),
            "ids": {**dict(names), **{n: u for u, n, _, _ in rows}},  # For the heads
        }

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
                self.db.execute("DELETE FROM friends WHERE (sender=? AND target=?) OR (sender=? AND target=?)", (me, other, other, me))
            elif not self.db.execute("UPDATE friends SET accepted=1 WHERE sender=? AND target=?", (other, me)).rowcount:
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
            self.service.limit(self.headers.get("X-Real-IP") or self.client_address[0])
            self.answer(200, self.route())
        except Problem as p:
            self.answer(p.status, {"error": p.code})

    def route(self):
        try:
            length = int(self.headers.get("Content-Length") or 0)
            if not 0 <= length <= MAX_BODY:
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
                return self.service.sync(token)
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
    Handler.service = Service(os.environ.get("DB", "/data/friends.db"))
    ThreadingHTTPServer(("0.0.0.0", 8080), Handler).serve_forever()
