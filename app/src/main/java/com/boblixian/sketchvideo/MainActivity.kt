package com.boblixian.sketchvideo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import android.content.Context
import java.util.Locale
import com.boblixian.sketchvideo.presentation.SketchVideoApp
import com.boblixian.sketchvideo.presentation.StudioTheme
import com.boblixian.sketchvideo.presentation.AppLanguage
import com.boblixian.sketchvideo.presentation.AppLanguageStore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyAppLanguage(this)
        setContent {
            StudioTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SketchVideoApp()
                }
            }

            private fun applyAppLanguage(context: Context) {
                val language = AppLanguageStore.get(context)
                val locale = Locale(language.code)
                Locale.setDefault(locale)
                val resources = context.resources
                val configuration = resources.configuration
                configuration.setLocale(locale)
                resources.updateConfiguration(configuration, resources.displayMetrics)
            }
        }
    }
}
