package com.boblixian.sketchvideo.animation

import org.junit.Assert.assertEquals
import org.junit.Test

class TypewriterProgressTest {
    @Test
    fun revealsOneCharacterAtATimeAndClampsProgress() {
        assertEquals(0, TypewriterProgress.visibleCodePoints("draw", -1f))
        assertEquals("d", TypewriterProgress.prefix("draw", TypewriterProgress.visibleCodePoints("draw", .25f)))
        assertEquals("draw", TypewriterProgress.prefix("draw", TypewriterProgress.visibleCodePoints("draw", 2f)))
    }

    @Test
    fun neverSplitsSupplementaryUnicodeCharacters() {
        val text = "A😀B"

        assertEquals("A😀", TypewriterProgress.prefix(text, TypewriterProgress.visibleCodePoints(text, .67f)))
    }
}
