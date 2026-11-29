package com.droxm.reader.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.IOException

/**
 * Un PDF de la biblioteca. [shelf] vacío = estante "Sueltos"; [group] vacío = no está en un grupo.
 * [path] es la ruta relativa real (identifica al libro para guardar progreso).
 */
data class Book(
    val uri: Uri,
    val parent: Uri,
    val path: String,
    val fileName: String,
    val shelf: String,
    val group: String,
    val size: Long,
    val modified: Long,
) {
    val title: String get() = fileName.dropLast(4)
}

/** Un estante es una subcarpeta real. */
data class Shelf(val uri: Uri, val name: String)

/** Un grupo es una carpeta real dentro de un estante. */
data class Group(
    val uri: Uri,
    val parent: Uri,
    val path: String,
    val name: String,
    val shelf: String,
)

data class LibraryContent(val shelves: List<Shelf>, val groups: List<Group>, val books: List<Book>)

/** Los grupos de "Sueltos" viven en esta carpeta, para no confundirlos con estantes. */
const val LOOSE_FOLDER = "Sueltos"

private fun join(folder: String, name: String) = if (folder.isEmpty()) name else "$folder/$name"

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

    /** Lee la carpeta principal, sus estantes y los grupos de cada estante. */
    fun scan(): LibraryContent {
        val shelves = mutableListOf<Shelf>()
        val groups = mutableListOf<Group>()
        val books = mutableListOf<Book>()

        fun Entry.toBook(parent: Uri, folder: String, shelf: String, group: String) =
            Book(uri, parent, join(folder, name), name, shelf, group, size, modified)

        fun scanShelf(folder: Uri, path: String, shelf: String) {
            for (entry in children(folder)) {
                if (entry.name.startsWith(".")) continue
                if (entry.isFolder) {
                    val group = Group(entry.uri, folder, join(path, entry.name), entry.name, shelf)
                    groups += group
                    children(entry.uri).filter { it.isPdf }
                        .forEach { books += it.toBook(entry.uri, group.path, shelf, group.name) }
                } else if (entry.isPdf) {
                    books += entry.toBook(folder, path, shelf, "")
                }
            }
        }

        for (entry in children(rootUri)) {
            if (entry.name.startsWith(".")) continue
            when {
                entry.isFolder && entry.name.equals(LOOSE_FOLDER, ignoreCase = true) ->
                    scanShelf(entry.uri, entry.name, "")
                entry.isFolder -> {
                    shelves += Shelf(entry.uri, entry.name)
                    scanShelf(entry.uri, entry.name, entry.name)
                }
                entry.isPdf -> books += entry.toBook(rootUri, "", "", "")
            }
        }
        return LibraryContent(shelves.sortedWith(compareBy(NaturalOrder) { it.name }), groups, books)
    }

    private fun nameTaken(folder: Uri, name: String, except: Uri? = null) =
        children(folder).any { it.uri != except && it.name.equals(name, ignoreCase = true) }

    private data class Folder(val uri: Uri, val path: String)

    private fun subfolder(parent: Uri, name: String) =
        children(parent).firstOrNull { it.isFolder && it.name.equals(name, ignoreCase = true) }

    private fun createFolder(parent: Uri, name: String): Uri =
        DocumentsContract.createDocument(resolver, parent, Document.MIME_TYPE_DIR, name)
            ?: throw IOException("No se pudo crear la carpeta")

    /** Carpeta real de un estante. Para "Sueltos" es la principal. */
    private fun shelfFolder(shelf: String): Folder {
        if (shelf.isEmpty()) return Folder(rootUri, "")
        val entry = subfolder(rootUri, shelf) ?: throw IOException("El estante ya no existe")
        return Folder(entry.uri, entry.name)
    }

    /** Carpeta donde se crean los grupos de un estante. */
    private fun groupHome(shelf: String): Folder {
        if (shelf.isNotEmpty()) return shelfFolder(shelf)
        val existing = subfolder(rootUri, LOOSE_FOLDER)
        return if (existing != null) Folder(existing.uri, existing.name)
        else Folder(createFolder(rootUri, LOOSE_FOLDER), LOOSE_FOLDER)
    }

    /** Renombra el archivo real y devuelve su nueva ruta. */
    fun renameBook(book: Book, newTitle: String): String {
        val name = cleanName(newTitle.trim().removeSuffix(".pdf").removeSuffix(".PDF")) + ".pdf"
        if (name == book.fileName) return book.path
        if (nameTaken(book.parent, name, except = book.uri)) {
            throw IOException("Ya existe un archivo con ese nombre")
        }
        DocumentsContract.renameDocument(resolver, book.uri, name)
            ?: throw IOException("No se pudo cambiar el nombre")
        return join(book.path.substringBeforeLast('/', ""), name)
    }

    private fun cleanShelfName(raw: String): String {
        val name = cleanName(raw)
        if (name.equals(LOOSE_FOLDER, ignoreCase = true)) {
            throw IOException("\"$LOOSE_FOLDER\" está reservado")
        }
        return name
    }

    fun createShelf(rawName: String) {
        val name = cleanShelfName(rawName)
        if (nameTaken(rootUri, name)) throw IOException("Ya existe algo con ese nombre")
        createFolder(rootUri, name)
    }

    fun renameShelf(shelf: Shelf, rawName: String): String {
        val name = cleanShelfName(rawName)
        if (name == shelf.name) return name
        renameFolder(rootUri, shelf.uri, name)
        return name
    }

    private fun renameFolder(parent: Uri, folder: Uri, name: String) {
        if (nameTaken(parent, name, except = folder)) {
            throw IOException("Ya existe algo con ese nombre")
        }
        DocumentsContract.renameDocument(resolver, folder, name)
            ?: throw IOException("No se pudo cambiar el nombre")
    }

    /** Crea un grupo vacío en el estante. */
    fun createGroup(shelf: String, rawName: String): Group {
        val name = cleanName(rawName)
        val home = groupHome(shelf)
        if (nameTaken(home.uri, name)) throw IOException("Ya existe algo con ese nombre")
        val uri = createFolder(home.uri, name)
        return Group(uri, home.uri, join(home.path, name), name, shelf)
    }

    /** Renombra el grupo y devuelve su nueva ruta. */
    fun renameGroup(group: Group, rawName: String): String {
        val name = cleanName(rawName)
        if (name == group.name) return group.path
        renameFolder(group.parent, group.uri, name)
        return join(group.path.substringBeforeLast('/', ""), name)
    }

    /**
     * Borra la carpeta del grupo solo si está completamente vacía.
     * Borrar una carpeta se lleva todo su contenido, así que ante cualquier resto se conserva.
     */
    fun deleteGroupIfEmpty(group: Group): Boolean =
        children(group.uri).isEmpty() && DocumentsContract.deleteDocument(resolver, group.uri)

    /** Mueve el PDF a un estante, suelto sobre la tabla. Devuelve su nueva ruta. */
    fun moveToShelf(book: Book, shelf: String): String {
        val target = shelfFolder(shelf)
        move(book, target.uri)
        return join(target.path, book.fileName)
    }

    /** Mete el PDF en un grupo. Devuelve su nueva ruta. */
    fun moveToGroup(book: Book, group: Group): String {
        move(book, group.uri)
        return join(group.path, book.fileName)
    }

    private fun move(book: Book, target: Uri) {
        if (target == book.parent) return
        if (nameTaken(target, book.fileName)) {
            throw IOException("El destino ya tiene un archivo con el mismo nombre")
        }
        val moved = runCatching {
            DocumentsContract.moveDocument(resolver, book.uri, book.parent, target)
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
