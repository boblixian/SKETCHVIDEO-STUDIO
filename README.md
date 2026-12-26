# SketchVideo Studio

SketchVideo Studio — нативное Android-приложение для создания рукописных whiteboard-анимаций и монтажа видео.

## Platform

- Android 8.0+ (API 26)
- ARM64 and other Android ABIs supported by the device
- Kotlin and Jetpack Compose
- Material 3
- Room, Coroutines, WorkManager
- MediaCodec H.264 export

## Features

- Русский интерфейс с переключением на английский
- Перетаскиваемые текстовые и изображения-слои
- Цветной и градиентный фон, изображение и зелёный хромакей для прозрачного фона
- Простое удаление одноцветного фона с сохранением альфа-канала PNG
- Монтажная линейка сцен, копирование, перемещение, дублирование и экспорт
- Каталог реальных GGUF-моделей Hugging Face с загрузкой с возможностью паузы

- Manual scene creation and editing
- Russian and English narration
- Stroke-based handwriting preview and MP4 export
- Ballpoint, gel pen, pencil and marker rendering
- Six handwriting styles
- Live pen-tip, pen-up travel and stroke timing
- Text wrapping, letter/word spacing and natural variation
- Image import, scaling and rotation
- 720p and 1080p MP4 export at 24 or 30 FPS
- Cut and fade scene transitions
- Room-backed project persistence
- Offline script outline generation
- Ollama, Gemini, Anthropic and OpenAI-compatible AI adapters

## Build

Requirements:

- JDK 17
- Android SDK Platform 35
- Android SDK Build Tools 35.0.0

```bash
./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest
```

The debug APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

GitHub Actions builds and tests the app with Android API 35 and uploads the APK and handwriting sample videos as artifacts.

## Android limitations

Handwriting is synthesized from authored vector centerline glyphs. It is not a captured or learned model of a real person's handwriting. GGUF import is available, but no llama.cpp or ONNX text-generation runtime is bundled. MP4 export does not yet mix audio.
