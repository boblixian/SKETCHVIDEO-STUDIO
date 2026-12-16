"""Audio validation and synchronization helpers."""

from pathlib import Path
import shutil
import subprocess
from typing import Optional

SUPPORTED = {".mp3", ".wav", ".m4a", ".aac", ".flac", ".ogg"}


def validate_audio(path: Path) -> bool:
    path = Path(path)
    return path.is_file() and path.suffix.lower() in SUPPORTED


def get_duration(path: Path) -> Optional[float]:
    ffprobe = shutil.which("ffprobe")
    if not ffprobe:
        return None
    result = subprocess.run(
        [ffprobe, "-v", "error", "-show_entries", "format=duration",
         "-of", "default=noprint_wrappers=1:nokey=1", str(path)],
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
    )
    try:
        return float(result.stdout.strip())
    except ValueError:
        return None
