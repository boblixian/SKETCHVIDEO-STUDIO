package com.boblixian.sketchvideo.animation

import com.boblixian.sketchvideo.domain.HandwritingStyle
import kotlin.math.sin

data class HandwritingLayoutOptions(
    val text: String,
    val width: Float,
    val height: Float,
    val textSize: Float,
    val style: HandwritingStyle = HandwritingStyle.NATURAL,
    val slant: Float = .12f,
    val letterSpacing: Float = .08f,
    val wordSpacing: Float = .55f,
    val variation: Float = .12f,
)

object TextLayoutEngine {
    fun layout(options: HandwritingLayoutOptions): HandwritingPlan {
        require(options.width > 0f && options.height > 0f && options.textSize > 0f)
        val preset = StylePresets.forStyle(options.style)
        val strokes = mutableListOf<PlannedStroke>()
        val unsupported = linkedSetOf<Char>()
        val size = options.textSize.coerceIn(8f, options.height / 2f)
        val glyphScale = size * preset.widthScale
        val lineHeight = size * 1.62f
        val tracking = (options.letterSpacing.coerceIn(-.2f, .8f) + preset.tracking) * size
        val effectiveSlant = (options.slant + preset.slant).coerceIn(-.15f, .48f)
        var cursorX = 0f
        var line = 0
        var maxX = 0f
        var glyphIndex = 0
        var previousLast: StrokePoint? = null
        val availableWidth = options.width.coerceAtLeast(size)

        fun nextLine() {
            maxX = maxOf(maxX, cursorX)
            cursorX = 0f
            line++
            previousLast = null
        }

        options.text.forEachIndexed { textIndex, character ->
            if (character == '\n' || character == '\r') {
                if (character == '\n') nextLine()
                return@forEachIndexed
            }
            if (character == '\t') {
                cursorX += glyphScale * 1.84f
                previousLast = null
                return@forEachIndexed
            }
            val glyph = StrokeDatabase.glyphFor(character)
            if (glyph == null) {
                unsupported += character
                val fallback = StrokeDatabase.glyphFor('?')!!
                appendGlyph(
                    fallback,
                    character,
                    options,
                    strokes,
                    cursorX,
                    line,
                    glyphIndex,
                    glyphScale,
                    lineHeight,
                    effectiveSlant,
                    preset.baselineWobble,
                    previousLast,
                )
                cursorX += fallback.advance * glyphScale + tracking
                previousLast = null
                glyphIndex++
                return@forEachIndexed
            }
            val beginsWord = character != ' ' &&
                (textIndex == 0 || options.text[textIndex - 1].isWhitespace())
            if (beginsWord && cursorX > 0f) {
                val word = options.text.substring(textIndex).takeWhile { !it.isWhitespace() }
                val wordWidth = word.sumOf { next ->
                    val nextGlyph = StrokeDatabase.glyphFor(next)
                    (nextGlyph?.advance ?: .72f).toDouble()
                }.toFloat() * glyphScale + word.length * tracking
                if (wordWidth <= availableWidth && cursorX + wordWidth > availableWidth) nextLine()
            }
            if (character != ' ' && cursorX > 0f && cursorX + glyph.advance * glyphScale > availableWidth) {
                nextLine()
            }
            if (character == ' ') {
                cursorX += glyph.advance * glyphScale + tracking +
                    options.wordSpacing.coerceIn(.2f, 1.8f) * size
                previousLast = null
                glyphIndex++
                return@forEachIndexed
            }
            val firstStroke = strokes.size
            appendGlyph(
                glyph,
                character,
                options,
                strokes,
                cursorX,
                line,
                glyphIndex,
                glyphScale,
                lineHeight,
                effectiveSlant,
                preset.baselineWobble,
                previousLast,
            )
            if (strokes.size > firstStroke) previousLast = strokes.last().points.last()
            cursorX += glyph.advance * glyphScale + tracking
            maxX = maxOf(maxX, cursorX)
            glyphIndex++
        }
        val usedHeight = (line + 1) * lineHeight
        require(usedHeight <= options.height + lineHeight * .15f) {
            "Handwritten text does not fit in this scene. Increase its duration or split it into more scenes."
        }
        return HandwritingPlan(
            strokes = strokes,
            lineCount = line + 1,
            layoutWidth = maxX.coerceAtMost(availableWidth),
            layoutHeight = usedHeight,
            unsupportedCharacters = unsupported,
        )
    }

    private fun appendGlyph(
        glyph: VectorGlyph,
        character: Char,
        options: HandwritingLayoutOptions,
        output: MutableList<PlannedStroke>,
        x: Float,
        line: Int,
        glyphIndex: Int,
        scale: Float,
        lineHeight: Float,
        slant: Float,
        wobble: Float,
        previousLast: StrokePoint?,
    ) {
        val amount = options.variation.coerceIn(0f, .5f)
        val seed = glyphIndex.toFloat() * 12.9898f + character.code * .071f
        val widthVariation = 1f + sin(seed) * amount * .11f
        val baselineVariation = sin(seed * 1.73f) * amount * lineHeight * wobble
        val preset = StylePresets.forStyle(options.style)
        val characterSlant = slant + sin(seed * 2.13f) * amount * .05f
        val shapeBend = preset.trajectoryBend + sin(seed * .91f) * amount * .08f
        val baseline = line * lineHeight + baselineVariation
        val glyphStrokes = glyph.strokes.map { stroke ->
            stroke.points.map { point ->
                val y = point.y
                val pointX = point.x
                StrokePoint(
                    x = x + pointX * scale * widthVariation +
                        (1f - y.coerceIn(0f, 1f)) * scale * characterSlant +
                        kotlin.math.sin(y * Math.PI).toFloat() * (pointX - .5f) * scale * shapeBend,
                    y = baseline + y * options.textSize.coerceIn(8f, options.height / 2f) +
                        kotlin.math.sin(pointX * Math.PI).toFloat() * options.textSize * preset.loopSquash,
                )
            }
        }
        if (preset.connectsLetters &&
            previousLast != null && glyphStrokes.isNotEmpty()
        ) {
            val first = glyphStrokes.first().first()
            if (first.x - previousLast.x in 0f..(scale * 1.3f)) {
                output += PlannedStroke(
                    points = listOf(
                        previousLast,
                        StrokePoint((previousLast.x + first.x) / 2f, (previousLast.y + first.y) / 2f),
                        first,
                    ),
                    characterIndex = glyphIndex,
                    variation = amount,
                )
            }
        }
        glyphStrokes.filter { it.size >= 2 }.forEach { points ->
            output += PlannedStroke(points, glyphIndex, amount)
        }
    }
}
