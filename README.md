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
> **0.1.0 alpha · Android 10+** — Experimental, locally signed test builds. [Build and verify the APK](./BUILD.md).

## The workspace

Pick a project folder, sign in to ChatGPT, then ask Codex to inspect a file or propose a change. The Android host shows a line diff and asks before writing. Use a disposable project while testing.

The phone runs the Rust [Codex App Server](https://github.com/openai/codex/tree/main/codex-rs/app-server) locally. Model requests require internet and may send selected file content to OpenAI. No separate Termux installation or paired computer is required.

## Roadmap

| Area | Alpha implementation | Still to do |
| --- | --- | --- |
| Engine | Bundled Codex 0.180.0, model picker, reasoning controls, streaming and stop | Verify live account flows across devices |
| Workspace | Folder picker, browsing, text search, file reads, reviewed creates and replacements | Larger projects, Git and scoped command execution |
| Interface | Temporary threads, light and dark themes, Android 13+ shader effects | Persistent history, adaptive desktop panes and visual parity |
| Connections | Private engine channel, [paired tasks and HTTPS providers](./GATEWAY.md) | Physical USB, SSH and live provider tests |

See [build instructions and runtime boundaries](./BUILD.md) for supported architectures, limits and verification steps.

## Contributing

Have experience with Rust on Android, storage permissions, or GPU rendering? [Open an issue](https://github.com/kaizen-flims/Codex---Android-Port/issues) with a specific proposal or a reproducible experiment. For device tests, include the Android version and CPU architecture. Remove credentials and private project data from logs or screenshots.

## Credits and license

[OpenAI and the Codex contributors](https://github.com/openai/codex) develop the upstream engine. [Kaizen](https://github.com/kaizen-flims) maintains this independent project. OpenAI does not sponsor or endorse this port.

Original project contributions are licensed under [Apache 2.0](./LICENSE). The Codex name and artwork belong to OpenAI. See [credits and asset sources](./CREDITS.md) and [NOTICE](./NOTICE).
