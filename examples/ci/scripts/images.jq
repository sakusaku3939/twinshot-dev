# Pull request comment with images: each differing screen folds out to its comparison image (base, target,
# differing pixels) and findings. Arguments: $marker, $links, $images (URL of the directory holding <screen>.png).
include "common";
[
  "<!-- \($marker) -->",
  headline, "",
  "\(platforms) · \($links)", "",
  screen_table, "",
  (differing[] | open_findings as $open
    | "<details><summary><b>\(.name | cell)</b>: \($open | length) finding(s)</summary>", "",
      "| base · target · differing pixels |",
      "|:-:|",
      "| <img src=\"\($images)/\(.name | @uri).png?raw=true\" alt=\"\(.name | cell)\" width=\"100%\"> |", "",
      findings_table, "", "</details>", ""),
  stale_approvals
] | .[]
