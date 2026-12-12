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

# Termux look: dark palette (Termux default colours), Menlo (DejaVu Sans Mono's relative), size 13.
python3 - <<'PY'
# --- Theme.m: add a "Termux" theme in front of "Default" -------------------
p = "app/Theme.m"
s = open(p).read()
anchor = '        defaultThemes = @[\n            [[self alloc] initWithName:@"Default"'
assert anchor in s, "Theme.m anchor not found - iSH source changed"
termux = '''        defaultThemes = @[
            [[self alloc] initWithName:@"Termux"
                               palette:[[Palette alloc] initWithForegroundColor:@"#ffffff"
                                                                backgroundColor:@"#000000"
                                                                    cursorColor:@"#ffffff"
                                                          colorPaletteOverrides:@[
                                @"#000000", @"#cd0000", @"#00cd00", @"#cdcd00",
                                @"#6495ed", @"#cd00cd", @"#00cdcd", @"#e5e5e5",
                                @"#7f7f7f", @"#ff0000", @"#00ff00", @"#ffff00",
                                @"#5c5cff", @"#ff00ff", @"#00ffff", @"#ffffff",
                            ]]
                            appearance:ThemeAppearance.alwaysDark],
            [[self alloc] initWithName:@"Default"'''
open(p, "w").write(s.replace(anchor, termux, 1))

# --- UserPreferences.m: defaults --------------------------------------------
p = "app/UserPreferences.m"
s = open(p).read()
for old, new in [
    ('kPreferenceThemeKey: @"Default",', 'kPreferenceThemeKey: @"Termux",'),
    ('kPreferenceFontFamilyKey: kSystemMonospacedFontName,', 'kPreferenceFontFamilyKey: @"Menlo",'),
    ('kPreferenceFontSizeKey: @(12),', 'kPreferenceFontSizeKey: @(13),'),
]:
    assert s.count(old) == 1, "UserPreferences.m: %r not found exactly once" % old
    s = s.replace(old, new)
open(p, "w").write(s)
PY

# Termux-style extra keys row (/ - | ~ HOME END PGUP PGDN) inside the web terminal.
python3 - <<'PY'
p = "app/terminal/term.js"
s = open(p).read()
anchor = """term.io.sendString = term.io.onVTKeyStroke = (data) => {
    native.sendInput(data);
};"""
assert anchor in s, "term.js anchor not found - iSH source changed"
s = s.replace(anchor, anchor + "\ninstallExtraKeys(native, term);", 1)
s = open("../branding/xkeys.js").read() + "\n" + s
open(p, "w").write(s)

p = "app/terminal/term.css"
c = open(p).read()
old = "top: 0; bottom: 0;"
assert old in c, "term.css anchor not found"
open(p, "w").write(c.replace(old, "top: 0; bottom: 40px;", 1))
PY
