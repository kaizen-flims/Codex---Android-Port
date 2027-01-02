# Building the Android preview

The phone runs a packaged ARM64 Android build of the upstream Rust Codex CLI. Termux maintains the binaries. There is no dependency on an installed Termux app. The native Android UI and process bridge are Java. A separate Rust library checks relative paths and generates review diffs through JNI.

## Build

On Linux x86-64 install Python 3.11+, curl, dpkg, a C linker for the host Rust tests, JDK 21 on PATH, Android platform 35, Build Tools 35.0.0, NDK r27c and Rust 1.95.0.

```sh
export ANDROID_HOME="$HOME/Android/Sdk"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.2.12479018"
rustup target add aarch64-linux-android
python3 scripts/build.py arm64-v8a
```

The script uses aapt2, javac, D8, rustc, Clang, zipalign and apksigner. It checks SHA-256 hashes before unpacking the Codex and OpenSSL packages. Termux is a rolling repository. If an exact version rotates out, restore the matching packages in `build/codex.deb` and `build/openssl.deb` from a trusted cache. Review upstream changes before updating the pins.

The output is `build/arm64-v8a/Codex-Android-0.3.0-preview.1.apk`. The script generates a local test key at `build/test.jks`. Keep it private and out of Git. Reuse the same key for upgrades. A build from another machine may have a different signer. Uninstalling removes the app's local data.

For an x86-64 Android emulator use `rustup target add x86_64-linux-android`, then `python3 scripts/build.py x86_64`. Build one ABI at a time.

## Verify

1. Check the device ABI with `adb shell getprop ro.product.cpu.abi`. Use the matching APK.
2. Install with `adb install -r build/arm64-v8a/Codex-Android-0.3.0-preview.1.apk`.
3. Tap the footer, then **Test engine** (or Settings → Engine and credits after sign-in). This opens and unsubscribes from an isolated thread. It requires no model turn.
4. Choose a disposable folder. With **+ → New file**, write a short UTF-8 file. Select **Review → Apply**, then reopen it with **+ → Browse files**. This works without an account. For the remaining steps follow [the browser consent flow](./AUTH.md) with an eligible ChatGPT account.
5. Ask Codex to change one line. Decline the first proposal and check that the file is unchanged. Repeat, inspect the diff and apply. Verify the result in a separate editor.
6. Modify the file externally while another edit is pending. The old proposal should fail its pre-write check. Disconnect the folder and confirm it is no longer available.

The build runs host Rust unit tests for path handling and diff generation. For a protocol integration test, pass an app-server command to the fixture. For example, on a workstation with Codex 0.180.0 installed, run `timeout 60 python3 tests/engine.py codex app-server`. The test uses a temporary home and a loopback Responses server with scripted events. It checks initialization, the model catalog, an isolated thread, a tool callback, streaming and completion. It uses only a disposable fixture credential and does not authenticate or invoke a paid model. Run `python3 tests/auth.py` for callback, PKCE, generated ID token, scope and token-rotation checks.

## Runtime boundaries

* Android extracts the executable from the APK's native library directory. Private links preserve versioned OpenSSL library names. The app uses system CA roots and connects to its engine over stdin/stdout.
* Android's document picker grants the selected tree. The engine has no raw filesystem path to that tree. It requests listings, literal searches, UTF-8 file reads and proposed writes through isolated dynamic tools. The host rejects an unconfirmed isolation mode.
* Text files are capped at 128 KiB. Searches skip common generated folders and scan at most 80 files, 500 entries and 40 results per request. A narrower directory can be supplied. Common credential paths are filtered, but unrelated files can also contain secrets. Use a dedicated project without credentials.
* Writes require confirmation. The host checks the previously reviewed content again, verifies saved bytes and attempts rollback if writing fails. Document providers do not guarantee atomic writes. Keep backups.
* Model calls can send prompts and file contents to OpenAI. The app retains account state in app-private storage and requests persistent folder access. The app groups local messages and drafts by project, provider endpoint and issued ChatGPT account registration. It can retain up to 40 recent threads per group, up to 100 lines of activity or messages per thread and up to 65,536 characters per saved message or draft, subject to a total text budget. Treat this as a convenience, never as a backup. Clear all history before sharing this device. Disconnecting a folder releases its grant but leaves saved threads until cleared. The Rust threads themselves remain ephemeral.

* The editor supports undo, redo, literal search and optional highlighting for files up to 32,000 characters. A workspace retains up to 20 recent text edits in memory, normally within 4 MiB. Only replacements can be reverted. Reopening the project or changing the app theme starts a new workspace session.
* Older builds could fail with `token_exchange_failed`. The 0.3.0 preview replaces the old CLI login with the documented OSS client registration, protected local tokens and the public Responses API. Live account consent and inference remain device acceptance tests. See [AUTH.md](./AUTH.md).
* The preview has no background service. Android can stop a task when the app leaves the foreground. The phone has no unrestricted command runner, Git client or public release pipeline. See [Gateway](./GATEWAY.md) for paired tasks.

To check the APK contents after a build, run `python3 tests/apk.py build/arm64-v8a/Codex-Android-0.3.0-preview.1.apk`. This compares each packaged native library with the build inputs and checks its architecture and ELF segment alignment.
