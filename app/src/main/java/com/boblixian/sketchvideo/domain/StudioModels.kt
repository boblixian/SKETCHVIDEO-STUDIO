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
