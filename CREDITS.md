# Credits

## Upstream

[OpenAI Codex](https://github.com/openai/codex) is developed by OpenAI and the [upstream contributors](https://github.com/openai/codex/graphs/contributors). The app launches the [Rust App Server](https://github.com/openai/codex/tree/main/codex-rs/app-server). The upstream project publishes its own [license](https://github.com/openai/codex/blob/main/LICENSE) and [notices](https://github.com/openai/codex/blob/main/NOTICE).

## Android project

[Kaizen](https://github.com/kaizen-flims) founded and maintains this independent Android port. The [project contributors](https://github.com/kaizen-flims/Codex---Android-Port/graphs/contributors) are credited through the Git history.

## Codex icon

The README and Android test build use OpenAI’s cloud-and-terminal symbol to identify the upstream project.

| File | Source |
| --- | --- |
| [codex.svg](./assets/codex.svg) | Original SVG from OpenAI’s [macOS installer](https://persistent.oaistatic.com/codex-app-prod/Codex.dmg), version `26.1218.102019`, build `49173`. |
| [codex-dark.svg](./assets/codex-dark.svg) | The same paths with the foreground set to white for dark backgrounds. |

The installer is a rolling download. The file used here was packaged at `ChatGPT.app/Contents/Resources/Spot.app/Contents/Resources/Package_MainDotTranscript.bundle/Contents/Resources/codex.svg`.

Original SVG SHA-256: `d3ef08a904d1a7bbc90b6b3ffd173d096642a62e0d5712a7d0765a052fd67d98`

OpenAI retains its rights in the name and artwork. See [OpenAI’s brand guidelines](https://openai.com/brand/). The project license grants no rights to OpenAI branding.

The Android mark and launcher drawable reuse all three SVG paths in Android vector XML. The Android host uses a separate package ID and a local test signature. Public distribution requires a separate branding review.
