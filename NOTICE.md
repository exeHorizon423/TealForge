# Attribution and licence

TealForge IDE is a modified version of **AntiGem**
(https://github.com/antigem/antigem), Copyright (C) 2026 Santosh Kurmi and contributors,
licensed under the GNU General Public License, version 3 or any later version.

TealForge is distributed under the same licence (GPL-3.0-or-later, see `LICENSE`). It is not
affiliated with or endorsed by the AntiGem project. Upstream's own README is kept in
`docs/UPSTREAM_README.md`.

## Changes (December 2026)

- New name, package id (`dev.tforge`), icon, splash, default teal theme, ports and chroot folder
- Short first launch; the security quiz and other start-up questions were removed
- Dashboard, custom API provider manager, environment manager, Ubuntu Base under PRoot
- Update check, donation prompt and upstream release/website workflows turned off or removed
- Release signing passwords are read from the environment instead of the source

The corresponding source of every APK built by the workflow is this repository at the commit named
in that release. If you share an APK, share that link with it.

## Third-party parts fetched or bundled

Termux (bootstrap, packages, terminal libraries, TermuxAm), PRoot and Ubuntu Base keep their own
licences. Claude Code, Codex, OpenCode, Antigravity and DeepSeek Harness are not included; each is
installed from its own source and used under its provider's terms. Names belong to their owners.
