package com.boblixian.sketchvideo.animation

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.boblixian.sketchvideo.domain.HandwritingStyle
import com.boblixian.sketchvideo.domain.PenTool
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HandwritingRenderInstrumentedTest {
    @Test
    fun rendersProgressiveHandwritingFramesForRussianAndEnglishSamples() {
        val examples = listOf(
            "Привет, как дела?",
            "Сегодня мы поговорим о космосе.",
            "Это пример настоящего рукописного текста.",
            "Hello! This is a handwriting animation test.",
            "Москва — столица России. 2026 год.",
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        examples.forEachIndexed { sampleIndex, text ->
            val layout = TextLayoutEngine.layout(
                HandwritingLayoutOptions(
                    text = text,
                    width = 1_100f,
                    height = 500f,
                    textSize = 48f,
                    style = HandwritingStyle.NATURAL,
                ),
            )
            assertTrue(layout.unsupportedCharacters.isEmpty())
            val timed = StrokeSequencer.sequence(layout, 4_000L, 25, HandwritingStyle.NATURAL)
            val penStart = requireNotNull(PenMotionController.positionAt(timed, 0L))
            assertTrue("Missing initial pen position for sample $sampleIndex.", penStart.isDown)
            val prepared = HandwritingRenderer.prepare(timed, .72f, 80f, 100f)
            val inkPixels = IntArray(FRAME_COUNT)

            repeat(FRAME_COUNT) { frame ->
                val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)
                val elapsed = frame * timed.durationMillis / (FRAME_COUNT - 1)
                HandwritingRenderer.draw(
                    canvas = canvas,
                    plan = prepared,
                    elapsedMillis = elapsed,
                    inkColor = Color.rgb(35, 39, 48),
                    thickness = 3f,
                    tool = PenTool.BALLPOINT,
                )
                if (frame == 0 || frame == 15 || frame == FRAME_COUNT - 1) {
                    inkPixels[frame] = countInk(bitmap)
                }
                if (frame == 0) {
                    assertPenTipAt(bitmap, penStart.x + 80f, penStart.y + 100f)
                }
                val relativePath = "Pictures/SketchVideoHandwriting/sample_$sampleIndex"
                val uri = context.contentResolver.insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, "frame_${frame.toString().padStart(3, '0')}.png")
                        put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    },
                ) ?: error("Could not create a sample frame in MediaStore.")
                val saved = context.contentResolver.openOutputStream(uri)
                    ?.use { stream -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream) } == true
                check(saved) { "Could not write sample frame to MediaStore." }
                bitmap.recycle()
            }
            assertTrue("Sample $sampleIndex did not draw strokes over time.", inkPixels[15] > inkPixels[0])
            assertTrue("Sample $sampleIndex did not finish its vector strokes.", inkPixels.last() > inkPixels[15])
        }
    }

    private fun countInk(bitmap: Bitmap): Int {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.count { Color.red(it) < 200 && Color.green(it) < 200 && Color.blue(it) < 200 }
    }

    private fun assertPenTipAt(bitmap: Bitmap, x: Float, y: Float) {
        var found = false
        for (dy in -5..5) {
            for (dx in -5..5) {
                val pixelX = (x.toInt() + dx).coerceIn(0, bitmap.width - 1)
                val pixelY = (y.toInt() + dy).coerceIn(0, bitmap.height - 1)
                if (Color.red(bitmap.getPixel(pixelX, pixelY)) < 200) found = true
            }
        }
        assertTrue("Pen tip is not rendered at the start of the first stroke.", found)
    }

    private companion object {
        const val WIDTH = 1_280
        const val HEIGHT = 720
        const val FRAME_COUNT = 60
    }
}
