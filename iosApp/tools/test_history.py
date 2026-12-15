from copy import deepcopy
import unittest
from verify_history import verify, verify_fork
import review_draft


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

    def test_ns_uuid_case_is_preserved_in_message_paths(self):
        leaf = "1234ABCD-075E-4634-9493-80A3956638D4"
        self.assertEqual(leaf, review_draft.validated_id(leaf))
        self.assertRaises(ValueError, review_draft.validated_id, leaf.replace("-", ""))

    def test_fork_prunes_future_nodes_and_preserves_original(self):
        original = dict(self.chat, id="original")
        fork_history = {"currentId": "1", "messages": {k: deepcopy(self.nodes[k]) for k in ("0", "1")}}
        fork = {"id": "copy", "chat": {"history": fork_history, "originalChatId": "original",
                                       "branchPointMessageId": "1"}}
        routes = {"chats/copy": fork, "chats/original": deepcopy(original)}
        self.assertEqual(verify_fork(routes.__getitem__, original, "copy", "1"), 2)
        fork_history["messages"]["2"] = self.nodes["2"]
        with self.assertRaisesRegex(ValueError, "wrong messages"):
            verify_fork(routes.__getitem__, original, "copy", "1")
        del fork_history["messages"]["2"]
        routes["chats/original"]["chat"]["history"]["currentId"] = "1"
        with self.assertRaisesRegex(ValueError, "Original history changed"):
            verify_fork(routes.__getitem__, original, "copy", "1")

    def test_exact_history(self):
        self.assertEqual(self.check_graph(), 4)

    def test_each_turn_and_reopened_model_must_match(self):
        models = ["fixture", "notes"]
        self.chat["chat"]["models"] = ["notes"]
        self.nodes["0"]["models"] = ["fixture"]
        self.nodes["2"]["models"] = ["notes"]
        self.nodes["3"]["model"] = "notes"

        def check(expected):
            return verify(self.chat, ["first", "second"], expected)

        self.assertEqual(4, check(models))
        for wrong in (["fixture"], ["notes", "fixture"], ["notes", "notes"]):
            self.assertRaises(ValueError, check, wrong)
        for obj, key, wrong in ((self.chat["chat"], "models", ["fixture"]),
                                (self.nodes["2"], "models", ["fixture"]),
                                (self.nodes["3"], "model", "fixture")):
            saved = obj[key]
            obj[key] = wrong
            self.assertRaises(ValueError, check, models)
            obj[key] = saved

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

    def test_review_rejects_an_existing_second_turn(self):
        marker = "0123456789ab"
        self.chat.update(id="00000000-0000-4000-8000-000000000001", title="Schedule update " + marker)
        for node, content in zip(self.nodes.values(), ("Meeting check " + marker, review_draft.EDIT,
                                                       review_draft.DRAFT, review_draft.INITIAL)):
            node.update(content=content, model=review_draft.MODEL)

        def fetch(path):
            return [self.chat] if path.startswith("chats/?") else self.chat

        self.assertRaises(ValueError, review_draft.check, fetch, marker, "review")
        self.assertEqual(4, review_draft.check(fetch, marker, "sent"))
        self.nodes["1"]["content"] = review_draft.INITIAL
        self.assertRaises(ValueError, review_draft.check, fetch, marker, "sent")

    def test_edit_refuses_unrelated_or_ambiguous_titles(self):
        marker = "0123456789ab"
        for rows in ([], [{"title": "Meeting check " + marker}] * 2):
            self.assertRaises(ValueError, review_draft.check, lambda path: rows, marker, "edit")


if __name__ == "__main__":
    unittest.main()
