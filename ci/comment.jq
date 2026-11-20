# Turns twinshot's report.json into the pull request comment (GitHub Markdown).
# Arguments: $artifact (artifact name, also the comment's marker), $artifact_url, $run_url.

def cell: tostring | gsub("\\|"; "\\|") | gsub("\n"; " ");
def open_findings: [.findings[] | select(.approved != true)];
# The message without the location it starts with (the location has its own column).
def difference: .label as $label | if (.message | startswith($label)) then (.message[($label | length):] | ltrimstr(";") | ltrimstr(" ")) else .message end;
def counts: group_by(.check) | map("\(.[0].check) \(length)") | join(", ");

(.screens | map(select(.passed | not)) | length) as $differing_screens
| ($differing_screens + (.missing_screens | length) + (.extra_screens | length)) as $differing
| ((.screens | length) + (.missing_screens | length) + (.extra_screens | length)) as $total
| (.screens[0].base // "base") as $base
| (.screens[0].target // "target") as $target
| [
    "<!-- twinshot:\($artifact) -->",
    (if $differing == 0
      then "### :white_check_mark: twinshot: all \($total) screen(s) match"
      else "### :warning: twinshot: \($differing) of \($total) screen(s) differ" end),
    "",
    "\($target) compared with \($base) · [report with images](\($artifact_url)) (download, open `report.html`) · [workflow run](\($run_url))",
    "",
    "| | Screen | Open findings | Approved |",
    "|:-:|---|---|--:|",
    (.screens[] | (open_findings) as $open
      | "| \(if .passed then ":white_check_mark:" else ":warning:" end) | \(.name | cell) | \(if ($open | length) == 0 then "none" else "\($open | length) (\($open | counts))" end) | \((.findings | length) - ($open | length)) |"),
    (.missing_screens[] | "| :x: | \(cell) | not in the target | |"),
    (.extra_screens[] | "| :x: | \(cell) | only in the target | |"),
    "",
    (.screens[] | select(.passed | not) | (open_findings) as $open
      # Short lists start unfolded.
      | "<details\(if ($open | length) <= 15 then " open" else "" end)><summary><b>\(.name | cell)</b>: \($open | length) finding(s)</summary>",
        "",
        "| Check | Where | Difference |",
        "|---|---|---|",
        # Colors in backticks: GitHub shows a swatch next to them.
        ($open[:50][] | "| `\(.check)` | \(.label | cell) | \(difference | cell | gsub("(?<c>#[0-9A-F]{6})"; "`\(.c)`")) |"),
        (if ($open | length) > 50 then "", "… and \(($open | length) - 50) more in the report." else empty end),
        (if (.notes | length) > 0 then "", "<sub>Notes: \(.notes | map(cell) | join(" · "))</sub>" else empty end),
        "",
        "</details>",
        ""),
    (if (.stale_approvals | length) > 0
      then "Approvals no longer used: " + (.stale_approvals | map("\(.screen) `\(.check)` \(.label | cell)") | join(", "))
      else empty end)
  ]
| .[]
