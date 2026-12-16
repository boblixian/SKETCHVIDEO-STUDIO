import pytest
from PIL import Image

from sketchvideo.animation.engine import AnimationEngine
from sketchvideo.core.models import Scene
from sketchvideo.rendering.scene_renderer import SceneRenderer
from sketchvideo.scene.layout import fit_font, wrap_text


def test_animation_starts_empty_and_reveals():
    engine = AnimationEngine()
    canvas = Image.new("RGBA", (100, 100), (0, 255, 0, 255))
    reveal = Image.new("RGBA", (100, 100), (20, 20, 20, 255))
    empty, _ = engine.apply(canvas, reveal, 0.0)
    complete, _ = engine.apply(canvas, reveal, 1.0)
    assert empty.getpixel((50, 50))[0:3] == (0, 255, 0)
    assert complete.getpixel((50, 50))[0:3] == (20, 20, 20)


def test_scene_renderer_all_modes():
    for scene_type in ("text", "image", "text_image"):
        renderer = SceneRenderer(640, 360)
        scene = Scene("1", "Title", "Wrapped body text", scene_type)
        frame = renderer.render_frame(scene, 0.5)
        assert frame.size == (640, 360)
        assert frame.mode == "RGB"


def test_font_fitting():
    font, lines = fit_font("small text", 400, 200)
    assert font is not None
    assert lines
