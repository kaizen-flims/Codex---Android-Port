"""Exercise a clean Android emulator without a real account or a model request."""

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
    visible = []
    while time.monotonic() < deadline:
        adb("shell", "uiautomator", "dump", "/data/local/tmp/smoke.xml")
        data = adb("exec-out", "cat", "/data/local/tmp/smoke.xml")
        if "<hierarchy" in data and "</hierarchy>" in data:
            xml = data[data.index("<hierarchy") : data.index("</hierarchy>") + 12]
            nodes = list(ET.fromstring(xml).iter("node"))
            visible = sorted({node.get(attribute) for node in nodes if node.get(attribute)})
            for node in nodes:
                if (
                    " ".join(label.lower().split())
                    in " ".join(node.get(attribute, "").lower().split())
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
                    return node.get(attribute)
        time.sleep(2)
    raise TimeoutError(f"Missing {label}. Visible {attribute} values: {visible!r}"[:1500])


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
wait("Search threads", click=False)
screenshot("drawer")
wait("Gateway")
wait("Custom model provider", click=False)
screenshot("gateway")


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
    wait("Undo edit", "content-desc")
    wait("Redo edit", "content-desc")
    wait("alpha", click=False)
    screenshot("editor")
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
    wait("Browse files")
    wait("test.txt")
    wait("external", click=False)
    wait("File contents", "content-desc")
    adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
    adb("shell", "input", "text", "edit")
    wait("Review changes", "content-desc")
    wait("+externaledit", click=False)
    wait("Apply")
    wait("Project options", "content-desc")
    assert adb("shell", "cat", file) == "externaledit"
    print("PASS approved replacement persisted", flush=True)
    wait("Recent changes")
    wait("Edited", click=False)
    screenshot("changes")
    wait("Edited")
    wait("Revert…")
    wait("Revert test.txt?", click=False)
    wait("Apply")
    wait("Project options", "content-desc")
    assert adb("shell", "cat", file) == "external"
    print("PASS approved reversal restored the previous text", flush=True)
    wait("Disconnect folder")
    wait("No folder", click=False)


def gateway_test():
    # Only use a disposable emulator. The fixture replies without running a CLI or model.
    import socket
    import sys

    sys.path.insert(0, str(Path("scripts").resolve()))
    import gateway

    def reply(task):
        assert task == "CheckAndroid", task
        return "Companion connected"

    wait("android.widget.EditText", "class")
    adb("shell", "input", "text", "CheckAndroid")
    if "mInputShown=true" in adb("shell", "dumpsys", "input_method"):
        adb("shell", "input", "keyevent", "BACK")
    wait("Threads and settings", "content-desc")
    wait("Gateway")
    wait("Run a task on my computer")
    wait("button1", "resource-id")
    notice = wait("within two minutes", click=False)
    port, pin = re.search(r"(\d{1,5})-(\d{8})", notice).groups()
    with gateway.tunnel(int(port), None) as local:
        with socket.create_connection(("127.0.0.1", local), timeout=10) as sock:
            gateway.exchange(sock, pin, reply, lambda: "")
    wait("Companion connected", click=False)
    wait("button1", "resource-id")
    print("PASS emulator task and reply over ADB", flush=True)


def navigation_test():
    wait("Local commands", "content-desc")
    wait("Save a note")
    wait("On this device", click=False)
    wait("Model and reasoning effort", "content-desc")
    wait("Select model", click=False)
    screenshot("model")
    adb("shell", "input", "keyevent", "BACK")
    wait("Threads and settings", "content-desc")
    wait("Settings")
    wait("Model & reasoning", click=False)
    screenshot("settings")
    wait("Appearance")
    wait("Dark")
    wait("Local · No folder · Dark", click=False, timeout=90)
    wait("On this device", click=False)
    screenshot("dark")
    adb("shell", "am", "force-stop", "io.kaizen.codex")
    adb("shell", "am", "start", "-W", "-n", "io.kaizen.codex/.MainActivity")
    wait("On this device", click=False)
    wait("CheckAndroid", click=False)
    wait("Threads and settings", "content-desc")
    wait("Search threads")
    wait("Search messages and drafts", "content-desc")
    adb("shell", "input", "text", "Check")
    wait("CheckAndroid", click=False)
    print("PASS local notes, theme, restart and thread search", flush=True)


def auth_ui_test():
    # Reopen to dismiss the search keyboard and all temporary sheets deterministically.
    adb("shell", "am", "force-stop", "io.kaizen.codex")
    adb("shell", "am", "start", "-W", "-n", "io.kaizen.codex/.MainActivity")
    wait("On this device", click=False)
    wait("Account", "content-desc")
    wait("Continue with ChatGPT", click=False)
    screenshot("account")
    wait("Continue with ChatGPT")
    # Bring the original activity to the front. No real account sign-in or consent.
    time.sleep(2)
    adb("shell", "am", "start", "-W", "--activity-reorder-to-front", "-n", "io.kaizen.codex/.MainActivity")
    wait("Continue in your browser", click=False)
    screenshot("auth")
    wait("Cancel")
    wait("Sign in", click=False)
    wait("On this device", click=False)
    print("PASS official browser handoff, cancel and local history")


if os.getenv("GITHUB_ACTIONS") == "true":
    storage_test()
    gateway_test()
    navigation_test()
    auth_ui_test()
