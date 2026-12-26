package com.boblixian.sketchvideo.domain

import kotlinx.serialization.Serializable

@Serializable
data class StudioScene(
    val id: String,
    val title: String,
    val narration: String,
    val imageUri: String? = null,
    val durationSeconds: Int = 5,
    val layout: SceneLayout = SceneLayout.TEXT_ONLY,
    val animation: DrawingStyle = DrawingStyle.PENCIL,
    val drawDurationSeconds: Int = 3,
    val backgroundColor: String = "#FFFFFF",
    val textColor: String = "#32363F",
    val textSizeSp: Int = 34,
    val imageScale: Float = 1f,
    val imageRotationDegrees: Int = 0,
    val transition: SceneTransition = SceneTransition.CUT,
    val handwritingStyle: HandwritingStyle = HandwritingStyle.NATURAL,
    val penTool: PenTool = if (animation == DrawingStyle.MARKER) PenTool.MARKER else PenTool.BALLPOINT,
    val handwritingSlant: Float = 0.12f,
    val handwritingThickness: Float = 3f,
    val letterSpacing: Float = 0.08f,
    val wordSpacing: Float = 0.55f,
    val movementSmoothness: Float = 0.72f,
    val naturalVariation: Float = 0.12f,
    val penPauseMillis: Int = 90,
    val backgroundMode: BackgroundMode = BackgroundMode.COLOR,
    val backgroundUri: String? = null,
    val gradientStart: String = "#FFFFFF",
    val gradientEnd: String = "#DCE6FF",
    val transparentBackground: Boolean = false,
    val textObjects: List<TextOverlay> = emptyList(),
    val imageObjects: List<ImageOverlay> = emptyList(),
)

@Serializable
enum class BackgroundMode {
    COLOR, GRADIENT, IMAGE, VIDEO, TRANSPARENT,
}

@Serializable
enum class TextAnimation {
    NONE, HANDWRITING, FADE, SLIDE,
}

@Serializable
data class TextOverlay(
    val id: String,
    val text: String,
    val x: Float = .5f,
    val y: Float = .5f,
    val scale: Float = 1f,
    val rotationDegrees: Float = 0f,
    val alpha: Float = 1f,
    val color: String = "#32363F",
    val textSizeSp: Int = 34,
    val fontFamily: String = "sans",
    val bold: Boolean = false,
    val strokeWidth: Float = 0f,
    val alignment: String = "CENTER",
    val lineSpacing: Float = 1.15f,
    val letterSpacing: Float = 0f,
    val startMillis: Long = 0,
    val durationMillis: Long = 5_000,
    val animationIn: TextAnimation = TextAnimation.HANDWRITING,
    val animationOut: TextAnimation = TextAnimation.NONE,
)

@Serializable
data class ImageOverlay(
    val id: String,
    val uri: String,
    val x: Float = .5f,
    val y: Float = .5f,
    val scale: Float = 1f,
    val rotationDegrees: Float = 0f,
    val alpha: Float = 1f,
    val startMillis: Long = 0,
    val durationMillis: Long = 5_000,
)

@Serializable
enum class SceneLayout { TEXT_ONLY, IMAGE_ONLY, TEXT_AND_IMAGE }

@Serializable
enum class DrawingStyle { PENCIL, MARKER }

@Serializable
enum class HandwritingStyle {
    SCHOOL, NATURAL, QUICK, SLANTED, PRINTED, CONNECTED_CURSIVE,
}

@Serializable
enum class PenTool { BALLPOINT, GEL, PENCIL, MARKER }

@Serializable
enum class SceneTransition { CUT, FADE }

@Serializable
data class ScriptRequest(
    val title: String,
    val topic: String,
    val sceneCount: Int = 4,
    val language: String = "English",
)

@Serializable
data class ExportProject(
    val title: String,
    val scenes: List<StudioScene>,
    val width: Int = 1280,
    val height: Int = 720,
    val fps: Int = 24,
)
