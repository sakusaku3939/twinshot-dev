# A Markdown report to keep next to the screen images (README.md in a branch): every differing screen
# with the whole screen image, then its findings, each with the region on both sides. Arguments: $title, $links.
include "common";
[
  "# \($title)", "",
  headline, "",
  "\(platforms) · \($links)", "",
  screen_table, "",
  (differing[] | open_findings as $open | "## \(.name | cell)", "",
    "![\(.name | cell): base, target and differing pixels](\(.name | @uri).png)", "",
    ($open[] | finding_item("."; ""; "")), ""),
  stale_approvals
] | .[]
