package com.droxm.reader.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.droxm.reader.ReaderViewModel
import com.droxm.reader.data.Book
import com.droxm.reader.data.Progress
import com.droxm.reader.data.Shelf
import com.droxm.reader.data.SortMode
import com.droxm.reader.pdf.Covers
import kotlinx.coroutines.delay

private sealed interface LibraryDialog {
    data object NewShelf : LibraryDialog
    data object Sort : LibraryDialog
    data object Theme : LibraryDialog
    data class BookMenu(val book: Book) : LibraryDialog
    data class RenameBook(val book: Book) : LibraryDialog
    data class MoveBook(val book: Book) : LibraryDialog
    data class RenameShelf(val shelf: Shelf) : LibraryDialog
}

private sealed interface ShelfRow {
    val id: String

    data class Header(val name: String, val shelf: Shelf?, val count: Int) : ShelfRow {
        override val id get() = "h:$name"
    }

    data class Books(override val id: String, val books: List<Book>) : ShelfRow
}

@Composable
fun LibraryScreen(model: ReaderViewModel) {
    var dialog by remember { mutableStateOf<LibraryDialog?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) model.chooseFolder(uri)
    }
    val chooseFolder = { picker.launch(model.folder) }

    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(model, chooseFolder) { dialog = it }
            if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val content = model.content
            when {
                model.folder == null -> EmptyState(
                    "Elegí la carpeta donde vas a guardar tus PDFs.",
                    "Elegir carpeta", chooseFolder,
                )
                model.folderError -> EmptyState(
                    "No se pudo leer la carpeta. Puede que se haya movido o borrado.",
                    "Elegir otra carpeta", chooseFolder,
                )
                content == null -> Unit
                content.books.isEmpty() && content.shelves.isEmpty() -> EmptyState(
                    "La carpeta está vacía. Copiá tus PDFs ahí y volvé a la app.",
                    "Actualizar", model::refresh,
                )
                else -> Bookcase(model) { dialog = it }
            }
        }
        Message(model, Modifier.align(Alignment.BottomCenter))
    }

    Dialogs(model, dialog) { dialog = it }
}

@Composable
private fun TopBar(model: ReaderViewModel, chooseFolder: () -> Unit, show: (LibraryDialog) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Droxm Reader", Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Box {
            TextButton(onClick = { menu = true }) { Text("⋮", fontSize = 24.sp) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                @Composable
                fun item(text: String, enabled: Boolean = true, action: () -> Unit) = DropdownMenuItem(
                    text = { Text(text) },
                    enabled = enabled,
                    onClick = { menu = false; action() },
                )
                val ready = model.folder != null && !model.folderError
                item("Nuevo estante", ready) { show(LibraryDialog.NewShelf) }
                item("Ordenar") { show(LibraryDialog.Sort) }
                item("Tema") { show(LibraryDialog.Theme) }
                item("Actualizar", ready) { model.refresh() }
                item("Cambiar carpeta") { chooseFolder() }
            }
        }
    }
}

@Composable
private fun Bookcase(model: ReaderViewModel, show: (LibraryDialog) -> Unit) {
    val content = model.content ?: return
    var collapsed by rememberSaveable { mutableStateOf(emptyList<String>()) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = (maxWidth / 120.dp).toInt().coerceAtLeast(3)
        // En "Leídos hace poco" el orden depende del progreso.
        val progress = model.progress
        val sort = model.sort
        val rows = remember(content, sort, progress, columns, collapsed) {
            val byName = compareBy<Book> { it.title.lowercase() }
            val order = when (sort) {
                SortMode.NAME -> byName
                SortMode.NEWEST -> compareByDescending<Book> { it.modified }.then(byName)
                SortMode.RECENT ->
                    compareByDescending<Book> { progress[it.key]?.openedAt ?: 0L }.then(byName)
            }
            val grouped = content.books.groupBy { it.shelf }
            buildList<ShelfRow> {
                fun addShelf(name: String, shelf: Shelf?) {
                    val books = grouped[name].orEmpty().sortedWith(order)
                    add(ShelfRow.Header(name, shelf, books.size))
                    if (name in collapsed) return
                    if (books.isEmpty()) add(ShelfRow.Books("r:$name:0", emptyList()))
                    books.chunked(columns).forEachIndexed { index, chunk ->
                        add(ShelfRow.Books("r:$name:$index", chunk))
                    }
                }
                if ("" in grouped) addShelf("", null)
                content.shelves.forEach { addShelf(it.name, it) }
            }
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(rows, key = { it.id }) { row ->
                when (row) {
                    is ShelfRow.Header -> Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                collapsed = if (row.name in collapsed) collapsed - row.name
                                else collapsed + row.name
                            }
                            .padding(start = 16.dp, end = 4.dp, top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val arrow = if (row.name in collapsed) "▸" else "▾"
                        Text(
                            "$arrow  ${row.name.ifEmpty { "Sueltos" }}  (${row.count})",
                            Modifier.weight(1f).padding(vertical = 12.dp),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        row.shelf?.let { shelf ->
                            TextButton(onClick = { show(LibraryDialog.RenameShelf(shelf)) }) {
                                Text("Renombrar")
                            }
                        }
                    }

                    is ShelfRow.Books -> ShelfOfBooks(model, row.books, columns, show)
                }
            }
        }
    }
}

/** Una fila de libros apoyada sobre una tabla de madera. */
@Composable
private fun ShelfOfBooks(
    model: ReaderViewModel,
    books: List<Book>,
    columns: Int,
    show: (LibraryDialog) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            if (books.isEmpty()) {
                Text("Estante vacío", Modifier.weight(1f).padding(vertical = 24.dp), textAlign = TextAlign.Center)
            } else {
                books.forEach { book ->
                    BookCover(
                        book, model.progress[book.key], Modifier.weight(1f),
                        onClick = { model.open(book) },
                        onLongClick = { show(LibraryDialog.BookMenu(book)) },
                    )
                }
                repeat(columns - books.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(12.dp)
                .shadow(6.dp, RoundedCornerShape(2.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFC79563), Color(0xFF7A4E2D)))),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookCover(
    book: Book,
    progress: Progress?,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val cover by produceState<Bitmap?>(null, book.uri, book.size, book.modified) {
        value = Covers.load(context, book)
    }
    Column(modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Text(
            book.title,
            Modifier.fillMaxWidth().padding(bottom = 4.dp),
            fontSize = 12.sp,
            lineHeight = 14.sp,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .shadow(4.dp, RoundedCornerShape(3.dp))
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            val image = cover
            if (image == null) {
                Text("PDF", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
            } else {
                Image(
                    image.asImageBitmap(), contentDescription = book.title,
                    Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                )
            }
            if (progress != null && progress.total > 0) {
                LinearProgressIndicator(
                    progress = { (progress.page + 1f) / progress.total },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun EmptyState(text: String, button: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onClick) { Text(button) }
    }
}

@Composable
fun Message(model: ReaderViewModel, modifier: Modifier) {
    val text = model.message ?: return
    LaunchedEffect(text) {
        delay(4000)
        model.message = null
    }
    Snackbar(modifier.padding(16.dp)) { Text(text) }
}

@Composable
private fun Dialogs(model: ReaderViewModel, dialog: LibraryDialog?, show: (LibraryDialog?) -> Unit) {
    // Un diálogo puede abrir otro: solo se cierra si sigue siendo el actual.
    val close = { show(null) }
    when (dialog) {
        null -> Unit
        LibraryDialog.NewShelf -> TextDialog("Nuevo estante", "", "Crear", close) { model.createShelf(it) }
        LibraryDialog.Sort -> OptionsDialog(
            "Ordenar por", SortMode.entries, { it.label }, close, selected = model.sort,
        ) { model.chooseSort(it) }
        LibraryDialog.Theme -> ThemeDialog(model.theme, close, model::chooseTheme)
        is LibraryDialog.BookMenu -> OptionsDialog(
            dialog.book.title, listOf("Cambiar nombre", "Mover a otro estante"), { it }, close,
        ) {
            show(
                if (it == "Cambiar nombre") LibraryDialog.RenameBook(dialog.book)
                else LibraryDialog.MoveBook(dialog.book),
            )
        }
        is LibraryDialog.RenameBook -> TextDialog("Cambiar nombre", dialog.book.title, "Guardar", close) {
            model.renameBook(dialog.book, it)
        }
        is LibraryDialog.MoveBook -> {
            val targets = (listOf("") + model.content?.shelves.orEmpty().map { it.name }) - dialog.book.shelf
            if (targets.isEmpty()) {
                LaunchedEffect(Unit) {
                    model.message = "Primero creá un estante desde el menú"
                    close()
                }
            } else {
                OptionsDialog("Mover a", targets, { it.ifEmpty { "Sueltos" } }, close) {
                    model.moveBook(dialog.book, it)
                }
            }
        }
        is LibraryDialog.RenameShelf -> TextDialog("Renombrar estante", dialog.shelf.name, "Guardar", close) {
            model.renameShelf(dialog.shelf, it)
        }
    }
}
