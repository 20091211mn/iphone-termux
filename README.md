# Termux iOS

A Termux-style terminal for iPhone: a real Linux command line with packages, git, python and more,
plus the same extras for Termux on Android.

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

## Android (your own build)

Download from [Releases](../../releases) the newest **Android** release: `Termux_arm64-v8a.apk`
(most phones) or `Termux_armeabi-v7a.apk` (older phones, many TVs).

- **Uninstall the original Termux first** (and its plugin apps): this build uses the same package
  name, which Termux packages require, but a different build. Uninstalling deletes its files, so back them up.
- The app checks for a new build when it starts and offers to download it; Android asks you to
  confirm the install. Long-press the terminal > "Check for updates" to check by hand.
- Arabic interface (follows the phone language), add-ons built in (`termux-addons list`),
  `termux-lang ar|en` for terminal messages.
- Signing: builds are signed with the public Termux test key. Only install updates from this repository.

## Build

The GitHub Action [`build-termux.yml`](.github/workflows/build-termux.yml) builds the app,
applies the customisations in [`scripts/`](scripts) and publishes the IPA as a release.

## License

See [NOTICE](NOTICE).

## Termux 2 (Android, beside the official Termux)

A separate app with its own ID, so the official Termux stays as it is. It runs the
same Alpine Linux as the iPhone app (through proot): `pkg`, add-ons, Arabic, and
in-app updates. Download `Termux2_arm64-v8a.apk` from the newest `lite-N` release.
