"""Scene creation, matching, and reordering."""

from pathlib import Path
from typing import Iterable, List, Optional
import re
import uuid

from sketchvideo.core.models import Scene


IMAGE_SUFFIXES = {".png", ".jpg", ".jpeg", ".webp"}


def split_text(text: str, max_chars: int = 900) -> List[str]:
    text = " ".join(text.replace("\r", "").split())
    if len(text) <= max_chars:
        return [text]
    parts = []
    while text:
        if len(text) <= max_chars:
            parts.append(text)
            break
        cut = text.rfind(" ", 0, max_chars)
        if cut < max_chars // 2:
            cut = max_chars
        parts.append(text[:cut].strip())
        text = text[cut:].strip()
    return parts


def create_scenes_from_text(text: str, max_chars: int = 900) -> List[Scene]:
    parts = split_text(text, max_chars) if text.strip() else [""]
    scenes = []
    for index, part in enumerate(parts, start=1):
        lines = [line.strip() for line in part.split(".") if line.strip()]
        title = (lines[0][:100] + ("…" if len(lines[0]) > 100 else "")) if lines else f"Scene {index}"
        scenes.append(Scene(str(uuid.uuid4()), title, part, "text", duration=5.0))
    return scenes


def match_images_to_scenes(scenes: List[Scene], image_paths: Iterable[Path]) -> List[Scene]:
    result = list(scenes)
    images = [Path(path) for path in image_paths if Path(path).suffix.lower() in IMAGE_SUFFIXES]
    for index, scene in enumerate(result):
        if index < len(images):
            scene.image_path = str(images[index])
            scene.scene_type = "text_image" if scene.text else "image"
    return result


def infer_type(scene: Scene) -> str:
    if scene.image_path and scene.text:
        return "text_image"
    if scene.image_path:
        return "image"
    return "text"
