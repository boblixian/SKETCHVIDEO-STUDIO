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
