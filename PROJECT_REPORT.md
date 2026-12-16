# SketchVideo Studio — Project Report

## Repository

- Repository: `boblixian/SKETCHVIDEO-STUDIO`
- Main implementation commit: `190c126`
- Architecture: Python 3.9+ / PyQt5 / Pillow / NumPy / FFmpeg / PyInstaller
- The macOS Intel release bundles FFmpeg from `imageio-ffmpeg==0.5.1`; its Intel wheel supports older macOS, so no Homebrew install is needed to run the app.

## Created modules

- `main.py` and `sketchvideo/app.py`: desktop entry point and Qt lifecycle
- `sketchvideo/core`: project models, JSON persistence, script parsing
- `sketchvideo/scene`: scene creation, text splitting, layout, and image matching
- `sketchvideo/animation`: extensible pencil, diagonal, contour, and marker engine
- `sketchvideo/rendering`: frame generation for text, image, and text-plus-image scenes
- `sketchvideo/video`: streamed FFmpeg rendering, MP4 export, audio mixing, chromakey export
- `sketchvideo/audio`: format validation and duration probing
- `sketchvideo/ui`: PyQt5 desktop interface, project editing, preview, export, and hotkeys
- `sketchvideo/config`: application settings and rotating-style local log setup
- `tests`: models, persistence, scripts, scenes, rendering, UI smoke, and audio tests

## Implemented functions

- Script import for TXT, MD, RST, and CSV-like plain text
- PNG, JPG, JPEG, and WEBP import
- Batch image matching and automatic scene type inference
- Text-only, image-only, and text-plus-image layouts
- Text wrapping, font fitting, scene splitting, and manual scene editing
- Scene insertion, deletion, drag reordering, move controls, and selection
- Low-resolution animated preview with pencil, diagonal, and contour effects
- Per-scene and full-project duration, drawing, texture, resolution, and FPS settings
- WAV, MP3, M4A, AAC, FLAC, and OGG import
- Individual scene MP4 export and complete MP4 export
- Audio mixing and green chromakey MP4 export
- JSON `.skvp` project saving, media asset copying, loading, and 30-second autosave
- Background rendering thread, progress reporting, cancellation, and error dialogs
- Hotkeys, dark desktop UI, timeline-like preview controls, status, and notification areas
- Atomic project writes and temporary output cleanup patterns
- Extensible effect registry for future sand and mask effects

## Validation cycle 1

- Python syntax compilation passed.
- Dependency imports passed.
- `python -m pip check` passed with no broken requirements.
- Initial test suite passed: 10 tests.
- FFmpeg availability and architecture were checked.

## Validation cycle 2

- Python syntax compilation passed again after changes.
- UI smoke test passed with Qt offscreen rendering.
- Asset persistence test passed.
- Final test suite passed: 12 tests.
- Real 640x360 MP4 rendering passed.
- Real MP4 rendering with generated WAV audio mixing passed.
- PyInstaller packaging started successfully after adding pinned `setuptools`; a Linux-side build artifact was generated for validation only.

## Remaining limitations

- Mojave hardware and macOS 10.14 runtime behavior were not directly executed in this Linux environment.
- PyInstaller 5.13.2 and the pinned dependency set must be built and tested again on a real Intel Mac.
- The GitHub workflow currently validates on `macos-12`, not Mojave; macOS 10.14 does not have a standard current hosted runner.
- FFmpeg must be installed and discoverable by `PATH` for source builds.
- Project portability copies media into a sibling `.assets` directory, but path conflicts with duplicate media names are not guaranteed to be collision-free.
- A Mac `.app` needs code signing and notarization before distribution outside developer or user-trusted environments.

## Mojave build

On an Intel Mac running macOS 10.14 Mojave:

```bash
brew install python@3.9 ffmpeg
./install.sh
./run.sh
./build.sh
open dist/SketchVideoStudio.app
```

Before distribution, sign and notarize the app with Apple Developer credentials.
