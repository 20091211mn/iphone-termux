#!/bin/bash
# Rebrand the iSH sources as "Termux iOS". Run from the iSH checkout root.
set -euo pipefail

# Unique bundle id (sideloading tools re-sign anyway)
sed -i.bak 's/^ROOT_BUNDLE_IDENTIFIER = .*/ROOT_BUNDLE_IDENTIFIER = com.example.termuxios/' app/iSH.xcconfig

# Home-screen name
sed -i.bak 's|<key>CFBundleName</key>|<key>CFBundleDisplayName</key><string>Termux</string><key>CFBundleName</key>|' app/Info.plist

# Termux icon (generated from termux-app/art/ic_launcher2.png, opaque for iOS)
cp ../branding/AppIcon/*.png app/Assets.xcassets/AppIcon.appiconset/
