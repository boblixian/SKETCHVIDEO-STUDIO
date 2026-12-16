"""Application logging configuration."""

import logging
import os
from pathlib import Path


def configure_logging() -> Path:
    base = Path(os.environ.get("APPDATA") or Path.home() / "Library" / "Logs")
    log_dir = base / "SketchVideoStudio"
    log_dir.mkdir(parents=True, exist_ok=True)
    log_path = log_dir / "sketchvideo.log"

    logger = logging.getLogger("SketchVideoStudio")
    logger.setLevel(logging.INFO)
    logger.propagate = False

    if not any(isinstance(handler, logging.FileHandler) and
               getattr(handler, "baseFilename", "") == str(log_path)
               for handler in logger.handlers):
        file_handler = logging.FileHandler(log_path, encoding="utf-8")
        file_handler.setFormatter(logging.Formatter(
            "%(asctime)s %(levelname)s %(name)s %(message)s"
        ))
        logger.addHandler(file_handler)

    return log_path
