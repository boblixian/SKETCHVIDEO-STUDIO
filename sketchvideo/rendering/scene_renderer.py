"""Renders individual scene frames."""

from pathlib import Path
from typing import Callable, Optional

from PIL import Image, ImageDraw

from sketchvideo.animation.engine import AnimationEngine
from sketchvideo.core.models import Scene
from sketchvideo.scene.layout import fit_font, fit_image, load_font


class SceneRenderer:
    def __init__(self, width: int = 1920, height: int = 1080,
                 green: tuple = (0, 255, 0)) -> None:
        self.width = width
        self.height = height
        self.green = green
        self.engine = AnimationEngine()

    def build_reveal(self, scene: Scene) -> Image.Image:
        canvas = Image.new("RGBA", (self.width, self.height), (0, 0, 0, 0))
        draw = ImageDraw.Draw(canvas)
        margin = max(60, int(self.width * 0.055))
        title_font = load_font(max(28, int(self.height * 0.045)))
        body_font, body_lines = fit_font(
            scene.text,
            int(self.width * (0.78 if scene.scene_type == "text" else 0.40)),
            int(self.height * (0.72 if scene.scene_type == "text" else 0.58)),
            start_size=scene.font_size or int(self.height * 0.055),
        )

        if scene.title_enabled and scene.title:
            draw.text((margin, margin), scene.title, font=title_font, fill=(15, 15, 15, 255))

        if scene.scene_type == "text":
            top = margin + (title_font.size if hasattr(title_font, "size") else 48) + 30
            line_height = getattr(body_font, "size", 60) + 16
            block_height = len(body_lines) * line_height
            y = max(top, (self.height - block_height) // 2)
            for line in body_lines:
                draw.text((margin, y), line, font=body_font, fill=(15, 15, 15, 255))
                y += line_height

        elif scene.scene_type in ("image", "text_image"):
            image = None
            if scene.image_path:
                try:
                    image = Image.open(scene.image_path).convert("RGBA")
                except (OSError, ValueError):
                    image = None
            if image:
                if scene.scene_type == "image":
                    box = (margin, margin, self.width - 2 * margin, self.height - 2 * margin)
                else:
                    box = (
                        margin,
                        int(self.height * 0.20),
                        int(self.width * 0.43),
                        int(self.height * 0.70),
                    )
                fitted = fit_image(image, box)
                canvas.alpha_composite(fitted, dest=(box[0], box[1]))

            if scene.scene_type == "text_image":
                text_x = int(self.width * 0.52)
                max_width = int(self.width * 0.40)
                top = int(self.height * 0.24)
                font, lines = fit_font(scene.text, max_width, int(self.height * 0.62),
                                       start_size=scene.font_size or int(self.height * 0.050))
                line_height = getattr(font, "size", 54) + 14
                y = top
                for line in lines:
                    draw.text((text_x, y), line, font=font, fill=(15, 15, 15, 255))
                    y += line_height
        return canvas

    def render_frame(self, scene: Scene, progress: float, effect: str = "pencil",
                     preview: bool = False) -> Image.Image:
        progress = max(0.0, min(1.0, progress))
        background = Image.new("RGBA", (self.width, self.height), (*self.green, 255))
        reveal = self.build_reveal(scene)
        frame, marker = self.engine.apply(
            background,
            reveal,
            progress,
            scene.texture_intensity,
            effect,
        )
        if progress < 1.0:
            marker_draw = ImageDraw.Draw(frame)
            mx, my = marker
            marker_draw.ellipse((mx - 8, my - 8, mx + 8, my + 8), fill=(25, 25, 25, 255))
        if preview:
            scale = 0.5
            frame.thumbnail((int(self.width * scale), int(self.height * scale)), Image.Resampling.LANCZOS)
        return frame.convert("RGB")
