package com.boblixian.sketchvideo.animation

import com.boblixian.sketchvideo.domain.HandwritingStyle
import com.boblixian.sketchvideo.domain.PenTool

data class HandwritingStylePreset(
    val widthScale: Float,
    val slant: Float,
    val tracking: Float,
    val speedScale: Float,
    val connectsLetters: Boolean,
    val baselineWobble: Float,
    val trajectoryBend: Float,
    val loopSquash: Float,
)

object StylePresets {
    fun forStyle(style: HandwritingStyle): HandwritingStylePreset = when (style) {
        HandwritingStyle.SCHOOL -> HandwritingStylePreset(.94f, .04f, .14f, .84f, false, .006f, .10f, .035f)
        HandwritingStyle.NATURAL -> HandwritingStylePreset(1f, .12f, .08f, 1f, false, .014f, .05f, .015f)
        HandwritingStyle.QUICK -> HandwritingStylePreset(.88f, .15f, .04f, 1.55f, false, .025f, -.16f, -.025f)
        HandwritingStyle.SLANTED -> HandwritingStylePreset(.96f, .30f, .07f, .96f, false, .012f, .08f, .01f)
        HandwritingStyle.PRINTED -> HandwritingStylePreset(1.08f, .01f, .12f, .92f, false, .004f, -.04f, 0f)
        HandwritingStyle.CONNECTED_CURSIVE -> HandwritingStylePreset(.94f, .20f, .01f, 1.04f, true, .012f, .18f, .02f)
    }

    fun strokeWidth(tool: PenTool, requested: Float): Float {
        val multiplier = when (tool) {
            PenTool.BALLPOINT -> .88f
            PenTool.GEL -> 1.05f
            PenTool.PENCIL -> .78f
            PenTool.MARKER -> 1.8f
        }
        return requested.coerceIn(1f, 12f) * multiplier
    }
}
