package com.rizqing.blueoschibi

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.rizqing.blueoschibi.data.ChibiPrefs
import com.rizqing.blueoschibi.ui.BlueOSChibiTheme
import com.rizqing.blueoschibi.ui.MainScreen
import com.rizqing.blueoschibi.ui.isThemeDark

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            var config by remember { mutableStateOf(ChibiPrefs.load(this)) }

            BlueOSChibiTheme(
                themeModeIndex = config.themeMode,
                seedColorIndex = config.seedColorIndex,
            ) {
                val darkMode = isThemeDark(config.themeMode)
                DisposableEffect(darkMode) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkMode },
                        navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkMode },
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        window.isNavigationBarContrastEnforced = false
                    }
                    onDispose {}
                }

                MainScreen(
                    config = config,
                    onConfigChange = { config = it },
                )
            }
        }
    }
}
