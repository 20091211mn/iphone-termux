#!/bin/sh
# Termux extras for Android (Sony Xperia, Sony Android TV, any Android phone).
#
# 1. Install the original Termux from F-Droid or from
#    https://github.com/termux/termux-app/releases  (pick the arm64-v8a .apk;
#    the Google Play version is outdated and does not work well).
# 2. Open Termux and run:
#       curl -fsSL https://raw.githubusercontent.com/20091211mn/iphone-termux/main/android/install.sh | sh
#
# It adds: add-ons that update themselves, a background update check at every
# start, and an Arabic/English switch. It does not replace anything of Termux.
set -e

if [ -z "$PREFIX" ] || [ ! -d "$PREFIX/bin" ]; then
    echo "This must be run inside Termux on Android." >&2
    exit 1
fi

REPO="${TERMUX_ADDONS_REPO:-20091211mn/iphone-termux}"
RAW="${TERMUX_ADDONS_RAW:-https://raw.githubusercontent.com/$REPO/main}"

command -v curl >/dev/null 2>&1 || pkg install -y curl

for f in termux-addons termux-lang; do
    curl -fsSL "$RAW/scripts/$f.sh" -o "$PREFIX/bin/$f.tmp"
    [ -s "$PREFIX/bin/$f.tmp" ] || { echo "Download of $f failed." >&2; rm -f "$PREFIX/bin/$f.tmp"; exit 1; }
    mv "$PREFIX/bin/$f.tmp" "$PREFIX/bin/$f"
    chmod +x "$PREFIX/bin/$f"
    command -v termux-fix-shebang >/dev/null 2>&1 && termux-fix-shebang "$PREFIX/bin/$f"
done

mkdir -p "$PREFIX/lib/termux-addons"

# Start-up hook (added once to ~/.bashrc).
RC="$HOME/.bashrc"
MARK="# >>> termux-extras >>>"
if ! grep -qF "$MARK" "$RC" 2>/dev/null; then
    cat >>"$RC" <<'EOF'

# >>> termux-extras >>>
[ -n "$TERMUX_LANG" ] || TERMUX_LANG="$(cat "$HOME/.termux-lang" 2>/dev/null)"
[ -n "$TERMUX_LANG" ] || TERMUX_LANG=en
export TERMUX_LANG
termux-addons check
for _f in "$PREFIX"/lib/termux-addons/*.sh; do [ -r "$_f" ] && . "$_f"; done
unset _f
# <<< termux-extras <<<
EOF
fi

echo
echo "Done. Open a new Termux session, then try:"
echo "    termux-addons list           (see the add-ons)"
echo "    termux-addons install git-setup"
echo "    termux-lang ar               (Arabic messages; 'termux-lang en' to go back)"
