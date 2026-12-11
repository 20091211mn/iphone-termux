# Termux iOS

A Termux-inspired terminal app for iPhone, written in Swift/SwiftUI.

- Terminal emulation: [SwiftTerm](https://github.com/migueldeicaza/SwiftTerm) (MIT)
- Termux-style extra keys row (ESC, TAB, CTRL, arrows, `- / | ~ .`)
- Built-in shell with `ls cd pwd cat echo mkdir touch rm cp mv ...`, history (up/down) and tab completion
- `~` is the app's Documents folder

## Why not a direct port of Termux?

Termux is an Android app (Java + Android Linux binaries, GPLv3). iOS forbids running
arbitrary downloaded executables (no fork/exec), so Termux packages cannot run on iOS.
This project re-creates the experience natively instead of copying Termux code.

## Build

The GitHub Action (`.github/workflows/build.yml`) builds an unsigned `.ipa` on every push
(see the Actions tab -> latest run -> Artifacts). Install it on an iPhone with
AltStore / Sideloadly / TrollStore.

Locally on a Mac:

```
brew install xcodegen
xcodegen generate
open TermuxiOS.xcodeproj
```

## Roadmap

- SSH client (connect to a server/PC)
- Linux emulation layer (iSH-style) for `apk`, python, git
- Multiple sessions / tabs, themes, font size
