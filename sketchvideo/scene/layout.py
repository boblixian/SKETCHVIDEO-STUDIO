"""Text and image layout helpers."""

from PIL import Image, ImageDraw, ImageFont
from pathlib import Path
from typing import Tuple, Optional


FONT_CANDIDATES = (
    "/Library/Fonts/Arial.ttf",
    "/System/Library/Fonts/Supplemental/Arial.ttf",
    "/System/Library/Fonts/Helvetica.ttc",
    "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
)


def load_font(size: int, bold: bool = False) -> ImageFont.ImageFont:
    for name in FONT_CANDIDATES:
        if Path(name).exists():
            try:
                return ImageFont.truetype(name, size=size)
            except OSError:
                pass
    return ImageFont.load_default()


def fit_font(text: str, max_width: int, max_height: int, start_size: int = 96) -> tuple:
    if not text:
        return load_font(start_size), []
    size = max(18, min(start_size, int(min(max_width / 12, max_height / 4))))
    while size > 18:
        font = load_font(size)
        lines = wrap_text(text, font, max_width)
        line_height = getattr(font, "size", size) + 12
        if len(lines) * line_height <= max_height:
            return font, lines
        size -= 2
    font = load_font(18)
    return font, wrap_text(text, font, max_width)


def wrap_text(text: str, font: ImageFont.ImageFont, max_width: int) -> list:
    words = str(text).replace("\r", "").split()
    if not words:
        return []
    lines: list = []
    current = ""
    for word in words:
        trial = word if not current else current + " " + word
        if text_width(trial, font) <= max_width:
            current = trial
        else:
            if current:
                lines.append(current)
            if text_width(word, font) <= max_width:
                current = word
            else:
                chunk = ""
                for char in word:
                    candidate = chunk + char
                    if text_width(candidate, font) <= max_width:
                        chunk = candidate
                    else:
                        if chunk:
                            lines.append(chunk)
                        chunk = char
                current = chunk
    if current:
        lines.append(current)
    return lines


def text_width(text: str, font: ImageFont.ImageFont) -> int:
    probe = Image.new("L", (1, 1), 0)
    draw = ImageDraw.Draw(probe)
    try:
        box = draw.textbbox((0, 0), text, font=font)
        return box[2] - box[0]
    except AttributeError:
        return draw.textsize(text, font=font)[0]


def fit_image(image: Image.Image, box: Tuple[int, int, int, int]) -> Image.Image:
    x, y, width, height = box
    copy = image.convert("RGBA")
    ratio = min(width / copy.width, height / copy.height)
    new_size = (max(1, int(copy.width * ratio)), max(1, int(copy.height * ratio)))
    copy.thumbnail(new_size, Image.Resampling.LANCZOS if hasattr(Image, "Resampling") else Image.LANCZOS)
    canvas = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    canvas.paste(copy, ((width - copy.width) // 2, (height - copy.height) // 2), copy)
    return canvas
