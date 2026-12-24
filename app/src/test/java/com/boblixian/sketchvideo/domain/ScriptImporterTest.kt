package com.boblixian.sketchvideo.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ScriptImporterTest {
    @Test
    fun splitsParagraphsAndIgnoresEmptyLines() {
        assertEquals(
            listOf("Opening scene", "Second scene"),
            ScriptImporter.split("  Opening scene  \r\n\r\n\r\nSecond scene\n\n"),
        )
    }
}
