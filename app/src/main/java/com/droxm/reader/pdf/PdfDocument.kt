package com.droxm.reader.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.IOException
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Dibuja la página completa dentro de [maxWidth] x [maxHeight], sobre fondo blanco. */
fun PdfRenderer.renderPage(index: Int, maxWidth: Int, maxHeight: Int): Bitmap =
    openPage(index).use { page ->
        val scale = min(maxWidth.toFloat() / page.width, maxHeight.toFloat() / page.height)
        val bitmap = Bitmap.createBitmap(
            (page.width * scale).roundToInt().coerceAtLeast(1),
            (page.height * scale).roundToInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
        bitmap.eraseColor(Color.WHITE)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        bitmap
    }

/**
 * PDF abierto. PdfRenderer no es seguro entre hilos y admite una sola página abierta,
 * así que todo pasa por un Mutex. Guarda solo unas pocas páginas en memoria.
 */
class PdfDocument private constructor(
    private val renderer: PdfRenderer,
) {
    val pageCount: Int = renderer.pageCount

    private val lock = Mutex()
    private var closed = false

    private data class CacheKey(val page: Int, val width: Int, val height: Int)

    private val cache = object : LinkedHashMap<CacheKey, Bitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, Bitmap>?) = size > 3
    }

    suspend fun render(page: Int, width: Int, height: Int): Bitmap? = withContext(Dispatchers.IO) {
        lock.withLock {
            if (closed || page !in 0 until pageCount) return@withLock null
            val key = CacheKey(page, width, height)
            cache[key] ?: renderer.renderPage(page, width, height).also { cache[key] = it }
        }
    }

    /** Espera a que termine el dibujo en curso antes de cerrar. */
    fun close() {
        CoroutineScope(Dispatchers.IO).launch {
            lock.withLock {
                if (!closed) {
                    closed = true
                    cache.clear()
                    renderer.close()
                }
            }
        }
    }

    companion object {
        fun openRenderer(context: Context, uri: Uri): PdfRenderer {
            val descriptor: ParcelFileDescriptor =
                context.contentResolver.openFileDescriptor(uri, "r")
                    ?: throw IOException("No se pudo abrir el archivo")
            return try {
                PdfRenderer(descriptor) // al cerrarse, también cierra el descriptor
            } catch (e: Exception) {
                descriptor.close()
                throw e
            }
        }

        fun open(context: Context, uri: Uri) = PdfDocument(openRenderer(context, uri))
    }
}
