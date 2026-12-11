#!/bin/bash
# Rebrand the iSH sources as "Termux iOS". Run from the iSH checkout root.
set -euo pipefail

# Unique bundle id (sideloading tools re-sign anyway)
sed -i.bak 's/^ROOT_BUNDLE_IDENTIFIER = .*/ROOT_BUNDLE_IDENTIFIER = com.example.termuxios/' app/iSH.xcconfig

# Home-screen name
sed -i.bak 's|<key>CFBundleName</key>|<key>CFBundleDisplayName</key><string>Termux</string><key>CFBundleName</key>|' app/Info.plist

# Termux icon (generated from termux-app/art/ic_launcher2.png, opaque for iOS)
cp ../branding/AppIcon/*.png app/Assets.xcassets/AppIcon.appiconset/

# Sideloading with a free Apple account strips the App Group entitlement, which makes
# ContainerURL() return nil and the app quit on launch. Fall back to Application Support.
python3 - <<'PY'
p = "app/AppGroup.m"
s = open(p).read()
old = """NSURL *ContainerURL(void) {
    NSString *appGroup = CurrentAppGroups()[0];
    return [NSFileManager.defaultManager containerURLForSecurityApplicationGroupIdentifier:appGroup];
}"""
new = """NSURL *ContainerURL(void) {
    NSString *appGroup = CurrentAppGroups().firstObject;
    NSURL *url = nil;
    if (appGroup != nil)
        url = [NSFileManager.defaultManager containerURLForSecurityApplicationGroupIdentifier:appGroup];
    if (url == nil) {
        url = [NSFileManager.defaultManager URLsForDirectory:NSApplicationSupportDirectory
                                                    inDomains:NSUserDomainMask].firstObject;
        [NSFileManager.defaultManager createDirectoryAtURL:url
                               withIntermediateDirectories:YES
                                                attributes:nil
                                                     error:nil];
    }
    return url;
}"""
assert old in s, "ContainerURL block not found - iSH source changed"
open(p, "w").write(s.replace(old, new))
PY
