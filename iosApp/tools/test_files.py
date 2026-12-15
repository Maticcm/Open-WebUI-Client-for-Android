import unittest
from unittest.mock import Mock
from urllib.error import HTTPError

from verify_files import verify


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
