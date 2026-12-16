"""Hand-drawing animation engine."""

import math
import random
from typing import Tuple, Optional

from PIL import Image, ImageChops, ImageDraw, ImageFilter


class DrawingEffect:
    name = "pencil"

    def apply(self, canvas: Image.Image, reveal: Image.Image, progress: float,
              texture_intensity: float, marker: Optional[Tuple[int, int]] = None) -> Image.Image:
        raise NotImplementedError


class PencilLineEffect(DrawingEffect):
    name = "pencil"

    def apply(self, canvas: Image.Image, reveal: Image.Image, progress: float,
              texture_intensity: float, marker: Optional[Tuple[int, int]] = None) -> Image.Image:
        if progress <= 0:
            return canvas
        alpha = reveal.getchannel("A") if reveal.mode == "RGBA" else reveal.convert("L")
        w, h = reveal.size
        rows = max(1, int(h * min(1.0, progress)))
        mask = Image.new("L", reveal.size, 0)
        draw = ImageDraw.Draw(mask)
        if progress < 1:
            x = int((progress * 2 - 0.2) * w)
            draw.rectangle((0, 0, max(0, x), h), fill=255)
            scan = int(progress * h)
            draw.rectangle((0, 0, w, scan), fill=255)
        else:
            draw.rectangle((0, 0, w, h), fill=255)
        mask = ImageChops.multiply(mask, alpha)
        if texture_intensity > 0:
            rng = random.Random(int(progress * 100000))
            texture = Image.new("L", reveal.size, 0)
            td = ImageDraw.Draw(texture)
            count = max(1, int(w * h * texture_intensity / 18000))
            for _ in range(count):
                x = rng.randrange(w)
                y = rng.randrange(h)
                length = rng.randint(2, 12)
                value = rng.randint(40, 150)
                td.line((x, y, x + length, y + rng.randint(-1, 1)), fill=value, width=1)
            texture = ImageChops.multiply(texture, mask)
            if reveal.mode == "RGBA":
                pencil = reveal.copy()
                pencil.putalpha(texture)
                canvas = Image.alpha_composite(canvas, pencil)
        return Image.composite(reveal, canvas, mask)


class DiagonalEffect(PencilLineEffect):
    name = "diagonal"

    def apply(self, canvas: Image.Image, reveal: Image.Image, progress: float,
              texture_intensity: float, marker: Optional[Tuple[int, int]] = None) -> Image.Image:
        if progress <= 0:
            return canvas
        w, h = reveal.size
        alpha = reveal.getchannel("A") if reveal.mode == "RGBA" else reveal.convert("L")
        mask = Image.new("L", (w, h), 0)
        draw = ImageDraw.Draw(mask)
        distance = int(progress * (w + h))
        for offset in range(-h, w, 16):
            start = offset
            end = offset + distance
            draw.line((start, h, end, 0), fill=255, width=14)
        mask = ImageChops.multiply(mask, alpha)
        return Image.composite(reveal, canvas, mask)


class ContourEffect(PencilLineEffect):
    name = "contour"

    def apply(self, canvas: Image.Image, reveal: Image.Image, progress: float,
              texture_intensity: float, marker: Optional[Tuple[int, int]] = None) -> Image.Image:
        if progress <= 0:
            return canvas
        alpha = reveal.getchannel("A") if reveal.mode == "RGBA" else reveal.convert("L")
        expanded = alpha.filter(ImageFilter.FIND_EDGES)
        mask = expanded.point(lambda value: 255 if value > 25 else 0)
        if progress < 1:
            w, h = reveal.size
            cutoff = int(progress * h)
            upper = Image.new("L", reveal.size, 0)
            ImageDraw.Draw(upper).rectangle((0, 0, w, cutoff), fill=255)
            mask = ImageChops.multiply(mask, upper)
        return Image.composite(reveal, canvas, mask)


class AnimationEngine:
    """Extensible registry of hand-drawing effects."""

    def __init__(self) -> None:
        self.effects = {
            "pencil": PencilLineEffect(),
            "diagonal": DiagonalEffect(),
            "contour": ContourEffect(),
        }

    def register(self, name: str, effect: DrawingEffect) -> None:
        self.effects[name] = effect

    def marker_position(self, size: tuple, progress: float, mode: str = "diagonal") -> tuple:
        w, h = size
        if mode == "pencil":
            return (int(w * min(1, progress)), int(h * min(1, progress)))
        angle = progress * math.pi
        return (int(w * progress), int(h * (0.45 + 0.35 * math.sin(angle))))

    def apply(self, canvas: Image.Image, reveal: Image.Image, progress: float,
              texture_intensity: float = 0.18, effect: str = "pencil") -> Tuple[Image.Image, tuple]:
        progress = max(0.0, min(1.0, progress))
        engine_effect = self.effects.get(effect, self.effects["pencil"])
        marker = self.marker_position(reveal.size, progress, effect)
        result = engine_effect.apply(canvas, reveal, progress, texture_intensity, marker)
        return result, marker
