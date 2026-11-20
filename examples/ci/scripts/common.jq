# Shared pieces for turning twinshot's report.json into GitHub Markdown.

def cell: tostring | gsub("\\|"; "\\|") | gsub("\n"; " ");
def open_findings: [.findings[] | select(.approved != true)];
# The message without the location it starts with (the location has its own column).
def difference: .label as $label
  | if (.message | startswith($label)) then (.message[($label | length):] | ltrimstr(";") | ltrimstr(" ")) else .message end;
def counts: group_by(.check) | map("\(.[0].check) \(length)") | join(", ");
def differing: [.screens[] | select(.passed | not)];

# "### <icon> twinshot: ..." for the whole run.
def headline:
  ((differing | length) + (.missing_screens | length) + (.extra_screens | length)) as $differing
  | ((.screens | length) + (.missing_screens | length) + (.extra_screens | length)) as $total
  | if $differing == 0 then "### :white_check_mark: twinshot: all \($total) screen(s) match"
    else "### :warning: twinshot: \($differing) of \($total) screen(s) differ" end;

# One row per screen: result, open findings by check, approved findings.
def screen_table:
  "| | Screen | Open findings | Approved |",
  "|:-:|---|---|--:|",
  (.screens[] | open_findings as $open
    | "| \(if .passed then ":white_check_mark:" else ":warning:" end) | \(.name | cell) | \(if ($open | length) == 0 then "none" else "\($open | length) (\($open | counts))" end) | \((.findings | length) - ($open | length)) |"),
  (.missing_screens[] | "| :x: | \(cell) | not in the target | |"),
  (.extra_screens[] | "| :x: | \(cell) | only in the target | |");

# The open findings of one screen (at most 50); colors in backticks get a swatch on GitHub.
def findings_table:
  open_findings as $open
  | "| Check | Where | Difference |",
    "|---|---|---|",
    ($open[:50][] | "| `\(.check)` | \(.label | cell) | \(difference | cell | gsub("(?<c>#[0-9A-F]{6})"; "`\(.c)`")) |"),
    (if ($open | length) > 50 then "", "… and \(($open | length) - 50) more in the report." else empty end);

# A screen's comparison image (base, target, differing pixels) in a one-cell table; $images is the URL of
# the directory holding <screen>.png in a branch.
def image_table($images):
  "| base · target · differing pixels |",
  "|:-:|",
  "| <img src=\"\($images)/\(.name | @uri).png?raw=true\" alt=\"\(.name | cell)\" width=\"100%\"> |";

# One open finding as a Markdown list item: the check, where, and how it differs, with its image (the
# region on both sides, findings/<id>.png in the report) underneath. $box is "" or "[ ] " (a checkbox);
# $query follows the image URL ("?raw=true" for images shown from a branch in comments, "" in Markdown files).
def finding_item($images; $box; $query):
  "- \($box)`\(.check)` \(.label) — \(difference | gsub("(?<c>#[0-9A-F]{6})"; "`\(.c)`"))\(if $box != "" then " <!-- twinshot-finding: \(.id) -->" else "" end)",
  (if (.base != null or .target != null) then "  <br><img src=\"\($images)/findings/\(.id).png\($query)\" alt=\"\(.check)\">" else empty end);

# The whole screen image, folded away (the findings come first).
def whole_screen($images):
  "<details><summary>Whole screen</summary>", "", image_table($images), "", "</details>";

def stale_approvals:
  if (.stale_approvals | length) > 0
  then "", "Approvals no longer used: " + (.stale_approvals | map("\(.screen) `\(.check)` \(.label | cell)") | join(", "))
  else empty end;

def platforms: "\(.screens[0].target // "target") compared with \(.screens[0].base // "base")";
