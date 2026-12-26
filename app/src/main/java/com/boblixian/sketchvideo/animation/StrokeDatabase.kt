package com.boblixian.sketchvideo.animation

object StrokeDatabase {
    fun glyphFor(character: Char): VectorGlyph? = GlyphLibrary.get(character)

    fun supports(character: Char): Boolean = GlyphLibrary.contains(character)
}
