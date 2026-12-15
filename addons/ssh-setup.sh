# ssh-setup v1: create an SSH key for GitHub and show the public part. Run: ssh-setup
ssh_setup() {
    if ! command -v ssh-keygen >/dev/null 2>&1; then
        if [ -n "$PREFIX" ]; then echo "Run first: pkg install openssh"; else echo "Run first: pkg install openssh-client"; fi
        return 1
    fi
    mkdir -p "$HOME/.ssh" && chmod 700 "$HOME/.ssh"
    if [ ! -f "$HOME/.ssh/id_ed25519" ]; then
        ssh-keygen -q -t ed25519 -N "" -C "termux-ios" -f "$HOME/.ssh/id_ed25519"
    fi
    if [ "$TERMUX_LANG" = ar ]; then
        echo "مفتاحك العام (انسخه كاملاً):"; echo
        cat "$HOME/.ssh/id_ed25519.pub"; echo
        echo "أضفه في GitHub: https://github.com/settings/keys ثم New SSH key."
        echo "للتجربة: ssh -T git@github.com   واستخدم روابط من نوع git@github.com:user/repo.git"
    else
        echo "Your public key (copy all of it):"; echo
        cat "$HOME/.ssh/id_ed25519.pub"; echo
        echo "Add it at https://github.com/settings/keys -> New SSH key."
        echo "Test: ssh -T git@github.com   and use git@github.com:user/repo.git URLs."
    fi
}
alias ssh-setup='ssh_setup'
