# Short pull request comment: the result and the screens, for when the details are published elsewhere.
# Arguments: $marker, $links.
include "common";
["<!-- \($marker) -->", headline, "", "\(platforms) · \($links)", "", screen_table, stale_approvals] | .[]
