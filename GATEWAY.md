# Gateway

Open **Sidebar → Gateway**. The Android engine works independently of the companion. Pairing is optional.

## Phone and computer

Use a trusted computer with Python 3.11+, Android Platform Tools and an authorized USB debugging connection. Check that `adb devices` shows one connected phone. For tasks that run on the computer, install and sign in to the Codex CLI there first.

1. **Run on the computer** — Type the task in the phone composer without sending it, then choose **Run a task on my computer**. Only the task text crosses the bridge. The computer uses its current Git project, its own Codex login and read-only sandbox mode by default.
2. **Run on Android** — Sign in or choose a provider on the phone, select a folder if needed, then choose **Receive a task from my computer**. This opens a new thread for the request.
3. On the computer, run `python3 /path/to/Codex---Android-Port/scripts/gateway.py` from your project. Enter the phone's one-time code at the hidden prompt. Type the task on the computer if Android is the host.
4. Review the request on the host. On Android, review each proposed write. On the computer, use `--write` only if you want to allow workspace edits for that task. The desktop CLI can write during an approved workspace-write task without per-file confirmation.
5. Review the response before sending it back. The companion escapes non-ASCII and terminal control characters in previews. Check the text for private data before sharing.

The phone listens on a temporary IPv4 loopback port, accepts one connection and closes the listener. A pairing code is valid for two minutes and one attempt. The text protocol relies on trusted ADB or SSH forwarding for transport security. Keep the app in front, do not expose the port to a network, and disconnect debugging when done. Closing the connection does not stop an already running task.

### Remote computer via SSH

On the USB-connected workstation, forward the phone port shown before the hyphen in the code to an unused local port, for example `adb forward tcp:49221 tcp:PHONE_PORT`. Then use an authenticated SSH connection to your server with `ssh -R 127.0.0.1:49221:127.0.0.1:49221 user@server`. On the server run the companion from your trusted project with `--forwarded-port 49221`. Enter the full code. Close SSH and remove the local mapping with `adb forward --remove tcp:49221` when finished.

## Custom model provider

Choose **Custom model provider** and enter your provider's HTTPS API base, model ID and a key for that provider. It must implement the OpenAI Responses API, streaming and tool calls. A Chat Completions-only endpoint will not work. The app passes the key to the local child process through the environment. It does not store it in preferences or send your ChatGPT session to the provider. Switch back with **Use ChatGPT**. Changing provider switches local history groups. Threads and drafts can be stored on this device, including accepted computer prompts. Disable this in **Settings → Data & permissions** before working with sensitive text.

## Tests

Run `python3 tests/pairing.py` from the repository root with the JDK on PATH. It tests both message directions and rejection of a wrong code using the same Java transport and Python client over loopback. It does not exercise physical USB, SSH or a paid model.

The Android 15 workflow also sends a task from a fresh emulator over an ADB forward. The Python companion verifies the task and returns a fixed reply that the test looks for in the Android interface. No real project or account is used.
