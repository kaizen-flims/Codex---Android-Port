<p align="center">
  <a href="https://github.com/openai/codex">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset="./assets/codex-dark.svg">
      <img src="./assets/codex.svg" width="88" height="88" alt="OpenAI Codex">
    </picture>
  </a>
</p>

<h1 align="center">Codex for Android</h1>

<p align="center">
  An unofficial Android port of OpenAI Codex by <a href="https://github.com/kaizen-flims">Kaizen</a>.<br>
  A desktop-style coding workspace for the projects on your phone.
</p>

<p align="center">
  <a href="#roadmap">Roadmap</a> &nbsp; · &nbsp;
  <a href="#contributing">Contributing</a> &nbsp; · &nbsp;
  <a href="./CREDITS.md">Credits</a> &nbsp; · &nbsp;
  <a href="./LICENSE">Apache 2.0</a>
</p>

> [!NOTE]
> **0.3.0 preview · Android 10+** — Experimental, locally signed test builds. [Build and verify the APK](./BUILD.md).

## The workspace

Choose a project folder and tap **+ → Browse files** to open the local editor, or **+ → New file** to start a file offline. Tap **Review** to see a line diff before saving. Use a disposable project while testing.

Sign in with an eligible ChatGPT account through OpenAI’s [open-source OAuth integration](https://developers.openai.com/siwc/token-sharing-open-source). Continue in your system browser, review the requested plan permissions and return to Codex. The model catalog comes from your authorized account. [Authentication guide](./AUTH.md). You can also use the offline tools without an account, connect a [compatible HTTPS provider](./GATEWAY.md) or send a task to a paired computer. **Ask Codex** in the editor adds a reference to the saved file to your draft. You decide when to send it. The Android host asks before writing.

The phone runs the Rust [Codex App Server](https://github.com/openai/codex/tree/main/codex-rs/app-server) locally. Model requests require internet and may send project text and your custom instructions to OpenAI or your chosen provider. No separate Termux installation or paired computer is required.

## Working offline

Open the sidebar to search, pin and rename threads. Long-press a thread for more actions. The **Settings** screen controls appearance, motion, editor layout, model instructions, local history and read-only access for the agent. Glass effects use Android shaders on Android 13 and later.

The terminal-shaped button beside the model opens local commands. They run on your phone.

| Command | Action |
| --- | --- |
| `/note text` | Save a note in the current thread |
| `/files`, `/open src/main.rs` | Browse a project or open a specific file |
| `/search text` | Find literal text and jump to a matching line |
| `/new` | Open a new text file |
| `/settings`, `/gateway`, `/model`, `/help` | Open the corresponding controls |

**+ → Recent changes** shows file edits in the current workspace session. Reverting a replacement checks the saved version and asks you to review the reverse diff. New files stay in place. Closing the workspace clears the in-memory snapshots.

Recent messages and drafts are saved in app-private storage by default. Reopening a saved conversation starts a fresh model session when you send a new prompt. Old messages stay on the phone. You can disable saves and erase history in **Settings → Data & permissions**.

## Roadmap

| Area | In this preview | Still to do |
| --- | --- | --- |
| Engine | Bundled Codex 0.180.0, model picker, reasoning controls, streaming and stop | Verify live account consent and first inference across devices |
| Workspace | Scoped files, text search, local editor, diff review and session reverts | Larger projects, Git and scoped command execution |
| Interface | Saved threads, animated drawer, floating model picker, light and dark themes | Adaptive desktop panes and visual parity |
| Connections | Private engine channel, [paired tasks and HTTPS providers](./GATEWAY.md) | Physical USB, SSH and live provider tests |

See [build instructions and runtime boundaries](./BUILD.md) for supported architectures, limits and verification steps.

## Contributing

Have experience with Rust on Android, storage permissions, or GPU rendering? [Open an issue](https://github.com/kaizen-flims/Codex---Android-Port/issues) with a specific proposal or a reproducible experiment. For device tests, include the Android version and CPU architecture. Remove credentials and private project data from logs or screenshots.

## Credits and license

[OpenAI and the Codex contributors](https://github.com/openai/codex) develop the upstream engine. [Kaizen](https://github.com/kaizen-flims) maintains this independent project. OpenAI does not sponsor or endorse this port.

Original project contributions are licensed under [Apache 2.0](./LICENSE). The Codex name and artwork belong to OpenAI. See [credits and asset sources](./CREDITS.md) and [NOTICE](./NOTICE).
