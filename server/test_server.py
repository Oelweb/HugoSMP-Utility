import base64
import gzip
import os
import sqlite3
import tempfile
import unittest

from server import BOT_AWAY, BUILD_LIFE, MAX_OWN_BUILDS, PRICE_LIFE, PRICE_PAGE, PRICE_RATE, MAX_FRIENDS, MESSAGE_LIFE, MESSAGE_RATE, ONLINE, RATE, Problem, Service, join_id


class ServerTest(unittest.TestCase):
    def setUp(self):
        self.now = 1000.0
        self.joined = {}  # What "Mojang" knows: (name, server ID) -> profile
        self.s = Service(":memory:", lambda n, i: self.joined.get((n, i)), lambda: self.now, "key")

    def login(self, name, uuid=None):
        nonce = self.s.start()["nonce"]
        self.joined[(name, join_id(nonce))] = (uuid or "id-" + name, name)
        return self.s.login(name, nonce)["token"]

    def fails(self, code, call, *args):
        with self.assertRaises(Problem) as p:
            call(*args)
        self.assertEqual(code, p.exception.code)

    def names(self, state):
        return [(f["name"], f["online"]) for f in state["friends"]]

    def friends(self):
        a, b = self.login("Alex"), self.login("Ben")
        self.s.friend(a, "add", "Ben")
        self.s.friend(b, "add", "Alex")
        return a, b

    PLACE = ["hugosmp.net", "minecraft:overworld", 10, 64, -5, 1, False]
    DATA = base64.b64encode(gzip.compress(b"schematic")).decode()

    def build(self, token, action, **more):
        return self.s.build(token, {"action": action, **more})

    def refused(self, code, token, action, **more):
        self.fails(code, lambda: self.build(token, action, **more))

    def test_build_together(self):
        a, b = self.friends()
        c = self.login("Cara")
        i = self.build(a, "share", name="Farm", data=self.DATA, place=self.PLACE)["id"]
        self.refused("no_friend", a, "invite", id=i, name="Cara")
        for action in ("open", "sync", "leave", "move", "invite"):
            self.refused("gone", b, action, id=i, name="Ben", place=self.PLACE)
        self.build(a, "invite", id=i, name="ben")
        self.build(a, "invite", id=i, name="Ben")
        self.assertEqual([{"id": i, "name": "Farm", "from": "Alex"}], self.s.sync(b)["builds"])
        self.assertEqual([("Ben", False, False)], [(m["name"], m["accepted"], m["online"]) for m in self.build(a, "sync", id=i)["members"]])
        got = self.build(b, "open", id=i)
        self.assertEqual(("Farm", "Alex", self.PLACE, self.DATA), (got["name"], got["owner"], got["place"], got["data"]))
        self.assertEqual([], self.s.sync(b)["builds"])
        self.build(b, "sync", id=i, layer=3, have={"minecraft:dirt": 64}, claims=["minecraft:stone"])
        m = self.build(a, "sync", id=i)["members"][0]
        self.assertEqual((True, 3, {"minecraft:dirt": 64}, ["minecraft:stone"], False), (m["online"], m["layer"], m["have"], m["claims"], m["owner"]))
        self.now += ONLINE + 1
        m = self.build(a, "sync", id=i)["members"][0]
        self.assertEqual((False, {}, ["minecraft:stone"]), (m["online"], m["have"], m["claims"]))
        moved = [*self.PLACE[:2], 1, 2, 3, 0, True]
        self.refused("not_yours", b, "move", id=i, place=moved)
        self.refused("not_yours", b, "invite", id=i, name="Cara")
        self.build(a, "move", id=i, place=moved)
        self.assertEqual(moved, self.build(b, "sync", id=i)["place"])
        self.build(b, "leave", id=i)
        self.refused("gone", b, "sync", id=i)
        self.assertEqual([], self.build(a, "sync", id=i)["members"])
        self.refused("gone", c, "sync", id=i)

    def test_build_ends(self):
        a, b = self.friends()
        def shared():
            i = self.build(a, "share", name="Farm", data=self.DATA, place=self.PLACE)["id"]
            self.build(a, "invite", id=i, name="Ben")
            self.build(b, "open", id=i)
            return i
        i = shared()
        self.build(a, "kick", id=i, name="Ben")
        self.refused("gone", b, "sync", id=i)
        self.build(a, "leave", id=i)
        self.refused("gone", a, "sync", id=i)
        i = shared()
        self.s.friend(b, "remove", "Alex")
        self.refused("gone", b, "sync", id=i)
        self.s.friend(a, "add", "Ben")
        self.s.friend(b, "add", "Alex")
        i = shared()
        self.now += BUILD_LIFE + 1
        shared()
        self.refused("gone", a, "sync", id=i)
        i = shared()
        self.s.delete(a)
        self.refused("gone", b, "sync", id=i)
        self.assertEqual((0, 0), tuple(self.s.db.execute(f"SELECT COUNT(*) FROM {t}").fetchone()[0] for t in ("builds", "build_members")))

    def test_build_checks_everything(self):
        a = self.login("Alex")
        for change in ({"name": 5}, {"name": " "}, {"data": "x"}, {"data": None}, {"data": base64.b64encode(b"text").decode()}, {"place": None}, {"place": [1, 2, 3, 4, 5, 6, 7]},
                       {"place": self.PLACE[:6]}, {"place": [*self.PLACE[:5], 4, False]}, {"place": [*self.PLACE[:2], True, 1, 1, 0, False]}):
            self.refused("bad_request", a, "share", **{"name": "Farm", "data": self.DATA, "place": self.PLACE, **change})
        for _ in range(3):
            self.now += 60
            for _ in range(2):
                if self.s.db.execute("SELECT COUNT(*) FROM builds").fetchone()[0] < MAX_OWN_BUILDS:
                    i = self.build(a, "share", name="Farm", data=self.DATA, place=self.PLACE)["id"]
        self.refused("too_many", a, "share", name="Farm", data=self.DATA, place=self.PLACE)
        for bad in ({"layer": "1"}, {"layer": -2}, {"have": []}, {"have": {"A b": 1}}, {"have": {"minecraft:dirt": 0}}, {"have": {"minecraft:dirt": 1.5}}, {"claims": "x"}, {"claims": [5]}):
            self.refused("bad_request", a, "sync", id=i, **bad)
        self.refused("bad_request", a, "nonsense", id=i)
        self.refused("bad_request", a, "sync", id=5)
        self.fails("login", self.s.build, "wrong", {"action": "sync"})

    def test_messages_only_between_friends(self):
        a, b = self.login("Alex"), self.login("Ben")
        self.fails("no_friend", self.s.message, a, "Ben", "hi", False)
        self.s.friend(a, "add", "Ben")
        self.fails("no_friend", self.s.message, a, "Ben", "hi", False)  # Not accepted yet
        self.fails("no_friend", self.s.message, b, "Alex", "hi", False)
        self.s.friend(b, "add", "Alex")
        self.s.message(a, "ben", " h\u00a7ci\n" + "x" * 300, False)
        self.s.message(a, "Ben", "", True)
        self.fails("bad_request", self.s.message, a, "Ben", " \n", False)
        self.assertEqual([], self.s.sync(a)["messages"])
        got = self.s.sync(b)["messages"]
        self.assertEqual(["hcix", False, "Alex"], [got[0]["text"][:4], got[0]["wave"], got[0]["from"]])
        self.assertEqual((200, True), (len(got[0]["text"]), got[1]["wave"]))
        self.s.sync(a, got=[got[0]["id"]])  # Somebody else's confirmation does nothing
        self.assertEqual(2, len(self.s.sync(b)["messages"]))
        self.assertEqual([got[1]], self.s.sync(b, got=[got[0]["id"]])["messages"])
        self.s.friend(b, "remove", "Alex")
        self.assertEqual([], self.s.sync(b)["messages"])

    def test_delete(self):
        a, b = self.friends()
        self.s.message(a, "Ben", "hi", False)
        self.s.sync(a)
        self.assertEqual({}, self.s.delete(a))
        self.fails("login", self.s.sync, a)
        state = self.s.sync(b)
        self.assertEqual(([], [], ["Ben"]), (state["friends"], state["messages"], state["users"]))
        for table in ("friends", "messages"):
            self.assertEqual(0, self.s.db.execute(f"SELECT COUNT(*) FROM {table}").fetchone()[0])
        self.fails("no_mod", self.s.friend, b, "add", "Alex")
        self.assertEqual([], self.s.sync(self.login("Alex"))["friends"])  # Starts from zero

    def test_prices(self):
        a, b = self.login("Alex"), self.login("Ben")
        start = self.s.share(b)["next"]
        bow, order = [False, "minecraft:bow|power=5,unbreaking=3", 1, 52000.5, 0], [True, "minecraft:diamond", 640, 90, 0]
        self.assertEqual([], self.s.share(a, [bow, order])["prices"])  # Not the own ones
        self.now += 10
        got = self.s.share(b, since=start)
        self.assertEqual(([bow + [10], order + [10]], False), (got["prices"], got["more"]))
        self.assertEqual([], self.s.share(b, since=got["next"])["prices"])
        self.s.share(a, [bow])  # Just seen
        self.assertEqual([], self.s.share(b, since=got["next"])["prices"])
        order[2] = 600
        self.now += 60
        self.s.share(a, [bow, order])
        self.assertEqual([bow + [0], order + [0]], self.s.share(b, since=got["next"])["prices"])
        self.assertEqual(2, len(self.s.prices))
        self.s.delete(a)
        self.assertNotIn("id-Alex", str(self.s.prices))
        self.now += PRICE_LIFE
        self.assertEqual([], self.s.share(b)["prices"])
        self.fails("login", self.s.share, a)

    def test_bot(self):
        a = self.login("Alex")
        self.assertFalse(self.s.share(a)["bot"])
        self.fails("no_bot", self.s.want, a, "minecraft:elytra", False)
        for wrong in ("", "nope", "k\u00e4y"):
            self.fails("forbidden", self.s.bot, wrong)
        self.assertEqual([], self.s.bot("key")["wanted"])
        for bad in ("elytra", "minecraft:elytra x", "minecraft:elytra\n", "minecraft:elytra|mending", "minecraft:elytra|mending=1 x", None):
            self.fails("bad_request", self.s.want, a, bad, False)
        self.fails("login", self.s.want, "x", "minecraft:elytra", False)
        self.s.want(a, "minecraft:elytra", False)
        self.s.want(a, "minecraft:elytra", False)
        self.s.want(a, "minecraft:elytra", True)
        found = [False, "minecraft:elytra", 1, 790, 0]
        self.assertEqual([], self.s.bot("key", [found], True)["wanted"])
        for order in (False, True):
            self.assertTrue(self.s.share(a)["searching"])
            self.assertEqual([{"order": order, "item": "minecraft:elytra"}], self.s.bot("key")["wanted"])
        self.assertTrue(self.s.share(a)["searching"])
        self.assertFalse(self.s.share(self.login("Steve"))["searching"])
        self.assertEqual([], self.s.bot("key")["wanted"])
        self.assertFalse(self.s.share(a)["searching"])
        self.s.want(a, "minecraft:enchanted_book|wind_burst=3,mending=0", False)
        self.assertEqual([{"order": False, "item": "minecraft:enchanted_book|wind_burst=3,mending=0"}], self.s.bot("key")["wanted"])
        answer = self.s.share(a)
        self.assertEqual(([found + [0]], True), (answer["prices"], answer["bot"]))
        self.now += BOT_AWAY
        self.assertFalse(self.s.share(a)["bot"])
        self.s.bot_key = ""
        self.fails("forbidden", self.s.bot, "")

    def test_prices_are_checked(self):
        a = self.login("Alex")
        good = [False, "minecraft:bow", 1, 5, 0]
        for i, bad in ((0, 1), (1, "bow"), (1, "minecraft:bow|hello you"), (1, "minecraft:player_head|Ben"), (1, None), (2, 0), (2, 100), (2, True), (2, 1.5), (3, 0), (3, -1), (3, float("nan")),
                       (3, float("inf")), (3, 1e16), (3, "5"), (4, 10), (4, -1)):
            self.fails("bad_request", self.s.share, a, [good[:i] + [bad] + good[i + 1:]])
        for bad in ("x", [5], [[1]], [good] * 101):
            self.fails("bad_request", self.s.share, a, bad)
        self.fails("bad_request", self.s.share, a, [], "x")
        self.assertEqual({}, self.s.prices)

    def test_many_prices(self):
        a, b = self.login("Alex"), self.login("Ben")
        def page(n):
            return [[False, "minecraft:bow", 1, n * 100 + i + 1, 0] for i in range(100)]
        for n in range(PRICE_RATE // 100):
            self.s.share(a, page(n))
        self.fails("slow_down", self.s.share, a, page(0))
        first = self.s.share(b)
        self.assertEqual((PRICE_PAGE, True, 1), (len(first["prices"]), first["more"], first["prices"][0][3]))
        self.assertEqual(PRICE_PAGE + 1, self.s.share(b, since=first["next"])["prices"][0][3])
        self.now += 60
        for n in range(30, 60):
            self.s.share(a, page(n))
        self.assertEqual(4000, len(self.s.prices))

    def test_message_limits(self):
        a, b = self.friends()
        for _ in range(MESSAGE_RATE):
            self.s.message(a, "Ben", "x", False)
        self.fails("slow_down", self.s.message, a, "Ben", "x", False)
        for _ in range(2):
            self.now += 60
            for _ in range(15):
                self.s.message(a, "Ben", "x", False)
        self.now += 60
        self.fails("inbox_full", self.s.message, a, "Ben", "x", False)
        self.now += MESSAGE_LIFE + 1
        self.assertEqual([], self.s.sync(b)["messages"])

    def test_status_and_hidden(self):
        a, b = self.friends()
        self.s.sync(a, "busy", "Farming")
        f = self.s.sync(b)["friends"][0]
        self.assertEqual((True, True, "Farming", 1000, 1000), (f["online"], f["busy"], f["status"], f["seen"], f["since"]))
        self.now += 100
        self.s.sync(a, "hidden", "Farming")
        state = self.s.sync(b)
        f = state["friends"][0]
        self.assertEqual((False, False, "", 1000), (f["online"], f["busy"], f["status"], f["seen"]))
        self.assertEqual(["Ben"], state["users"])
        for bad in (("away", ""), ("online", 5), ("online", "", ["x"]), ("online", "", 3)):
            self.fails("bad_request", self.s.sync, a, *bad)

    def test_keeps_an_older_database(self):
        with tempfile.TemporaryDirectory() as d:
            path = os.path.join(d, "f.db")
            db = sqlite3.connect(path)
            db.executescript("""CREATE TABLE users(uuid TEXT PRIMARY KEY, name TEXT NOT NULL COLLATE NOCASE, token TEXT NOT NULL UNIQUE);
                CREATE TABLE friends(sender TEXT NOT NULL, target TEXT NOT NULL, accepted INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(sender, target));
                INSERT INTO users VALUES('a','Alex','x'),('b','Ben','y'); INSERT INTO friends VALUES('a','b',1);""")
            db.close()
            for _ in range(2):
                s = Service(path)
                self.assertEqual([("Ben", False)], self.names(s.state("a")))
                s.db.close()

    def test_login_needs_mojang_and_a_fresh_nonce(self):
        nonce = self.s.start()["nonce"]
        self.fails("not_verified", self.s.login, "Alex", nonce)
        self.joined[("Alex", join_id(nonce))] = ("a", "Alex")
        self.fails("not_verified", self.s.login, "Alex", nonce)  # Used up
        self.fails("not_verified", self.s.login, "Alex", "made-up")
        self.fails("bad_request", self.s.login, "Alex&x=1", nonce)
        late = self.s.start()["nonce"]
        self.joined[("Alex", join_id(late))] = ("a", "Alex")
        self.now += 61
        self.fails("not_verified", self.s.login, "Alex", late)
        self.fails("login", self.s.sync, "wrong")

    def test_request_accept_remove(self):
        a, b, c = self.login("Alex"), self.login("Ben"), self.login("Cara")
        self.assertEqual(["Ben"], self.s.friend(a, "add", "ben")["outgoing"])
        self.s.friend(a, "add", "Ben")  # Twice changes nothing, above all it does not accept itself
        self.assertEqual([], self.s.sync(a)["friends"])
        self.assertEqual(["Alex"], self.s.sync(b)["incoming"])
        self.assertEqual([], self.s.sync(c)["incoming"])
        self.assertEqual([("Alex", True)], self.names(self.s.friend(b, "add", "Alex")))
        self.assertEqual([("Ben", True)], self.names(self.s.sync(a)))
        self.s.friend(c, "remove", "Alex")
        self.assertEqual(1, len(self.s.sync(a)["friends"]))
        self.assertEqual([], self.s.friend(a, "remove", "Ben")["friends"])
        self.assertEqual([], self.s.sync(b)["friends"])
        self.fails("no_mod", self.s.friend, a, "add", "Nobody")
        self.fails("yourself", self.s.friend, a, "add", "Alex")
        self.fails("bad_request", self.s.friend, a, "drop", "Ben")

    def test_online_ends(self):
        a, b = self.login("Alex"), self.login("Ben")
        self.s.sync(a)
        self.assertEqual(["Alex", "Ben"], self.s.sync(b)["users"])
        self.assertEqual({"Alex": "id-Alex", "Ben": "id-Ben"}, self.s.sync(b)["ids"])
        self.now += ONLINE + 1
        self.assertEqual(["Ben"], self.s.sync(b)["users"])

    def test_new_login_and_reused_name(self):
        old = self.login("Alex", "1")
        new = self.login("Alex", "1")
        self.fails("login", self.s.sync, old)
        self.login("Alex", "2")
        self.assertEqual([], self.s.sync(new)["friends"])
        b = self.login("Ben")
        self.s.friend(b, "add", "Alex")
        self.assertEqual([], self.s.sync(new)["incoming"])

    def test_limits(self):
        for _ in range(RATE):
            self.s.limit("x")
        self.fails("slow_down", self.s.limit, "x")
        self.s.limit("y")
        self.now += 60
        self.s.limit("x")
        a = self.login("Alex")
        self.login("Ben")
        self.s.db.executemany("INSERT INTO friends(sender, target) VALUES(?,?)", [("id-Alex", str(i)) for i in range(MAX_FRIENDS)])
        self.fails("full", self.s.friend, a, "add", "Ben")


if __name__ == "__main__":
    unittest.main()
