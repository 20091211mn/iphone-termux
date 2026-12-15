# Termux iOS

A Termux-style terminal for iPhone, built on [iSH](https://github.com/ish-app/ish) (GPLv3):
a real Alpine Linux running inside the app. Plus a small layer that makes it feel like Termux,
and the same layer for Termux on Android.

## iPhone

Download `TermuxiOS.ipa` from [Releases](../../releases) and install it with AltStore / Sideloadly
(the IPA is unsigned; they sign it with your Apple ID).

- Termux look: black terminal with Termux colours, Menlo font, `~ $` prompt, Termux welcome text
- `pkg install|uninstall|update|upgrade|search|show|files` (wrapper over `apk`)
  - refreshes the package list by itself when it is older than a day
  - knows Termux/Debian names: `pkg install python node ssh` -> `python3 nodejs openssh-client`
  - suggests close names when a package does not exist
- Extra keys row: `/ - | ~ HOME END PGUP PGDN` (ESC, TAB, CTRL, arrows are in the native bar)
- `termux-setup-storage`: pick a folder from the Files app, available as `~/storage/shared`
- **Settings** (iPhone Settings > Termux): language (English / العربية) and update check on/off

## Add-ons (update inside the app, no reinstall)

```
termux-addons list
termux-addons install git-setup
```

| add-on | what it does |
|---|---|
| `git-prompt` | shows the git branch in the prompt |
| `quick-aliases` | `gs ga gc gp gl` |
| `git-setup` | guided git name/email, optional saved login |
| `ssh-setup` | creates an SSH key for GitHub |
| `dev-setup` | installs git, python, node, vim, ... |
| `termux-info` | system summary |

At every start the app checks GitHub **in the background** (start-up never waits): installed add-ons
update themselves, new add-ons and new app builds are announced at the next start.
Add-ons live in [`addons/`](addons); pushing a change there reaches every device, no build needed.
Note: add-ons are shell scripts that run with your terminal's rights, so protect this repository's account.

## Android (Sony Xperia, Sony Android TV, any Android)

Android has the real Termux, so there is nothing to port. Install Termux from F-Droid or
[GitHub releases](https://github.com/termux/termux-app/releases) (arm64-v8a `.apk`; not the Play Store
version), open it and run:

```
curl -fsSL https://raw.githubusercontent.com/20091211mn/iphone-termux/main/android/install.sh | sh
```

This adds the same add-ons, the background update check and `termux-lang ar|en`.
It changes nothing else (it only adds a block to `~/.bashrc`).

## Why not a direct port of Termux?

Termux is an Android app (Java + Android Linux binaries, GPLv3). iOS forbids running arbitrary
downloaded executables, so Termux packages cannot run on iOS. iSH emulates x86 Linux inside the app,
which is the closest that iOS allows. It is slower than a real Termux.

## Build

The GitHub Action [`build-termux.yml`](.github/workflows/build-termux.yml) fetches iSH, applies
[`scripts/patch-ish.sh`](scripts/patch-ish.sh) (theme, font, settings, extra keys), customises the
bundled root filesystem ([`scripts/customize-rootfs.py`](scripts/customize-rootfs.py)) and publishes
the IPA as a release.
