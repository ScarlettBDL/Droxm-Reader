package com.droxm.reader

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.droxm.reader.ui.App

class MainActivity : ComponentActivity() {
    private val model: ReaderViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { App(model) }
    }

    /** Al volver a la app se releen los PDFs, por si se agregaron desde afuera. */
    override fun onResume() {
        super.onResume()
        model.refresh()
    }

    /** Bajar volumen = página siguiente; subir = anterior. Solo mientras se lee. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val step = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> 1
            KeyEvent.KEYCODE_VOLUME_UP -> -1
            else -> 0
        }
        if (step == 0 || model.reading == null || !model.volumeKeys) {
            return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) model.turnPage(step)
        return true // se consume también al soltar, para que no cambie el volumen
    }
}
