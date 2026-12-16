"""Domain models used by the application."""

from dataclasses import dataclass, field, asdict
from pathlib import Path
from typing import List, Optional, Literal
import json


SceneType = Literal["text", "image", "text_image"]


@dataclass
class Scene:
    id: str
    title: str = ""
    text: str = ""
    scene_type: SceneType = "text"
    image_path: Optional[str] = None
    duration: float = 5.0
    font_size: Optional[int] = None
    draw_speed: float = 1.0
    texture_intensity: float = 0.18
    title_enabled: bool = True

    def to_dict(self) -> dict:
        return asdict(self)

    @classmethod
    def from_dict(cls, data: dict) -> "Scene":
        allowed = cls.__dataclass_fields__
        return cls(**{key: value for key, value in data.items() if key in allowed})


@dataclass
class Project:
    name: str = "Untitled"
    width: int = 1920
    height: int = 1080
    fps: int = 30
    scenes: List[Scene] = field(default_factory=list)
    audio_path: Optional[str] = None
    background_color: tuple = (0, 255, 0)

    def to_dict(self) -> dict:
        data = asdict(self)
        data["scenes"] = [scene.to_dict() for scene in self.scenes]
        data["background_color"] = list(self.background_color)
        data["version"] = 1
        return data

    @classmethod
    def from_dict(cls, data: dict) -> "Project":
        if not isinstance(data, dict):
            raise ValueError("Project file root must be an object")
        scenes = [Scene.from_dict(item) for item in data.get("scenes", [])]
        color = data.get("background_color", [0, 255, 0])
        if isinstance(color, list):
            color = tuple(color)
        return cls(
            name=str(data.get("name", "Untitled")),
            width=int(data.get("width", 1920)),
            height=int(data.get("height", 1080)),
            fps=int(data.get("fps", 30)),
            scenes=scenes,
            audio_path=data.get("audio_path"),
            background_color=color,
        )

    def validate(self) -> "Project":
        if not 640 <= self.width <= 3840 or not 360 <= self.height <= 2160:
            raise ValueError("Invalid project resolution")
        if not 10 <= self.fps <= 60:
            raise ValueError("Invalid FPS")
        for scene in self.scenes:
            if not scene.text and not scene.image_path:
                raise ValueError("Scenes must contain text or an image")
            if scene.duration < 0.5:
                raise ValueError("Scene duration must be at least 0.5 seconds")
        return self
