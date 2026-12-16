"""Version-safe application settings."""

from dataclasses import dataclass, asdict
from pathlib import Path
from typing import Optional
import json
import os


@dataclass
class AppSettings:
    width: int = 1920
    height: int = 1080
    fps: int = 30
    scene_duration: float = 5.0
    draw_speed: float = 1.0
    texture_intensity: float = 0.18
    green_color: tuple = (0, 255, 0)
    preview_scale: float = 0.5
    output_format: str = "mp4"

    def validate(self) -> "AppSettings":
        if not 640 <= self.width <= 3840:
            raise ValueError("Width must be between 640 and 3840")
        if not 360 <= self.height <= 2160:
            raise ValueError("Height must be between 360 and 2160")
        if not 10 <= self.fps <= 60:
            raise ValueError("FPS must be between 10 and 60")
        if not 0.5 <= self.scene_duration <= 300:
            raise ValueError("Scene duration must be between 0.5 and 300 seconds")
        if not 0.1 <= self.draw_speed <= 10:
            raise ValueError("Draw speed must be between 0.1 and 10")
        if not 0 <= self.texture_intensity <= 1:
            raise ValueError("Texture intensity must be between 0 and 1")
        return self

    def to_dict(self) -> dict:
        data = asdict(self)
        data["green_color"] = list(data["green_color"])
        return data

    @classmethod
    def from_dict(cls, data: dict) -> "AppSettings":
        data = dict(data)
        if isinstance(data.get("green_color"), list):
            data["green_color"] = tuple(data["green_color"])
        return cls(**{k: v for k, v in data.items() if k in cls.__dataclass_fields__}).validate()


class SettingsStore:
    def __init__(self, path: Optional[Path] = None) -> None:
        base = Path(os.environ.get("APPDATA") or Path.home() / "Library" / "Application Support")
        self.path = path or base / "SketchVideoStudio" / "settings.json"

    def load(self) -> AppSettings:
        try:
            if self.path.exists():
                return AppSettings.from_dict(json.loads(self.path.read_text("utf-8")))
        except (OSError, json.JSONDecodeError, ValueError, TypeError):
            pass
        return AppSettings()

    def save(self, settings: AppSettings) -> None:
        self.path.parent.mkdir(parents=True, exist_ok=True)
        temporary = self.path.with_suffix(".tmp")
        temporary.write_text(json.dumps(settings.to_dict(), ensure_ascii=False, indent=2), "utf-8")
        temporary.replace(self.path)
