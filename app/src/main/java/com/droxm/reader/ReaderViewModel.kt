package com.droxm.reader

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.droxm.reader.data.Book
import com.droxm.reader.data.Group
import com.droxm.reader.data.Library
import com.droxm.reader.data.LibraryContent
import com.droxm.reader.data.Progress
import com.droxm.reader.data.Settings
import com.droxm.reader.data.Shelf
import com.droxm.reader.data.SortMode
import com.droxm.reader.pdf.PdfDocument
import com.droxm.reader.ui.ReaderTheme
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class Reading(val book: Book, val document: PdfDocument)

class ReaderViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = Settings(app)
    private val fileLock = Mutex()

    var folder by mutableStateOf(settings.folder)
        private set
    var content by mutableStateOf<LibraryContent?>(null)
        private set
    var progress by mutableStateOf(settings.allProgress())
        private set
    var busy by mutableStateOf(false)
        private set
    var folderError by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    var theme by mutableStateOf(ReaderTheme.byId(settings.theme))
        private set
    var sort by mutableStateOf(settings.sort)
        private set
    var volumeKeys by mutableStateOf(settings.volumeKeys)
        private set

    var groupColors by mutableStateOf(settings.allGroupColors())
        private set
    /** Ruta del grupo desplegado; sigue abierto al volver de leer. */
    var openGroupPath by mutableStateOf<String?>(null)

    var reading by mutableStateOf<Reading?>(null)
        private set
    var page by mutableIntStateOf(0)
        private set
    private var opening = false

    fun chooseTheme(value: ReaderTheme) { theme = value; settings.theme = value.id }
    fun chooseSort(value: SortMode) { sort = value; settings.sort = value }
    fun toggleVolumeKeys() { volumeKeys = !volumeKeys; settings.volumeKeys = volumeKeys }

    fun chooseFolder(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            resolver.takePersistableUriPermission(uri, flags)
        } catch (e: SecurityException) {
            message = "No se pudo guardar el permiso de esa carpeta"
            return
        }
        val previous = folder
        if (previous != null && previous != uri) {
            runCatching { resolver.releasePersistableUriPermission(previous, flags) }
            settings.clearProgress()
            settings.clearGroupColors()
            progress = emptyMap()
            groupColors = emptyMap()
            openGroupPath = null
        }
        settings.folder = uri
        folder = uri
        content = null
        folderError = false
        refresh()
    }

    fun refresh() = fileTask(null) { }

    fun renameBook(book: Book, title: String) = fileTask("No se pudo cambiar el nombre") {
        settings.moveProgress(book.path, it.renameBook(book, title))
    }

    fun moveToShelf(book: Book, shelf: String) = fileTask("No se pudo mover el PDF") {
        settings.moveProgress(book.path, it.moveToShelf(book, shelf))
    }

    fun addToGroup(books: List<Book>, group: Group) = fileTask("No se pudo agregar al grupo") {
        moveAll(it, books, group)
    }

    /** Crea un grupo en el estante del libro, lo mete adentro y lo deja abierto. */
    fun createGroup(book: Book, name: String) = fileTask("No se pudo crear el grupo") { library ->
        val group = library.createGroup(book.shelf, name)
        try {
            settings.moveProgress(book.path, library.moveToGroup(book, group))
        } catch (e: Exception) {
            runCatching { library.deleteGroupIfEmpty(group) }
            throw e
        }
        openGroupPath = group.path
    }

    fun renameGroup(group: Group, name: String) = fileTask("No se pudo renombrar el grupo") {
        val path = it.renameGroup(group, name)
        settings.moveFolderData(group.path, path)
        if (openGroupPath == group.path) openGroupPath = path
    }

    fun colorGroup(group: Group, color: Int) {
        settings.setGroupColor(group.path, color)
        groupColors = settings.allGroupColors()
    }

    /** Devuelve los libros al estante y borra la carpeta si queda vacía. */
    fun dissolveGroup(group: Group) = fileTask("No se pudo desarmar el grupo") { library ->
        val books = library.scan().books.filter { it.path.startsWith("${group.path}/") }
        var failed = 0
        books.forEach { book ->
            try {
                settings.moveProgress(book.path, library.moveToShelf(book, group.shelf))
            } catch (e: Exception) {
                failed++
            }
        }
        if (failed > 0) throw IOException("$failed PDF no se pudieron sacar")
        if (!library.deleteGroupIfEmpty(group)) {
            throw IOException("La carpeta tiene otros archivos y se conservó")
        }
        settings.removeGroupColor(group.path)
        openGroupPath = null
    }

    /** Si algún libro falla, igual se intenta con el resto. */
    private fun moveAll(library: Library, books: List<Book>, group: Group) {
        val errors = books.mapNotNull { book ->
            runCatching { settings.moveProgress(book.path, library.moveToGroup(book, group)) }
                .exceptionOrNull()?.let { "${book.title} (${it.message})" }
        }
        if (errors.isNotEmpty()) throw IOException(errors.joinToString(", "))
    }

    fun createShelf(name: String) = fileTask("No se pudo crear el estante") { it.createShelf(name) }

    fun renameShelf(shelf: Shelf, name: String) = fileTask("No se pudo renombrar el estante") {
        settings.moveFolderData(shelf.name, it.renameShelf(shelf, name))
    }

    /** Ejecuta un cambio en disco (de a uno) y vuelve a leer la biblioteca. */
    private fun fileTask(errorText: String?, action: (Library) -> Unit) {
        viewModelScope.launch {
            fileLock.withLock {
                val tree = folder ?: return@withLock
                busy = true
                try {
                    val library = Library(getApplication(), tree)
                    try {
                        withContext(Dispatchers.IO) { action(library) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        message = listOfNotNull(errorText, e.message).joinToString(": ")
                    }
                    val scanned = withContext(Dispatchers.IO) { runCatching { library.scan() } }
                    if (tree == folder) {
                        scanned.onSuccess { content = it }
                        folderError = scanned.isFailure
                        progress = settings.allProgress()
                        groupColors = settings.allGroupColors()
                    }
                } finally {
                    busy = false
                }
            }
        }
    }

    fun open(book: Book) {
        if (opening || reading != null) return
        opening = true
        viewModelScope.launch {
            try {
                val document = withContext(Dispatchers.IO) { PdfDocument.open(getApplication(), book.uri) }
                if (document.pageCount == 0) {
                    document.close()
                    message = "Ese PDF no tiene páginas"
                } else {
                    page = (progress[book.path]?.page ?: 0).coerceIn(0, document.pageCount - 1)
                    reading = Reading(book, document)
                    saveProgress()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                message = "No se puede abrir: el PDF tiene contraseña o se perdió el permiso"
            } catch (e: Exception) {
                message = "No se puede abrir: el archivo está dañado o no es compatible"
            } finally {
                opening = false
            }
        }
    }

    fun turnPage(step: Int) = goToPage(page + step)

    fun goToPage(target: Int) {
        val current = reading ?: return
        val next = target.coerceIn(0, current.document.pageCount - 1)
        if (next != page) {
            page = next
            saveProgress()
        }
    }

    private fun saveProgress() {
        val current = reading ?: return
        val value = Progress(page, current.document.pageCount, System.currentTimeMillis())
        settings.saveProgress(current.book.path, value)
        progress = progress + (current.book.path to value)
    }

    fun closeBook() {
        reading?.document?.close()
        reading = null
    }

    override fun onCleared() = closeBook()
}
