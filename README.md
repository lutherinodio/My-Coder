# My Coder

[![License](https://img.shields.io/badge/license-GPL--3.0-22c55e)](LICENSE)

*A personal build of AntiGem: a full coding environment, light enough to carry in your pocket.*

**An AI coding workspace for Android: Antigravity, Claude Code, OpenCode, Codex and DeepSeek Harness agents, a real Linux terminal, a code editor and a browser the agent can control, all in one app.**

> **This is a personal fork.** It is built from [antigem/antigem](https://github.com/antigem/antigem) by Santosh Kurmi and published as **My Coder** (`io.mycoder`) so it installs next to the original app, with its own data directory and its own signing key. It has no analytics, checks no upstream update servers, and is for personal use. All credit for the app itself belongs to the upstream project and its contributors.

## What you get

- **Five coding agents** — Antigravity, Claude Code, OpenCode, Codex, DeepSeek Harness: the real CLIs running in the app's Linux environment, shown as a proper chat.
- **Linux terminal** — Termux packages with `pkg`, Python, Node, Git and Go. No root and no proot.
- **Code editor and Git** — touch-friendly editor, diffs, commit, pull and push, GitHub sign-in.
- **Browser** — preview your site, let the agent click around, or drive it with Playwright and Puppeteer.
- **MCP servers, plugins, skills, mini apps** — extend the agents with one tap or a ZIP.
- **My Agent (voice optional), themes, pets, floating chat** — the phone, your way.

Full user documentation: [antigem.github.io/docs](https://antigem.github.io/docs/) (upstream docs, equally valid for this build). Fork release history: [CHANGELOG.md](CHANGELOG.md).

## Fork-specific changes

- Beta releases build as **My Coder** (`io.mycoder`) via the release workflow.
- Update checks are disabled: install updates manually from this repository's Releases.
- All repo, issues, releases, crash-report and safety-guide links point at this fork.
- Donate page and prompts are removed in release builds.
- Memory budgets adapt to the phone: cache, image-cache and browser-tab-preview costs scale by device RAM (tuned for a 4 GB device).
- The Linux setup screen pre-selects the heavy native toolchain (Clang + Make) only on large-RAM phones.

## Build from source

**Requirements:** JDK 21, the Android SDK (API 37), Android NDK 27.1.12297006, Go 1.26.12+.

```bash
git clone https://github.com/lutherinodio/My-Coder.git
cd My-Coder
git submodule update --init --depth 1 termux-am termux-terminal-emulator

# Debug APK (installs as "AntiGem Dev", ai.antidev)
./gradlew assembleDebug

# Release APK signed with your key, as "My Coder" (io.mycoder)
./gradlew :app:assembleRelease -PappId=io.mycoder -PappName="My Coder"
```

Release CI builds and publishes the single arm64 APK automatically whenever `version.json` changes on `main` — or on demand via **Run workflow** (see `.github/workflows/release.yml`); the signing key is provided through the `RELEASE_KEYSTORE_BASE64` secret.

## Upstream

This fork tracks [antigem/antigem](https://github.com/antigem/antigem). Upstream's website, changelog and plugin/mini-app ecosystems are documented there. The upstream project accepts donations and contributions — see its README.

## License

Copyright (C) 2026 Santosh Kurmi. Licensed under the [GNU General Public License v3.0](LICENSE) or any later version. This fork adds no new licensing terms.
