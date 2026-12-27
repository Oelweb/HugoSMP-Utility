import unittest

from server import MAX_FRIENDS, ONLINE, RATE, Problem, Service, join_id


class ServerTest(unittest.TestCase):
    def setUp(self):
        self.now = 1000.0
        self.joined = {}  # What "Mojang" knows: (name, server ID) -> profile
        self.s = Service(":memory:", lambda n, i: self.joined.get((n, i)), lambda: self.now)

    def login(self, name, uuid=None):
        nonce = self.s.start()["nonce"]
        self.joined[(name, join_id(nonce))] = (uuid or "id-" + name, name)
        return self.s.login(name, nonce)["token"]

    def fails(self, code, call, *args):
        with self.assertRaises(Problem) as p:
            call(*args)
        self.assertEqual(code, p.exception.code)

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
        self.assertEqual([{"name": "Alex", "online": True}], self.s.friend(b, "add", "Alex")["friends"])
        self.assertEqual([{"name": "Ben", "online": True}], self.s.sync(a)["friends"])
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
        self.s.db.executemany("INSERT INTO friends VALUES(?,?,0)", [("id-Alex", str(i)) for i in range(MAX_FRIENDS)])
        self.fails("full", self.s.friend, a, "add", "Ben")


if __name__ == "__main__":
    unittest.main()
