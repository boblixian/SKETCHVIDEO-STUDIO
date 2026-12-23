package com.boblixian.sketchvideo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.boblixian.sketchvideo.presentation.SketchVideoApp
import com.boblixian.sketchvideo.presentation.StudioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            StudioTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SketchVideoApp()
                }
            }
        }
    }
}
