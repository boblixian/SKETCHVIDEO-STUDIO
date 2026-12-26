package com.boblixian.sketchvideo.animation

import com.boblixian.sketchvideo.domain.HandwritingStyle
import kotlin.math.hypot

object TimingEngine {
    fun sequence(
        plan: HandwritingPlan,
        durationMillis: Long,
        pauseMillis: Int,
        style: HandwritingStyle,
    ): TimedHandwritingPlan {
        if (plan.strokes.isEmpty()) return TimedHandwritingPlan(emptyList(), durationMillis.coerceAtLeast(0L))
        val duration = durationMillis.coerceAtLeast(1L)
        val pause = pauseMillis.coerceIn(0, 1_000).toLong()
        val interStrokePause = minOf(pause, duration / (plan.strokes.size * 2L).coerceAtLeast(1L))
        val pauseBudget = interStrokePause * (plan.strokes.size - 1)
        val drawingBudget = (duration - pauseBudget).coerceAtLeast(1L)
        val speedScale = StylePresets.forStyle(style).speedScale
        val weights = plan.strokes.map { stroke ->
            polylineLength(stroke.points).coerceAtLeast(1f) / speedScale
        }
        val totalWeight = weights.sum().coerceAtLeast(1f)
        var cumulativeWeight = 0f
        val sequenced = plan.strokes.mapIndexed { index, stroke ->
            val startsAt = (
                drawingBudget * cumulativeWeight / totalWeight
                ).toLong() + index * interStrokePause
            cumulativeWeight += weights[index]
            val drawingEnd = if (index == plan.strokes.lastIndex) {
                drawingBudget
            } else {
                (drawingBudget * cumulativeWeight / totalWeight).toLong()
            }
            val endsAt = (drawingEnd + index * interStrokePause).coerceAtMost(duration)
            val liftedUntil = if (index == plan.strokes.lastIndex) {
                endsAt
            } else {
                (endsAt + interStrokePause).coerceAtMost(duration)
            }
            TimedStroke(stroke, startsAt.coerceAtMost(duration), endsAt.coerceAtLeast(startsAt).coerceAtMost(duration), liftedUntil)
        }
        return TimedHandwritingPlan(sequenced, duration)
    }

    fun polylineLength(points: List<StrokePoint>): Float =
        points.zipWithNext().sumOf { (first, second) ->
            hypot(second.x - first.x, second.y - first.y).toDouble()
        }.toFloat()
}
