package com.example.glasslauncher

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.Color

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val sampleApps = listOf(
            LauncherAppItem("phone", "Phone", Color(0xFF34C759)),
            LauncherAppItem("messages", "Messages", Color(0xFF0A84FF)),
            LauncherAppItem("browser", "Browser", Color(0xFF5E5CE6)),
            LauncherAppItem("camera", "Camera", Color(0xFFFF9F0A)),
            LauncherAppItem("photos", "Gallery", Color(0xFFFF375F)),
            LauncherAppItem("music", "Music", Color(0xFFFF2D55)),
            LauncherAppItem("clock", "Clock", Color(0xFFFF9F0A)),
            LauncherAppItem("settings", "Settings", Color(0xFF8E8E93))
        )

        setContent {
            S24PlusGlassLauncherScreen(
                apps = sampleApps,
                onAppClick = { app ->
                    Toast.makeText(this, "Opening ${app.label}", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }
}
