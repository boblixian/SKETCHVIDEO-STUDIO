# SketchVideo Studio

SketchVideo Studio includes a native Android app and an offline desktop application for building pencil-style whiteboard animation videos. The Android project lives in `app/` and is a Kotlin/Jetpack Compose application; it is not a WebView.

## Android app

The Android app supports Android 8.0+ (API 26), ARM64 and other Android ABIs supported by the device's H.264 encoder. It provides Room-backed projects and a manual-first scene editor: write or revise every title and narration, import a plain-text script (blank paragraphs become scenes), add/reorder/duplicate/delete scenes, import multiple images, choose text/image layouts, and tune scene duration, handwriting time, text size/color, background, pen tool, handwriting style, stroke width, slant, letter/word spacing, movement smoothness, natural variation, pauses, image scale/rotation, and cut/fade transitions. Narration uses a dedicated vector centerline glyph/stroke engine; each glyph is a sequence of pen-down paths, with pen-up pauses, an animated pen tip, deterministic per-letter variation, and automatic line wrapping. Preview a selected scene and export the entire timeline as 720p/1080p MP4 at 24/30 fps in a cancellable background job.

Build a debug APK with Android Studio or from a machine with JDK 17 and Android SDK Platform 35:

```bash
./gradlew testDebugUnitTest assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions also builds and uploads this APK for Android-related pushes and pull requests.

**Android limitations:** handwriting is synthesized from hand-authored single-line vector centerline glyphs, not captured human motion or a learned handwriting model. Most capital letters have their own trajectories; several share compatible glyph shapes, and uncommon Unicode characters are reported as unsupported rather than silently omitted. The six style presets alter stroke geometry, slant, spacing, connection behavior, and timing, but are not six independent handwriting datasets. Offline script outlines use deterministic templates and do not require a model, but are not an on-device language model. GGUF files can be imported and managed, but this build does not include a llama.cpp/ONNX text-generation runtime. Cloud adapters are implemented for Ollama, Gemini, Anthropic, and OpenAI-compatible endpoints; provider services require the user's own credentials. Android exports currently contain no audio; audio mixing, image generation, local model inference, and a full multi-track keyframe editor are not implemented.

## Desktop app

The desktop app is an offline application for building pencil-style whiteboard animation videos. It imports scripts and images, creates editable scenes, previews hand-drawn animation, mixes local audio, and exports MP4 or green-chromakey video.

## Supported platform

- macOS 10.14 Mojave
- Intel x86_64
- Minimum 4 GB RAM

The downloadable Intel `.app` includes the Python runtime and a Mojave-compatible Intel FFmpeg binary. End users do not need to install Python, Homebrew, FFmpeg, or project dependencies.

## Download and launch (Mac users)

1. Download the latest **SketchVideoStudio-macOS-Intel.zip** from [GitHub Releases](https://github.com/boblixian/SKETCHVIDEO-STUDIO/releases/latest).
2. Double-click the ZIP to extract `SketchVideoStudio.app`.
3. Drag the app into **Applications**, then double-click it.
4. On the first launch, macOS may block this unsigned build. Control-click the app, choose **Open**, and confirm **Open** once.

The app is built for Intel x86_64 Macs and targets macOS 10.14 or newer. The release page also includes a SHA-256 checksum file.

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

### Run from source (developers only)

Install Python 3.9:

```bash
/bin/bash -c "$(curl -fsSL https://raw.githubusercontent.com/Homebrew/install/HEAD/install.sh)"
brew install python@3.9
```

Then create an isolated environment:

```bash
cd SKETCHVIDEO-STUDIO
./install.sh
```

```bash
./run.sh
```

Or:

```bash
source .venv/bin/activate
python main.py
```

### Build a macOS application

On an Intel Mac:

```bash
./build.sh
open dist/SketchVideoStudio.app
```

The GitHub Actions workflow builds an Intel app bundle, packages it as a ZIP, and publishes it as a downloadable Release whenever a `v*` tag is pushed. Builds target Mojave and use an Intel FFmpeg wheel marked for macOS 10.9+; the workflow runner is newer, so the finished app must still be verified on a real Mojave Mac.

Unsigned downloads trigger macOS Gatekeeper on first launch. A signed and notarized release requires the maintainer's Apple Developer ID and notarization credentials.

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

Rendering uses the bundled FFmpeg binary; no system FFmpeg installation is required.

The test suite validates project persistence, script splitting, scene matching, layout, animation, audio validation, and FFmpeg command assembly. Actual MP4 encoding should be verified on the target macOS hardware.
