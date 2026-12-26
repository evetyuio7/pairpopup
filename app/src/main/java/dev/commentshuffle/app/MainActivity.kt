package dev.commentshuffle.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager

class MainActivity : ComponentActivity() {
    private val reader by viewModels<ReaderViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color(0xFF0E1016),
                    surface = Color(0xFF191D26),
                    onSurface = Color(0xFFF1F4F8),
                    onBackground = Color(0xFFF1F4F8),
                    primary = Color(0xFF70E4C3),
                    onPrimary = Color(0xFF0C3028),
                    onSurfaceVariant = Color(0xFFAAB3C4),
                    outline = Color(0xFF363E4D),
                    error = Color(0xFFFFA69E)
                )
            ) {
                val focus = LocalFocusManager.current
                Box(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                        .safeDrawingPadding().imePadding()
                ) {
                    ReaderScreen(
                        text = reader.input,
                        rate = reader.speed,
                        voice = reader.voice,
                        playback = reader.playback,
                        onEdit = reader::edit,
                        onSpeed = reader::changeSpeed,
                        onRead = {
                            focus.clearFocus()
                            reader.read()
                        },
                        onStop = reader::stop,
                        onClear = {
                            focus.clearFocus()
                            reader.clear()
                        },
                        onRetry = reader::retry
                    )
                }
            }
        }
    }
}
