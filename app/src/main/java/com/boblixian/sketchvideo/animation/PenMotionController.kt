package com.boblixian.sketchvideo.animation

object PenMotionController {
    fun positionAt(plan: TimedHandwritingPlan, elapsedMillis: Long): PenPosition? {
        val elapsed = elapsedMillis.coerceIn(0L, plan.durationMillis)
        val current = plan.strokes.firstOrNull { elapsed in it.startsAtMillis until it.endsAtMillis }
        if (current == null) {
            val nextIndex = plan.strokes.indexOfFirst { it.startsAtMillis > elapsed }
            if (nextIndex <= 0) return null
            val previous = plan.strokes[nextIndex - 1]
            val next = plan.strokes[nextIndex]
            val gap = next.startsAtMillis - previous.endsAtMillis
            if (gap <= 0L || elapsed !in previous.endsAtMillis..next.startsAtMillis) return null
            val rawProgress = (elapsed - previous.endsAtMillis).toFloat() / gap
            val progress = smoothTravel(rawProgress)
            val from = previous.stroke.points.last()
            val to = next.stroke.points.first()
            val midpointX = (from.x + to.x) * .5f
            val midpointY = (from.y + to.y) * .5f - kotlin.math.min(18f, kotlin.math.abs(to.x - from.x) * .12f)
            return PenPosition(
                quadraticPoint(from.x, midpointX, to.x, progress),
                quadraticPoint(from.y, midpointY, to.y, progress),
                isDown = false,
            )
        }
        val rawProgress = (elapsed - current.startsAtMillis).toFloat() /
            (current.endsAtMillis - current.startsAtMillis).coerceAtLeast(1L)
        val progress = StrokeMotionProfile.progress(
            rawProgress.coerceIn(0f, 1f),
            current.stroke.characterIndex,
            plan.strokes.indexOf(current),
            current.stroke.variation,
        )
        val points = current.stroke.points
        val lengths = points.zipWithNext().map { (a, b) ->
            TimingEngine.polylineLength(listOf(a, b))
        }
        val totalLength = lengths.sum().coerceAtLeast(.001f)
        var remaining = totalLength * progress.coerceIn(0f, 1f)
        for (index in lengths.indices) {
            val segmentLength = lengths[index]
            if (remaining <= segmentLength || index == lengths.lastIndex) {
                val amount = if (segmentLength <= 0f) 1f else (remaining / segmentLength).coerceIn(0f, 1f)
                val start = points[index]
                val end = points[index + 1]
                return PenPosition(
                    start.x + (end.x - start.x) * amount,
                    start.y + (end.y - start.y) * amount,
                    isDown = true,
                )
            }
            remaining -= segmentLength
        }
        return points.lastOrNull()?.let { PenPosition(it.x, it.y, isDown = true) }
    }

    private fun smoothTravel(value: Float): Float {
        val fraction = value.coerceIn(0f, 1f)
        return fraction * fraction * (3f - 2f * fraction)
    }

    private fun quadraticPoint(start: Float, control: Float, end: Float, fraction: Float): Float {
        val inverse = 1f - fraction
        return inverse * inverse * start + 2f * inverse * fraction * control + fraction * fraction * end
    }
}
