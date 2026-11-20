#!/bin/sh
# Usage: push-dir.sh BRANCH DEST [SRC]
# Replaces DEST on BRANCH with the contents of SRC (DEST is removed when SRC is omitted) and pushes,
# keeping the rest of the branch; BRANCH is created without history if it does not exist. Run inside
# a checkout made by actions/checkout (its credentials push). Prints the SHA of the branch's commit,
# or nothing when there is nothing to remove from a branch that does not exist.
set -eu
branch=$1 dest=$2 src=${3:-}
work=$(mktemp -d)
new="twinshot-new-$$"
cleanup() {
  git worktree remove --force "$work" 2>/dev/null || true
  git branch -D "$new" > /dev/null 2>&1 || true
}
trap cleanup EXIT
attempt=0
while :; do
  attempt=$((attempt + 1))
  cleanup
  # 2 means the branch does not exist; any other failure is an error worth retrying.
  status=0
  git ls-remote --exit-code --heads origin "$branch" > /dev/null || status=$?
  if [ "$status" -eq 0 ]; then
    git fetch --quiet --depth 1 origin "refs/heads/$branch" && git worktree add --quiet --detach "$work" FETCH_HEAD || status=1
  elif [ "$status" -eq 2 ]; then
    [ -z "$src" ] && exit 0
    git worktree add --quiet --detach "$work"
    git -C "$work" switch --quiet --orphan "$new"
  fi
  if [ "$status" -le 2 ]; then
    rm -rf "${work:?}/$dest"
    if [ -n "$src" ]; then
      mkdir -p "$work/$dest"
      cp -R "$src"/. "$work/$dest"/
    fi
    git -C "$work" add -A
    if git -C "$work" diff --cached --quiet; then
      # Nothing changed (an existing branch) or nothing to add (a new one).
      git -C "$work" rev-parse --verify --quiet HEAD || true
      exit 0
    fi
    git -C "$work" -c user.name="github-actions[bot]" -c user.email="41898282+github-actions[bot]@users.noreply.github.com" \
      commit --quiet -m "twinshot: $dest"
    # Another job may have pushed in between: start again from the branch as it is now.
    if git -C "$work" push --quiet origin "HEAD:refs/heads/$branch" 2>/dev/null; then
      git -C "$work" rev-parse HEAD
      exit 0
    fi
  fi
  if [ "$attempt" -ge 5 ]; then
    echo "push-dir.sh: could not update $branch" >&2
    exit 1
  fi
  sleep "$attempt"
done
