package com.boblixian.sketchvideo.animation

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import com.boblixian.sketchvideo.domain.PenTool
import kotlin.math.max

class PreparedHandwritingPlan internal constructor(
    internal val strokes: List<PreparedStroke>,
    val durationMillis: Long,
)

class PreparedStroke internal constructor(
    internal val path: Path,
    internal val measure: PathMeasure,
    internal val startsAtMillis: Long,
    internal val endsAtMillis: Long,
)

object HandwritingRenderer {
    fun prepare(
        plan: TimedHandwritingPlan,
        smoothness: Float,
        offsetX: Float = 0f,
        offsetY: Float = 0f,
    ): PreparedHandwritingPlan = PreparedHandwritingPlan(
        strokes = plan.strokes.mapNotNull { timed ->
            val path = smoothPath(timed.stroke.points, offsetX, offsetY, smoothness)
            val measure = PathMeasure(path, false)
            if (measure.length <= 0f) null else PreparedStroke(path, measure, timed.startsAtMillis, timed.endsAtMillis)
        },
        durationMillis = plan.durationMillis,
    )

    fun draw(
        canvas: Canvas,
        plan: PreparedHandwritingPlan,
        elapsedMillis: Long,
        inkColor: Int,
        thickness: Float,
        tool: PenTool,
        showPenTip: Boolean = true,
    ) {
        val elapsed = elapsedMillis.coerceIn(0L, plan.durationMillis)
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.STROKE
            strokeWidth = StylePresets.strokeWidth(tool, thickness)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            when (tool) {
                PenTool.BALLPOINT -> alpha = 238
                PenTool.GEL -> strokeWidth *= .92f
                PenTool.PENCIL -> alpha = 190
                PenTool.MARKER -> alpha = 175
            }
        }
        var penStroke: PreparedStroke? = null
        var penProgress = 0f

        plan.strokes.forEachIndexed { strokeIndex, stroke ->
            if (elapsed < stroke.startsAtMillis) return@forEachIndexed
            val length = stroke.measure.length
            if (length <= 0f) return@forEachIndexed
            when {
                elapsed >= stroke.endsAtMillis -> {
                    canvas.drawPath(stroke.path, basePaint)
                    if (strokeIndex == plan.strokes.lastIndex) {
                        penStroke = stroke
                        penProgress = 1f
                    }
                }
                else -> {
                    val progress = ((elapsed - stroke.startsAtMillis).toFloat() /
                        (stroke.endsAtMillis - stroke.startsAtMillis).coerceAtLeast(1L)).coerceIn(0f, 1f)
                    val easedProgress = StrokeMotionProfile.progress(
                        progress,
                        strokeIndex / 7,
                        strokeIndex,
                        0.12f,
                    )
                    drawPressureAwareSegment(
                        canvas,
                        stroke.measure,
                        length * easedProgress,
                        basePaint,
                        tool,
                        strokeIndex,
                    )
                    penStroke = stroke
                    penProgress = easedProgress
                }
            }
        }
        if (showPenTip && penStroke != null) {
            val position = FloatArray(2)
            val measure = penStroke.measure
            val length = measure.length
            if (measure.getPosTan(length * penProgress, position, null)) {
                drawPenTip(canvas, position[0], position[1], inkColor, thickness, tool)
            }
        } else if (showPenTip) {
            val nextIndex = plan.strokes.indexOfFirst { it.startsAtMillis > elapsed }
            if (nextIndex > 0) {
                val previous = plan.strokes[nextIndex - 1]
                val next = plan.strokes[nextIndex]
                val gap = next.startsAtMillis - previous.endsAtMillis
                if (gap > 0L && elapsed in previous.endsAtMillis..next.startsAtMillis) {
                    val amount = (elapsed - previous.endsAtMillis).toFloat() / gap
                    val from = FloatArray(2)
                    val to = FloatArray(2)
                    if (previous.measure.getPosTan(previous.measure.length, from, null) &&
                        next.measure.getPosTan(0f, to, null)
                    ) {
                        drawLiftedPenTip(
                            canvas,
                            from[0] + (to[0] - from[0]) * amount,
                            from[1] + (to[1] - from[1]) * amount,
                            inkColor,
                            thickness,
                        )
                    }
                }
            }
        }
    }

    private fun drawPressureAwareSegment(
        canvas: Canvas,
        measure: PathMeasure,
        visibleLength: Float,
        basePaint: Paint,
        tool: PenTool,
        strokeIndex: Int,
    ) {
        if (visibleLength <= 0f) return
        val segmentCount = kotlin.math.ceil(visibleLength / 10f).toInt().coerceIn(1, 48)
        val seed = (strokeIndex * 0.618f) % 1f

        for (segment in 0 until segmentCount) {
            val from = visibleLength * segment / segmentCount
            val to = visibleLength * (segment + 1) / segmentCount
            val center = (segment + .5f) / segmentCount
            val pressure = .72f +
                .28f * kotlin.math.sin(center * Math.PI).toFloat() +
                .06f * kotlin.math.sin((center + seed) * 18f).toFloat()
            val segmentPaint = Paint(basePaint)
            val toolFactor = when (tool) {
                PenTool.BALLPOINT -> .94f
                PenTool.GEL -> 1.02f
                PenTool.PENCIL -> .82f
                PenTool.MARKER -> 1.18f
            }
            segmentPaint.strokeWidth = basePaint.strokeWidth * pressure.coerceIn(.58f, 1.12f) * toolFactor
            val segmentPath = Path()
            measure.getSegment(from, to, segmentPath, true)
            canvas.drawPath(segmentPath, segmentPaint)
        }
    }

    private fun smoothPath(
        points: List<StrokePoint>,
        offsetX: Float,
        offsetY: Float,
        smoothness: Float,
    ): Path {
        val path = Path()
        if (points.isEmpty()) return path
        path.moveTo(points.first().x + offsetX, points.first().y + offsetY)
        if (points.size == 2 || smoothness <= .01f) {
            points.drop(1).forEach { path.lineTo(it.x + offsetX, it.y + offsetY) }
            return path
        }
        val softness = smoothness.coerceIn(0f, 1f)
        for (index in 1 until points.lastIndex) {
            val current = points[index]
            val next = points[index + 1]
            val midX = current.x + (next.x - current.x) * .5f
            val midY = current.y + (next.y - current.y) * .5f
            path.quadTo(
                current.x + offsetX,
                current.y + offsetY,
                current.x + (midX - current.x) * softness + offsetX,
                current.y + (midY - current.y) * softness + offsetY,
            )
        }
        points.last().also { path.lineTo(it.x + offsetX, it.y + offsetY) }
        return path
    }

    private fun drawPenTip(
        canvas: Canvas,
        x: Float,
        y: Float,
        inkColor: Int,
        thickness: Float,
        tool: PenTool,
    ) {
        val radius = max(3f, thickness * when (tool) {
            PenTool.BALLPOINT -> .72f
            PenTool.GEL -> .9f
            PenTool.PENCIL -> .8f
            PenTool.MARKER -> 1.35f
        })
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.FILL
            alpha = if (tool == PenTool.PENCIL) 205 else 255
        }
        when (tool) {
            PenTool.BALLPOINT -> canvas.drawCircle(x, y, radius, paint)
            PenTool.GEL -> {
                canvas.drawCircle(x, y, radius, paint)
                paint.color = android.graphics.Color.WHITE
                paint.alpha = 210
                canvas.drawCircle(x - radius * .22f, y - radius * .22f, radius * .32f, paint)
            }
            PenTool.PENCIL -> {
                val nib = Path().apply {
                    moveTo(x, y)
                    lineTo(x - radius, y - radius * 2.5f)
                    lineTo(x + radius, y - radius * 2.5f)
                    close()
                }
                canvas.drawPath(nib, paint)
            }
            PenTool.MARKER -> {
                val cap = Paint(paint).apply { color = inkColor; alpha = 190 }
                canvas.drawRoundRect(RectF(x - radius, y - radius, x + radius, y + radius), 1f, 1f, cap)
            }
        }
    }

    private fun drawLiftedPenTip(canvas: Canvas, x: Float, y: Float, inkColor: Int, thickness: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.STROKE
            strokeWidth = max(1.5f, thickness * .35f)
            alpha = 160
        }
        canvas.drawCircle(x, y, max(3f, thickness * .8f), paint)
    }
}
