#!/usr/bin/env python3
"""Make the bundled Alpine rootfs feel like Termux.

Usage: customize-rootfs.py <root.tar.gz> [build-number]   (rewritten in place)

Empties /etc/motd and adds the Termux welcome files (en/ar), /etc/profile.d/termux.sh, /usr/bin/pkg,
/usr/bin/termux-addons and /etc/termux-ios-version (the app build number).
Every other entry is copied unchanged (owner, mode, symlinks preserved).
"""
import io
import sys
import tarfile
import tempfile
import os

MOTD_EN = """\
Welcome to Termux

Docs:       https://termux.dev/docs
Community:  https://termux.dev/community

Working with packages:

 - Search:  pkg search <query>
 - Install: pkg install <package>
 - Upgrade: pkg upgrade

Storage:  termux-setup-storage      Add-ons: termux-addons list
Language: iPhone Settings > Termux  (العربية)

(Termux iOS: Alpine Linux running inside the app, so 'pkg' is a thin wrapper
 over 'apk'.)

"""

MOTD_AR = """\
مرحباً بك في Termux

التوثيق:    https://termux.dev/docs
المجتمع:   https://termux.dev/community

العمل مع الحزم:

 - بحث:    pkg search <نص>
 - تثبيت:  pkg install <الحزمة>
 - ترقية:  pkg upgrade

التخزين: termux-setup-storage       الإضافات: termux-addons list
اللغة:   إعدادات الآيفون ← Termux  (English)

(Termux iOS: نظام Alpine Linux يعمل داخل التطبيق، لذا أمر pkg غلاف بسيط
 فوق apk.)

"""

PROFILE = r"""# Termux-like shell environment
export TERM=xterm-256color
export PS1='\w $ '
export EDITOR=vi

# Language comes from the app's Settings (iPhone Settings > Termux > Language)
[ -n "$TERMUX_LANG" ] || TERMUX_LANG="$(cat "$HOME/.termux-lang" 2>/dev/null)"
[ -n "$TERMUX_LANG" ] || TERMUX_LANG=en
export TERMUX_LANG
export HISTFILE="$HOME/.ash_history" HISTSIZE=5000
cat "/etc/termux-motd.$TERMUX_LANG" 2>/dev/null

alias ls='ls --color=auto'
alias ll='ls -l'
alias la='ls -a'
alias l='ls -lah'
alias grep='grep --color=auto'
alias ..='cd ..'

# Add-ons: look for updates at every start, then load the installed add-ons.
[ -x /usr/bin/termux-addons ] && termux-addons check
for _f in /usr/local/lib/termux-addons/*.sh; do
    [ -r "$_f" ] && . "$_f"
done
unset _f
"""

PKG = r"""#!/bin/sh
# Minimal Termux-style 'pkg' wrapper around Alpine's apk.
TERMUX_LANG="${TERMUX_LANG:-$(cat "$HOME/.termux-lang" 2>/dev/null)}"
usage() {
    if [ "$TERMUX_LANG" = ar ]; then
        cat <<'EOT'
الاستخدام: pkg الأمر [المعاملات]

الأوامر:
  install <حزم>     تثبيت حزمة أو أكثر
  uninstall <حزم>   حذف حزمة أو أكثر
  reinstall <حزم>   إعادة تثبيت
  update            تحديث قائمة الحزم
  upgrade           تحديث القائمة وترقية الحزم المثبتة
  search <نص>       بحث عن حزم
  list-all          عرض كل الحزم المتاحة
  list-installed    عرض الحزم المثبتة
  show <حزمة>       عرض تفاصيل حزمة
  files <حزمة>      عرض ملفات حزمة مثبتة
EOT
        return
    fi
    cat <<'EOT'
Usage: pkg command [arguments]

Commands:
  install <packages>     Install package(s)
  uninstall <packages>   Remove package(s)
  reinstall <packages>   Reinstall package(s)
  update                 Refresh the package index
  upgrade                Update the index and upgrade installed packages
  search <query>         Search for packages
  list-all               List all available packages
  list-installed         List installed packages
  show <package>         Show details of a package
  files <package>        List the files of an installed package
EOT
}

STAMP="$HOME/.termux-pkg-stamp"
say() { if [ "$TERMUX_LANG" = ar ]; then echo "$2"; else echo "$1"; fi; }

# Refresh the package list automatically when it is older than a day.
ensure_index() {
    if [ -f "$STAMP" ] && [ -z "$(find "$STAMP" -mmin +1440 2>/dev/null)" ]; then return 0; fi
    say "[pkg] Refreshing the package list..." "[pkg] جارٍ تحديث قائمة الحزم..."
    apk update >/dev/null 2>&1 && touch "$STAMP"
}

# Names people know from Termux/Debian -> their Alpine names.
map_name() {
    case "$1" in
        python) echo python3 ;;
        pip|pip3|python-pip) echo py3-pip ;;
        node) echo nodejs ;;
        ssh) echo openssh-client ;;
        golang) echo go ;;
        build-essential) echo build-base ;;
        *) echo "$1" ;;
    esac
}

do_install() {
    ensure_index
    out=""
    for p in "$@"; do
        case "$p" in
            -*) out="$out $p" ;;
            *)  m=$(map_name "$p")
                [ "$m" != "$p" ] && say "[pkg] '$p' is called '$m' on Alpine" "[pkg] اسم '$p' في Alpine هو '$m'"
                out="$out $m" ;;
        esac
    done
    set -- $out
    apk add "$@" && return 0
    for p in "$@"; do
        case "$p" in -*) continue ;; esac
        if [ -z "$(apk search -q -e "$p" 2>/dev/null)" ]; then
            s=$(apk search -q "$p" 2>/dev/null | head -n 5 | tr '\n' ' ')
            [ -n "$s" ] && say "Did you mean: $s" "هل تقصد: $s"
        fi
    done
    return 1
}

cmd="$1"
[ $# -gt 0 ] && shift

# apk never prompts, so Termux's -y / --yes flags are simply dropped.
args=""
for a in "$@"; do
    case "$a" in
        -y|--yes) ;;
        *) args="$args $a" ;;
    esac
done
set -- $args

case "$cmd" in
    install|i|add)            do_install "$@" ;;
    uninstall|remove|rm|del)  exec apk del "$@" ;;
    reinstall)                exec apk fix --reinstall "$@" ;;
    update|up)                apk update && touch "$STAMP" ;;
    upgrade|full-upgrade)     apk update && touch "$STAMP" && apk upgrade "$@" ;;
    search|s)                 exec apk search -v "$@" ;;
    list-all)                 exec apk search -v ;;
    list-installed)           exec apk info -v ;;
    show|info)                exec apk info -a "$@" ;;
    files)                    exec apk info -L "$@" ;;
    ""|help|-h|--help)        usage ;;
    *) echo "pkg: unknown command '$cmd'" >&2; usage >&2; exit 1 ;;
esac
"""


STORAGE = r"""#!/bin/sh
# Termux-style storage access: pick a folder from the iPhone's Files app.
# It is mounted at /mnt/storage and linked as ~/storage/shared.
L="${TERMUX_LANG:-$(cat "$HOME/.termux-lang" 2>/dev/null)}"
if [ "$L" = ar ]; then
    M1="اختر مجلداً من نافذة الملفات..."; M2="تم. المجلد متاح في ~/storage/shared"; M3="فشل الربط."
else
    M1="Pick a folder in the Files window..."; M2="Done. Your folder is at ~/storage/shared"; M3="Mounting failed."
fi
mkdir -p /mnt/storage "$HOME/storage"
echo "$M1"
if mount -t ios . /mnt/storage; then
    ln -sfn /mnt/storage "$HOME/storage/shared"
    echo "$M2"
else
    echo "$M3" >&2; exit 1
fi
"""

HERE = os.path.dirname(os.path.abspath(__file__))


def main(path, build=None):
    ADD = {
        "./etc/motd": ("", 0o644),  # the profile prints /etc/termux-motd.<lang> instead
        "./etc/termux-motd.en": (MOTD_EN, 0o644),
        "./etc/termux-motd.ar": (MOTD_AR, 0o644),
        "./usr/bin/termux-setup-storage": (STORAGE, 0o755),
        "./etc/profile.d/termux.sh": (PROFILE, 0o644),
        "./usr/bin/pkg": (PKG, 0o755),
        "./usr/bin/termux-addons": (open(os.path.join(HERE, "termux-addons.sh")).read(), 0o755),
    }
    if build:
        ADD["./etc/termux-ios-version"] = (str(build) + "\n", 0o644)
    fd, tmp = tempfile.mkstemp(suffix=".tar.gz", dir=os.path.dirname(os.path.abspath(path)))
    os.close(fd)
    seen = set()
    with tarfile.open(path, "r:gz") as src, tarfile.open(tmp, "w:gz", format=tarfile.GNU_FORMAT) as dst:
        for m in src:
            if m.name in ADD:
                continue  # replaced below
            data = src.extractfile(m) if m.isfile() else None
            dst.addfile(m, data)
            seen.add(m.name)
        for name, (text, mode) in ADD.items():
            raw = text.encode()
            ti = tarfile.TarInfo(name)
            ti.size = len(raw)
            ti.mode = mode
            ti.uid = ti.gid = 0
            ti.uname = ti.gname = "root"
            ti.mtime = 0
            dst.addfile(ti, io.BytesIO(raw))
    os.replace(tmp, path)
    print("customized", path)


if __name__ == "__main__":
    if len(sys.argv) not in (2, 3):
        sys.exit(__doc__)
    main(*sys.argv[1:])
