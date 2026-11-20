#!/bin/sh
# Usage: push-dir.sh BRANCH DEST [SRC]
# Replaces DEST on BRANCH with the contents of SRC (DEST is removed when SRC is omitted) and pushes,
# keeping the rest of the branch; BRANCH is created without history if it does not exist. Run inside
# a checkout made by actions/checkout (its credentials push). Prints the new commit's SHA.
set -eu
branch=$1 dest=$2 src=${3:-}
work=$(mktemp -d)
for attempt in 1 2 3 4 5; do
  git worktree remove --force "$work" 2>/dev/null || rm -rf "$work"
  if git fetch --quiet --depth 1 origin "refs/heads/$branch" 2>/dev/null; then
    git worktree add --quiet --detach "$work" FETCH_HEAD
  else
    git worktree add --quiet --detach "$work"
    git -C "$work" checkout --quiet --orphan twinshot-new
    git -C "$work" rm -rfq --ignore-unmatch .
  fi
  rm -rf "${work:?}/$dest"
  if [ -n "$src" ]; then
    mkdir -p "$work/$dest"
    cp -R "$src"/. "$work/$dest"/
  fi
  git -C "$work" add -A
  if git -C "$work" diff --cached --quiet; then
    git -C "$work" rev-parse HEAD
    exit 0
  fi
  git -C "$work" -c user.name="github-actions[bot]" -c user.email="41898282+github-actions[bot]@users.noreply.github.com" \
    commit --quiet -m "twinshot: $dest"
  # Another job may have pushed in between: fetch again and retry.
  if git -C "$work" push --quiet origin "HEAD:refs/heads/$branch" 2>/dev/null; then
    git -C "$work" rev-parse HEAD
    git worktree remove --force "$work"
    exit 0
  fi
  sleep "$attempt"
done
echo "push-dir.sh: could not push to $branch" >&2
exit 1
