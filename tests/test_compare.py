from pathlib import Path

import pytest
from screens import Screen, px, render

from twinshot import approvals
from twinshot.compare import compare
from twinshot.config import Tolerance
from twinshot.model import Rect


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
    screen = Screen()
    for result in both_ways(tmp_path, screen, screen):
        assert result.passed, result.findings
        assert result.coverage()["compared"] > 0.8


def test_native_control_look_is_not_reported(tmp_path):
    for result in both_ways(tmp_path, Screen(), Screen(switch_style="cupertino")):
        assert result.passed, result.findings


def test_fill_color_change_is_reported_with_both_colors(tmp_path):
    for result in both_ways(tmp_path, Screen(), Screen(card_color="#007AFF")):
        (finding,) = result.open_findings
        assert finding.check == "pixels"
        assert {finding.details["base_color"], finding.details["target_color"]} == {"#1A73E8", "#007AFF"}


def test_vertically_moved_shape_is_reported_as_spacing(tmp_path):
    base_to_target, target_to_base = both_ways(tmp_path, Screen(), Screen(icon=(16, 168, 40, 40)))
    assert [f.details["shift"] for f in base_to_target.open_findings if f.check == "spacing"] == [8.0]
    assert [f.details["shift"] for f in target_to_base.open_findings if f.check == "spacing"] == [-8.0]


def test_horizontally_moved_shape_is_reported_with_its_movement(tmp_path):
    base_to_target, _ = both_ways(tmp_path, Screen(), Screen(icon=(24, 160, 40, 40)))
    assert [f.details.get("moved") for f in base_to_target.open_findings if f.check == "pixels"] == [[8, 0]]


def test_taller_shape_is_reported_as_spacing(tmp_path):
    for result in both_ways(tmp_path, Screen(), Screen(card=(16, 16, 168, 86))):
        assert "spacing" in checks(result)


def test_wider_shape_is_reported(tmp_path):
    for result in both_ways(tmp_path, Screen(), Screen(card=(16, 16, 174, 80))):
        assert "pixels" in checks(result)


def test_whole_content_shift_is_reported_once(tmp_path):
    base_to_target, target_to_base = both_ways(tmp_path, Screen(), Screen(shift=(0, 8)))
    assert [(f.check, f.details.get("shift")) for f in base_to_target.open_findings] == [("spacing", 8.0)]
    assert [(f.check, f.details.get("shift")) for f in target_to_base.open_findings] == [("spacing", -8.0)]


def test_corner_radius_change_is_reported(tmp_path):
    for result in both_ways(tmp_path, Screen(), Screen(card_radius=0)):
        assert "pixels" in checks(result)


def test_thin_border_is_reported(tmp_path):
    x, y, w, h = Screen().card
    border = lambda d: d.rounded_rectangle(px([x, y, x + w, y + h]), radius=36, outline="#000000", width=3)
    for result in both_ways(tmp_path, Screen(), Screen(extra=[border])):
        assert "pixels" in checks(result)


def test_thin_divider_is_reported(tmp_path):
    divider = lambda d: d.rectangle(px([0, 240, 200, 241]), fill="#000000")
    for result in both_ways(tmp_path, Screen(), Screen(extra=[divider])):
        assert "pixels" in checks(result)


def test_missing_shape_is_reported(tmp_path):
    for result in both_ways(tmp_path, Screen(), Screen(icon=None)):
        assert "pixels" in checks(result)


def test_small_drawing_is_reported(tmp_path):
    small = Screen(icon=(16, 160, 4, 4))
    for result in both_ways(tmp_path, small, small.but(icon=None)):
        assert "pixels" in checks(result)


def test_text_checks(tmp_path):
    base = Screen()
    a, b = pair(tmp_path, base, base.but(title_color="#D93025"))
    assert "text_color" in checks(compare(a, b, Tolerance()))
    a, b = pair(tmp_path / "2", base, base.but(title_size=22))
    assert "text_size" in checks(compare(a, b, Tolerance()))
    a, b = pair(tmp_path / "3", base, base.but(title_at=(22, 110)))
    assert "text_position" in checks(compare(a, b, Tolerance()))


def test_text_only_on_one_side_is_reported(tmp_path):
    base = Screen()
    base_to_target, target_to_base = both_ways(tmp_path, base, base.but(title=""))
    assert "text_missing" in checks(base_to_target)
    assert "text_extra" in checks(target_to_base)


def test_button_title_is_masked_but_shape_is_compared(tmp_path):
    button = Screen(button_label="Follow")
    for result in both_ways(tmp_path, button, button):
        assert result.passed, result.findings
    for result in both_ways(tmp_path / "2", button, button.but(card_radius=0)):
        assert "pixels" in checks(result)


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
    approvals.approve(store, [compare(a, b, Tolerance())], "intended", lambda screen, finding: True)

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


def test_approval_does_not_hide_a_new_difference_elsewhere(tmp_path):
    store = tmp_path / "approvals"
    a, b = pair(tmp_path, Screen(), Screen(icon_color="#188038"))
    approvals.approve(store, [compare(a, b, Tolerance())], "intended", lambda screen, finding: True)

    x, y, _, _ = Screen().card
    dot = lambda d: d.rectangle(px([x + 120, y + 30, x + 124, y + 34]), fill="#FFFFFF")
    _, more = pair(tmp_path / "2", Screen(), Screen(icon_color="#188038", extra=[dot]))
    more.name = "screen"
    result = compare(a, more, Tolerance())
    approvals.apply(store, [result], Tolerance())
    assert len(result.open_findings) == 1
    assert result.open_findings[0].check == "pixels"


def _stack(tmp_path: Path, name: str, gaps: list[int], columns: bool = False):
    """Bars stacked with the given gaps (in pixels at 3x); optionally a second
    column on the right whose bars do not move."""
    from PIL import Image, ImageDraw

    from twinshot.model import Capture

    image = Image.new("RGB", (600, 960), "#F4F5FA")
    draw = ImageDraw.Draw(image)
    y = 30
    for gap in gaps:
        draw.rectangle([30, y, 280 if columns else 570, y + 60], fill="#1A73E8")
        y += 60 + gap
    if columns:
        for i in range(len(gaps)):
            draw.rectangle([320, 30 + i * 90, 570, 90 + i * 90], fill="#E8710A")
    directory = tmp_path / name / "screen"
    directory.mkdir(parents=True)
    image.save(directory / "screenshot.png")
    Capture("screen", "synthetic", 3, (200, 320), directory / "screenshot.png").save(directory)
    return Capture.load(directory)


@pytest.mark.parametrize("extra", [1, 3], ids=["third-dp", "one-dp"])
def test_gradual_drift_fails_and_is_reported_once(tmp_path, extra):
    # Every bar is followed by a little more space: each step is too small
    # to report, but they add up down the screen.
    a = _stack(tmp_path, "a", [30] * 9)
    b = _stack(tmp_path, "b", [30 + extra] * 9)
    for result, sign in ((compare(a, b, Tolerance()), 1), (compare(b, a, Tolerance()), -1)):
        (finding,) = result.open_findings
        assert finding.check == "spacing" and finding.details["gradual"]
        assert finding.details["shift"] * sign > 1.0


def test_extra_space_is_reported_once_where_it_is(tmp_path):
    a = _stack(tmp_path, "a", [30] * 9)
    b = _stack(tmp_path, "b", [30, 30, 30, 42, 30, 30, 30, 30, 30])
    findings = compare(a, b, Tolerance()).open_findings
    assert [(f.check, f.details["shift"]) for f in findings] == [("spacing", 4.0)]
    assert 110 <= findings[0].base.y <= 130


def test_one_column_drifting_alone_is_not_hidden(tmp_path):
    a = _stack(tmp_path, "a", [30] * 9, columns=True)
    b = _stack(tmp_path, "b", [33] * 9, columns=True)
    assert not compare(a, b, Tolerance()).passed


def _chevron(x, y, w, h, width=2):
    return lambda d: d.line(px([x, y, x + w / 2, y + h, x + w, y]), fill="#4B30ED", width=width * 3)


@pytest.mark.parametrize("larger", [False, True], ids=["same-icon", "icon-drawn-larger"])
def test_small_icon_drawn_larger_is_reported(tmp_path, larger):
    # Each differing sliver of a 14dp icon drawn a size larger is below
    # min_cluster_area; together they are a large share of the icon.
    base = Screen(extra=[_chevron(150, 250, 14, 7)])
    target = Screen(extra=[_chevron(147, 248, 20, 10)] if larger else [_chevron(150, 250, 14, 7)])
    for result in both_ways(tmp_path, base, target):
        shares = [f.details.get("shape_share") for f in result.open_findings]
        if larger:
            assert shares and shares[0] >= 0.05
        else:
            assert result.passed, [f.message for f in result.findings]


def test_text_one_and_a_half_dp_off_is_reported(tmp_path):
    a, b = pair(tmp_path, Screen(), Screen(title_at=(17.5, 110)))
    assert "text_position" in checks(compare(a, b, Tolerance()))


def test_findings_are_named_after_app_components(tmp_path):
    from twinshot.model import Component

    a, b = pair(tmp_path, Screen(), Screen(card_color="#007AFF"))
    a.components = [
        Component("ProfileCard", "Profile.kt:40", Rect(16, 16, 168, 80), ["ProfileScreen"]),
        Component("Box", "Profile.kt:44", Rect(16, 16, 168, 80), ["ProfileScreen", "ProfileCard"]),
        Component("ProfileScreen", "Profile.kt:20", Rect(0, 0, 200, 320)),
    ]
    (finding,) = compare(a, b, Tolerance()).open_findings
    assert "in Box (Profile.kt:44) in ProfileScreen > ProfileCard" in finding.message


def test_reworded_text_of_the_same_size_is_reported(tmp_path):
    # "Hallo" takes the same space as "Hello": size and position match.
    base = Screen()
    for result in both_ways(tmp_path, base, base.but(title="Hallo")):
        assert checks(result) == {"text_content"}, [f.message for f in result.findings]


def test_text_that_does_not_stand_out_is_noted(tmp_path):
    faint = Screen(title_color="#E3E4E8")
    for result in both_ways(tmp_path, faint, faint):
        assert result.passed
        assert any("not checked" in note for note in result.notes), result.notes


@pytest.mark.parametrize("expected,actual", [("ばなな", "ぱなな"), ("土曜日", "士曜日"), ("128", "123")])
def test_small_wording_changes_are_checked_without_glyph_inference(tmp_path, expected, actual):
    # Identical pixels isolate string checking from the style and pixel tests.
    a, b = pair(tmp_path, Screen(), Screen())
    a.elements[0].text, b.elements[0].text = expected, actual
    for result, values in ((compare(a, b, Tolerance()), (expected, actual)), (compare(b, a, Tolerance()), (actual, expected))):
        (finding,) = result.open_findings
        assert finding.check == "text_content"
        assert (finding.details["expected"], finding.details["actual"]) == values


def test_faint_wording_changes_and_deletion_are_not_skipped(tmp_path):
    faint = Screen(title_color="#E3E4E8")
    for i, title in enumerate(("Hallo", "")):
        for result in both_ways(tmp_path / str(i), faint, faint.but(title=title)):
            assert "text_content" in checks(result)


def test_repeated_words_are_paired_by_location(tmp_path):
    screen = Screen(title="Hello", button_label="Hello")
    for result in both_ways(tmp_path, screen, screen.but(button_label="Hallo")):
        content = [f for f in result.open_findings if f.check == "text_content"]
        assert len(content) == 1
        assert content[0].base.y < 96  # Button, not the identical title below it.


def test_different_text_view_decomposition_preserves_wording(tmp_path):
    from twinshot.model import Element

    a, b = pair(tmp_path, Screen(), Screen())
    original = b.elements.pop(0)
    x, y, w, h = original.frame.to_list()
    b.elements.extend([
        Element("text", Rect(x, y, w / 2, h), "He"),
        Element("text", Rect(x + w / 2, y, w / 2, h), "llo"),
    ])
    assert compare(a, b, Tolerance()).passed
    assert compare(b, a, Tolerance()).passed


def test_target_component_name_is_preferred(tmp_path):
    from twinshot.model import Component

    a, b = pair(tmp_path, Screen(), Screen(card_color="#007AFF"))
    a.components = [Component("AndroidCard", "Card.kt:10", Rect(16, 16, 168, 80))]
    b.components = [Component("IOSCard", "", Rect(16, 16, 168, 80))]
    (finding,) = compare(a, b, Tolerance()).open_findings
    assert "in IOSCard" in finding.message
    assert "()" not in finding.message


def test_capture_requires_text_strings_and_current_schema(tmp_path):
    import json
    from twinshot.model import Capture, Element

    with pytest.raises(ValueError, match="must include a string"):
        Element.from_dict({"kind": "text", "frame": [0, 0, 10, 10]})
    a, _ = pair(tmp_path, Screen(), Screen())
    path = a.screenshot.parent / "capture.json"
    data = json.loads(path.read_text())
    data["schema"] = "twinshot/capture@3"
    path.write_text(json.dumps(data))
    with pytest.raises(ValueError, match="unsupported schema"):
        Capture.load(path)


def _gradient_with_circle(green_shift: int, diameter: int):
    def paint(d):
        for x in range(200 * 3):
            t = x / (200 * 3)
            color = (round(0x70 + (0x86 - 0x70) * t), round(0x57 + (0xF7 - 0x57) * t) + green_shift, 0xF5)
            d.line([x, 210 * 3, x, 310 * 3], fill=color)
        cx, cy, r = 100, 260, diameter / 2
        d.ellipse(px([cx - r, cy - r, cx + r, cy + r]), fill="#5559AC")

    return paint


def test_shape_drawn_smaller_over_a_faintly_different_gradient_is_named(tmp_path):
    # The gradient's faint difference covers the whole band; the circle's
    # edge must still come out as its own finding with both sizes.
    base = Screen(extra=[_gradient_with_circle(0, 48)])
    a, b = pair(tmp_path, base, base.but(extra=[_gradient_with_circle(4, 36)]))
    shapes = [f.details["shape"] for f in compare(a, b, Tolerance()).open_findings if "shape" in f.details]
    assert len(shapes) == 1, shapes
    assert shapes[0]["base"][2:] == [48, 48] and shapes[0]["target"][2:] == [36, 36]


def test_covered_text_is_left_out_and_noted(tmp_path):
    from twinshot.model import Element

    # Text the semantics tree has under the card (a swipe action) but the
    # screen does not show.
    a, b = pair(tmp_path, Screen(), Screen())
    a.elements.append(Element("text", Rect(100, 40, 60, 20), "Remove Item"))
    for result in (compare(a, b, Tolerance()), compare(b, a, Tolerance())):
        assert result.passed, [f.message for f in result.findings]
        assert any("'Remove Item'" in note and "covered" in note for note in result.notes), result.notes


def test_text_cut_off_at_the_screen_edge_is_compared_where_it_is_drawn(tmp_path):
    from twinshot.model import Element

    # Android clips the frame to the screen; iOS reports the full frame.
    a, b = pair(tmp_path, Screen(), Screen())
    a.elements.append(Element("text", Rect(16, 310, 60, 10), "Edge"))
    b.elements.append(Element("text", Rect(16, 310, 60, 25), "Edge"))
    for result in (compare(a, b, Tolerance()), compare(b, a, Tolerance())):
        assert "text_content" not in checks(result), [f.message for f in result.findings]


def test_wide_shape_drawn_narrower_is_named(tmp_path):
    # A 120dp button reaches well past the area that differs (its right end):
    # the shape is still measured whole.
    def button(width):
        return lambda d: d.rounded_rectangle(px([16, 230, 16 + width, 270]), radius=8 * 3, fill="#1A73E8")

    a, b = pair(tmp_path, Screen(extra=[button(120)]), Screen(extra=[button(100)]))
    shapes = [f.details["shape"] for f in compare(a, b, Tolerance()).open_findings if "shape" in f.details]
    assert shapes == [{"base": [16, 230, 120, 40], "target": [16, 230, 100, 40]}], shapes
