# Shared pieces for turning twinshot's report.json into GitHub Markdown.

def cell: tostring | gsub("\\|"; "\\|") | gsub("\n"; " ");
def open_findings: [.findings[] | select(.approved != true)];
# Unchecked notes not approved: parts of the screen that were not compared.
def open_unchecked: [.notes[] | select(.kind == "unchecked" and .approved != true)];
# The message without the location it starts with (the location has its own column).
def difference: .label as $label
  | if (.message | startswith($label)) then (.message[($label | length):] | ltrimstr(";") | ltrimstr(" ")) else .message end;
def counts: group_by(.check) | map("\(.[0].check) \(length)") | join(", ");
# Screens that did not pass: they differ ("fail"), or part of them was not compared ("unverified").
def differing: [.screens[] | select(.status != "pass")];
def status_icon: {pass: ":white_check_mark:", fail: ":warning:", unverified: ":grey_question:"}[.status];
# "<n> finding(s)", with ", <m> not compared" when unchecked notes are open.
def open_counts: "\(open_findings | length) finding(s)\(open_unchecked | length | if . > 0 then ", \(.) not compared" else "" end)";

# "### <icon> twinshot: ..." for the whole run. A screen with parts not compared is never counted as matching.
def headline:
  (([.screens[] | select(.status == "fail")] | length) + (.missing_screens | length) + (.extra_screens | length)) as $failing
  | ([.screens[] | select(.status == "unverified")] | length) as $unverified
  | ((.screens | length) + (.missing_screens | length) + (.extra_screens | length)) as $total
  | if $failing > 0 then "### :warning: twinshot: \($failing) of \($total) screen(s) differ\(if $unverified > 0 then ", \($unverified) not fully compared" else "" end)"
    elif $unverified > 0 then "### :grey_question: twinshot: \($unverified) of \($total) screen(s) not fully compared"
    else "### :white_check_mark: twinshot: all \($total) screen(s) match" end;

# One row per screen: result, open findings by check, unchecked notes not approved, approved findings and notes.
def screen_table:
  "| | Screen | Open findings | Not compared | Approved |",
  "|:-:|---|---|--:|--:|",
  (.screens[] | open_findings as $open | open_unchecked as $unchecked
    | "| \(status_icon) | \(.name | cell) | \(if ($open | length) == 0 then "none" else "\($open | length) (\($open | counts))" end) | \($unchecked | length) | \([.findings[], .notes[] | select(.approved == true)] | length) |"),
  (.missing_screens[] | "| :x: | \(cell) | not in the target | | |"),
  (.extra_screens[] | "| :x: | \(cell) | only in the target | | |");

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

# One unchecked note (a part of the screen that was not compared) as a Markdown list item; $box as in finding_item.
def unchecked_item($box):
  "- \($box)`unchecked` \(.message | gsub("\n"; " "))\(if $box != "" then " <!-- twinshot-finding: \(.id) -->" else "" end)";

def stale_approvals:
  if (.stale_approvals | length) > 0
  then "", "Approvals no longer used: " + (.stale_approvals | map("\(.screen) `\(.check)` \(.label | cell)") | join(", "))
  else empty end;

def platforms: "\(.screens[0].target // "target") compared with \(.screens[0].base // "base")";
