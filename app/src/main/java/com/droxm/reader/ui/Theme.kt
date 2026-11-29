package com.droxm.reader.ui

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix

/** [paper] reemplaza al blanco del PDF e [ink] al negro. */
enum class ReaderTheme(
    val id: String,
    val label: String,
    val paper: Color,
    val ink: Color,
    val accent: Color,
    val dark: Boolean = false,
) {
    WHITE("blanco", "Blanco", Color(0xFFFFFFFF), Color(0xFF000000), Color(0xFF8A5A36)),
    SEPIA("sepia", "Sepia", Color(0xFFF4E8CF), Color(0xFF3F2E1E), Color(0xFF8A5A36)),
    PINK("rosa", "Rosa", Color(0xFFFFE1EA), Color(0xFF4A1C2C), Color(0xFFC2466E)),
    GREEN("verde", "Verde", Color(0xFFDDEEDB), Color(0xFF1E3322), Color(0xFF3F7A50)),
    GRAY("gris", "Gris oscuro", Color(0xFF2B2D31), Color(0xFFD8D8D8), Color(0xFFD9A875), true),
    BLACK("negro", "Negro", Color(0xFF000000), Color(0xFFBDBDBD), Color(0xFFD9A875), true);

    /** null en el tema blanco: no hace falta teñir nada. */
    val pageFilter: ColorFilter?
        get() = if (this == WHITE) null else ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    paper.red - ink.red, 0f, 0f, 0f, ink.red * 255f,
                    0f, paper.green - ink.green, 0f, 0f, ink.green * 255f,
                    0f, 0f, paper.blue - ink.blue, 0f, ink.blue * 255f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )

    fun colorScheme() = if (dark) {
        darkColorScheme(
            primary = accent, onPrimary = Color.Black,
            background = paper, onBackground = ink,
            surface = paper, onSurface = ink, onSurfaceVariant = ink,
        )
    } else {
        lightColorScheme(
            primary = accent, onPrimary = Color.White,
            background = paper, onBackground = ink,
            surface = paper, onSurface = ink, onSurfaceVariant = ink,
        )
    }

    companion object {
        fun byId(id: String) = entries.firstOrNull { it.id == id } ?: SEPIA
    }
}
