# A Markdown report to keep next to the screen images (README.md in a branch): every screen that did not
# pass with the whole screen image, then its parts not compared (unchecked notes) and findings, each finding
# with the region on both sides. Arguments: $title, $links.
include "common";
[
  "# \($title)", "",
  headline, "",
  "\(platforms) · \($links)", "",
  screen_table, "",
  (differing[] | open_findings as $open | "## \(.name | cell)", "",
    "![\(.name | cell): base, target and differing pixels](\(.name | @uri).png)", "",
    (open_unchecked[] | unchecked_item("")),
    ($open[] | finding_item("."; ""; "")), ""),
  stale_approvals
] | .[]
