package com.boblixian.sketchvideo.domain

object ScriptImporter {
    fun split(text: String): List<String> =
        text.replace("\r\n", "\n")
            .split(Regex("\n\\s*\n"))
            .map { it.trim() }
            .filter(String::isNotBlank)
}
