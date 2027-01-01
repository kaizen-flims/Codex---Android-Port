"""Open the engine self-test on a fresh test emulator. No account, model or folder."""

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
        data = adb("exec-out", "uiautomator", "dump", "/dev/tty")
        if "<hierarchy" in data and "</hierarchy>" in data:
            xml = data[data.index("<hierarchy") : data.index("</hierarchy>") + 12]
            for node in ET.fromstring(xml).iter("node"):
                if (
                    label.lower() in node.get(attribute, "").lower()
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
wait("Local  ·", click=False)
wait("Engine details", "content-desc")
wait("Test engine")
wait("Engine online", click=False)
wait("Done")
wait("Threads and settings", "content-desc")
wait("Gateway")
wait("Custom model provider", click=False)
