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
# iSH: /usr/local/lib/termux-addons.  Termux on Android: $PREFIX/lib/termux-addons.
DIR="${TERMUX_ADDONS_DIR:-${PREFIX:-/usr/local}/lib/termux-addons}"
APPVER_FILE="${TERMUX_APPVER_FILE:-/etc/termux-ios-version}"
TIMEOUT="${TERMUX_ADDONS_TIMEOUT:-4}"

TERMUX_LANG="${TERMUX_LANG:-$(cat "$HOME/.termux-lang" 2>/dev/null)}"
# t KEY  -> message in the current language (printf format; %s args follow)
t() {
    if [ "$TERMUX_LANG" = ar ]; then
        case "$1" in
            offline)  echo "تعذر الاتصال بخادم الإضافات (لا يوجد إنترنت؟)" ;;
            hdr)      echo "الإضافات" ;;
            none)     echo "غير مثبتة" ;;
            inst)     echo "مثبتة v%s" ;;
            upd)      echo "مثبتة v%s، التحديث إلى v%s" ;;
            usage_i)  echo "الاستخدام: termux-addons install <الاسم>" ;;
            nosuch)   echo "لا توجد إضافة بهذا الاسم: %s (جرّب: termux-addons list)" ;;
            done_i)   echo "تم تثبيت %s v%s. افتح جلسة جديدة لاستخدامها." ;;
            dlfail)   echo "فشل التنزيل." ;;
            notinst)  echo "غير مثبتة: %s" ;;
            removed)  echo "تمت إزالة %s." ;;
            updated)  echo "[الإضافات] تم تحديث %s من v%s إلى v%s" ;;
            newadd)   echo "[الإضافات] %s إضافة جديدة متاحة:" ;;
            newapp)   echo "[تحديث] يتوفر إصدار جديد من التطبيق (#%s):" ;;
            uptodate) echo "كل الإضافات محدّثة." ;;
        esac
    else
        case "$1" in
            offline)  echo "Could not reach the add-ons server (offline?)." ;;
            hdr)      echo "Add-ons" ;;
            none)     echo "not installed" ;;
            inst)     echo "installed v%s" ;;
            upd)      echo "installed v%s, update to v%s" ;;
            usage_i)  echo "usage: termux-addons install <name>" ;;
            nosuch)   echo "No such add-on: %s (try: termux-addons list)" ;;
            done_i)   echo "Installed %s v%s. Open a new session to use it." ;;
            dlfail)   echo "Download failed." ;;
            notinst)  echo "Not installed: %s" ;;
            removed)  echo "Removed %s." ;;
            updated)  echo "[add-ons] updated %s v%s -> v%s" ;;
            newadd)   echo "[add-ons] %s new add-on(s) available:" ;;
            newapp)   echo "[update] A new app build (#%s) is available:" ;;
            uptodate) say uptodate ;;
        esac
    fi
}
# say KEY args... : print translated message with printf args
say() { k=$1; shift; fmt=$(t "$k"); printf "$fmt\n" "$@"; }

G='\033[32m'; Y='\033[33m'; C='\033[36m'; R='\033[31m'; D='\033[2m'; N='\033[0m'

fetch() {
    if command -v wget >/dev/null 2>&1; then
        timeout "$TIMEOUT" wget -q -T "$TIMEOUT" -O - "$1" 2>/dev/null
    else
        curl -fsSL --max-time "$TIMEOUT" "$1" 2>/dev/null
    fi
}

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
    if [ -z "$idx" ]; then say offline >&2; return 1; fi
    printf "${C}$(t hdr)${N}\n"
    echo "$idx" | while IFS='|' read -r name ver desc; do
        cur=$(installed_version "$name")
        if [ -z "$cur" ]; then st="${D}$(t none)${N}"
        elif [ "$cur" = "$ver" ]; then st="${G}$(say inst "$cur")${N}"
        else st="${Y}$(say upd "$cur" "$ver")${N}"; fi
        printf "  %-16s %b  ${D}%s${N}\n" "$name" "$st" "$desc"
    done
}

cmd_install() {
    [ -n "$1" ] || { say usage_i >&2; return 1; }
    line=$(index | grep "^$1|") || true
    [ -n "$line" ] || { say nosuch "$1" >&2; return 1; }
    ver=$(echo "$line" | cut -d'|' -f2)
    if install_one "$1" "$ver"; then
        printf "${G}$(say done_i "$1" "$ver")${N}\n"
    else
        printf "${R}$(t dlfail)${N}\n" >&2; return 1
    fi
}

cmd_remove() {
    [ -n "$1" ] && [ -f "$DIR/$1.sh" ] || { say notinst "$1" >&2; return 1; }
    rm -f "$DIR/$1.sh" "$DIR/$1.version"
    say removed "$1"
}

# check_now: the real work (network). Updates installed add-ons, mentions new
# add-ons once, and tells you when a new app build exists. Prints notices.
cmd_check_now() {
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
                    printf "${C}$(say updated "$name" "$cur" "$ver")${N}\n"
                fi
            elif ! grep -qx "$name" "$seen"; then
                echo "$name" >>"$seen"
                newcount=$((newcount + 1))
            fi
        done
        [ "$newcount" -gt 0 ] && printf "${C}$(say newadd "$newcount")${N} ${Y}termux-addons list${N}\n"
    }
    # newer app build?
    cur=$(cat "$APPVER_FILE" 2>/dev/null)
    latest=$(fetch "$API" | grep -o '"tag_name"[^,]*' | head -n1 | grep -o '[0-9][0-9]*')
    if [ -n "$cur" ] && [ -n "$latest" ] && [ "$latest" -gt "$cur" ] 2>/dev/null; then
        printf "${C}$(say newapp "$latest")${N} ${Y}https://github.com/$REPO/releases/latest${N}\n"
    fi
    return 0
}

# check: instant. Shows what the previous background check found, then starts a
# new check in the background (one at a time) so start-up never waits for the network.
cmd_check() {
    [ "${TERMUX_UPDATE_CHECK:-1}" = 0 ] && return 0
    mkdir -p "$DIR" 2>/dev/null
    if [ -s "$DIR/.notice" ]; then cat "$DIR/.notice"; : >"$DIR/.notice"; fi
    if [ -f "$DIR/.lock" ] && kill -0 "$(cat "$DIR/.lock" 2>/dev/null)" 2>/dev/null; then return 0; fi
    self="$0"; case "$self" in */*) ;; *) self=$(command -v "$self") ;; esac
    [ -n "$self" ] || return 0
    ( "$self" _bg >/dev/null 2>&1 & )     # subshell: no job-control chatter in the terminal
    return 0
}

cmd_bg() {
    mkdir -p "$DIR" 2>/dev/null
    echo $$ >"$DIR/.lock"
    cmd_check_now >>"$DIR/.notice" 2>/dev/null
    rm -f "$DIR/.lock"
}

cmd_update() {
    idx=$(index) || true
    [ -n "$idx" ] || { say offline >&2; return 1; }
    n=0
    echo "$idx" | while IFS='|' read -r name ver desc; do
        cur=$(installed_version "$name")
        [ -n "$cur" ] && [ "$cur" != "$ver" ] && install_one "$name" "$ver" && say updated "$name" "$cur" "$ver"
    done
    echo "Add-ons are up to date."
}

case "$1" in
    list|ls)        cmd_list ;;
    install|add)    shift; cmd_install "$@" ;;
    remove|rm)      shift; cmd_remove "$@" ;;
    update|upgrade) cmd_update ;;
    check)          cmd_check ;;
    _bg)            cmd_bg ;;
    *) sed -n '2,10p' "$0" | sed 's/^# \{0,1\}//' ;;
esac
