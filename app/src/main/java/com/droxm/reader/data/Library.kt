package com.droxm.reader.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.IOException

/** Un PDF de la biblioteca. [shelf] vacío = está suelto en la carpeta principal. */
data class Book(
    val uri: Uri,
    val fileName: String,
    val shelf: String,
    val size: Long,
    val modified: Long,
) {
    val title: String get() = fileName.dropLast(4)
    /** Ruta relativa: identifica al libro para guardar progreso. */
    val key: String get() = if (shelf.isEmpty()) fileName else "$shelf/$fileName"
}

/** Un estante es una subcarpeta real. */
data class Shelf(val uri: Uri, val name: String)

data class LibraryContent(val shelves: List<Shelf>, val books: List<Book>)

/**
 * Acceso a la carpeta elegida mediante Storage Access Framework.
 * Todas las funciones bloquean: llamarlas fuera del hilo principal.
 */
class Library(context: Context, private val tree: Uri) {
    private val resolver = context.applicationContext.contentResolver

    private val rootUri: Uri =
        DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    private data class Entry(
        val uri: Uri, val name: String, val mime: String, val size: Long, val modified: Long,
    ) {
        val isFolder get() = mime == Document.MIME_TYPE_DIR
        val isPdf get() = !isFolder && name.endsWith(".pdf", ignoreCase = true)
    }

    private fun children(folder: Uri): List<Entry> {
        val query = DocumentsContract.buildChildDocumentsUriUsingTree(
            tree, DocumentsContract.getDocumentId(folder),
        )
        val columns = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED,
        )
        val cursor = resolver.query(query, columns, null, null, null)
            ?: throw IOException("No se pudo leer la carpeta")
        return cursor.use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        Entry(
                            DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)),
                            c.getString(1) ?: continue,
                            c.getString(2) ?: "",
                            c.getLong(3),
                            c.getLong(4),
                        ),
                    )
                }
            }
        }
    }

    /** Lee la carpeta principal y un nivel de subcarpetas. */
    fun scan(): LibraryContent {
        val shelves = mutableListOf<Shelf>()
        val books = mutableListOf<Book>()
        fun Entry.toBook(shelf: String) = Book(uri, name, shelf, size, modified)

        for (entry in children(rootUri)) {
            if (entry.name.startsWith(".")) continue
            if (entry.isFolder) {
                shelves += Shelf(entry.uri, entry.name)
                children(entry.uri).filter { it.isPdf }.forEach { books += it.toBook(entry.name) }
            } else if (entry.isPdf) {
                books += entry.toBook("")
            }
        }
        return LibraryContent(shelves.sortedBy { it.name.lowercase() }, books)
    }

    private fun nameTaken(folder: Uri, name: String, except: Uri? = null) =
        children(folder).any { it.uri != except && it.name.equals(name, ignoreCase = true) }

    private fun folderOf(shelfName: String): Uri =
        if (shelfName.isEmpty()) rootUri
        else children(rootUri).firstOrNull { it.isFolder && it.name == shelfName }?.uri
            ?: throw IOException("El estante ya no existe")

    /** Renombra el archivo real y devuelve el nombre que quedó. */
    fun renameBook(book: Book, newTitle: String): String {
        val name = cleanName(newTitle.trim().removeSuffix(".pdf").removeSuffix(".PDF")) + ".pdf"
        if (name == book.fileName) return name
        if (nameTaken(folderOf(book.shelf), name, except = book.uri)) {
            throw IOException("Ya existe un archivo con ese nombre")
        }
        DocumentsContract.renameDocument(resolver, book.uri, name)
            ?: throw IOException("No se pudo cambiar el nombre")
        return name
    }

    fun createShelf(rawName: String) {
        val name = cleanName(rawName)
        if (nameTaken(rootUri, name)) throw IOException("Ya existe algo con ese nombre")
        DocumentsContract.createDocument(resolver, rootUri, Document.MIME_TYPE_DIR, name)
            ?: throw IOException("No se pudo crear el estante")
    }

    fun renameShelf(shelf: Shelf, rawName: String): String {
        val name = cleanName(rawName)
        if (name == shelf.name) return name
        if (nameTaken(rootUri, name, except = shelf.uri)) {
            throw IOException("Ya existe algo con ese nombre")
        }
        DocumentsContract.renameDocument(resolver, shelf.uri, name)
            ?: throw IOException("No se pudo cambiar el nombre")
        return name
    }

    /** Mueve el PDF a otro estante ("" = carpeta principal). */
    fun moveBook(book: Book, targetShelf: String) {
        if (targetShelf == book.shelf) return
        val source = folderOf(book.shelf)
        val target = folderOf(targetShelf)
        if (nameTaken(target, book.fileName)) {
            throw IOException("Ese estante ya tiene un archivo con el mismo nombre")
        }
        val moved = runCatching {
            DocumentsContract.moveDocument(resolver, book.uri, source, target)
        }.getOrNull()
        if (moved == null) copyThenDelete(book, target)
    }

    /** Respaldo para proveedores sin "mover". El original se borra solo si la copia está completa. */
    private fun copyThenDelete(book: Book, target: Uri) {
        // Si el intento de mover llegó a completarse, no hay nada que copiar.
        if (nameTaken(target, book.fileName)) return
        val copy = DocumentsContract.createDocument(resolver, target, "application/pdf", book.fileName)
            ?: throw IOException("No se pudo mover el archivo")
        try {
            val copied = resolver.openInputStream(book.uri).use { input ->
                resolver.openOutputStream(copy).use { output ->
                    requireNotNull(input).copyTo(requireNotNull(output))
                }
            }
            if (book.size > 0 && copied != book.size) throw IOException("La copia quedó incompleta")
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, copy) }
            throw e
        }
        if (!DocumentsContract.deleteDocument(resolver, book.uri)) {
            throw IOException("Se copió, pero no se pudo borrar el original")
        }
    }

    private fun cleanName(raw: String): String {
        val name = raw.filterNot { it in "/\\:*?\"<>|" || it.isISOControl() }.trim()
        if (name.isEmpty() || name.startsWith(".")) throw IOException("Ese nombre no es válido")
        return name
    }
}
