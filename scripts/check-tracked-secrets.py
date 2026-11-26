"""Filename guard for tracked credentials, including reachable history.
Not a replacement for a full content scanner (e.g. Gitleaks). Never print secrets.
"""
import re
import subprocess
import sys
from pathlib import PurePosixPath

names = subprocess.check_output(
    ["git", "log", "--all", "--format=", "--name-only", "-z"]
).decode("utf-8", errors="replace").split("\0")
forbidden = re.compile(r"\.(pem|key|p12|pfx|jks|keystore|dump|sqlite3?|db|bak)$", re.I)
bad = set()
for raw in names:
    path = raw.strip()
    name = PurePosixPath(path).name.lower()
    if not name:
        continue
    if (name == ".env" or (name.startswith(".env.") and name != ".env.example")
            or forbidden.search(name) or "token-local" in name):
        bad.add(path)
if bad:
    print("Possible sensitive tracked filenames (contents suppressed):")
    for path in sorted(bad):
        print(repr(path))
    sys.exit(1)
print("No forbidden credential filenames found in reachable history.")
