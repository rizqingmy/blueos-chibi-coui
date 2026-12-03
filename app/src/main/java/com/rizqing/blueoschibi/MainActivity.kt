package com.rizqing.blueoschibi

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.rizqing.blueoschibi.data.ChibiPrefs
import com.rizqing.blueoschibi.ui.BlueOSChibiTheme
import com.rizqing.blueoschibi.ui.MainScreen
import com.rizqing.blueoschibi.ui.MochyMusicIntro
import com.rizqing.blueoschibi.ui.OnboardingScreen
import com.rizqing.blueoschibi.ui.isThemeDark

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            var config by remember { mutableStateOf(ChibiPrefs.load(this)) }
            var showIntro by remember { mutableStateOf(true) }

            BlueOSChibiTheme(config = config) {
                val darkMode = isThemeDark(config)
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

                Crossfade(
                    targetState = showIntro,
                    animationSpec = tween(durationMillis = 420),
                    label = "intro_to_main",
                ) { intro ->
                    if (intro) {
                        MochyMusicIntro(
                            config = config,
                            onFinished = { showIntro = false },
                        )
                    } else if (!config.hasCompletedOnboarding) {
                        OnboardingScreen(
                            config = config,
                            onConfigChange = { config = it },
                            onFinished = { config = ChibiPrefs.load(this@MainActivity) },
                        )
                    } else {
                        MainScreen(
                            config = config,
                            openOtaOnLaunch = intent?.getBooleanExtra("open_ota", false) == true,
                            onConfigChange = { config = it },
                        )
                    }
                }
            }
        }
    }
}
