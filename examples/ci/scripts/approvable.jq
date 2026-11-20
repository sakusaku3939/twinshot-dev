# Pull request comment whose findings can be approved by ticking them (see twinshot-approve.yml): the
# result, the screens, and for each differing screen the whole screen image and its open findings as a
# checklist, each with the region on both sides (findings/<id>.png).
# Arguments: $marker, $links, $run (id of the workflow run whose captures were compared), $images (URL of the
# report directory pushed to a branch).
include "common";
[
  "<!-- \($marker) -->",
  "<!-- twinshot-run: \($run) -->",
  headline, "",
  "\(platforms) · \($links)", "",
  screen_table, "",
  (differing[] | open_findings as $open
    | "<details\(if ($open | length) <= 15 then " open" else "" end)><summary><b>\(.name | cell)</b>: \($open | length) finding(s)</summary>", "",
      image_table($images), "",
      "#### Check to approve",
      "<sub>Approves it as an intended difference and commits it to this branch. Write access required.</sub>", "",
      ($open[:50][] | finding_item($images; "[ ] "; "?raw=true")),
      (if ($open | length) > 50 then "- … and \(($open | length) - 50) more in the report (approve them with the command line)" else empty end),
      "", "</details>", ""),
  stale_approvals
] | .[]
