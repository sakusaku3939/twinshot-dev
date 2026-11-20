# A Markdown report to keep next to the screen images (README.md in a branch): every differing screen
# with its comparison image and findings. Arguments: $title (first line), $links.
include "common";
[
  "# \($title)", "",
  headline, "",
  "\(platforms) · \($links)", "",
  screen_table, "",
  (differing[] | "## \(.name | cell)", "", "![\(.name | cell): base, target and differing pixels](\(.name | @uri).png)", "", findings_table, ""),
  stale_approvals
] | .[]
