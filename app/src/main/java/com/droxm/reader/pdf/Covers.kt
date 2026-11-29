package com.droxm.reader.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.droxm.reader.data.Book
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Portadas: primera página de cada PDF, cacheada en memoria y disco. */
object Covers {
    private val memory = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    // De a una portada, para no trabar el celular con bibliotecas grandes.
    private val lock = Mutex()

    suspend fun load(context: Context, book: Book): Bitmap? = withContext(Dispatchers.IO) {
        val id = hash("${book.uri}|${book.size}|${book.modified}")
        memory.get(id)?.let { return@withContext it }
        lock.withLock {
            ensureActive()
            val folder = File(context.cacheDir, "portadas").apply { mkdirs() }
            val file = File(folder, "$id.jpg")
            val bitmap = BitmapFactory.decodeFile(file.path) ?: runCatching {
                PdfDocument.openRenderer(context, book.uri).use { renderer ->
                    renderer.renderPage(0, 300, 450)
                }.also { cover ->
                    file.outputStream().use { cover.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                }
            }.getOrNull() // PDF dañado o con contraseña: se muestra una tapa genérica
            bitmap?.also { memory.put(id, it) }
        }
    }

    private fun hash(text: String) = MessageDigest.getInstance("SHA-1")
        .digest(text.toByteArray())
        .joinToString("") { "%02x".format(it) }
}
