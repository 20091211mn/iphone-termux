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

# Settings: Language + update-check switch in iPhone Settings > Termux (Settings.bundle),
# handed to the shell as TERMUX_LANG / TERMUX_UPDATE_CHECK at session start.
python3 - <<'PY'
import plistlib
p = "app/Settings.bundle/Root.plist"
d = plistlib.load(open(p, "rb"))
new = [
    {"Type": "PSGroupSpecifier", "Title": "Termux",
     "FooterText": "Applies to the next session: close the app completely and open it again. "
                   "تُطبَّق في الجلسة التالية: أغلق التطبيق بالكامل ثم افتحه."},
    {"Type": "PSMultiValueSpecifier", "Title": "Language / اللغة", "Key": "termuxLanguage",
     "DefaultValue": "en", "Titles": ["English", "العربية"], "Values": ["en", "ar"]},
    {"Type": "PSGroupSpecifier",
     "FooterText": "Looks on GitHub for new add-ons and app builds each time the app opens (in the background)."},
    {"Type": "PSToggleSwitchSpecifier", "Title": "Check for updates", "Key": "termuxUpdateCheck",
     "DefaultValue": True},
]
d["PreferenceSpecifiers"] = new + d["PreferenceSpecifiers"]
plistlib.dump(d, open(p, "wb"))

p = "app/TerminalViewController.m"
s = open(p).read()
old = '    const char *envp = "TERM=xterm-256color\\0";\n'
assert s.count(old) == 1, "TerminalViewController.m envp anchor not found exactly once"
new = '''    // envp is a run of NUL-terminated strings ended by an empty string.
    NSUserDefaults *termuxDefaults = NSUserDefaults.standardUserDefaults;
    BOOL termuxArabic = [[termuxDefaults stringForKey:@"termuxLanguage"] isEqualToString:@"ar"];
    BOOL termuxCheck = [termuxDefaults objectForKey:@"termuxUpdateCheck"] == nil ||
                       [termuxDefaults boolForKey:@"termuxUpdateCheck"];
    const char *termuxVars[] = {
        "TERM=xterm-256color",
        termuxArabic ? "TERMUX_LANG=ar" : "TERMUX_LANG=en",
        termuxCheck ? "TERMUX_UPDATE_CHECK=1" : "TERMUX_UPDATE_CHECK=0",
    };
    char envp[128] = {0};
    size_t termuxEnvLen = 0;
    for (size_t i = 0; i < sizeof(termuxVars) / sizeof(termuxVars[0]); i++) {
        size_t n = strlen(termuxVars[i]) + 1;
        memcpy(envp + termuxEnvLen, termuxVars[i], n);
        termuxEnvLen += n;
    }
'''
open(p, "w").write(s.replace(old, new, 1))
PY

# User-visible text: say "Termux" everywhere the user can see a name, and point the
# About screen's links at this project. (License files and the in-app licence
# screen are left untouched on purpose.)
python3 - <<'PY'
REPO = "https://github.com/20091211mn/iphone-termux"

def sub(path, pairs, required=True):
    s = open(path, encoding="utf-8").read()
    for old, new in pairs:
        n = s.count(old)
        if n == 0:
            if required:
                raise SystemExit("not found in %s: %r" % (path, old))
            continue
        s = s.replace(old, new)
    open(path, "w", encoding="utf-8").write(s)

sub("app/Info.plist", [("Programs running in iSH will", "Programs running in Termux will")])
sub("app/FileProvider/Info.plist", [("<string>iSH</string>", "<string>Termux</string>")])
sub("app/Icons/Icons.plist", [
    ("<string>iSH: Reworked</string>", "<string>Reworked</string>"),
    ("<string>iOS iSH Free Ios Terminal</string>", "<string>Terminal</string>"),
    ("<string>iSH:~# dark</string>", "<string>~# dark</string>"),
], required=False)
sub("app/Base.lproj/About.storyboard", [
    ('text="iSH on GitHub"', 'text="Source code"'),
    ('text="iSH on the Fediverse"', 'text="Releases"'),
    ('text="iSH Discord Server"', 'text="Add-ons"'),
    ("when iSH is in the foreground", "when Termux is in the foreground"),
    ('text="iSH unknown (Build unknown)"', 'text="Termux"'),
], required=False)
sub("app/AboutViewController.m", [
    ('@"iSH %@ (Build %@)"', '@"Termux %@ (Build %@)"'),
    ('@"mailto:tblodt@icloud.com?subject=Feedback%20for%20iSH"', '@"%s/issues"' % REPO),
    ('@"https://github.com/ish-app/ish"', '@"%s"' % REPO),
    ('@"https://publ.ish.app/ish"', '@"%s/releases"' % REPO),
    ('@"https://discord.gg/HFAXj44"', '@"%s/tree/main/addons"' % REPO),
    ("is not managed by iSH.", "is not managed by Termux."),
])
sub("app/AppDelegate.m", [
    ("Install iSH’s built-in APK?", "Install Termux’s built-in APK?"),
    ("iSH now includes the APK", "Termux now includes the APK"),
], required=False)
sub("app/ThemesViewController.m", [
    ("in the iSH documents directory", "in the Termux documents directory"),
    ("within iSH by", "within Termux by"),
], required=False)
sub("app/CurrentRoot.m", [
    ("managed by iSH.", "managed by Termux."),
    ("exists, iSH uses", "exists, Termux uses"),
], required=False)
PY
