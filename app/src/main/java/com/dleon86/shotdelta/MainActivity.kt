package com.dleon86.shotdelta

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dleon86.shotdelta.ui.ShotDeltaNav
import com.dleon86.shotdelta.ui.appContainer
import com.dleon86.shotdelta.ui.theme.ShotDeltaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val colorblind by appContainer().settings.colorblind.collectAsStateWithLifecycle(false)
            ShotDeltaTheme(colorblind) { ShotDeltaNav() }
        }
    }
}
