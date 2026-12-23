package com.boblixian.sketchvideo.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.boblixian.sketchvideo.domain.ScriptRequest

class ScriptWriterTest {
    @Test
    fun createsRequestedNumberOfEditableScenesAboutTopic() {
        val scenes = ScriptWriter.writeOffline(ScriptRequest("Water cycle", "the water cycle", sceneCount = 3))

        assertEquals(3, scenes.size)
        assertTrue(scenes.all { it.narration.contains("water cycle", ignoreCase = true) })
        assertEquals(3, scenes.map { it.id }.distinct().size)
    }

    @Test
    fun clampsSceneCountAndUsesTitleWhenTopicIsBlank() {
        val scenes = ScriptWriter.writeOffline(ScriptRequest("Solar energy", " ", sceneCount = 0))

        assertEquals(1, scenes.size)
        assertTrue(scenes.first().narration.contains("Solar energy"))
    }
}
