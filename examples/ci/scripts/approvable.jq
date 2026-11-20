# Pull request comment whose findings can be approved by ticking them (see twinshot-approve.yml): the
# result, the screens, and each differing screen's open findings as a checklist.
# Arguments: $marker, $links, $run (id of the workflow run whose captures were compared), $images (URL of the
# directory holding <screen>.png in a branch).
include "common";
[
  "<!-- \($marker) -->",
  "<!-- twinshot-run: \($run) -->",
  headline, "",
  "\(platforms) · \($links)", "",
  screen_table, "",
  (if (differing | length) > 0 then "Tick a finding to approve it as an intended difference (people with write access; the approval is committed to this branch)." , "" else empty end),
  (differing[] | open_findings as $open
    | "<details\(if ($open | length) <= 15 then " open" else "" end)><summary><b>\(.name | cell)</b>: \($open | length) finding(s)</summary>", "",
      image_table($images), "",
      ($open[:50][] | "- [ ] `\(.check)` \(.label) — \(difference | gsub("(?<c>#[0-9A-F]{6})"; "`\(.c)`")) <!-- twinshot-finding: \(.id) -->"),
      (if ($open | length) > 50 then "- … and \(($open | length) - 50) more in the report (approve them with the command line)" else empty end),
      "", "</details>", ""),
  stale_approvals
] | .[]
