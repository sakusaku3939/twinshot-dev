# Pull request comment: the result, the screens, and each differing screen's findings in a folded table.
# Arguments: $marker, $links (Markdown shown under the headline).
include "common";
[
  "<!-- \($marker) -->",
  headline, "",
  "\(platforms) · \($links)", "",
  screen_table, "",
  (differing[] | open_findings as $open
    | "<details\(if ($open | length) <= 15 then " open" else "" end)><summary><b>\(.name | cell)</b>: \($open | length) finding(s)</summary>",
      "", findings_table, "", "</details>", ""),
  stale_approvals
] | .[]
