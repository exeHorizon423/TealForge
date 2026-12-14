<p align="center"><img src="docs/tealforge-logo.png" width="112" alt="TealForge logo"></p>

# TealForge IDE

An AI development workspace for Android: coding agents, a Linux terminal, a code editor with Git,
and your own AI API providers. TealForge is a modified version of
[AntiGem](https://github.com/antigem/antigem) (GPL-3.0-or-later). See [NOTICE.md](NOTICE.md).

**[Download the APK (1.0.1 test build)](https://github.com/exeHorizon423/TealForge/releases/download/tealforge-build-11/TealForge-debug.apk)**
· **[All releases](https://github.com/exeHorizon423/TealForge/releases)**

**Status: test build. It compiles in CI, but it has not yet been run on a phone or emulator.**।

## Install
Download `TealForge-debug.apk` from the newest release, check it against `SHA256SUMS`, and allow
installation from your browser. Android 7.0 or newer.

## Supported architectures

| Android ABI | App and API providers | Termux, terminal, agents | Ubuntu (PRoot) |
|---|---|---|---|
| arm64-v8a | yes | yes | yes |
| armeabi-v7a (32-bit) | yes | no | no |
| x86_64 | not in the CI APK | | |

Redmi 7: the chip is 64-bit, but some custom ROMs run 32-bit Android. The dashboard's
*Runtime status* card shows which one yours is (`arm64-v8a` is needed for Linux).

## Features
- First launch: welcome, then a permission page that asks for storage, microphone, camera,
  notifications, running in the background, display over other apps and installing apps (each can
  be refused), then *Explore the app* or *Install Linux*
- Dashboard: server start/stop/logs ("Running" only when the server answers), agents, APIs,
  environments, terminal, projects, editor, Git, device and tool status
- API providers: OpenAI-compatible, Anthropic-compatible, Gemini and Ollama adapters; presets for
  OpenRouter, Groq and Together AI; model list, connection test, chat. Keys are AES-GCM encrypted
  with an Android Keystore key
- Environments: Termux base; Ubuntu Base 24.04 under PRoot (official image, SHA-256 checked, size
  read from the server); optional XFCE over VNC; rooted chroot (from AntiGem)

## Agents

| Agent | How it is installed (by the inherited installer, inside the Termux environment) |
|---|---|
| Claude Code, Codex CLI, OpenCode, DeepSeek Harness, Antigravity | From the app's agent pages |

These tools do not officially support Android. They run through AntiGem's compatibility layer and
may break when a vendor changes them. Each needs its own sign-in or API key.

## Known limitations
- Nothing has been tested on a device yet.
- Entries under *Models & APIs* are used by the built-in chat there. Coding agents have their own
  provider settings.
- Ubuntu PRoot and XFCE are new code and untested; XFCE needs a separate VNC viewer app.
- AntiGem's companion apps (X11, widgets, Tasker and others) are built for its package name and do
  not work with TealForge.
- No in-app updates. Install newer APKs over the old one.
- `targetSdk` is 28, as Termux-style apps need it to run downloaded programs. Play Store does not
  accept that.
- The new screens are in English only.
- The debug APK is signed with a **public test key** in this repository. Install it only from this
  repository's releases.
- Some texts, artwork and translations inherited from AntiGem may still show the old name.
- Ten unit tests (Codex transcript, one Termux script test) fail in unmodified AntiGem too.

## Build
GitHub Actions (`.github/workflows/build.yml`) builds on every push to `standalone` and publishes a
pre-release. Locally: JDK 21, the Go version in `agy_ide_bridge/go.mod`, Android SDK, then

    git submodule update --init termux-am termux-terminal-emulator
    ./gradlew :app:assembleDebug

A release build needs your own `app/release.jks` and the variables `TF_STORE_PASSWORD`,
`TF_KEY_ALIAS`, `TF_KEY_PASSWORD`, then `./gradlew :app:assembleRelease`. The release variant has
not been built or tested.

## Licence
GPL-3.0-or-later. See **[LICENSE](LICENSE)** and **[NOTICE.md](NOTICE.md)**



<div align="center">

# 📱 Application Preview

**Explore the application interface and experience its features through the screenshots below.**

</div>

---

## 📸 Screenshots

<div align="center">

<table>
  <tr>
    <td align="center" width="50%">
      <h3>Preview 01</h3>
      <p><b>Home Screen</b></p>
      <img src="screenshots/preview-01-home.png" width="100%" alt="Preview 01 - Home Screen"/>
    </td>
    <td align="center" width="50%">
      <h3>Preview 02</h3>
      <p><b>Dashboard</b></p>
      <img src="screenshots/preview-02-dashboard.png" width="100%" alt="Preview 02 - Dashboard"/>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <h3>Preview 03</h3>
      <p><b>Features</b></p>
      <img src="screenshots/preview-03-features.png" width="100%" alt="Preview 03 - Features"/>
    </td>
    <td align="center" width="50%">
      <h3>Preview 04</h3>
      <p><b>Settings</b></p>
      <img src="screenshots/preview-04-settings.png" width="100%" alt="Preview 04 - Settings"/>
    </td>
  </tr>
  <tr>
    <td align="center" colspan="2">
      <h3>Preview 05</h3>
      <p><b>About Application</b></p>
      <img src="screenshots/preview-05-about.png" width="70%" alt="Preview 05 - About Application"/>
    </td>
  </tr>
</table>

</div>

---

<div align="center">

**Thank you for exploring our project!**

</div>

