package com.boblixian.sketchvideo.animation

data class StrokePoint(val x: Float, val y: Float)

data class GlyphStroke(val points: List<StrokePoint>) {
    init {
        require(points.size >= 2)
    }
}

data class VectorGlyph(
    val advance: Float,
    val strokes: List<GlyphStroke>,
    val joinsNext: Boolean = true,
)

data class PlannedStroke(
    val points: List<StrokePoint>,
    val characterIndex: Int,
    val variation: Float,
)

data class HandwritingPlan(
    val strokes: List<PlannedStroke>,
    val lineCount: Int,
    val layoutWidth: Float,
    val layoutHeight: Float,
    val unsupportedCharacters: Set<Char>,
)

data class TimedStroke(
    val stroke: PlannedStroke,
    val startsAtMillis: Long,
    val endsAtMillis: Long,
    val liftedUntilMillis: Long,
)

data class TimedHandwritingPlan(
    val strokes: List<TimedStroke>,
    val durationMillis: Long,
)

data class PenPosition(val x: Float, val y: Float, val isDown: Boolean)

object StrokeMotionProfile {
    fun progress(elapsedFraction: Float, characterIndex: Int, strokeIndex: Int, variation: Float): Float {
        val fraction = elapsedFraction.coerceIn(0f, 1f)
        val seed = ((characterIndex * 17 + strokeIndex * 31) % 23).toFloat() / 23f
        val amount = variation.coerceIn(0f, .5f)

        val easeIn = fraction * fraction * (3f - 2f * fraction)
        val startPause = java.lang.Math.pow(
            fraction.coerceIn(0f, 1f).toDouble(),
            1.08 + seed.toDouble() * .12,
        ).toFloat()
        val handPulse = kotlin.math.sin(fraction * Math.PI).toFloat() *
            kotlin.math.sin((seed + strokeIndex * .37f) * 12f).toFloat() * amount * .025f
        val endSlowdown = 1f - java.lang.Math.pow(
            (1f - fraction).coerceIn(0f, 1f).toDouble(),
            1.14 + amount.toDouble() * .35,
        ).toFloat()
        val mixed = easeIn * .28f + startPause * .42f + endSlowdown * .30f
        return (mixed + handPulse).coerceIn(0f, 1f)
    }
}
