package com.boblixian.sketchvideo.animation

object TypewriterProgress {
    fun visibleCodePoints(text: String, progress: Float): Int =
        (text.codePointCount(0, text.length) * progress.coerceIn(0f, 1f)).toInt()

    fun prefix(text: String, visibleCodePoints: Int): String {
        val count = visibleCodePoints.coerceIn(0, text.codePointCount(0, text.length))
        return text.substring(0, text.offsetByCodePoints(0, count))
    }
}
