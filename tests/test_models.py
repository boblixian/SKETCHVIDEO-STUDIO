import json
import tempfile
from pathlib import Path

import pytest

from sketchvideo.core.models import Project, Scene
from sketchvideo.core.project_store import ProjectStore


def test_project_round_trip():
    scene = Scene("1", "Title", "Text", "text_image", "/tmp/image.png", 3.5)
    project = Project("Demo", 1280, 720, 24, [scene], None, (0, 255, 0))
    with tempfile.TemporaryDirectory() as directory:
        path = Path(directory) / "demo.skvp"
        ProjectStore().save(project, path)
        loaded = ProjectStore().load(path)
    assert loaded.name == "Demo"
    assert loaded.width == 1280
    assert loaded.scenes[0].title == "Title"


def test_project_rejects_bad_resolution():
    project = Project(width=320)
    with pytest.raises(ValueError):
        project.validate()


def test_project_copies_media_assets(tmp_path):
    image = tmp_path / "source.png"
    image.write_bytes(b"\x89PNG")
    project = Project(
        name="Assets",
        scenes=[Scene("1", "Image", "", "image", str(image), 2.0)],
    )
    project_path = tmp_path / "assets.skvp"
    ProjectStore().save(project, project_path)
    loaded = ProjectStore().load(project_path)
    assert loaded.scenes[0].image_path
    assert Path(loaded.scenes[0].image_path).is_file()
