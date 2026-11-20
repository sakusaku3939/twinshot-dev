# Pull request comment with images: each differing screen folds out to the whole screen image, then its
# findings, each shown with the region on both sides (findings/<id>.png).
# Arguments: $marker, $links, $images (URL of the report directory pushed to a branch).
include "common";
[
  "<!-- \($marker) -->",
  headline, "",
  "\(platforms) · \($links)", "",
  screen_table, "",
  (differing[] | open_findings as $open
    | "<details\(if ($open | length) <= 15 then " open" else "" end)><summary><b>\(.name | cell)</b>: \($open | length) finding(s)</summary>", "",
      image_table($images), "",
      ($open[:50][] | finding_item($images; ""; "?raw=true")),
      (if ($open | length) > 50 then "- … and \(($open | length) - 50) more in the report." else empty end),
      "", "</details>", ""),
  stale_approvals
] | .[]
