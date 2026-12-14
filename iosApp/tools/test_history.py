import unittest
from verify_history import verify


class HistoryTest(unittest.TestCase):
    def setUp(self):
        self.nodes = {}
        parent = None
        for key, text in enumerate(("first", "answer", "second", "reply")):
            current = str(key)
            self.nodes[current] = dict(id=current, role="assistant" if key % 2 else "user",
                                       parentId=parent, content=text, model="fixture")
            parent = current
        self.chat = {"chat": {"history": {"messages": self.nodes, "currentId": parent}}}

    def check_graph(self):
        return verify(self.chat, ["first", "second"], "fixture")

    def test_exact_history(self):
        self.assertEqual(self.check_graph(), 4)

    def test_wrong_model(self):
        self.nodes["1"]["model"] = "other"
        self.assertRaises(ValueError, self.check_graph)

    def test_duplicate(self):
        self.nodes["extra"] = self.nodes["0"]
        self.assertRaises(ValueError, self.check_graph)

    def test_partial(self):
        self.nodes["3"]["done"] = False
        self.assertRaises(ValueError, self.check_graph)

    def test_cycle(self):
        self.nodes["2"]["parentId"] = "3"
        self.assertRaises(ValueError, self.check_graph)


if __name__ == "__main__":
    unittest.main()
