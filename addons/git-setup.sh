# git-setup v1: guided git identity + optional saved login. Run: git-setup
git_setup() {
    command -v git >/dev/null 2>&1 || { echo "git not found. Run: pkg install git"; return 1; }
    if [ "$TERMUX_LANG" = ar ]; then
        q1="الاسم: "; q2="البريد (يُفضّل بريد noreply الخاص بـ GitHub): "
        q3="حفظ اسم المستخدم والتوكن بعد أول دخول؟ (النص يُحفظ بلا تشفير داخل التطبيق) [y/N]: "
        ok="تم الإعداد."; hint="عند أول push أدخل اسم المستخدم ثم التوكن (Personal Access Token) بدل كلمة المرور."
    else
        q1="Name: "; q2="Email (a GitHub noreply address is best): "
        q3="Save username/token after first login? (stored as plain text in the app) [y/N]: "
        ok="Done."; hint="On the first push enter your username, then a Personal Access Token as the password."
    fi
    printf "%s" "$q1"; read -r _n
    printf "%s" "$q2"; read -r _e
    [ -n "$_n" ] && git config --global user.name "$_n"
    [ -n "$_e" ] && git config --global user.email "$_e"
    printf "%s" "$q3"; read -r _s
    case "$_s" in y|Y) git config --global credential.helper store ;; esac
    git config --global init.defaultBranch main
    echo "$ok"; echo "$hint"
    unset _n _e _s q1 q2 q3 ok hint
}
alias git-setup='git_setup'
