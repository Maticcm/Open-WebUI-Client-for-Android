"""Run Gradle on hosted CI, retrying a rate-limited dependency download once."""
import subprocess
import sys
import time


def build(tasks):
    limited = False
    with subprocess.Popen(
        ["./gradlew", *tasks], stdout=subprocess.PIPE, stderr=subprocess.STDOUT
    ) as process:
        for line in process.stdout:
            sys.stdout.buffer.write(line)
            sys.stdout.buffer.flush()
            if b"Received status code 429" in line and (
                b"Could not GET " in line or b"Could not HEAD " in line
            ):
                limited = True
    return process.returncode, limited


def main(tasks):
    status, limited = build(tasks)
    if status and limited:
        print("::warning::Dependency download rate limited. Retrying once in 60 seconds.", flush=True)
        time.sleep(60)
        status, _ = build(["--max-workers=2", *tasks])
    return status


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
