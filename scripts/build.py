"""Build a single-ABI test APK with the official Android SDK, NDK and Rust."""

import hashlib
import os
from pathlib import Path
import shutil
import subprocess as sp
import sys
import xml.etree.ElementTree as ET
import zipfile

os.chdir(Path(__file__).resolve().parents[1])
paths = [p.attrib["d"] for p in ET.parse("assets/codex.svg").findall("{*}path")]
for drawable in ["mark", "launcher"]:
    vector = ET.parse(f"app/res/drawable/{drawable}.xml")
    artwork = vector.findall("group/path")
    if not paths or paths != [
        p.attrib["{http://schemas.android.com/apk/res/android}pathData"] for p in artwork
    ]:
        raise SystemExit(f"Incomplete Codex symbol in {drawable}")
sdk = Path(os.environ["ANDROID_HOME"])
ndk = Path(os.environ["ANDROID_NDK_HOME"]) / "toolchains/llvm/prebuilt/linux-x86_64/bin"
tools = Path(os.getenv("BUILD_TOOLS", sdk / "build-tools/35.0.0"))
jar = Path(os.getenv("ANDROID_JAR", sdk / "platforms/android-35/android.jar"))
abi = sys.argv[1] if len(sys.argv) > 1 else "arm64-v8a"
arch, prefix, cli, ssl = {
    "arm64-v8a": (
        "aarch64",
        "",
        "60c1bb82bde444d4e8cc6ba1acc260ef70cffc6be76b83d32c3741a5907ba9c0",
        "7fc9cc8ce4e8212cabb70d782dbfdebffab1a42a5f9aee15b706be19e51a5368",
    ),
    "x86_64": (
        "x86_64",
        "x",
        "264343543c38aab6094531b2603f24c4ac6ed36c650fad365744926dd973fc9c",
        "df37942cf8c626a925392607e920c1ba4e2afd6ff7a38c9b601bbce30c4e240c",
    ),
}[abi]
target = arch + "-linux-android"
base = Path("build")
out = base / abi
out.mkdir(parents=True, exist_ok=True)
lib = out / "lib" / abi
lib.mkdir(parents=True, exist_ok=True)
assets = out / "assets"
assets.mkdir(exist_ok=True)
for name in [
    "NOTICE",
    "UPSTREAM-NOTICE",
    "LICENSE",
    "CREDITS.md",
    "THIRD_PARTY.md",
    "RATATUI-LICENSE",
]:
    shutil.copy(name, assets)
run = sp.check_call


def package(name, version, digest):
    local = base / (prefix + name + ".deb")
    if not local.exists():
        url = f"https://packages.termux.dev/apt/termux-main/pool/main/{name[0]}/{name}/{name}_{version}_{arch}.deb"
        run(["curl", "-fLSs", "--retry", "3", url, "-o", local])
    with local.open("rb") as f:
        if hashlib.file_digest(f, "sha256").hexdigest() != digest:
            raise SystemExit(f"Unexpected {local} digest")
    directory = out / (name + "-" + digest[:10])
    if not (directory / "ready").exists():
        run(["dpkg-deb", "-x", local, directory])
        (directory / "ready").touch()
    return directory / "data/data/com.termux/files/usr"


codex = package("codex", "0.180.0", cli)
openssl = package("openssl", "1:4.1.1", ssl)
assert (codex / "share/doc/codex/NOTICE").read_bytes() == Path(
    "UPSTREAM-NOTICE"
).read_bytes()
for src, name in [
    (codex / "bin/codex", "libcodex.so"),
    (openssl / "lib/libcrypto.so.4", "libcrypto4.so"),
    (openssl / "lib/libssl.so.4", "libssl4.so"),
]:
    if not (lib / name).exists() or (lib / name).stat().st_size != src.stat().st_size:
        shutil.copyfile(src, lib / name)
    with src.open("rb") as a, (lib / name).open("rb") as b:
        if (
            hashlib.file_digest(a, "sha256").digest()
            != hashlib.file_digest(b, "sha256").digest()
        ):
            raise SystemExit("Rebuild with an empty build directory")
run(["rustc", "--edition=2021", "--test", "native/review.rs", "-o", out / "check"])
run([out / "check"])
run(
    [
        "rustc",
        "--edition=2021",
        "--crate-type=staticlib",
        "--target",
        target,
        "-Cpanic=abort",
        "-Copt-level=s",
        "native/review.rs",
        "-o",
        out / "libreview.a",
    ]
)
run(
    [
        ndk / (target + "29-clang"),
        "-shared",
        "-fPIC",
        "-O2",
        "-Wl,-z,max-page-size=16384",
        "-Wl,--no-undefined",
        "-Wl,--exclude-libs,ALL",
        "-s",
        "native/bridge.c",
        out / "libreview.a",
        "-llog",
        "-ldl",
        "-lm",
        "-o",
        lib / "libreview.so",
    ]
)
if "--native-only" in sys.argv:
    raise SystemExit()
run([tools / "aapt2", "compile", "--dir", "app/res", "-o", out / "resources.zip"])
run(
    [
        tools / "aapt2",
        "link",
        "-I",
        jar,
        "--manifest",
        "app/AndroidManifest.xml",
        "-A",
        assets,
        "--java",
        out / "gen",
        "-o",
        out / "app.zip",
        out / "resources.zip",
    ]
)
classes = out / "classes"
if classes.exists():
    shutil.rmtree(classes)
classes.mkdir()
run(
    [
        "javac",
        "-encoding",
        "UTF-8",
        "-source",
        "8",
        "-target",
        "8",
        "-bootclasspath",
        str(jar) + ":" + str(tools / "core-lambda-stubs.jar"),
        "-d",
        classes,
        *Path("app/src").rglob("*.java"),
        *(out / "gen").rglob("*.java"),
    ]
)
run(
    [
        tools / "d8",
        "--min-api",
        "29",
        "--lib",
        jar,
        "--output",
        out / "dex.zip",
        *classes.rglob("*.class"),
    ]
)
with zipfile.ZipFile(
    out / "app.zip", "a", zipfile.ZIP_DEFLATED, compresslevel=2
) as apk:
    with zipfile.ZipFile(out / "dex.zip") as dex:
        apk.writestr("classes.dex", dex.read("classes.dex"))
    for name in ["libcodex.so", "libssl4.so", "libcrypto4.so", "libreview.so"]:
        apk.write(lib / name, (lib / name).relative_to(out))
run([tools / "zipalign", "-f", "-P", "16", "4", out / "app.zip", out / "aligned.apk"])
key = base / "test.jks"
if not key.exists():
    run(
        [
            "keytool",
            "-genkeypair",
            "-alias",
            "androiddebugkey",
            "-keystore",
            key,
            "-storepass",
            "android",
            "-keypass",
            "android",
            "-keyalg",
            "RSA",
            "-keysize",
            "3072",
            "-validity",
            "3650",
            "-dname",
            "CN=Android Debug,O=Kaizen,C=IN",
        ]
    )
apk = out / "Codex-Android-0.2.0-preview.1.apk"
run(
    [
        tools / "apksigner",
        "sign",
        "--ks",
        key,
        "--ks-pass",
        "pass:android",
        "--out",
        apk,
        out / "aligned.apk",
    ]
)
run([tools / "apksigner", "verify", "--verbose", apk])
run([tools / "zipalign", "-c", "-P", "16", "4", apk])
print(apk)
