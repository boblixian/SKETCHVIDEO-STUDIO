package com.boblixian.sketchvideo.animation

import com.boblixian.sketchvideo.domain.HandwritingStyle

object StrokeSequencer {
    fun sequence(
        plan: HandwritingPlan,
        durationMillis: Long,
        pauseMillis: Int,
        style: HandwritingStyle,
    ): TimedHandwritingPlan = TimingEngine.sequence(plan, durationMillis, pauseMillis, style)
}
