# git-prompt v1: show the current git branch in the prompt, e.g. "~/proj (main) $"
__git_branch() {
    b=$(git symbolic-ref --short HEAD 2>/dev/null) && printf ' (%s)' "$b"
}
export PS1='\w$(__git_branch) $ '
