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
)

@Serializable
enum class SceneLayout { TEXT_ONLY, IMAGE_ONLY, TEXT_AND_IMAGE }

@Serializable
enum class DrawingStyle { PENCIL }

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
