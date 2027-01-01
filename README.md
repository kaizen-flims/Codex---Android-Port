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
> **Planning stage.** This repository contains project documentation and artwork. No app code or APK is available yet.

## The workspace

The goal is to open a project folder on Android, ask Codex for a change, and review the diff before writing it back. The desktop layout is our reference, from the thread sidebar to the composer and approval prompts.

We plan to use the [upstream Rust engine](https://github.com/openai/codex) with an Android host. Local execution means the phone handles workspace operations. Model requests still require a network connection.

## Roadmap

| Milestone | What we want to verify |
| --- | --- |
| **01 · Rust on ARM64** | Start the Codex App Server on an Android device and open a thread. |
| **02 · Local projects** | Read a user-selected folder, preview a change, save it with approval, and respect revoked access. |
| **03 · Desktop workflow** | Follow a task from prompt to streaming output, command approval, and diff review. |
| **04 · Interface** | Compare typography, spacing, motion, and Liquid Glass effects against the macOS reference in light and dark modes. |

Gateway support is under consideration. Its scope and permissions are still open for discussion.

## Contributing

Have experience with Rust on Android, storage permissions, or GPU rendering? [Open an issue](https://github.com/kaizen-flims/Codex---Android-Port/issues) with a specific proposal or a reproducible experiment. For device tests, include the Android version and CPU architecture. Remove credentials and private project data from logs or screenshots.

## Credits and license

[OpenAI and the Codex contributors](https://github.com/openai/codex) develop the upstream engine. [Kaizen](https://github.com/kaizen-flims) maintains this independent project. OpenAI does not sponsor or endorse this port.

Original project contributions are licensed under [Apache 2.0](./LICENSE). The Codex name and artwork belong to OpenAI. See [credits and asset sources](./CREDITS.md) and [NOTICE](./NOTICE).
