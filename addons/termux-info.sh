# termux-info v2: system summary (like Termux's termux-info). Run: termux-info
# (Termux on Android already has its own termux-info, so this only defines one on iOS.)
if [ -z "$PREFIX" ]; then
termux_info() {
    echo "Termux iOS build:  $(cat /etc/termux-ios-version 2>/dev/null || echo unknown)"
    echo "Alpine Linux:      $(cat /etc/alpine-release 2>/dev/null || echo unknown)"
    echo "Kernel:            $(uname -sr)"
    echo "Architecture:      $(uname -m)"
    echo "Language:          ${TERMUX_LANG:-en}"
    echo "Shell:             $0"
    _d="${PREFIX:-/usr/local}/lib/termux-addons"
    echo "Add-ons installed: $(ls "$_d"/*.sh 2>/dev/null | sed 's|.*/||; s|\.sh$||' | tr '\n' ' ')"
    unset _d
}
alias termux-info='termux_info'
fi
