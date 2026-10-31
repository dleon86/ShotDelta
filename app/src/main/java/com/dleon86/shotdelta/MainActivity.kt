package com.dleon86.shotdelta

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.dleon86.shotdelta.ui.ShotDeltaNav
import com.dleon86.shotdelta.ui.theme.ShotDeltaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ShotDeltaTheme { ShotDeltaNav() }
        }
    }
}
