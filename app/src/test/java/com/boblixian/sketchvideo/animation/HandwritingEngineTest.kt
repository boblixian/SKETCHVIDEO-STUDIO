package com.boblixian.sketchvideo.animation

import com.boblixian.sketchvideo.domain.HandwritingStyle
import com.boblixian.sketchvideo.domain.PenTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.boblixian.sketchvideo.domain.BackgroundMode
import com.boblixian.sketchvideo.domain.ImageOverlay
import com.boblixian.sketchvideo.domain.TextOverlay

class HandwritingEngineTest {
    private val examples = listOf(
        "Привет, как дела?",
        "Сегодня мы поговорим о космосе.",
        "Это пример настоящего рукописного текста.",
        "Hello! This is a handwriting animation test.",
        "Москва — столица России. 2026 год.",
    )

    @Test
    fun everyRequiredRussianAndEnglishExampleHasVectorStrokesForEveryCharacter() {
        examples.forEach { text ->
            val layout = layout(text)

            assertTrue("$text: ${layout.unsupportedCharacters}", layout.unsupportedCharacters.isEmpty())
            assertTrue("$text should contain individual pen strokes", layout.strokes.size > text.count { it != ' ' })
            assertTrue(layout.strokes.all { stroke -> stroke.points.size >= 2 })
        }
    }

    @Test
    fun coversRussianAndEnglishAlphabetDigitsAndBasicPunctuation() {
        val alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ" +
            "абвгдеёжзийклмнопрстуфхцчшщъыьэюяАБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ" +
            "0123456789.,!?;:-—–()\"'«»/%+=… "

        assertTrue(alphabet.filterNot { StrokeDatabase.supports(it) }.toSet().isEmpty())
        assertTrue(layout(alphabet).unsupportedCharacters.isEmpty())
    }

    @Test
    fun letterPathsAreRealCenterlineStrokesAndCapitalizationChangesGlyphGeometry() {
        val lower = layout("а")
        val upper = layout("А")

        assertTrue(lower.strokes.single().points.size > 4)
        assertEquals(2, upper.strokes.size)
        assertNotEquals(
            lower.strokes.flatMap { it.points },
            upper.strokes.flatMap { it.points },
        )
        assertTrue(StrokeDatabase.supports('ё'))
        assertTrue(StrokeDatabase.supports('Ё'))
    }

    @Test
    fun wrapsLongTextToCanvasAndKeepsExplicitLineBreaks() {
        val plan = TextLayoutEngine.layout(
            HandwritingLayoutOptions(
                text = "Привет мир, это длинная строка\nИ вторая строка",
                width = 180f,
                height = 800f,
                textSize = 32f,
            ),
        )

        assertTrue(plan.lineCount >= 3)
        assertTrue(plan.layoutWidth <= 180f)
        assertEquals(4, TextLayoutEngine.layout(
            HandwritingLayoutOptions("one\ntwo\nthree\nfour", 500f, 500f, 24f),
        ).lineCount)
    }

    @Test
    fun sequenceIncludesVisiblePenDownAndLiftedPauseIntervals() {
        val path = layout("Hi").let {
            StrokeSequencer.sequence(it, 2_000L, 120, HandwritingStyle.NATURAL)
        }
        assertEquals(2_000L, path.durationMillis)
        assertTrue(path.strokes.size >= 3)
        val active = path.strokes.first()
        val midpoint = PenMotionController.positionAt(path, (active.startsAtMillis + active.endsAtMillis) / 2)
        assertTrue(midpoint?.isDown == true)
        val lifted = PenMotionController.positionAt(path, active.endsAtMillis + 1)
        assertTrue(lifted?.isDown == false)
        assertTrue(path.strokes.zipWithNext().any { (a, b) -> b.startsAtMillis > a.endsAtMillis })
    }

    @Test
    fun styleAndToolSettingsAffectTrajectoriesAndInkWidth() {
        val text = "привет мир"
        val natural = layout(text, HandwritingStyle.NATURAL)
        val cursive = layout(text, HandwritingStyle.CONNECTED_CURSIVE)

        assertNotEquals(natural.strokes, cursive.strokes)
        assertTrue(cursive.strokes.size > natural.strokes.size)
        assertTrue(StylePresets.strokeWidth(PenTool.MARKER, 3f) > StylePresets.strokeWidth(PenTool.BALLPOINT, 3f))
    }

    @Test
    fun penMotionSlowsNaturallyAtStrokeEnds() {
        val start = StrokeMotionProfile.progress(0f, 0, 0, .12f)
        val middle = StrokeMotionProfile.progress(.5f, 0, 0, .12f)
        val finish = StrokeMotionProfile.progress(1f, 0, 0, .12f)

        assertEquals(0f, start, .001f)
        assertTrue(middle in .35f.. .65f)
        assertEquals(1f, finish, .001f)
    }

    @Test
    fun unsupportedCharactersAreReportedInsteadOfSilentlyDropped() {
        val plan = layout("Привет ☃")

        assertFalse(plan.unsupportedCharacters.isEmpty())
        assertTrue(plan.strokes.isNotEmpty())
    }

    @Test
    fun textAndImageOverlaysKeepEditableSceneProperties() {
        val text = TextOverlay(
            id = "text-1",
            text = "Привет",
            x = .25f,
            y = .60f,
            scale = 1.25f,
            rotationDegrees = 12f,
            durationMillis = 3_200,
        )
        val image = ImageOverlay(
            id = "image-1",
            uri = "content://test/image",
            x = .75f,
            y = .40f,
            durationMillis = 4_000,
        )

        assertEquals(.25f, text.x, .001f)
        assertEquals(.60f, text.y, .001f)
        assertEquals(12f, text.rotationDegrees, .001f)
        assertEquals(3_200, text.durationMillis)
        assertEquals(.75f, image.x, .001f)
        assertEquals(.40f, image.y, .001f)
        assertTrue(BackgroundMode.entries.contains(BackgroundMode.TRANSPARENT))
    }

    private fun layout(
        text: String,
        style: HandwritingStyle = HandwritingStyle.NATURAL,
    ): HandwritingPlan = TextLayoutEngine.layout(
        HandwritingLayoutOptions(
            text = text,
            width = 1_000f,
            height = 1_000f,
            textSize = 32f,
            style = style,
        ),
    )
}
