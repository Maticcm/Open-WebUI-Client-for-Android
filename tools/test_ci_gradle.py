import io
import unittest
from unittest.mock import patch, call
import ci_gradle

class GradleRetryTest(unittest.TestCase):
    def run_build(self, outputs):
        calls = []
        class Process:
            def __init__(self, args, **kwargs):
                calls.append(args)
                self.returncode, log = outputs[len(calls)-1]
                self.stdout = io.BytesIO(log)
            def __enter__(self):
                return self
            def __exit__(self, *args):
                self.stdout.close()
        with patch.object(ci_gradle.subprocess, "Popen", Process), patch.object(
            ci_gradle.time, "sleep"
        ) as pause, patch.object(ci_gradle.sys, "stdout"):
            status = ci_gradle.main([":shared:jvmTest"])
        return status, calls, pause.call_args_list

    def test_only_failed_dependency_requests_retry(self):
        for status, log in [(0, b"Could not GET 'x'. Received status code 429"),
                            (1, b"Unit test failed: Received status code 429"),
                            (2, b"Could not GET 'x'. Received status code 404")]:
            with self.subTest(log=log):
                self.assertEqual(self.run_build([(status, log)]), (status, [["./gradlew", ":shared:jvmTest"]], []))

    def test_retry_once_and_propagate_result(self):
        for method, result in [(b"GET", 0), (b"HEAD", 1)]:
            limited = b"Could not " + method + b" 'x'. Received status code 429 from server: Too Many Requests"
            self.assertEqual(self.run_build([(1, limited), (result, limited)]),
                             (result, [["./gradlew", ":shared:jvmTest"],
                                       ["./gradlew", "--max-workers=2", ":shared:jvmTest"]], [call(60)]))

if __name__ == "__main__":
    unittest.main()
