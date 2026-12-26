package com.boblixian.sketchvideo.presentation

import android.content.Context
import java.util.Locale

enum class AppLanguage(val code: String) {
    RU("ru"),
    EN("en"),
}

object AppLanguageStore {
    private const val PREFERENCES = "sketchvideo_language"
    private const val KEY = "language"

    fun get(context: Context): AppLanguage =
        runCatching {
            AppLanguage.valueOf(
                context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                    .getString(KEY, defaultLanguage(context).name)
                    .orEmpty(),
            )
        }.getOrDefault(defaultLanguage(context))

    fun set(context: Context, language: AppLanguage) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, language.name)
            .apply()
    }

    private fun defaultLanguage(context: Context): AppLanguage =
        if (Locale.getDefault().language == "ru") AppLanguage.RU else AppLanguage.RU
}
