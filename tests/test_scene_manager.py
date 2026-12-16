from pathlib import Path

from sketchvideo.core.models import Scene
from sketchvideo.scene.manager import split_text, create_scenes_from_text, match_images_to_scenes


def test_split_text_respects_limit():
    text = " ".join(["word"] * 100)
    parts = split_text(text, 80)
    assert len(parts) > 1
    assert all(len(part) <= 80 for part in parts)


def test_create_scenes():
    scenes = create_scenes_from_text("First. One\n\nSecond?")
    assert scenes
    assert all(scene.id for scene in scenes)


def test_match_images():
    scenes = [Scene("1", "Scene", "Body"), Scene("2", "", "")]
    matched = match_images_to_scenes(
        scenes, [Path("/tmp/a.png"), Path("/tmp/b.jpg")]
    )
    assert matched[0].image_path == "/tmp/a.png"
    assert matched[0].scene_type == "text_image"
