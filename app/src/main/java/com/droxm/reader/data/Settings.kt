package com.droxm.reader.data

import android.content.Context
import android.net.Uri

enum class SortMode(val label: String) {
    NAME("Nombre"),
    NEWEST("Más nuevos"),
    RECENT("Leídos hace poco"),
}

data class Progress(val page: Int, val total: Int, val openedAt: Long)

/** Preferencias y progreso de lectura. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("droxm", Context.MODE_PRIVATE)
    private val progress = context.getSharedPreferences("progreso", Context.MODE_PRIVATE)

    var folder: Uri?
        get() = prefs.getString("folder", null)?.let(Uri::parse)
        set(value) = prefs.edit().putString("folder", value?.toString()).apply()

    var theme: String
        get() = prefs.getString("theme", "") ?: ""
        set(value) = prefs.edit().putString("theme", value).apply()

    var sort: SortMode
        get() = SortMode.entries.firstOrNull { it.name == prefs.getString("sort", null) } ?: SortMode.NAME
        set(value) = prefs.edit().putString("sort", value.name).apply()

    var volumeKeys: Boolean
        get() = prefs.getBoolean("volumeKeys", true)
        set(value) = prefs.edit().putBoolean("volumeKeys", value).apply()

    fun allProgress(): Map<String, Progress> = progress.all.mapNotNull { (key, value) ->
        val parts = (value as? String)?.split(";") ?: return@mapNotNull null
        if (parts.size != 3) return@mapNotNull null
        key to Progress(
            parts[0].toIntOrNull() ?: return@mapNotNull null,
            parts[1].toIntOrNull() ?: return@mapNotNull null,
            parts[2].toLongOrNull() ?: return@mapNotNull null,
        )
    }.toMap()

    fun saveProgress(key: String, value: Progress) =
        progress.edit().putString(key, "${value.page};${value.total};${value.openedAt}").apply()

    fun clearProgress() = progress.edit().clear().apply()

    /** Conserva el progreso cuando se renombra o mueve un libro. */
    fun moveProgress(from: String, to: String) {
        if (from == to) return
        val value = progress.getString(from, null)
        val editor = progress.edit().remove(from).remove(to)
        if (value != null) editor.putString(to, value)
        editor.apply()
    }

    private val colors = context.getSharedPreferences("colores", Context.MODE_PRIVATE)

    /** Color de cada grupo (ARGB), por ruta. */
    fun allGroupColors(): Map<String, Int> =
        colors.all.mapNotNull { (key, value) -> (value as? Int)?.let { key to it } }.toMap()

    fun setGroupColor(path: String, color: Int) = colors.edit().putInt(path, color).apply()

    fun removeGroupColor(path: String) = colors.edit().remove(path).apply()

    fun clearGroupColors() = colors.edit().clear().apply()

    /** Conserva progreso y colores de todo lo que había dentro de una carpeta renombrada. */
    fun moveFolderData(from: String, to: String) {
        progress.all.keys.filter { it.startsWith("$from/") }
            .forEach { moveProgress(it, to + it.removePrefix(from)) }
        allGroupColors().filterKeys { it == from || it.startsWith("$from/") }
            .forEach { (path, color) ->
                removeGroupColor(path)
                setGroupColor(to + path.removePrefix(from), color)
            }
    }
}
