# dev-setup v1: install a common set of developer tools. Run: dev-setup
dev_setup() {
    _pk="git openssh-client curl vim nano python3 py3-pip nodejs npm bash"
    if [ "$TERMUX_LANG" = ar ]; then echo "سيتم تثبيت: $_pk"; printf "متابعة؟ [y/N]: "
    else echo "This will install: $_pk"; printf "Continue? [y/N]: "; fi
    read -r _a
    case "$_a" in y|Y) apk update && apk add $_pk ;; *) echo "Cancelled." ;; esac
    unset _pk _a
}
alias dev-setup='dev_setup'
