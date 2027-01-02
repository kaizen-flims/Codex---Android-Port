"""OAuth security tests with generated test identities and a loopback-only browser fixture."""
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile

with tempfile.TemporaryDirectory() as tmp:
    root = Path(tmp)
    jar = Path(os.environ.get("JSON_TEST_JAR", root / "org-json.jar"))
    if not jar.exists():
        subprocess.run([
            "curl", "-fsSL", "--retry", "3",
            "https://repo.maven.apache.org/maven2/org/json/json/20250517/json-20250517.jar",
            "-o", str(jar),
        ], check=True)
    assert hashlib.sha256(jar.read_bytes()).hexdigest() == "3ea61b2a06e31edf1c91134fe9106b0ebb16628be169f3db75bc7a2b06b45796"
    subprocess.run(["javac", "-cp", str(jar), "-d", tmp, "tests/Auth.java",
        "app/src/io/kaizen/codex/OAuth.java"], check=True)
    subprocess.run(["java", "-cp", f"{tmp}{os.pathsep}{jar}", "io.kaizen.codex.Auth"],
        check=True, timeout=30)
