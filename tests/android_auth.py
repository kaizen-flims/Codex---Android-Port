"""Run Android Keystore checks in a separate test-only package on the disposable emulator."""
import os
from pathlib import Path
import subprocess
import tempfile
import zipfile

def run(*args):
    subprocess.run([str(arg) for arg in args], check=True)

assert subprocess.check_output(["adb", "shell", "getprop", "ro.kernel.qemu"]).strip() == b"1"
sdk = Path(os.environ["ANDROID_HOME"])
tools = Path(os.getenv("BUILD_TOOLS", sdk / "build-tools/35.0.0"))
jar = Path(os.getenv("ANDROID_JAR", sdk / "platforms/android-35/android.jar"))
with tempfile.TemporaryDirectory() as tmp:
    root = Path(tmp)
    manifest = root / "AndroidManifest.xml"
    manifest.write_text("""<manifest xmlns:android="http://schemas.android.com/apk/res/android"
        package="io.kaizen.codex.authcheck">
        <uses-sdk android:minSdkVersion="29" android:targetSdkVersion="35"/>
        <application android:label="Codex auth tests" android:testOnly="true" android:allowBackup="false"/>
        <instrumentation android:name="io.kaizen.codex.AuthStoreTest"
            android:targetPackage="io.kaizen.codex.authcheck"/>
        </manifest>""")
    classes = root / "classes"
    classes.mkdir()
    run("javac", "-source", "8", "-target", "8", "-cp", jar, "-d", classes,
        "tests/AuthStoreTest.java", "app/src/io/kaizen/codex/AuthStore.java")
    run(tools / "d8", "--min-api", "29", "--lib", jar, "--output", root / "dex.zip",
        *classes.rglob("*.class"))
    unsigned = root / "unsigned.apk"
    run(tools / "aapt2", "link", "-I", jar, "--manifest", manifest, "-o", unsigned)
    with zipfile.ZipFile(unsigned, "a", zipfile.ZIP_DEFLATED) as apk:
        with zipfile.ZipFile(root / "dex.zip") as dex:
            apk.writestr("classes.dex", dex.read("classes.dex"))
    run(tools / "zipalign", "-f", "4", unsigned, root / "aligned.apk")
    signed = root / "authcheck.apk"
    run(tools / "apksigner", "sign", "--ks", "build/test.jks", "--ks-pass", "pass:android",
        "--out", signed, root / "aligned.apk")
    run("adb", "install", "-t", str(signed))
    try:
        outcome = subprocess.check_output(["adb", "shell", "am", "instrument", "-w", "-r",
            "io.kaizen.codex.authcheck/io.kaizen.codex.AuthStoreTest"], text=True, timeout=60)
        print(outcome, flush=True)
        assert "PASS Android Keystore encryption" in outcome and "INSTRUMENTATION_CODE: -1" in outcome
    finally:
        run("adb", "uninstall", "io.kaizen.codex.authcheck")
