# Built-in extras: language, add-ons and their background update check.
TERMUX_LANG="$(cat "$HOME/.termux-lang" 2>/dev/null)"
if [ -z "$TERMUX_LANG" ]; then
    case "$(getprop persist.sys.locale 2>/dev/null)" in
        ar*) TERMUX_LANG=ar ;;
        *)   TERMUX_LANG=en ;;
    esac
fi
export TERMUX_LANG
case $- in
    *i*)
        termux-addons check
        for _f in "$PREFIX"/lib/termux-addons/*.sh; do [ -r "$_f" ] && . "$_f"; done
        unset _f
        ;;
esac
