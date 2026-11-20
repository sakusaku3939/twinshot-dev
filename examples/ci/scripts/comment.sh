#!/bin/sh
# Usage: comment.sh PR MARKER BODY_FILE
# Posts BODY_FILE as a comment on pull request PR, or updates the comment that starts with
# "<!-- MARKER -->", so each run replaces its previous result. Needs GH_TOKEN with pull-requests: write.
set -eu
pr=$1 marker=$2 body=$3
id=$(gh api "repos/$GITHUB_REPOSITORY/issues/$pr/comments" --paginate \
  --jq ".[] | select(.body | startswith(\"<!-- $marker -->\")) | .id" | head -1)
if [ -n "$id" ]; then
  gh api -X PATCH "repos/$GITHUB_REPOSITORY/issues/comments/$id" -F "body=@$body" > /dev/null
else
  gh api "repos/$GITHUB_REPOSITORY/issues/$pr/comments" -F "body=@$body" > /dev/null
fi
