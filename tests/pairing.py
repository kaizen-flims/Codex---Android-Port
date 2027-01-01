"""Run both gateway directions against the Java class used by the app."""

from pathlib import Path
import contextlib
import importlib.util
import io
import socket
import subprocess
import tempfile

spec = importlib.util.spec_from_file_location("companion", Path("scripts/gateway.py"))
gateway = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gateway)


def reply(msg):
    assert msg == "Inspect README.md"
    return "Done ✓"


with tempfile.TemporaryDirectory() as tmp:
    subprocess.run(
        ["javac", "-d", tmp, "tests/Pair.java", "app/src/io/kaizen/codex/Gateway.java"],
        check=True,
    )
    for mode in ["PC", "PHONE", "invalid"]:
        with subprocess.Popen(
            ["java", "-cp", tmp, "io.kaizen.codex.Pair", mode],
            text=True,
            stdout=subprocess.PIPE,
        ) as proc:
            try:
                port, pin = proc.stdout.readline().strip().split("-")
                with socket.create_connection(
                    ("127.0.0.1", int(port)), timeout=5
                ) as sock:
                    if mode == "invalid":
                        gateway.send(sock, "wrong")
                    else:
                        buf = io.StringIO()
                        with contextlib.redirect_stdout(buf):
                            gateway.exchange(sock, pin, reply, lambda: "Review file")
                        if mode == "PHONE":
                            assert "Accepted" in buf.getvalue()
                assert proc.wait(timeout=5) == 0
                print("PASS", mode)
            finally:
                proc.kill()
