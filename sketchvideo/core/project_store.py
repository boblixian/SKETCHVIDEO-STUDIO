"""JSON project persistence with atomic writes."""

from pathlib import Path
import json
import shutil

from sketchvideo.core.models import Project


class ProjectStore:
    def save(self, project: Project, path: Path) -> None:
        project.validate()
        path = Path(path)
        path.parent.mkdir(parents=True, exist_ok=True)
        assets = path.with_suffix("")
        assets = assets.parent / f"{assets.name}.assets"
        assets.mkdir(parents=True, exist_ok=True)
        portable = project.to_dict()
        for scene in portable["scenes"]:
            scene["image_path"] = self._copy_asset(
                scene.get("image_path"), assets, path.parent
            )
        portable["audio_path"] = self._copy_asset(
            portable.get("audio_path"), assets, path.parent
        )
        temporary = path.with_suffix(path.suffix + ".tmp")
        temporary.write_text(json.dumps(portable, ensure_ascii=False, indent=2), "utf-8")
        temporary.replace(path)

    def load(self, path: Path) -> Project:
        path = Path(path)
        data = json.loads(path.read_text("utf-8"))
        project = Project.from_dict(data)
        if project.audio_path:
            project.audio_path = str(self._resolve_asset(project.audio_path, path.parent))
        for scene in project.scenes:
            if scene.image_path:
                scene.image_path = str(self._resolve_asset(scene.image_path, path.parent))
        return project.validate()

    def _copy_asset(self, source, assets: Path, project_dir: Path):
        if not source:
            return None
        source_path = Path(source)
        if not source_path.is_absolute():
            source_path = project_dir / source_path
        if not source_path.is_file():
            return source
        destination = assets / source_path.name
        if source_path.resolve() != destination.resolve():
            shutil.copy2(source_path, destination)
        try:
            return str(destination.relative_to(project_dir))
        except ValueError:
            return str(destination)

    def _resolve_asset(self, stored: str, project_dir: Path) -> Path:
        path = Path(stored)
        if path.is_absolute():
            return path
        return (project_dir / path).resolve()
