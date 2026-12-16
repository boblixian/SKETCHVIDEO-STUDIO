"""FFmpeg frame streaming and MP4/audio assembly."""

from pathlib import Path
from typing import Callable, Optional
import subprocess
import shutil
import sys
import logging

from PIL import Image

from sketchvideo.core.models import Project, Scene
from sketchvideo.rendering.scene_renderer import SceneRenderer


class RenderCancelled(Exception):
    pass


class FFmpegEncoder:
    def __init__(self) -> None:
        self.logger = logging.getLogger("SketchVideoStudio")
        self.ffmpeg = self._find_binary("ffmpeg")
        self.ffprobe = self._find_binary("ffprobe")
        if not self.ffmpeg:
            raise RuntimeError("FFmpeg was not found. Install FFmpeg with: brew install ffmpeg")

    def _find_binary(self, name: str) -> Optional[str]:
        bundle_bin = Path(getattr(sys, "_MEIPASS", "")) / "bin"
        candidates = [bundle_bin / name]
        if name == "ffmpeg" and bundle_bin.is_dir():
            candidates.extend(sorted(bundle_bin.glob("ffmpeg*")))
        for candidate in candidates:
            if candidate.is_file():
                return str(candidate)
        if name == "ffmpeg":
            try:
                import imageio_ffmpeg

                candidate = Path(imageio_ffmpeg.get_ffmpeg_exe())
                if candidate.is_file():
                    return str(candidate)
            except (ImportError, RuntimeError) as exc:
                self.logger.warning("Bundled FFmpeg lookup failed: %s", exc)
        for directory in ("/opt/homebrew/bin", "/usr/local/bin", "/usr/bin"):
            candidate = Path(directory) / name
            if candidate.is_file():
                return str(candidate)
        found = shutil.which(name)
        return found

    def probe_audio_duration(self, path: Path) -> Optional[float]:
        if not self.ffprobe:
            return None
        result = subprocess.run(
            [self.ffprobe, "-v", "error", "-show_entries", "format=duration",
             "-of", "default=noprint_wrappers=1:nokey=1", str(path)],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        try:
            return float(result.stdout.strip())
        except ValueError:
            return None

    def render_project(self, project: Project, output: Path,
                       progress_callback: Optional[Callable[[float, str], None]] = None,
                       cancel_callback: Optional[Callable[[], bool]] = None,
                       effect: str = "pencil",
                       chromakey: bool = False) -> Path:
        output = Path(output)
        output.parent.mkdir(parents=True, exist_ok=True)
        video_only = output.with_suffix(".video-only.mp4")
        self._encode_scenes(project, video_only, progress_callback, cancel_callback, effect)
        if cancel_callback and cancel_callback():
            video_only.unlink(missing_ok=True)
            raise RenderCancelled()
        if project.audio_path and Path(project.audio_path).exists():
            self._mux_audio(video_only, Path(project.audio_path), output)
            video_only.unlink(missing_ok=True)
        else:
            video_only.replace(output)
        if chromakey:
            keyed = output.with_name(output.stem + ".chromakey.mp4")
            self._chromakey(output, keyed, project.background_color)
            output.unlink(missing_ok=True)
            keyed.replace(output)
        return output

    def render_scene(self, project: Project, scene: Scene, output: Path,
                     progress_callback: Optional[Callable[[float, str], None]] = None,
                     cancel_callback: Optional[Callable[[], bool]] = None,
                     effect: str = "pencil") -> Path:
        single = Project(
            name=project.name,
            width=project.width,
            height=project.height,
            fps=project.fps,
            scenes=[scene],
            background_color=project.background_color,
        )
        return self.render_project(single, output, progress_callback, cancel_callback, effect)

    def _encode_scenes(self, project: Project, output: Path,
                       progress_callback: Optional[Callable[[float, str], None]],
                       cancel_callback: Optional[Callable[[], bool]],
                       effect: str) -> None:
        renderer = SceneRenderer(project.width, project.height, project.background_color)
        command = [
            self.ffmpeg, "-y", "-hide_banner", "-loglevel", "error",
            "-f", "rawvideo", "-pix_fmt", "rgb24",
            "-s", f"{project.width}x{project.height}",
            "-r", str(project.fps), "-i", "-",
            "-an", "-vcodec", "libx264", "-pix_fmt", "yuv420p",
            "-preset", "medium", "-crf", "20", "-movflags", "+faststart",
            str(output),
        ]
        process = subprocess.Popen(command, stdin=subprocess.PIPE)
        total_duration = sum(max(0.5, scene.duration) for scene in project.scenes)
        elapsed = 0.0
        try:
            for index, scene in enumerate(project.scenes, start=1):
                frame_count = max(1, int(scene.duration * project.fps))
                for frame_index in range(frame_count):
                    if cancel_callback and cancel_callback():
                        process.stdin.close()
                        process.terminate()
                        raise RenderCancelled()
                    progress = frame_index / max(1, frame_count - 1)
                    frame = renderer.render_frame(scene, progress, effect)
                    process.stdin.write(frame.tobytes())
                    overall = (elapsed + frame_index / project.fps) / max(total_duration, 0.001)
                    if progress_callback and frame_index % max(1, project.fps // 2) == 0:
                        progress_callback(min(1.0, overall), f"Scene {index}: drawing...")
                elapsed += scene.duration
            process.stdin.close()
            if process.wait() != 0:
                raise RuntimeError("FFmpeg failed while encoding video")
        except (BrokenPipeError, OSError) as exc:
            process.terminate()
            raise RuntimeError(f"Could not write rendered frames: {exc}") from exc
        if progress_callback:
            progress_callback(1.0, "Video encoded")

    def _mux_audio(self, video: Path, audio: Path, output: Path) -> None:
        command = [
            self.ffmpeg, "-y", "-hide_banner", "-loglevel", "error",
            "-i", str(video), "-i", str(audio),
            "-c:v", "copy", "-c:a", "aac", "-b:a", "192k",
            "-shortest", "-movflags", "+faststart", str(output),
        ]
        result = subprocess.run(command)
        if result.returncode != 0:
            raise RuntimeError("FFmpeg failed while mixing audio")

    def _chromakey(self, input_video: Path, output: Path, color: tuple) -> None:
        r, g, b = color
        command = [
            self.ffmpeg, "-y", "-hide_banner", "-loglevel", "error",
            "-i", str(input_video),
            "-vf", f"chromakey=0x{r:02x}{g:02x}{b:02x}:0.12:0.08",
            "-c:v", "libx264", "-pix_fmt", "yuva420p", "-c:a", "aac",
            str(output),
        ]
        result = subprocess.run(command)
        if result.returncode != 0:
            raise RuntimeError("FFmpeg failed during chromakey export")
