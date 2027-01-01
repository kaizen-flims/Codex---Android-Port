"""Verify packaged native payloads and ensure the test key stayed outside the APK."""

from pathlib import Path
import zipfile
import struct
import hashlib
import sys

apk = Path(sys.argv[1])
arch = apk.parent.name
machine = {"arm64-v8a": 183, "x86_64": 62}[arch]
with zipfile.ZipFile(apk) as z:
    names = z.namelist()
    assert len(names) == len(set(names))
    assert {
        "classes.dex",
        "AndroidManifest.xml",
        "assets/UPSTREAM-NOTICE",
        "assets/LICENSE",
    } <= set(names)
    assert not any(n.endswith((".keystore", ".jks", "auth.json")) for n in names)
    for lib in ["libreview.so", "libcodex.so", "libcrypto4.so", "libssl4.so"]:
        name = f"lib/{arch}/{lib}"
        with z.open(name) as packed, (apk.parent / name).open("rb") as disk:
            header = disk.read(64)
            assert header[:6] == b"\x7fELF\x02\x01"
            assert struct.unpack_from("<HH", header, 16) == (3, machine)
            disk.seek(struct.unpack_from("<Q", header, 32)[0])
            for _ in range(struct.unpack_from("<H", header, 56)[0]):
                ph = disk.read(56)
                if struct.unpack_from("<I", ph)[0] == 1:
                    assert struct.unpack_from("<Q", ph, 48)[0] >= 16384
            disk.seek(0)
            assert (
                hashlib.file_digest(packed, "sha256").digest()
                == hashlib.file_digest(disk, "sha256").digest()
            )
            print("PASS", name)
