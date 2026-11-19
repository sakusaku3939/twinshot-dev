from screens import Screen, render

from twinshot.cli import main


def test_html_report_lists_findings_next_to_each_screen(tmp_path):
    render(Screen(), tmp_path / "a" / "home")
    render(Screen(card_color="#007AFF", title="<b>Hallo</b>").but(platform="ios"), tmp_path / "b" / "home")
    out = tmp_path / "out"
    assert main(["compare", str(tmp_path / "a"), str(tmp_path / "b"), "--out", str(out), "--html"]) == 1
    page = (out / "report.html").read_text(encoding="utf-8")
    assert '<img src="home.png"' in page and (out / "home.png").exists()
    assert "[pixels]" in page and "[text_content]" in page
    assert "<b>Hallo</b>" not in page and "&lt;b&gt;Hallo&lt;/b&gt;" in page


def test_html_report_is_only_written_when_asked(tmp_path):
    render(Screen(), tmp_path / "a" / "home")
    render(Screen().but(platform="ios"), tmp_path / "b" / "home")
    out = tmp_path / "out"
    assert main(["compare", str(tmp_path / "a"), str(tmp_path / "b"), "--out", str(out)]) == 0
    assert not (out / "report.html").exists()


def test_html_report_links_work_for_screen_names_with_url_characters(tmp_path):
    render(Screen(), tmp_path / "a" / "home #1")
    render(Screen().but(platform="ios"), tmp_path / "b" / "home #1")
    out = tmp_path / "out"
    assert main(["compare", str(tmp_path / "a"), str(tmp_path / "b"), "--out", str(out), "--html"]) == 0
    page = (out / "report.html").read_text(encoding="utf-8")
    assert '<img src="home%20%231.png"' in page and (out / "home #1.png").exists()
    assert '<a href="#home%20%231">' in page and '<section id="home #1">' in page
