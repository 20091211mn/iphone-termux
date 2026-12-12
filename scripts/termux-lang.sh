#!/bin/sh
f="$HOME/.termux-lang"
cur=$(cat "$f" 2>/dev/null); [ -n "$cur" ] || cur=en
case "$1" in
    ar) echo ar >"$f"; echo "تم تغيير اللغة إلى العربية. افتح جلسة جديدة." ;;
    en) echo en >"$f"; echo "Language set to English. Open a new session." ;;
    "") echo "Current language: $cur"; echo "Usage: termux-lang ar|en" ;;
    *)  echo "Usage: termux-lang ar|en" >&2; exit 1 ;;
esac
