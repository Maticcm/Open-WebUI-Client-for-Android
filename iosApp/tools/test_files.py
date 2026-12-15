import unittest
from unittest.mock import Mock
from urllib.error import HTTPError

from verify_files import verify, verify_attachment


class FileProbeTest(unittest.TestCase):
    def test_rename_checks_identity_and_contents(self):
        row = {"filename": "Revised-1234abcd.txt", "id": "same"}
        data = {"content": "Workshop notes for the mobile team. Bring a notebook. Reference 1234abcd."}
        verify(Mock(side_effect=[[row], data]), "1234abcd", "same", "renamed")
        for rows, result in (([row, row], data), ([dict(row, id="other")], data), ([row], {"content": ""})):
            with self.assertRaises(ValueError):
                verify(Mock(side_effect=[rows, result]), "1234abcd", "same", "renamed")

    def test_empty_search_alone_is_not_deletion(self):
        with self.assertRaises(ValueError):
            verify(Mock(side_effect=[[], {}]), "1234abcd", "same", "deleted")
        for status in (401, 403, 500):
            with self.assertRaises(HTTPError):
                verify(Mock(side_effect=[[], HTTPError("", status, "", {}, None)]), "1234abcd", "same", "deleted")
        verify(Mock(side_effect=[[], HTTPError("", 404, "", {}, None)]), "1234abcd", "same", "deleted")

    def test_rejects_unsafe_paths(self):
        fetch = Mock()
        with self.assertRaises(ValueError):
            verify(fetch, "1234abcd", "../other", "deleted")
        fetch.assert_not_called()

    def test_attachment_requires_both_references_and_no_carry_over(self):
        files = [{"id": "test"}]
        nodes = {}
        for i, text in enumerate(["Notes", "OK", "Again", "Sure"]):
            nodes[str(i)] = dict(id=str(i), role="assistant" if i % 2 else "user",
                                 parentId=str(i - 1) if i else None, model="fixture-model",
                                 content=text, files=files if not i else [])
        chat = dict(history=dict(currentId="3", messages=nodes), files=files)

        def check():
            fetch = Mock(side_effect=[[dict(id="ab", title="Notes")], dict(id="ab", chat=chat)])
            verify_attachment(fetch, "Notes", "test", "Again")

        check()
        for item, invalid in ((chat, []), (chat, files * 2), (nodes["0"], []), (nodes["2"], files)):
            saved = item["files"]
            item["files"] = invalid
            with self.assertRaises(ValueError):
                check()
            item["files"] = saved
