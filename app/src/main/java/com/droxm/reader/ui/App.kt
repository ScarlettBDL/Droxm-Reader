package com.droxm.reader.ui

import android.app.Activity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.droxm.reader.ReaderViewModel

@Composable
fun App(model: ReaderViewModel) {
    val theme = model.theme
    val view = LocalView.current
    SideEffect {
        val window = (view.context as Activity).window
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !theme.dark
            isAppearanceLightNavigationBars = !theme.dark
        }
    }
    MaterialTheme(colorScheme = theme.colorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            val reading = model.reading
            if (reading == null) LibraryScreen(model) else ReaderScreen(model, reading)
        }
    }
}
