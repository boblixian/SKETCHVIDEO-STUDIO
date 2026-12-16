import tempfile
from pathlib import Path

from sketchvideo.core.script_parser import parse_script


def test_parse_script_blank_blocks():
    with tempfile.TemporaryDirectory() as directory:
        path = Path(directory) / "script.txt"
        path.write_text("Title\nFirst paragraph\n\nSecond title\nSecond paragraph", "utf-8")
        scenes = parse_script(path)
    assert len(scenes) == 2
    assert scenes[0].title == "Title"
