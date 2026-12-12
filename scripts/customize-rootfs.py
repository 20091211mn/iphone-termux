#!/usr/bin/env python3
"""Make the bundled Alpine rootfs feel like Termux.

Usage: customize-rootfs.py <root.tar.gz> [build-number]   (rewritten in place)

Replaces /etc/motd and adds /etc/profile.d/termux.sh, /usr/bin/pkg,
/usr/bin/termux-addons and /etc/termux-ios-version (the app build number).
Every other entry is copied unchanged (owner, mode, symlinks preserved).
"""
import io
import sys
import tarfile
import tempfile
import os

MOTD = """\
Welcome to Termux

Docs:       https://termux.dev/docs
Community:  https://termux.dev/community

Working with packages:

 - Search:  pkg search <query>
 - Install: pkg install <package>
 - Upgrade: pkg upgrade

(Termux iOS: Alpine Linux running inside the app, so 'pkg' is a thin wrapper
 over 'apk'.)

"""

PROFILE = r"""# Termux-like shell environment
export TERM=xterm-256color
export PS1='\w $ '
export EDITOR=vi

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
usage() {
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
    install|i|add)            exec apk add "$@" ;;
    uninstall|remove|rm|del)  exec apk del "$@" ;;
    reinstall)                exec apk fix --reinstall "$@" ;;
    update|up)                exec apk update ;;
    upgrade|full-upgrade)     apk update && exec apk upgrade "$@" ;;
    search|s)                 exec apk search -v "$@" ;;
    list-all)                 exec apk search -v ;;
    list-installed)           exec apk info -v ;;
    show|info)                exec apk info -a "$@" ;;
    files)                    exec apk info -L "$@" ;;
    ""|help|-h|--help)        usage ;;
    *) echo "pkg: unknown command '$cmd'" >&2; usage >&2; exit 1 ;;
esac
"""

HERE = os.path.dirname(os.path.abspath(__file__))


def main(path, build=None):
    ADD = {
        "./etc/motd": (MOTD, 0o644),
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
