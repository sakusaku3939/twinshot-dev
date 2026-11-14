from twinshot.capture.android import kind_for, parse_density, parse_hierarchy, parse_system_insets
from twinshot.model import Rect

XML = """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
<hierarchy rotation="0">
  <node index="0" text="" resource-id="" class="android.widget.FrameLayout" package="com.example" bounds="[0,0][1080,2400]">
    <node index="0" text="" resource-id="profile_card" class="android.view.View" package="com.example" bounds="[48,150][1032,600]">
      <node index="0" text="Ada Lovelace" resource-id="name" class="android.widget.TextView" package="com.example" bounds="[96,180][600,240]" />
      <node index="1" text="Follow" resource-id="com.example:id/follow" class="android.widget.Button" package="com.example" bounds="[96,300][390,390]" />
    </node>
    <node index="1" text="" resource-id="" class="android.widget.Switch" package="com.example" bounds="[900,700][1032,780]" />
  </node>
</hierarchy>"""


def test_parse_hierarchy_converts_to_logical_units():
    root = parse_hierarchy(XML, 3.0, (360, 800))
    (frame,) = root.children
    card = frame.children[0]
    assert card.id == "profile_card"
    assert card.kind == "container"
    assert card.frame == Rect(16, 50, 328, 150)
    name, follow = card.children
    assert (name.kind, name.text) == ("text", "Ada Lovelace")
    assert (follow.id, follow.kind) == ("follow", "button")
    assert frame.children[1].kind == "switch"


def test_kind_for_known_and_unknown_classes():
    assert kind_for("com.google.android.material.switchmaterial.SwitchMaterial") == "switch"
    assert kind_for("androidx.appcompat.widget.AppCompatImageView") == "image"
    assert kind_for("android.widget.EditText") == "textfield"
    assert kind_for("com.example.Fancy") == "other"


def test_parse_system_insets_keeps_visible_bars_only():
    dumpsys = """
      InsetsSource id=1 type=statusBars frame=[0,0][1080,72] visible=true
      InsetsSource id=2 type=navigationBars frame=[0,2337][1080,2400] visible=true
      InsetsSource id=3 type=ime frame=[0,0][0,0] visible=false
      InsetsSource id=4 type=mandatorySystemGestures frame=[0,0][1080,100] visible=true
      InsetsSource id=1 type=statusBars frame=[0,0][1080,72] visible=true
    """
    assert parse_system_insets(dumpsys, 3.0) == [Rect(0, 0, 360, 24), Rect(0, 779, 360, 21)]


def test_parse_density_prefers_override():
    assert parse_density("Physical density: 420\nOverride density: 480\n") == 480
    assert parse_density("Physical density: 420\n") == 420
