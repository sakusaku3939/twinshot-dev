# A Markdown report to keep next to the screen images (README.md in a branch): every differing screen
# with its findings, each with the region on both sides, and the whole screen image. Arguments: $title, $links.
include "common";
[
  "# \($title)", "",
  headline, "",
  "\(platforms) · \($links)", "",
  screen_table, "",
  (differing[] | open_findings as $open | "## \(.name | cell)", "",
    ($open[] | finding_item("."; ""; "")), "",
    "### Whole screen", "", "![\(.name | cell): base, target and differing pixels](\(.name | @uri).png)", ""),
  stale_approvals
] | .[]
