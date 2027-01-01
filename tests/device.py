"""Open the engine self-test on a fresh test emulator. No account, model or folder."""

from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET


def adb(*args):
    return subprocess.check_output(["adb", *args], timeout=60).decode(
        "utf-8", errors="replace"
    )


def wait(label, attribute="text", click=True):
    deadline = time.monotonic() + 120
    while time.monotonic() < deadline:
        adb("shell", "uiautomator", "dump", "/data/local/tmp/smoke.xml")
        data = adb("exec-out", "cat", "/data/local/tmp/smoke.xml")
        if "<hierarchy" in data and "</hierarchy>" in data:
            xml = data[data.index("<hierarchy") : data.index("</hierarchy>") + 12]
            for node in ET.fromstring(xml).iter("node"):
                if (
                    " ".join(label.lower().split()) in " ".join(node.get(attribute, "").lower().split())
                    and node.get("package") == "io.kaizen.codex"
                ):
                    print("PASS", label, flush=True)
                    if click:
                        x, y, r, b = map(int, re.findall(r"\d+", node.attrib["bounds"]))
                        adb(
                            "shell",
                            "input",
                            "tap",
                            str((x + r) // 2),
                            str((y + b) // 2),
                        )
                    return
        time.sleep(2)
    raise TimeoutError("No matching element: " + label)


adb("shell", "am", "start", "-W", "-n", "io.kaizen.codex/.MainActivity")
def screenshot(name):
    Path("build/screen-" + name + ".png").write_bytes(
        subprocess.check_output(["adb", "exec-out", "screencap", "-p"], timeout=30)
    )


wait("Local  ·", click=False)
screenshot("home")
wait("Engine details", "content-desc")
wait("Test engine")
wait("Engine online", click=False)
screenshot("engine")
wait("Done")
wait("Threads and settings", "content-desc")
wait("Gateway")
wait("Custom model provider", click=False)
