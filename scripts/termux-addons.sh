#!/bin/sh
# termux-addons: small add-ons that update inside the app, no reinstall needed.
# Installed as /usr/bin/termux-addons in the rootfs.
#
#   termux-addons list            show add-ons and their status
#   termux-addons install <name>  install an add-on
#   termux-addons remove <name>   remove an add-on
#   termux-addons update          update installed add-ons now
#   termux-addons check           (runs at every app start) look for updates
#
# Add-ons live in the GitHub repo under addons/ and are plain shell scripts
# that get sourced by the login shell.

REPO="${TERMUX_ADDONS_REPO:-20091211mn/iphone-termux}"
BASE="${TERMUX_ADDONS_BASE:-https://raw.githubusercontent.com/$REPO/main/addons}"
API="${TERMUX_ADDONS_API:-https://api.github.com/repos/$REPO/releases/latest}"
DIR="${TERMUX_ADDONS_DIR:-/usr/local/lib/termux-addons}"
APPVER_FILE="${TERMUX_APPVER_FILE:-/etc/termux-ios-version}"
TIMEOUT="${TERMUX_ADDONS_TIMEOUT:-4}"

G='\033[32m'; Y='\033[33m'; C='\033[36m'; R='\033[31m'; D='\033[2m'; N='\033[0m'

fetch() { timeout "$TIMEOUT" wget -q -T "$TIMEOUT" -O - "$1" 2>/dev/null; }

installed_version() { [ -f "$DIR/$1.version" ] && cat "$DIR/$1.version"; }

# Prints index lines "name|version|description" (comments/blank lines removed).
index() {
    fetch "$BASE/index" | grep -v '^[[:space:]]*#' | grep '|'
}

install_one() {  # name version
    tmp="$DIR/.dl.$$"
    if ! fetch "$BASE/$1.sh" >"$tmp" || [ ! -s "$tmp" ]; then
        rm -f "$tmp"; return 1
    fi
    mv "$tmp" "$DIR/$1.sh" && echo "$2" >"$DIR/$1.version"
}

cmd_list() {
    idx=$(index) || true
    if [ -z "$idx" ]; then echo "Could not reach the add-ons server (offline?)." >&2; return 1; fi
    printf "${C}Add-ons${N}\n"
    echo "$idx" | while IFS='|' read -r name ver desc; do
        cur=$(installed_version "$name")
        if [ -z "$cur" ]; then st="${D}not installed${N}"
        elif [ "$cur" = "$ver" ]; then st="${G}installed v$cur${N}"
        else st="${Y}installed v$cur, update to v$ver${N}"; fi
        printf "  %-16s %b  ${D}%s${N}\n" "$name" "$st" "$desc"
    done
}

cmd_install() {
    [ -n "$1" ] || { echo "usage: termux-addons install <name>" >&2; return 1; }
    line=$(index | grep "^$1|") || true
    [ -n "$line" ] || { echo "No such add-on: $1 (try: termux-addons list)" >&2; return 1; }
    ver=$(echo "$line" | cut -d'|' -f2)
    if install_one "$1" "$ver"; then
        printf "${G}Installed $1 v$ver.${N} Open a new session to use it.\n"
    else
        printf "${R}Download failed.${N}\n" >&2; return 1
    fi
}

cmd_remove() {
    [ -n "$1" ] && [ -f "$DIR/$1.sh" ] || { echo "Not installed: $1" >&2; return 1; }
    rm -f "$DIR/$1.sh" "$DIR/$1.version"
    echo "Removed $1."
}

# check: quiet, safe to run at every start. Updates installed add-ons, mentions
# new add-ons once, and tells you when a new app build exists.
cmd_check() {
    mkdir -p "$DIR" 2>/dev/null
    idx=$(index) || true
    [ -n "$idx" ] || return 0            # offline: say nothing
    seen="$DIR/.seen"; touch "$seen"
    newcount=0
    echo "$idx" | {
        while IFS='|' read -r name ver desc; do
            cur=$(installed_version "$name")
            if [ -n "$cur" ]; then
                if [ "$cur" != "$ver" ] && install_one "$name" "$ver"; then
                    printf "${C}[add-ons]${N} updated ${G}$name${N} v$cur -> v$ver\n"
                fi
            elif ! grep -qx "$name" "$seen"; then
                echo "$name" >>"$seen"
                newcount=$((newcount + 1))
            fi
        done
        [ "$newcount" -gt 0 ] && printf "${C}[add-ons]${N} $newcount new add-on(s) available: ${Y}termux-addons list${N}\n"
    }
    # newer app build?
    cur=$(cat "$APPVER_FILE" 2>/dev/null)
    latest=$(fetch "$API" | grep -o '"tag_name"[^,]*' | head -n1 | grep -o '[0-9][0-9]*')
    if [ -n "$cur" ] && [ -n "$latest" ] && [ "$latest" -gt "$cur" ] 2>/dev/null; then
        printf "${C}[update]${N} A new app build (#$latest) is available: ${Y}https://github.com/$REPO/releases/latest${N}\n"
    fi
    return 0
}

cmd_update() {
    idx=$(index) || true
    [ -n "$idx" ] || { echo "Could not reach the add-ons server (offline?)." >&2; return 1; }
    n=0
    echo "$idx" | while IFS='|' read -r name ver desc; do
        cur=$(installed_version "$name")
        [ -n "$cur" ] && [ "$cur" != "$ver" ] && install_one "$name" "$ver" && printf "updated $name v$cur -> v$ver\n"
    done
    echo "Add-ons are up to date."
}

case "$1" in
    list|ls)        cmd_list ;;
    install|add)    shift; cmd_install "$@" ;;
    remove|rm)      shift; cmd_remove "$@" ;;
    update|upgrade) cmd_update ;;
    check)          cmd_check ;;
    *) sed -n '2,10p' "$0" | sed 's/^# \{0,1\}//' ;;
esac
