"""TXT and plain-text script parsing."""

from pathlib import Path
import uuid
from typing import List

from sketchvideo.core.models import Scene


def parse_script(path: Path) -> List[Scene]:
    path = Path(path)
    text = path.read_text("utf-8-sig", errors="replace")
    blocks = [block.strip() for block in text.replace("\r\n", "\n").split("\n\n") if block.strip()]
    scenes: List[Scene] = []
    for block in blocks:
        lines = [line.strip() for line in block.splitlines() if line.strip()]
        title = lines[0][:120] if len(lines) > 1 else ""
        body = "\n".join(lines[1:] if len(lines) > 1 else lines)
        scene_type = "text" if body else "text"
        scenes.append(Scene(str(uuid.uuid4()), title, body, scene_type, duration=5.0))
    if not scenes:
        scenes.append(Scene(str(uuid.uuid4()), "Новая сцена", "", "text", duration=5.0))
    return scenes
