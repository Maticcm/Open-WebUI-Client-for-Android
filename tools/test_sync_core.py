"""Exercise the actual Git index in a disposable repository."""
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import sync_core as sync


class SyncTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.addCleanup(os.chdir, Path.cwd())
        os.chdir(tmp.name)
        sync.git("init", "-q", "-b", "main")
        sync.git("config", "user.email", "test@example.org")
        sync.git("config", "user.name", "Sync Test")
        self.core = Path("shared/src/commonMain/Test.kt")
        self.core.parent.mkdir(parents=True)
        self.core.write_text("original")
        self.base = self.commit()
        base = patch.object(sync, "BASE", self.base)
        base.start()
        self.addCleanup(base.stop)
        self.core.unlink()
        self.resource = Path("shared/src/commonTest/resources/example.txt")
        self.resource.parent.mkdir(parents=True)
        self.resource.write_text("new")
        Path("android.txt").write_text("excluded")
        self.source = self.commit()
        sync.git("switch", "-c", "ios", self.base)
        Path("Host.swift").write_text("keep")
        self.target = self.commit()

    def commit(self):
        sync.git("add", ".")
        sync.git("commit", "-qm", "fixture")
        return sync.git("rev-parse", "HEAD")

    def test_exact_sync_and_repeat(self):
        sync.prepare(self.source, self.target)
        self.assertFalse(self.core.exists())
        self.assertEqual(self.resource.read_text(), "new")
        self.assertEqual(Path("Host.swift").read_text(), "keep")
        self.assertFalse(Path("android.txt").exists())
        synced = self.commit()
        sync.prepare(self.source, synced)
        self.assertEqual(sync.git("status", "--porcelain"), "")

    def test_divergence(self):
        self.core.write_text("iOS work")
        with self.assertRaisesRegex(SystemExit, "Shared files changed"):
            sync.prepare(self.source, self.commit())
        self.assertEqual(self.core.read_text(), "iOS work")

    def test_uncommitted_work(self):
        self.core.write_text("local")
        with self.assertRaisesRegex(SystemExit, "clean"):
            sync.prepare(self.source, self.target)
        self.assertEqual(self.core.read_text(), "local")


if __name__ == "__main__":
    unittest.main()
