<p align="center"><img src="docs/tealforge-logo.png" width="112" alt="TealForge logo"></p>

# TealForge IDE

An AI development workspace for Android: coding agents, a Linux terminal, a code editor with Git,
and your own AI API providers. TealForge is a modified version of
[AntiGem](https://github.com/antigem/antigem) (GPL-3.0-or-later). See [NOTICE.md](NOTICE.md).

**[Download the APK (1.0.0 test build)](https://github.com/exeHorizon423/antigem/releases/download/tealforge-build-3/TealForge-debug.apk)**
· [All releases](https://github.com/exeHorizon423/antigem/releases)

**Status: test build. It compiles in CI, but it has not yet been run on a phone or emulator.**

## বাংলায় পরিচিতি

TealForge হলো Android ফোনের জন্য একটা AI ডেভেলপমেন্ট অ্যাপ। এতে আছে:

- নিজের API key দিয়ে AI মডেলের সাথে চ্যাট (লিনাক্স ছাড়াই)
- কোডিং এজেন্ট, টার্মিনাল, কোড এডিটর আর Git (লিনাক্স ইনস্টল করার পর)
- Ubuntu (root ছাড়া PRoot, বা rooted ফোনে chroot)

**ইনস্টল করবেন যেভাবে**

1. ওপরের **Download the APK** লিঙ্কে চাপুন (প্রায় ৭৯ MB)।
2. খোলার সময় Android অনুমতি চাইলে "Install unknown apps" চালু করুন।
3. প্রথমবার খুললে অ্যাপ সব পারমিশন চাইবে: স্টোরেজ, মাইক্রোফোন, ক্যামেরা, নোটিফিকেশন, ব্যাকগ্রাউন্ডে চলা,
   অন্য অ্যাপের ওপরে দেখানো আর APK ইনস্টল। Xiaomi ফোনে সেটিংস থেকে **Autostart**-ও চালু করুন।
4. **Explore the app** বেছে নিলে কোনো লিনাক্স ডাউনলোড হবে না।
5. লিনাক্স লাগলে ড্যাশবোর্ডের **Environments** থেকে ইনস্টল করুন।

> এটা টেস্ট বিল্ড। এখনো কোনো ফোনে চালিয়ে দেখা হয়নি।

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
GPL-3.0-or-later. See [LICENSE](LICENSE) and [NOTICE.md](NOTICE.md).
