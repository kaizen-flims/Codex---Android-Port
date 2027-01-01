"""Open the engine self-test on a fresh test emulator. A temporary folder is used only on the CI emulator."""

import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET


def adb(*args):
    return subprocess.check_output(["adb", *args], timeout=60).decode(
        "utf-8", errors="replace"
    )


def wait(label, attribute="text", click=True, picker=False, timeout=40):
    deadline = time.monotonic() + timeout
    packages = {"io.kaizen.codex"}
    if picker:
        packages = {"com.android.documentsui", "com.google.android.documentsui", "android"}
    while time.monotonic() < deadline:
        adb("shell", "uiautomator", "dump", "/data/local/tmp/smoke.xml")
        data = adb("exec-out", "cat", "/data/local/tmp/smoke.xml")
        if "<hierarchy" in data and "</hierarchy>" in data:
            xml = data[data.index("<hierarchy") : data.index("</hierarchy>") + 12]
            for node in ET.fromstring(xml).iter("node"):
                if (
                    " ".join(label.lower().split()) in " ".join(node.get(attribute, "").lower().split())
                    and node.get("package") in packages
                    and (not click or node.get("enabled") == "true")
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


wait("Local  ·", click=False, timeout=120)
screenshot("home")
wait("Engine details", "content-desc")
wait("Test engine")
wait("Engine online", click=False)
screenshot("engine")
wait("Done")
wait("Threads and settings", "content-desc")
wait("Gateway")
wait("Custom model provider", click=False)


def storage_test():
    assert adb("shell", "getprop", "ro.kernel.qemu").strip() == "1"
    adb("shell", "input", "keyevent", "BACK")
    wait("Project options", "content-desc")
    wait("Choose folder")
    wait("menu_create_dir", "resource-id", picker=True)
    wait("android.widget.EditText", "class", picker=True)
    adb("shell", "input", "text", "CodexSmoke")
    wait("button1", "resource-id", picker=True)
    wait("Use this folder", picker=True)
    wait("button1", "resource-id", picker=True)
    wait("Local · CodexSmoke", click=False)
    wait("Project options", "content-desc")
    wait("New file")
    wait("File name", "content-desc")
    adb("shell", "input", "text", "test.txt")
    wait("File contents", "content-desc")
    adb("shell", "input", "text", "alpha")
    wait("Review changes", "content-desc")
    wait("+alpha", click=False)
    screenshot("review")
    wait("Decline")
    wait("Review changes", "content-desc", click=False)
    locate = "find /sdcard/ -path '*/CodexSmoke/test.txt' 2>/dev/null || true"
    assert not adb("shell", locate).strip(), "Declined creation wrote to disk"
    wait("Review changes", "content-desc")
    wait("Apply")
    wait("Project options", "content-desc")
    file = adb("shell", locate).strip()
    assert re.fullmatch(r"/sdcard/(?:Download/)?CodexSmoke/test[.]txt", file), file
    assert adb("shell", "cat", file) == "alpha"
    print("PASS declined then applied a local creation", flush=True)
    wait("Browse files")
    wait("test.txt")
    wait("alpha", click=False)
    wait("File contents", "content-desc")
    adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
    adb("shell", "input", "text", "beta")
    wait("Review changes", "content-desc")
    wait("+alphabeta", click=False)
    adb("shell", f"printf external > {file}")
    wait("Apply")
    wait("Review changes", "content-desc", click=False)
    assert adb("shell", "cat", file) == "external", "External change overwritten"
    print("PASS rejected a stale file proposal", flush=True)
    wait("Close editor", "content-desc")
    wait("button1", "resource-id")
    wait("Project options", "content-desc")
    wait("Disconnect folder")
    wait("No folder", click=False)


if os.getenv("GITHUB_ACTIONS") == "true":
    storage_test()
