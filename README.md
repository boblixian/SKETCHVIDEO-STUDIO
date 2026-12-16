# SketchVideo Studio

SketchVideo Studio is an offline desktop application for building pencil-style whiteboard animation videos. It imports scripts and images, creates editable scenes, previews hand-drawn animation, mixes local audio, and exports MP4 or green-chromakey video.

## Supported platform

- macOS 10.14 Mojave
- Intel x86_64
- Minimum 4 GB RAM
- 64-bit Python 3.9+
- Local FFmpeg executable

The pinned dependency set is intended for Mojave-compatible builds. A binary built on macOS 13 or later is not guaranteed to run on Mojave; build and test the `.app` on Mojave or a Mojave-compatible CI runner.

## Features

- TXT, MD, RST, and CSV script import
- PNG, JPG, JPEG, and WEBP image import
- Automatic text scene splitting and image matching
- Editable title, body, scene type, duration, draw speed, and pencil texture
- Text-only, image-only, and text-plus-image layouts
- Pencil, diagonal, and contour drawing effects
- Live low-resolution preview
- Scene and full-project MP4 export
- Optional MP4 green chromakey export
- MP3, WAV, M4A, AAC, FLAC, and OGG audio import
- Atomic `.skvp` project saving and 30-second autosave
- Scene reordering, drag-and-drop, keyboard shortcuts, cancellation, and status feedback

## macOS setup

### 1. Install prerequisites

Install Homebrew packages:

```bash
/bin/bash -c "$(curl -fsSL https://raw.githubusercontent.com/Homebrew/install/HEAD/install.sh)"
brew install python@3.9 ffmpeg
```

Then create an isolated environment:

```bash
cd SKETCHVIDEO-STUDIO
./install.sh
```

### 2. Run from source

```bash
./run.sh
```

Or:

```bash
source .venv/bin/activate
python main.py
```

### 3. Build a macOS application

On Mojave:

```bash
./build.sh
open dist/SketchVideoStudio.app
```

The script uses PyInstaller, FFmpeg discovery, and `SketchVideoStudio.spec`. Keep FFmpeg available in `PATH` for source runs. For a portable `.app`, install and bundle FFmpeg separately before packaging; the included spec discovers `/opt/homebrew/bin/ffmpeg`, `/usr/local/bin/ffmpeg`, and `/usr/bin/ffmpeg` when available.

## Keyboard shortcuts

- `Cmd+N`: New project
- `Cmd+O`: Open project
- `Cmd+S`: Save project
- `Cmd+Shift+S`: Save project as
- `Space`: Play preview
- `Ctrl+Enter`: Add scene
- `Delete`: Delete selected scene

## Project format

Projects use `.skvp` JSON. Images and audio remain referenced by local paths; for transportability, keep media beside the project and update paths if the project is moved.

## Development checks

```bash
source .venv/bin/activate
pytest -q
python -m compileall -q main.py sketchvideo tests
```

## Testing export

Rendering requires FFmpeg:

```bash
brew install ffmpeg
python -m pytest tests/test_rendering.py tests/test_video.py
```

The test suite validates project persistence, script splitting, scene matching, layout, animation, audio validation, and FFmpeg command assembly. Actual MP4 encoding should be verified on the target macOS hardware.
