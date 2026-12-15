# dev-setup v1: install a common set of developer tools. Run: dev-setup
dev_setup() {
    if [ -n "$PREFIX" ]; then   # Termux on Android
        _pk="git openssh curl vim nano python nodejs"
        _run() { pkg install -y $_pk; }
    else                        # Alpine (Termux iOS)
        _pk="git openssh-client curl vim nano python3 py3-pip nodejs npm bash"
        _run() { apk update && apk add $_pk; }
    fi
    if [ "$TERMUX_LANG" = ar ]; then echo "سيتم تثبيت: $_pk"; printf "متابعة؟ [y/N]: "
    else echo "This will install: $_pk"; printf "Continue? [y/N]: "; fi
    read -r _a
    case "$_a" in y|Y) _run ;; *) echo "Cancelled." ;; esac
    unset _pk _a
}
alias dev-setup='dev_setup'
