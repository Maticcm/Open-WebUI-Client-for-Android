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

    def test_import_must_match_each_extracted_document_and_both_attachment_lists(self):
        from verify_import import check, fixtures
        docs = fixtures("1234abcd")
        rows = [dict(filename=name, id=str(i)) for i, name in enumerate(docs)]
        files = [{"id": row["id"]} for row in rows]
        user = dict(role="user", content="Meeting", id="u", files=files)
        answer = dict(role="assistant", content="OK", id="a", parentId="u", model="fixture-model")
        chat = dict(files=files, history=dict(currentId="a", messages=dict(u=user, a=answer)))

        def run(items, texts):
            fetch = Mock(side_effect=[items, *[dict(content=text) for text in texts],
                                      [dict(title="Meeting", id="c")], dict(id="c", chat=chat)])
            check(fetch, "1234abcd", "Meeting")

        run(rows, docs.values())
        with self.assertRaises(ValueError):
            run(rows * 2, docs.values())
        with self.assertRaises(ValueError):
            run(rows, reversed(list(docs.values())))
        user["files"] = files[:1]
        with self.assertRaises(ValueError):
            run(rows, docs.values())

    def test_retry_cannot_replace_the_original_receipt(self):
        from verify_import import check_photo
        name = "Photo-123456AB.png"
        data = b"\x89PNG\r\n\x1a\nfixture"
        row = dict(id="original", filename=name)
        check_photo(Mock(side_effect=[[row], data]), name, data, expected_id="original")
        for rows in ([dict(row, id="replacement")], [row, dict(row, id="duplicate")]):
            with self.assertRaises(ValueError):
                check_photo(Mock(side_effect=[rows, data]), name, data, expected_id="original")

    def test_photo_requires_a_unique_row_and_matching_bytes(self):
        from verify_import import check_photo
        name = "Photo-123456AB.png"
        row = dict(id="photo", filename=name)
        original = b"\x89PNG\r\n\x1a\nfixture"
        check_photo(Mock(side_effect=[[row], original]), name, original)
        for rows, data in [([row, row], original), ([row], original + b"x"), ([dict(row, id="../x")], original)]:
            with self.assertRaises(ValueError):
                check_photo(Mock(side_effect=[rows, data]), name, original)

    def test_export_matches_saved_reply_and_rejects_changed_bytes(self):
        from verify_import import check_export
        file = Mock()
        file.name = "test.png"
        file.read_bytes.return_value = b"fixture"
        reply = dict(role="assistant", files=[dict(name=file.name, id="f")])
        graph = dict(messages=dict(a=reply), currentId="a")
        record = dict(id="c", chat=dict(history=graph))

        def run(data):
            fetch = Mock(side_effect=[[dict(id="c", title="Test")], record, data])
            check_export(fetch, "Test", file)
            fetch.assert_called_with("files/f/content", binary=True)

        run(b"fixture")
        with self.assertRaises(ValueError):
            run(b"truncated")
        reply["role"] = "user"
        with self.assertRaises(ValueError):
            run(b"fixture")
