from pathlib import Path

import pytest
from screens import Screen, px, render

from twinshot import approvals
from twinshot.compare import compare
from twinshot.config import Tolerance


def pair(tmp_path: Path, base: Screen, target: Screen):
    a = render(base, tmp_path / "a" / "screen")
    b = render(target.but(platform="ios"), tmp_path / "b" / "screen")
    return a, b


def checks(result) -> set[str]:
    return {f.check for f in result.open_findings}


def both_ways(tmp_path: Path, base: Screen, target: Screen):
    a, b = pair(tmp_path, base, target)
    return compare(a, b, Tolerance()), compare(b, a, Tolerance())


def test_identical_screens_pass(tmp_path):
    for result in both_ways(tmp_path, Screen(), Screen()):
        assert result.passed, result.findings
        assert result.coverage()["compared"] > 0.8


def test_native_control_look_is_not_reported(tmp_path):
    for result in both_ways(tmp_path, Screen(), Screen(switch_style="cupertino")):
        assert result.passed, result.findings


def test_fill_color_change_is_reported(tmp_path):
    for result in both_ways(tmp_path, Screen(), Screen(card_color="#007AFF")):
        assert {"color", "pixels"} <= checks(result)


def test_moved_box_is_reported_once(tmp_path):
    for result in both_ways(tmp_path, Screen(), Screen(icon=(16, 168, 40, 40))):
        assert checks(result) == {"position"}


def test_resized_box_is_reported(tmp_path):
    for result in both_ways(tmp_path, Screen(), Screen(card=(16, 16, 168, 86))):
        assert "size" in checks(result)


def test_whole_content_shift_is_reported(tmp_path):
    for result in both_ways(tmp_path, Screen(), Screen(shift=(0, 8))):
        assert {"position", "text_position", "control_position"} <= checks(result)


def test_corner_radius_change_is_reported(tmp_path):
    for result in both_ways(tmp_path, Screen(), Screen(card_radius=0)):
        assert "shape" in checks(result)


def test_thin_border_is_reported(tmp_path):
    x, y, w, h = Screen().card
    border = lambda d: d.rounded_rectangle(px([x, y, x + w, y + h]), radius=36, outline="#000000", width=3)
    for result in both_ways(tmp_path, Screen(), Screen(extra=[border])):
        assert "pixels" in checks(result)


def test_thin_divider_is_reported(tmp_path):
    divider = lambda d: d.rectangle(px([0, 240, 200, 241]), fill="#000000")
    for result in both_ways(tmp_path, Screen(), Screen(extra=[divider])):
        assert checks(result) & {"pixels", "extra", "missing"}


def test_missing_box_is_reported(tmp_path):
    base_to_target, target_to_base = both_ways(tmp_path, Screen(), Screen(icon=None))
    assert "missing" in checks(base_to_target)
    assert "extra" in checks(target_to_base)


def test_small_drawing_is_reported(tmp_path):
    small = Screen(icon=(16, 160, 4, 4))
    for result in both_ways(tmp_path, small, small.but(icon=None)):
        assert result.open_findings


def test_text_checks(tmp_path):
    a, b = pair(tmp_path, Screen(), Screen(title_color="#D93025"))
    assert "text_color" in checks(compare(a, b, Tolerance()))
    a, b = pair(tmp_path / "2", Screen(), Screen(title="Hallo"))
    assert {"text_missing", "text_extra"} <= checks(compare(a, b, Tolerance()))
    a, b = pair(tmp_path / "3", Screen(), Screen(title_size=20))
    assert "text_size" in checks(compare(a, b, Tolerance()))


def test_button_title_is_masked_but_shape_is_compared(tmp_path):
    button = Screen(button_label="Follow")
    for result in both_ways(tmp_path, button, button):
        assert result.passed, result.findings
    for result in both_ways(tmp_path / "2", button, button.but(card_radius=0)):
        assert "shape" in checks(result)


def test_different_canvas_is_reported(tmp_path):
    a, b = pair(tmp_path, Screen(), Screen(size=(220, 320)))
    assert checks(compare(a, b, Tolerance())) == {"canvas"}


def test_unknown_config_keys_are_rejected(tmp_path):
    path = tmp_path / "twinshot.toml"
    path.write_text("[tolerance]\nnope = 1\n")
    with pytest.raises(ValueError):
        Tolerance.load(path)


def test_approval_applies_until_either_side_changes(tmp_path):
    store = tmp_path / "approvals"
    a, b = pair(tmp_path, Screen(), Screen(card_color="#007AFF"))
    result = compare(a, b, Tolerance())
    approvals.approve(store, [result], "intended", lambda screen, finding: True)

    again = compare(a, b, Tolerance())
    assert approvals.apply(store, [again], Tolerance()) == []
    assert again.passed

    _, changed = pair(tmp_path / "2", Screen(), Screen(card_color="#34A853"))
    changed.name = "screen"
    later = compare(a, changed, Tolerance())
    approvals.apply(store, [later], Tolerance())
    assert not later.passed

    fixed = compare(a, a, Tolerance())
    stale = approvals.apply(store, [fixed], Tolerance())
    assert fixed.passed and stale
