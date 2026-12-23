package com.boblixian.sketchvideo.ai

import java.util.UUID
import com.boblixian.sketchvideo.domain.ScriptRequest
import com.boblixian.sketchvideo.domain.SceneLayout
import com.boblixian.sketchvideo.domain.StudioScene

object ScriptWriter {
    fun writeOffline(request: ScriptRequest): List<StudioScene> {
        val topic = request.topic.trim().ifBlank { request.title.trim().ifBlank { "a new idea" } }
        val beats = listOf(
            "Start with a clear question: what should the viewer understand about $topic?",
            "Introduce the key idea behind $topic using one simple example.",
            "Show how the idea works, one step at a time, and connect each step to the next.",
            "Recap the main takeaway about $topic and invite the viewer to explore further.",
        )
        return (0 until request.sceneCount.coerceIn(1, 12)).map { index ->
            StudioScene(
                id = UUID.randomUUID().toString(),
                title = "Scene ${index + 1}",
                narration = beats[index % beats.size],
                durationSeconds = 5,
                layout = SceneLayout.TEXT_ONLY,
            )
        }
    }
}
