package dev.luma.router

import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.setContent
import dev.luma.router.ui.Root

class MainActivity:ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { Root() }
    }
}
