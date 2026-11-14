from pathlib import Path

import pytest
from screens import Screen, render

from twinshot.compare import compare
from twinshot.config import Config
from twinshot.model import Node, Rect


def run(tmp_path: Path, base: Screen, target: Screen, config: Config | None = None):
    a = render(base, tmp_path / "base")
    b = render(target.but(platform="ios"), tmp_path / "target")
    return compare(a, b, config or Config())


def checks(result) -> set[tuple[str, str]]:
    return {(f.element, f.check) for f in result.findings}


def test_identical_screens_pass(tmp_path):
    result = run(tmp_path, Screen(), Screen())
    assert result.passed, result.findings
    assert result.coverage()["compared"] > 0.5


def test_font_rendering_differences_are_not_reported(tmp_path):
    result = run(tmp_path, Screen(), Screen(title_font_size=19))
    assert result.passed, result.findings


def test_native_control_look_is_not_reported(tmp_path):
    result = run(tmp_path, Screen(), Screen(switch_style="cupertino"))
    assert result.passed, result.findings


def test_system_bar_is_ignored(tmp_path):
    result = run(tmp_path, Screen(), Screen(status_bar="#FFFFFF"))
    assert result.passed, result.findings


def test_color_change_is_reported_on_the_element(tmp_path):
    result = run(tmp_path, Screen(), Screen(card_color="#007AFF"))
    assert checks(result) == {("card", "pixels")}


def test_moved_element_is_reported_once(tmp_path):
    result = run(tmp_path, Screen(), Screen(icon=(16, 198, 40, 40)))
    assert checks(result) == {("icon", "position")}
    (finding,) = result.findings
    assert finding.details["delta"] == [0, 8]


def test_small_misalignment_is_absorbed_by_alignment_search(tmp_path):
    result = run(tmp_path, Screen(), Screen(icon=(17, 191, 40, 40)))
    assert result.passed, result.findings


def test_resized_element_is_reported(tmp_path):
    result = run(tmp_path, Screen(), Screen(card=(16, 40, 168, 96)))
    assert ("card", "size") in checks(result)


def test_text_color_and_string_are_reported(tmp_path):
    result = run(tmp_path, Screen(), Screen(title="Hallo", title_color="#D93025"))
    assert ("title", "text") in checks(result)
    assert ("title", "text_color") in checks(result)


def test_missing_and_extra_elements(tmp_path):
    extra = Node("image", Rect(100, 250, 20, 20), id="badge")
    result = run(tmp_path, Screen(), Screen(with_icon=False, extra_nodes=[extra]))
    assert ("icon", "missing") in checks(result)
    assert ("badge", "extra") in checks(result)


def test_unidentified_drawing_is_compared_through_the_parent(tmp_path):
    # The icon loses its id: its pixels now belong to the root, so a color
    # change is still caught.
    base, target = Screen(), Screen(icon_color="#188038")
    a = render(base, tmp_path / "base")
    b = render(target.but(platform="ios"), tmp_path / "target")
    for capture in (a, b):
        for child in capture.root.children:
            if child.id == "icon":
                child.id = None
    result = compare(a, b, Config())
    assert ("__root__", "pixels") in checks(result)


def test_id_override_changes_the_mode(tmp_path, tmp_path_factory):
    config_path = tmp_path_factory.mktemp("cfg") / "twinshot.toml"
    config_path.write_text('[ids]\ncard = "frame"\n')
    result = run(tmp_path, Screen(), Screen(card_color="#007AFF"), Config.load(config_path))
    assert result.passed, result.findings


def test_unknown_config_keys_are_rejected(tmp_path):
    path = tmp_path / "twinshot.toml"
    path.write_text("[tolerance]\nnope = 1\n")
    with pytest.raises(ValueError):
        Config.load(path)


def test_touch_target_padding_is_not_a_size_difference(tmp_path):
    # Compose reports clickable elements with their 48dp touch target; the
    # drawn bounds are what must match.
    a = render(Screen(), tmp_path / "base")
    b = render(Screen().but(platform="ios"), tmp_path / "target")
    card = next(c for c in a.root.children if c.id == "card")
    card.frame = Rect(card.frame.x, card.frame.y - 2, card.frame.w, card.frame.h + 4)
    result = compare(a, b, Config())
    assert result.passed, result.findings


def test_content_offset_from_platform_chrome_is_absorbed(tmp_path):
    # A taller status bar / safe area pushes all content down uniformly.
    shifted = Screen(card=(16, 48, 168, 80), title_at=(16, 148), icon=(16, 198, 40, 40), switch_at=(140, 204))
    result = run(tmp_path, Screen(), shifted)
    assert result.passed, result.findings


def test_mode_follows_the_base_when_platforms_expose_an_element_differently(tmp_path):
    # iOS merges a button's label into the button; Android exposes a separate
    # text child. The pair must still be pixel-compared like the base says.
    a = render(Screen(), tmp_path / "base")
    b = render(Screen(card_color="#007AFF").but(platform="ios"), tmp_path / "target")
    next(c for c in b.root.children if c.id == "card").text = "Card"
    result = compare(a, b, Config())
    assert ("card", "pixels") in checks(result)


def _edit(capture, draw):
    from PIL import Image, ImageDraw

    image = Image.open(capture.screenshot).convert("RGB")
    draw(ImageDraw.Draw(image))
    image.save(capture.screenshot)


def _px(values):
    from screens import SCALE

    return [v * SCALE for v in values]


def both_ways(a, b):
    return compare(a, b, Config()), compare(b, a, Config())


def test_thin_border_is_reported_both_ways(tmp_path):
    x, y, w, h = Screen().card
    a = render(Screen(), tmp_path / "base")
    b = render(Screen().but(platform="ios"), tmp_path / "target")
    _edit(b, lambda d: d.rounded_rectangle(_px([x, y, x + w, y + h]), radius=36, outline="#000000", width=3))
    for result in both_ways(a, b):
        assert ("card", "pixels") in checks(result)


def test_thin_divider_outside_any_element_is_reported(tmp_path):
    a = render(Screen(), tmp_path / "base")
    b = render(Screen().but(platform="ios"), tmp_path / "target")
    _edit(b, lambda d: d.rectangle(_px([0, 260, 200, 261]), fill="#000000"))
    for result in both_ways(a, b):
        assert ("__root__", "pixels") in checks(result)


@pytest.mark.parametrize("labelled", [False, True])
def test_corner_radius_change_is_reported(tmp_path, labelled):
    x, y, w, h = Screen().card
    a = render(Screen(), tmp_path / "base")
    b = render(Screen().but(platform="ios"), tmp_path / "target")
    if labelled:
        for capture in (a, b):
            next(c for c in capture.root.children if c.id == "card").text = "Card"
    _edit(b, lambda d: d.rectangle(_px([x, y, x + w, y + h]), fill=Screen().card_color))
    for result in both_ways(a, b):
        assert ("card", "pixels") in checks(result)


def test_small_unidentified_drawing_is_reported(tmp_path):
    small = Screen(icon=(16, 190, 20, 20))
    a = render(small, tmp_path / "base")
    b = render(small.but(with_icon=False, platform="ios"), tmp_path / "target")
    a.root.children = [c for c in a.root.children if c.id != "icon"]
    for result in both_ways(a, b):
        assert ("__root__", "pixels") in checks(result)
