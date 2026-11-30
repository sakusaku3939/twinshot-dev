# Pull request comment with images: each screen that did not pass folds out to the whole screen image, then
# its parts not compared (unchecked notes) and findings, each finding shown with the region on both sides
# (findings/<id>.png).
# Arguments: $marker, $links, $images (URL of the report directory pushed to a branch).
include "common";
[
  "<!-- \($marker) -->",
  headline, "",
  "\(platforms) · \($links)", "",
  screen_table, "",
  (differing[] | open_findings as $open
    | "<details\(if ($open | length) <= 15 then " open" else "" end)><summary><b>\(.name | cell)</b>: \(open_counts)</summary>", "",
      image_table($images), "",
      (open_unchecked[] | unchecked_item("")),
      ($open[:50][] | finding_item($images; ""; "?raw=true")),
      (if ($open | length) > 50 then "- … and \(($open | length) - 50) more in the report." else empty end),
      "", "</details>", ""),
  stale_approvals
] | .[]
